package com.mucix.mucix_backend.processing.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PythonSeparationResult(
        String model,
        String device,
        @JsonProperty("processing_seconds") Double processingSeconds,
        List<Stem> stems) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Stem(
            String name,
            String path,
            @JsonProperty("size_bytes") Long sizeBytes,
            @JsonProperty("duration_seconds") Double durationSeconds) {
    }
}
