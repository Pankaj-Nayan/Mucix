package com.mucix.mucix_backend.evaluation.service;

import com.mucix.mucix_backend.common.exception.ConflictException;
import com.mucix.mucix_backend.common.exception.ResourceNotFoundException;
import com.mucix.mucix_backend.common.security.CurrentUserService;
import com.mucix.mucix_backend.evaluation.dto.EvaluationResponse;
import com.mucix.mucix_backend.evaluation.entity.Evaluation;
import com.mucix.mucix_backend.evaluation.event.EvaluationRequestedEvent;
import com.mucix.mucix_backend.evaluation.repository.EvaluationRepository;
import com.mucix.mucix_backend.practice.entity.PracticeSession;
import com.mucix.mucix_backend.practice.entity.PracticeStatus;
import com.mucix.mucix_backend.practice.repository.PracticeSessionRepository;
import com.mucix.mucix_backend.processing.entity.ProcessingJob;
import com.mucix.mucix_backend.processing.entity.ProcessingStatus;
import com.mucix.mucix_backend.processing.entity.StemType;
import com.mucix.mucix_backend.processing.repository.ProcessingJobRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;

@Service
public class EvaluationService {

    private final EvaluationRepository evaluationRepository;
    private final PracticeSessionRepository sessionRepository;
    private final ProcessingJobRepository jobRepository;
    private final CurrentUserService currentUser;
    private final ApplicationEventPublisher events;

    public EvaluationService(EvaluationRepository evaluationRepository, PracticeSessionRepository sessionRepository,
                             ProcessingJobRepository jobRepository, CurrentUserService currentUser,
                             ApplicationEventPublisher events) {
        this.evaluationRepository = evaluationRepository;
        this.sessionRepository = sessionRepository;
        this.jobRepository = jobRepository;
        this.currentUser = currentUser;
        this.events = events;
    }

    /**
     * Queues an evaluation of the session's recording against the song's isolated vocal stem.
     */
    @Transactional
    public EvaluationResponse evaluate(Long sessionId) {
        PracticeSession session = loadOwnedSession(sessionId);
        if (session.getStatus() == PracticeStatus.CANCELLED) {
            throw new ConflictException("Cancelled sessions cannot be evaluated");
        }
        if (session.getRecordingPath() == null) {
            throw new ConflictException("Record and save your singing before requesting an evaluation");
        }
        if (evaluationRepository.existsBySessionIdAndStatusIn(sessionId,
                EnumSet.of(ProcessingStatus.PENDING, ProcessingStatus.PROCESSING))) {
            throw new ConflictException("An evaluation is already running for this session");
        }
        if (session.getProcessingJob() == null) {
            // ORIGINAL-backing sessions created before separation: attach the latest completed job now
            ProcessingJob job = jobRepository
                    .findFirstByAudioIdAndStatusOrderByCompletedAtDesc(session.getAudio().getId(), ProcessingStatus.COMPLETED)
                    .orElseThrow(() -> new ConflictException(
                            "Evaluation compares your voice with the song's isolated vocals. Separate the song first."));
            session.setProcessingJob(job);
        }
        boolean hasVocals = session.getProcessingJob().getStems().stream()
                .anyMatch(stem -> stem.getStemType() == StemType.VOCALS);
        if (!hasVocals) {
            throw new ConflictException("The separation used by this session has no vocal stem");
        }
        Evaluation evaluation = new Evaluation();
        evaluation.setSession(session);
        evaluation.setStatus(ProcessingStatus.PENDING);
        evaluation = evaluationRepository.save(evaluation);
        events.publishEvent(new EvaluationRequestedEvent(evaluation.getId()));
        return EvaluationResponse.from(evaluation, false);
    }

    @Transactional(readOnly = true)
    public EvaluationResponse getEvaluation(Long evaluationId) {
        Evaluation evaluation = evaluationRepository.findOwnedById(evaluationId, currentUser.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Evaluation", "id", evaluationId));
        return EvaluationResponse.from(evaluation, true);
    }

    @Transactional(readOnly = true)
    public List<EvaluationResponse> getSessionEvaluations(Long sessionId) {
        loadOwnedSession(sessionId);
        return evaluationRepository.findBySessionIdOrderByCreatedAtDesc(sessionId).stream()
                .map(e -> EvaluationResponse.from(e, false)).toList();
    }

    @Transactional(readOnly = true)
    public List<EvaluationResponse> getUserEvaluations() {
        return evaluationRepository.findAllByUser(currentUser.getUserId()).stream()
                .map(e -> EvaluationResponse.from(e, false)).toList();
    }

    private PracticeSession loadOwnedSession(Long sessionId) {
        return sessionRepository.findOwnedById(sessionId, currentUser.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Practice session", "id", sessionId));
    }
}
