"""Doubao Responses API and compatible Chat Completions adapters for the Android gateway."""
import base64
from collections import Counter
import json
import os
import re
import socket
import urllib.error
import urllib.parse
import urllib.request

from prompts import LEVELS, build_prompt

ARK_URL = "https://ark.cn-beijing.volces.com/api/v3/responses"
ARK_MODEL = "doubao-seed-evolving"
WORD = re.compile(r"[a-zA-Z]+(?:['’-][a-zA-Z]+)*")
HAN = re.compile(r"[\u3400-\u9fff]")


class Failure(Exception):
    def __init__(self, status, code):
        self.status, self.code = status, code
        super().__init__(code)


def field(value, limit):
    if not isinstance(value, str) or not 0 < len(value.strip()) <= limit:
        raise Failure(502, "invalid_description")
    return value.strip()


def validate(raw, level):
    if not isinstance(raw, dict):
        raise Failure(502, "invalid_description")
    if raw.get("unclear") is True:
        raise Failure(422, "unclear")
    en, zh = field(raw.get("english"), 1200), field(raw.get("chinese"), 1200)
    tokens = list(WORD.finditer(en))
    if (not 1 <= len(tokens) <= 160 or not HAN.search(zh)
            or re.search(r"[^a-zA-Z'’.,!?\s-]", en)):
        raise Failure(502, "invalid_description")

    def annotation(item, group):
        if not isinstance(item, dict):
            raise Failure(502, "invalid_description")
        text = field(item.get("text"), 160)
        n, order = len(WORD.findall(text)), item.get("occurrence")
        if (n < 2 if group else n != 1) or type(order) is not int or order < 1:
            raise Failure(502, "invalid_description")
        matches = [i for i in range(len(tokens) - n + 1) if
                   en[tokens[i].start():tokens[i + n - 1].end()].lower() == text.lower()]
        if len(matches) < order:
            raise Failure(502, "invalid_description")
        start = matches[order - 1]
        exact = en[tokens[start].start():tokens[start + n - 1].end()]
        if group and (re.search(r"[.,!?]", exact) or exact in re.split(r"[.!?]+\s*", en)):
            raise Failure(502, "invalid_description")
        result = {"text": exact, "occurrence": order}
        for key, limit in (("meaningZh", 100), ("lemma", 160), ("pos", 32), ("senseKey", 100)):
            result[key] = field(item.get(key), limit)
        if not HAN.search(result["meaningZh"]):
            raise Failure(502, "invalid_description")
        if not re.fullmatch(r"[a-z0-9]+(?:[-_ ][a-z0-9]+)*", result["senseKey"]):
            raise Failure(502, "invalid_description")
        return start, result

    words = raw.get("words")
    if not isinstance(words, list) or len(words) != len(tokens):
        raise Failure(502, "invalid_description")
    # Count repeated words locally. Reject shifted annotations instead of attaching a
    # later occurrence's meaning to the first occurrence of a homograph.
    occurrences = Counter()
    aligned = []
    for token, item in zip(tokens, words):
        if not isinstance(item, dict):
            raise Failure(502, "invalid_description")
        key = token.group().lower()
        occurrences[key] += 1
        entry = {"occurrence": occurrences[key], **item}
        index, parsed = annotation(entry, False)
        if index != len(aligned):
            raise Failure(502, "invalid_description")
        aligned.append(parsed)
    groups = {}
    if isinstance(raw.get("phrases"), list):
        for item in raw["phrases"][:32]:
            try:
                start, parsed = annotation(item, True)
                span = aligned[start:start + len(WORD.findall(parsed["text"]))]
                # Reject unfinished noun modifiers ("a red cup with"). Keep
                # reusable frames such as "a cup of" and "sits on".
                if (span[-1]["text"].lower() in {"with", "without"}
                        and span[-2]["pos"] == "noun"
                        and not any(word["pos"] == "verb" for word in span)):
                    continue
                groups[(start, len(parsed["text"]))] = parsed
            except Failure:
                continue  # A bad optional phrase must not block individual words.
    return dict(level=level, english=en, chinese=zh, words=aligned, phrases=list(groups.values()))


def settings():
    endpoint = os.getenv("VISION_URL", ARK_URL).strip()
    try:
        url = urllib.parse.urlsplit(endpoint)
        if url.scheme != "https" or not url.hostname or url.username or url.query or url.fragment:
            return None
    except ValueError:
        return None
    # Never forward a dedicated Ark credential to a custom URL.
    if endpoint == ARK_URL:
        key = os.getenv("ARK_API_KEY", "")
        if not key and os.getenv("VISION_URL"):
            key = os.getenv("VISION_API_KEY", "")
        model = os.getenv("VISION_MODEL", ARK_MODEL)
    else:
        key, model = os.getenv("VISION_API_KEY", ""), os.getenv("VISION_MODEL", "")
    if not key.strip() or not model.strip():
        return None
    return endpoint, model.strip(), key.strip()


def configured():
    return settings() is not None


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def payload_for(endpoint, model, jpeg, level):
    image = "data:image/jpeg;base64," + base64.b64encode(jpeg).decode("ascii")
    prompt = build_prompt(level)
    if urllib.parse.urlsplit(endpoint).path.rstrip("/").endswith("/responses"):
        payload = {
            "model": model,
            "input": [{"role": "user", "content": [
                {"type": "input_image", "image_url": image},
                {"type": "input_text", "text": prompt},
            ]}],
            "store": False,
            "max_output_tokens": 4500,
        }
        if endpoint == ARK_URL and model == ARK_MODEL:
            payload["thinking"] = {"type": "disabled"}
        return payload
    return {
        "model": model,
        "messages": [{"role": "user", "content": [
            {"type": "text", "text": prompt},
            {"type": "image_url", "image_url": {"url": image}},
        ]}],
        "max_tokens": 5000,
    }


def response_text(envelope):
    if "output" in envelope:
        if envelope.get("status", "completed") != "completed":
            raise Failure(502, "incomplete_response")
        # A reasoning record may precede the final assistant message.
        return "".join(part["text"] for msg in envelope["output"]
                       if msg.get("type") == "message" and msg.get("role", "assistant") == "assistant"
                       for part in msg["content"] if part.get("type") == "output_text").strip()
    return envelope["choices"][0]["message"]["content"].strip()


def describe(jpeg, level):
    config = settings()
    if not config:
        raise Failure(503, "not_configured")
    endpoint, model, key = config
    payload = payload_for(endpoint, model, jpeg, level)
    req = urllib.request.Request(endpoint, json.dumps(payload, ensure_ascii=False).encode(), {
        "Authorization": "Bearer " + key,
        "Content-Type": "application/json",
    })
    try:
        with urllib.request.build_opener(NoRedirect()).open(req, timeout=55) as res:
            envelope = json.loads(res.read(512 * 1024))
        body = response_text(envelope)
        body = re.sub(r"^```(?:json)?\s*|\s*```$", "", body)
        return validate(json.loads(body), level)
    except urllib.error.HTTPError as exc:
        if exc.code in (401, 403):
            raise Failure(503, "provider_credentials") from None
        raise Failure(429 if exc.code == 429 else 502, "provider_error") from None
    except (TimeoutError, socket.timeout):
        raise Failure(504, "timeout") from None
    except OSError:
        raise Failure(502, "provider_error") from None
    except (ValueError, KeyError, IndexError, AttributeError, TypeError):
        raise Failure(502, "invalid_description") from None
