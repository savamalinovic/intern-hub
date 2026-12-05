package com.internhub.auth;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.tomcat.TomcatWebServer;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/** Real servlet container and browser-style cookies; repository data is isolated from development data. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.flyway.enabled=false", "spring.config.import=", "server.servlet.session.timeout=30m"})
class AuthenticationHttpTest {
    private static final String PASSWORD = "Test-password-42";
    @LocalServerPort private int port;
    @Autowired private ObjectMapper json;
    @Autowired private PasswordEncoder passwords;
    @Autowired private ServletWebServerApplicationContext application;
    @MockitoBean private AccountRepository accounts;
    @MockitoBean private JdbcTemplate jdbc;
    private CookieManager cookies;
    private HttpClient client;
    private AccountRepository.Account student;

    @BeforeEach
    void prepareAccounts() {
        cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        client = HttpClient.newBuilder().cookieHandler(cookies).build();
        student = new AccountRepository.Account(42, "student.test", passwords.encode(PASSWORD), Role.STUDENT, true);
        when(accounts.findByUsername("student.test")).thenReturn(Optional.of(student));
        when(accounts.findById(42)).thenReturn(Optional.of(student));
        when(jdbc.queryForObject("SELECT 1", Integer.class)).thenReturn(1);
    }

    @Test
    void usesSessionRotatesCsrfAndEnforcesRoleBeforeLogout() throws Exception {
        assertThat(get("/api/auth/me").statusCode()).isEqualTo(401);
        var csrf = csrf();
        var originalSession = sessionId();
        var login = login(csrf, "student.test", PASSWORD, "STUDENT");
        assertThat(login.statusCode()).isEqualTo(200);
        assertThat(json.readTree(login.body())).isEqualTo(json.readTree(
                "{\"id\":42,\"username\":\"student.test\",\"role\":\"STUDENT\"}"));
        assertThat(sessionId()).isNotEqualTo(originalSession);
        assertThat(get("/api/auth/me").statusCode()).isEqualTo(200);
        assertThat(get("/api/student/dashboard").body()).contains("Studentski nalog");
        assertThat(get("/api/faculty/dashboard").statusCode()).isEqualTo(403);
        assertThat(get("/api/company/dashboard").statusCode()).isEqualTo(403);
        assertThat(get("/api/unknown").statusCode()).isEqualTo(403);
        assertThat(post("/api/auth/logout", "{}", null).statusCode()).isEqualTo(403);
        assertThat(post("/api/auth/logout", "{}", csrf).statusCode()).isEqualTo(403);
        var refreshedCsrf = csrf();
        assertThat(refreshedCsrf).isNotEqualTo(csrf);
        assertThat(post("/api/auth/logout", "{}", refreshedCsrf).statusCode()).isEqualTo(204);
        assertThat(get("/api/auth/me").statusCode()).isEqualTo(401);
    }

    @Test
    void rejectsMissingCsrfInvalidPayloadsAndAllCredentialFailuresGenerically() throws Exception {
        assertThat(login(null, "student.test", PASSWORD, "STUDENT").statusCode()).isEqualTo(403);
        var csrf = csrf();
        var badPassword = login(csrf, "student.test", "wrong", "STUDENT");
        var unknownUser = login(csrf, "unknown", PASSWORD, "STUDENT");
        var wrongPortal = login(csrf, "student.test", PASSWORD, "COMPANY");
        when(accounts.findByUsername("student.test")).thenReturn(Optional.of(
                new AccountRepository.Account(42, student.username(), student.passwordHash(), student.role(), false)));
        var inactive = login(csrf, "student.test", PASSWORD, "STUDENT");
        for (var failure : new HttpResponse<?>[] {badPassword, unknownUser, wrongPortal, inactive}) {
            assertThat(failure.statusCode()).isEqualTo(401);
            assertThat(failure.body()).isEqualTo(badPassword.body());
            assertThat(failure.body().toString()).doesNotContain("student", PASSWORD, "password_hash");
        }
        assertThat(post("/api/auth/login", "{}", csrf).statusCode()).isEqualTo(400);
        assertThat(post("/api/auth/login", "null", csrf).statusCode()).isEqualTo(400);
        assertThat(post("/api/auth/login", "{", csrf).statusCode()).isEqualTo(400);
        assertThat(login(csrf, "student.test", PASSWORD, "ADMIN").statusCode()).isEqualTo(400);
        assertThat(login(csrf, "x".repeat(101), PASSWORD, "STUDENT").statusCode()).isEqualTo(400);
        assertThat(login(csrf, "student.test", "x".repeat(129), "STUDENT").statusCode()).isEqualTo(400);
        assertThat(login(csrf, "student.test", "é".repeat(37), "STUDENT").statusCode()).isEqualTo(400);
    }

    @Test
    void invalidatesPersistedAuthenticationAfterDeactivationOrRoleChange() throws Exception {
        assertThat(login(csrf(), "student.test", PASSWORD, "STUDENT").statusCode()).isEqualTo(200);
        when(accounts.findById(42)).thenReturn(Optional.of(
                new AccountRepository.Account(42, student.username(), student.passwordHash(), student.role(), false)));
        assertThat(get("/api/auth/me").statusCode()).isEqualTo(401);
        when(accounts.findById(42)).thenReturn(Optional.of(student));
        assertThat(get("/api/auth/me").statusCode()).isEqualTo(401);
        assertThat(login(csrf(), "student.test", PASSWORD, "STUDENT").statusCode()).isEqualTo(200);
        when(accounts.findById(42)).thenReturn(Optional.of(
                new AccountRepository.Account(42, student.username(), student.passwordHash(), Role.COMPANY, true)));
        assertThat(get("/api/student/dashboard").statusCode()).isEqualTo(401);
        assertThat(get("/api/auth/me").statusCode()).isEqualTo(401);
    }

    @Test
    void failedReloginClearsPreviousIdentity() throws Exception {
        assertThat(login(csrf(), "student.test", PASSWORD, "STUDENT").statusCode()).isEqualTo(200);
        assertThat(login(csrf(), "different.user", "bad-password", "STUDENT").statusCode()).isEqualTo(401);
        assertThat(get("/api/auth/me").statusCode()).isEqualTo(401);
    }

    @Test
    void containerExpiresAnIdleSessionAndRequiresAuthenticationAgain() throws Exception {
        assertThat(login(csrf(), "student.test", PASSWORD, "STUDENT").statusCode()).isEqualTo(200);
        var server = (TomcatWebServer) application.getWebServer();
        var context = (org.apache.catalina.Context) server.getTomcat().getHost().findChild("");
        var session = context.getManager().findSession(sessionId());
        assertThat(session.getMaxInactiveInterval()).isEqualTo(1800);
        // Accelerate this real container session only; exercise its expiry rather than deleting cookies.
        session.setMaxInactiveInterval(1);
        Thread.sleep(1200);
        assertThat(get("/api/auth/me").statusCode()).isEqualTo(401);
        assertThat(get("/api/student/dashboard").statusCode()).isEqualTo(401);
    }

    @Test
    void requestLoggingCannotExposeThePassword() {
        var login = new AuthenticationController.LoginRequest("student.test", PASSWORD, Role.STUDENT);
        assertThat(login.toString()).doesNotContain(PASSWORD, "student.test");
    }

    @Test
    void cookieAndPublicStatusKeepTheFoundationContract() throws Exception {
        var response = get("/api/auth/csrf");
        assertThat(response.headers().allValues("set-cookie").getFirst())
                .contains("INTERNHUBSESSION=", "Path=/", "HttpOnly", "SameSite=Lax");
        assertThat(get("/api/system/status").statusCode()).isEqualTo(200);
        assertThat(get("/api/student/dashboard").statusCode()).isEqualTo(401);
        assertThat(get("/login").statusCode()).isEqualTo(401);
    }

    private String csrf() throws Exception {
        var response = get("/api/auth/csrf");
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json.readTree(response.body());
        assertThat(body.get("headerName").asText()).isEqualTo("X-CSRF-TOKEN");
        return body.get("token").asText();
    }

    private String sessionId() {
        return cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals("INTERNHUBSESSION"))
                .findFirst().orElseThrow().getValue();
    }

    private HttpResponse<String> login(String csrf, String username, String password, String role) throws Exception {
        return post("/api/auth/login", json.writeValueAsString(
                java.util.Map.of("username", username, "password", password, "role", role)), csrf);
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(uri(path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String body, String csrf) throws Exception {
        var request = HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (csrf != null) {
            request.header("X-CSRF-TOKEN", csrf);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
