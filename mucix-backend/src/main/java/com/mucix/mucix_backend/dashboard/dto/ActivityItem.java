package com.mucix.mucix_backend.dashboard.dto;

import java.time.Instant;

/**
 * One entry in the dashboard's recent-activity feed.
 *
 * @param type     UPLOAD, SEPARATION, PRACTICE or EVALUATION
 * @param refId    id of the referenced entity (audio, job, session or evaluation)
 * @param audioId  song the activity belongs to
 */
public record ActivityItem(String type, Long refId, Long audioId, String title, String status,
                           Double score, Instant timestamp) {
}
