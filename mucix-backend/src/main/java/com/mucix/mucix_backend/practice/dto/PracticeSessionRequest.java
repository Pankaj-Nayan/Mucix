package com.mucix.mucix_backend.practice.dto;

import com.mucix.mucix_backend.practice.entity.BackingTrack;
import jakarta.validation.constraints.NotNull;

public class PracticeSessionRequest {
    @NotNull(message = "audioId is required")
    private Long audioId;

    /** Defaults to INSTRUMENTAL. */
    private BackingTrack backingTrack;

    public Long getAudioId() {
        return audioId;
    }

    public void setAudioId(Long audioId) {
        this.audioId = audioId;
    }

    public BackingTrack getBackingTrack() {
        return backingTrack;
    }

    public void setBackingTrack(BackingTrack backingTrack) {
        this.backingTrack = backingTrack;
    }
}
