package com.talenttrack.candidate;

import com.talenttrack.candidate.dto.CandidateRequest;
import com.talenttrack.candidate.dto.CandidateResponse;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Converts between the API records and the entity, and normalises input (trim, lower-case, blank to null). */
final class CandidateMapper {

    private CandidateMapper() {
    }

    static CandidateResponse toResponse(Candidate c) {
        return new CandidateResponse(
                c.getId(),
                c.getFirstName(),
                c.getLastName(),
                c.getEmail(),
                c.getPhone(),
                c.getLocation(),
                c.getCurrentTitle(),
                c.getCurrentCompany(),
                c.getYearsOfExperience(),
                c.getStatus(),
                c.getSkills().stream().sorted().toList(),
                c.getCreatedAt(),
                c.getUpdatedAt(),
                c.getVersion() == null ? 0 : c.getVersion());
    }

    /** Copies every field of the request onto the entity (PUT replaces the whole resource). */
    static void apply(CandidateRequest request, Candidate c) {
        c.setFirstName(request.firstName().trim());
        c.setLastName(request.lastName().trim());
        c.setEmail(normalizeEmail(request.email()));
        c.setPhone(blankToNull(request.phone()));
        c.setLocation(blankToNull(request.location()));
        c.setCurrentTitle(blankToNull(request.currentTitle()));
        c.setCurrentCompany(blankToNull(request.currentCompany()));
        c.setYearsOfExperience(request.yearsOfExperience());
        c.setStatus(request.status() == null ? CandidateStatus.NEW : request.status());
        c.replaceSkills(normalizeSkills(request.skills()));
    }

    static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    static Set<String> normalizeSkills(Set<String> skills) {
        Set<String> result = new LinkedHashSet<>();
        if (skills != null) {
            for (String skill : skills) {
                if (skill != null && !skill.isBlank()) {
                    result.add(normalizeSkill(skill));
                }
            }
        }
        return result;
    }

    static String normalizeSkill(String skill) {
        return skill.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
