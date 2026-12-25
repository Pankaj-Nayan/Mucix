"""Deterministic synthetic "song" used by the real-Demucs tests (Python and backend).

A plain sine melody is (correctly) classified by Demucs as "other", so the vocal
part here is a source-filter voice model: a glottal-like pulse train with vibrato,
shaped by vowel formant resonators. Demucs reliably routes it to the vocals stem,
while the kick/hi-hat pattern goes to drums and the 65 Hz line to bass.

Usage as a script (the backend integration tests call this)::

    python -m tests.synth <output_dir>

writes ``song.wav`` (stereo mix), ``voice.wav`` (the dry vocal, i.e. a "perfect
singer" recording), ``silence.wav`` and the individual sources.
"""
from __future__ import annotations

import sys
from pathlib import Path

import numpy as np
import soundfile as sf
from scipy.signal import lfilter

SR = 44100
NOTES = [262, 294, 330, 349, 392, 349, 330, 294, 262, 330]
NOTE_SECONDS = 0.6
GAP_SECONDS = 0.2
DURATION = 8.0
VOWELS = [(800, 1200, 2500), (400, 2000, 2600), (500, 900, 2400), (300, 2300, 3000)]


def _resonator(x: np.ndarray, freq: float, bandwidth: float) -> np.ndarray:
    r = np.exp(-np.pi * bandwidth / SR)
    theta = 2 * np.pi * freq / SR
    return lfilter([1 - r], [1, -2 * r * np.cos(theta), r * r], x)


def sources(seed: int = 1) -> dict[str, np.ndarray]:
    """Mono vocal, bass and drum sources, each length ``DURATION * SR``."""
    rng = np.random.default_rng(seed)
    n = int(DURATION * SR)
    t = np.arange(n) / SR

    f0 = np.zeros(n)
    amp = np.zeros(n)
    vowel_masks = [np.zeros(n) for _ in VOWELS]
    for i, freq in enumerate(NOTES):
        start = int(i * (NOTE_SECONDS + GAP_SECONDS) * SR)
        end = min(n, start + int(NOTE_SECONDS * SR))
        ramp = np.arange(end - start)
        f0[start:end] = freq
        amp[start:end] = np.minimum(1, np.minimum(ramp, ramp[::-1]) / (0.04 * SR))
        vowel_masks[i % len(VOWELS)][start:end] = 1

    vibrato = 2 ** (30 / 1200 * np.sin(2 * np.pi * 5.5 * t))
    phase = np.cumsum(f0 * vibrato * (1 + 0.003 * rng.standard_normal(n)) / SR)
    pulse = lfilter([1], [1, -0.95], np.diff(2 * (phase % 1) - 1, prepend=0))
    voice = np.zeros(n)
    for (f1, f2, f3), mask in zip(VOWELS, vowel_masks):
        x = pulse * mask
        voice += _resonator(x, f1, 80) + 0.6 * _resonator(x, f2, 100) + 0.3 * _resonator(x, f3, 150)
    voice = voice * amp + 0.002 * rng.standard_normal(n) * amp
    voice /= np.abs(voice).max()

    bass = 0.25 * np.sign(np.sin(2 * np.pi * 65.4 * t)) + 0.2 * np.sin(2 * np.pi * 65.4 * t)

    drums = np.zeros(n)
    for beat in np.arange(0, DURATION, 0.5):  # kick
        m, s = int(0.08 * SR), int(beat * SR)
        if s + m < n:
            k = np.arange(m)
            drums[s:s + m] += np.sin(2 * np.pi * 60 * k / SR * np.exp(-k / 800)) * np.exp(-k / 1500) * 0.8
    for beat in np.arange(0.25, DURATION, 0.5):  # hi-hat
        m, s = int(0.03 * SR), int(beat * SR)
        if s + m < n:
            drums[s:s + m] += rng.standard_normal(m) * np.exp(-np.arange(m) / 200) * 0.3

    return {"voice": voice, "bass": bass, "drums": drums}


def write_song(directory: Path) -> dict[str, Path]:
    """Write the fixture files into ``directory`` and return their paths."""
    directory = Path(directory)
    directory.mkdir(parents=True, exist_ok=True)
    src = sources()
    scale = 1 / 1.12
    mix = 0.5 * src["voice"] + 0.3 * src["bass"] + 0.4 * src["drums"]
    scale /= np.abs(mix).max()
    mix *= scale

    paths = {
        "song": directory / "song.wav",
        "voice": directory / "voice.wav",
        "silence": directory / "silence.wav",
        "voice_source": directory / "source_voice.wav",
        "bass_source": directory / "source_bass.wav",
        "drums_source": directory / "source_drums.wav",
    }
    sf.write(paths["song"], np.stack([mix, mix], 1).astype(np.float32), SR, subtype="PCM_16")
    sf.write(paths["voice"], (0.8 * src["voice"]).astype(np.float32), SR, subtype="PCM_16")
    sf.write(paths["silence"], np.zeros(int(5 * SR), dtype=np.float32), SR, subtype="PCM_16")
    # Sources at the level they appear in the mix, for comparison with the stems
    sf.write(paths["voice_source"], (0.5 * scale * src["voice"]).astype(np.float32), SR, subtype="FLOAT")
    sf.write(paths["bass_source"], (0.3 * scale * src["bass"]).astype(np.float32), SR, subtype="FLOAT")
    sf.write(paths["drums_source"], (0.4 * scale * src["drums"]).astype(np.float32), SR, subtype="FLOAT")
    return paths


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("usage: python -m tests.synth <output_dir>")
    for name, path in write_song(Path(sys.argv[1])).items():
        print(f"{name}={path}")
