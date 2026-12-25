package com.mucix.mucix_backend.dashboard.service;

import com.mucix.mucix_backend.audio.entity.Audio;
import com.mucix.mucix_backend.audio.repository.AudioRepository;
import com.mucix.mucix_backend.common.security.CurrentUserService;
import com.mucix.mucix_backend.dashboard.dto.ActivityItem;
import com.mucix.mucix_backend.dashboard.dto.DashboardSummaryResponse;
import com.mucix.mucix_backend.evaluation.entity.Evaluation;
import com.mucix.mucix_backend.evaluation.repository.EvaluationRepository;
import com.mucix.mucix_backend.practice.entity.PracticeSession;
import com.mucix.mucix_backend.practice.repository.PracticeSessionRepository;
import com.mucix.mucix_backend.processing.entity.ProcessingJob;
import com.mucix.mucix_backend.processing.entity.ProcessingStatus;
import com.mucix.mucix_backend.processing.repository.ProcessingJobRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class DashboardService {

    private static final int RECENT_LIMIT = 8;

    private final AudioRepository audioRepository;
    private final ProcessingJobRepository jobRepository;
    private final PracticeSessionRepository sessionRepository;
    private final EvaluationRepository evaluationRepository;
    private final CurrentUserService currentUser;

    public DashboardService(AudioRepository audioRepository, ProcessingJobRepository jobRepository,
                            PracticeSessionRepository sessionRepository, EvaluationRepository evaluationRepository,
                            CurrentUserService currentUser) {
        this.audioRepository = audioRepository;
        this.jobRepository = jobRepository;
        this.sessionRepository = sessionRepository;
        this.evaluationRepository = evaluationRepository;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public DashboardSummaryResponse getSummary() {
        Long userId = currentUser.getUserId();
        Pageable recent = PageRequest.of(0, RECENT_LIMIT);

        List<ActivityItem> activity = new ArrayList<>();
        for (Audio a : audioRepository.findByOwnerIdOrderByCreatedAtDesc(userId).stream().limit(RECENT_LIMIT).toList()) {
            activity.add(new ActivityItem("UPLOAD", a.getId(), a.getId(), a.getTitle(), null, null, a.getCreatedAt()));
        }
        for (ProcessingJob j : jobRepository.findRecentByOwner(userId, recent)) {
            activity.add(new ActivityItem("SEPARATION", j.getId(), j.getAudio().getId(), j.getAudio().getTitle(),
                    j.getStatus().name(), null, j.getCompletedAt() != null ? j.getCompletedAt() : j.getCreatedAt()));
        }
        for (PracticeSession s : sessionRepository.findRecentByUser(userId, recent)) {
            activity.add(new ActivityItem("PRACTICE", s.getId(), s.getAudio().getId(), s.getAudio().getTitle(),
                    s.getStatus().name(), null, s.getUpdatedAt()));
        }
        for (Evaluation e : evaluationRepository.findRecentByUser(userId, recent)) {
            activity.add(new ActivityItem("EVALUATION", e.getId(), e.getSession().getAudio().getId(),
                    e.getSession().getAudio().getTitle(), e.getStatus().name(), e.getOverallScore(),
                    e.getCompletedAt() != null ? e.getCompletedAt() : e.getCreatedAt()));
        }
        activity.sort(Comparator.comparing(ActivityItem::timestamp, Comparator.nullsLast(Comparator.reverseOrder())));

        long active = jobRepository.countByOwnerAndStatus(userId, ProcessingStatus.PENDING)
                + jobRepository.countByOwnerAndStatus(userId, ProcessingStatus.PROCESSING);
        return new DashboardSummaryResponse(
                audioRepository.countByOwnerId(userId),
                jobRepository.countByOwnerAndStatus(userId, ProcessingStatus.COMPLETED),
                active,
                sessionRepository.countByUserId(userId),
                evaluationRepository.countByUserAndStatus(userId, ProcessingStatus.COMPLETED),
                evaluationRepository.averageOverallScore(userId),
                activity.stream().limit(RECENT_LIMIT).toList());
    }
}
