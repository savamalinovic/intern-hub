package com.internhub.faculty;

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
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

@RestControllerAdvice(basePackageClasses = FacultyController.class)
public class FacultyErrors {
    @ExceptionHandler(FacultyException.class)
    ResponseEntity<Map<String, String>> business(FacultyException exception) {
        return error(exception.status(), exception.getMessage());
    }
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, String>> conflict() {
        return error(HttpStatus.CONFLICT, "Izmjena je u sukobu sa postojećim nalogom, studentom ili sačuvanom istorijom");
    }
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class, MissingServletRequestPartException.class, MultipartException.class})
    ResponseEntity<Map<String, String>> invalid() { return error(HttpStatus.BAD_REQUEST, "Neispravan zahtjev ili datoteka"); }
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<Map<String, String>> unavailable() { return error(HttpStatus.SERVICE_UNAVAILABLE, "Upravljanje nalozima trenutno nije dostupno"); }
    private ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }
}
