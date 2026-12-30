"""Caption checks run in process with synthetic configuration and no provider traffic."""
import base64
import io
import os
import unittest
import urllib.parse
import wave
from unittest.mock import patch

from fastapi.testclient import TestClient

import adapter
import xfyun


def configured(service):
    return {"XFYUN_" + service + "_" + name: "fixture" for name in ("APP_ID", "API_KEY", "API_SECRET")}


class CaptionStatusTests(unittest.TestCase):
    def setUp(self):
        self.client = TestClient(adapter.app)
        self.addCleanup(self.client.close)
        self.secret = "fixture-" * 5
        self.path = "/internal/CAPTION_STATUS"
        self.headers = {"Authorization": "Bearer " + self.secret}

    def test_auth_precedes_configuration_lookup(self):
        with patch.dict(os.environ, {"AdapterSecret": self.secret}, clear=True), patch("xfyun.health") as health:
            self.assertEqual(self.client.post(self.path, json={}).status_code, 403)
            health.assert_not_called()

    def test_independent_flags_never_contact_providers_or_disclose_other_configuration(self):
        for asr in (True, False):
            for translation in (True, False):
                env = {"AdapterSecret": self.secret, **configured("ISE")}
                if asr:
                    env.update(configured("ASR"))
                if translation:
                    env.update(configured("ITS"))
                with self.subTest(asr=asr, translation=translation), patch.dict(os.environ, env, clear=True), \
                        patch("xfyun.post") as post, patch("xfyun.dispatch") as dispatch:
                    result = self.client.post(self.path, headers=self.headers, json={})
                    self.assertEqual(result.status_code, 200)
                    self.assertEqual(result.json(), {"asr": asr, "translation": translation})
                    post.assert_not_called()
                    dispatch.assert_not_called()

    def test_incomplete_setup_does_not_advertise_transcription(self):
        env = {"AdapterSecret": self.secret, **configured("ASR"), **configured("ITS")}
        env["XFYUN_ASR_API_SECRET"] = " "
        with patch.dict(os.environ, env, clear=True):
            result = self.client.post(self.path, headers=self.headers, json={})
            self.assertEqual(result.json(), {"asr": False, "translation": True})

    def test_upload_requests_unsmoothed_speech_and_poll_only_carries_ticket(self):
        data = io.BytesIO()
        with wave.open(data, "wb") as stream:
            stream.setparams((1, 2, 16000, 0, "NONE", ""))
            stream.writeframes(b"\x01\x01" * 1600)
        with patch.dict(os.environ, configured("ASR"), clear=True), patch("xfyun.post") as post:
            post.return_value = {"code": 0, "content": {"orderId": "fixture"}}
            ticket = xfyun.transcribe({"audio": base64.b64encode(data.getvalue()).decode()})
            url = post.call_args.args[0]
            params = urllib.parse.parse_qs(urllib.parse.urlsplit(url).query)
            self.assertEqual(params["eng_smoothproc"], ["false"])
            self.assertEqual(params["eng_colloqproc"], ["false"])
            self.assertEqual(params["language"], ["autodialect"])
            post.return_value = {"code": 0, "content": {"orderInfo": {"status": 3}}}
            self.assertEqual(xfyun.transcribe(ticket), ticket)
            url, body, _ = post.call_args.args
            self.assertEqual(body, b"{}")
            self.assertNotIn("eng_smoothproc", url)
            self.assertNotIn("eng_colloqproc", url)


if __name__ == "__main__":
    unittest.main()
