"""iFLYTEK speech adapters. Only the gateway holds credentials. No audio on disk."""
import base64
import datetime
import email.utils
import hmac
import io
import json
import os
import re
import secrets
import time
import urllib.error
import urllib.parse
import urllib.request
import wave
from xml.etree import ElementTree as ET

from vision import Failure, NoRedirect

ASSESS = "/v1/pronunciation/assess"
TRANSCRIBE = "/v1/captions/transcribe"
TRANSLATE = "/v1/captions/translate"
SERVICES = {ASSESS: "ISE", TRANSCRIBE: "ASR", TRANSLATE: "ITS"}
CATEGORY = {"WORD": "read_word", "PHRASE": "read_sentence",
            "SENTENCE": "read_sentence", "PASSAGE": "read_chapter"}


def credentials(service):
    keys = ("APP_ID", "API_KEY", "API_SECRET")
    result = [os.getenv("XFYUN_" + service + "_" + k, "").strip() for k in keys]
    if not any(result):
        result = [os.getenv("XFYUN_" + k, "").strip() for k in keys]
    if not all(result):
        raise Failure(503, "missing_" + service.lower())
    return result


def health():
    flags = {}
    for service in SERVICES.values():
        try:
            credentials(service)
            flags[service] = True
        except Failure:
            flags[service] = False
    return flags


def b64(data):
    return base64.b64encode(data).decode("ascii")


def signed_url(host, path, method, key, secret):
    date = email.utils.formatdate(usegmt=True)
    line = f"host: {host}\ndate: {date}\n{method} {path} HTTP/1.1"
    signature = b64(hmac.digest(secret.encode(), line.encode(), "sha256"))
    auth = f'api_key="{key}", algorithm="hmac-sha256", headers="host date request-line", signature="{signature}"'
    query = urllib.parse.urlencode(dict(authorization=b64(auth.encode()), date=date, host=host))
    scheme = "wss" if method == "GET" else "https"
    return f"{scheme}://{host}{path}?{query}"


def wav_bytes(encoded):
    try:
        raw = base64.b64decode(encoded, validate=True)
        with wave.open(io.BytesIO(raw)) as audio:
            if audio.getparams()[:3] != (1, 2, 16000) or not 1 <= audio.getnframes() <= 16000 * 125:
                raise ValueError()
            pcm = audio.readframes(audio.getnframes())
            if len(pcm) != audio.getnframes() * 2:
                raise ValueError()
        # Rebuild the entire file, dropping non-PCM chunks and appended bytes.
        out = io.BytesIO()
        with wave.open(out, "wb") as clean:
            clean.setparams((1, 2, 16000, 0, "NONE", ""))
            clean.writeframes(pcm)
        return out.getvalue(), pcm
    except (ValueError, TypeError, wave.Error, EOFError, OSError):
        raise Failure(422, "invalid_audio") from None


