package com.mucix.mucix_backend.processing.client;

import com.mucix.mucix_backend.common.exception.ExternalServiceException;
import com.mucix.mucix_backend.config.MucixProperties;
import com.mucix.mucix_backend.processing.client.dto.PythonAnalysisResult;
import com.mucix.mucix_backend.processing.client.dto.PythonSeparationResult;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * HTTP client for the Python FastAPI audio service. Both services share the same
 * storage directory, so only relative file paths are exchanged — never audio bytes.
 */
@Component
public class PythonServiceClient {

    private final String baseUrl;
    private final ObjectMapper objectMapper;
    private final RestClient healthClient;
    private final RestClient analysisClient;
    private final RestClient separationClient;
    private final RestClient evaluationClient;

    public PythonServiceClient(MucixProperties properties, ObjectMapper objectMapper) {
        MucixProperties.PythonService config = properties.getPythonService();
        this.baseUrl = config.getUrl();
        this.objectMapper = objectMapper;
        this.healthClient = build(config.getConnectTimeout(), Duration.ofSeconds(5));
        this.analysisClient = build(config.getConnectTimeout(), config.getAnalysisTimeout());
        this.separationClient = build(config.getConnectTimeout(), config.getSeparationTimeout());
        this.evaluationClient = build(config.getConnectTimeout(), config.getEvaluationTimeout());
    }

    private RestClient build(Duration connectTimeout, Duration readTimeout) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(readTimeout);
        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
                    throw new ExternalServiceException(extractError(response));
                })
                .build();
    }

    public boolean isHealthy() {
        try {
            healthClient.get().uri("/health").retrieve().toBodilessEntity();
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public PythonAnalysisResult analyze(String relativePath) {
        return post(analysisClient, "/api/v1/analyze", Map.of("path", relativePath), PythonAnalysisResult.class);
    }

    public PythonSeparationResult separate(String inputPath, String outputDirectory) {
        return post(separationClient, "/api/v1/separate",
                Map.of("input_path", inputPath, "output_dir", outputDirectory), PythonSeparationResult.class);
    }

    public JsonNode evaluate(String recordingPath, String referenceVocalsPath, double offsetSeconds) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("recording_path", recordingPath);
        body.put("reference_vocals_path", referenceVocalsPath);
        body.put("offset_seconds", offsetSeconds);
        return post(evaluationClient, "/api/v1/evaluate", body, JsonNode.class);
    }

    private <T> T post(RestClient client, String path, Object body, Class<T> type) {
        try {
            T result = client.post()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(type);
            if (result == null) {
                throw new ExternalServiceException("Audio service returned an empty response");
            }
            return result;
        } catch (ResourceAccessException e) {
            throw new ExternalServiceException("Audio processing service is unreachable at " + baseUrl
                    + " (is mucix-python running?)", e);
        }
    }

    /** FastAPI errors look like {"detail": "..."} or {"detail": [{"msg": ...}]}. */
    private String extractError(ClientHttpResponse response) throws IOException {
        String raw;
        try (InputStream in = response.getBody()) {
            raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        String prefix = "Audio service error (" + response.getStatusCode().value() + "): ";
        try {
            JsonNode detail = objectMapper.readTree(raw).path("detail");
            if (detail.isString()) {
                return prefix + detail.asString();
            }
            if (detail.isArray() && !detail.isEmpty()) {
                return prefix + detail.get(0).path("msg").asString("invalid request");
            }
        } catch (RuntimeException ignored) {
            // Not JSON — fall through
        }
        return prefix + (raw.length() > 300 ? raw.substring(0, 300) : raw);
    }
}
