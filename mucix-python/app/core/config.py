"""Service configuration, read from environment variables.

Run with ``uvicorn app.main:app --env-file ../.env`` to load the shared
repository-root ``.env`` used by the Spring Boot backend as well.
"""
from __future__ import annotations

import os
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path

_REPO_ROOT = Path(__file__).resolve().parents[3]


def _float_env(name: str, default: float) -> float:
    value = os.getenv(name, "").strip()
    return float(value) if value else default


@dataclass(frozen=True)
class Settings:
    storage_root: Path
    demucs_model: str
    demucs_device: str | None
    max_input_bytes: int
    max_duration_seconds: float
    separation_timeout_seconds: float
    ffmpeg_binary: str
    ffprobe_binary: str


@lru_cache
def get_settings() -> Settings:
    raw_root = os.getenv("MUCIX_STORAGE_ROOT", "").strip()
    storage_root = Path(raw_root) if raw_root else _REPO_ROOT / "storage"
    storage_root = storage_root.resolve()
    storage_root.mkdir(parents=True, exist_ok=True)
    device = os.getenv("DEMUCS_DEVICE", "").strip() or None
    return Settings(
        storage_root=storage_root,
        demucs_model=os.getenv("DEMUCS_MODEL", "htdemucs").strip() or "htdemucs",
        demucs_device=device,
        max_input_bytes=int(_float_env("MUCIX_MAX_INPUT_MB", 500) * 1024 * 1024),
        max_duration_seconds=_float_env("MUCIX_MAX_DURATION_SECONDS", 20 * 60),
        separation_timeout_seconds=_float_env("MUCIX_SEPARATION_TIMEOUT_SECONDS", 55 * 60),
        ffmpeg_binary=os.getenv("FFMPEG_BINARY", "ffmpeg"),
        ffprobe_binary=os.getenv("FFPROBE_BINARY", "ffprobe"),
    )
