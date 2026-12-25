"""Audio file validation, decoding and descriptive analysis.

Decoding goes through FFmpeg so that every format the app accepts (MP3, WAV,
FLAC, OGG, M4A/AAC and browser WebM/Opus recordings) is handled uniformly.
"""
from __future__ import annotations

import json
import logging
import shutil
import subprocess
from dataclasses import dataclass
from pathlib import Path

import librosa
import numpy as np
import soundfile as sf

from app.core.config import get_settings
from app.core.errors import InvalidAudioError

log = logging.getLogger(__name__)

WAVEFORM_POINTS = 200
_SILENCE_FLOOR_DB = -120.0


@dataclass(frozen=True)
class AudioInfo:
    duration_seconds: float
    sample_rate: int
    channels: int
    codec: str | None


def resolve_storage_path(relative_path: str, *, must_exist: bool = True) -> Path:
    """Resolve a path relative to the shared storage root, refusing traversal outside it."""
    root = get_settings().storage_root
    candidate = Path(relative_path)
    if candidate.is_absolute():
        raise InvalidAudioError("Paths must be relative to the storage root")
    resolved = (root / candidate).resolve()
    if resolved != root and root not in resolved.parents:
        raise InvalidAudioError("Path escapes the storage root")
    if must_exist and not resolved.is_file():
        raise InvalidAudioError(
            f"File not found in shared storage: {relative_path} "
            "(both services must use the same MUCIX_STORAGE_ROOT)"
        )
    return resolved


def to_relative(path: Path) -> str:
    return path.resolve().relative_to(get_settings().storage_root).as_posix()


def ffmpeg_available() -> bool:
    return shutil.which(get_settings().ffmpeg_binary) is not None


def probe(path: Path) -> AudioInfo:
    """Read duration / sample rate / channels, validating that the file is decodable audio."""
    settings = get_settings()
    size = path.stat().st_size
    if size == 0:
        raise InvalidAudioError("Audio file is empty")
    if size > settings.max_input_bytes:
        raise InvalidAudioError(
            f"Audio file is too large ({size / 1_048_576:.0f} MB; limit "
            f"{settings.max_input_bytes / 1_048_576:.0f} MB)"
        )

    if shutil.which(settings.ffprobe_binary):
        info = _probe_with_ffprobe(path)
    else:
        info = _probe_with_soundfile(path)

    if info.duration_seconds <= 0:
        raise InvalidAudioError("Audio file has no playable duration")
    if info.duration_seconds > settings.max_duration_seconds:
        raise InvalidAudioError(
            f"Audio is too long ({info.duration_seconds / 60:.1f} min; limit "
            f"{settings.max_duration_seconds / 60:.0f} min)"
        )
    return info


def _probe_with_ffprobe(path: Path) -> AudioInfo:
    cmd = [
        get_settings().ffprobe_binary, "-v", "error", "-select_streams", "a:0",
        "-show_entries", "stream=codec_name,sample_rate,channels,duration:format=duration",
        "-of", "json", str(path),
    ]
    result = subprocess.run(cmd, capture_output=True, text=True, timeout=60)
    if result.returncode != 0:
        raise InvalidAudioError("File could not be read as audio: " + _tail(result.stderr))
    data = json.loads(result.stdout or "{}")
    streams = data.get("streams") or []
    if not streams:
        raise InvalidAudioError("File contains no audio stream")
    stream = streams[0]
    duration = stream.get("duration") or (data.get("format") or {}).get("duration")
    if duration in (None, "N/A"):
        # Browser WebM recordings often lack a duration header: measure by decoding.
        duration = _decoded_duration(path)
    return AudioInfo(
        duration_seconds=float(duration),
        sample_rate=int(stream.get("sample_rate") or 0),
        channels=int(stream.get("channels") or 0),
        codec=stream.get("codec_name"),
    )


def _probe_with_soundfile(path: Path) -> AudioInfo:
    try:
        info = sf.info(str(path))
    except Exception as exc:  # soundfile raises several error types
        raise InvalidAudioError(f"File could not be read as audio: {exc}") from exc
    return AudioInfo(info.duration, info.samplerate, info.channels, info.format.lower())


