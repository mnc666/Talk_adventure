"""Internal-only supplier bridge. Run one uvicorn worker behind the .NET gateway."""
import asyncio
import base64
import binascii
import hmac
import json
import os
from pathlib import Path

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse

import vision
import xfyun
from server import clean_jpeg

app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
slots = asyncio.Semaphore(3)
uploads = asyncio.Semaphore(1)
routes = {"ASSESS": xfyun.ASSESS, "ASR": xfyun.TRANSCRIBE, "LINE": xfyun.TRANSLATE,
          "TRANSLATE": xfyun.TRANSLATE}
MAX_BODY = 7_000_000

# Docker secrets mounted only in this service, with no values printed on failure.
for name in ("AdapterSecret", "ARK_API_KEY", "XFYUN_APP_ID", "XFYUN_API_KEY", "XFYUN_API_SECRET",
             *(f"XFYUN_{svc}_{k}" for svc in ("ISE", "ASR", "ITS") for k in ("APP_ID", "API_KEY", "API_SECRET"))):
    p = Path("/run/secrets") / name
    if p.is_file():
        os.environ[name] = p.read_text(encoding="utf8").strip()


def execute(kind, body):
    if kind == "VISION":
        try:
            req = json.loads(body)
            if set(req) != {"level", "image"} or req["level"] not in vision.LEVELS:
                raise ValueError
            jpeg = clean_jpeg(base64.b64decode(req["image"], validate=True))
        except (ValueError, TypeError, binascii.Error, KeyError):
            raise vision.Failure(400, "bad_image") from None
        return vision.describe(jpeg, req["level"])
    return xfyun.dispatch(body, routes[kind])


@app.get("/health")
async def health():
    return {"ok": True}


@app.post("/internal/{kind}")
async def run(kind: str, request: Request):
    secret = os.getenv("AdapterSecret", "").strip()
    supplied = request.headers.get("authorization", "").encode()
    if len(secret) < 32 or not hmac.compare_digest(supplied, ("Bearer " + secret).encode()):
        return JSONResponse({"error": "forbidden"}, 403)
    if kind == "CAPTION_STATUS":
        flags = xfyun.health()
        return {"asr": flags["ASR"], "translation": flags["ITS"]}
    if kind not in routes and kind != "VISION":
        return JSONResponse({"error": "unknown"}, 404)
    if slots.locked() or (kind == "ASR" and uploads.locked()):
        return JSONResponse({"error": "busy"}, 429)
    async with slots:
        body = bytearray()
        async for chunk in request.stream():
            if len(chunk) + len(body) > MAX_BODY:
                return JSONResponse({"error": "size"}, 413)
            body.extend(chunk)
        try:
            if kind == "ASR":
                async with uploads:
                    return await asyncio.to_thread(execute, kind, body)
            return await asyncio.to_thread(execute, kind, body)
        except vision.Failure as error:
            if kind == "ASSESS" and error.status == 503 and error.code in ("missing_ise", "missing_dependency"):
                return JSONResponse({"error": "ASSESS_NOT_CONFIGURED"}, 503)
            return JSONResponse({"error": "adapter_rejected"}, error.status)
        except Exception:
            return JSONResponse({"error": "provider_unavailable"}, 502)