def parse_assessment(raw, category):
    if len(raw) > 2_000_000 or b"<!DOCTYPE" in raw.upper() or b"<!ENTITY" in raw.upper():
        raise Failure(502, "invalid_xml")
    tree = ET.fromstring(raw.decode("utf-8-sig"))
    # English ISE may return a read_chapter summary for read_sentence requests.
    # A sentence/word below the summary only describes part of the recording.
    tags = ("read_sentence", "read_chapter") if category == "read_sentence" else (category,)
    nodes = [node for node in tree.iter() if node.tag in tags]
    issues = {"28673": "没有听到清晰人声", "28676": "朗读与目标不符", "28680": "环境噪声过大",
              "28690": "音频失真", "28689": "没有收到音频"}
    reason = next((issues[n.get("except_info")] for n in nodes if n.get("except_info") in issues), None)
    if reason or any(n.get("is_rejected", "").lower() in ("true", "1") for n in nodes):
        return dict(status="INVALID", detail=reason or "本次录音未通过有效性检测", words=[])
    summaries = [n for n in nodes if n.get("total_score") is not None]
    if len(summaries) != 1:
        raise Failure(502, "no_assessment")
    root = summaries[0]
    try:
        mark = float(root.attrib["total_score"])
    except ValueError:
        raise Failure(502, "invalid_score") from None
    if not 0 <= mark <= 100:
        raise Failure(502, "invalid_score")
    errors = {"16": "漏读", "32": "增读", "64": "重复", "128": "替换"}
    feedback, words = [], []
    for node in root.iter("word"):
        text = node.get("content", "").strip()
        if not text or text in {"sil", "silv", "fil"}:
            continue
        i = len(words) + 1
        word = dict(index=i, text=text, score=node.get("total_score"), issues=[])
        if node.get("dp_message") in errors:
            word["issues"].append(errors[node.get("dp_message")])
        for j, syll in enumerate(node.iter("syll"), 1):
            code = syll.get("serr_msg")
            if code in ("1", "2049"):
                word["issues"].append(f"第 {j} 音节发音需调整")
            if code in ("2048", "2049"):
                word["issues"].append(f"检查第 {j} 音节重音")
        for phone in node.iter("phone"):
            tag = phone.get("content", "")
            if tag and tag not in ("sil", "silv", "fil") and phone.get("dp_message") in errors:
                word["issues"].append(f"音素 {tag} {errors[phone.get('dp_message')]}")
        words.append(word)
        if word["issues"]:
            feedback.append(f"第 {i} 词 {text} · " + "，".join(word["issues"]))
    return dict(status="READY", score=round(mark), words=words,
                detail="\n".join(feedback) or "暂时没有具体错音信息")


def assess(text, kind, pcm):
    from websockets.sync.client import connect
    from websockets.exceptions import InvalidStatus, WebSocketException
    app, key, secret = credentials("ISE")
    category = CATEGORY[kind]
    question = ("[word]\n" if kind == "WORD" else "[content]\n") + text.replace("’", "'")
    first = dict(common={"app_id": app}, business=dict(sub="ise", ent="en_vip", category=category,
                 cmd="ssb", text="\ufeff" + question, tte="utf-8", ttp_skip=True, aue="raw",
                 auf="audio/L16;rate=16000", rst="entirety", ise_unite="1", rstcd="utf8",
                 extra_ability="syll_phone_err_msg;multi_dimension"), data={"status": 0})
    url = signed_url("ise-api.xfyun.cn", "/v2/open-ise", "GET", key, secret)
    try:
        with connect(url, open_timeout=10, close_timeout=2, max_size=3_000_000) as sock:
            sock.send(json.dumps(first, ensure_ascii=False))
            for i in range(0, len(pcm), 1280):
                frame = pcm[i:i+1280]
                sock.send(json.dumps(dict(business=dict(cmd="auw", aus=1 if not i else 2),
                                        data=dict(status=1, data=b64(frame)))))
                time.sleep(len(frame) / 32000)
            sock.send(json.dumps(dict(business=dict(cmd="auw", aus=4), data=dict(status=2, data=""))))
            deadline = time.monotonic() + 25
            while time.monotonic() < deadline:
                msg = json.loads(sock.recv(timeout=max(.01, deadline - time.monotonic())))
                if str(msg["code"]) != "0":
                    raise Failure(403, "ise_" + str(msg["code"])[:10])
                if str(msg["data"]["status"]) == "2":
                    return parse_assessment(base64.b64decode(msg["data"]["data"]), category)
            raise Failure(504, "timeout")
    except InvalidStatus:
        raise Failure(403, "ise_auth") from None
    except WebSocketException:
        raise Failure(502, "ise_unavailable") from None


def post(url, body, headers):
    request = urllib.request.Request(url, data=body, headers=headers, method="POST")
    with urllib.request.build_opener(NoRedirect()).open(request, timeout=30) as response:
        return json.loads(response.read(3_000_000))


def translate(text):
    app, key, secret = credentials("ITS")
    url = signed_url("itrans.xf-yun.com", "/v1/its", "POST", key, secret)
    body = {"header": {"app_id": app, "status": 3},
            "parameter": {"its": {"from": "en", "to": "cn", "result": {}}},
            "payload": {"input_data": {"encoding": "utf8", "status": 3, "text": b64(text.encode())}}}
    result = post(url, json.dumps(body).encode(), {"Content-Type": "application/json"})
    if str(result["header"]["code"]) != "0":
        raise Failure(403, "its_" + str(result["header"]["code"])[:10])
    zh = json.loads(base64.b64decode(result["payload"]["result"]["text"]))["trans_result"]["dst"]
    if not isinstance(zh, str) or not zh.strip():
        raise Failure(502, "empty_translation")
    return dict(status="READY", chinese=zh.strip())


