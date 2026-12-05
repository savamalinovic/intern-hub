package com.internhub.company;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Properties;

/** Reads the public backend health endpoint; no portal accesses the database directly. */
public final class BackendStatusClient {
    private final HttpClient client;
    private final Duration timeout;
    private final ObjectMapper mapper = new ObjectMapper();
    private final URI statusUri;

    private BackendStatusClient(URI statusUri, Duration timeout) {
        this.statusUri = statusUri;
        this.timeout = timeout;
        this.client = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    public static BackendStatusClient fromConfiguration() throws ServletException {
        Properties properties = new Properties();
        try (InputStream stream = BackendStatusClient.class.getClassLoader()
                .getResourceAsStream("application.properties")) {
            if (stream == null) throw new ServletException("Missing application.properties");
            properties.load(stream);
            String baseUrl = properties.getProperty("backend.base-url", "http://host.docker.internal:8080").trim();
            URI uri = URI.create(baseUrl.replaceAll("/+$", "") + "/api/system/status");
            if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) || uri.getHost() == null) {
                throw new IllegalArgumentException("Expected an HTTP(S) backend URL");
            }
            long seconds = Long.parseLong(properties.getProperty("backend.timeout-seconds", "3").trim());
            if (seconds <= 0) throw new IllegalArgumentException("Timeout must be positive");
            return new BackendStatusClient(uri, Duration.ofSeconds(seconds));
        } catch (IOException | IllegalArgumentException ex) {
            throw new ServletException("Invalid backend configuration", ex);
        }
    }

    public Status getStatus() {
        HttpRequest request = HttpRequest.newBuilder(statusUri).timeout(timeout).GET().build();
        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return Status.unavailable();
            JsonNode body = mapper.readTree(response.body());
            if (body == null || !body.path("status").isTextual() || !body.path("database").isTextual()) {
                return Status.unavailable();
            }
            return new Status(label(body.path("status").asText()), label(body.path("database").asText()));
        } catch (IOException | RuntimeException ex) {
            return Status.unavailable();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return Status.unavailable();
        }
    }

    private static String label(String value) {
        return switch (value) {
            case "UP" -> "Dostupno";
            case "DOWN" -> "Nedostupno";
            default -> "Nepoznato";
        };
    }

    public static final class Status {
        private final String backend;
        private final String database;

        private Status(String backend, String database) { this.backend = backend; this.database = database; }
        static Status unavailable() { return new Status("Nedostupno", "Nepoznato"); }
        public String getBackend() { return backend; }
        public String getDatabase() { return database; }
    }
}
