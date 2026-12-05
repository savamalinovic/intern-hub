package com.internhub.applications;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import static com.internhub.applications.ApplicationModels.*;

@Service
public class ApplicationService {
    private final ApplicationRepository repository;
    private final Clock clock;
    private final int defaultPageSize;
    private final int maxPageSize;
    private final int maxQueryLength;

    public ApplicationService(ApplicationRepository repository, Clock clock,
            @Value("${internhub.applications.page.default-size:10}") int defaultPageSize,
            @Value("${internhub.applications.page.max-size:50}") int maxPageSize,
            @Value("${internhub.applications.search.max-length:100}") int maxQueryLength) {
        if (defaultPageSize < 1 || maxPageSize < defaultPageSize || maxPageSize > 50 || maxQueryLength < 1 || maxQueryLength > 100)
            throw new IllegalArgumentException("Application limits must be positive and within supported bounds");
        this.repository = repository;
        this.clock = clock;
        this.defaultPageSize = defaultPageSize;
        this.maxPageSize = maxPageSize;
        this.maxQueryLength = maxQueryLength;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<Internship> catalog(long accountId, int page, Integer size, String title, Long companyId, Long technologyId) {
        Query query = query(page, size, title, companyId, technologyId);
        long studentId = student(accountId, false);
        LocalDate today = LocalDate.now(clock);
        return page(repository.catalog(studentId, query, today), query, repository.catalogCount(studentId, query, today));
    }
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Filters filters(long accountId) {
        student(accountId, false);
        return repository.filters(LocalDate.now(clock));
    }
    @Transactional(readOnly = true)
    public Internship detail(long accountId, long internshipId) {
        positive(internshipId);
        return repository.available(student(accountId, false), internshipId, LocalDate.now(clock)).orElseThrow(ApplicationException::missing);
    }
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<Application> history(long accountId, int page, Integer size, String title) {
        Query query = query(page, size, title, null, null);
        long studentId = student(accountId, false);
        LocalDate today = LocalDate.now(clock);
        return page(repository.history(studentId, query, today), query, repository.historyCount(studentId, query, today));
    }
    @Transactional(readOnly = true)
    public Application application(long accountId, long applicationId) {
        positive(applicationId);
        return repository.applicationForStudent(student(accountId, false), applicationId, LocalDate.now(clock)).orElseThrow(ApplicationException::missing);
    }
    @Transactional
    public Application apply(long accountId, long internshipId) {
        positive(internshipId);
        long studentId = student(accountId, true);
        long companyAccountId = repository.companyAccountForInternship(internshipId).orElseThrow(ApplicationException::missing);
        if (!repository.lockActiveCompanyAccount(companyAccountId)) throw ApplicationException.missing();
        LocalDate today = LocalDate.now(clock);
        if (!repository.lockAvailableInternship(internshipId, companyAccountId, today)) throw ApplicationException.missing();
        long applicationId = repository.insert(studentId, internshipId).orElseThrow(ApplicationException::duplicate);
        return repository.applicationForStudent(studentId, applicationId, today).orElseThrow(ApplicationException::missing);
    }
    @Transactional
    public Application decide(long accountId, long applicationId, Decision decision) {
        positive(applicationId);
        if (decision == null || decision.status() == null || decision.status() == Status.PENDING)
            throw ApplicationException.invalid("Prijavu možete prihvatiti ili odbiti");
        if (!repository.lockActiveCompanyAccount(accountId)) throw ApplicationException.missing();
        Status current = repository.lockCompanyApplication(accountId, applicationId).orElseThrow(ApplicationException::missing);
        if (current != Status.PENDING) throw ApplicationException.decided();
        repository.decide(applicationId, decision.status());
        return repository.applicationForCompany(accountId, applicationId, LocalDate.now(clock)).orElseThrow(ApplicationException::missing);
    }

    private long student(long accountId, boolean lock) {
        return repository.studentForAccount(accountId, lock).orElseThrow(ApplicationException::missing);
    }
    private static void positive(long id) { if (id < 1) throw ApplicationException.invalid("Identifikatori moraju biti pozitivni"); }
    private Query query(int page, Integer requestedSize, String title, Long companyId, Long technologyId) {
        int size = requestedSize == null ? defaultPageSize : requestedSize;
        if (page < 0 || size < 1 || size > maxPageSize)
            throw ApplicationException.invalid("Broj stranice mora biti nenegativan, a broj stavki po stranici između 1 i " + maxPageSize);
        if (companyId != null) positive(companyId);
        if (technologyId != null) positive(technologyId);
        String search = title == null ? "" : title.strip();
        if (search.codePointCount(0, search.length()) > maxQueryLength)
            throw ApplicationException.invalid("Pretraga može sadržati najviše " + maxQueryLength + " znakova");
        for (int at = 0; at < search.length();) {
            int point = search.codePointAt(at);
            if (Character.isISOControl(point) || (point >= 0xD800 && point <= 0xDFFF))
                throw ApplicationException.invalid("Pretraga sadrži nedozvoljene znakove");
            at += Character.charCount(point);
        }
        return new Query(page, size, search, companyId, technologyId);
    }
    private static <T> Page<T> page(List<T> items, Query query, long count) {
        return new Page<>(items, query.page(), query.size(), count, count / query.size() + (count % query.size() == 0 ? 0 : 1));
    }
}
