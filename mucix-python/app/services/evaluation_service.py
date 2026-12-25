"""Singing evaluation: compare a practice recording with the song's isolated vocal stem.

What is measured (and how):

* **Pitch accuracy** — pYIN f0 of the singer vs. the reference vocal on frames
  where both are voiced. Errors are measured in cents and folded to ±600 so that
  singing the line an octave higher/lower is not penalised.
* **Pitch stability** — short-term pitch wobble inside sustained notes (deviation
  from a ~180 ms running median), compared against the original singer's own
  wobble so that stylistic vibrato in the reference is not counted against you.
* **Timing** — phrase/syllable entries (unvoiced→voiced transitions) of the
  singer matched to those of the reference after removing one constant offset.
* **Voicing coverage** — share of the reference's sung frames where you were
  also singing; long dropouts (≥ 0.5 s) are listed with timestamps.
* **Consistency** — pitch accuracy per 10-second section of the recording.

Not assessed: pronunciation/lyrics, tone quality, dynamics, emotion.
"""
from __future__ import annotations

import logging
import math

import librosa
import numpy as np
from scipy import ndimage

from app.core.errors import InvalidAudioError
from app.services import audio_service

log = logging.getLogger(__name__)

ANALYSIS_VERSION = "1.0"
SR = 16000
HOP = 320  # 20 ms frames
FRAME = 1024
FPS = SR / HOP
FMIN = 65.0  # C2
FMAX = 1047.0  # C6
MAX_LAG_SECONDS = 1.0
MIN_RECORDING_SECONDS = 3.0
WINDOW_SECONDS = 10.0
DROPOUT_SECONDS = 0.5
ONSET_TOLERANCE_SECONDS = 0.30
MAX_CONTOUR_POINTS = 1500

WEIGHTS = {"pitch_accuracy": 0.40, "voicing": 0.25, "timing": 0.20, "pitch_stability": 0.15}

LIMITATIONS = [
    "Scores compare your pitch and timing with the vocal stem separated from the original song; "
    "separation artefacts can occasionally confuse the pitch tracker.",
    "Background noise or the backing track leaking into the microphone reduces accuracy — use headphones.",
    "One constant time offset (including microphone/Bluetooth latency) is removed before timing is scored, "
    "so consistently early or late singing by the same amount is not penalised.",
    "Pronunciation, lyrics, tone quality, dynamics and emotional expression are not assessed.",
]


# --------------------------------------------------------------------------- helpers


def warm_up() -> None:
    """Trigger numba JIT compilation of pYIN so the first real evaluation is fast."""
    noise = np.random.default_rng(0).standard_normal(SR).astype(np.float32) * 0.01
    tone = 0.3 * np.sin(2 * np.pi * 220 * np.arange(SR) / SR).astype(np.float32)
    librosa.pyin(noise + tone, fmin=FMIN, fmax=FMAX, sr=SR, frame_length=FRAME, hop_length=HOP)


def track_pitch(y: np.ndarray) -> np.ndarray:
    """f0 in Hz per frame, NaN where unvoiced or too quiet to be singing."""
    if y.size < FRAME:
        return np.full(0, np.nan)
    f0, voiced, _ = librosa.pyin(y, fmin=FMIN, fmax=FMAX, sr=SR, frame_length=FRAME, hop_length=HOP)
    rms = librosa.feature.rms(y=y, frame_length=FRAME, hop_length=HOP)[0][: len(f0)]
    rms_db = 20 * np.log10(np.maximum(rms, 1e-10))
    gate = max(-50.0, float(np.percentile(rms_db, 95)) - 35.0)
    f0 = np.where(voiced & (rms_db[: len(f0)] > gate), f0, np.nan)
    return f0


def fold_cents(cents: np.ndarray) -> np.ndarray:
    return ((cents + 600.0) % 1200.0) - 600.0


def runs(mask: np.ndarray) -> list[tuple[int, int]]:
    """[start, end) index pairs of consecutive True values."""
    if mask.size == 0:
        return []
    padded = np.concatenate([[False], mask.astype(bool), [False]])
    edges = np.flatnonzero(np.diff(padded.astype(np.int8)))
    return list(zip(edges[::2], edges[1::2]))


