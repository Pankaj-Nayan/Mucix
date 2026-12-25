package com.mucix.mucix_backend.evaluation.service;

import com.mucix.mucix_backend.config.AsyncConfig;
import com.mucix.mucix_backend.evaluation.entity.Evaluation;
import com.mucix.mucix_backend.evaluation.event.EvaluationRequestedEvent;
import com.mucix.mucix_backend.evaluation.repository.EvaluationRepository;
import com.mucix.mucix_backend.practice.entity.PracticeSession;
import com.mucix.mucix_backend.processing.client.PythonServiceClient;
import com.mucix.mucix_backend.processing.entity.AudioStem;
import com.mucix.mucix_backend.processing.entity.ProcessingStatus;
import com.mucix.mucix_backend.processing.entity.StemType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;

/**
 * Sends a recording + reference vocal stem to the Python service and stores the result.
 */
@Component
public class EvaluationWorker {

    private static final Logger log = LoggerFactory.getLogger(EvaluationWorker.class);

    private final EvaluationRepository evaluationRepository;
    private final PythonServiceClient pythonClient;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate tx;

    public EvaluationWorker(EvaluationRepository evaluationRepository, PythonServiceClient pythonClient,
                            ObjectMapper objectMapper, TransactionTemplate tx) {
        this.evaluationRepository = evaluationRepository;
        this.pythonClient = pythonClient;
        this.objectMapper = objectMapper;
        this.tx = tx;
    }

    @Async(AsyncConfig.AUDIO_TASK_EXECUTOR)
    @TransactionalEventListener
    public void onEvaluationRequested(EvaluationRequestedEvent event) {
        run(event.evaluationId());
    }

    void run(Long evaluationId) {
        Request request = tx.execute(status -> {
            Evaluation evaluation = evaluationRepository.findById(evaluationId).orElse(null);
            if (evaluation == null || evaluation.getStatus() != ProcessingStatus.PENDING) {
                return null;
            }
            PracticeSession session = evaluation.getSession();
            String vocals = session.getProcessingJob().getStems().stream()
                    .filter(s -> s.getStemType() == StemType.VOCALS)
                    .map(AudioStem::getStoragePath)
                    .findFirst().orElse(null);
            evaluation.setStatus(ProcessingStatus.PROCESSING);
            evaluation.setStartedAt(Instant.now());
            return new Request(session.getRecordingPath(), vocals,
                    session.getStartOffsetSeconds() == null ? 0.0 : session.getStartOffsetSeconds());
        });
        if (request == null) {
            return;
        }
        try {
            if (request.vocalsPath() == null) {
                throw new IllegalStateException("Reference vocal stem is missing");
            }
            JsonNode result = pythonClient.evaluate(request.recordingPath(), request.vocalsPath(), request.offsetSeconds());
            String json = objectMapper.writeValueAsString(result);
            tx.executeWithoutResult(status -> evaluationRepository.findById(evaluationId).ifPresent(e -> {
                JsonNode scores = result.path("scores");
                e.setOverallScore(number(result.path("overall_score")));
                e.setPitchAccuracyScore(number(scores.path("pitch_accuracy")));
                e.setPitchStabilityScore(number(scores.path("pitch_stability")));
                e.setTimingScore(number(scores.path("timing")));
                e.setVoicingScore(number(scores.path("voicing")));
                e.setResultJson(json);
                e.setStatus(ProcessingStatus.COMPLETED);
                e.setCompletedAt(Instant.now());
            }));
        } catch (RuntimeException ex) {
            log.warn("Evaluation {} failed: {}", evaluationId, ex.getMessage());
            tx.executeWithoutResult(status -> evaluationRepository.findById(evaluationId).ifPresent(e -> {
                String message = ex.getMessage() == null ? "Unknown error" : ex.getMessage();
                e.setErrorMessage(message.length() > 1000 ? message.substring(0, 1000) : message);
                e.setStatus(ProcessingStatus.FAILED);
                e.setCompletedAt(Instant.now());
            }));
        }
    }

    private static Double number(JsonNode node) {
        return node != null && node.isNumber() ? node.asDouble() : null;
    }

    private record Request(String recordingPath, String vocalsPath, double offsetSeconds) {
    }
}
