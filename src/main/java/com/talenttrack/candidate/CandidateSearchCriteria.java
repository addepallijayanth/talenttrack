package com.talenttrack.candidate;

import java.util.Set;

/**
 * Search and filter options. Every field is optional; all given filters must match (AND).
 *
 * @param query             free text matched against name, email, title, company and skills
 * @param statuses          candidate must have one of these statuses
 * @param skills            candidate must have <em>all</em> of these skills
 * @param location          case-insensitive partial match on location
 * @param minExperience     minimum years of experience (inclusive)
 * @param maxExperience     maximum years of experience (inclusive)
 */
public record CandidateSearchCriteria(
        String query,
        Set<CandidateStatus> statuses,
        Set<String> skills,
        String location,
        Integer minExperience,
        Integer maxExperience
) {

    public CandidateSearchCriteria {
        statuses = statuses == null ? Set.of() : Set.copyOf(statuses);
        skills = skills == null ? Set.of() : Set.copyOf(skills);
    }

    public static CandidateSearchCriteria none() {
        return new CandidateSearchCriteria(null, null, null, null, null, null);
    }
}