def clean_voicing(mask: np.ndarray, fill_gap: int = 3, min_run: int = 5) -> np.ndarray:
    """Bridge tiny unvoiced gaps (consonants) and drop blips shorter than ``min_run`` frames."""
    if mask.size == 0:
        return mask
    closed = ndimage.binary_closing(mask, structure=np.ones(fill_gap + 1)) | mask
    out = np.zeros_like(closed)
    for start, end in runs(closed):
        if end - start >= min_run:
            out[start:end] = True
    return out


def onsets(mask: np.ndarray) -> np.ndarray:
    return np.array([start for start, _ in runs(clean_voicing(mask))], dtype=int)


def credit(error: np.ndarray, full: float, zero: float) -> np.ndarray:
    """1 for |error| <= full, 0 for |error| >= zero, linear in between."""
    return np.clip((zero - np.abs(error)) / (zero - full), 0.0, 1.0)


def r1(value: float | None, digits: int = 1) -> float | None:
    if value is None or (isinstance(value, float) and not math.isfinite(value)):
        return None
    return round(float(value), digits)


def mmss(seconds: float) -> str:
    seconds = max(0, int(round(seconds)))
    return f"{seconds // 60}:{seconds % 60:02d}"


def align(f0_user: np.ndarray, f0_ref: np.ndarray, pre_frames: int, max_lag: int) -> tuple[int, float]:
    """Find the constant lag (frames, positive = singer late) that best lines the singer up with the reference.

    Each lag is scored by voicing overlap (pitch-independent, so off-key singing still aligns)
    plus pitch agreement within 100 cents (sharpens the peak for in-tune singing).
    Returns the lag and the voicing-overlap fraction at that lag.
    """
    n = len(f0_user)
    user_voiced = ~np.isnan(f0_user)
    ref_voiced_total = max(1, int(np.sum(~np.isnan(f0_ref))))
    best_lag, best_score, best_overlap = 0, -1.0, 0.0
    for lag in sorted(range(-max_lag, max_lag + 1), key=abs):
        ref = shift_reference(f0_ref, n, pre_frames, lag)
        both = user_voiced & ~np.isnan(ref)
        if not both.any():
            continue
        overlap = float(both.sum()) / ref_voiced_total
        cents = fold_cents(1200 * np.log2(f0_user[both] / ref[both]))
        agreement = float(np.sum(np.abs(cents) < 100)) / ref_voiced_total
        score = overlap + agreement
        if score > best_score + 1e-9:
            best_lag, best_score, best_overlap = lag, score, overlap
    return best_lag, best_overlap


def shift_reference(f0_ref: np.ndarray, n: int, pre_frames: int, lag: int) -> np.ndarray:
    """Reference f0 resampled onto the singer's frame grid for a given lag."""
    idx = np.arange(n) + pre_frames - lag
    valid = (idx >= 0) & (idx < len(f0_ref))
    out = np.full(n, np.nan)
    out[valid] = f0_ref[idx[valid]]
    return out


def wobble_cents(f0: np.ndarray) -> float | None:
    """RMS deviation (cents) from a ~180 ms running median inside sustained notes."""
    deviations = []
    for start, end in runs(~np.isnan(f0)):
        if end - start < 10:  # at least 200 ms
            continue
        cents = 1200 * np.log2(f0[start:end] / 440.0)
        smooth = ndimage.median_filter(cents, size=9, mode="nearest")
        deviations.append((cents - smooth)[2:-2])
    if not deviations:
        return None
    values = np.concatenate(deviations)
    return float(np.sqrt(np.mean(np.square(values)))) if values.size else None


def downsample(values: np.ndarray, step: int) -> list[float | None]:
    out = []
    for i in range(0, len(values), step):
        block = values[i:i + step]
        block = block[~np.isnan(block)]
        out.append(round(float(np.median(block)), 2) if block.size else None)
    return out


