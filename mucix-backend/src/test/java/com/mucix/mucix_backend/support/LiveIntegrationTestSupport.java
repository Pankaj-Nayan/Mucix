package com.mucix.mucix_backend.support;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Predicate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Full Spring context (H2) wired to the <em>real</em> Python service via {@link LivePythonService}.
 * Both processes share {@link LivePythonService#STORAGE_ROOT}, exactly as in production.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class LiveIntegrationTestSupport {

    protected static final LivePythonService PYTHON = LivePythonService.get();

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected Path storageRoot;

    @DynamicPropertySource
    static void livePythonProperties(DynamicPropertyRegistry registry) {
        registry.add("mucix.python-service.url", PYTHON::url);
        registry.add("mucix.storage.root", LivePythonService.STORAGE_ROOT::toString);
        // Separate in-memory database from the mocked-Python test context
        registry.add("spring.datasource.url",
                () -> "jdbc:h2:mem:mucixlive;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
    }

    protected static void assumePythonAvailable() {
        Assumptions.assumeTrue(PYTHON.isAvailable(), () -> "BLOCKED: " + PYTHON.unavailableReason());
    }

    @BeforeEach
    void requirePython() {
        assumePythonAvailable();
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

    protected JsonNode data(ResultActions actions) throws Exception {
        return json(actions.andReturn()).path("data");
    }

    protected ResultActions upload(String token, String fileName, String contentType, byte[] bytes, String title)
            throws Exception {
        var request = multipart("/api/audio/upload")
                .file(new MockMultipartFile("file", fileName, contentType, bytes))
                .header("Authorization", token);
        if (title != null) {
            request.param("title", title);
        }
        return mvc.perform(request);
    }

    protected long uploadFixtureSong(String token, String title) throws Exception {
        return data(upload(token, "song.wav", "audio/wav", PYTHON.fixture("song.wav"), title)).path("id").asLong();
    }

    /** Polls a GET endpoint until {@code data} satisfies the predicate (workers run asynchronously). */
    protected JsonNode awaitData(String url, String token, Predicate<JsonNode> done, Duration timeout)
            throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        JsonNode data;
        do {
            data = json(mvc.perform(get(url).header("Authorization", token)).andReturn()).path("data");
            if (done.test(data)) {
                return data;
            }
            Thread.sleep(250);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Condition not met within " + timeout + " for " + url + ": " + data);
    }

    protected static Predicate<JsonNode> statusIn(String... statuses) {
        return node -> {
            for (String s : statuses) {
                if (s.equals(node.path("status").asString())) {
                    return true;
                }
            }
            return false;
        };
    }
}
