package com.internhub.auth;

import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import static com.internhub.auth.PasswordChangeService.*;

@RestController
public class CompanyPasswordController {
    private final PasswordChangeService service;
    public CompanyPasswordController(PasswordChangeService service) { this.service = service; }

    @PostMapping("/api/company/password")
    public ResponseEntity<Void> change(@AuthenticationPrincipal AccountPrincipal principal,
            @RequestBody ChangeRequest input, HttpServletRequest request) {
        service.change(principal, input);
        invalidate(request);
        return ResponseEntity.noContent().header("Cache-Control", "no-store").build();
    }

    @ExceptionHandler(ChangeException.class)
    public ResponseEntity<Map<String, String>> invalid(ChangeException exception, HttpServletRequest request) {
        if (exception.status() == HttpStatus.UNAUTHORIZED) invalidate(request);
        return error(exception.status(), exception.getMessage());
    }
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> malformed() { return error(HttpStatus.BAD_REQUEST, "Neispravan zahtjev za promjenu lozinke"); }
    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<Map<String, String>> unavailable() { return error(HttpStatus.SERVICE_UNAVAILABLE, "Promjena lozinke trenutno nije dostupna"); }
    private static void invalidate(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
    }
    private static ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).header("Cache-Control", "no-store").body(Map.of("error", message));
    }
}
