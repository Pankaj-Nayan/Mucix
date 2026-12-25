package com.mucix.mucix_backend.audio.service;

import com.mucix.mucix_backend.audio.entity.AnalysisStatus;
import com.mucix.mucix_backend.audio.event.AudioUploadedEvent;
import com.mucix.mucix_backend.audio.repository.AudioRepository;
import com.mucix.mucix_backend.config.AsyncConfig;
import com.mucix.mucix_backend.processing.client.PythonServiceClient;
import com.mucix.mucix_backend.processing.client.dto.PythonAnalysisResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.ObjectMapper;

/**
 * Extracts duration, sample rate, tempo and a waveform preview after upload.
 * Runs in the background so uploads stay fast; failures are recorded, never fatal.
 */
@Component
public class AudioAnalysisWorker {

    private static final Logger log = LoggerFactory.getLogger(AudioAnalysisWorker.class);

    private final AudioRepository audioRepository;
    private final PythonServiceClient pythonClient;
    private final ObjectMapper objectMapper;

    public AudioAnalysisWorker(AudioRepository audioRepository, PythonServiceClient pythonClient,
                               ObjectMapper objectMapper) {
        this.audioRepository = audioRepository;
        this.pythonClient = pythonClient;
        this.objectMapper = objectMapper;
    }

    @Async(AsyncConfig.AUDIO_TASK_EXECUTOR)
    @TransactionalEventListener
    public void onAudioUploaded(AudioUploadedEvent event) {
        audioRepository.findById(event.audioId()).ifPresent(audio -> {
            try {
                PythonAnalysisResult result = pythonClient.analyze(audio.getStoragePath());
                audio.setDurationSeconds(result.durationSeconds());
                audio.setSampleRate(result.sampleRate());
                audio.setChannels(result.channels());
                audio.setTempoBpm(result.tempoBpm());
                audio.setWaveformJson(result.waveform() == null ? null
                        : objectMapper.writeValueAsString(result.waveform()));
                audio.setAnalysisStatus(AnalysisStatus.COMPLETED);
                audio.setAnalysisError(null);
            } catch (RuntimeException e) {
                log.warn("Analysis of audio {} failed: {}", audio.getId(), e.getMessage());
                audio.setAnalysisStatus(AnalysisStatus.FAILED);
                audio.setAnalysisError(truncate(e.getMessage(), 500));
            }
            // The song may have been deleted while analysis ran
            if (audioRepository.existsById(audio.getId())) {
                audioRepository.save(audio);
            }
        });
    }

    static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
