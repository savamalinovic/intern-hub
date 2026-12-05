package com.internhub.faculty;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/** Formatting for display only; submitted date values retain their ISO format. */
public final class PortalDisplay {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.uuuu.");
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("dd.MM.uuuu. HH:mm")
            .withZone(ZoneId.of("Europe/Sarajevo"));
    private PortalDisplay() {}

    public static String date(String value) {
        if (value == null || value.isBlank()) return "";
        try { return DATE.format(LocalDate.parse(value)); }
        catch (DateTimeParseException ignored) {
            try { return TIMESTAMP.format(Instant.parse(value)); }
            catch (DateTimeParseException invalid) { return value; }
        }
    }
}
