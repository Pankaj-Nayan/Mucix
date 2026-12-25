package com.mucix.mucix_backend.support;

import com.mucix.mucix_backend.processing.client.PythonServiceClient;
import com.mucix.mucix_backend.processing.client.dto.PythonAnalysisResult;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Full Spring context against H2 with the Python service mocked out.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTestSupport {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected Path storageRoot;

    @MockitoBean
    protected PythonServiceClient pythonClient;

    @BeforeEach
    void stubAnalysis() {
        when(pythonClient.analyze(anyString()))
                .thenReturn(new PythonAnalysisResult(12.5, 44100, 2, 120.0, -18.0, -1.0, List.of(0.1, 0.5, 1.0)));
    }

    protected String register(String name) throws Exception {
        String email = UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"" + name + "\",\"email\":\"" + email + "\",\"password\":\"password123\"}"))
                .andReturn();
        return "Bearer " + json(result).path("data").path("accessToken").asString();
    }

    protected JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    protected long uploadSong(String token, String title) throws Exception {
        MvcResult result = mvc.perform(multipart("/api/audio/upload")
                        .file(new MockMultipartFile("file", title + ".wav", "audio/wav", wav()))
                        .param("title", title)
                        .header("Authorization", token))
                .andReturn();
        return json(result).path("data").path("id").asLong();
    }

    /** Polls a GET endpoint until {@code data} satisfies the predicate (background workers are async). */
    protected JsonNode awaitData(String url, String token, Predicate<JsonNode> done) throws Exception {
        JsonNode data = null;
        for (int i = 0; i < 100; i++) {
            data = json(mvc.perform(get(url).header("Authorization", token)).andReturn()).path("data");
            if (done.test(data)) {
                return data;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Condition not met for " + url + ": " + data);
    }

    /** A tiny but structurally valid 16-bit PCM WAV file. */
    protected static byte[] wav() {
        int samples = 800;
        ByteBuffer b = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + samples * 2).put("WAVE".getBytes());
        b.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1).putInt(8000).putInt(16000)
                .putShort((short) 2).putShort((short) 16);
        b.put("data".getBytes()).putInt(samples * 2);
        return b.array();
    }

    /** WebM/Matroska magic bytes followed by filler, as produced by MediaRecorder. */
    protected static byte[] webm() {
        byte[] data = new byte[256];
        data[0] = 0x1A;
        data[1] = 0x45;
        data[2] = (byte) 0xDF;
        data[3] = (byte) 0xA3;
        return data;
    }
}
