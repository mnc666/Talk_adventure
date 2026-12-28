"""Compatibility adapter for the desktop test gateway and Android's shared prompts."""
from pathlib import Path

RAW = Path(__file__).resolve().parents[1] / "englishwei" / "src" / "main" / "res" / "raw"


def read_part(name):
    return (RAW / f"vision_{name}.txt").read_text(encoding="utf-8").strip()


TASK = read_part("task")
FORMAT = read_part("format")
LEVELS = {key: read_part(key.lower()) for key in ("BASIC", "INTERMEDIATE", "ADVANCED")}
PARTIAL_VIEW = read_part("partial_view")


def build_prompt(level):
    return "\n\n".join((TASK, FORMAT, "本次英文写作要求\n" + LEVELS[level], PARTIAL_VIEW))
