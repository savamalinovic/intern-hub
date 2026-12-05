package com.internhub.applications;

import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(basePackageClasses = StudentApplicationController.class)
public class ApplicationErrors {
    @ExceptionHandler(ApplicationException.class)
    ResponseEntity<Map<String, String>> business(ApplicationException exception) { return error(exception.status(), exception.getMessage()); }
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, String>> conflict() { return error(HttpStatus.CONFLICT, "Prijava je u sukobu sa sačuvanim podacima. Učitajte je ponovo i pokušajte još jednom"); }
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    ResponseEntity<Map<String, String>> invalid() { return error(HttpStatus.BAD_REQUEST, "Neispravan zahtjev za prijavu na praksu"); }
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<Map<String, String>> unavailable() { return error(HttpStatus.SERVICE_UNAVAILABLE, "Prijave na praksu trenutno nisu dostupne"); }
    private ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
        return ApplicationResponses.json(Map.of("error", message), status);
    }
}
