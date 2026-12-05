package com.internhub.internships;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static com.internhub.internships.InternshipModels.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InternshipServiceTest {
    private InternshipRepository repository;
    private InternshipService service;
    private final LocalDate start = LocalDate.of(2026, 11, 1);
    private final LocalDate end = LocalDate.of(2027, 1, 31);

    @BeforeEach
    void prepare() {
        repository = mock(InternshipRepository.class);
        // UTC is still November 18; Sarajevo has already crossed into November 19.
        Clock clock = Clock.fixed(Instant.parse("2026-11-18T23:30:00Z"), ZoneId.of("Europe/Sarajevo"));
        service = new InternshipService(repository, clock, 10, 50, 20, 50);
    }

    @Test
    void accountProfileOwnsTheCreatedInternshipAndTechnologiesAreNormalized() {
        when(repository.companyForAccount(42)).thenReturn(Optional.of(7L));
        when(repository.insert(eq(7L), any())).thenReturn(20L);
        when(repository.own(7, 20)).thenReturn(Optional.of(internship()));
        service.create(42, request(" Title ", " Description ", List.of(" Java ", "Java", "java"), null));
        var valid = new WriteRequest("Title", "Description", "", start, end, Status.DRAFT, List.of("Java", "java"), null);
        verify(repository).insert(7, valid);
        verify(repository).replaceTechnologies(20, List.of("Java", "java"));
    }

    @Test
    void optimisticConflictDoesNotReplaceTechnologies() {
        when(repository.companyForAccount(42)).thenReturn(Optional.of(7L));
        when(repository.lockOwn(7, 20)).thenReturn(true);
        when(repository.update(eq(7L), eq(20L), any())).thenReturn(false);
        assertStatus(() -> service.update(42, 20, request("Title", "Description", List.of("Java"), 1)), 409);
        verify(repository, never()).replaceTechnologies(anyLong(), anyList());
    }

    @Test
    void anotherCompanyCannotUpdateOrDeleteAnInternship() {
        when(repository.companyForAccount(42)).thenReturn(Optional.of(7L));
        when(repository.lockOwn(7, 20)).thenReturn(false);
        assertStatus(() -> service.update(42, 20, request("Title", "Description", List.of("Java"), 1)), 404);
        assertStatus(() -> service.delete(42, 20), 404);
        verify(repository, never()).update(anyLong(), anyLong(), any());
        verify(repository, never()).hasHistory(anyLong());
        verify(repository, never()).delete(anyLong(), anyLong());
    }

    @Test
    void retainedHistoryPreventsDeletion() {
        when(repository.companyForAccount(42)).thenReturn(Optional.of(7L));
        when(repository.lockOwn(7, 20)).thenReturn(true);
        when(repository.hasHistory(20)).thenReturn(true);
        assertThatThrownBy(() -> service.delete(42, 20)).isInstanceOf(InternshipException.class)
                .hasMessageContaining("zatvoriti ili arhivirati");
        verify(repository, never()).delete(anyLong(), anyLong());
    }

    @Test
    void missingCompanyProfileAndMissingOwnedInternshipReturn404() {
        when(repository.companyForAccount(42)).thenReturn(Optional.empty());
        assertStatus(() -> service.own(42, 20), 404);
        when(repository.companyForAccount(42)).thenReturn(Optional.of(7L));
        assertStatus(() -> service.own(42, 20), 404);
    }

    @Test
    void publicDetailAndFeedUseTheSameBusinessDateAndFeedBound() {
        when(repository.published(20, LocalDate.of(2026, 11, 19))).thenReturn(Optional.of(internship()));
        assertThat(service.published(20)).isEqualTo(internship());
        service.feed();
        verify(repository).feed(LocalDate.of(2026, 11, 19), 50);
        assertStatus(() -> service.published(21), 404);
    }

    @Test
    void pagesHaveBoundedInputsAndCorrectMetadata() {
        assertStatus(() -> service.companyList(42, -1, 10), 400);
        assertStatus(() -> service.facultyList(0, 0), 400);
        assertStatus(() -> service.facultyList(0, 51), 400);
        verifyNoInteractions(repository);
        when(repository.count()).thenReturn(21L);
        when(repository.facultyList(1, 10)).thenReturn(List.of(internship()));
        assertThat(service.facultyList(1, null)).isEqualTo(new Page(List.of(internship()), 1, 10, 21, 3));
        when(repository.count()).thenReturn(0L);
        assertThat(service.facultyList(5, 50).totalPages()).isZero();
    }

    @Test
    void invalidInputIsRejectedBeforeAccessingTheDatabase() {
        assertStatus(() -> service.create(42, null), 400);
        for (var invalid : List.of(
                request(" ", "description", List.of("Java"), null),
                request("x".repeat(201), "description", List.of("Java"), null),
                request("title", "x".repeat(10001), List.of("Java"), null),
                request("title", "description", List.of(), null),
                request("title", "description", List.of("x".repeat(101)), null),
                request("title", "description", java.util.Collections.nCopies(21, "Java"), null)))
            assertStatus(() -> service.create(42, invalid), 400);
        assertStatus(() -> service.create(42, new WriteRequest("title", "desc", "", end, start, Status.DRAFT, List.of("Java"), null)), 400);
        assertStatus(() -> service.update(42, 20, request("title", "description", List.of("Java"), null)), 400);
        verifyNoInteractions(repository);
    }

    @Test
    void xmlControlsAndMalformedUnicodeAreRejectedButSupplementaryUnicodeIsPreserved() {
        for (String bad : List.of("bad\u0000", "bad\u0001", "bad\uD800", "bad\uDC00", "bad\uFFFE", "bad\uFFFF")) {
            assertStatus(() -> InternshipValidation.validate(request(bad, "desc", List.of("Java"), null), false, 20), 400);
            assertStatus(() -> InternshipValidation.validate(request("title", bad, List.of("Java"), null), false, 20), 400);
            assertStatus(() -> InternshipValidation.validate(request("title", "desc", List.of(bad), null), false, 20), 400);
        }
        var valid = InternshipValidation.validate(request("😀".repeat(200), "line\n\ttext 😀", List.of("C++"), null), false, 20);
        assertThat(valid.title().codePointCount(0, valid.title().length())).isEqualTo(200);
    }

    @Test
    void pastDatesMayBeStoredAndAllStatusesAreAccepted() {
        for (Status status : Status.values()) {
            var valid = new WriteRequest("title", "desc", null, LocalDate.of(2020, 1, 1), LocalDate.of(2020, 1, 2), status, List.of("Java"), null);
            assertThat(InternshipValidation.validate(valid, false, 20).status()).isEqualTo(status);
        }
    }

    private WriteRequest request(String title, String description, List<String> technologies, Integer revision) {
        return new WriteRequest(title, description, null, start, end, Status.DRAFT, technologies, revision);
    }
    private Internship internship() {
        return new Internship(20, 7, "Company", "Title", "Description", "", start, end,
                Status.DRAFT, 1, Instant.parse("2026-11-18T12:00:00Z"), List.of("Java"));
    }
    private void assertStatus(Runnable action, int status) {
        assertThatThrownBy(action::run).isInstanceOf(InternshipException.class)
                .extracting(error -> ((InternshipException) error).status().value()).isEqualTo(status);
    }
}
