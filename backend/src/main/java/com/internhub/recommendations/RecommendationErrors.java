package com.internhub.recommendations;

import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(basePackageClasses = StudentRecommendationController.class)
public class RecommendationErrors {
    @ExceptionHandler(RecommendationException.class)
    ResponseEntity<Map<String, String>> business(RecommendationException exception) {
        return error(exception.status(), exception.code(), exception.getMessage(), exception.retryAfter());
    }
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, String>> conflict() {
        return error(HttpStatus.CONFLICT, "SOURCE_CHANGED", "Biografija ili oglasi za praksu su izmijenjeni. Pokušajte ponovo.", 0);
    }
    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    ResponseEntity<Map<String, String>> invalid() {
        return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Neispravan zahtjev za preporuke.", 0);
    }
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<Map<String, String>> unavailable() {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "RECOMMENDATIONS_UNAVAILABLE", "Preporuke trenutno nisu dostupne. Pokušajte ponovo.", 0);
    }
    private ResponseEntity<Map<String, String>> error(HttpStatus status, String code, String message, int retryAfter) {
        var response = ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).header("Cache-Control", "no-store")
                .header("X-Content-Type-Options", "nosniff");
        if (retryAfter > 0) response.header("Retry-After", String.valueOf(retryAfter));
        return response.body(Map.of("code", code, "error", message));
    }
}
