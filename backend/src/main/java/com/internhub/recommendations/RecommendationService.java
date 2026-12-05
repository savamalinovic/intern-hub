package com.internhub.recommendations;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import static com.internhub.recommendations.AiScorer.*;
import static com.internhub.recommendations.RecommendationModels.*;

@Service
public class RecommendationService {
    private final RecommendationSnapshots snapshots;
    private final AiScorer scorer;
    private final Set<Long> generating = ConcurrentHashMap.newKeySet();
    private final int defaultPageSize, maximumPageSize, maximumResults, maximumSearch;

    public RecommendationService(RecommendationSnapshots snapshots, AiScorer scorer,
            @Value("${internhub.recommendations.page.default-size:3}") int defaultPageSize,
            @Value("${internhub.recommendations.page.max-size:5}") int maximumPageSize,
            @Value("${internhub.recommendations.max-results:5}") int maximumResults,
            @Value("${internhub.recommendations.search.max-length:100}") int maximumSearch) {
        if (defaultPageSize < 1 || maximumPageSize < defaultPageSize || maximumPageSize > 5
                || maximumResults < 1 || maximumResults > 5 || maximumSearch < 1 || maximumSearch > 100)
            throw new IllegalArgumentException("Recommendation result limits are invalid");
        this.snapshots = snapshots; this.scorer = scorer;
        this.defaultPageSize = defaultPageSize; this.maximumPageSize = maximumPageSize;
        this.maximumResults = maximumResults; this.maximumSearch = maximumSearch;
    }

    public Page current(long accountId, int page, Integer size, String search) {
        Query query = query(page, size, search);
        return view(snapshots.load(accountId), query);
    }

    public Page generate(long accountId) {
        if (!generating.add(accountId))
            throw new RecommendationException(HttpStatus.CONFLICT, "GENERATION_IN_PROGRESS", "Izrada preporuka je u toku. Pokušajte uskoro ponovo.", 2);
        try {
            Snapshot source = snapshots.load(accountId);
            Query query = query(0, null, null);
            Page existing = view(source, query);
            if (existing.status() == Status.READY || existing.status() == Status.EMPTY) return existing;
            if (existing.status() == Status.CV_REQUIRED)
                throw new RecommendationException(HttpStatus.CONFLICT, "CV_REQUIRED", "Sačuvajte biografiju prije izrade preporuka.");
            if (!scorer.configured())
                throw new RecommendationException(HttpStatus.SERVICE_UNAVAILABLE, "AI_NOT_CONFIGURED", "Preporuke trenutno nisu dostupne. Možete pregledati oglase za praksu.");
            List<Score> scores = normalizedScores(source.catalog(), scorer.score(source.cvText(), source.catalog()));
            snapshots.persistIfCurrent(source, scores);
            Page result = view(snapshots.load(accountId), query);
            if (result.status() != Status.READY && result.status() != Status.EMPTY)
                throw new RecommendationException(HttpStatus.CONFLICT, "SOURCE_CHANGED", "Biografija ili oglasi za praksu su izmijenjeni. Pokušajte ponovo.");
            return result;
        } finally { generating.remove(accountId); }
    }

    private Page view(Snapshot source, Query query) {
        if (source.cvRevision() < 1) return state(Status.CV_REQUIRED, source, query);
        if (source.catalog().stream().noneMatch(InternshipInput::available)) return state(Status.EMPTY, source, query);
        if (source.cached().isEmpty()) {
            if (!scorer.configured()) return state(Status.NOT_CONFIGURED, source, query);
            return state(source.hasHistory() ? Status.STALE : Status.MISSING, source, query);
        }
        Run run = source.cached().get();
        var scores = normalizedScores(source.catalog(), run.scores());
        var byId = new HashMap<Long, InternshipInput>();
        for (var internship : source.catalog()) byId.put(internship.id(), internship);
        List<Card> cards = scores.stream().filter(score -> byId.get(score.internshipId()).available())
                .sorted(Comparator.comparing(Score::score).reversed().thenComparingLong(Score::internshipId))
                .limit(maximumResults).map(score -> {
                    var internship = byId.get(score.internshipId());
                    var application = source.applications().get(internship.id());
                    return new Card(internship.id(), internship.title(), internship.companyName(), internship.startDate(), internship.endDate(),
                            internship.technologies(), score.score(), score.explanation(),
                            application == null ? null : application.id(), application == null ? null : application.status());
                }).filter(card -> card.title().toLowerCase(Locale.ROOT).contains(query.search().toLowerCase(Locale.ROOT))).toList();
        long offset = (long) query.page() * query.size();
        List<Card> items = offset >= cards.size() ? List.of() : cards.subList((int) offset, Math.min(cards.size(), (int) offset + query.size()));
        return new Page(Status.READY, List.copyOf(items), query.page(), query.size(), cards.size(),
                cards.size() / query.size() + (cards.size() % query.size() == 0 ? 0 : 1), run.createdAt(), source.cvRevision());
    }
    private Page state(Status status, Snapshot source, Query query) {
        return new Page(status, List.of(), query.page(), query.size(), 0, 0, null, source.cvRevision());
    }
    private Query query(int page, Integer requestedSize, String search) {
        int size = requestedSize == null ? defaultPageSize : requestedSize;
        String value = search == null ? "" : search.strip();
        if (page < 0 || size < 1 || size > maximumPageSize)
            throw new RecommendationException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Broj stranice ili broj stavki po stranici nije u dozvoljenom rasponu.");
        if (value.codePointCount(0, value.length()) > maximumSearch || value.codePoints().anyMatch(point ->
                Character.isISOControl(point) || point >= 0xD800 && point <= 0xDFFF))
            throw new RecommendationException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Tekst pretrage nije u dozvoljenom rasponu.");
        return new Query(page, size, value);
    }
    static List<Score> normalizedScores(List<InternshipInput> catalog, List<Score> scores) {
        Set<Long> required = new HashSet<>();
        for (var internship : catalog) required.add(internship.id());
        Set<Long> seen = new HashSet<>();
        List<Score> result = new ArrayList<>();
        if (scores == null || scores.size() != required.size()) throw invalidScores();
        for (var score : scores) {
            if (score == null || !required.contains(score.internshipId()) || !seen.add(score.internshipId())
                    || score.score() == null || score.score().compareTo(BigDecimal.ZERO) < 0 || score.score().compareTo(BigDecimal.ONE) > 0
                    || score.explanation() == null || score.explanation().isBlank()
                    || score.explanation().codePointCount(0, score.explanation().length()) > 600
                    || score.explanation().codePoints().anyMatch(point -> (Character.isISOControl(point) && point != '\n' && point != '\r' && point != '\t')
                            || point >= 0xD800 && point <= 0xDFFF)) throw invalidScores();
            result.add(new Score(score.internshipId(), score.score().setScale(5, RoundingMode.HALF_UP), score.explanation().strip()));
        }
        return List.copyOf(result);
    }
    private static RecommendationException invalidScores() {
        return new RecommendationException(HttpStatus.BAD_GATEWAY, "AI_INVALID_RESPONSE", "Servis za preporuke je vratio nepotpun ili neispravan rezultat. Pokušajte ponovo.");
    }
}