# --------------------------------------------------------------------------- main entry


def evaluate(recording_relative: str, reference_relative: str, offset_seconds: float) -> dict:
    recording_path = audio_service.resolve_storage_path(recording_relative)
    reference_path = audio_service.resolve_storage_path(reference_relative)
    audio_service.probe(recording_path)
    reference_info = audio_service.probe(reference_path)

    user = audio_service.decode(recording_path, SR)
    duration = len(user) / SR
    if duration < MIN_RECORDING_SECONDS:
        raise InvalidAudioError(f"Recording is too short ({duration:.1f} s); sing for at least "
                                f"{MIN_RECORDING_SECONDS:.0f} seconds")
    if offset_seconds >= reference_info.duration_seconds - 1:
        raise InvalidAudioError("The recording starts after the end of the song")
    peak_rms = float(np.max(librosa.feature.rms(y=user, frame_length=FRAME, hop_length=HOP)))
    if audio_service.to_db(peak_rms) < -50:
        raise InvalidAudioError("The recording is silent. Check that the correct microphone is selected "
                                "and that the browser has permission to use it")

    ref_start = max(0.0, offset_seconds - MAX_LAG_SECONDS)
    pre_seconds = offset_seconds - ref_start
    reference = audio_service.decode(reference_path, SR, start=ref_start,
                                     duration=duration + pre_seconds + MAX_LAG_SECONDS)

    f0_user = track_pitch(user)
    f0_ref_full = track_pitch(reference)
    n = len(f0_user)
    pre_frames = int(round(pre_seconds * FPS))
    lag, agreement = align(f0_user, f0_ref_full, pre_frames, int(MAX_LAG_SECONDS * FPS))
    confident = agreement >= 0.10
    if not confident:
        lag = 0
    f0_ref = shift_reference(f0_ref_full, n, pre_frames, lag)

    user_voiced = ~np.isnan(f0_user)
    ref_voiced = ~np.isnan(f0_ref)
    both = user_voiced & ref_voiced
    if ref_voiced.sum() < 2 * FPS:
        raise InvalidAudioError("The original vocal has almost no singing in the part of the song you recorded. "
                                "Practise a section with vocals to get feedback")

    def song_time(frame: float) -> float:
        return max(0.0, offset_seconds + (frame - lag) / FPS)

    pitch = _pitch_metrics(f0_user, f0_ref, both)
    stability = _stability_metrics(f0_user, f0_ref)
    timing = _timing_metrics(user_voiced, ref_voiced)
    voicing, dropouts = _voicing_metrics(user_voiced, ref_voiced, both, song_time)
    timeline, consistency = _consistency(f0_user, f0_ref, user_voiced, ref_voiced, song_time)

    scores = {
        "pitch_accuracy": pitch.pop("score"),
        "pitch_stability": stability.pop("score"),
        "timing": timing.pop("score"),
        "voicing": voicing.pop("score"),
    }
    available = {k: v for k, v in scores.items() if v is not None}
    overall = (sum(WEIGHTS[k] * v for k, v in available.items()) / sum(WEIGHTS[k] for k in available)
               if available else None)

    step = max(1, math.ceil(n / MAX_CONTOUR_POINTS))
    contour = {
        "times": [round(song_time(i + step / 2), 2) for i in range(0, n, step)],
        "user": downsample(librosa.hz_to_midi(f0_user), step),
        "reference": downsample(librosa.hz_to_midi(f0_ref), step),
    }
    metrics = {
        "pitch": pitch,
        "stability": stability,
        "timing": timing,
        "voicing": voicing,
        "consistency": consistency,
        "alignment": {"offset_removed_ms": r1(lag / FPS * 1000, 0), "confident": confident,
                      "voicing_overlap_pct": r1(agreement * 100)},
    }
    feedback, suggestions = _feedback(scores, metrics, dropouts, timeline)
    return {
        "analysis_version": ANALYSIS_VERSION,
        "overall_score": r1(overall),
        "scores": {k: r1(v) for k, v in scores.items()},
        "weights": WEIGHTS,
        "metrics": metrics,
        "feedback": feedback,
        "suggestions": suggestions,
        "timeline": timeline,
        "dropouts": dropouts,
        "contour": contour,
        "recording": {"duration_seconds": r1(duration, 2), "offset_seconds": r1(offset_seconds, 2)},
        "limitations": LIMITATIONS,
    }


