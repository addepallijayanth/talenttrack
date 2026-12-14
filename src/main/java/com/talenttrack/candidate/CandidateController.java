package com.talenttrack.candidate;

import com.talenttrack.candidate.dto.CandidateRequest;
import com.talenttrack.candidate.dto.CandidateResponse;
import com.talenttrack.candidate.dto.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** REST API for candidates. Versioned under /api/v1 so breaking changes can ship as /api/v2 later. */
@RestController
@RequestMapping("/api/v1/candidates")
@Tag(name = "Candidates")
@SecurityRequirement(name = "basicAuth")
public class CandidateController {

    private final CandidateService service;

    public CandidateController(CandidateService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Create a candidate")
    public ResponseEntity<CandidateResponse> create(@Valid @RequestBody CandidateRequest request) {
        CandidateResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one candidate")
    public CandidateResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a candidate (full replace)",
            description = "Send the version you last read. If the candidate changed since then you get 409 Conflict.")
    public CandidateResponse update(@PathVariable UUID id, @Valid @RequestBody CandidateRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a candidate")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    @Operation(summary = "Search and filter candidates",
            description = "All filters are optional and combined with AND. Results are paged.")
    public PageResponse<CandidateResponse> search(
            @Parameter(description = "Free text: name, email, title, company or skill")
            @RequestParam(name = "q", required = false) String query,
            @Parameter(description = "One or more statuses, e.g. status=NEW,SCREENING")
            @RequestParam(name = "status", required = false) List<CandidateStatus> statuses,
            @Parameter(description = "Candidate must have ALL of these skills, e.g. skills=java,spring boot")
            @RequestParam(name = "skills", required = false) List<String> skills,
            @Parameter(description = "Partial match on location")
            @RequestParam(required = false) String location,
            @RequestParam(required = false) Integer minExperience,
            @RequestParam(required = false) Integer maxExperience,
            @Parameter(description = "Zero-based page number")
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size, 1 to 100")
            @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "field,direction pairs separated by ';', e.g. lastName,asc;createdAt,desc")
            @RequestParam(defaultValue = "createdAt,desc") String sort) {

        CandidateSearchCriteria criteria = new CandidateSearchCriteria(query,
                statuses == null ? null : new HashSet<>(statuses),
                skills == null ? null : new HashSet<>(skills),
                location, minExperience, maxExperience);
        return service.search(criteria, page, size, sort);
    }
}
