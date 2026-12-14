package com.talenttrack.candidate.dto;

import com.talenttrack.candidate.CandidateStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Set;

/**
 * Body of POST (create) and PUT (full update). Values are trimmed and normalised by the service,
 * e.g. the email and skills are lower-cased.
 */
public record CandidateRequest(
        @NotBlank @Size(max = 100)
        @Schema(example = "Asha")
        String firstName,

        @NotBlank @Size(max = 100)
        @Schema(example = "Rao")
        String lastName,

        @NotBlank @Email @Size(max = 254)
        @Schema(example = "asha.rao@example.com")
        String email,

        @Pattern(regexp = "^\\+?[0-9 ()-]{7,20}$", message = "must be a valid phone number")
        @Schema(example = "+91 98450 12345")
        String phone,

        @Size(max = 100)
        @Schema(example = "Bengaluru")
        String location,

        @Size(max = 150)
        @Schema(example = "Senior Java Developer")
        String currentTitle,

        @Size(max = 150)
        @Schema(example = "Acme Corp")
        String currentCompany,

        @NotNull @Min(0) @Max(60)
        @Schema(example = "6")
        Integer yearsOfExperience,

        @Schema(description = "Defaults to NEW when omitted on create")
        CandidateStatus status,

        @Size(max = 30, message = "must have at most 30 skills")
        @Schema(example = "[\"java\", \"spring boot\", \"postgresql\"]")
        Set<@NotBlank @Size(max = 50) String> skills,

        @Schema(description = "Required for PUT: the version you last read. Ignored on POST.", example = "0")
        Long version
) {
}