def parse_cues(result):
    data = json.loads(result) if isinstance(result, str) else result
    cues = []
    for part in data.get("lattice2") or data["lattice"]:
        st = json.loads(part["json_1best"])["st"]
        pieces = [word["cw"][0]["w"] for block in st["rt"] for word in block["ws"] if word.get("cw")]
        text = re.sub(r"\s+([,.;:?!'])", r"\1", " ".join(" ".join(pieces).split())).strip()
        start, end = int(st["bg"]), int(st["ed"])
        if text and 0 <= start < end:
            cues.append(dict(english=text, startMs=start, endMs=end))
    if not cues:
        raise Failure(422, "no_speech")
    return dict(status="READY", cues=sorted(cues, key=lambda c: c["startMs"]))


def transcribe(payload):
    app, key, secret = credentials("ASR")
    order = payload.get("orderId")
    args = dict(accessKeyId=key, dateTime=datetime.datetime.now().astimezone().strftime("%Y-%m-%dT%H:%M:%S%z"))
    if order:
        if not re.fullmatch(r"[a-zA-Z0-9_-]{1,128}", order):
            raise Failure(400, "bad_order")
        # The gateway retains this nonce with the order. Never forward it to a beta client.
        nonce = payload["nonce"]
        if not re.fullmatch("[A-Za-z0-9]{16}", nonce):
            raise Failure(400, "bad_nonce")
        args.update(orderId=order, resultType="transfer", signatureRandom=nonce)
        route, body, mime = "getResult", b"{}", "application/json"
    else:
        body, pcm = wav_bytes(payload["audio"])
        args.update(signatureRandom=secrets.token_hex(8), appId=app, language="autodialect",
                    eng_smoothproc="false", eng_colloqproc="false",
                    fileName="speech.wav", fileSize=str(len(body)), duration=str(len(pcm) // 32))
        route, mime = "upload", "application/octet-stream"
    query = urllib.parse.urlencode(sorted(args.items()))
    signature = b64(hmac.digest(secret.encode(), query.encode(), "sha1"))
    result = post("https://office-api-ist-dx.iflyaisol.com/v2/" + route + "?" + query, body,
                  {"signature": signature, "Content-Type": mime})
    if str(result["code"]) not in ("000000", "0"):
        raise Failure(403, "asr_" + str(result["code"])[:12])
    content = result["content"]
    if not order:
        return dict(status="PROCESSING", orderId=content["orderId"], nonce=args["signatureRandom"])
    status = int(content["orderInfo"]["status"])
    if status in (0, 3):
        return dict(status="PROCESSING", orderId=order, nonce=nonce)
    if status != 4:
        raise Failure(422, "transcription_failed")
    return parse_cues(content["orderResult"])


def dispatch(body, route):
    try:
        req = json.loads(body)
        text = req.get("english", "")
        if route != TRANSCRIBE and (not isinstance(text, str) or not 0 < len(text.strip()) <= 1500):
            raise Failure(400, "bad_text")
        if route == ASSESS:
            if req.get("targetType") not in CATEGORY or any(c in text for c in "[]\r\n"):
                raise Failure(400, "bad_target")
            _, pcm = wav_bytes(req["audio"])
            if not any(pcm):
                return dict(status="INVALID", detail="录音无声", words=[])
            return assess(text, req["targetType"], pcm)
        if route == TRANSCRIBE:
            return transcribe(req)
        if route == TRANSLATE:
            return translate(text)
        raise Failure(404, "unknown_path")
    except Failure:
        raise
    except ImportError:
        raise Failure(503, "missing_dependency") from None
    except urllib.error.HTTPError as exc:
        raise Failure(403 if exc.code in (401, 403) else 502, "provider_http") from None
    except TimeoutError:
        raise Failure(504, "timeout") from None
    except Exception:
        # Never include a signed provider URL, response contents or audio in errors.
        raise Failure(502, "provider_error") from None
