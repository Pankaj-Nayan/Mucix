package com.mucix.mucix_backend.common.controller;

import com.mucix.mucix_backend.common.dto.ApiResponse;
import com.mucix.mucix_backend.processing.client.PythonServiceClient;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Public liveness/dependency check used by Docker health checks and the frontend.
 */
@RestController
public class HealthController {

    private final JdbcTemplate jdbcTemplate;
    private final PythonServiceClient pythonClient;

    public HealthController(JdbcTemplate jdbcTemplate, PythonServiceClient pythonClient) {
        this.jdbcTemplate = jdbcTemplate;
        this.pythonClient = pythonClient;
    }

    @GetMapping("/api/health")
    public ResponseEntity<ApiResponse<Map<String, String>>> health() {
        Map<String, String> status = new LinkedHashMap<>();
        status.put("status", "UP");
        try {
            jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            status.put("database", "UP");
        } catch (RuntimeException e) {
            status.put("database", "DOWN");
            status.put("status", "DEGRADED");
        }
        status.put("audioService", pythonClient.isHealthy() ? "UP" : "DOWN");
        return ResponseEntity.ok(ApiResponse.success(status));
    }
}