# --------------------------------------------------------------------------- metrics


def _pitch_metrics(f0_user, f0_ref, both) -> dict:
    if both.sum() < FPS:  # less than one second of overlapping singing
        return {"score": None, "compared_seconds": r1(both.sum() / FPS, 2)}
    raw = 1200 * np.log2(f0_user[both] / f0_ref[both])
    cents = fold_cents(raw)
    abs_cents = np.abs(cents)
    return {
        "score": float(np.mean(credit(cents, 25, 100)) * 100),
        "compared_seconds": r1(both.sum() / FPS, 2),
        "within_50_cents_pct": r1(np.mean(abs_cents <= 50) * 100),
        "within_100_cents_pct": r1(np.mean(abs_cents <= 100) * 100),
        "mean_abs_cents": r1(np.mean(abs_cents)),
        "median_abs_cents": r1(np.median(abs_cents)),
        "median_bias_cents": r1(np.median(cents)),
        "octave_displaced_pct": r1(np.mean(np.abs(raw) > 600) * 100),
    }


def _stability_metrics(f0_user, f0_ref) -> dict:
    user = wobble_cents(f0_user)
    ref = wobble_cents(f0_ref)
    if user is None:
        return {"score": None, "user_wobble_cents": None, "reference_wobble_cents": r1(ref)}
    excess = max(0.0, user - (ref if ref is not None else 0.0))
    return {
        "score": float(np.clip(1 - excess / 40.0, 0, 1) * 100),
        "user_wobble_cents": r1(user),
        "reference_wobble_cents": r1(ref),
        "excess_wobble_cents": r1(excess),
    }


def _timing_metrics(user_voiced, ref_voiced) -> dict:
    """Match each reference phrase entry to the singer's nearest entry.

    If the singer was already singing straight through a reference entry (two phrases
    merged by legato or a missed breath), that entry cannot be timed and is skipped
    rather than counted as missed. An entry is "missed" only if the singer was silent there.
    """
    ref_onsets = onsets(ref_voiced)
    user_clean = clean_voicing(user_voiced)
    user_onsets = onsets(user_voiced)
    if len(ref_onsets) < 3:
        return {"score": None, "reference_entries": int(len(ref_onsets)),
                "note": "Not enough phrase entries in this section to measure timing"}
    tolerance = int(round(ONSET_TOLERANCE_SECONDS * FPS))
    deviations, credits, unmeasurable, missed = [], [], 0, 0
    for onset in ref_onsets:
        nearby = user_onsets[np.abs(user_onsets - onset) <= tolerance] if user_onsets.size else user_onsets
        if nearby.size:
            dev_ms = (nearby[np.argmin(np.abs(nearby - onset))] - onset) / FPS * 1000
            deviations.append(dev_ms)
            credits.append(float(credit(np.array([dev_ms]), 50, 250)[0]))
            continue
        lo, hi = max(0, onset - 3), min(len(user_clean), onset + 4)
        if hi > lo and user_clean[lo:hi].all():
            unmeasurable += 1
        else:
            missed += 1
            credits.append(0.0)
    if len(credits) < 3:
        return {"score": None, "reference_entries": int(len(ref_onsets)), "unmeasurable_entries": unmeasurable,
                "note": "Your phrasing was too connected to measure individual entries"}
    dev = np.array(deviations)
    measurable = len(credits)
    return {
        "score": float(np.mean(credits) * 100),
        "reference_entries": int(len(ref_onsets)),
        "matched_entries": int(dev.size),
        "missed_entries": missed,
        "unmeasurable_entries": unmeasurable,
        "matched_pct": r1(dev.size / measurable * 100),
        "mean_abs_deviation_ms": r1(np.mean(np.abs(dev)), 0) if dev.size else None,
        "mean_signed_deviation_ms": r1(np.mean(dev), 0) if dev.size else None,
    }


