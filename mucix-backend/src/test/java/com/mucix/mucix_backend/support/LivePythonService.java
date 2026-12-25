package com.mucix.mucix_backend.support;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Starts the real {@code mucix-python} FastAPI service (uvicorn) once per test JVM,
 * sharing a storage directory with the backend under test. Nothing is mocked: the
 * backend talks HTTP to the actual service, which runs real FFmpeg/librosa/Demucs.
 *
 * <p>The interpreter is {@code $MUCIX_PYTHON_EXECUTABLE} or {@code ../mucix-python/.venv}.
 * If it cannot be found or the service does not become healthy, {@link #isAvailable()}
 * is false and the live tests are skipped (reported, never faked).
 */
public final class LivePythonService {

    public static final Path PYTHON_PROJECT = Path.of("..", "mucix-python").toAbsolutePath().normalize();
    public static final Path STORAGE_ROOT = Path.of("target", "live-storage").toAbsolutePath().normalize();
    public static final Path FIXTURES = Path.of("target", "live-fixtures").toAbsolutePath().normalize();
    private static final Path LOG = Path.of("target", "live-python-service.log").toAbsolutePath().normalize();

    private static LivePythonService instance;

    private final Process process;
    private final String url;
    private final String unavailableReason;

    private LivePythonService(Process process, String url, String unavailableReason) {
        this.process = process;
        this.url = url;
        this.unavailableReason = unavailableReason;
    }

    public static synchronized LivePythonService get() {
        if (instance == null) {
            instance = start();
        }
        return instance;
    }

    public boolean isAvailable() {
        return unavailableReason == null;
    }

    public String unavailableReason() {
        return unavailableReason;
    }

    public String url() {
        return url;
    }

    /** A fixture written by {@code python -m tests.synth} (song.wav, voice.wav, silence.wav). */
    public byte[] fixture(String name) throws IOException {
        return Files.readAllBytes(FIXTURES.resolve(name));
    }

    private static LivePythonService start() {
        Path python = findPython();
        if (python == null) {
            return unavailable("No Python interpreter: create mucix-python/.venv or set MUCIX_PYTHON_EXECUTABLE");
        }
        try {
            deleteRecursively(STORAGE_ROOT);
            Files.createDirectories(STORAGE_ROOT);
            Files.createDirectories(LOG.getParent());

            Process synth = new ProcessBuilder(python.toString(), "-m", "tests.synth", FIXTURES.toString())
                    .directory(PYTHON_PROJECT.toFile())
                    .redirectErrorStream(true)
                    .redirectOutput(LOG.toFile())
                    .start();
            if (!synth.waitFor(120, TimeUnit.SECONDS) || synth.exitValue() != 0) {
                return unavailable("Generating audio fixtures failed; see " + LOG);
            }

            int port = freePort();
            ProcessBuilder builder = new ProcessBuilder(python.toString(), "-m", "uvicorn", "app.main:app",
                    "--host", "127.0.0.1", "--port", String.valueOf(port))
                    .directory(PYTHON_PROJECT.toFile())
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(LOG.toFile()));
            Map<String, String> env = builder.environment();
            env.put("MUCIX_STORAGE_ROOT", STORAGE_ROOT.toString());
            env.put("DEMUCS_DEVICE", "cpu");
            env.put("PYTHONUNBUFFERED", "1");
            Process process = builder.start();
            Runtime.getRuntime().addShutdownHook(new Thread(process::destroyForcibly));

            String url = "http://127.0.0.1:" + port;
            if (!awaitHealthy(url, process, Duration.ofSeconds(90))) {
                process.destroyForcibly();
                return unavailable("mucix-python did not become healthy; see " + LOG);
            }
            return new LivePythonService(process, url, null);
        } catch (IOException e) {
            return unavailable("Could not start mucix-python: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return unavailable("Interrupted while starting mucix-python");
        }
    }

    private static LivePythonService unavailable(String reason) {
        return new LivePythonService(null, "http://127.0.0.1:1", reason);
    }

    private static Path findPython() {
        String configured = System.getenv("MUCIX_PYTHON_EXECUTABLE");
        if (configured != null && !configured.isBlank()) {
            Path path = Path.of(configured);
            return Files.isExecutable(path) ? path : null;
        }
        for (Path candidate : new Path[]{
                PYTHON_PROJECT.resolve(".venv/Scripts/python.exe"),
                PYTHON_PROJECT.resolve(".venv/bin/python")}) {
            if (Files.isExecutable(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean awaitHealthy(String url, Process process, Duration timeout) throws InterruptedException {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (!process.isAlive()) {
                return false;
            }
            try {
                HttpResponse<String> response = client.send(
                        HttpRequest.newBuilder(URI.create(url + "/health")).timeout(Duration.ofSeconds(5)).build(),
                        HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200) {
                    return true;
                }
            } catch (IOException ignored) {
                // not listening yet
            }
            Thread.sleep(250);
        }
        return false;
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static void deleteRecursively(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }
}
