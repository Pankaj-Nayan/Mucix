import numpy as np
import pytest
import soundfile as sf
from fastapi.testclient import TestClient

from app.core.config import get_settings

SR = 22050


@pytest.fixture()
def storage(tmp_path, monkeypatch):
    """Isolated storage root for each test."""
    monkeypatch.setenv("MUCIX_STORAGE_ROOT", str(tmp_path))
    get_settings.cache_clear()
    yield tmp_path
    get_settings.cache_clear()


@pytest.fixture()
def client(storage):
    from app.main import app

    with TestClient(app) as test_client:
        yield test_client


def melody(notes_hz, note_seconds=0.6, gap_seconds=0.15, sr=SR, harmonics=4):
    """Voice-like harmonic tones with short gaps between notes (phrase entries)."""
    parts = []
    for f0 in notes_hz:
        t = np.arange(int(note_seconds * sr)) / sr
        tone = sum((0.5 / k) * np.sin(2 * np.pi * f0 * k * t) for k in range(1, harmonics + 1))
        envelope = np.minimum(1, np.minimum(t, t[::-1]) / 0.03)
        parts.append(tone * envelope * 0.5)
        parts.append(np.zeros(int(gap_seconds * sr)))
    return np.concatenate(parts).astype(np.float32)


def write_wav(path, samples, sr=SR):
    path.parent.mkdir(parents=True, exist_ok=True)
    sf.write(str(path), samples, sr)
    return path
