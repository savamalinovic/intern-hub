package com.internhub.auth;

import java.io.IOException;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;

final class SecurityErrors {
    private SecurityErrors() {}

    static void write(HttpServletResponse response, int status) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write(status == 401
                ? "{\"error\":\"Prijavite se ponovo\"}" : "{\"error\":\"Pristup nije dozvoljen\"}");
    }
}
