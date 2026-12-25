package com.mucix.mucix_backend.processing.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * One generated stem file (vocals, drums, bass, other or instrumental).
 */
@Entity
@Table(name = "audio_stems",
        uniqueConstraints = @UniqueConstraint(name = "uk_stem_job_type", columnNames = {"job_id", "stem_type"}))
public class AudioStem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false, foreignKey = @ForeignKey(name = "fk_stem_job"))
    private ProcessingJob job;

    @Enumerated(EnumType.STRING)
    @Column(name = "stem_type", nullable = false, length = 20)
    private StemType stemType;

    @Column(name = "storage_path", nullable = false, length = 500)
    private String storagePath;

    @Column(name = "size_bytes")
    private Long sizeBytes;

    @Column(name = "duration_seconds")
    private Double durationSeconds;

    public Long getId() {
        return id;
    }

    public ProcessingJob getJob() {
        return job;
    }

    public void setJob(ProcessingJob job) {
        this.job = job;
    }

    public StemType getStemType() {
        return stemType;
    }

    public void setStemType(StemType stemType) {
        this.stemType = stemType;
    }

    public String getStoragePath() {
        return storagePath;
    }

    public void setStoragePath(String storagePath) {
        this.storagePath = storagePath;
    }

    public Long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(Long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public Double getDurationSeconds() {
        return durationSeconds;
    }

    public void setDurationSeconds(Double durationSeconds) {
        this.durationSeconds = durationSeconds;
    }
}
