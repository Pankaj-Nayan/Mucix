package com.mucix.mucix_backend.practice.dto;

import com.mucix.mucix_backend.practice.entity.PracticeSession;

import java.time.Instant;

public class PracticeSessionResponse {
    private Long id;
    private Long audioId;
    private String audioTitle;
    private Double audioDurationSeconds;
    private String status;
    private String backingTrack;
    private Long processingJobId;
    private Double startOffsetSeconds;
    private boolean hasRecording;
    private String recordingUrl;
    private String recordingContentType;
    private Long recordingSizeBytes;
    private Double recordingDurationSeconds;
    private Instant recordedAt;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant completedAt;
    private EvaluationSummary latestEvaluation;

    public static PracticeSessionResponse from(PracticeSession s, EvaluationSummary latestEvaluation) {
        PracticeSessionResponse r = new PracticeSessionResponse();
        r.setId(s.getId());
        r.setAudioId(s.getAudio().getId());
        r.setAudioTitle(s.getAudio().getTitle());
        r.setAudioDurationSeconds(s.getAudio().getDurationSeconds());
        r.setStatus(s.getStatus().name());
        r.setBackingTrack(s.getBackingTrack().name());
        r.setProcessingJobId(s.getProcessingJob() == null ? null : s.getProcessingJob().getId());
        r.setStartOffsetSeconds(s.getStartOffsetSeconds());
        r.setHasRecording(s.getRecordingPath() != null);
        r.setRecordingUrl(s.getRecordingPath() == null ? null : "/api/practice/sessions/" + s.getId() + "/recording");
        r.setRecordingContentType(s.getRecordingContentType());
        r.setRecordingSizeBytes(s.getRecordingSizeBytes());
        r.setRecordingDurationSeconds(s.getRecordingDurationSeconds());
        r.setRecordedAt(s.getRecordedAt());
        r.setCreatedAt(s.getCreatedAt());
        r.setUpdatedAt(s.getUpdatedAt());
        r.setCompletedAt(s.getCompletedAt());
        r.setLatestEvaluation(latestEvaluation);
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

    public String getAudioTitle() {
        return audioTitle;
    }

    public void setAudioTitle(String audioTitle) {
        this.audioTitle = audioTitle;
    }

    public Double getAudioDurationSeconds() {
        return audioDurationSeconds;
    }

    public void setAudioDurationSeconds(Double audioDurationSeconds) {
        this.audioDurationSeconds = audioDurationSeconds;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getBackingTrack() {
        return backingTrack;
    }

    public void setBackingTrack(String backingTrack) {
        this.backingTrack = backingTrack;
    }

    public Long getProcessingJobId() {
        return processingJobId;
    }

    public void setProcessingJobId(Long processingJobId) {
        this.processingJobId = processingJobId;
    }

    public Double getStartOffsetSeconds() {
        return startOffsetSeconds;
    }

    public void setStartOffsetSeconds(Double startOffsetSeconds) {
        this.startOffsetSeconds = startOffsetSeconds;
    }

    public boolean isHasRecording() {
        return hasRecording;
    }

    public void setHasRecording(boolean hasRecording) {
        this.hasRecording = hasRecording;
    }

    public String getRecordingUrl() {
        return recordingUrl;
    }

    public void setRecordingUrl(String recordingUrl) {
        this.recordingUrl = recordingUrl;
    }

    public String getRecordingContentType() {
        return recordingContentType;
    }

    public void setRecordingContentType(String recordingContentType) {
        this.recordingContentType = recordingContentType;
    }

    public Long getRecordingSizeBytes() {
        return recordingSizeBytes;
    }

    public void setRecordingSizeBytes(Long recordingSizeBytes) {
        this.recordingSizeBytes = recordingSizeBytes;
    }

    public Double getRecordingDurationSeconds() {
        return recordingDurationSeconds;
    }

    public void setRecordingDurationSeconds(Double recordingDurationSeconds) {
        this.recordingDurationSeconds = recordingDurationSeconds;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }

    public void setRecordedAt(Instant recordedAt) {
        this.recordedAt = recordedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public EvaluationSummary getLatestEvaluation() {
        return latestEvaluation;
    }

    public void setLatestEvaluation(EvaluationSummary latestEvaluation) {
        this.latestEvaluation = latestEvaluation;
    }
}
