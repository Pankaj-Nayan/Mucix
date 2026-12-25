package com.mucix.mucix_backend.processing.service;

import com.mucix.mucix_backend.config.AsyncConfig;
import com.mucix.mucix_backend.processing.client.PythonServiceClient;
import com.mucix.mucix_backend.processing.client.dto.PythonSeparationResult;
import com.mucix.mucix_backend.processing.entity.AudioStem;
import com.mucix.mucix_backend.processing.entity.ProcessingJob;
import com.mucix.mucix_backend.processing.entity.ProcessingStatus;
import com.mucix.mucix_backend.processing.entity.StemType;
import com.mucix.mucix_backend.processing.event.SeparationRequestedEvent;
import com.mucix.mucix_backend.processing.repository.ProcessingJobRepository;
import com.mucix.mucix_backend.storage.FileStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Runs Demucs separation via the Python service. No database transaction is held
 * during the (potentially many-minute) HTTP call.
 */
@Component
public class SeparationWorker {

    private static final Logger log = LoggerFactory.getLogger(SeparationWorker.class);

    private final ProcessingJobRepository jobRepository;
    private final PythonServiceClient pythonClient;
    private final FileStorageService storage;
    private final TransactionTemplate tx;

    public SeparationWorker(ProcessingJobRepository jobRepository, PythonServiceClient pythonClient,
                            FileStorageService storage, TransactionTemplate tx) {
        this.jobRepository = jobRepository;
        this.pythonClient = pythonClient;
        this.storage = storage;
        this.tx = tx;
    }

    @Async(AsyncConfig.SEPARATION_TASK_EXECUTOR)
    @TransactionalEventListener
    public void onSeparationRequested(SeparationRequestedEvent event) {
        run(event.jobId());
    }

    void run(Long jobId) {
        String[] paths = tx.execute(status -> {
            ProcessingJob job = jobRepository.findById(jobId).orElse(null);
            if (job == null || job.getStatus() != ProcessingStatus.PENDING) {
                return null;
            }
            job.setStatus(ProcessingStatus.PROCESSING);
            job.setStartedAt(Instant.now());
            return new String[]{job.getAudio().getStoragePath(), job.getOutputDirectory()};
        });
        if (paths == null) {
            return;
        }

        try {
            PythonSeparationResult result = pythonClient.separate(paths[0], paths[1]);
            Map<StemType, PythonSeparationResult.Stem> stems = validateStems(result);
            tx.executeWithoutResult(status -> {
                ProcessingJob job = jobRepository.findById(jobId).orElseThrow();
                for (Map.Entry<StemType, PythonSeparationResult.Stem> entry : stems.entrySet()) {
                    AudioStem stem = new AudioStem();
                    stem.setStemType(entry.getKey());
                    stem.setStoragePath(entry.getValue().path());
                    stem.setSizeBytes(storage.size(entry.getValue().path()));
                    stem.setDurationSeconds(entry.getValue().durationSeconds());
                    job.addStem(stem);
                }
                job.setModel(result.model());
                job.setProcessingSeconds(result.processingSeconds());
                job.setStatus(ProcessingStatus.COMPLETED);
                job.setCompletedAt(Instant.now());
            });
            log.info("Separation job {} completed in {}s", jobId, result.processingSeconds());
        } catch (RuntimeException e) {
            log.warn("Separation job {} failed: {}", jobId, e.getMessage());
            markFailed(jobId, e.getMessage());
            storage.deleteDirectory(paths[1]);
        }
    }

    /** Every expected stem must be reported and present in shared storage. */
    private Map<StemType, PythonSeparationResult.Stem> validateStems(PythonSeparationResult result) {
        Map<StemType, PythonSeparationResult.Stem> stems = new HashMap<>();
        if (result.stems() != null) {
            for (PythonSeparationResult.Stem stem : result.stems()) {
                stems.put(StemType.fromName(stem.name()), stem);
            }
        }
        Set<StemType> missing = EnumSet.allOf(StemType.class);
        missing.removeAll(stems.keySet());
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Audio service did not return stems: " + missing);
        }
        for (PythonSeparationResult.Stem stem : stems.values()) {
            if (!storage.exists(stem.path())) {
                throw new IllegalStateException("Stem file not found in shared storage: " + stem.path()
                        + " (check that both services use the same MUCIX_STORAGE_ROOT)");
            }
        }
        return stems;
    }

    private void markFailed(Long jobId, String message) {
        tx.executeWithoutResult(status -> jobRepository.findById(jobId).ifPresent(job -> {
            job.setStatus(ProcessingStatus.FAILED);
            job.setErrorMessage(message == null ? "Unknown error"
                    : message.length() > 1000 ? message.substring(0, 1000) : message);
            job.setCompletedAt(Instant.now());
        }));
    }
}
