"""Demucs source separation.

This wraps the pipeline that was originally validated by hand: run the Demucs CLI with the ``htdemucs`` model to get
vocals/drums/bass/other, then build ``instrumental.wav`` by summing the three
accompaniment stems and peak-normalising so the mix never clips.
"""
from __future__ import annotations

import logging
import shutil
import subprocess
import sys
import threading
import time
from pathlib import Path

import numpy as np
import soundfile as sf

from app.core.config import get_settings
from app.core.errors import InvalidAudioError, ProcessingError
from app.services import audio_service

log = logging.getLogger(__name__)

DEMUCS_STEMS = ("vocals", "drums", "bass", "other")
ACCOMPANIMENT_STEMS = ("drums", "bass", "other")
INSTRUMENTAL = "instrumental"

# Demucs is memory-hungry; run one separation at a time per service instance.
_separation_lock = threading.Lock()


def resolve_device() -> str:
    configured = get_settings().demucs_device
    if configured:
        return configured
    try:
        import torch

        return "cuda" if torch.cuda.is_available() else "cpu"
    except Exception:  # torch import problems surface later with a clear Demucs error
        return "cpu"


def build_instrumental(stem_dir: Path) -> Path:
    """Instrumental = drums + bass + other, scaled down only if the sum would clip."""
    drums, sr = sf.read(stem_dir / "drums.wav")
    bass, sr_bass = sf.read(stem_dir / "bass.wav")
    other, sr_other = sf.read(stem_dir / "other.wav")
    if not (sr == sr_bass == sr_other):
        raise ProcessingError("Accompaniment stems have different sample rates")
    length = min(len(drums), len(bass), len(other))
    instrumental = drums[:length] + bass[:length] + other[:length]
    instrumental = instrumental / max(1.0, float(np.max(np.abs(instrumental))))
    out = stem_dir / f"{INSTRUMENTAL}.wav"
    sf.write(out, instrumental, sr)
    return out


def run_demucs(input_path: Path, work_dir: Path, model: str, device: str, timeout: float) -> Path:
    """Run ``python -m demucs.separate`` and return the directory holding the 4 stems."""
    cmd = [sys.executable, "-m", "demucs.separate", "-n", model, "-d", device, "-o", str(work_dir), str(input_path)]
    log.info("Running Demucs: %s", " ".join(cmd))
    try:
        result = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)
    except subprocess.TimeoutExpired as exc:
        raise ProcessingError(f"Demucs timed out after {timeout / 60:.0f} minutes") from exc
    except OSError as exc:
        raise ProcessingError(f"Could not start Demucs: {exc}") from exc
    if result.returncode != 0:
        tail = (result.stderr or result.stdout or "").strip()[-600:]
        raise ProcessingError(f"Demucs failed (exit {result.returncode}): {tail}")

    stem_dir = work_dir / model / input_path.stem
    missing = [s for s in DEMUCS_STEMS if not (stem_dir / f"{s}.wav").is_file()]
    if missing:
        raise ProcessingError(f"Demucs finished but did not produce: {', '.join(missing)}")
    return stem_dir


def separate(input_relative: str, output_relative: str) -> dict:
    settings = get_settings()
    input_path = audio_service.resolve_storage_path(input_relative)
    audio_service.probe(input_path)  # validates size/duration/decodability before the expensive step

    output_dir = audio_service.resolve_storage_path(output_relative, must_exist=False)
    if output_dir == settings.storage_root:
        # The output directory is deleted on failure: it must never be the storage root itself.
        raise InvalidAudioError("output_dir must be a subdirectory of the storage root")
    work_dir = output_dir / ".work"
    device = resolve_device()

    if not _separation_lock.acquire(timeout=settings.separation_timeout_seconds):
        raise ProcessingError("Timed out waiting for another separation to finish")
    started = time.monotonic()
    try:
        output_dir.mkdir(parents=True, exist_ok=True)
        shutil.rmtree(work_dir, ignore_errors=True)
        stem_dir = run_demucs(input_path, work_dir, settings.demucs_model, device,
                              settings.separation_timeout_seconds)
        for stem in DEMUCS_STEMS:
            shutil.move(str(stem_dir / f"{stem}.wav"), str(output_dir / f"{stem}.wav"))
        build_instrumental(output_dir)
    except Exception:
        shutil.rmtree(output_dir, ignore_errors=True)
        raise
    finally:
        shutil.rmtree(work_dir, ignore_errors=True)
        _separation_lock.release()

    stems = []
    for name in (*DEMUCS_STEMS, INSTRUMENTAL):
        path = output_dir / f"{name}.wav"
        stems.append({
            "name": name,
            "path": audio_service.to_relative(path),
            "size_bytes": path.stat().st_size,
            "duration_seconds": round(sf.info(str(path)).duration, 3),
        })
    elapsed = round(time.monotonic() - started, 2)
    log.info("Separated %s in %.1fs on %s", input_relative, elapsed, device)
    return {"model": settings.demucs_model, "device": device, "processing_seconds": elapsed, "stems": stems}
