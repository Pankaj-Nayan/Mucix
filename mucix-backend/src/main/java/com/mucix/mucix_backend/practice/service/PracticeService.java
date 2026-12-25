package com.mucix.mucix_backend.practice.service;

import com.mucix.mucix_backend.audio.entity.Audio;
import com.mucix.mucix_backend.audio.repository.AudioRepository;
import com.mucix.mucix_backend.auth.repository.UserRepository;
import com.mucix.mucix_backend.common.dto.FileDownload;
import com.mucix.mucix_backend.common.exception.ConflictException;
import com.mucix.mucix_backend.common.exception.ResourceNotFoundException;
import com.mucix.mucix_backend.common.security.CurrentUserService;
import com.mucix.mucix_backend.evaluation.entity.Evaluation;
import com.mucix.mucix_backend.evaluation.repository.EvaluationRepository;
import com.mucix.mucix_backend.practice.dto.EvaluationSummary;
import com.mucix.mucix_backend.practice.dto.PracticeSessionRequest;
import com.mucix.mucix_backend.practice.dto.PracticeSessionResponse;
import com.mucix.mucix_backend.practice.entity.BackingTrack;
import com.mucix.mucix_backend.practice.entity.PracticeSession;
import com.mucix.mucix_backend.practice.entity.PracticeStatus;
import com.mucix.mucix_backend.practice.repository.PracticeSessionRepository;
import com.mucix.mucix_backend.processing.entity.ProcessingJob;
import com.mucix.mucix_backend.processing.entity.ProcessingStatus;
import com.mucix.mucix_backend.processing.repository.ProcessingJobRepository;
import com.mucix.mucix_backend.storage.AudioFileValidator;
import com.mucix.mucix_backend.storage.FileStorageService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class PracticeService {

    private static final double MAX_RECORDING_SECONDS = 20 * 60;

    private final PracticeSessionRepository sessionRepository;
    private final AudioRepository audioRepository;
    private final UserRepository userRepository;
    private final ProcessingJobRepository jobRepository;
    private final EvaluationRepository evaluationRepository;
    private final FileStorageService storage;
    private final AudioFileValidator validator;
    private final CurrentUserService currentUser;

    public PracticeService(PracticeSessionRepository sessionRepository, AudioRepository audioRepository,
                           UserRepository userRepository, ProcessingJobRepository jobRepository,
                           EvaluationRepository evaluationRepository, FileStorageService storage,
                           AudioFileValidator validator, CurrentUserService currentUser) {
        this.sessionRepository = sessionRepository;
        this.audioRepository = audioRepository;
        this.userRepository = userRepository;
        this.jobRepository = jobRepository;
        this.evaluationRepository = evaluationRepository;
        this.storage = storage;
        this.validator = validator;
        this.currentUser = currentUser;
    }

    @Transactional
    public PracticeSessionResponse createSession(PracticeSessionRequest request) {
        Long userId = currentUser.getUserId();
        Audio audio = audioRepository.findByIdAndOwnerId(request.getAudioId(), userId)
                .orElseThrow(() -> new ResourceNotFoundException("Audio", "id", request.getAudioId()));
        BackingTrack backingTrack = request.getBackingTrack() == null ? BackingTrack.INSTRUMENTAL : request.getBackingTrack();
        ProcessingJob job = jobRepository
                .findFirstByAudioIdAndStatusOrderByCompletedAtDesc(audio.getId(), ProcessingStatus.COMPLETED)
                .orElse(null);
        if (backingTrack == BackingTrack.INSTRUMENTAL && job == null) {
            throw new ConflictException("Separate this song first: the instrumental track is created by stem separation");
        }
        PracticeSession session = new PracticeSession();
        session.setUser(userRepository.getReferenceById(userId));
        session.setAudio(audio);
        session.setProcessingJob(job);
        session.setBackingTrack(backingTrack);
        session.setStatus(PracticeStatus.ACTIVE);
        return PracticeSessionResponse.from(sessionRepository.save(session), null);
    }

    @Transactional(readOnly = true)
    public PracticeSessionResponse getSession(Long id) {
        PracticeSession session = loadOwned(id);
        return PracticeSessionResponse.from(session, latestEvaluations(List.of(session)).get(session.getId()));
    }

    @Transactional(readOnly = true)
    public List<PracticeSessionResponse> getUserSessions(Long audioId) {
        Long userId = currentUser.getUserId();
        List<PracticeSession> sessions = audioId == null
                ? sessionRepository.findAllByUser(userId)
                : sessionRepository.findAllByUserAndAudio(userId, audioId);
        Map<Long, EvaluationSummary> latest = latestEvaluations(sessions);
        return sessions.stream().map(s -> PracticeSessionResponse.from(s, latest.get(s.getId()))).toList();
    }

    /**
     * Saves (or replaces) the session's recording.
     *
     * @param durationSeconds    recording length as measured by the browser
     * @param startOffsetSeconds song position where playback started when recording began
     */
    @Transactional
    public PracticeSessionResponse saveRecording(Long id, MultipartFile file, Double durationSeconds,
                                                 Double startOffsetSeconds) {
        PracticeSession session = loadOwned(id);
        if (!session.getStatus().isOpen()) {
            throw new ConflictException("Session is " + session.getStatus().name().toLowerCase()
                    + "; recordings can only be saved to open sessions");
        }
        if (evaluationRepository.existsBySessionIdAndStatusIn(id,
                EnumSet.of(ProcessingStatus.PENDING, ProcessingStatus.PROCESSING))) {
            throw new ConflictException("This recording is being evaluated; wait until the evaluation finishes");
        }
        if (durationSeconds != null && (durationSeconds < 0 || durationSeconds > MAX_RECORDING_SECONDS)) {
            throw new IllegalArgumentException("Recording duration must be between 0 and 20 minutes");
        }
        if (startOffsetSeconds != null && startOffsetSeconds < 0) {
            throw new IllegalArgumentException("startOffsetSeconds must not be negative");
        }
        String extension = validator.validate(file, AudioFileValidator.RECORDING_EXTENSIONS);
        String newPath = storage.store(file, "recordings/" + session.getUser().getId(), extension);
        String previousPath = session.getRecordingPath();

        session.setRecordingPath(newPath);
        session.setRecordingContentType(file.getContentType() != null ? file.getContentType() : "audio/" + extension);
        session.setRecordingSizeBytes(file.getSize());
        session.setRecordingDurationSeconds(durationSeconds);
        session.setStartOffsetSeconds(startOffsetSeconds == null ? 0.0 : startOffsetSeconds);
        session.setRecordedAt(Instant.now());
        session.setStatus(PracticeStatus.RECORDED);

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    storage.delete(previousPath);
                } else {
                    storage.delete(newPath);
                }
            }
        });
        return PracticeSessionResponse.from(session, latestEvaluations(List.of(session)).get(session.getId()));
    }

    @Transactional(readOnly = true)
    public FileDownload openRecording(Long id) {
        PracticeSession session = loadOwned(id);
        if (session.getRecordingPath() == null) {
            throw new ResourceNotFoundException("This session has no recording yet");
        }
        String extension = AudioFileValidator.extensionOf(session.getRecordingPath());
        return new FileDownload(storage.loadAsResource(session.getRecordingPath()),
                "practice-" + session.getId() + "." + extension, session.getRecordingContentType());
    }

    @Transactional
    public PracticeSessionResponse completeSession(Long id) {
        PracticeSession session = loadOwned(id);
        if (!session.getStatus().isOpen()) {
            throw new ConflictException("Only open sessions can be completed");
        }
        session.setStatus(PracticeStatus.COMPLETED);
        session.setCompletedAt(Instant.now());
        return PracticeSessionResponse.from(session, latestEvaluations(List.of(session)).get(session.getId()));
    }

    @Transactional
    public PracticeSessionResponse cancelSession(Long id) {
        PracticeSession session = loadOwned(id);
        if (!session.getStatus().isOpen()) {
            throw new ConflictException("Only open sessions can be cancelled");
        }
        session.setStatus(PracticeStatus.CANCELLED);
        session.setCompletedAt(Instant.now());
        return PracticeSessionResponse.from(session, latestEvaluations(List.of(session)).get(session.getId()));
    }

    private PracticeSession loadOwned(Long id) {
        return sessionRepository.findOwnedById(id, currentUser.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Practice session", "id", id));
    }

    private Map<Long, EvaluationSummary> latestEvaluations(List<PracticeSession> sessions) {
        Map<Long, EvaluationSummary> latest = new HashMap<>();
        if (sessions.isEmpty()) {
            return latest;
        }
        List<Long> ids = sessions.stream().map(PracticeSession::getId).toList();
        for (Evaluation e : evaluationRepository.findBySessionIds(ids)) {
            latest.putIfAbsent(e.getSession().getId(),
                    new EvaluationSummary(e.getId(), e.getStatus().name(), e.getOverallScore(), e.getCreatedAt()));
        }
        return latest;
    }
}