def _decoded_duration(path: Path) -> float:
    samples = decode(path, sample_rate=8000)
    return len(samples) / 8000.0


def _channel_count(path: Path) -> int:
    settings = get_settings()
    if not shutil.which(settings.ffprobe_binary):
        return 0
    try:
        return _probe_with_ffprobe(path).channels
    except InvalidAudioError:
        return 0


def decode(path: Path, sample_rate: int, *, start: float = 0.0, duration: float | None = None) -> np.ndarray:
    """Decode to mono float32 at ``sample_rate`` (optionally only a time window).

    Channels are averaged here rather than with FFmpeg's ``-ac 1``: FFmpeg's stereo
    downmix sums L and R at -3 dB each, which makes correlated stereo +3 dB louder
    than the source (a -1 dBFS song would decode to +2 dBFS).
    """
    settings = get_settings()
    if shutil.which(settings.ffmpeg_binary):
        channels = _channel_count(path)
        cmd = [settings.ffmpeg_binary, "-v", "error", "-nostdin"]
        if start > 0:
            cmd += ["-ss", f"{start:.3f}"]
        cmd += ["-i", str(path)]
        if duration is not None:
            cmd += ["-t", f"{duration:.3f}"]
        cmd += ["-vn"]
        if channels <= 0:
            cmd += ["-ac", "1"]  # unknown layout: let FFmpeg downmix
        cmd += ["-ar", str(sample_rate), "-f", "f32le", "-"]
        result = subprocess.run(cmd, capture_output=True, timeout=600)
        if result.returncode != 0:
            raise InvalidAudioError("Audio could not be decoded: " + _tail(result.stderr.decode(errors="replace")))
        samples = np.frombuffer(result.stdout, dtype=np.float32)
        if channels > 1:
            samples = samples[: len(samples) - len(samples) % channels].reshape(-1, channels).mean(axis=1)
        return samples.astype(np.float32, copy=True)
    try:
        y, _ = librosa.load(str(path), sr=sample_rate, mono=True, offset=start, duration=duration)
    except Exception as exc:
        raise InvalidAudioError(f"Audio could not be decoded (FFmpeg not installed): {exc}") from exc
    return y.astype(np.float32)


def to_db(value: float) -> float:
    return float(20 * np.log10(value)) if value > 0 else _SILENCE_FLOOR_DB


def waveform_peaks(y: np.ndarray, points: int = WAVEFORM_POINTS) -> list[float]:
    if y.size == 0:
        return [0.0] * points
    chunks = np.array_split(np.abs(y), points)
    peaks = np.array([c.max() if c.size else 0.0 for c in chunks])
    top = peaks.max()
    if top > 0:
        peaks = peaks / top
    return [round(float(p), 4) for p in peaks]


def analyze(relative_path: str) -> dict:
    """Duration, format, loudness, tempo estimate and waveform preview of a stored file."""
    path = resolve_storage_path(relative_path)
    info = probe(path)
    y = decode(path, sample_rate=22050)
    if y.size == 0:
        raise InvalidAudioError("Audio decoded to zero samples")

    rms = float(np.sqrt(np.mean(np.square(y))))
    peak = float(np.max(np.abs(y)))
    tempo = None
    try:
        if info.duration_seconds >= 5 and rms > 1e-4:
            bpm, _ = librosa.beat.beat_track(y=y, sr=22050)
            bpm = float(np.atleast_1d(bpm)[0])
            tempo = round(bpm, 1) if bpm > 0 else None
    except Exception as exc:  # tempo is optional; never fail the analysis for it
        log.warning("Tempo estimation failed for %s: %s", relative_path, exc)

    return {
        "duration_seconds": round(info.duration_seconds, 3),
        "sample_rate": info.sample_rate,
        "channels": info.channels,
        "codec": info.codec,
        "tempo_bpm": tempo,
        "rms_db": round(to_db(rms), 2),
        "peak_db": round(to_db(peak), 2),
        "waveform": waveform_peaks(y),
    }


def _tail(text: str, limit: int = 400) -> str:
    text = (text or "").strip()
    return text[-limit:] if text else "unknown error"
