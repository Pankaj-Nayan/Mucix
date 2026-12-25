package com.mucix.mucix_backend.processing.dto;

import com.mucix.mucix_backend.processing.entity.AudioStem;

import java.util.Locale;

public class AudioStemResponse {
    private String name;
    private String fileUrl;
    private Long sizeBytes;
    private Double durationSeconds;

    public static AudioStemResponse from(AudioStem stem) {
        AudioStemResponse r = new AudioStemResponse();
        r.setName(stem.getStemType().name());
        r.setFileUrl("/api/processing/jobs/" + stem.getJob().getId() + "/stems/"
                + stem.getStemType().name().toLowerCase(Locale.ROOT));
        r.setSizeBytes(stem.getSizeBytes());
        r.setDurationSeconds(stem.getDurationSeconds());
        return r;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getFileUrl() {
        return fileUrl;
    }

    public void setFileUrl(String fileUrl) {
        this.fileUrl = fileUrl;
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
