package com.mucix.mucix_backend.audio.dto;

import com.fasterxml.jackson.annotation.JsonRawValue;
import com.mucix.mucix_backend.audio.entity.Audio;
import com.mucix.mucix_backend.processing.dto.ProcessingJobResponse;

import java.time.Instant;

public class AudioResponse {
    private Long id;
    private String title;
    private String fileName;
    private String contentType;
    private String format;
    private Long size;
    private Double durationSeconds;
    private Integer sampleRate;
    private Integer channels;
    private Double tempoBpm;
    private String waveform;
    private String analysisStatus;
    private String analysisError;
    private String fileUrl;
    private Instant createdAt;
    private ProcessingJobResponse latestJob;

    public static AudioResponse from(Audio audio, ProcessingJobResponse latestJob) {
        AudioResponse r = new AudioResponse();
        r.setId(audio.getId());
        r.setTitle(audio.getTitle());
        r.setFileName(audio.getOriginalFileName());
        r.setContentType(audio.getContentType());
        r.setFormat(audio.getFormat());
        r.setSize(audio.getSizeBytes());
        r.setDurationSeconds(audio.getDurationSeconds());
        r.setSampleRate(audio.getSampleRate());
        r.setChannels(audio.getChannels());
        r.setTempoBpm(audio.getTempoBpm());
        r.setWaveform(audio.getWaveformJson());
        r.setAnalysisStatus(audio.getAnalysisStatus().name());
        r.setAnalysisError(audio.getAnalysisError());
        r.setFileUrl("/api/audio/" + audio.getId() + "/file");
        r.setCreatedAt(audio.getCreatedAt());
        r.setLatestJob(latestJob);
        return r;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public String getFormat() {
        return format;
    }

    public void setFormat(String format) {
        this.format = format;
    }

    public Long getSize() {
        return size;
    }

    public void setSize(Long size) {
        this.size = size;
    }

    public Double getDurationSeconds() {
        return durationSeconds;
    }

    public void setDurationSeconds(Double durationSeconds) {
        this.durationSeconds = durationSeconds;
    }

    public Integer getSampleRate() {
        return sampleRate;
    }

    public void setSampleRate(Integer sampleRate) {
        this.sampleRate = sampleRate;
    }

    public Integer getChannels() {
        return channels;
    }

    public void setChannels(Integer channels) {
        this.channels = channels;
    }

    public Double getTempoBpm() {
        return tempoBpm;
    }

    public void setTempoBpm(Double tempoBpm) {
        this.tempoBpm = tempoBpm;
    }

    /** Waveform peaks as a raw JSON array (or null before analysis). */
    @JsonRawValue
    public String getWaveform() {
        return waveform;
    }

    public void setWaveform(String waveform) {
        this.waveform = waveform;
    }

    public String getAnalysisStatus() {
        return analysisStatus;
    }

    public void setAnalysisStatus(String analysisStatus) {
        this.analysisStatus = analysisStatus;
    }

    public String getAnalysisError() {
        return analysisError;
    }

    public void setAnalysisError(String analysisError) {
        this.analysisError = analysisError;
    }

    public String getFileUrl() {
        return fileUrl;
    }

    public void setFileUrl(String fileUrl) {
        this.fileUrl = fileUrl;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public ProcessingJobResponse getLatestJob() {
        return latestJob;
    }

    public void setLatestJob(ProcessingJobResponse latestJob) {
        this.latestJob = latestJob;
    }
}
