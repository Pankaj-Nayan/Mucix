import numpy as np
import pytest

from tests.conftest import SR, melody, write_wav

NOTES = [220, 247, 262, 294, 330, 294, 262, 247] * 3  # ~18 s, 24 phrase entries


def _delay(samples, seconds):
    return np.concatenate([np.zeros(int(seconds * SR), dtype=np.float32), samples])


@pytest.fixture()
def reference(storage):
    write_wav(storage / "stems" / "vocals.wav", melody(NOTES))
    return "stems/vocals.wav"


def _evaluate(client, recording, reference, offset=0.0):
    return client.post("/api/v1/evaluate", json={
        "recording_path": recording, "reference_vocals_path": reference, "offset_seconds": offset})


def test_accurate_singer_scores_high_and_latency_is_removed(client, storage, reference):
    write_wav(storage / "rec" / "good.wav", _delay(melody(NOTES), 0.12))
    response = _evaluate(client, "rec/good.wav", reference)
    assert response.status_code == 200, response.text
    body = response.json()
    assert body["scores"]["pitch_accuracy"] > 90
    assert body["scores"]["voicing"] > 85
    assert body["scores"]["timing"] > 80
    assert body["overall_score"] > 85
    assert body["metrics"]["alignment"]["offset_removed_ms"] == pytest.approx(120, abs=40)
    assert body["contour"]["times"] and len(body["contour"]["user"]) == len(body["contour"]["times"])
    assert body["limitations"]


def test_singer_a_semitone_sharp_is_detected(client, storage, reference):
    sharp = [f * 2 ** (1 / 12) for f in NOTES]
    write_wav(storage / "rec" / "sharp.wav", melody(sharp))
    body = _evaluate(client, "rec/sharp.wav", reference).json()
    assert body["scores"]["pitch_accuracy"] < 20
    assert body["metrics"]["pitch"]["median_bias_cents"] == pytest.approx(100, abs=15)
    assert any(f["category"] == "pitch" and f["level"] == "warning" for f in body["feedback"])


def test_octave_lower_singing_is_not_penalised(client, storage, reference):
    write_wav(storage / "rec" / "low.wav", melody([f / 2 for f in NOTES]))
    body = _evaluate(client, "rec/low.wav", reference).json()
    assert body["scores"]["pitch_accuracy"] > 90
    assert body["metrics"]["pitch"]["octave_displaced_pct"] > 90


def test_dropouts_are_reported_with_song_timestamps(client, storage, reference):
    first_half = melody(NOTES[:12])
    silence = np.zeros(len(melody(NOTES)) - len(first_half), dtype=np.float32)
    write_wav(storage / "rec" / "half.wav", np.concatenate([first_half, silence]))
    body = _evaluate(client, "rec/half.wav", reference).json()
    assert body["scores"]["voicing"] < 60
    assert body["dropouts"] and body["dropouts"][0]["start"] >= 8


def test_offset_into_song_is_respected(client, storage, reference):
    full = melody(NOTES)
    write_wav(storage / "rec" / "late.wav", full[int(6.0 * SR):])
    body = _evaluate(client, "rec/late.wav", reference, offset=6.0).json()
    assert body["scores"]["pitch_accuracy"] > 90
    assert body["contour"]["times"][0] >= 5.5


def test_silent_recording_is_rejected(client, storage, reference):
    write_wav(storage / "rec" / "silent.wav", np.zeros(SR * 5, dtype=np.float32))
    response = _evaluate(client, "rec/silent.wav", reference)
    assert response.status_code == 422
    assert "silent" in response.json()["detail"]


def test_too_short_recording_is_rejected(client, storage, reference):
    write_wav(storage / "rec" / "short.wav", melody([220, 247]))
    response = _evaluate(client, "rec/short.wav", reference)
    assert response.status_code == 422
    assert "too short" in response.json()["detail"]


def test_offset_past_end_is_rejected(client, storage, reference):
    write_wav(storage / "rec" / "ok.wav", melody(NOTES[:8]))
    response = _evaluate(client, "rec/ok.wav", reference, offset=600)
    assert response.status_code == 422
