package com.mucix.mucix_backend.processing.dto;

import java.util.List;

public class ProcessingResultsResponse {
    private Long jobId;
    private Long audioId;
    private String status;
    private List<AudioStemResponse> stems;

    public Long getJobId() {
        return jobId;
    }

    public void setJobId(Long jobId) {
        this.jobId = jobId;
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

    public List<AudioStemResponse> getStems() {
        return stems;
    }

    public void setStems(List<AudioStemResponse> stems) {
        this.stems = stems;
    }
}
