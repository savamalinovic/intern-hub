package com.internhub.auth;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AuthenticationController {
    private final AuthenticationService authenticationService;
    private final SessionAuthenticationStrategy sessions;
    private final SecurityContextRepository contexts;

    public AuthenticationController(AuthenticationService authenticationService,
            SessionAuthenticationStrategy sessions, SecurityContextRepository contexts) {
        this.authenticationService = authenticationService;
        this.sessions = sessions;
        this.contexts = contexts;
    }

    @GetMapping("/api/auth/csrf")
    public Map<String, String> csrf(CsrfToken token, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return Map.of("token", token.getToken(), "headerName", token.getHeaderName());
    }

    @PostMapping("/api/auth/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest login, HttpServletRequest request,
            HttpServletResponse response) {
        if (login.username() == null || login.username().isBlank() || login.username().length() > 100
                || login.password() == null || login.password().isEmpty()
                || login.password().length() > 128
                || login.password().getBytes(StandardCharsets.UTF_8).length > 72 || login.role() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Neispravan zahtjev za prijavu"));
        }
        Authentication authentication;
        try {
            authentication = authenticationService.authenticate(login.username(), login.password(), login.role());
        } catch (BadCredentialsException exception) {
            if (SecurityContextHolder.getContext().getAuthentication() != null
                    && SecurityContextHolder.getContext().getAuthentication().getPrincipal() instanceof AccountPrincipal) {
                var session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
                SecurityContextHolder.clearContext();
            }
            throw exception;
        }
        sessions.onAuthentication(authentication, request, response);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        response.setHeader("Cache-Control", "no-store");
        return ResponseEntity.ok(authentication.getPrincipal());
    }

    @GetMapping("/api/auth/me")
    public Object me(Authentication authentication, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return authentication.getPrincipal();
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<Map<String, String>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("error", "Prijavite se ponovo"));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> malformedLogin() {
        return ResponseEntity.badRequest().body(Map.of("error", "Neispravan zahtjev za prijavu"));
    }

    public record LoginRequest(String username, String password, Role role) {
        @Override
        public String toString() {
            return "LoginRequest[credentials=redacted]";
        }
    }
}
