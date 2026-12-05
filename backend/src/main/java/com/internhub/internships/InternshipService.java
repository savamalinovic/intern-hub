package com.internhub.internships;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.internhub.internships.InternshipModels.*;

@Service
public class InternshipService {
    private final InternshipRepository repository;
    private final Clock clock;
    private final int defaultPageSize;
    private final int maxPageSize;
    private final int maxTechnologies;
    private final int feedLimit;

    public InternshipService(InternshipRepository repository, Clock clock,
            @Value("${internhub.internships.page.default-size:10}") int defaultPageSize,
            @Value("${internhub.internships.page.max-size:50}") int maxPageSize,
            @Value("${internhub.internships.max-technologies:20}") int maxTechnologies,
            @Value("${internhub.rss.max-items:50}") int feedLimit) {
        if (defaultPageSize < 1 || maxPageSize < defaultPageSize || maxPageSize > 50
                || maxTechnologies < 1 || maxTechnologies > 20 || feedLimit < 1 || feedLimit > 50)
            throw new IllegalArgumentException("Internship limits must be positive and within their supported bounds");
        this.repository = repository;
        this.clock = clock;
        this.defaultPageSize = defaultPageSize;
        this.maxPageSize = maxPageSize;
        this.maxTechnologies = maxTechnologies;
        this.feedLimit = feedLimit;
    }

    @Transactional(readOnly = true)
    public Page companyList(long accountId, int page, Integer requestedSize) {
        int size = pageSize(page, requestedSize);
        long companyId = company(accountId);
        return page(repository.companyList(companyId, page, size), page, size, repository.companyCount(companyId));
    }
    @Transactional(readOnly = true)
    public Internship own(long accountId, long id) { return ownForCompany(company(accountId), id); }
    @Transactional
    public Internship create(long accountId, WriteRequest request) {
        var valid = InternshipValidation.validate(request, false, maxTechnologies);
        long companyId = company(accountId);
        long id = repository.insert(companyId, valid);
        repository.replaceTechnologies(id, valid.technologies());
        return ownForCompany(companyId, id);
    }
    @Transactional
    public Internship update(long accountId, long id, WriteRequest request) {
        var valid = InternshipValidation.validate(request, true, maxTechnologies);
        long companyId = company(accountId);
        if (!repository.lockOwn(companyId, id)) throw InternshipException.missing();
        if (!repository.update(companyId, id, valid)) throw InternshipException.stale();
        repository.replaceTechnologies(id, valid.technologies());
        return ownForCompany(companyId, id);
    }
    @Transactional
    public void delete(long accountId, long id) {
        long companyId = company(accountId);
        if (!repository.lockOwn(companyId, id)) throw InternshipException.missing();
        if (repository.hasHistory(id)) throw InternshipException.history();
        repository.delete(companyId, id);
    }
    @Transactional(readOnly = true)
    public Page facultyList(int page, Integer requestedSize) {
        int size = pageSize(page, requestedSize);
        return page(repository.facultyList(page, size), page, size, repository.count());
    }
    @Transactional(readOnly = true)
    public Internship detail(long id) { return repository.detail(id).orElseThrow(InternshipException::missing); }
    @Transactional(readOnly = true)
    public Internship published(long id) {
        return repository.published(id, LocalDate.now(clock)).orElseThrow(InternshipException::missing);
    }
    @Transactional(readOnly = true)
    public List<Internship> feed() { return repository.feed(LocalDate.now(clock), feedLimit); }

    private long company(long accountId) { return repository.companyForAccount(accountId).orElseThrow(InternshipException::missing); }
    private Internship ownForCompany(long companyId, long id) { return repository.own(companyId, id).orElseThrow(InternshipException::missing); }
    private int pageSize(int page, Integer requestedSize) {
        int size = requestedSize == null ? defaultPageSize : requestedSize;
        if (page < 0 || size < 1 || size > maxPageSize)
            throw InternshipException.invalid("Broj stranice mora biti nenegativan, a broj stavki po stranici između 1 i " + maxPageSize);
        return size;
    }
    private Page page(List<Internship> items, int page, int size, long count) {
        return new Page(items, page, size, count, count / size + (count % size == 0 ? 0 : 1));
    }
}
