package com.mucix.mucix_backend.processing.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PythonAnalysisResult(
        @JsonProperty("duration_seconds") Double durationSeconds,
        @JsonProperty("sample_rate") Integer sampleRate,
        Integer channels,
        @JsonProperty("tempo_bpm") Double tempoBpm,
        @JsonProperty("rms_db") Double rmsDb,
        @JsonProperty("peak_db") Double peakDb,
        List<Double> waveform) {
}
