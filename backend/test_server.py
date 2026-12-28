import io
import base64
import json
import os
import threading
import unittest
import uuid
from contextlib import closing
from http.client import HTTPConnection
from pathlib import Path
from unittest.mock import patch
from urllib.error import HTTPError

from PIL import Image

import server
import vision
from prompts import build_prompt


def fixture():
    path = Path(__file__).resolve().parents[1] / "englishwei/src/test/resources/scene.json"
    return json.loads(path.read_text("utf-8"))


def multipart(request_id, image=None, level="BASIC"):
    if image is None:
        stream = io.BytesIO()
        Image.new("RGB", (48, 60), "#408070").save(stream, "JPEG", exif=b"Exif\x00\x00private")
        image = stream.getvalue() + b"hidden trailer"
    return b"".join([
        b'--test\r\nContent-Disposition: form-data; name="image"; filename="crop.jpg"\r\n'
        b'Content-Type: image/jpeg\r\n\r\n', image,
        b'\r\n--test\r\nContent-Disposition: form-data; name="level"\r\n\r\n', level.encode(),
        b'\r\n--test\r\nContent-Disposition: form-data; name="clientRequestId"\r\n\r\n',
        request_id.encode(), b'\r\n--test--\r\n',
    ])


class ContractTests(unittest.TestCase):
    def test_ark_responses_defaults_and_ordered_word_occurrences(self):
        raw = fixture()
        for word in raw["words"]:
            del word["occurrence"]
        text = json.dumps(raw, ensure_ascii=False)
        envelope = {"status": "completed", "output": [
            {"type": "reasoning", "summary": []},
            {"type": "message", "role": "assistant", "content": [
                {"type": "output_text", "text": text[:120]},
                {"type": "output_text", "text": text[120:]}
            ]},
        ]}
        with patch.dict(os.environ, {"ARK_API_KEY": "unit-test-only"}, clear=True), \
                patch("urllib.request.build_opener") as opener:
            opener.return_value.open.return_value = io.BytesIO(json.dumps(envelope).encode())
            self.assertEqual(vision.describe(b"crop", "BASIC"), fixture())
            request = opener.return_value.open.call_args.args[0]
            self.assertEqual(request.full_url, "https://ark.cn-beijing.volces.com/api/v3/responses")
            self.assertEqual(request.get_header("Authorization"), "Bearer unit-test-only")
            body = json.loads(request.data)
            self.assertEqual(body["model"], "doubao-seed-evolving")
            self.assertFalse(body["store"])
            image, prompt = body["input"][0]["content"]
            self.assertEqual(image, {"type": "input_image", "image_url": "data:image/jpeg;base64,Y3JvcA=="})
            self.assertEqual(prompt, {"type": "input_text", "text": build_prompt("BASIC")})
            self.assertNotIn("unit-test-only", str(body))

    def test_prompts_are_distinct_and_preserve_visual_constraints(self):
        prompts = {level: build_prompt(level) for level in vision.LEVELS}
        self.assertEqual(len(set(prompts.values())), 3)
        for level, prompt in prompts.items():
            self.assertIn(vision.LEVELS[level], prompt)
            for other in vision.LEVELS.keys() - {level}:
                self.assertNotIn(vision.LEVELS[other], prompt)
            for required in ("圈选图", "遮罩", "unclear", "简体中文", "occurrence", "senseKey"):
                self.assertIn(required, prompt)

    def test_no_wrong_provider_or_partial_response(self):
        with patch.dict(os.environ, {"ARK_API_KEY": "unit-test-only",
                                     "VISION_URL": "https://example.invalid/responses",
                                     "VISION_MODEL": "other"}, clear=True):
            self.assertFalse(vision.configured())
        with self.assertRaises(vision.Failure) as ctx:
            vision.response_text({"status": "incomplete", "output": []})
        self.assertEqual(ctx.exception.code, "incomplete_response")
        with patch.dict(os.environ, {"ARK_API_KEY": "unit-test-only"}, clear=True), \
                patch("urllib.request.build_opener") as opener:
            opener.return_value.open.side_effect = HTTPError(vision.ARK_URL, 401, "invalid", {}, None)
            with self.assertRaises(vision.Failure) as ctx:
                vision.describe(b"crop", "INTERMEDIATE")
            self.assertEqual(ctx.exception.code, "provider_credentials")
            self.assertEqual(opener.return_value.open.call_count, 1)

    def test_reject_wrong_word_order_and_invented_tokens(self):
        data = fixture()
        data["words"].reverse()
        with self.assertRaises(vision.Failure):
            vision.validate(data, "BASIC")
        data = fixture()
        data["english"] += " 室内。"
        with self.assertRaises(vision.Failure):
            vision.validate(data, "BASIC")
        with self.assertRaises(vision.Failure) as ctx:
            vision.validate({"unclear": True}, "BASIC")
        self.assertEqual(ctx.exception.status, 422)

    def test_missing_phrase_and_partial_matches_are_dropped(self):
        data = fixture()
        for bad in ("the cup", "cup of t", "cup of coffee", "cup"):
            data["phrases"].append(dict(data["phrases"][0], text=bad))
        self.assertEqual(vision.validate(data, "BASIC"), fixture())

    def test_drop_dangling_noun_modifier_keep_measure(self):
        data = fixture()
        data["english"] = "A cup with tea, a cup."
        data["words"][2].update(text="with", lemma="with")
        data["phrases"][0].update(text="A cup with", lemma="a cup with")
        result = vision.validate(data, "ADVANCED")
        self.assertEqual(result["phrases"], [])
        self.assertEqual(result["words"], data["words"])
        self.assertEqual(vision.validate(fixture(), "BASIC")["phrases"][0]["text"], "A cup of")

    def test_repeated_occurrences_and_invalid_output(self):
        data = fixture()
        data["words"][-1]["occurrence"] = 1
        for bad in (data, {"unclear": True}, {"english": "Cat"}, [], None):
            with self.assertRaises(vision.Failure):
                vision.validate(bad, "ADVANCED")

    def test_without_credentials_never_return_demo_text(self):
        with patch.dict(os.environ, {}, clear=True):
            with self.assertRaises(vision.Failure) as ctx:
                vision.describe(b"img", "BASIC")
            self.assertEqual(ctx.exception.status, 503)

    def test_provider_adapter_encodes_the_crop_and_applies_each_level(self):
        envelope = {"choices": [{"message": {"content": json.dumps(fixture())}}]}
        config = {"VISION_URL": "https://test.invalid/chat/completions",
                  "VISION_MODEL": "test-model", "VISION_API_KEY": "unit-test-only"}
        with patch.dict(os.environ, config, clear=True), patch("urllib.request.build_opener") as opener:
            for level in vision.LEVELS:
                opener.return_value.open.return_value = io.BytesIO(json.dumps(envelope).encode())
                self.assertEqual(vision.describe(b"crop", level)["level"], level)
                request = opener.return_value.open.call_args.args[0]
                self.assertEqual(request.get_header("Authorization"), "Bearer unit-test-only")
                payload = json.loads(request.data)
                prompt, picture = payload["messages"][0]["content"]
                self.assertIn(vision.LEVELS[level], prompt["text"])
                self.assertEqual(base64.b64decode(picture["image_url"]["url"].split(",")[1]), b"crop")
                self.assertNotIn("unit-test-only", str(payload))

    def test_retry_after_error_and_quota(self):
        calls = []

        def unreliable(image, level):
            calls.append(level)
            if len(calls) == 1:
                raise vision.Failure(504, "timeout")
            return fixture()

        gateway = server.Gateway(unreliable, limit=2)
        with self.assertRaises(vision.Failure):
            gateway.generate("1", "BASIC", b"photo")
        for _ in range(2):
            self.assertEqual(gateway.generate("1", "BASIC", b"photo"), fixture())
        with self.assertRaises(vision.Failure) as ctx:
            gateway.generate("2", "BASIC", b"photo")
        self.assertEqual(ctx.exception.status, 429)
        self.assertEqual(len(calls), 2)

    def test_deadline_reserves_id_and_late_success_is_reused(self):
        release = threading.Event()
        calls = []

        def slow_provider(image, level):
            calls.append(level)
            release.wait(2)
            return fixture()

        gateway = server.Gateway(slow_provider, deadline=0.05)
        try:
            with self.assertRaises(vision.Failure) as timeout:
                gateway.generate("same", "BASIC", b"crop")
            self.assertEqual(timeout.exception.status, 504)
            with self.assertRaises(vision.Failure) as active:
                gateway.generate("same", "BASIC", b"crop")
            self.assertEqual(active.exception.code, "in_progress")
        finally:
            release.set()
        for _ in range(100):
            with gateway.lock:
                if not gateway.active:
                    break
            threading.Event().wait(0.01)
        self.assertEqual(gateway.generate("same", "BASIC", b"crop"), fixture())
        self.assertEqual(calls, ["BASIC"])

    def test_http_roundtrip_scrubs_metadata_and_deduplicates(self):
        calls = []

        def provider(jpeg, level):
            calls.append(jpeg)
            return vision.validate(fixture(), level)

        with server.create_server(0, provider) as http:
            thread = threading.Thread(target=http.serve_forever, daemon=True)
            thread.start()

            def post(payload):
                with closing(HTTPConnection(*http.server_address, timeout=4)) as connection:
                    connection.request("POST", server.ROUTE, payload,
                                       {"Content-Type": "multipart/form-data; boundary=test"})
                    response = connection.getresponse()
                    return response.status, json.loads(response.read())
            try:
                key = str(uuid.uuid4())
                for _ in range(2):
                    self.assertEqual(post(multipart(key)), (200, fixture()))
                self.assertEqual(len(calls), 1)
                self.assertNotIn(b"private", calls[0])
                self.assertNotIn(b"hidden trailer", calls[0])
                self.assertEqual(post(multipart(key, level="ADVANCED"))[0], 409)
                self.assertEqual(post(multipart(key, level="OTHER"))[0], 400)
                self.assertEqual(post(multipart(key, b"bad jpeg"))[0], 415)
                self.assertEqual(post(multipart("invalid"))[0], 400)
            finally:
                http.shutdown()
                thread.join()


if __name__ == "__main__":
    unittest.main()
