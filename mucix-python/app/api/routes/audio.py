"""Audio API used by the Spring Boot backend (not exposed to browsers)."""
from __future__ import annotations

from fastapi import APIRouter

from app.schemas.audio_schema import (
    AnalyzeRequest,
    AnalyzeResponse,
    EvaluateRequest,
    SeparateRequest,
    SeparateResponse,
)
from app.services import audio_service, evaluation_service, separation_service

router = APIRouter(prefix="/api/v1", tags=["audio"])


# Plain ``def`` endpoints run in FastAPI's thread pool, so long CPU-bound work
# (Demucs, pYIN) does not block the event loop.

@router.post("/analyze", response_model=AnalyzeResponse)
def analyze(request: AnalyzeRequest) -> dict:
    return audio_service.analyze(request.path)


@router.post("/separate", response_model=SeparateResponse)
def separate(request: SeparateRequest) -> dict:
    return separation_service.separate(request.input_path, request.output_dir)


@router.post("/evaluate")
def evaluate(request: EvaluateRequest) -> dict:
    return evaluation_service.evaluate(request.recording_path, request.reference_vocals_path,
                                       request.offset_seconds)
