import numpy as np
import pytest
import soundfile as sf

from app.core.errors import ProcessingError
from app.services import separation_service
from tests.conftest import SR, melody, write_wav


def _fake_stems(stem_dir, length=SR * 2):
    rng = np.random.default_rng(0)
    for name in separation_service.DEMUCS_STEMS:
        write_wav(stem_dir / f"{name}.wav", (rng.standard_normal((length, 2)) * 0.1).astype(np.float32))


def test_instrumental_is_sum_of_accompaniment(storage):
    stem_dir = storage / "stems"
    _fake_stems(stem_dir)
    separation_service.build_instrumental(stem_dir)
    drums, _ = sf.read(stem_dir / "drums.wav")
    bass, _ = sf.read(stem_dir / "bass.wav")
    other, _ = sf.read(stem_dir / "other.wav")
    instrumental, sr = sf.read(stem_dir / "instrumental.wav")
    assert sr == SR
    # Below full scale the instrumental is exactly the sum (within 16-bit quantisation)
    np.testing.assert_allclose(instrumental, drums + bass + other, atol=2e-4)


def test_instrumental_is_normalised_when_sum_clips(storage):
    stem_dir = storage / "loud"
    loud = np.full((SR, 2), 0.6, dtype=np.float32)
    for name in separation_service.ACCOMPANIMENT_STEMS:
        write_wav(stem_dir / f"{name}.wav", loud)
    separation_service.build_instrumental(stem_dir)
    instrumental, _ = sf.read(stem_dir / "instrumental.wav")
    assert np.max(np.abs(instrumental)) <= 1.0
    assert np.max(np.abs(instrumental)) == pytest.approx(1.0, abs=1e-3)


def test_separate_endpoint_with_stubbed_demucs(client, storage, monkeypatch):
    write_wav(storage / "uploads" / "song.wav", melody([220, 330] * 3))

    def fake_demucs(input_path, work_dir, model, device, timeout):
        stem_dir = work_dir / model / input_path.stem
        _fake_stems(stem_dir)
        return stem_dir

    monkeypatch.setattr(separation_service, "run_demucs", fake_demucs)
    response = client.post("/api/v1/separate", json={"input_path": "uploads/song.wav", "output_dir": "stems/1/1"})
    assert response.status_code == 200, response.text
    body = response.json()
    assert [s["name"] for s in body["stems"]] == ["vocals", "drums", "bass", "other", "instrumental"]
    for stem in body["stems"]:
        assert (storage / stem["path"]).is_file()
        assert stem["path"].startswith("stems/1/1/")
    assert not (storage / "stems" / "1" / "1" / ".work").exists()


def test_separate_failure_returns_error_and_cleans_up(client, storage, monkeypatch):
    write_wav(storage / "uploads" / "song.wav", melody([220] * 4))

    def failing_demucs(*args, **kwargs):
        raise ProcessingError("Demucs failed (exit 1): out of memory")

    monkeypatch.setattr(separation_service, "run_demucs", failing_demucs)
    response = client.post("/api/v1/separate", json={"input_path": "uploads/song.wav", "output_dir": "stems/9/9"})
    assert response.status_code == 500
    assert "out of memory" in response.json()["detail"]
    assert not (storage / "stems" / "9" / "9").exists()


def test_separate_rejects_invalid_input(client, storage):
    (storage / "uploads").mkdir()
    (storage / "uploads" / "bad.mp3").write_text("nope")
    response = client.post("/api/v1/separate", json={"input_path": "uploads/bad.mp3", "output_dir": "stems/2/2"})
    assert response.status_code == 422

