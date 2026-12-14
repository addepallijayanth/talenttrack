package com.talenttrack.candidate;

import com.talenttrack.candidate.dto.CandidateRequest;
import com.talenttrack.candidate.dto.CandidateResponse;
import com.talenttrack.candidate.dto.PageResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Set;

import static com.talenttrack.candidate.CandidateStatus.HIRED;
import static com.talenttrack.candidate.CandidateStatus.INTERVIEWING;
import static com.talenttrack.candidate.CandidateStatus.NEW;
import static com.talenttrack.candidate.CandidateStatus.SCREENING;
import static org.assertj.core.api.Assertions.assertThat;

/** Search and filter behaviour against a real database, so the generated SQL is exercised. */
@SpringBootTest
@ActiveProfiles("test")
class CandidateSearchIntegrationTest {

    @Autowired
    private CandidateService service;
    @Autowired
    private CandidateRepository repository;

    @BeforeEach
    void seed() {
        repository.deleteAll();
        add("Asha", "Rao", "Bengaluru", "Senior Java Developer", "Acme", 7, INTERVIEWING, "java", "spring boot", "kafka");
        add("Rahul", "Verma", "Hyderabad", "Backend Engineer", "Globex", 4, SCREENING, "java", "aws");
        add("Priya", "Nair", "Bengaluru", "Frontend Developer", "Initech", 3, NEW, "react", "javascript");
        add("Karan", "Mehta", "Pune", "DevOps Engineer", "Acme", 10, HIRED, "kubernetes", "aws");
        add("Meera", "Rao", "Chennai", "Data Engineer", "50%_Off Ltd", 2, NEW, "python");
    }

    @Test
    void noFiltersReturnsEveryone() {
        assertThat(search(CandidateSearchCriteria.none())).hasSize(5);
    }

    @Test
    void freeTextMatchesNameEmailTitleCompanyAndSkill() {
        assertThat(firstNames(query("rao"))).containsExactlyInAnyOrder("Asha", "Meera");      // last name
        assertThat(firstNames(query("asha rao"))).containsExactly("Asha");                     // full name
        assertThat(firstNames(query("RAHUL.VERMA@"))).containsExactly("Rahul");                // email, any case
        assertThat(firstNames(query("engineer"))).containsExactlyInAnyOrder("Rahul", "Karan", "Meera"); // title
        assertThat(firstNames(query("acme"))).containsExactlyInAnyOrder("Asha", "Karan");      // company
        assertThat(firstNames(query("kubernetes"))).containsExactly("Karan");                  // skill
    }

    @Test
    void wildcardCharactersInSearchAreMatchedLiterally() {
        assertThat(firstNames(query("50%_off"))).containsExactly("Meera");
        assertThat(firstNames(query("%"))).containsExactly("Meera");
    }

    @Test
    void skillsFilterRequiresAllSkillsAndIgnoresCase() {
        var criteria = new CandidateSearchCriteria(null, null, Set.of("Java", "AWS"), null, null, null);
        assertThat(firstNames(criteria)).containsExactly("Rahul");
    }

    @Test
    void statusFilterMatchesAnyOfTheGivenStatuses() {
        var criteria = new CandidateSearchCriteria(null, Set.of(NEW, HIRED), null, null, null, null);
        assertThat(firstNames(criteria)).containsExactlyInAnyOrder("Priya", "Karan", "Meera");
    }

    @Test
    void multipleCriteriaAreCombinedWithAnd() {
        var criteria = new CandidateSearchCriteria("developer", Set.of(INTERVIEWING, NEW), Set.of("java"),
                "bengal", 5, 8);
        assertThat(firstNames(criteria)).containsExactly("Asha");
    }

    @Test
    void experienceRangeIsInclusive() {
        var criteria = new CandidateSearchCriteria(null, null, null, null, 4, 7);
        assertThat(firstNames(criteria)).containsExactlyInAnyOrder("Asha", "Rahul");
    }

    @Test
    void candidateWithSeveralMatchingSkillsIsReturnedOnce() {
        // "a" matches several skills of the same candidate; EXISTS keeps the row count (and paging) right.
        PageResponse<CandidateResponse> page = service.search(query("a"), 0, 100, null);
        assertThat(page.totalElements()).isEqualTo(page.content().size());
        assertThat(page.content()).extracting(CandidateResponse::id).doesNotHaveDuplicates();
    }

    @Test
    void sortingAndPaging() {
        PageResponse<CandidateResponse> page = service.search(CandidateSearchCriteria.none(), 0, 2,
                "yearsOfExperience,desc");
        assertThat(page.content()).extracting(CandidateResponse::firstName).containsExactly("Karan", "Asha");
        assertThat(page.totalElements()).isEqualTo(5);
        assertThat(page.totalPages()).isEqualTo(3);
    }

    private static CandidateSearchCriteria query(String text) {
        return new CandidateSearchCriteria(text, null, null, null, null, null);
    }

    private List<CandidateResponse> search(CandidateSearchCriteria criteria) {
        return service.search(criteria, 0, 100, null).content();
    }

    private List<String> firstNames(CandidateSearchCriteria criteria) {
        return search(criteria).stream().map(CandidateResponse::firstName).toList();
    }

    private void add(String first, String last, String location, String title, String company, int years,
                     CandidateStatus status, String... skills) {
        String email = (first + "." + last + "@example.com").toLowerCase();
        service.create(new CandidateRequest(first, last, email, null, location, title, company, years, status,
                Set.of(skills), null));
    }
}
