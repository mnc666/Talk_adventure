"""Synthetic inputs exercise parsers only. These are not pronunciation assessments."""
import base64
import io
import json
import os
import threading
import unittest
import uuid
import wave
from http.client import HTTPConnection
from unittest.mock import patch

import server
import xfyun
from vision import Failure


def wave64(pcm=b"\x01\x01" * 1600):
    data = io.BytesIO()
    with wave.open(data, "wb") as w:
        w.setparams((1, 2, 16000, 0, "NONE", ""))
        w.writeframes(pcm)
    return base64.b64encode(data.getvalue()).decode()


class SpeechTests(unittest.TestCase):
    def test_english_phrase_and_sentence_use_chapter_summary(self):
        sample = b"""<xml_result><read_sentence is_rejected="false"><rec_paper>
        <read_chapter total_score="87.5" except_info="0"><sentence total_score="81">
        <word content="blue" total_score="91"/><word content="sky" dp_message="16"/>
        </sentence></read_chapter></rec_paper></read_sentence></xml_result>"""
        for kind in ("PHRASE", "SENTENCE"):
            with self.subTest(kind=kind):
                result = xfyun.parse_assessment(sample, xfyun.CATEGORY[kind])
                self.assertEqual((result["status"], result["score"]), ("READY", 88))
                self.assertEqual(result["words"][0]["score"], "91")
                self.assertEqual(result["words"][1]["issues"], ["漏读"])

    def test_english_rejection_wins_over_nested_score(self):
        for raw in (b'<read_sentence><rec_paper><read_chapter except_info="28676"/>'
                    b'</rec_paper></read_sentence>',
                    b'<read_sentence is_rejected="true"><read_chapter total_score="80"/></read_sentence>'):
            result = xfyun.parse_assessment(raw, "read_sentence")
            self.assertEqual(result["status"], "INVALID")
            self.assertNotIn("score", result)
            if b"28676" in raw:
                self.assertEqual(result["detail"], "朗读与目标不符")

    def test_only_one_valid_overall_score_is_accepted(self):
        for category, raw in (("read_word", b'<read_chapter total_score="98"/>'),
                              ("read_sentence", b'<read_word total_score="98"/>'),
                              ("read_sentence", b'<read_chapter except_info="0"><sentence total_score="80"/></read_chapter>'),
                              ("read_sentence", b'<read_sentence total_score="91"><read_chapter total_score="98"/></read_sentence>'),
                              ("read_sentence", b'<read_chapter total_score="invalid"/>')):
            with self.subTest(raw=raw), self.assertRaises(Failure) as failure:
                xfyun.parse_assessment(raw, category)
            self.assertEqual(failure.exception.status, 502)
        for kind in ("SENTENCE", "PASSAGE"):
            tag = xfyun.CATEGORY[kind]
            sample = f'<{tag} total_score="83"/>'.encode()
            self.assertEqual(xfyun.parse_assessment(sample, tag)["score"], 83)

    def test_phrase_stream_returns_chapter_score_in_one_request(self):
        from websockets.sync import client
        with patch("xfyun.credentials", return_value=("test", "key", "secret")), \
                patch.object(client, "connect") as connect, patch("xfyun.time.sleep"):
            sock = connect.return_value.__enter__.return_value
            xml = b'<xml_result><read_chapter><rec_paper><read_chapter total_score="81.2"/>' \
                  b'</rec_paper></read_chapter></xml_result>'
            sock.recv.return_value = json.dumps(dict(code=0, data=dict(status=2, data=xfyun.b64(xml))))
            body = json.dumps(dict(targetType="PHRASE", audio=wave64(), english="blue sky"))
            result = xfyun.dispatch(body, xfyun.ASSESS)
            connect.assert_called_once()
            first = json.loads(sock.send.call_args_list[0].args[0])["business"]
            self.assertEqual(first["category"], "read_sentence")
            self.assertEqual((result["status"], result["score"]), ("READY", 81))

    def test_evidence_only_no_fabricated_phone_substitutions(self):
        sample = b"""<xml_result><read_word><rec_paper><read_word total_score="67.4">
        <sentence><word content="coffee" total_score="67.4"><syll serr_msg="1">
        <phone content="k" dp_message="0"/><phone content="f" dp_message="16"/>
        </syll></word></sentence></read_word></rec_paper></read_word></xml_result>"""
        result = xfyun.parse_assessment(sample, "read_word")
        self.assertEqual(result["score"], 67)
        self.assertIn("第 1 音节", result["detail"])
        self.assertIn("音素 f 漏读", result["detail"])
        self.assertNotIn("音素 k", result["detail"])

    def test_no_score_for_invalid_noise_or_missing_data(self):
        for raw in [b'is_rejected="true"', b'except_info="28673"', b'except_info="28680"']:
            xml = b'<read_sentence total_score="0" ' + raw + b'/>'
            result = xfyun.parse_assessment(xml, "read_sentence")
            self.assertEqual(result["status"], "INVALID")
            self.assertNotIn("score", result)
        summary = xfyun.parse_assessment(b'<read_word total_score="7"/>', "read_word")
        self.assertEqual((summary["score"], summary["words"], summary["detail"]),
                         (7, [], "暂时没有具体错音信息"))
        with self.assertRaises(Failure):
            xfyun.parse_assessment(b"<!DOCTYPE xx><demo/>", "read_word")

    def test_wav_rejects_video_and_removes_metadata(self):
        with self.assertRaises(Failure):
            xfyun.wav_bytes(xfyun.b64(b"ftypmp42"))
        data = base64.b64decode(wave64()) + b"extra"
        clean, _ = xfyun.wav_bytes(xfyun.b64(data))
        self.assertNotIn(b"extra", clean)

    def test_transcript_follows_recorded_words_and_clock(self):
        part = {"st": {"bg": "1680", "ed": "3060",
                       "rt": [{"ws": [{"cw": [{"w": x}]} for x in ["I", "love", "it", "."]]}]}}
        result = xfyun.parse_cues({"lattice": [{"json_1best": json.dumps(part)}]})
        self.assertEqual(result["cues"], [{"startMs": 1680, "endMs": 3060, "english": "I love it."}])

    def test_order_reuses_nonce_without_uploading_again(self):
        with patch.dict(os.environ, {"XFYUN_APP_ID": "unit", "XFYUN_API_KEY": "unit",
                                     "XFYUN_API_SECRET": "unit"}, clear=True), patch("xfyun.post") as post:
            post.return_value = dict(code="000000", content=dict(orderId="abc123"))
            ticket = xfyun.transcribe({"audio": wave64()})
            self.assertEqual(post.call_args.args[1][:4], b"RIFF")
            post.return_value = dict(code=0, content=dict(orderInfo=dict(status=3)))
            result = xfyun.transcribe(ticket)
            url, body, _ = post.call_args.args
            self.assertEqual(body, b"{}")
            self.assertIn("signatureRandom=" + ticket["nonce"], url)
            self.assertEqual(result, ticket)

    def test_no_credentials_no_score_even_when_vision_key_exists(self):
        with patch.dict(os.environ, {"ARK_API_KEY": "unrelated"}, clear=True):
            with self.assertRaises(Failure) as err:
                xfyun.dispatch(json.dumps(dict(english="coffee", targetType="WORD", audio=wave64())), xfyun.ASSESS)
            self.assertEqual(err.exception.code, "missing_ise")

    def test_ise_stream_protocol_and_timeout(self):
        from websockets.sync import client
        with patch.dict(os.environ, {"XFYUN_APP_ID": "test", "XFYUN_API_KEY": "key",
                                     "XFYUN_API_SECRET": "secret"}, clear=True), \
                patch.object(client, "connect") as connect, patch("xfyun.time.sleep"):
            sock = connect.return_value.__enter__.return_value
            sock.recv.side_effect = TimeoutError()
            data = json.dumps(dict(targetType="WORD", audio=wave64(), english="coffee"))
            with self.assertRaises(Failure) as failed:
                xfyun.dispatch(data, xfyun.ASSESS)
            self.assertEqual(failed.exception.status, 504)
            frames = [json.loads(c.args[0]) for c in sock.send.call_args_list]
            self.assertEqual(frames[0]["business"]["text"], "\ufeff[word]\ncoffee")
            self.assertEqual(frames[-1]["business"]["aus"], 4)
            self.assertEqual(frames[-1]["data"]["status"], 2)
            self.assertEqual(frames[1]["business"]["aus"], 1)
            self.assertTrue(all("secret" not in str(f) for f in frames))

    def test_gateway_rejects_silence_preserves_null_score(self):
        with server.create_server(0) as http:
            thread = threading.Thread(target=http.serve_forever, daemon=True)
            thread.start()
            try:
                connection = HTTPConnection(*http.server_address, timeout=5)
                payload = dict(targetType="WORD", requestId=str(uuid.uuid4()), audio=wave64(bytes(6400)), english="coffee")
                connection.request("POST", xfyun.ASSESS, json.dumps(payload), {"Content-Type":"application/json"})
                res = connection.getresponse()
                self.assertEqual(res.status, 200)
                data = json.loads(res.read())
                self.assertEqual(data["status"], "INVALID")
                self.assertNotIn("score", data)
                connection.close()
            finally:
                http.shutdown()
                thread.join()
