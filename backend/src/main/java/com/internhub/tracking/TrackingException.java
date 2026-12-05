package com.internhub.tracking;

import org.springframework.http.HttpStatus;

public class TrackingException extends RuntimeException {
    private final HttpStatus status;
    private TrackingException(HttpStatus status, String message) { super(message); this.status = status; }
    public HttpStatus status() { return status; }
    public static TrackingException invalid(String message) { return new TrackingException(HttpStatus.BAD_REQUEST, message); }
    public static TrackingException missing() { return new TrackingException(HttpStatus.NOT_FOUND, "Praksa ili zapis nisu pronađeni"); }
    public static TrackingException forbidden() { return new TrackingException(HttpStatus.FORBIDDEN, "Pristup nije dozvoljen"); }
    public static TrackingException stale() { return new TrackingException(HttpStatus.CONFLICT, "Zapis je izmijenjen. Učitajte najnoviju verziju prije čuvanja"); }
}
