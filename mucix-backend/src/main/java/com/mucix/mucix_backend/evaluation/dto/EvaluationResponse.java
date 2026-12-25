package com.mucix.mucix_backend.evaluation.dto;

import com.fasterxml.jackson.annotation.JsonRawValue;
import com.mucix.mucix_backend.evaluation.entity.Evaluation;

import java.time.Instant;

public class EvaluationResponse {
    private Long id;
    private Long sessionId;
    private Long audioId;
    private String audioTitle;
    private String status;
    private Double overallScore;
    private Double pitchAccuracyScore;
    private Double pitchStabilityScore;
    private Double timingScore;
    private Double voicingScore;
    private String results;
    private String errorMessage;
    private Instant createdAt;
    private Instant startedAt;
    private Instant completedAt;

    /**
     * @param includeDetails whether to include the full result document (metrics, feedback, pitch contour)
     */
    public static EvaluationResponse from(Evaluation e, boolean includeDetails) {
        EvaluationResponse r = new EvaluationResponse();
        r.setId(e.getId());
        r.setSessionId(e.getSession().getId());
        r.setAudioId(e.getSession().getAudio().getId());
        r.setAudioTitle(e.getSession().getAudio().getTitle());
        r.setStatus(e.getStatus().name());
        r.setOverallScore(e.getOverallScore());
        r.setPitchAccuracyScore(e.getPitchAccuracyScore());
        r.setPitchStabilityScore(e.getPitchStabilityScore());
        r.setTimingScore(e.getTimingScore());
        r.setVoicingScore(e.getVoicingScore());
        r.setResults(includeDetails ? e.getResultJson() : null);
        r.setErrorMessage(e.getErrorMessage());
        r.setCreatedAt(e.getCreatedAt());
        r.setStartedAt(e.getStartedAt());
        r.setCompletedAt(e.getCompletedAt());
        return r;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getSessionId() {
        return sessionId;
    }

    public void setSessionId(Long sessionId) {
        this.sessionId = sessionId;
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Double getOverallScore() {
        return overallScore;
    }

    public void setOverallScore(Double overallScore) {
        this.overallScore = overallScore;
    }

    public Double getPitchAccuracyScore() {
        return pitchAccuracyScore;
    }

    public void setPitchAccuracyScore(Double pitchAccuracyScore) {
        this.pitchAccuracyScore = pitchAccuracyScore;
    }

    public Double getPitchStabilityScore() {
        return pitchStabilityScore;
    }

    public void setPitchStabilityScore(Double pitchStabilityScore) {
        this.pitchStabilityScore = pitchStabilityScore;
    }

    public Double getTimingScore() {
        return timingScore;
    }

    public void setTimingScore(Double timingScore) {
        this.timingScore = timingScore;
    }

    public Double getVoicingScore() {
        return voicingScore;
    }

    public void setVoicingScore(Double voicingScore) {
        this.voicingScore = voicingScore;
    }

    /** Full analysis document as raw JSON (only on single-evaluation endpoints). */
    @JsonRawValue
    public String getResults() {
        return results;
    }

    public void setResults(String results) {
        this.results = results;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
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
