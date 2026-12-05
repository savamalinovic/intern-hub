package com.internhub.cv;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import static com.internhub.cv.CvModels.*;

final class CvValidation {
    private CvValidation() {}
    static WriteRequest validate(WriteRequest request, int maxEducation, int maxExperience, int maxSkills, int maxInterests) {
        if (request == null || request.revision() == null || request.revision() < 0 || request.revision() == Integer.MAX_VALUE)
            throw CvException.invalid("Potrebna je ispravna nenegativna revizija biografije");
        String firstName = text(request.firstName(), "Ime", 100, true, false);
        String lastName = text(request.lastName(), "Prezime", 100, true, false);
        String email = text(request.email(), "E-pošta", 254, true, false);
        if (!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) throw CvException.invalid("Unesite ispravnu adresu e-pošte");
        var education = new ArrayList<Education>();
        for (var item : bounded(request.education(), "Obrazovanje", maxEducation)) {
            if (item == null) throw CvException.invalid("Unesite podatke o obrazovanju");
            type(item.type(), Set.of("EDUCATION", "TRAINING")); dates(item.startDate(), item.endDate());
            education.add(new Education(item.type(), text(item.institution(), "Ustanova", 200, true, false),
                    text(item.qualification(), "Kvalifikacija", 200, true, false), text(item.description(), "Opis obrazovanja", 3000, false, true), item.startDate(), item.endDate()));
        }
        var experience = new ArrayList<Experience>();
        for (var item : bounded(request.experience(), "Iskustvo", maxExperience)) {
            if (item == null) throw CvException.invalid("Unesite podatke o iskustvu");
            type(item.type(), Set.of("WORK", "INTERNSHIP")); dates(item.startDate(), item.endDate());
            experience.add(new Experience(item.type(), text(item.organization(), "Organizacija", 200, true, false),
                    text(item.position(), "Radno mjesto", 200, true, false), text(item.description(), "Opis iskustva", 3000, false, true), item.startDate(), item.endDate()));
        }
        var skills = new LinkedHashMap<String, Skill>();
        for (var item : bounded(request.skills(), "Vještine", maxSkills)) {
            if (item == null) throw CvException.invalid("Unesite vještinu");
            String name = text(item.name(), "Naziv vještine", 100, true, false);
            skills.putIfAbsent(name, new Skill(name, text(item.description(), "Opis vještine", 300, false, true)));
        }
        var interests = new ArrayList<String>();
        for (String interest : bounded(request.interests(), "Interesovanja", maxInterests))
            interests.add(text(interest, "Interesovanje", 300, true, false));
        return new WriteRequest(firstName, lastName, email, text(request.phone(), "Telefon", 50, false, false),
                text(request.address(), "Adresa", 300, false, false), text(request.summary(), "Sažetak", 5000, false, true),
                request.revision(), List.copyOf(education), List.copyOf(experience), List.copyOf(skills.values()), List.copyOf(interests));
    }
    private static <T> List<T> bounded(List<T> items, String field, int maximum) {
        if (items == null || items.size() > maximum) throw CvException.invalid(field + ": dozvoljeno je najviše " + maximum + " stavki");
        return items;
    }
    private static void type(String value, Set<String> allowed) {
        if (value == null || !allowed.contains(value)) throw CvException.invalid("Nepodržana vrsta odjeljka biografije");
    }
    private static void dates(LocalDate start, LocalDate end) {
        if (start == null || start.getYear() < 1 || start.getYear() > 9999
                || end != null && (end.getYear() < 1 || end.getYear() > 9999 || end.isBefore(start)))
            throw CvException.invalid("Unesite datum početka. Godina mora biti između 0001. i 9999, a datum završetka ne smije biti prije početka");
    }
    private static String text(String value, String field, int maximum, boolean required, boolean multiline) {
        if (value == null) { if (required) throw CvException.invalid(field + ": obavezan unos"); return ""; }
        for (int offset = 0; offset < value.length();) {
            int point = value.codePointAt(offset);
            if (point >= 0xD800 && point <= 0xDFFF || Character.isISOControl(point) && !(multiline && (point == 9 || point == 10 || point == 13))
                    || point == 0xFFFE || point == 0xFFFF)
                throw CvException.invalid(field + ": sadrži nedozvoljene znakove");
            offset += Character.charCount(point);
        }
        value = value.strip();
        if (required && value.isBlank()) throw CvException.invalid(field + ": obavezan unos");
        if (value.codePointCount(0, value.length()) > maximum) throw CvException.invalid(field + ": unos je predugačak");
        return value;
    }
}
