"""Request/response models for the audio API (snake_case JSON)."""
from __future__ import annotations

from pydantic import BaseModel, Field


class AnalyzeRequest(BaseModel):
    path: str = Field(..., min_length=1, description="File path relative to the shared storage root")


class AnalyzeResponse(BaseModel):
    duration_seconds: float
    sample_rate: int
    channels: int
    codec: str | None = None
    tempo_bpm: float | None = None
    rms_db: float
    peak_db: float
    waveform: list[float] = Field(description="Normalised (0..1) peak amplitudes for a waveform preview")


class SeparateRequest(BaseModel):
    input_path: str = Field(..., min_length=1)
    output_dir: str = Field(..., min_length=1, description="Relative directory where stems are written")


class StemInfo(BaseModel):
    name: str
    path: str
    size_bytes: int
    duration_seconds: float


class SeparateResponse(BaseModel):
    model: str
    device: str
    processing_seconds: float
    stems: list[StemInfo]


class EvaluateRequest(BaseModel):
    recording_path: str = Field(..., min_length=1)
    reference_vocals_path: str = Field(..., min_length=1)
    offset_seconds: float = Field(0.0, ge=0, description="Song position where the recording started")


class HealthResponse(BaseModel):
    status: str
    demucs_model: str
    device: str
    ffmpeg: bool
    storage_root: str
