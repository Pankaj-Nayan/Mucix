package com.mucix.mucix_backend;

import com.mucix.mucix_backend.support.LiveIntegrationTestSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole pipeline against the real Python service: upload → Demucs separation → stems →
 * practice session → recording → singing evaluation. One real separation is shared by the tests.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AudioPipelineIntegrationTest extends LiveIntegrationTestSupport {

    private static final Duration SEPARATION_TIMEOUT = Duration.ofMinutes(10);
    private static final Duration EVALUATION_TIMEOUT = Duration.ofMinutes(3);
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    private String owner;
    private String stranger;
    private long audioId;
    private long jobId;
    private long originalSessionId;
    private JsonNode acceptedJob;
    private int instrumentalBeforeSeparationStatus;
    private String instrumentalBeforeSeparationMessage;
    private int secondSeparationStatus;

    @BeforeAll
    void separateFixtureSongOnce() throws Exception {
        assumePythonAvailable();
        owner = register("Singer");
        stranger = register("Stranger");
        audioId = uploadFixtureSong(owner, "Pipeline Song");

        // Before separation: no instrumental yet, but singing along to the original is allowed
        MvcResult instrumental = createSession(owner, audioId, "INSTRUMENTAL").andReturn();
        instrumentalBeforeSeparationStatus = instrumental.getResponse().getStatus();
        instrumentalBeforeSeparationMessage = json(instrumental).path("message").asString();
        originalSessionId = data(createSession(owner, audioId, "ORIGINAL").andExpect(status().isCreated()))
                .path("id").asLong();

        acceptedJob = data(mvc.perform(post("/api/processing/separate/" + audioId).header("Authorization", owner))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value("Audio separation started")));
        jobId = acceptedJob.path("id").asLong();
        secondSeparationStatus = mvc.perform(post("/api/processing/separate/" + audioId)
                .header("Authorization", owner)).andReturn().getResponse().getStatus();

        // A second song's separation queues behind the first ...
        long queuedAudio = uploadFixtureSong(owner, "Queued Song");
        queuedJobId = data(mvc.perform(post("/api/processing/separate/" + queuedAudio)
                .header("Authorization", owner)).andExpect(status().isAccepted())).path("id").asLong();
        // ... and analysis of a fresh upload must not wait for either of them
        long lateUpload = uploadFixtureSong(owner, "Late Upload");
        awaitData("/api/audio/" + lateUpload, owner,
                d -> "COMPLETED".equals(d.path("analysisStatus").asString()), Duration.ofSeconds(60));
        firstJobStatusWhenLateAnalysisFinished = data(mvc.perform(get("/api/processing/status/" + jobId)
                .header("Authorization", owner))).path("status").asString();

        JsonNode done = awaitData("/api/processing/status/" + jobId, owner, statusIn("COMPLETED", "FAILED"),
                SEPARATION_TIMEOUT);
        assertThat(done.path("status").asString()).as("job error: %s", done.path("errorMessage"))
                .isEqualTo("COMPLETED");
    }

    private long queuedJobId;
    private String firstJobStatusWhenLateAnalysisFinished;

    @Test
    void separationsRunOneAtATimeWithoutBlockingAnalysis() throws Exception {
        assertThat(firstJobStatusWhenLateAnalysisFinished).isIn("PENDING", "PROCESSING");

        JsonNode first = data(mvc.perform(get("/api/processing/status/" + jobId).header("Authorization", owner)));
        JsonNode queued = awaitData("/api/processing/status/" + queuedJobId, owner,
                statusIn("COMPLETED", "FAILED"), SEPARATION_TIMEOUT);
        assertThat(queued.path("status").asString()).as("queued job error: %s", queued.path("errorMessage"))
                .isEqualTo("COMPLETED");
        java.time.Instant firstDone = java.time.Instant.parse(first.path("completedAt").asString());
        java.time.Instant queuedStarted = java.time.Instant.parse(queued.path("startedAt").asString());
        assertThat(queuedStarted).isAfterOrEqualTo(firstDone);
    }

    // ------------------------------------------------------------------ processing job

    @Test
    void startingAJobReturnsPendingAndRejectsAConcurrentStart() {
        assertThat(acceptedJob.path("status").asString()).isEqualTo("PENDING");
        assertThat(acceptedJob.path("audioId").asLong()).isEqualTo(audioId);
        assertThat(secondSeparationStatus).isEqualTo(409);
    }

    @Test
    void completedJobRecordsModelTimingAndAppearsOnTheSong() throws Exception {
        mvc.perform(get("/api/processing/status/" + jobId).header("Authorization", owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.model").value("htdemucs"))
                .andExpect(jsonPath("$.data.errorMessage").doesNotExist())
                .andExpect(jsonPath("$.data.startedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.completedAt").isNotEmpty());
        JsonNode status = data(mvc.perform(get("/api/processing/status/" + jobId).header("Authorization", owner)));
        assertThat(status.path("processingSeconds").asDouble()).isPositive();

        mvc.perform(get("/api/audio/" + audioId).header("Authorization", owner))
                .andExpect(jsonPath("$.data.latestJob.id").value(jobId))
                .andExpect(jsonPath("$.data.latestJob.status").value("COMPLETED"));
        mvc.perform(get("/api/audio").param("status", "COMPLETED").header("Authorization", owner))
                .andExpect(jsonPath("$.data[*].id").value(org.hamcrest.Matchers.hasItem((int) audioId)))
                .andExpect(jsonPath("$.data[*].latestJob.status").value(org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is("COMPLETED"))));
        mvc.perform(get("/api/processing/audio/" + audioId + "/jobs").header("Authorization", owner))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(jobId));
    }

    @Test
    void resultsListFiveStemsThatExistInSharedStorage() throws Exception {
        JsonNode results = data(mvc.perform(get("/api/processing/results/" + jobId).header("Authorization", owner))
                .andExpect(status().isOk()));
        assertThat(results.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(results.path("audioId").asLong()).isEqualTo(audioId);

        Set<String> names = new HashSet<>();
        for (JsonNode stem : results.path("stems")) {
            String name = stem.path("name").asString();
            names.add(name);
            String lower = name.toLowerCase();
            assertThat(stem.path("fileUrl").asString()).isEqualTo("/api/processing/jobs/" + jobId + "/stems/" + lower);
            assertThat(stem.path("durationSeconds").asDouble()).isCloseTo(8.0, within(0.05));

            // The path the Python service reported resolves inside the backend's storage root
            Path file = storageRoot.resolve("stems/" + audioId + "/" + jobId + "/" + lower + ".wav");
            assertThat(file).exists();
            assertThat(stem.path("sizeBytes").asLong()).isEqualTo(Files.size(file));
        }
        assertThat(names).containsExactlyInAnyOrder("VOCALS", "DRUMS", "BASS", "OTHER", "INSTRUMENTAL");
        assertThat(storageRoot.resolve("stems/" + audioId + "/" + jobId + "/.work")).doesNotExist();
    }

    @Test
    void stemsCanBeStreamedAndDownloaded() throws Exception {
        for (String stem : new String[]{"vocals", "drums", "bass", "other", "instrumental"}) {
            MvcResult result = mvc.perform(get("/api/processing/jobs/" + jobId + "/stems/" + stem)
                            .header("Authorization", owner))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Type", "audio/wav"))
                    .andExpect(header().string("Content-Disposition", startsWith("inline")))
                    .andReturn();
            byte[] body = result.getResponse().getContentAsByteArray();
            assertThat(body).isEqualTo(Files.readAllBytes(
                    storageRoot.resolve("stems/" + audioId + "/" + jobId + "/" + stem + ".wav")));
            assertThat(new String(body, 0, 4)).isEqualTo("RIFF");
        }
        mvc.perform(get("/api/processing/jobs/" + jobId + "/stems/INSTRUMENTAL").param("download", "true")
                        .header("Authorization", owner))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", startsWith("attachment")))
                .andExpect(header().string("Content-Disposition", containsString("Pipeline%20Song%20-%20instrumental.wav")));
    }

    @Test
    void unknownStemsAndOtherUsersAreRejected() throws Exception {
        mvc.perform(get("/api/processing/jobs/" + jobId + "/stems/piano").header("Authorization", owner))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Unknown stem type: piano"));
        mvc.perform(get("/api/processing/jobs/" + jobId + "/stems/vocals").header("Authorization", stranger))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/processing/results/" + jobId).header("Authorization", stranger))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/processing/separate/" + audioId).header("Authorization", stranger))
                .andExpect(status().isNotFound());
    }

    @Test
    void separationOfUndecodableAudioFailsWithThePythonErrorAndLeavesNoFiles() throws Exception {
        long badId = data(upload(owner, "broken.wav", "audio/wav",
                AudioUploadIntegrationTest.riffHeaderThenGarbage(), null)).path("id").asLong();
        long badJob = data(mvc.perform(post("/api/processing/separate/" + badId).header("Authorization", owner))
                .andExpect(status().isAccepted())).path("id").asLong();

        JsonNode failed = awaitData("/api/processing/status/" + badJob, owner, statusIn("COMPLETED", "FAILED"),
                SEPARATION_TIMEOUT);
        assertThat(failed.path("status").asString()).isEqualTo("FAILED");
        assertThat(failed.path("errorMessage").asString())
                .startsWith("Audio service error (422)").contains("could not be read as audio");
        mvc.perform(get("/api/processing/results/" + badJob).header("Authorization", owner))
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andExpect(jsonPath("$.data.stems.length()").value(0));
        assertThat(storageRoot.resolve("stems/" + badId + "/" + badJob)).doesNotExist();

        // A failed job does not block a retry
        mvc.perform(post("/api/processing/separate/" + badId).header("Authorization", owner))
                .andExpect(status().isAccepted());
    }

    // ------------------------------------------------------------------ practice sessions

    @Test
    void instrumentalSessionRequiresASeparatedSong() {
        assertThat(instrumentalBeforeSeparationStatus).isEqualTo(409);
        assertThat(instrumentalBeforeSeparationMessage).contains("Separate this song first");
    }

    @Test
    void practiceSessionLifecycle() throws Exception {
        JsonNode created = data(createSession(owner, audioId, null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value("Practice session created")));
        long sessionId = created.path("id").asLong();
        assertThat(created.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(created.path("backingTrack").asString()).isEqualTo("INSTRUMENTAL");
        assertThat(created.path("processingJobId").asLong()).isEqualTo(jobId);
        assertThat(created.path("audioTitle").asString()).isEqualTo("Pipeline Song");
        assertThat(created.path("hasRecording").asBoolean()).isFalse();

        mvc.perform(get("/api/practice/sessions/" + sessionId).header("Authorization", owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(sessionId))
                .andExpect(jsonPath("$.data.audioDurationSeconds").value(org.hamcrest.Matchers.closeTo(8.0, 0.05)));
        JsonNode forSong = data(mvc.perform(get("/api/practice/sessions").param("audioId", String.valueOf(audioId))
                .header("Authorization", owner)));
        Set<Long> ids = new HashSet<>();
        forSong.forEach(s -> ids.add(s.path("id").asLong()));
        assertThat(ids).contains(sessionId, originalSessionId);
        mvc.perform(get("/api/practice/sessions").header("Authorization", stranger))
                .andExpect(jsonPath("$.data.length()").value(0));
        mvc.perform(get("/api/practice/sessions/" + sessionId).header("Authorization", stranger))
                .andExpect(status().isNotFound());

        // Recording upload, validation and download
        byte[] voice = PYTHON.fixture("voice.wav");
        mvc.perform(recording(sessionId, "take.txt", "text/plain", "hello".getBytes(), "0"))
                .andExpect(status().isBadRequest());
        mvc.perform(recording(sessionId, "take.wav", "audio/wav", voice, "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("startOffsetSeconds must not be negative"));
        JsonNode recorded = data(mvc.perform(recording(sessionId, "take.wav", "audio/wav", voice, "0"))
                .andExpect(status().isOk()));
        assertThat(recorded.path("status").asString()).isEqualTo("RECORDED");
        assertThat(recorded.path("hasRecording").asBoolean()).isTrue();
        assertThat(recorded.path("recordingSizeBytes").asLong()).isEqualTo(voice.length);
        MvcResult download = mvc.perform(get("/api/practice/sessions/" + sessionId + "/recording")
                        .header("Authorization", owner))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "audio/wav"))
                .andReturn();
        assertThat(download.getResponse().getContentAsByteArray()).isEqualTo(voice);

        // Completion is final
        mvc.perform(put("/api/practice/sessions/" + sessionId + "/complete").header("Authorization", owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.completedAt").isNotEmpty());
        mvc.perform(put("/api/practice/sessions/" + sessionId + "/complete").header("Authorization", owner))
                .andExpect(status().isConflict());
        mvc.perform(recording(sessionId, "take.wav", "audio/wav", voice, "0"))
                .andExpect(status().isConflict());
    }

    @Test
    void cancelledSessionsCannotBeEvaluated() throws Exception {
        long sessionId = data(createSession(owner, audioId, "INSTRUMENTAL")).path("id").asLong();
        mvc.perform(recording(sessionId, "take.wav", "audio/wav", PYTHON.fixture("voice.wav"), "0"))
                .andExpect(status().isOk());
        mvc.perform(put("/api/practice/sessions/" + sessionId + "/cancel").header("Authorization", owner))
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
        mvc.perform(post("/api/evaluation/evaluate/" + sessionId).header("Authorization", owner))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Cancelled sessions cannot be evaluated"));
    }

    // ------------------------------------------------------------------ singing evaluation

    @Test
    void evaluationScoresTheRecordingAgainstTheRealVocalStem() throws Exception {
        // The ORIGINAL-backing session was created before separation; evaluation attaches the job now
        mvc.perform(recording(originalSessionId, "take.wav", "audio/wav", PYTHON.fixture("voice.wav"), "0"))
                .andExpect(status().isOk());
        JsonNode accepted = data(mvc.perform(post("/api/evaluation/evaluate/" + originalSessionId)
                        .header("Authorization", owner))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value("Evaluation requested")));
        long evaluationId = accepted.path("id").asLong();
        assertThat(accepted.path("status").asString()).isEqualTo("PENDING");
        mvc.perform(post("/api/evaluation/evaluate/" + originalSessionId).header("Authorization", owner))
                .andExpect(status().isConflict());

        JsonNode done = awaitData("/api/evaluation/" + evaluationId, owner, statusIn("COMPLETED", "FAILED"),
                EVALUATION_TIMEOUT);
        assertThat(done.path("status").asString()).as("evaluation error: %s", done.path("errorMessage"))
                .isEqualTo("COMPLETED");
        assertThat(done.path("overallScore").asDouble()).isGreaterThan(85);
        assertThat(done.path("pitchAccuracyScore").asDouble()).isGreaterThan(90);
        assertThat(done.path("voicingScore").asDouble()).isBetween(0.0, 100.0);
        assertThat(done.path("pitchStabilityScore").asDouble()).isBetween(0.0, 100.0);

        // Full Python result is stored verbatim and agrees with the extracted columns
        JsonNode results = done.path("results");  // raw JSON object (@JsonRawValue)
        assertThat(results.isObject()).isTrue();
        assertThat(results.path("overall_score").asDouble()).isEqualTo(done.path("overallScore").asDouble());
        assertThat(results.path("scores").path("pitch_accuracy").asDouble())
                .isEqualTo(done.path("pitchAccuracyScore").asDouble());
        assertThat(results.path("feedback").isArray()).isTrue();
        assertThat(results.path("contour").path("times").size()).isPositive();

        mvc.perform(get("/api/practice/sessions/" + originalSessionId).header("Authorization", owner))
                .andExpect(jsonPath("$.data.processingJobId").value(jobId))
                .andExpect(jsonPath("$.data.latestEvaluation.id").value(evaluationId))
                .andExpect(jsonPath("$.data.latestEvaluation.status").value("COMPLETED"));
        mvc.perform(get("/api/evaluation/session/" + originalSessionId).header("Authorization", owner))
                .andExpect(jsonPath("$.data[0].id").value(evaluationId))
                .andExpect(jsonPath("$.data[0].results").doesNotExist());
        JsonNode mine = data(mvc.perform(get("/api/evaluation").header("Authorization", owner)));
        assertThat(mine.findValuesAsString("status")).isNotEmpty();
        mvc.perform(get("/api/evaluation/" + evaluationId).header("Authorization", stranger))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/evaluation/session/" + originalSessionId).header("Authorization", stranger))
                .andExpect(status().isNotFound());
    }

    @Test
    void evaluationNeedsARecording() throws Exception {
        long sessionId = data(createSession(owner, audioId, "INSTRUMENTAL")).path("id").asLong();
        mvc.perform(post("/api/evaluation/evaluate/" + sessionId).header("Authorization", owner))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Record and save your singing before requesting an evaluation"));
    }

    @Test
    void silentRecordingFailsWithPythonsExplanation() throws Exception {
        long sessionId = data(createSession(owner, audioId, "INSTRUMENTAL")).path("id").asLong();
        mvc.perform(recording(sessionId, "silence.wav", "audio/wav", PYTHON.fixture("silence.wav"), "0"))
                .andExpect(status().isOk());
        long evaluationId = data(mvc.perform(post("/api/evaluation/evaluate/" + sessionId)
                .header("Authorization", owner)).andExpect(status().isAccepted())).path("id").asLong();

        JsonNode failed = awaitData("/api/evaluation/" + evaluationId, owner, statusIn("COMPLETED", "FAILED"),
                EVALUATION_TIMEOUT);
        assertThat(failed.path("status").asString()).isEqualTo("FAILED");
        assertThat(failed.path("errorMessage").asString()).startsWith("Audio service error (422)").contains("silent");
        assertThat(failed.path("overallScore").isNull()).isTrue();
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions createSession(String token, long audio, String backingTrack) throws Exception {
        String body = backingTrack == null
                ? "{\"audioId\":" + audio + "}"
                : "{\"audioId\":" + audio + ",\"backingTrack\":\"" + backingTrack + "\"}";
        return mvc.perform(post("/api/practice/sessions").header("Authorization", token).contentType(JSON).content(body));
    }

    private org.springframework.test.web.servlet.RequestBuilder recording(long sessionId, String name, String type,
                                                                        byte[] bytes, String offset) {
        return multipart("/api/practice/sessions/" + sessionId + "/recording")
                .file(new MockMultipartFile("file", name, type, bytes))
                .param("durationSeconds", "8.0")
                .param("startOffsetSeconds", offset)
                .header("Authorization", owner);
    }
}
