"""Offline supplier fixtures. Run only on an isolated loopback test instance."""
import os
import io
import wave
import hmac
import json
import base64
import asyncio
from pathlib import Path
from fastapi import FastAPI, Request, HTTPException
from fastapi.responses import JSONResponse

app = FastAPI()
example = json.loads((Path(__file__).resolve().parents[1] / "englishwei/src/test/resources/scene.json").read_text("utf-8"))


@app.post("/internal/{kind}")
async def fixture(kind: str, req: Request):
    if not hmac.compare_digest(req.headers.get("authorization", ""), "Bearer " + os.environ["AdapterSecret"]):
        raise HTTPException(403)
    data = await req.json()
    if kind == "CAPTION_STATUS":
        assert data == {}
        return {"asr": True, "translation": False, "private": "must not reach clients"}
    await asyncio.sleep(0.15)
    if kind == "VISION":
        return {**example, "level": data["level"]}
    if kind == "ASSESS":
        if data["english"] == "fixture missing setup":
            return JSONResponse({"error": "ASSESS_NOT_CONFIGURED", "private": "hidden"}, 503)
        if data["english"] == "fixture temporary":
            return JSONResponse({"error": "private_error"}, 503)
        if data["english"] == "fixture timeout":
            raise HTTPException(504)
        if data["english"] == "fixture auth":
            raise HTTPException(403)
        with wave.open(io.BytesIO(base64.b64decode(data["audio"]))) as f:
            if not any(f.readframes(f.getnframes())):
                return {"status": "INVALID", "detail": "录音无声", "words": []}
        return {"status": "READY", "score": 66, "detail": "样本 · 音素 f 漏读",
                "words": [{"index": 1, "text": "coffee", "score": "66", "issues": ["音素 f 漏读"]}]}
    if kind == "ASR":
        if "orderId" not in data:
            return {"status": "PROCESSING", "orderId": "fixture-private-order", "nonce": "fixture-private-nonce"}
        assert "audio" not in data and data["nonce"] == "fixture-private-nonce"
        return {"status": "READY", "cues": [{"startMs": 280, "endMs": 1310, "english": "I love coffee."}]}
    if kind in ("LINE", "TRANSLATE"):
        return {"status": "READY", "chinese": "我爱咖啡。"}
    raise HTTPException(404)
