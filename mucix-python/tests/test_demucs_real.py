"""Real Demucs separation — nothing in this module is stubbed.

The fixture song (``tests/synth.py``) is separated once per module through the
actual ``/api/v1/separate`` endpoint and the stems are compared with the known
sources that were mixed into it. The first run downloads the ``htdemucs``
weights; deselect with ``-m "not demucs"`` when offline.
"""
from __future__ import annotations

import importlib.util

import numpy as np
import pytest
import soundfile as sf
from fastapi.testclient import TestClient

from app.core.config import get_settings
from tests import synth

pytestmark = [
    pytest.mark.demucs,
    pytest.mark.skipif(importlib.util.find_spec("demucs") is None, reason="demucs is not installed"),
]

STEMS = ["vocals", "drums", "bass", "other", "instrumental"]


def _mono(path):
    y, sr = sf.read(str(path))
    return (y.mean(axis=1) if y.ndim == 2 else y), sr


def _corr(a, b):
    n = min(len(a), len(b))
    return float(np.corrcoef(a[:n], b[:n])[0, 1])


@pytest.fixture(scope="module")
def separated(tmp_path_factory):
    root = tmp_path_factory.mktemp("storage")
    paths = synth.write_song(root / "uploads")
    with pytest.MonkeyPatch.context() as mp:
        mp.setenv("MUCIX_STORAGE_ROOT", str(root))
        mp.setenv("DEMUCS_DEVICE", "cpu")
        get_settings.cache_clear()
        from app.main import app

        with TestClient(app) as client:
            response = client.post("/api/v1/separate",
                                   json={"input_path": "uploads/song.wav", "output_dir": "stems/1/1"})
        get_settings.cache_clear()
    assert response.status_code == 200, response.text
    return {"root": root, "body": response.json(), "sources": paths}


def test_response_lists_all_five_stems_in_shared_storage(separated):
    body, root = separated["body"], separated["root"]
    assert body["model"] == "htdemucs"
    assert body["device"] == "cpu"
    assert body["processing_seconds"] > 0
    assert [s["name"] for s in body["stems"]] == STEMS
    for stem in body["stems"]:
        assert stem["path"] == f"stems/1/1/{stem['name']}.wav"
        path = root / stem["path"]
        assert path.is_file()
        assert stem["size_bytes"] == path.stat().st_size
        assert stem["duration_seconds"] == pytest.approx(synth.DURATION, abs=0.05)
    # Demucs' scratch directory is removed; only the five stems remain
    assert sorted(p.name for p in (root / "stems/1/1").iterdir()) == sorted(f"{s}.wav" for s in STEMS)


def test_stems_are_stereo_full_length_audio(separated):
    root = separated["root"]
    for name in STEMS:
        info = sf.info(str(root / f"stems/1/1/{name}.wav"))
        assert info.samplerate == synth.SR
        assert info.channels == 2
        assert info.frames == pytest.approx(synth.DURATION * synth.SR, abs=10)


def test_vocals_stem_contains_the_voice_and_not_the_band(separated):
    root, src = separated["root"], separated["sources"]
    vocals, _ = _mono(root / "stems/1/1/vocals.wav")
    voice, _ = _mono(src["voice_source"])
    band = _mono(src["bass_source"])[0] + _mono(src["drums_source"])[0]
    assert _corr(vocals, voice) > 0.95
    assert abs(_corr(vocals, band)) < 0.1


def test_bass_and_drums_stems_track_their_sources(separated):
    root, src = separated["root"], separated["sources"]
    voice, _ = _mono(src["voice_source"])
    bass, _ = _mono(root / "stems/1/1/bass.wav")
    drums, _ = _mono(root / "stems/1/1/drums.wav")
    assert _corr(bass, _mono(src["bass_source"])[0]) > 0.8
    assert abs(_corr(bass, voice)) < 0.1
    # Demucs moves part of the synthetic kick into "bass"; the hi-hats stay in "drums"
    assert _corr(drums, _mono(src["drums_source"])[0]) > 0.1
    assert abs(_corr(drums, voice)) < 0.05


def test_instrumental_is_drums_plus_bass_plus_other_without_vocals(separated):
    root, src = separated["root"], separated["sources"]
    stem = lambda name: sf.read(str(root / f"stems/1/1/{name}.wav"))[0]  # noqa: E731
    expected = stem("drums") + stem("bass") + stem("other")
    expected = expected / max(1.0, float(np.max(np.abs(expected))))
    instrumental = stem("instrumental")
    assert instrumental.shape == expected.shape
    np.testing.assert_allclose(instrumental, expected, atol=2e-4)  # 16-bit quantisation

    instrumental_mono = instrumental.mean(axis=1)
    band = _mono(src["bass_source"])[0] + _mono(src["drums_source"])[0]
    assert _corr(instrumental_mono, band) > 0.95
    assert abs(_corr(instrumental_mono, _mono(src["voice_source"])[0])) < 0.1


def test_perfect_singer_scores_high_against_the_separated_vocals(separated):
    """Evaluation runs on the real stem, so separation and evaluation agree end to end."""
    from app.services import evaluation_service

    root = separated["root"]
    with pytest.MonkeyPatch.context() as mp:
        mp.setenv("MUCIX_STORAGE_ROOT", str(root))
        get_settings.cache_clear()
        good = evaluation_service.evaluate("uploads/voice.wav", "stems/1/1/vocals.wav", 0.0)
        full_mix = evaluation_service.evaluate("uploads/song.wav", "stems/1/1/vocals.wav", 0.0)
        get_settings.cache_clear()
    assert good["overall_score"] > 85
    assert good["scores"]["pitch_accuracy"] > 90
    # Singing along is not the same as playing the whole mix into the microphone
    assert full_mix["scores"]["pitch_accuracy"] < good["scores"]["pitch_accuracy"] - 20


# --------------------------------------------------------------------------- real failures


@pytest.fixture()
def song(storage):
    synth.write_song(storage / "uploads")
    return "uploads/song.wav"


def test_unknown_model_fails_with_demucs_error_and_cleans_up(storage, song, monkeypatch):
    monkeypatch.setenv("DEMUCS_MODEL", "no_such_model")
    get_settings.cache_clear()
    from app.main import app

    with TestClient(app) as client:
        response = client.post("/api/v1/separate", json={"input_path": song, "output_dir": "stems/5/5"})
    assert response.status_code == 500
    assert "Demucs failed" in response.json()["detail"]
    assert not (storage / "stems/5/5").exists()


def test_demucs_timeout_is_reported_and_cleans_up(storage, song, monkeypatch):
    monkeypatch.setenv("MUCIX_SEPARATION_TIMEOUT_SECONDS", "1")
    get_settings.cache_clear()
    from app.main import app

    with TestClient(app) as client:
        response = client.post("/api/v1/separate", json={"input_path": song, "output_dir": "stems/6/6"})
    assert response.status_code == 500
    assert "timed out" in response.json()["detail"]
    assert not (storage / "stems/6/6").exists()
