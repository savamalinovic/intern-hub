package com.internhub.auth;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.*;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.ObjectMapper;
import static com.internhub.auth.PasswordChangeService.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.flyway.enabled=false", "spring.config.import=", "debug=false", "logging.level.root=WARN",
        "logging.level.org.springframework.web.servlet.mvc.method.annotation.RequestResponseBodyMethodProcessor=DEBUG"})
class CompanyPasswordHttpTest {
    private static final String OLD = "Old-private-password-42";
    private static final String NEW = "New-private-password-43";
    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder passwords;
    @MockitoBean AccountRepository accounts;
    @MockitoBean JdbcTemplate jdbc;
    @MockitoBean PasswordChangeService changes;
    private HttpClient client;
    private AccountRepository.Account current;

    @BeforeEach void prepare() {
        client = browser();
        current = new AccountRepository.Account(42, "password.test", passwords.encode(OLD), Role.COMPANY, true, 0);
        when(accounts.findByUsername("password.test")).thenAnswer(invocation -> Optional.of(current));
        when(accounts.findById(42)).thenAnswer(invocation -> Optional.of(current));
    }
    @Test void anonymousAndOtherRolesCannotChangeCompanyPassword() throws Exception {
        assertThat(send(client, "POST", "/api/company/password", input(OLD, NEW), csrf(client)).statusCode()).isEqualTo(401);
        for (Role role : new Role[]{Role.STUDENT, Role.FACULTY}) {
            current = new AccountRepository.Account(42, current.username(), current.passwordHash(), role, true);
            client = browser();
            login(client, OLD);
            assertThat(send(client, "POST", "/api/company/password", input(OLD, NEW), csrf(client)).statusCode()).isEqualTo(403);
        }
        verifyNoInteractions(changes);
    }
    @Test void csrfMalformedInputAndWrongCurrentPasswordLeaveSessionUsable() throws Exception {
        login(client, OLD);
        assertThat(send(client, "POST", "/api/company/password", input(OLD, NEW), null).statusCode()).isEqualTo(403);
        assertThat(send(client, "POST", "/api/company/password", "{", csrf(client)).statusCode()).isEqualTo(400);
        doThrow(new ChangeException(HttpStatus.BAD_REQUEST, "Trenutna lozinka nije ispravna")).when(changes).change(any(), any());
        assertThat(send(client, "POST", "/api/company/password", input("incorrect", NEW), csrf(client)).statusCode()).isEqualTo(400);
        assertThat(send(client, "GET", "/api/auth/me", null, null).statusCode()).isEqualTo(200);
    }
    @Test void successfulChangeInvalidatesCurrentAndOtherSessionsAndRequiresNewPassword() throws Exception {
        HttpClient other = browser();
        login(client, OLD);
        login(other, OLD);
        doAnswer(invocation -> {
            current = new AccountRepository.Account(42, current.username(), passwords.encode(NEW), Role.COMPANY, true, 1);
            return null;
        }).when(changes).change(any(), any());
        var response = send(client, "POST", "/api/company/password", input(OLD, NEW), csrf(client));
        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(response.headers().firstValue("cache-control").orElseThrow()).contains("no-store");
        assertThat(send(client, "GET", "/api/auth/me", null, null).statusCode()).isEqualTo(401);
        assertThat(send(other, "GET", "/api/auth/me", null, null).statusCode()).isEqualTo(401);
        client = browser();
        var failed = send(client, "POST", "/api/auth/login", json.writeValueAsString(Map.of("username", current.username(), "password", OLD, "role", "COMPANY")), csrf(client));
        assertThat(failed.statusCode()).isEqualTo(401);
        var signedIn = login(browser(), NEW);
        assertThat(signedIn.body()).doesNotContain("credentialVersion", "passwordHash", NEW);
    }
    @Test void requestLoggingRedactsBothPasswords(CapturedOutput output) throws Exception {
        login(client, OLD);
        send(client, "POST", "/api/company/password", input(OLD, NEW), csrf(client));
        assertThat(output.getAll()).doesNotContain(OLD, NEW);
    }
    private HttpResponse<String> login(HttpClient target, String password) throws Exception {
        var response = send(target, "POST", "/api/auth/login", json.writeValueAsString(Map.of("username", current.username(), "password", password, "role", current.role().name())), csrf(target));
        assertThat(response.statusCode()).isEqualTo(200);
        return response;
    }
    private String input(String oldPassword, String newPassword) throws Exception {
        return json.writeValueAsString(Map.of("currentPassword", oldPassword, "newPassword", newPassword));
    }
    private String csrf(HttpClient target) throws Exception {
        return json.readTree(send(target, "GET", "/api/auth/csrf", null, null).body()).get("token").asText();
    }
    private HttpResponse<String> send(HttpClient target, String method, String path, String body, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) request.header("Content-Type", "application/json");
        if (token != null) request.header("X-CSRF-TOKEN", token);
        return target.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
    private static HttpClient browser() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
    }
}
