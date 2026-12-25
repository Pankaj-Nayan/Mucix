import numpy as np
import pytest

from app.core.errors import InvalidAudioError
from app.services import audio_service
from tests.conftest import melody, write_wav


def test_rejects_path_traversal(storage):
    with pytest.raises(InvalidAudioError, match="escapes"):
        audio_service.resolve_storage_path("../secret.wav")


def test_rejects_absolute_paths(storage):
    with pytest.raises(InvalidAudioError, match="relative"):
        audio_service.resolve_storage_path(str(storage / "a.wav"))


def test_missing_file_has_helpful_message(storage):
    with pytest.raises(InvalidAudioError, match="MUCIX_STORAGE_ROOT"):
        audio_service.resolve_storage_path("uploads/missing.wav")


def test_probe_rejects_non_audio(storage):
    fake = storage / "fake.mp3"
    fake.write_text("definitely not audio")
    with pytest.raises(InvalidAudioError):
        audio_service.probe(fake)


def test_probe_rejects_empty_file(storage):
    empty = storage / "empty.wav"
    empty.write_bytes(b"")
    with pytest.raises(InvalidAudioError, match="empty"):
        audio_service.probe(empty)


def test_analyze_reports_real_properties(storage):
    write_wav(storage / "song.wav", melody([220, 247, 262, 294] * 3))
    result = audio_service.analyze("song.wav")
    assert result["sample_rate"] == 22050
    assert result["channels"] == 1
    assert result["duration_seconds"] == pytest.approx(12 * 0.75, abs=0.05)
    assert len(result["waveform"]) == audio_service.WAVEFORM_POINTS
    assert max(result["waveform"]) == pytest.approx(1.0)
    assert result["peak_db"] <= 0


def test_stereo_decode_preserves_level(storage):
    """Regression: FFmpeg's -ac 1 made identical stereo channels 3 dB louder than the file."""
    mono = melody([220, 330] * 4) * 1.5  # peaks near 0.9
    write_wav(storage / "stereo.wav", np.stack([mono, mono], axis=1))
    decoded = audio_service.decode(storage / "stereo.wav", 22050)
    assert np.max(np.abs(decoded)) == pytest.approx(np.max(np.abs(mono)), abs=0.01)
    result = audio_service.analyze("stereo.wav")
    assert result["channels"] == 2
    assert result["peak_db"] == pytest.approx(20 * np.log10(np.max(np.abs(mono))), abs=0.1)
    assert result["peak_db"] < 0


def test_opposite_phase_stereo_averages_to_silence(storage):
    left = melody([262] * 6)
    write_wav(storage / "phase.wav", np.stack([left, -left], axis=1))
    assert np.max(np.abs(audio_service.decode(storage / "phase.wav", 16000))) < 1e-3


def test_decode_window(storage):
    write_wav(storage / "tone.wav", melody([440] * 10))
    path = storage / "tone.wav"
    window = audio_service.decode(path, 16000, start=1.0, duration=2.0)
    assert len(window) == pytest.approx(32000, abs=200)
    assert window.dtype == np.float32