def _voicing_metrics(user_voiced, ref_voiced, both, song_time) -> tuple[dict, list[dict]]:
    ref_total = int(ref_voiced.sum())
    user_total = int(user_voiced.sum())
    coverage = both.sum() / ref_total
    extra = (user_voiced & ~clean_voicing(ref_voiced, fill_gap=10)).sum() / max(1, user_total)
    missing = clean_voicing(ref_voiced, fill_gap=10) & ~clean_voicing(user_voiced, fill_gap=10)
    dropouts = [
        {"start": r1(song_time(s), 2), "end": r1(song_time(e), 2), "seconds": r1((e - s) / FPS, 2)}
        for s, e in runs(missing) if (e - s) >= DROPOUT_SECONDS * FPS
    ]
    dropouts.sort(key=lambda d: d["seconds"], reverse=True)
    return {
        "score": float(coverage * 100),
        "coverage_pct": r1(coverage * 100),
        "singing_outside_vocal_parts_pct": r1(extra * 100),
        "reference_sung_seconds": r1(ref_total / FPS, 2),
        "your_sung_seconds": r1(user_total / FPS, 2),
        "dropout_count": len(dropouts),
    }, dropouts[:10]


def _consistency(f0_user, f0_ref, user_voiced, ref_voiced, song_time) -> tuple[list[dict], dict]:
    n = len(f0_user)
    size = int(WINDOW_SECONDS * FPS)
    timeline = []
    for start in range(0, n, size):
        end = min(n, start + size)
        if end - start < 3 * FPS:
            continue
        both = user_voiced[start:end] & ref_voiced[start:end]
        ref_count = int(ref_voiced[start:end].sum())
        entry = {"start": r1(song_time(start), 2), "end": r1(song_time(end), 2),
                 "pitch_accuracy": None, "coverage": None}
        if ref_count >= FPS:
            entry["coverage"] = r1(both.sum() / ref_count * 100)
        if both.sum() >= FPS:
            cents = fold_cents(1200 * np.log2(f0_user[start:end][both] / f0_ref[start:end][both]))
            entry["pitch_accuracy"] = r1(np.mean(credit(cents, 25, 100)) * 100)
        timeline.append(entry)
    values = [t["pitch_accuracy"] for t in timeline if t["pitch_accuracy"] is not None]
    if len(values) < 2:
        return timeline, {"sections_measured": len(values), "std_dev": None, "label": "insufficient data"}
    std = float(np.std(values))
    label = "consistent" if std < 8 else "somewhat variable" if std < 16 else "variable"
    return timeline, {"sections_measured": len(values), "std_dev": r1(std), "label": label}


# --------------------------------------------------------------------------- feedback


