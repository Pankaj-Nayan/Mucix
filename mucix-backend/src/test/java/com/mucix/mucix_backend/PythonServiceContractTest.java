package com.mucix.mucix_backend;

import com.mucix.mucix_backend.common.exception.ExternalServiceException;
import com.mucix.mucix_backend.config.MucixProperties;
import com.mucix.mucix_backend.processing.client.PythonServiceClient;
import com.mucix.mucix_backend.processing.client.dto.PythonAnalysisResult;
import com.mucix.mucix_backend.support.LivePythonService;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * The backend's HTTP client against the real FastAPI service: request field names,
 * response mapping and error translation must agree on both sides.
 */
class PythonServiceContractTest {

    private static final LivePythonService PYTHON = LivePythonService.get();
    private static PythonServiceClient client;

    @BeforeAll
    static void setUp() throws Exception {
        Assumptions.assumeTrue(PYTHON.isAvailable(), () -> "BLOCKED: " + PYTHON.unavailableReason());
        client = clientFor(PYTHON.url());
        Path dir = LivePythonService.STORAGE_ROOT.resolve("contract");
        Files.createDirectories(dir);
        Files.write(dir.resolve("song.wav"), PYTHON.fixture("song.wav"));
        Files.write(dir.resolve("voice.wav"), PYTHON.fixture("voice.wav"));
    }

    private static PythonServiceClient clientFor(String url) {
        MucixProperties properties = new MucixProperties();
        properties.getPythonService().setUrl(url);
        properties.getPythonService().setConnectTimeout(Duration.ofSeconds(2));
        return new PythonServiceClient(properties, JsonMapper.builder().build());
    }

    @Test
    void healthCheck() {
        assertThat(client.isHealthy()).isTrue();
        assertThat(clientFor("http://127.0.0.1:1").isHealthy()).isFalse();
    }

    @Test
    void analyzeMapsEverySnakeCaseField() {
        PythonAnalysisResult result = client.analyze("contract/song.wav");
        assertThat(result.durationSeconds()).isCloseTo(8.0, within(0.05));
        assertThat(result.sampleRate()).isEqualTo(44100);
        assertThat(result.channels()).isEqualTo(2);
        assertThat(result.rmsDb()).isNegative();
        assertThat(result.peakDb()).isLessThanOrEqualTo(0.0);
        assertThat(result.tempoBpm()).isNotNull().isPositive();
        assertThat(result.waveform()).hasSize(200);
    }

    @Test
    void validationErrorsCarryFastApiDetail() {
        assertThatThrownBy(() -> client.analyze("contract/missing.wav"))
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageStartingWith("Audio service error (422): File not found in shared storage")
                .hasMessageContaining("MUCIX_STORAGE_ROOT");
        assertThatThrownBy(() -> client.analyze("../outside.wav"))
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageContaining("escapes the storage root");
    }

    @Test
    void pydanticValidationErrorListIsUnwrapped() {
        // offset_seconds has ge=0: FastAPI answers {"detail": [{"msg": ...}]}
        assertThatThrownBy(() -> client.evaluate("contract/voice.wav", "contract/voice.wav", -5))
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageStartingWith("Audio service error (422): ")
                .hasMessageContaining("greater than or equal to 0");
    }

    @Test
    void evaluateRequestAndResponseShape() {
        JsonNode result = client.evaluate("contract/voice.wav", "contract/voice.wav", 0.0);
        assertThat(result.path("overall_score").isNumber()).isTrue();
        for (String key : new String[]{"pitch_accuracy", "pitch_stability", "timing", "voicing"}) {
            assertThat(result.path("scores").has(key)).as(key).isTrue();
        }
        assertThat(result.path("scores").path("pitch_accuracy").asDouble()).isGreaterThan(95);
    }

    @Test
    void separateRejectsAnOutputDirectoryOutsideStorage() {
        assertThatThrownBy(() -> client.separate("contract/song.wav", "."))
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageContaining("subdirectory of the storage root");
        assertThat(LivePythonService.STORAGE_ROOT.resolve("contract/song.wav")).exists();
    }

    @Test
    void unreachableServiceGivesAnActionableError() {
        assertThatThrownBy(() -> clientFor("http://127.0.0.1:1").analyze("contract/song.wav"))
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageContaining("unreachable")
                .hasMessageContaining("is mucix-python running?");
    }
}
