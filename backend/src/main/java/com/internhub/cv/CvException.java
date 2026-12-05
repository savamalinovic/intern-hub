package com.internhub.cv;

import org.springframework.http.HttpStatus;

public class CvException extends RuntimeException {
    private final HttpStatus status;
    private CvException(HttpStatus status, String message) { super(message); this.status = status; }
    public HttpStatus status() { return status; }
    public static CvException invalid(String message) { return new CvException(HttpStatus.BAD_REQUEST, message); }
    public static CvException missing() { return new CvException(HttpStatus.NOT_FOUND, "Biografija ili traženi podatak nisu pronađeni"); }
    public static CvException stale() { return new CvException(HttpStatus.CONFLICT, "Biografija je izmijenjena. Učitajte je ponovo prije čuvanja"); }
    public static CvException tooLarge() { return new CvException(HttpStatus.PAYLOAD_TOO_LARGE, "Fotografija je veća od dozvoljene veličine"); }
}
