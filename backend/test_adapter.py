import base64
import io
import json
import os
import unittest
from unittest.mock import patch

from fastapi.testclient import TestClient
from PIL import Image

import adapter


class AdapterTests(unittest.TestCase):
    def setUp(self):
        self.client = TestClient(adapter.app)
        self.headers = {"Authorization": "Bearer " + "x" * 32}

    def test_no_access_by_default(self):
        with patch.dict(os.environ, {}, clear=True):
            self.assertEqual(403, self.client.post("/internal/ASR", headers=self.headers).status_code)
        self.assertEqual(403, self.client.post("/internal/VISION").status_code)

    @patch.dict(os.environ, {"AdapterSecret": "x" * 32})
    def test_mask_reencoded_and_debug_endpoints_not_routed(self):
        data = io.BytesIO()
        Image.new("RGB", (48, 48), "red").save(data, "JPEG")
        req = {"level": "BASIC", "image": base64.b64encode(data.getvalue() + b"secretEXIF").decode()}
        with patch("adapter.vision.describe", return_value={"ok": True}) as mock:
            r = self.client.post("/internal/VISION", json=req, headers=self.headers)
            self.assertEqual(200, r.status_code)
            self.assertNotIn(b"secretEXIF", mock.call_args[0][0])
        self.assertEqual(404, self.client.post("/v1/explorations/describe", json=req).status_code)

    @patch.dict(os.environ, {"AdapterSecret": "x" * 32})
    def test_private_errors(self):
        with patch("adapter.xfyun.dispatch", side_effect=RuntimeError("private_body")):
            r = self.client.post("/internal/LINE", json={"english":"my voice"}, headers=self.headers)
            self.assertEqual(502, r.status_code)
            self.assertNotIn("private", r.text)

    @patch.dict(os.environ, {"AdapterSecret": "x" * 32}, clear=True)
    def test_only_missing_assessment_setup_is_reported(self):
        for kind, status, reason, public in (
            ("ASSESS", 503, "missing_ise", "ASSESS_NOT_CONFIGURED"),
            ("ASSESS", 503, "missing_dependency", "ASSESS_NOT_CONFIGURED"),
            ("ASSESS", 503, "private_error", "adapter_rejected"),
            ("ASSESS", 403, "ise_auth", "adapter_rejected"),
            ("ASSESS", 504, "timeout", "adapter_rejected"),
            ("ASR", 503, "missing_dependency", "adapter_rejected"),
        ):
            with self.subTest(kind=kind, reason=reason), patch(
                "adapter.xfyun.dispatch", side_effect=adapter.vision.Failure(status, reason)
            ):
                result = self.client.post("/internal/" + kind, json={}, headers=self.headers)
                self.assertEqual(status, result.status_code)
                self.assertEqual({"error": public}, result.json())
