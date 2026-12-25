package com.mucix.mucix_backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * Background executors for long-running work.
 *
 * <p>Demucs separation gets its own single thread: the Python service runs one
 * separation at a time anyway, and a dedicated queue means (a) a long separation
 * never starves upload analysis or singing evaluation, and (b) each HTTP call only
 * covers one Demucs run, so it stays inside {@code mucix.python-service.separation-timeout}
 * instead of also waiting for the previous job behind the Python lock.
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    /** Analysis and evaluation (seconds to a few minutes each). */
    public static final String AUDIO_TASK_EXECUTOR = "audioTaskExecutor";

    /** Demucs separation (minutes each), strictly one at a time. */
    public static final String SEPARATION_TASK_EXECUTOR = "separationTaskExecutor";

    @Bean(name = AUDIO_TASK_EXECUTOR)
    public Executor audioTaskExecutor() {
        return executor(2, "mucix-audio-");
    }

    @Bean(name = SEPARATION_TASK_EXECUTOR)
    public Executor separationTaskExecutor() {
        return executor(1, "mucix-separation-");
    }

    private static Executor executor(int threads, String prefix) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(threads);
        executor.setMaxPoolSize(threads);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix(prefix);
        executor.initialize();
        return executor;
    }
}
