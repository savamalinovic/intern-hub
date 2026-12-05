package com.internhub.applications;

import org.springframework.http.HttpStatus;

public class ApplicationException extends RuntimeException {
    private final HttpStatus status;
    private ApplicationException(HttpStatus status, String message) { super(message); this.status = status; }
    public HttpStatus status() { return status; }
    public static ApplicationException invalid(String message) { return new ApplicationException(HttpStatus.BAD_REQUEST, message); }
    public static ApplicationException missing() { return new ApplicationException(HttpStatus.NOT_FOUND, "Praksa ili prijava nisu pronađene"); }
    public static ApplicationException duplicate() { return new ApplicationException(HttpStatus.CONFLICT, "Već ste se prijavili na ovu praksu"); }
    public static ApplicationException decided() { return new ApplicationException(HttpStatus.CONFLICT, "O ovoj prijavi je već odlučeno. Učitajte spisak prijavljenih ponovo"); }
}
