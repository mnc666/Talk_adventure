"""Private development gateway. Use adb reverse to reach it from a USB device."""
import hashlib
import io
import json
import threading
import time
import uuid
from collections import deque
from concurrent.futures import Future
from email import policy
from email.parser import BytesParser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from PIL import Image

import vision
import xfyun
from vision import Failure

MAX_BYTES = 5 * 1024 * 1024
ROUTE = "/v1/explorations/describe"


def parse_request(content_type, body):
    if not content_type.startswith("multipart/form-data;") or len(content_type) > 256:
        raise Failure(400, "bad_multipart")
    message = BytesParser(policy=policy.default).parsebytes(
        ("Content-Type: " + content_type + "\r\n\r\n").encode() + body)
    if message.defects or not message.is_multipart():
        raise Failure(400, "bad_multipart")
    fields = {}
    for part in message.iter_parts():
        name = part.get_param("name", header="content-disposition")
        if name not in {"image", "level", "clientRequestId"} or name in fields or part.is_multipart():
            raise Failure(400, "bad_field")
        if name == "image" and part.get_content_type() != "image/jpeg":
            raise Failure(415, "bad_image")
        fields[name] = part.get_payload(decode=True)
    try:
        level = fields["level"].decode("ascii")
        request_id = str(uuid.UUID(fields["clientRequestId"].decode("ascii")))
        jpeg = fields["image"]
        if level not in vision.LEVELS:
            raise ValueError()
    except (KeyError, ValueError, AttributeError):
        raise Failure(400, "bad_field") from None
    return request_id, level, clean_jpeg(jpeg)


def clean_jpeg(jpeg):
    if not 4 <= len(jpeg) <= MAX_BYTES:
        raise Failure(413, "image_too_large")
    try:
        with Image.open(io.BytesIO(jpeg), formats=["JPEG"]) as image:
            if min(image.size) < 12 or max(image.size) > 2048:
                raise Failure(400, "bad_dimensions")
            image.load()
            # Do not forward metadata, thumbnails or data appended after the JPEG.
            stream = io.BytesIO()
            image.convert("RGB").save(stream, "JPEG", quality=94)
    except (OSError, ValueError, Image.DecompressionBombError):
        raise Failure(415, "bad_image") from None
    return stream.getvalue()


class Gateway:
    """Single-user quota. Cache only request fingerprints and successful text, in RAM."""
    def __init__(self, provider, limit=20, deadline=60):
        self.provider, self.limit = provider, limit
        self.deadline = deadline
        self.lock = threading.Lock()
        self.cache, self.active, self.calls = {}, set(), deque()

    def generate(self, request_id, level, jpeg):
        fingerprint = hashlib.sha256(level.encode() + jpeg).digest()
        with self.lock:
            now = time.monotonic()
            self.cache = {k: v for k, v in self.cache.items() if v[0] > now}
            if request_id in self.cache:
                _, original, result = self.cache[request_id]
                if original != fingerprint:
                    raise Failure(409, "id_conflict")
                return result
            if request_id in self.active:
                raise Failure(409, "in_progress")
            while self.calls and self.calls[0] <= now - 3600:
                self.calls.popleft()
            if len(self.calls) >= self.limit or len(self.active) >= 2:
                raise Failure(429, "rate_limited")
            self.calls.append(now)
            self.active.add(request_id)
        # urllib's timeout applies per socket operation. Return before Android's
        # 70 s read timeout even if connecting plus reading takes longer. Keep the
        # original ID reserved while the paid request is still in flight.
        response = Future()

        def finish():
            try:
                result = self.provider(jpeg, level)
            except Exception as exc:
                with self.lock:
                    self.active.discard(request_id)
                response.set_exception(exc)
                return
            with self.lock:
                # Polls must see the next order state. Cache the upload itself.
                if not (level == xfyun.TRANSCRIBE and request_id.endswith(":poll")
                        and result.get("status") == "PROCESSING"):
                    self.cache[request_id] = (time.monotonic() + 600, fingerprint, result)
                self.active.discard(request_id)
            response.set_result(result)

        try:
            threading.Thread(target=finish, daemon=True).start()
        except RuntimeError:
            with self.lock:
                self.active.discard(request_id)
            raise Failure(503, "worker_unavailable") from None
        try:
            return response.result(timeout=self.deadline)
        except TimeoutError:
            raise Failure(504, "timeout") from None


class Handler(BaseHTTPRequestHandler):
    def setup(self):
        super().setup()
        self.connection.settimeout(15)

    def log_message(self, *args):
        pass

    def reply(self, status, data):
        encoded = json.dumps(data, ensure_ascii=False).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(encoded)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(encoded)

    def do_GET(self):
        if self.path == "/health":
            self.reply(200, {"configured": vision.configured()})
        elif self.path == "/health/speech":
            self.reply(200, xfyun.health())
        else:
            self.reply(404, {"error": "unknown_path"})

    def do_POST(self):
        try:
            speech = self.path in xfyun.SERVICES
            if self.path != ROUTE and not speech:
                raise Failure(404, "unknown_path")
            if "Transfer-Encoding" in self.headers:
                raise Failure(400, "bad_length")
            size = int(self.headers.get("Content-Length", "0"))
            if not 0 < size <= (6 * 1024 * 1024 if speech else MAX_BYTES):
                raise Failure(413, "bad_length")
            body = self.rfile.read(size)
            if speech:
                if self.headers.get_content_type() != "application/json":
                    raise Failure(415, "expected_json")
                payload = json.loads(body)
                if not isinstance(payload, dict):
                    raise Failure(400, "bad_request")
                uid = str(uuid.UUID(str(payload.get("requestId"))))
                if self.path == xfyun.TRANSCRIBE and payload.get("orderId"):
                    uid += ":poll"
                self.reply(200, self.server.speech.generate(uid, self.path, body))
                return
            if len(body) != size:
                raise Failure(400, "truncated")
            args = parse_request(self.headers.get("Content-Type", ""), body)
            self.reply(200, self.server.gateway.generate(*args))
        except Failure as exc:
            self.reply(exc.status, {"error": exc.code})
        except (ValueError, TimeoutError):
            self.reply(400, {"error": "bad_request"})
        except ConnectionError:
            pass


def create_server(port=8787, provider=vision.describe):
    server = ThreadingHTTPServer(("127.0.0.1", port), Handler)
    server.gateway = Gateway(provider)
    server.speech = Gateway(xfyun.dispatch, limit=180, deadline=165)
    return server


if __name__ == "__main__":
    with create_server() as server:
        print("EnglishWei at http://127.0.0.1:8787 — vision configured:", vision.configured(), flush=True)
        server.serve_forever()
