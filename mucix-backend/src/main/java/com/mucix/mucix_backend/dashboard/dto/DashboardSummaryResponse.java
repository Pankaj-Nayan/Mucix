package com.mucix.mucix_backend.dashboard.dto;

import java.util.List;

public record DashboardSummaryResponse(
        long totalSongs,
        long completedSeparations,
        long activeSeparations,
        long practiceSessions,
        long completedEvaluations,
        Double averageScore,
        List<ActivityItem> recentActivity) {
}
