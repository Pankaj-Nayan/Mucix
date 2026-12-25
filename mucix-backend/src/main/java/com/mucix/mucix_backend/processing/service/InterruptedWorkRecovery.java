package com.mucix.mucix_backend.processing.service;

import com.mucix.mucix_backend.evaluation.repository.EvaluationRepository;
import com.mucix.mucix_backend.processing.entity.ProcessingStatus;
import com.mucix.mucix_backend.processing.repository.ProcessingJobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.EnumSet;

/**
 * Background work runs in-process, so jobs that were PENDING/PROCESSING when the
 * server stopped can never finish. Mark them FAILED at startup so users can retry.
 */
@Component
public class InterruptedWorkRecovery {

    private static final Logger log = LoggerFactory.getLogger(InterruptedWorkRecovery.class);
    private static final String MESSAGE = "Interrupted by a server restart. Please try again.";

    private final ProcessingJobRepository jobRepository;
    private final EvaluationRepository evaluationRepository;

    public InterruptedWorkRecovery(ProcessingJobRepository jobRepository, EvaluationRepository evaluationRepository) {
        this.jobRepository = jobRepository;
        this.evaluationRepository = evaluationRepository;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void failInterruptedWork() {
        EnumSet<ProcessingStatus> active = EnumSet.of(ProcessingStatus.PENDING, ProcessingStatus.PROCESSING);
        var jobs = jobRepository.findByStatusIn(active);
        jobs.forEach(job -> {
            job.setStatus(ProcessingStatus.FAILED);
            job.setErrorMessage(MESSAGE);
            job.setCompletedAt(Instant.now());
        });
        var evaluations = evaluationRepository.findByStatusIn(active);
        evaluations.forEach(e -> {
            e.setStatus(ProcessingStatus.FAILED);
            e.setErrorMessage(MESSAGE);
            e.setCompletedAt(Instant.now());
        });
        if (!jobs.isEmpty() || !evaluations.isEmpty()) {
            log.warn("Marked {} separation job(s) and {} evaluation(s) as FAILED after restart",
                    jobs.size(), evaluations.size());
        }
    }
}
