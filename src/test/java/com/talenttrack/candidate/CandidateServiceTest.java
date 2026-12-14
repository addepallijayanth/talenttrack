package com.talenttrack.candidate;

import com.talenttrack.candidate.dto.CandidateRequest;
import com.talenttrack.candidate.dto.CandidateResponse;
import com.talenttrack.common.error.BadRequestException;
import com.talenttrack.common.error.ConflictException;
import com.talenttrack.common.error.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Fast unit tests for the business rules; the repository is mocked. */
class CandidateServiceTest {

    private CandidateRepository repository;
    private CandidateService service;

    @BeforeEach
    void setUp() {
        repository = mock(CandidateRepository.class);
        service = new CandidateService(repository);
        when(repository.saveAndFlush(any(Candidate.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void createNormalisesInputBeforeSaving() {
        CandidateRequest request = new CandidateRequest("  Asha ", " Rao", "  Asha.Rao@Example.COM ", " ", "Bengaluru",
                null, null, 5, null, Set.of(" Java ", "Spring   Boot", "java"), null);

        CandidateResponse response = service.create(request);

        assertThat(response.firstName()).isEqualTo("Asha");
        assertThat(response.lastName()).isEqualTo("Rao");
        assertThat(response.email()).isEqualTo("asha.rao@example.com");
        assertThat(response.phone()).isNull();
        assertThat(response.status()).isEqualTo(CandidateStatus.NEW);
        assertThat(response.skills()).containsExactly("java", "spring boot");
    }

    @Test
    void createRejectsDuplicateEmail() {
        when(repository.existsByEmail("asha.rao@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.create(request("ASHA.RAO@example.com", null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already exists");
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void createTurnsUniqueIndexViolationIntoConflict() {
        // Simulates two simultaneous creates with the same email: both pass the exists-check.
        when(repository.saveAndFlush(any(Candidate.class))).thenThrow(new DataIntegrityViolationException("uk"));

        assertThatThrownBy(() -> service.create(request("asha@example.com", null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void getUnknownIdIsNotFound() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(id))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining(id.toString());
    }

    @Test
    void updateRequiresVersion() {
        assertThatThrownBy(() -> service.update(UUID.randomUUID(), request("a@example.com", null)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("version");
    }

    @Test
    void updateWithStaleVersionIsConflict() {
        UUID id = UUID.randomUUID();
        Candidate existing = mock(Candidate.class);
        when(existing.getVersion()).thenReturn(3L);
        when(repository.findById(id)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.update(id, request("a@example.com", 2L)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("modified by someone else");
    }

    @Test
    void searchRejectsMinExperienceAboveMax() {
        CandidateSearchCriteria criteria = new CandidateSearchCriteria(null, null, null, null, 10, 2);

        assertThatThrownBy(() -> service.search(criteria, 0, 20, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("minExperience");
    }

    @Test
    void searchRejectsOversizedPage() {
        assertThatThrownBy(() -> service.search(CandidateSearchCriteria.none(), 0, 101, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("size");
    }

    @Test
    void parseSortSupportsMultipleFieldsAndAlwaysAddsIdTieBreaker() {
        Sort sort = CandidateService.parseSort("lastName,asc;yearsOfExperience,desc");

        assertThat(sort.toList()).extracting(Sort.Order::getProperty)
                .containsExactly("lastName", "yearsOfExperience", "id");
        assertThat(sort.getOrderFor("yearsOfExperience").getDirection()).isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void parseSortRejectsUnknownFieldAndDirection() {
        assertThatThrownBy(() -> CandidateService.parseSort("password,asc"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Cannot sort by 'password'");
        assertThatThrownBy(() -> CandidateService.parseSort("lastName,sideways"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void likePatternEscapesWildcards() {
        assertThat(CandidateSpecifications.containsPattern(" 50%_Off ")).isEqualTo("%50\\%\\_off%");
    }

    private static CandidateRequest request(String email, Long version) {
        return new CandidateRequest("Asha", "Rao", email, null, null, null, null, 5, null, Set.of(), version);
    }
}
