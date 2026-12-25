package com.mucix.mucix_backend;

import com.mucix.mucix_backend.audio.entity.AnalysisStatus;
import com.mucix.mucix_backend.audio.entity.Audio;
import com.mucix.mucix_backend.audio.repository.AudioRepository;
import com.mucix.mucix_backend.support.LiveIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Upload validation, metadata persistence, real analysis by the Python service, and file download.
 */
class AudioUploadIntegrationTest extends LiveIntegrationTestSupport {

    private static final Duration ANALYSIS_TIMEOUT = Duration.ofSeconds(90);

    @Autowired
    private AudioRepository audioRepository;

    // ------------------------------------------------------------------ validation

    @Test
    void uploadRequiresAuthentication() throws Exception {
        mvc.perform(multipart("/api/audio/upload").file(new MockMultipartFile("file", "a.wav", "audio/wav",
                        PYTHON.fixture("song.wav"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void emptyFileIsRejected() throws Exception {
        String token = register("Empty");
        upload(token, "empty.wav", "audio/wav", new byte[0], null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Please select a non-empty audio file"));
    }

    @Test
    void unsupportedExtensionIsRejected() throws Exception {
        String token = register("Ext");
        upload(token, "song.exe", "application/octet-stream", PYTHON.fixture("song.wav"), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("Unsupported file type '.exe'")));
    }

    @Test
    void nonAudioContentTypeIsRejected() throws Exception {
        String token = register("Mime");
        upload(token, "song.wav", "text/plain", PYTHON.fixture("song.wav"), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("File content type 'text/plain' is not audio"));
    }

    @Test
    void renamedNonAudioFileIsRejectedBySignature() throws Exception {
        String token = register("Fake");
        upload(token, "notes.mp3", "audio/mpeg", "these are lyrics, not audio".getBytes(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("File content does not look like a valid .mp3 audio file"));
        assertThat(audioRepository.findAll()).noneMatch(a -> a.getOriginalFileName().equals("notes.mp3"));
    }

    @Test
    void missingFilePartIsRejected() throws Exception {
        String token = register("NoPart");
        mvc.perform(multipart("/api/audio/upload").param("title", "x").header("Authorization", token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Missing required part: file"));
    }

    // ------------------------------------------------------------------ persistence + real analysis

    @Test
    void uploadPersistsMetadataAndFileThenPythonAnalysisFillsItIn() throws Exception {
        String token = register("Uploader");
        byte[] song = PYTHON.fixture("song.wav");

        JsonNode created = data(upload(token, "..\\evil/My Song.wav", "audio/wav", song, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value("Audio uploaded successfully")));
        long id = created.path("id").asLong();
        assertThat(created.path("title").asString()).isEqualTo("My Song");
        assertThat(created.path("fileName").asString()).isEqualTo("My Song.wav");
        assertThat(created.path("format").asString()).isEqualTo("wav");
        assertThat(created.path("size").asLong()).isEqualTo(song.length);
        assertThat(created.path("fileUrl").asString()).isEqualTo("/api/audio/" + id + "/file");

        // Database row and file on disk
        Audio audio = audioRepository.findById(id).orElseThrow();
        assertThat(audio.getStoragePath()).matches("uploads/\\d+/[0-9a-f-]{36}\\.wav");
        Path onDisk = storageRoot.resolve(audio.getStoragePath());
        assertThat(onDisk).exists();
        assertThat(Files.readAllBytes(onDisk)).isEqualTo(song);
        assertThat(audio.getSizeBytes()).isEqualTo(song.length);
        assertThat(audio.getContentType()).isEqualTo("audio/wav");

        // Analysis runs in the real Python service against the shared file
        JsonNode analysed = awaitData("/api/audio/" + id, token,
                d -> !"PENDING".equals(d.path("analysisStatus").asString()), ANALYSIS_TIMEOUT);
        assertThat(analysed.path("analysisStatus").asString())
                .as("analysis error: %s", analysed.path("analysisError")).isEqualTo("COMPLETED");
        assertThat(analysed.path("durationSeconds").asDouble()).isCloseTo(8.0, within(0.05));
        assertThat(analysed.path("sampleRate").asInt()).isEqualTo(44100);
        assertThat(analysed.path("channels").asInt()).isEqualTo(2);
        JsonNode waveform = analysed.path("waveform");  // raw JSON array (@JsonRawValue)
        assertThat(waveform.isArray()).isTrue();
        assertThat(waveform.size()).isEqualTo(200);
        assertThat(analysed.path("latestJob").isNull()).isTrue();

        Audio persisted = audioRepository.findById(id).orElseThrow();
        assertThat(persisted.getAnalysisStatus()).isEqualTo(AnalysisStatus.COMPLETED);
        assertThat(persisted.getDurationSeconds()).isCloseTo(8.0, within(0.05));
    }

    @Test
    void corruptAudioWithValidHeaderPassesUploadButAnalysisFailsWithPythonsReason() throws Exception {
        String token = register("Corrupt");
        long id = data(upload(token, "broken.wav", "audio/wav", riffHeaderThenGarbage(), null)
                .andExpect(status().isCreated())).path("id").asLong();

        JsonNode analysed = awaitData("/api/audio/" + id, token,
                d -> !"PENDING".equals(d.path("analysisStatus").asString()), ANALYSIS_TIMEOUT);
        assertThat(analysed.path("analysisStatus").asString()).isEqualTo("FAILED");
        assertThat(analysed.path("analysisError").asString())
                .startsWith("Audio service error (422)")
                .contains("could not be read as audio");
    }

    @Test
    void listingSearchAndOwnershipIsolation() throws Exception {
        String owner = register("Owner");
        String stranger = register("Stranger");
        long id = uploadFixtureSong(owner, "Unique Ballad");

        mvc.perform(get("/api/audio").param("search", "ballad").header("Authorization", owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(id));
        mvc.perform(get("/api/audio").param("status", "NOT_PROCESSED").header("Authorization", owner))
                .andExpect(jsonPath("$.data.length()").value(1));
        mvc.perform(get("/api/audio").header("Authorization", stranger))
                .andExpect(jsonPath("$.data.length()").value(0));
        mvc.perform(get("/api/audio/" + id).header("Authorization", stranger)).andExpect(status().isNotFound());
        mvc.perform(get("/api/audio/" + id + "/file").header("Authorization", stranger)).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ download + delete

    @Test
    void downloadReturnsTheExactUploadedBytes() throws Exception {
        String token = register("Downloader");
        byte[] song = PYTHON.fixture("song.wav");
        long id = data(upload(token, "Café Song.wav", "audio/wav", song, null)).path("id").asLong();

        MvcResult inline = mvc.perform(get("/api/audio/" + id + "/file").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "audio/wav"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("inline")))
                .andReturn();
        assertThat(inline.getResponse().getContentAsByteArray()).isEqualTo(song);

        mvc.perform(get("/api/audio/" + id + "/file").param("download", "true").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.allOf(org.hamcrest.Matchers.startsWith("attachment"),
                                org.hamcrest.Matchers.containsString("filename*=UTF-8''Caf%C3%A9%20Song.wav"))));
    }

    @Test
    void deleteRemovesRowAndFile() throws Exception {
        String token = register("Deleter");
        long id = uploadFixtureSong(token, "Temp");
        awaitData("/api/audio/" + id, token, d -> !"PENDING".equals(d.path("analysisStatus").asString()),
                ANALYSIS_TIMEOUT);
        Path file = storageRoot.resolve(audioRepository.findById(id).orElseThrow().getStoragePath());

        mvc.perform(delete("/api/audio/" + id).header("Authorization", token)).andExpect(status().isNoContent());
        assertThat(audioRepository.findById(id)).isEmpty();
        assertThat(file).doesNotExist();
        mvc.perform(get("/api/audio/" + id).header("Authorization", token)).andExpect(status().isNotFound());
    }

    /** Passes the backend's RIFF/WAVE signature check, but is not decodable audio. */
    static byte[] riffHeaderThenGarbage() {
        int size = 4096;
        ByteBuffer b = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(size - 8).put("WAVE".getBytes()).put("junk".getBytes()).putInt(size - 20);
        byte[] noise = new byte[b.remaining()];
        new Random(3).nextBytes(noise);
        b.put(noise);
        return b.array();
    }
}
