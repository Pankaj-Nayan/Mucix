package com.mucix.mucix_backend.practice.entity;

import com.mucix.mucix_backend.audio.entity.Audio;
import com.mucix.mucix_backend.auth.entity.User;
import com.mucix.mucix_backend.processing.entity.ProcessingJob;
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
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "practice_sessions", indexes = {
        @Index(name = "idx_session_user_created", columnList = "user_id, created_at"),
        @Index(name = "idx_session_audio", columnList = "audio_id")
})
public class PracticeSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, foreignKey = @ForeignKey(name = "fk_session_user"))
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "audio_id", nullable = false, foreignKey = @ForeignKey(name = "fk_session_audio"))
    private Audio audio;

    /** Separation job whose stems were used (backing track and evaluation reference). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "processing_job_id", foreignKey = @ForeignKey(name = "fk_session_job"))
    private ProcessingJob processingJob;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PracticeStatus status = PracticeStatus.ACTIVE;

    @Enumerated(EnumType.STRING)
    @Column(name = "backing_track", nullable = false, length = 20)
    private BackingTrack backingTrack = BackingTrack.INSTRUMENTAL;

    /** Position (seconds) in the song where playback started when recording began. */
    @Column(name = "start_offset_seconds", nullable = false)
    private Double startOffsetSeconds = 0.0;

    @Column(name = "recording_path", length = 500)
    private String recordingPath;

    @Column(name = "recording_content_type", length = 100)
    private String recordingContentType;

    @Column(name = "recording_size_bytes")
    private Long recordingSizeBytes;

    @Column(name = "recording_duration_seconds")
    private Double recordingDurationSeconds;

    @Column(name = "recorded_at")
    private Instant recordedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Audio getAudio() {
        return audio;
    }

    public void setAudio(Audio audio) {
        this.audio = audio;
    }

    public ProcessingJob getProcessingJob() {
        return processingJob;
    }

    public void setProcessingJob(ProcessingJob processingJob) {
        this.processingJob = processingJob;
    }

    public PracticeStatus getStatus() {
        return status;
    }

    public void setStatus(PracticeStatus status) {
        this.status = status;
    }

    public BackingTrack getBackingTrack() {
        return backingTrack;
    }

    public void setBackingTrack(BackingTrack backingTrack) {
        this.backingTrack = backingTrack;
    }

    public Double getStartOffsetSeconds() {
        return startOffsetSeconds;
    }

    public void setStartOffsetSeconds(Double startOffsetSeconds) {
        this.startOffsetSeconds = startOffsetSeconds;
    }

    public String getRecordingPath() {
        return recordingPath;
    }

    public void setRecordingPath(String recordingPath) {
        this.recordingPath = recordingPath;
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

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }
}
