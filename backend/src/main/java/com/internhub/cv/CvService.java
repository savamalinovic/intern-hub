package com.internhub.cv;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.multipart.MultipartFile;
import static com.internhub.cv.CvModels.*;

@Service
public class CvService {
    private final CvRepository repository;
    private final CvPhotoSanitizer photos;
    private final int maxEducation, maxExperience, maxSkills, maxInterests, maxPhotoBytes, maxPhotoSide, maxPageSize, defaultPageSize;
    private final long maxPhotoPixels;
    public CvService(CvRepository repository, CvPhotoSanitizer photos,
            @Value("${internhub.cv.max-education:20}") int maxEducation,
            @Value("${internhub.cv.max-experience:20}") int maxExperience,
            @Value("${internhub.cv.max-skills:50}") int maxSkills,
            @Value("${internhub.cv.max-interests:20}") int maxInterests,
            @Value("${internhub.upload.max-photo-bytes:2097152}") int maxPhotoBytes,
            @Value("${internhub.cv.photo.max-side:2048}") int maxPhotoSide,
            @Value("${internhub.cv.photo.max-pixels:4194304}") long maxPhotoPixels,
            @Value("${internhub.cv.candidates.default-size:10}") int defaultPageSize,
            @Value("${internhub.cv.candidates.max-size:50}") int maxPageSize) {
        if (maxEducation < 1 || maxEducation > 20 || maxExperience < 1 || maxExperience > 20
                || maxSkills < 1 || maxSkills > 50 || maxInterests < 1 || maxInterests > 20
                || maxPhotoBytes < 1 || maxPhotoBytes > 2097152 || maxPhotoSide < 1 || maxPhotoSide > 2048
                || maxPhotoPixels < 1 || maxPhotoPixels > 4194304 || defaultPageSize < 1 || maxPageSize < defaultPageSize || maxPageSize > 50)
            throw new IllegalArgumentException("CV limits must be positive and within supported bounds");
        this.repository = repository; this.photos = photos;
        this.maxEducation = maxEducation; this.maxExperience = maxExperience; this.maxSkills = maxSkills; this.maxInterests = maxInterests;
        this.maxPhotoBytes = maxPhotoBytes; this.maxPhotoSide = maxPhotoSide; this.maxPhotoPixels = maxPhotoPixels;
        this.defaultPageSize = defaultPageSize; this.maxPageSize = maxPageSize;
    }
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Cv own(long accountId) { return read(student(accountId, false)); }
    @Transactional
    public Cv save(long accountId, WriteRequest request) {
        var valid = CvValidation.validate(request, maxEducation, maxExperience, maxSkills, maxInterests);
        long studentId = student(accountId, true);
        long cvId;
        if (valid.revision() == 0) {
            if (repository.exists(studentId)) throw CvException.stale();
            cvId = repository.insert(studentId, valid);
        } else cvId = repository.update(studentId, valid).orElseThrow(CvException::stale);
        repository.replaceSections(cvId, valid);
        return read(studentId);
    }
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Cv forApplication(long companyAccountId, long applicationId) {
        long studentId = applicationStudent(companyAccountId, applicationId);
        Cv cv = read(studentId);
        if (cv.revision() == 0) throw CvException.missing();
        return cv;
    }
    @Transactional(readOnly = true)
    public Photo ownPhoto(long accountId) { return photo(student(accountId, false)); }
    @Transactional(readOnly = true)
    public Photo photoForApplication(long companyAccountId, long applicationId) { return photo(applicationStudent(companyAccountId, applicationId)); }
    @Transactional
    public Cv uploadPhoto(long accountId, int revision, MultipartFile upload) {
        validPhotoRevision(revision);
        long studentId = student(accountId, true);
        if (!repository.exists(studentId)) throw CvException.missing();
        if (read(studentId).revision() != revision) throw CvException.stale();
        Photo photo = photos.sanitize(upload, maxPhotoBytes, maxPhotoSide, maxPhotoPixels);
        if (!repository.setPhoto(studentId, revision, photo)) throw CvException.stale();
        return read(studentId);
    }
    @Transactional
    public Cv deletePhoto(long accountId, int revision) {
        validPhotoRevision(revision);
        long studentId = student(accountId, true);
        if (!repository.exists(studentId)) throw CvException.missing();
        if (!repository.setPhoto(studentId, revision, null)) throw CvException.stale();
        return read(studentId);
    }
    @Transactional(readOnly = true)
    public CandidatePage candidates(long accountId, long internshipId, int page, Integer requestedSize) {
        int size = requestedSize == null ? defaultPageSize : requestedSize;
        if (page < 0 || size < 1 || size > maxPageSize) throw CvException.invalid("Neispravan broj stranice ili broj kandidata po stranici");
        if (!repository.ownsInternship(accountId, internshipId)) throw CvException.missing();
        long count = repository.candidateCount(internshipId);
        return new CandidatePage(repository.candidates(internshipId, page, size), page, size, count, count / size + (count % size == 0 ? 0 : 1));
    }
    private void validPhotoRevision(int revision) {
        if (revision < 1 || revision == Integer.MAX_VALUE) throw CvException.invalid("Potrebna je ispravna pozitivna revizija biografije");
    }
    private long student(long accountId, boolean lock) { return repository.studentForAccount(accountId, lock).orElseThrow(CvException::missing); }
    private long applicationStudent(long accountId, long applicationId) { return repository.studentForApplication(accountId, applicationId).orElseThrow(CvException::missing); }
    private Cv read(long studentId) { return repository.read(studentId).orElseThrow(CvException::missing); }
    private Photo photo(long studentId) { return repository.photo(studentId).orElseThrow(CvException::missing); }
}