def _feedback(scores: dict, metrics: dict, dropouts: list[dict], timeline: list[dict]):
    feedback: list[dict] = []
    suggestions: list[str] = []

    def add(category: str, level: str, message: str):
        feedback.append({"category": category, "level": level, "message": message})

    pitch = metrics["pitch"]
    if scores["pitch_accuracy"] is None:
        add("pitch", "warning", "There was too little overlap between your singing and the original vocal "
                                "to measure pitch accuracy.")
    else:
        within = pitch["within_50_cents_pct"]
        s = scores["pitch_accuracy"]
        if s >= 85:
            add("pitch", "good", f"Excellent pitch: {within:.0f}% of your sung frames were within a quarter-tone "
                                 f"(50 cents) of the original melody.")
        elif s >= 65:
            add("pitch", "info", f"Good pitch overall: {within:.0f}% of frames within 50 cents; the typical error "
                                 f"was {pitch['median_abs_cents']:.0f} cents.")
        else:
            add("pitch", "warning", f"Pitch needs work: only {within:.0f}% of frames were within 50 cents "
                                    f"(typical error {pitch['median_abs_cents']:.0f} cents).")
            suggestions.append("Loop a short phrase with the guide vocal turned up and match each note slowly "
                               "before singing along at full speed.")
        bias = pitch["median_bias_cents"]
        if bias is not None and abs(bias) >= 15:
            direction = "sharp (above)" if bias > 0 else "flat (below)"
            add("pitch", "info", f"You tend to sing slightly {direction} the original — median offset "
                                 f"{bias:+.0f} cents.")
            suggestions.append("Practise sustained notes against a drone or the guide vocal, listening for "
                               f"the point where the 'beating' stops; you are usually {direction} the target.")
        if (pitch.get("octave_displaced_pct") or 0) >= 30:
            add("pitch", "info", "Much of your singing was an octave away from the original line. That is fine "
                                 "if it suits your range — pitch scores ignore octave displacement.")

    stability = metrics["stability"]
    if scores["pitch_stability"] is not None:
        if scores["pitch_stability"] >= 80:
            add("stability", "good", "Your sustained notes were steady — about as stable as the original singer.")
        else:
            add("stability", "warning", f"Sustained notes wobbled about {stability['excess_wobble_cents']:.0f} "
                                        "cents more than in the original vocal.")
            suggestions.append("Work on breath support: practise holding single notes for 4–8 seconds at a "
                               "comfortable volume, keeping the pitch level.")

    timing = metrics["timing"]
    if scores["timing"] is None:
        add("timing", "info", timing.get("note", "Timing could not be measured for this section."))
    else:
        signed = timing.get("mean_signed_deviation_ms")
        if scores["timing"] >= 75:
            add("timing", "good", f"Solid timing: you entered {timing['matched_pct']:.0f}% of the measurable vocal "
                                  "phrases close to the original.")
        else:
            add("timing", "warning", f"Timing was loose: you matched {timing['matched_pct']:.0f}% of phrase "
                                     f"entries, off by {timing['mean_abs_deviation_ms'] or 0:.0f} ms on average.")
            suggestions.append("Tap or count the beat during the instrumental intro and breathe one beat "
                               "before each phrase so you enter on time.")
        if signed is not None and abs(signed) >= 60:
            when = "late" if signed > 0 else "early"
            add("timing", "info", f"Relative to the rest of your performance you tended to enter phrases "
                                  f"{abs(signed):.0f} ms {when}.")

    voicing = metrics["voicing"]
    coverage = voicing["coverage_pct"]
    if coverage >= 85:
        add("voicing", "good", f"You sang through {coverage:.0f}% of the original vocal parts.")
    else:
        add("voicing", "warning", f"You were silent during {100 - coverage:.0f}% of the original vocal parts "
                                  f"({voicing['dropout_count']} gaps of half a second or longer).")
        if dropouts:
            worst = ", ".join(f"{mmss(d['start'])}–{mmss(d['end'])}" for d in dropouts[:3])
            add("voicing", "info", f"Longest gaps: {worst}.")
        suggestions.append("Learn the lyrics of the sections where you dropped out, then practise just those "
                           "sections with the guide vocal.")

    measured = [t for t in timeline if t["pitch_accuracy"] is not None]
    if len(measured) >= 2 and metrics["consistency"]["label"] != "consistent":
        weakest = min(measured, key=lambda t: t["pitch_accuracy"])
        add("consistency", "info", f"Your accuracy varied across the song; the weakest section was "
                                   f"{mmss(weakest['start'])}–{mmss(weakest['end'])} "
                                   f"({weakest['pitch_accuracy']:.0f}/100).")
        suggestions.append(f"Isolate {mmss(weakest['start'])}–{mmss(weakest['end'])} and repeat it until it "
                           "matches your strongest section.")

    if not metrics["alignment"]["confident"]:
        add("alignment", "warning", "Your recording could not be reliably lined up with the original vocal; "
                                    "scores may be inaccurate. Use headphones and start singing with the track.")
    if not suggestions:
        suggestions.append("Great work — try a more demanding section of the song or practise without the "
                           "guide vocal.")
    return feedback, suggestions
