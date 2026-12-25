package com.mucix.mucix_backend.evaluation.entity;

import com.mucix.mucix_backend.practice.entity.PracticeSession;
import com.mucix.mucix_backend.processing.entity.ProcessingStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Result of comparing a practice recording against the song's isolated vocal stem.
 * Scores are 0–100; any score may be null when it could not be measured.
 */
@Entity
@Table(name = "evaluations", indexes = {
        @Index(name = "idx_eval_session_created", columnList = "session_id, created_at"),
        @Index(name = "idx_eval_status", columnList = "status")
})
public class Evaluation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false, foreignKey = @ForeignKey(name = "fk_eval_session"))
    private PracticeSession session;

    /** Reuses the PENDING/PROCESSING/COMPLETED/FAILED lifecycle of processing jobs. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProcessingStatus status = ProcessingStatus.PENDING;

    @Column(name = "overall_score")
    private Double overallScore;

    @Column(name = "pitch_accuracy_score")
    private Double pitchAccuracyScore;

    @Column(name = "pitch_stability_score")
    private Double pitchStabilityScore;

    @Column(name = "timing_score")
    private Double timingScore;

    @Column(name = "voicing_score")
    private Double voicingScore;

    /** Full structured result from the analysis service (metrics, feedback, pitch contour). */
    @Lob
    @Column(name = "result_json", columnDefinition = "LONGTEXT")
    private String resultJson;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public PracticeSession getSession() {
        return session;
    }

    public void setSession(PracticeSession session) {
        this.session = session;
    }

    public ProcessingStatus getStatus() {
        return status;
    }

    public void setStatus(ProcessingStatus status) {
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

    public String getResultJson() {
        return resultJson;
    }

    public void setResultJson(String resultJson) {
        this.resultJson = resultJson;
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
