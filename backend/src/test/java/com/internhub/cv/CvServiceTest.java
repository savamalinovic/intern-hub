package com.internhub.cv;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static com.internhub.cv.CvModels.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class CvServiceTest {
    private final CvRepository repository = mock(CvRepository.class);
    private final CvPhotoSanitizer photos = mock(CvPhotoSanitizer.class);
    private final CvService service = new CvService(repository, photos, 20, 20, 50, 20, 2097152, 2048, 4194304, 10, 50);
    @BeforeEach
    void prepare() { when(repository.studentForAccount(42, true)).thenReturn(Optional.of(8L)); }
    @Test
    void createsUnderStudentLockAndRejectsDuplicateCreationAsStale() {
        when(repository.insert(eq(8L), any())).thenReturn(9L);
        when(repository.read(8)).thenReturn(Optional.of(cv(1)));
        assertThat(service.save(42, request(0)).revision()).isEqualTo(1);
        verify(repository).replaceSections(eq(9L), any());
        when(repository.exists(8)).thenReturn(true);
        assertThatThrownBy(() -> service.save(42, request(0))).isInstanceOf(CvException.class).hasMessageContaining("izmijenjena");
    }
    @Test
    void staleUpdateDoesNotReplaceAnySections() {
        when(repository.update(eq(8L), any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.save(42, request(3))).isInstanceOf(CvException.class).hasMessageContaining("izmijenjena");
        verify(repository, never()).replaceSections(anyLong(), any());
    }
    @Test
    void companyReadsRequireExistingLinkedApplicationAndSavedCv() {
        when(repository.studentForApplication(42, 12)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.forApplication(42, 12)).isInstanceOf(CvException.class);
        verify(repository, never()).read(anyLong());
        when(repository.studentForApplication(42, 12)).thenReturn(Optional.of(8L));
        when(repository.read(8)).thenReturn(Optional.of(cv(0)));
        assertThatThrownBy(() -> service.forApplication(42, 12)).isInstanceOf(CvException.class);
        when(repository.read(8)).thenReturn(Optional.of(cv(2)));
        assertThat(service.forApplication(42, 12).revision()).isEqualTo(2);
    }
    @Test
    void photoAccessAndStaleWritesCannotBypassOwnershipOrRevision() {
        when(repository.studentForApplication(42, 12)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.photoForApplication(42, 12)).isInstanceOf(CvException.class);
        verify(repository, never()).photo(anyLong());
        when(repository.exists(8)).thenReturn(true);
        when(repository.setPhoto(8, 3, null)).thenReturn(false);
        assertThatThrownBy(() -> service.deletePhoto(42, 3)).isInstanceOf(CvException.class).hasMessageContaining("izmijenjena");
        when(repository.read(8)).thenReturn(Optional.of(cv(4)));
        assertThatThrownBy(() -> service.uploadPhoto(42, 3, null)).isInstanceOf(CvException.class).hasMessageContaining("izmijenjena");
        verifyNoInteractions(photos);
    }
    @Test
    void candidateListingChecksInternshipOwnershipAndBounds() {
        assertThatThrownBy(() -> service.candidates(42, 5, 0, 51)).isInstanceOf(CvException.class);
        when(repository.ownsInternship(42, 5)).thenReturn(false);
        assertThatThrownBy(() -> service.candidates(42, 5, 0, 10)).isInstanceOf(CvException.class);
        verify(repository, never()).candidates(anyLong(), anyInt(), anyInt());
        when(repository.ownsInternship(42, 5)).thenReturn(true);
        when(repository.candidateCount(5)).thenReturn(11L);
        when(repository.candidates(5, 0, 10)).thenReturn(List.of());
        assertThat(service.candidates(42, 5, 0, null).totalPages()).isEqualTo(2);
    }
    private Cv cv(int revision) { return new Cv(8, "123", "Ada", "Lovelace", "ada@example.com", "", "", "", revision, false, List.of(), List.of(), List.of(), List.of()); }
    private WriteRequest request(int revision) { return new WriteRequest("Ada", "Lovelace", "ada@example.com", "", "", "", revision, List.of(), List.of(), List.of(), List.of()); }
}
