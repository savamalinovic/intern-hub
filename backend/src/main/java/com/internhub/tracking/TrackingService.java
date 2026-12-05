package com.internhub.tracking;

import com.internhub.auth.Role;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import static com.internhub.tracking.TrackingModels.*;

@Service
public class TrackingService {
    private final TrackingRepository repository;
    private final int defaultPageSize;
    private final int maxPageSize;
    private final int maxQueryLength;
    private final int maxActivitiesLength;
    private final int maxFeedbackLength;
    private final int gradeMin;
    private final int gradeMax;

    public TrackingService(TrackingRepository repository,
            @Value("${internhub.tracking.page.default-size:10}") int defaultPageSize,
            @Value("${internhub.tracking.page.max-size:50}") int maxPageSize,
            @Value("${internhub.tracking.search.max-length:100}") int maxQueryLength,
            @Value("${internhub.tracking.activities.max-length:5000}") int maxActivitiesLength,
            @Value("${internhub.tracking.feedback.max-length:5000}") int maxFeedbackLength,
            @Value("${internhub.tracking.grade.min:1}") int gradeMin,
            @Value("${internhub.tracking.grade.max:10}") int gradeMax) {
        if (defaultPageSize < 1 || maxPageSize < defaultPageSize || maxPageSize > 50
                || maxQueryLength < 1 || maxQueryLength > 100 || maxActivitiesLength < 1 || maxActivitiesLength > 5000
                || maxFeedbackLength < 1 || maxFeedbackLength > 5000 || gradeMin < 1 || gradeMax < gradeMin || gradeMax > Short.MAX_VALUE)
            throw new IllegalArgumentException("Tracking limits must be positive and within supported bounds");
        this.repository = repository;
        this.defaultPageSize = defaultPageSize;
        this.maxPageSize = maxPageSize;
        this.maxQueryLength = maxQueryLength;
        this.maxActivitiesLength = maxActivitiesLength;
        this.maxFeedbackLength = maxFeedbackLength;
        this.gradeMin = gradeMin;
        this.gradeMax = gradeMax;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<Practice> practices(Role role, long accountId, int page, Integer size, String search) {
        var query = query(role, page, size, search);
        return page(repository.practices(role, accountId, query), query, repository.practiceCount(role, accountId, query));
    }
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Detail detail(Role role, long accountId, long applicationId) {
        Practice practice = practice(role, accountId, applicationId, false);
        return new Detail(practice, repository.evaluation(Role.COMPANY, applicationId),
                repository.evaluation(Role.FACULTY, applicationId), gradeMin, gradeMax);
    }
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<Entry> entries(Role role, long accountId, long applicationId, int page, Integer size, String search) {
        var query = query(role, page, size, search);
        practice(role, accountId, applicationId, false);
        return page(repository.entries(applicationId, query), query, repository.entryCount(applicationId, query));
    }
    @Transactional(readOnly = true)
    public Entry entry(Role role, long accountId, long applicationId, LocalDate weekStart) {
        week(weekStart);
        practice(role, accountId, applicationId, false);
        return repository.entry(applicationId, weekStart).orElseThrow(TrackingException::missing);
    }
    @Transactional
    public Entry saveEntry(long accountId, long applicationId, LocalDate weekStart, EntryRequest request) {
        week(weekStart);
        if (request == null) throw TrackingException.invalid("Unesite sedmične aktivnosti");
        revision(request.revision(), true);
        String activities = text(request.activities(), "Aktivnosti", true, maxActivitiesLength);
        Practice practice = practice(Role.STUDENT, accountId, applicationId, true);
        LocalDate weekEnd;
        try { weekEnd = weekStart.plusDays(6); }
        catch (DateTimeException exception) { throw TrackingException.invalid("Sedmica je izvan dozvoljenog raspona datuma"); }
        if (weekStart.isAfter(practice.endDate()) || weekEnd.isBefore(practice.startDate()))
            throw TrackingException.invalid("Sedmica mora obuhvatati najmanje jedan dan trajanja prakse");
        EntryRequest valid = new EntryRequest(activities, request.revision());
        int nextRevision = repository.nextDiaryRevision(applicationId).orElseThrow(TrackingException::stale);
        return (valid.revision() == 0 ? repository.insertEntry(applicationId, weekStart, activities, nextRevision)
                : repository.updateEntry(applicationId, weekStart, valid, nextRevision)).orElseThrow(TrackingException::stale);
    }
    @Transactional
    public void deleteEntry(long accountId, long applicationId, LocalDate weekStart, Integer expectedRevision) {
        week(weekStart);
        revision(expectedRevision, false);
        practice(Role.STUDENT, accountId, applicationId, true);
        if (!repository.deleteEntry(applicationId, weekStart, expectedRevision)) throw TrackingException.stale();
    }
    @Transactional
    public Evaluation saveEvaluation(Role role, long accountId, long applicationId, EvaluationRequest request) {
        if (role != Role.COMPANY && role != Role.FACULTY) throw TrackingException.forbidden();
        if (request == null) throw TrackingException.invalid("Unesite ocjenu ili povratne informacije");
        revision(request.revision(), true);
        String feedback = text(request.feedback(), "Povratne informacije", role == Role.COMPANY, maxFeedbackLength);
        Integer grade = request.grade();
        if ((role == Role.FACULTY && grade == null) || (grade != null && (grade < gradeMin || grade > gradeMax)))
            throw TrackingException.invalid("Ocjena mora biti između " + gradeMin + " i " + gradeMax);
        practice(role, accountId, applicationId, true);
        var valid = new EvaluationRequest(feedback, grade, request.revision());
        return (valid.revision() == 0 ? repository.insertEvaluation(role, accountId, applicationId, valid)
                : repository.updateEvaluation(role, accountId, applicationId, valid)).orElseThrow(TrackingException::stale);
    }

    private Practice practice(Role role, long accountId, long applicationId, boolean lock) {
        if (role == null) throw TrackingException.forbidden();
        if (accountId < 1 || applicationId < 1) throw TrackingException.invalid("Identifikatori moraju biti pozitivni");
        return repository.practice(role, accountId, applicationId, lock).orElseThrow(TrackingException::missing);
    }
    private Query query(Role role, int page, Integer requestedSize, String search) {
        if (role == null) throw TrackingException.forbidden();
        int size = requestedSize == null ? defaultPageSize : requestedSize;
        if (page < 0 || size < 1 || size > maxPageSize)
            throw TrackingException.invalid("Broj stranice mora biti nenegativan, a broj stavki po stranici između 1 i " + maxPageSize);
        String value = role == Role.STUDENT ? text(search, "Pretraga", false, maxQueryLength) : "";
        if (value.codePoints().anyMatch(Character::isISOControl)) throw TrackingException.invalid("Pretraga sadrži nedozvoljene znakove");
        return new Query(page, size, value);
    }
    private static void week(LocalDate weekStart) {
        if (weekStart == null || weekStart.getDayOfWeek() != DayOfWeek.MONDAY || weekStart.getYear() < 1 || weekStart.getYear() > 9999)
            throw TrackingException.invalid("Početak sedmice mora biti ponedjeljak u dozvoljenom rasponu datuma");
    }
    private static void revision(Integer value, boolean allowZero) {
        if (value == null || value < (allowZero ? 0 : 1)) throw TrackingException.invalid("Potrebna je ispravna revizija zapisa");
    }
    private static String text(String input, String label, boolean required, int maximum) {
        String value = input == null ? "" : input.strip();
        if ((required && value.isEmpty()) || value.codePointCount(0, value.length()) > maximum)
            throw TrackingException.invalid(label + ": unos mora " + (required ? "sadržati tekst i " : "") + "imati najviše " + maximum + " znakova");
        for (int at = 0; at < value.length();) {
            int point = value.codePointAt(at);
            if ((Character.isISOControl(point) && point != '\n' && point != '\r' && point != '\t') || (point >= 0xD800 && point <= 0xDFFF))
                throw TrackingException.invalid(label + ": sadrži nedozvoljene znakove");
            at += Character.charCount(point);
        }
        return value;
    }
    private static <T> Page<T> page(List<T> items, Query query, long count) {
        return new Page<>(items, query.page(), query.size(), count, count / query.size() + (count % query.size() == 0 ? 0 : 1));
    }
}
