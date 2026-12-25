"""Mucix audio-processing service (FastAPI)."""
from __future__ import annotations

import logging
import threading
from contextlib import asynccontextmanager

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse

from app.api.routes.audio import router as audio_router
from app.core.config import get_settings
from app.core.errors import AudioServiceError
from app.schemas.audio_schema import HealthResponse
from app.services import audio_service, evaluation_service, separation_service

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
log = logging.getLogger("mucix")


def _warm_up() -> None:
    try:
        evaluation_service.warm_up()
        log.info("Pitch tracker warmed up")
    except Exception as exc:  # warm-up is an optimisation only
        log.warning("Pitch tracker warm-up failed: %s", exc)


@asynccontextmanager
async def lifespan(_: FastAPI):
    settings = get_settings()
    log.info("Storage root: %s | Demucs model: %s | device: %s | ffmpeg: %s",
             settings.storage_root, settings.demucs_model, separation_service.resolve_device(),
             audio_service.ffmpeg_available())
    threading.Thread(target=_warm_up, daemon=True).start()
    yield


app = FastAPI(title="Mucix Audio Service", version="1.0.0", lifespan=lifespan)
app.include_router(audio_router)


@app.exception_handler(AudioServiceError)
async def audio_error_handler(_: Request, exc: AudioServiceError) -> JSONResponse:
    if exc.status_code >= 500:
        log.error("Processing failed: %s", exc.message)
    return JSONResponse(status_code=exc.status_code, content={"detail": exc.message})


@app.exception_handler(Exception)
async def unexpected_error_handler(_: Request, exc: Exception) -> JSONResponse:
    log.exception("Unexpected error")
    return JSONResponse(status_code=500, content={"detail": f"Unexpected audio service error: {exc}"})


@app.get("/health", response_model=HealthResponse)
def health() -> dict:
    settings = get_settings()
    return {
        "status": "UP",
        "demucs_model": settings.demucs_model,
        "device": separation_service.resolve_device(),
        "ffmpeg": audio_service.ffmpeg_available(),
        "storage_root": str(settings.storage_root),
    }
