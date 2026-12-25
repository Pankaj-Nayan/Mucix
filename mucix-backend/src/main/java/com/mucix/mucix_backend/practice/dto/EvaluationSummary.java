package com.mucix.mucix_backend.practice.dto;

import java.time.Instant;

/**
 * Compact view of a session's latest evaluation (full details live in the evaluation API).
 */
public record EvaluationSummary(Long id, String status, Double overallScore, Instant createdAt) {
}
