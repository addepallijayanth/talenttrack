package com.talenttrack.candidate.dto;

import com.talenttrack.candidate.CandidateStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the API returns for a candidate. Kept separate from the JPA entity so the API and the schema can evolve independently. */
public record CandidateResponse(
        UUID id,
        String firstName,
        String lastName,
        String email,
        String phone,
        String location,
        String currentTitle,
        String currentCompany,
        int yearsOfExperience,
        CandidateStatus status,
        List<String> skills,
        Instant createdAt,
        Instant updatedAt,
        long version
) {
}
