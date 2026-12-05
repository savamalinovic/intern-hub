package com.internhub.recommendations;

import com.internhub.cv.CvRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import static com.internhub.recommendations.AiScorer.*;
import static com.internhub.recommendations.RecommendationModels.*;

@Service
public class RecommendationSnapshots {
    private final CvRepository cvs;
    private final RecommendationRepository repository;
    private final AiScorer scorer;
    private final Clock clock;
    private final int maximumCatalog;
    private final String promptVersion;

    public RecommendationSnapshots(CvRepository cvs, RecommendationRepository repository, AiScorer scorer, Clock clock,
            @Value("${internhub.recommendations.max-catalog-size:1000}") int maximumCatalog,
            @Value("${internhub.recommendations.prompt-version:1}") String promptVersion) {
        if (maximumCatalog < 1 || maximumCatalog > 10000 || promptVersion == null || promptVersion.isBlank() || promptVersion.length() > 100)
            throw new IllegalArgumentException("Recommendation source limits are invalid");
        this.cvs = cvs; this.repository = repository; this.scorer = scorer; this.clock = clock;
        this.maximumCatalog = maximumCatalog; this.promptVersion = promptVersion;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Snapshot load(long accountId) { return read(accountId, false); }

    @Transactional
    public void persistIfCurrent(Snapshot original, List<Score> scores) {
        // The student lock coordinates CV/photo saves and duplicate cache commits; no external call runs here.
        Snapshot current = read(original.accountId(), true);
        if (current.studentId() != original.studentId() || current.cvRevision() != original.cvRevision()
                || !current.fingerprint().equals(original.fingerprint()))
            throw new RecommendationException(HttpStatus.CONFLICT, "SOURCE_CHANGED", "Biografija ili oglasi za praksu su izmijenjeni. Pokušajte ponovo.");
        if (current.cached().isEmpty())
            repository.insert(current.studentId(), current.cvRevision(), current.fingerprint(), scorer.provider(), scorer.model(), scores);
    }

    private Snapshot read(long accountId, boolean lock) {
        long studentId = cvs.studentForAccount(accountId, lock).orElseThrow(() ->
                new RecommendationException(HttpStatus.NOT_FOUND, "STUDENT_NOT_FOUND", "Podaci o studentu nisu pronađeni"));
        var cv = cvs.read(studentId).orElseThrow(() ->
                new RecommendationException(HttpStatus.NOT_FOUND, "STUDENT_NOT_FOUND", "Podaci o studentu nisu pronađeni"));
        List<InternshipInput> catalog = repository.catalog(LocalDate.now(clock), maximumCatalog);
        if (catalog.size() > maximumCatalog)
            throw new RecommendationException(HttpStatus.PAYLOAD_TOO_LARGE, "CATALOG_TOO_LARGE", "Broj oglasa je prevelik za jednu izradu preporuka.");
        String fingerprint = RecommendationFingerprint.of(catalog, scorer.provider(), scorer.model(), promptVersion);
        var cached = cv.revision() == 0 ? Optional.<Run>empty()
                : repository.cached(studentId, cv.revision(), fingerprint, scorer.provider(), scorer.model());
        return new Snapshot(accountId, studentId, cv.revision(), RecommendationCvText.from(cv), List.copyOf(catalog),
                fingerprint, cached, cached.isPresent() || repository.hasHistory(studentId), repository.applications(studentId));
    }
}
