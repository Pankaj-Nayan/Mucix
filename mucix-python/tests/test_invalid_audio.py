"""Invalid input reaching the real endpoints (no stubs): every case must be a clean 422."""
from __future__ import annotations

import struct

import numpy as np
import pytest

from app.core.config import get_settings
from tests.conftest import melody, write_wav


def _post(client, path, body):
    return client.post(path, json=body)


def _riff_header_then_garbage(size=4096):
    """Passes the backend's magic-byte check (RIFF....WAVE) but is not decodable audio."""
    header = b"RIFF" + struct.pack("<I", size - 8) + b"WAVE" + b"junk" + struct.pack("<I", size - 20)
    return header + bytes(np.random.default_rng(3).integers(0, 256, size - len(header), dtype=np.uint8))


@pytest.mark.parametrize("endpoint,field", [
    ("/api/v1/analyze", "path"),
    ("/api/v1/separate", "input_path"),
])
def test_header_valid_but_corrupt_wav_is_rejected(client, storage, endpoint, field):
    (storage / "uploads").mkdir()
    (storage / "uploads" / "corrupt.wav").write_bytes(_riff_header_then_garbage())
    body = {field: "uploads/corrupt.wav"}
    if endpoint.endswith("separate"):
        body["output_dir"] = "stems/c/1"
    response = _post(client, endpoint, body)
    assert response.status_code == 422, response.text
    assert response.json()["detail"]
    assert not (storage / "stems" / "c").exists()


def test_truncated_wav_is_rejected(client, storage):
    write_wav(storage / "uploads" / "full.wav", melody([220] * 4))
    data = (storage / "uploads" / "full.wav").read_bytes()
    (storage / "uploads" / "truncated.wav").write_bytes(data[:30])
    response = _post(client, "/api/v1/analyze", {"path": "uploads/truncated.wav"})
    assert response.status_code == 422


def test_text_file_renamed_to_mp3_is_rejected_by_separation(client, storage):
    (storage / "uploads").mkdir()
    (storage / "uploads" / "notes.mp3").write_text("these are my lyrics, not audio")
    response = _post(client, "/api/v1/separate", {"input_path": "uploads/notes.mp3", "output_dir": "stems/t/1"})
    assert response.status_code == 422


def test_empty_file_is_rejected(client, storage):
    (storage / "uploads").mkdir()
    (storage / "uploads" / "empty.wav").write_bytes(b"")
    response = _post(client, "/api/v1/separate", {"input_path": "uploads/empty.wav", "output_dir": "stems/e/1"})
    assert response.status_code == 422
    assert "empty" in response.json()["detail"]


def test_missing_input_names_the_shared_storage_setting(client, storage):
    response = _post(client, "/api/v1/separate", {"input_path": "uploads/nope.wav", "output_dir": "stems/m/1"})
    assert response.status_code == 422
    assert "MUCIX_STORAGE_ROOT" in response.json()["detail"]


def test_audio_longer_than_limit_is_rejected_before_demucs(storage, monkeypatch):
    monkeypatch.setenv("MUCIX_MAX_DURATION_SECONDS", "2")
    get_settings.cache_clear()
    write_wav(storage / "uploads" / "long.wav", melody([220] * 6))
    from fastapi.testclient import TestClient

    from app.main import app

    with TestClient(app) as client:
        response = _post(client, "/api/v1/separate", {"input_path": "uploads/long.wav", "output_dir": "stems/l/1"})
    assert response.status_code == 422
    assert "too long" in response.json()["detail"]


@pytest.mark.parametrize("output_dir", ["../outside", ".", "stems/..", "/abs/dir"])
def test_output_directory_must_be_a_subdirectory_of_storage(client, storage, output_dir):
    write_wav(storage / "uploads" / "song.wav", melody([220] * 4))
    response = _post(client, "/api/v1/separate", {"input_path": "uploads/song.wav", "output_dir": output_dir})
    assert response.status_code == 422, response.text
    # The storage root itself (with the uploaded song) must never be touched
    assert (storage / "uploads" / "song.wav").is_file()


def test_evaluation_rejects_corrupt_recording(client, storage):
    write_wav(storage / "stems" / "vocals.wav", melody([220, 247, 262] * 4))
    (storage / "rec").mkdir()
    (storage / "rec" / "take.webm").write_bytes(b"\x1a\x45\xdf\xa3" + b"\x00" * 500)
    response = _post(client, "/api/v1/evaluate", {"recording_path": "rec/take.webm",
                                                  "reference_vocals_path": "stems/vocals.wav"})
    assert response.status_code == 422


def test_negative_offset_is_rejected(client, storage):
    response = _post(client, "/api/v1/evaluate", {"recording_path": "a.wav", "reference_vocals_path": "b.wav",
                                                  "offset_seconds": -1})
    assert response.status_code == 422
