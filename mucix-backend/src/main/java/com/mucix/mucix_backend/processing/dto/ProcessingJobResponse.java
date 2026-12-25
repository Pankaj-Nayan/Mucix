package com.mucix.mucix_backend.processing.dto;

import com.mucix.mucix_backend.processing.entity.ProcessingJob;

import java.time.Instant;

public class ProcessingJobResponse {
    private Long id;
    private Long audioId;
    private String status;
    private String model;
    private String errorMessage;
    private Double processingSeconds;
    private Instant createdAt;
    private Instant startedAt;
    private Instant completedAt;

    public static ProcessingJobResponse from(ProcessingJob job) {
        ProcessingJobResponse r = new ProcessingJobResponse();
        r.setId(job.getId());
        r.setAudioId(job.getAudio().getId());
        r.setStatus(job.getStatus().name());
        r.setModel(job.getModel());
        r.setErrorMessage(job.getErrorMessage());
        r.setProcessingSeconds(job.getProcessingSeconds());
        r.setCreatedAt(job.getCreatedAt());
        r.setStartedAt(job.getStartedAt());
        r.setCompletedAt(job.getCompletedAt());
        return r;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getAudioId() {
        return audioId;
    }

    public void setAudioId(Long audioId) {
        this.audioId = audioId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public Double getProcessingSeconds() {
        return processingSeconds;
    }

    public void setProcessingSeconds(Double processingSeconds) {
        this.processingSeconds = processingSeconds;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }
}
