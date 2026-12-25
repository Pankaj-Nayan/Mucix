package com.mucix.mucix_backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Strongly typed view of the {@code mucix.*} application properties.
 */
@ConfigurationProperties(prefix = "mucix")
public class MucixProperties {

    private final Security security = new Security();
    private final Storage storage = new Storage();
    private final PythonService pythonService = new PythonService();

    public Security getSecurity() {
        return security;
    }

    public Storage getStorage() {
        return storage;
    }

    public PythonService getPythonService() {
        return pythonService;
    }

    public static class Security {
        private String jwtSecret;
        private long jwtExpirationMinutes = 720;
        private String corsAllowedOrigins = "http://localhost:5173";

        public String getJwtSecret() {
            return jwtSecret;
        }

        public void setJwtSecret(String jwtSecret) {
            this.jwtSecret = jwtSecret;
        }

        public long getJwtExpirationMinutes() {
            return jwtExpirationMinutes;
        }

        public void setJwtExpirationMinutes(long jwtExpirationMinutes) {
            this.jwtExpirationMinutes = jwtExpirationMinutes;
        }

        public String getCorsAllowedOrigins() {
            return corsAllowedOrigins;
        }

        public void setCorsAllowedOrigins(String corsAllowedOrigins) {
            this.corsAllowedOrigins = corsAllowedOrigins;
        }
    }

    public static class Storage {
        private String root = "../storage";

        public String getRoot() {
            return root;
        }

        public void setRoot(String root) {
            this.root = root;
        }
    }

    public static class PythonService {
        private String url = "http://localhost:8000";
        private Duration connectTimeout = Duration.ofSeconds(5);
        private Duration analysisTimeout = Duration.ofMinutes(2);
        private Duration separationTimeout = Duration.ofMinutes(60);
        private Duration evaluationTimeout = Duration.ofMinutes(15);

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }

        public Duration getConnectTimeout() {
            return connectTimeout;
        }

        public void setConnectTimeout(Duration connectTimeout) {
            this.connectTimeout = connectTimeout;
        }

        public Duration getAnalysisTimeout() {
            return analysisTimeout;
        }

        public void setAnalysisTimeout(Duration analysisTimeout) {
            this.analysisTimeout = analysisTimeout;
        }

        public Duration getSeparationTimeout() {
            return separationTimeout;
        }

        public void setSeparationTimeout(Duration separationTimeout) {
            this.separationTimeout = separationTimeout;
        }

        public Duration getEvaluationTimeout() {
            return evaluationTimeout;
        }

        public void setEvaluationTimeout(Duration evaluationTimeout) {
            this.evaluationTimeout = evaluationTimeout;
        }
    }
}
