package com.mucix.mucix_backend.audio.service;

import com.mucix.mucix_backend.audio.dto.AudioResponse;
import com.mucix.mucix_backend.audio.entity.AnalysisStatus;
import com.mucix.mucix_backend.audio.entity.Audio;
import com.mucix.mucix_backend.audio.event.AudioUploadedEvent;
import com.mucix.mucix_backend.audio.repository.AudioRepository;
import com.mucix.mucix_backend.auth.repository.UserRepository;
import com.mucix.mucix_backend.common.dto.FileDownload;
import com.mucix.mucix_backend.common.exception.ConflictException;
import com.mucix.mucix_backend.common.exception.ResourceNotFoundException;
import com.mucix.mucix_backend.common.security.CurrentUserService;
import com.mucix.mucix_backend.evaluation.repository.EvaluationRepository;
import com.mucix.mucix_backend.practice.entity.PracticeSession;
import com.mucix.mucix_backend.practice.repository.PracticeSessionRepository;
import com.mucix.mucix_backend.processing.dto.ProcessingJobResponse;
import com.mucix.mucix_backend.processing.entity.ProcessingJob;
import com.mucix.mucix_backend.processing.entity.ProcessingStatus;
import com.mucix.mucix_backend.processing.repository.ProcessingJobRepository;
import com.mucix.mucix_backend.storage.AudioFileValidator;
import com.mucix.mucix_backend.storage.FileStorageService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class AudioService {

    private final AudioRepository audioRepository;
    private final UserRepository userRepository;
    private final ProcessingJobRepository jobRepository;
    private final PracticeSessionRepository sessionRepository;
    private final EvaluationRepository evaluationRepository;
    private final FileStorageService storage;
    private final AudioFileValidator validator;
    private final CurrentUserService currentUser;
    private final ApplicationEventPublisher events;

    public AudioService(AudioRepository audioRepository, UserRepository userRepository,
                        ProcessingJobRepository jobRepository, PracticeSessionRepository sessionRepository,
                        EvaluationRepository evaluationRepository, FileStorageService storage,
                        AudioFileValidator validator, CurrentUserService currentUser,
                        ApplicationEventPublisher events) {
        this.audioRepository = audioRepository;
        this.userRepository = userRepository;
        this.jobRepository = jobRepository;
        this.sessionRepository = sessionRepository;
        this.evaluationRepository = evaluationRepository;
        this.storage = storage;
        this.validator = validator;
        this.currentUser = currentUser;
        this.events = events;
    }

    @Transactional
    public AudioResponse upload(MultipartFile file, String title) {
        Long userId = currentUser.getUserId();
        String extension = validator.validate(file, AudioFileValidator.SONG_EXTENSIONS);
        String storagePath = storage.store(file, "uploads/" + userId, extension);
        // If the DB transaction rolls back, don't leave an orphaned file behind
        deleteFileOnRollback(storagePath);

        String originalName = sanitiseFileName(file.getOriginalFilename());
        Audio audio = new Audio();
        audio.setOwner(userRepository.getReferenceById(userId));
        audio.setTitle(resolveTitle(title, originalName));
        audio.setOriginalFileName(originalName);
        audio.setStoragePath(storagePath);
        audio.setContentType(file.getContentType());
        audio.setFormat(extension);
        audio.setSizeBytes(file.getSize());
        audio.setAnalysisStatus(AnalysisStatus.PENDING);
        audio = audioRepository.save(audio);

        events.publishEvent(new AudioUploadedEvent(audio.getId()));
        return AudioResponse.from(audio, null);
    }

    @Transactional(readOnly = true)
    public AudioResponse getById(Long id) {
        Audio audio = loadOwned(id);
        ProcessingJobResponse latest = jobRepository.findByAudioIdOrderByCreatedAtDesc(id).stream()
                .findFirst().map(ProcessingJobResponse::from).orElse(null);
        return AudioResponse.from(audio, latest);
    }

    /**
     * @param search optional case-insensitive match on title or file name
     * @param status optional latest-job status filter: NOT_PROCESSED, PENDING, PROCESSING, COMPLETED, FAILED
     */
    @Transactional(readOnly = true)
    public List<AudioResponse> getAll(String search, String status) {
        Long userId = currentUser.getUserId();
        Map<Long, ProcessingJob> latestByAudio = new HashMap<>();
        for (ProcessingJob job : jobRepository.findAllByOwner(userId)) {
            latestByAudio.putIfAbsent(job.getAudio().getId(), job);
        }
        String needle = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        String statusFilter = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);

        List<AudioResponse> result = new ArrayList<>();
        for (Audio audio : audioRepository.findByOwnerIdOrderByCreatedAtDesc(userId)) {
            if (!needle.isEmpty()
                    && !audio.getTitle().toLowerCase(Locale.ROOT).contains(needle)
                    && !audio.getOriginalFileName().toLowerCase(Locale.ROOT).contains(needle)) {
                continue;
            }
            ProcessingJob latest = latestByAudio.get(audio.getId());
            String latestStatus = latest == null ? "NOT_PROCESSED" : latest.getStatus().name();
            if (!statusFilter.isEmpty() && !statusFilter.equals(latestStatus)) {
                continue;
            }
            result.add(AudioResponse.from(audio, latest == null ? null : ProcessingJobResponse.from(latest)));
        }
        return result;
    }

    @Transactional
    public AudioResponse requestReanalysis(Long id) {
        Audio audio = loadOwned(id);
        audio.setAnalysisStatus(AnalysisStatus.PENDING);
        audio.setAnalysisError(null);
        events.publishEvent(new AudioUploadedEvent(audio.getId()));
        return getById(id);
    }

    @Transactional(readOnly = true)
    public FileDownload openFile(Long id) {
        Audio audio = loadOwned(id);
        return new FileDownload(storage.loadAsResource(audio.getStoragePath()), audio.getOriginalFileName(),
                audio.getContentType() != null ? audio.getContentType() : "application/octet-stream");
    }

    /**
     * Deletes the song together with its separation jobs, stems, practice sessions,
     * recordings and evaluations (database rows and files).
     */
    @Transactional
    public void delete(Long id) {
        Audio audio = loadOwned(id);
        if (jobRepository.existsByAudioIdAndStatusIn(id, EnumSet.of(ProcessingStatus.PENDING, ProcessingStatus.PROCESSING))) {
            throw new ConflictException("This song is being separated. Wait for the job to finish before deleting it.");
        }
        List<String> filesToDelete = new ArrayList<>();
        List<String> directoriesToDelete = new ArrayList<>();

        for (PracticeSession session : sessionRepository.findByAudioId(id)) {
            evaluationRepository.deleteAll(evaluationRepository.findBySessionId(session.getId()));
            if (session.getRecordingPath() != null) {
                filesToDelete.add(session.getRecordingPath());
            }
            sessionRepository.delete(session);
        }
        for (ProcessingJob job : jobRepository.findByAudioIdOrderByCreatedAtDesc(id)) {
            if (job.getOutputDirectory() != null) {
                directoriesToDelete.add(job.getOutputDirectory());
            }
            jobRepository.delete(job);
        }
        filesToDelete.add(audio.getStoragePath());
        audioRepository.delete(audio);

        // Remove files only once the database changes are committed
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                filesToDelete.forEach(storage::delete);
                directoriesToDelete.forEach(storage::deleteDirectory);
            }
        });
    }

    /** Loads a song owned by the current user, or 404 (never reveals other users' songs). */
    public Audio loadOwned(Long id) {
        return audioRepository.findByIdAndOwnerId(id, currentUser.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Audio", "id", id));
    }

    private void deleteFileOnRollback(String storagePath) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        storage.delete(storagePath);
                    }
                }
            });
        }
    }

    private static String sanitiseFileName(String name) {
        if (name == null || name.isBlank()) {
            return "audio";
        }
        // Strip any client-supplied directory components and control characters
        String base = name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"]", "").trim();
        if (base.length() > 255) {
            base = base.substring(base.length() - 255);
        }
        return base.isEmpty() ? "audio" : base;
    }

    private static String resolveTitle(String title, String fileName) {
        String resolved = title != null && !title.isBlank() ? title.trim() : stripExtension(fileName);
        return resolved.length() > 200 ? resolved.substring(0, 200) : resolved;
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
