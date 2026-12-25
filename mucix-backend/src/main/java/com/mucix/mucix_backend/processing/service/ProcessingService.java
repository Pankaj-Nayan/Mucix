package com.mucix.mucix_backend.processing.service;

import com.mucix.mucix_backend.audio.entity.Audio;
import com.mucix.mucix_backend.audio.repository.AudioRepository;
import com.mucix.mucix_backend.common.dto.FileDownload;
import com.mucix.mucix_backend.common.exception.ConflictException;
import com.mucix.mucix_backend.common.exception.ResourceNotFoundException;
import com.mucix.mucix_backend.common.security.CurrentUserService;
import com.mucix.mucix_backend.processing.dto.AudioStemResponse;
import com.mucix.mucix_backend.processing.dto.ProcessingJobResponse;
import com.mucix.mucix_backend.processing.dto.ProcessingResultsResponse;
import com.mucix.mucix_backend.processing.entity.AudioStem;
import com.mucix.mucix_backend.processing.entity.ProcessingJob;
import com.mucix.mucix_backend.processing.entity.ProcessingStatus;
import com.mucix.mucix_backend.processing.entity.StemType;
import com.mucix.mucix_backend.processing.event.SeparationRequestedEvent;
import com.mucix.mucix_backend.processing.repository.AudioStemRepository;
import com.mucix.mucix_backend.processing.repository.ProcessingJobRepository;
import com.mucix.mucix_backend.storage.FileStorageService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

@Service
public class ProcessingService {

    private final ProcessingJobRepository jobRepository;
    private final AudioStemRepository stemRepository;
    private final AudioRepository audioRepository;
    private final FileStorageService storage;
    private final CurrentUserService currentUser;
    private final ApplicationEventPublisher events;

    public ProcessingService(ProcessingJobRepository jobRepository, AudioStemRepository stemRepository,
                             AudioRepository audioRepository, FileStorageService storage,
                             CurrentUserService currentUser, ApplicationEventPublisher events) {
        this.jobRepository = jobRepository;
        this.stemRepository = stemRepository;
        this.audioRepository = audioRepository;
        this.storage = storage;
        this.currentUser = currentUser;
        this.events = events;
    }

    /**
     * Queues a Demucs separation for the song. The heavy work runs in
     * {@link SeparationWorker} once this transaction commits.
     */
    @Transactional
    public ProcessingJobResponse separate(Long audioId) {
        Audio audio = audioRepository.findByIdAndOwnerId(audioId, currentUser.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Audio", "id", audioId));
        if (jobRepository.existsByAudioIdAndStatusIn(audioId,
                EnumSet.of(ProcessingStatus.PENDING, ProcessingStatus.PROCESSING))) {
            throw new ConflictException("A separation job is already running for this song");
        }
        ProcessingJob job = new ProcessingJob();
        job.setAudio(audio);
        job.setStatus(ProcessingStatus.PENDING);
        job = jobRepository.save(job);
        job.setOutputDirectory("stems/" + audio.getId() + "/" + job.getId());

        events.publishEvent(new SeparationRequestedEvent(job.getId()));
        return ProcessingJobResponse.from(job);
    }

    @Transactional(readOnly = true)
    public ProcessingJobResponse getStatus(Long jobId) {
        return ProcessingJobResponse.from(loadOwned(jobId));
    }

    @Transactional(readOnly = true)
    public ProcessingResultsResponse getResults(Long jobId) {
        ProcessingJob job = loadOwned(jobId);
        ProcessingResultsResponse response = new ProcessingResultsResponse();
        response.setJobId(job.getId());
        response.setAudioId(job.getAudio().getId());
        response.setStatus(job.getStatus().name());
        response.setStems(job.getStatus() == ProcessingStatus.COMPLETED
                ? job.getStems().stream().map(AudioStemResponse::from).toList()
                : List.of());
        return response;
    }

    @Transactional(readOnly = true)
    public List<ProcessingJobResponse> getJobsForAudio(Long audioId) {
        audioRepository.findByIdAndOwnerId(audioId, currentUser.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Audio", "id", audioId));
        return jobRepository.findByAudioIdOrderByCreatedAtDesc(audioId).stream()
                .map(ProcessingJobResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public FileDownload openStem(Long jobId, String stemName) {
        ProcessingJob job = loadOwned(jobId);
        StemType type = StemType.fromName(stemName);
        AudioStem stem = stemRepository.findByJobIdAndStemType(job.getId(), type)
                .orElseThrow(() -> new ResourceNotFoundException("Stem '" + stemName + "' not found for job " + jobId));
        String fileName = safeTitle(job.getAudio().getTitle()) + " - " + type.name().toLowerCase(Locale.ROOT) + ".wav";
        return new FileDownload(storage.loadAsResource(stem.getStoragePath()), fileName, "audio/wav");
    }

    private ProcessingJob loadOwned(Long jobId) {
        return jobRepository.findOwnedById(jobId, currentUser.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Processing job", "id", jobId));
    }

    private static String safeTitle(String title) {
        return title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
    }
}
