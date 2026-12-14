package com.talenttrack.candidate;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * Turns {@link CandidateSearchCriteria} into a single JPA query.
 *
 * <p>Built with the Criteria API, so user input is always passed as a bind parameter (no SQL injection).
 * Skill filters use {@code EXISTS} sub-queries rather than joins, so a candidate is never returned twice
 * and the page count stays correct.
 */
final class CandidateSpecifications {

    private static final char LIKE_ESCAPE = '\\';

    private CandidateSpecifications() {
    }

    static Specification<Candidate> matching(CandidateSearchCriteria criteria) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (hasText(criteria.query())) {
                String pattern = containsPattern(criteria.query());
                Expression<String> fullName = cb.concat(cb.concat(cb.lower(root.get("firstName")), " "),
                        cb.lower(root.get("lastName")));
                predicates.add(cb.or(
                        cb.like(fullName, pattern, LIKE_ESCAPE),
                        cb.like(cb.lower(root.get("email")), pattern, LIKE_ESCAPE),
                        cb.like(cb.lower(root.get("currentTitle")), pattern, LIKE_ESCAPE),
                        cb.like(cb.lower(root.get("currentCompany")), pattern, LIKE_ESCAPE),
                        skillExists(root, query, cb, skill -> cb.like(skill, pattern, LIKE_ESCAPE))));
            }

            if (!criteria.statuses().isEmpty()) {
                predicates.add(root.get("status").in(criteria.statuses()));
            }

            // "All of these skills": one EXISTS per skill.
            for (String wanted : criteria.skills()) {
                predicates.add(skillExists(root, query, cb, skill -> cb.equal(skill, wanted)));
            }

            if (hasText(criteria.location())) {
                predicates.add(cb.like(cb.lower(root.get("location")), containsPattern(criteria.location()), LIKE_ESCAPE));
            }

            if (criteria.minExperience() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("yearsOfExperience"), criteria.minExperience()));
            }
            if (criteria.maxExperience() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("yearsOfExperience"), criteria.maxExperience()));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static Predicate skillExists(Root<Candidate> root, CriteriaQuery<?> query, CriteriaBuilder cb,
                                         Function<Expression<String>, Predicate> condition) {
        Subquery<Integer> subquery = query.subquery(Integer.class);
        Root<Candidate> correlated = subquery.correlate(root);
        Join<Candidate, String> skill = correlated.join("skills");
        subquery.select(cb.literal(1)).where(condition.apply(skill));
        return cb.exists(subquery);
    }

    /** {@code "50%_off"} becomes {@code "%50\%\_off%"}: wildcards typed by the user are matched literally. */
    static String containsPattern(String text) {
        String escaped = text.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
