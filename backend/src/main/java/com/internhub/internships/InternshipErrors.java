package com.internhub.internships;

import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(basePackageClasses = CompanyInternshipController.class)
public class InternshipErrors {
    @ExceptionHandler(InternshipException.class)
    ResponseEntity<Map<String, String>> business(InternshipException exception) { return error(exception.status(), exception.getMessage()); }
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, String>> conflict() { return error(HttpStatus.CONFLICT, "Praksa ima sačuvanu istoriju. Možete je zatvoriti ili arhivirati"); }
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<Map<String, String>> invalid() { return error(HttpStatus.BAD_REQUEST, "Neispravan zahtjev za praksu"); }
    @ExceptionHandler({DataAccessException.class, RssWriter.FeedException.class})
    ResponseEntity<Map<String, String>> unavailable() { return error(HttpStatus.SERVICE_UNAVAILABLE, "Prakse trenutno nisu dostupne"); }
    private ResponseEntity<Map<String, String>> error(HttpStatus status, String message) { return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(Map.of("error", message)); }
}
