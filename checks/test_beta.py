"""Run only against a private test database plus checks.fake_adapter on loopback."""
import base64
import concurrent.futures
import io
import json
from pathlib import Path
import os
import re
import secrets
import time
import unittest
import uuid
import wave

import requests
from PIL import Image

BASE = "http://127.0.0.1:" + str(int(os.getenv("BETA_TEST_PORT", "51387")))
CODE = re.compile(r"[A-F0-9]{6}(?:-[A-F0-9]{6}){3}")


def uid():
    return str(uuid.uuid4())


def audio(silent=False):
    data = io.BytesIO()
    with wave.open(data, "wb") as stream:
        stream.setparams((1, 2, 16000, 0, "NONE", ""))
        stream.writeframes((b"\0\0" if silent else b"\x01\x01") * 2400)
    return base64.b64encode(data.getvalue()).decode()


def installation(code):
    return {"code":code, "installationId":uid(), "installSecret":secrets.token_hex(32)}


def invoke(path, session=None, method="POST", **kwargs):
    headers = {"Authorization": "Bearer " + session["token"]} if session else {}
    return requests.request(method, BASE + path, headers=headers, timeout=50, **kwargs)


def quota(session):
    r = invoke("/v1/me", session, method="GET")
    r.raise_for_status()
    return {row["feature"]: row for row in r.json()["quotas"]}


def prompt(admin, page, **form):
    res = admin.get(BASE + page, timeout=30)
    res.raise_for_status()
    csrf = re.search('name="__RequestVerificationToken"[^>]*value="([^"]+)"', res.text)[1]
    result = admin.post(BASE + page, data=dict(form, __RequestVerificationToken=csrf), timeout=30)
    result.raise_for_status()
    return result.text


class BetaTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        if os.getenv("BETA_FIXTURE_ONLY") != "1":
            raise RuntimeError("Use isolated test instances with BETA_FIXTURE_ONLY=1")
        cls.admin = requests.Session()
        cls.addClassCleanup(cls.admin.close)
        prompt(cls.admin, "/admin/login", name="admin", password=os.environ["AdminPassword"])

    def invite(self, vision=1, speech=1, caption=1):
        label = "fixture-" + uid()[:12]
        body = prompt(self.admin, "/admin", label=label, count=1, vision=vision, speech=speech, caption=caption)
        code = CODE.search(body)[0]
        self.assertNotIn(code, self.admin.get(BASE + "/admin").text)
        return code

    def activate(self):
        res = invoke("/v1/beta/activate", json=installation(self.invite()))
        res.raise_for_status()
        return res.json()

    def photo(self, s, key, level="BASIC"):
        img = io.BytesIO()
        Image.new("RGB",(20,20),"red").save(img,"JPEG")
        return invoke("/v1/explorations/describe",s, data=dict(clientRequestId=key,level=level),
                      files={"image":("crop.jpg",img.getvalue(),"image/jpeg")})

    def test_activation_race_and_reset(self):
        code = self.invite()
        ds = [installation(code), installation(code)]
        with concurrent.futures.ThreadPoolExecutor(2) as pool:
            rs = list(pool.map(lambda d:invoke("/v1/beta/activate",json=d),ds))
        self.assertCountEqual([r.status_code for r in rs], [200,409])
        winner = next(i for i in range(2) if rs[i].ok)
        d = ds[winner]
        old = rs[winner].json()
        again = invoke("/v1/beta/activate",json=d).json()
        self.assertEqual(old["bindingId"],again["bindingId"])
        refresh = {**d, "bindingId": old["bindingId"]}
        self.assertTrue(invoke("/v1/beta/refresh",json=refresh).ok)
        res = self.photo(old,uid())
        self.assertEqual(200,res.status_code,res.text[:100])
        job = res.json()["jobId"]
        text = prompt(self.admin, "/admin/devices", selection=old["testerId"]+"/"+str(old["version"]),operation="reset",confirm="true")
        self.assertEqual(invoke("/v1/beta/refresh",json=refresh).status_code,401)
        self.assertEqual(self.photo(old,uid()).status_code,401)
        new = invoke("/v1/beta/activate",json=installation(CODE.search(text)[0])).json()
        self.assertEqual(new["testerId"],old["testerId"])
        self.assertEqual(quota(new)["VISION"]["used"],1)
        self.assertEqual(invoke("/v1/jobs/"+job,new,method="GET").status_code,404)
        self.assertEqual(self.photo(new,uid()).status_code,429)
        # A stale browser resubmission must not revoke the new phone.
        stale = self.admin.get(BASE+"/admin/devices").text
        csrf = re.search('name="__RequestVerificationToken"[^>]*value="([^"]+)"',stale)[1]
        result = self.admin.post(BASE+"/admin/devices",data=dict(selection=old["testerId"]+"/1",
            operation="reset",confirm="true",__RequestVerificationToken=csrf))
        self.assertEqual(result.status_code,409)
        self.assertEqual(quota(new)["VISION"]["used"],1)

    def test_concurrent_last_slot(self):
        session = self.activate()
        with concurrent.futures.ThreadPoolExecutor(10) as pool:
            rs = list(pool.map(lambda _:self.photo(session,uid()),range(10)))
        self.assertEqual([r.status_code for r in rs].count(200),1,[r.status_code for r in rs])
        self.assertEqual(quota(session)["VISION"]["used"],1)
        limited = self.photo(session,uid())
        self.assertEqual(limited.json()["error"],"DAILY_QUOTA_EXCEEDED")
        self.assertTrue(limited.json()["resetAt"])
        self.assertGreater(int(limited.headers["Retry-After"]),0)

    def test_replay_conflict_and_quota_independence(self):
        session, key = self.activate(), uid()
        with concurrent.futures.ThreadPoolExecutor(10) as pool:
            rs=list(pool.map(lambda _:self.photo(session,key),range(10)))
        ids = {r.json()["jobId"] for r in rs if r.ok}
        self.assertEqual(len(ids),1)
        self.assertEqual(self.photo(session,key).json()["jobId"],next(iter(ids)))
        self.assertEqual(self.photo(session,key,"ADVANCED").status_code,409)
        self.assertEqual(quota(session)["VISION"]["used"],1)
        for silent in (True,False):
            r=invoke("/v1/pronunciation/assess",session,json=dict(requestId=uid(), revision=1,
                targetType="WORD",english="coffee", audio=audio(silent)))
            self.assertEqual(r.json()["status"],"INVALID" if silent else "READY")
            if silent:self.assertNotIn("score",r.json())
            else:self.assertTrue(r.json()["words"][0]["issues"])
        self.assertEqual(quota(session)["SPEECH"]["used"],1)
        self.assertEqual(quota(session)["CAPTION"]["used"],0)

    def test_asr_owner_poll_revoke_and_translate(self):
        s, other, video = self.activate(), self.activate(), uid()
        req=dict(requestId=uid(),revision=1,videoId=video,consentVersion=1,audio=audio())
        r=invoke("/v1/captions/transcribe",s,json=req)
        self.assertEqual(202,r.status_code,r.text[:100])
        self.assertNotIn("nonce",r.text)
        self.assertNotIn("orderId",r.text)
        path="/v1/jobs/"+r.json()["jobId"]
        recover = "/v1/jobs/by-request/ASR/"+req["requestId"]
        self.assertEqual(invoke(recover,s,method="GET").json()["jobId"],r.json()["jobId"])
        self.assertEqual(invoke(recover,other,method="GET").status_code,404)
        self.assertEqual(invoke(path,other,method="GET").status_code,404)
        self.assertEqual(quota(s)["CAPTION"]["reserved"],1)
        time.sleep(10.3)
        r=invoke(path,s,method="GET")
        self.assertEqual(r.json()["cues"][0]["english"],"I love coffee.")
        self.assertEqual(quota(s)["CAPTION"]["used"],1)
        line=dict(requestId=uid(),source="TRANSLATE",line=0,revision=1,videoId=video,
                  consentVersion=1,english="I love coffee.")
        tr = "/v1/captions/translate"
        first = invoke(tr,s,json=line).json()
        self.assertEqual(first["chinese"],"我爱咖啡。")
        self.assertTrue(invoke(tr,s,json={**line,"requestId":uid(),"revision":2,"english":"I like tea."}).ok)
        self.assertEqual(410,invoke("/v1/jobs/"+first["jobId"],s,method="GET").status_code)
        self.assertEqual(409,invoke(tr,s,json={**line,"requestId":uid()}).status_code)
        self.assertEqual(invoke(path,s,method="DELETE",params=dict(videoId=video,consentVersion=2)).status_code,204)
        self.assertEqual(invoke(path,s,method="GET").status_code,410)
        self.assertEqual(invoke("/v1/captions/translate",s,json={**line,"requestId":uid(),"revision":2}).status_code,409)
        self.assertEqual(quota(s)["CAPTION"]["used"],1)
        self.assertNotIn("coffee",self.admin.get(BASE+"/admin/usage").text)

    def test_revoke_before_audio_and_line_separation(self):
        s,video=self.activate(),uid()
        r=invoke("/v1/jobs/"+video,s,method="DELETE",params=dict(videoId=video,consentVersion=2))
        self.assertEqual(204,r.status_code)
        req=dict(requestId=uid(),revision=1,videoId=video,consentVersion=1,audio=audio())
        self.assertEqual(invoke("/v1/captions/transcribe",s,json=req).status_code,409)
        line=dict(requestId=uid(),revision=1,source="LINE",line=1,english="I love coffee.")
        self.assertTrue(invoke("/v1/captions/translate",s,json=line).ok)
        self.assertEqual(quota(s)["CAPTION"]["used"],0)

    def test_admin_limits_and_independent_capacities(self):
        s = self.activate()
        prompt(self.admin,"/admin/usage",id=s["testerId"],vision=0,speech=2,caption=3)
        self.assertEqual(self.photo(s,uid()).status_code,429)
        self.assertEqual([quota(s)[feature]["limit"] for feature in ("VISION","SPEECH","CAPTION")],[0,2,3])
        prompt(self.admin,"/admin/devices",selection=s["testerId"]+"/"+str(s["version"]),operation="disable",confirm="true")
        self.assertEqual(invoke("/v1/me",s,method="GET").status_code,401)

    def test_assessment_setup_refusal_is_distinct_and_releases_quota(self):
        s = self.activate()
        for text, reason in (("fixture missing setup", "ASSESS_NOT_CONFIGURED"),
                             ("fixture temporary", "SERVICE_UNAVAILABLE")):
            request = dict(requestId=uid(), revision=1, targetType="PHRASE", english=text, audio=audio())
            path = "/v1/pronunciation/assess"
            lookup = "/v1/jobs/by-request/ASSESS/" + request["requestId"]
            for response in (invoke(path, s, json=request), invoke(lookup, s, method="GET"),
                             invoke(path, s, json=request)):
                self.assertEqual(503, response.status_code)
                self.assertEqual(reason, response.json()["error"])
                self.assertNotIn("private", response.text)
                self.assertNotIn("hidden", response.text)
            speech = quota(s)["SPEECH"]
            self.assertEqual((0, 0), (speech["reserved"], speech["used"]))

    def test_uncertain_result_and_credentials(self):
        s = self.activate()
        path = "/v1/pronunciation/assess"
        base = dict(requestId=uid(), revision=1, targetType="PHRASE", english="fixture auth", audio=audio())
        auth = invoke(path,s,json=base)
        self.assertEqual(503,auth.status_code)
        self.assertEqual("SERVICE_UNAVAILABLE",auth.json()["error"])
        self.assertEqual(0,quota(s)["SPEECH"]["reserved"])
        req = {**base,"requestId":uid(),"english":"fixture timeout"}
        first = invoke(path,s,json=req)
        self.assertEqual(202,first.status_code)
        self.assertEqual("UNKNOWN",first.json()["status"])
        self.assertEqual(first.json()["jobId"],invoke(path,s,json=req).json()["jobId"])
        self.assertEqual(1,quota(s)["SPEECH"]["reserved"])
        self.assertEqual(0,quota(s)["SPEECH"]["used"])

    def test_admin_access_and_openapi(self):
        for suffix in ("","/devices","/usage"):
            r=requests.get(BASE+"/admin"+suffix,allow_redirects=False)
            self.assertIn(r.status_code,(302,401))
        self.assertEqual(invoke("/v1/me",method="GET").status_code,401)
        contract=requests.get(BASE+"/openapi/v1.json").json()
        self.assertIn("/v1/explorations/describe",contract["paths"])
        self.assertIn("delete",contract["paths"]["/v1/jobs/{id}"])
        self.assertEqual([{"Mobile":[]}], contract["paths"]["/v1/me"]["get"]["security"])
        self.assertNotIn("security",contract["paths"]["/v1/beta/activate"]["post"])
        self.assertIn("202",contract["paths"]["/v1/captions/transcribe"]["post"]["responses"])
        self.assertNotIn("audio",contract["components"]["schemas"]["TranslationRequest"]["properties"])
        self.assertIn("SessionData",contract["components"]["schemas"])
        published = Path(__file__).resolve().parents[1] / "gateway/openapi.json"
        self.assertTrue(contract == json.loads(published.read_text("utf8")), "Regenerate gateway/openapi.json")


if __name__ == "__main__":
    unittest.main()
