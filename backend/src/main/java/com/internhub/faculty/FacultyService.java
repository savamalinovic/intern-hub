package com.internhub.faculty;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import static com.internhub.faculty.FacultyModels.*;

@Service
public class FacultyService {
    private final FacultyRepository repository;
    private final PasswordEncoder passwords;
    private final StudentCsvReader csv;
    private final int defaultPageSize;
    private final int maxPageSize;

    public FacultyService(FacultyRepository repository, PasswordEncoder passwords, StudentCsvReader csv,
            @Value("${internhub.faculty.page.default-size:10}") int defaultPageSize,
            @Value("${internhub.faculty.page.max-size:50}") int maxPageSize) {
        if (defaultPageSize < 1 || maxPageSize < defaultPageSize)
            throw new IllegalArgumentException("Faculty page sizes must be positive and ordered");
        this.repository = repository;
        this.passwords = passwords;
        this.csv = csv;
        this.defaultPageSize = defaultPageSize;
        this.maxPageSize = maxPageSize;
    }

    @Transactional(readOnly = true)
    public Page<Student> students(int page, Integer requestedSize) {
        int size = pageSize(page, requestedSize);
        return page(repository.students(page, size), page, size, repository.studentCount());
    }
    @Transactional(readOnly = true)
    public Page<Company> companies(int page, Integer requestedSize) {
        int size = pageSize(page, requestedSize);
        return page(repository.companies(page, size), page, size, repository.companyCount());
    }
    @Transactional(readOnly = true)
    public Student student(long id) {
        return repository.student(id).orElseThrow(() -> FacultyException.missing("Student nije pronađen"));
    }
    @Transactional
    public Student createStudent(CreateStudent request) {
        FacultyValidation.student(request);
        if (repository.usernameExists(request.username()) || repository.studentConflict(request.indexNumber(), request.email(), 0))
            throw FacultyException.conflict("Korisničko ime, broj indeksa ili adresa e-pošte već postoje");
        return insertStudent(request);
    }
    @Transactional
    public Company createCompany(CreateCompany request) {
        FacultyValidation.company(request);
        if (repository.usernameExists(request.username())) throw FacultyException.conflict("Korisničko ime već postoji");
        long accountId = repository.createAccount(request.username(), passwords.encode(request.password()), "COMPANY", request.active() == null || request.active());
        long companyId = repository.createCompany(accountId, request);
        return repository.company(companyId).orElseThrow(() -> FacultyException.missing("Kompanija nije pronađena"));
    }
    @Transactional
    public Company companyStatus(long id, CompanyStatus request) {
        if (request == null || request.active() == null) throw FacultyException.invalid("Izaberite da li je nalog aktivan");
        var company = repository.company(id).orElseThrow(() -> FacultyException.missing("Kompanija nije pronađena"));
        repository.companyStatus(company.accountId(), request.active());
        return repository.company(id).orElseThrow(() -> FacultyException.missing("Kompanija nije pronađena"));
    }
    @Transactional
    public Student updateStudent(long id, UpdateStudent request) {
        FacultyValidation.student(request);
        repository.lockStudent(id);
        student(id);
        if (repository.studentConflict(request.indexNumber(), request.email(), id))
            throw FacultyException.conflict("Broj indeksa ili adresa e-pošte već postoje");
        repository.updateStudent(id, request);
        return student(id);
    }
    @Transactional
    public void deleteStudent(long id) {
        repository.lockStudent(id);
        var student = student(id);
        if (repository.hasHistory(id)) throw FacultyException.conflict("Student ima sačuvane prijave ili preporuke i ne može biti obrisan");
        repository.deleteStudent(student);
    }
    @Transactional
    public ImportResult importStudents(MultipartFile file) {
        var parsed = csv.read(file);
        if (!parsed.errors().isEmpty()) return new ImportResult(0, parsed.errors());
        Set<String> usernames = new HashSet<>();
        Set<String> indexes = new HashSet<>();
        Set<String> emails = new HashSet<>();
        List<ImportError> errors = new ArrayList<>();
        for (var row : parsed.rows()) {
            var request = row.student();
            boolean duplicate = !usernames.add(request.username());
            duplicate |= !indexes.add(request.indexNumber());
            duplicate |= !emails.add(request.email());
            if (duplicate) errors.add(new ImportError(row.number(), "Korisničko ime, broj indeksa ili adresa e-pošte se ponavljaju u CSV datoteci"));
        }
        var existing = repository.existingStudents(usernames, indexes, emails);
        for (var row : parsed.rows()) {
            var request = row.student();
            if (existing.usernames().contains(request.username()) || existing.indexes().contains(request.indexNumber()) || existing.emails().contains(request.email()))
                errors.add(new ImportError(row.number(), "Korisničko ime, broj indeksa ili adresa e-pošte već postoje"));
        }
        if (!errors.isEmpty()) return new ImportResult(0, List.copyOf(errors));
        // Only after every row has passed validation do we hash passwords and write accounts/profiles.
        for (var row : parsed.rows()) {
            var request = row.student();
            long accountId = repository.createAccount(request.username(), passwords.encode(request.password()), "STUDENT", true);
            repository.createStudent(accountId, request);
        }
        return new ImportResult(parsed.rows().size(), List.of());
    }

    private Student insertStudent(CreateStudent request) {
        long accountId = repository.createAccount(request.username(), passwords.encode(request.password()), "STUDENT", true);
        return student(repository.createStudent(accountId, request));
    }
    private int pageSize(int page, Integer requestedSize) {
        int size = requestedSize == null ? defaultPageSize : requestedSize;
        if (page < 0 || size < 1 || size > maxPageSize)
            throw FacultyException.invalid("Broj stranice mora biti nenegativan, a broj stavki po stranici između 1 i " + maxPageSize);
        return size;
    }
    private <T> Page<T> page(List<T> items, int page, int size, long count) {
        return new Page<>(items, page, size, count, count / size + (count % size == 0 ? 0 : 1));
    }
}
