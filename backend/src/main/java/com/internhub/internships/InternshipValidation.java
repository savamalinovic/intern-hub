package com.internhub.internships;

import java.util.LinkedHashSet;
import java.util.List;
import static com.internhub.internships.InternshipModels.*;

final class InternshipValidation {
    private InternshipValidation() {}

    static WriteRequest validate(WriteRequest request, boolean updating, int maxTechnologies) {
        if (request == null) throw InternshipException.invalid("Unesite podatke o praksi");
        String title = text(request.title(), "Naziv", 200, true);
        String description = text(request.description(), "Opis", 10000, true);
        String requirements = text(request.requirements(), "Uslovi", 10000, false);
        if (request.startDate() == null || request.endDate() == null || request.endDate().isBefore(request.startDate()))
            throw InternshipException.invalid("Unesite datume početka i završetka. Završetak ne smije biti prije početka");
        if (request.startDate().getYear() < 1 || request.startDate().getYear() > 9999
                || request.endDate().getYear() < 1 || request.endDate().getYear() > 9999)
            throw InternshipException.invalid("Godina mora biti između 0001. i 9999");
        if (request.status() == null) throw InternshipException.invalid("Izaberite status");
        if (updating && (request.revision() == null || request.revision() < 1))
            throw InternshipException.invalid("Potrebna je pozitivna revizija zapisa");
        if (request.technologies() == null || request.technologies().isEmpty() || request.technologies().size() > maxTechnologies)
            throw InternshipException.invalid("Unesite između 1 i " + maxTechnologies + " tehnologija");
        var names = new LinkedHashSet<String>();
        for (String name : request.technologies()) names.add(text(name, "Tehnologija", 100, true));
        return new WriteRequest(title, description, requirements, request.startDate(), request.endDate(),
                request.status(), List.copyOf(names), request.revision());
    }

    private static String text(String value, String field, int maxLength, boolean required) {
        if (value == null) {
            if (required) throw InternshipException.invalid(field + ": obavezan unos");
            return "";
        }
        // Validate before trimming so forbidden controls cannot disappear during normalization.
        validXml(value);
        value = value.strip();
        if (required && value.isBlank()) throw InternshipException.invalid(field + ": obavezan unos");
        if (value.codePointCount(0, value.length()) > maxLength)
            throw InternshipException.invalid(field + ": najviše " + maxLength + " znakova");
        return value;
    }

    static void validXml(String text) {
        for (int offset = 0; offset < text.length();) {
            int codePoint = text.codePointAt(offset);
            if (!(codePoint == 9 || codePoint == 10 || codePoint == 13
                    || codePoint >= 0x20 && codePoint <= 0xD7FF
                    || codePoint >= 0xE000 && codePoint <= 0xFFFD
                    || codePoint >= 0x10000 && codePoint <= 0x10FFFF))
                throw InternshipException.invalid("Tekst sadrži nedozvoljene znakove");
            offset += Character.charCount(codePoint);
        }
    }
}
