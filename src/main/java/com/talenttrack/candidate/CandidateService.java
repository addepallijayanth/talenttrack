package com.talenttrack.candidate;

import com.talenttrack.candidate.dto.CandidateRequest;
import com.talenttrack.candidate.dto.CandidateResponse;
import com.talenttrack.candidate.dto.PageResponse;
import com.talenttrack.common.error.BadRequestException;
import com.talenttrack.common.error.ConflictException;
import com.talenttrack.common.error.NotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Business rules for candidates. Controllers stay thin; everything here is plain Java and unit-testable.
 *
 * <p>Logs ids only, never names, emails or phone numbers (candidate data is personal data).
 */
@Service
@Transactional(readOnly = true)
public class CandidateService {

    private static final Logger log = LoggerFactory.getLogger(CandidateService.class);

    /** API sort field to entity property. Only these can be sorted on; anything else is a 400, not a 500. */
    static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "createdAt", "createdAt",
            "updatedAt", "updatedAt",
            "firstName", "firstName",
            "lastName", "lastName",
            "yearsOfExperience", "yearsOfExperience",
            "status", "status");

    static final int MAX_PAGE_SIZE = 100;
    static final int MAX_QUERY_LENGTH = 100;

    private final CandidateRepository repository;

    public CandidateService(CandidateRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public CandidateResponse create(CandidateRequest request) {
        String email = CandidateMapper.normalizeEmail(request.email());
        if (repository.existsByEmail(email)) {
            throw duplicateEmail();
        }
        Candidate candidate = new Candidate(request.firstName(), request.lastName(), email);
        CandidateMapper.apply(request, candidate);
        Candidate saved = saveAndFlush(candidate);
        log.info("Created candidate id={}", saved.getId());
        return CandidateMapper.toResponse(saved);
    }

    public CandidateResponse get(UUID id) {
        return CandidateMapper.toResponse(find(id));
    }

    /**
     * Full update (PUT). The caller must send the {@code version} it last read; if someone else changed the
     * candidate in the meantime the versions differ and we answer 409 instead of overwriting their change.
     */
    @Transactional
    public CandidateResponse update(UUID id, CandidateRequest request) {
        if (request.version() == null) {
            throw new BadRequestException("version is required when updating a candidate");
        }
        Candidate candidate = find(id);
        if (!Objects.equals(candidate.getVersion(), request.version())) {
            throw new ConflictException("Candidate was modified by someone else (current version "
                    + candidate.getVersion() + "). Reload it and try again.");
        }
        String email = CandidateMapper.normalizeEmail(request.email());
        if (!email.equals(candidate.getEmail()) && repository.existsByEmailAndIdNot(email, id)) {
            throw duplicateEmail();
        }
        CandidateMapper.apply(request, candidate);
        candidate.touch();
        Candidate saved = saveAndFlush(candidate);
        log.info("Updated candidate id={} version={}", id, saved.getVersion());
        return CandidateMapper.toResponse(saved);
    }

    @Transactional
    public void delete(UUID id) {
        repository.delete(find(id));
        log.info("Deleted candidate id={}", id);
    }

    public PageResponse<CandidateResponse> search(CandidateSearchCriteria criteria, int page, int size, String sort) {
        if (page < 0) {
            throw new BadRequestException("page must be 0 or greater");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException("size must be between 1 and " + MAX_PAGE_SIZE);
        }
        validate(criteria);
        PageRequest pageRequest = PageRequest.of(page, size, parseSort(sort));
        Page<Candidate> result = repository.findAll(CandidateSpecifications.matching(normalize(criteria)), pageRequest);
        return PageResponse.from(result, CandidateMapper::toResponse);
    }

    private Candidate find(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new NotFoundException("Candidate " + id + " was not found"));
    }

    /** Flushes inside the transaction so constraint violations surface here and the returned version is current. */
    private Candidate saveAndFlush(Candidate candidate) {
        try {
            return repository.saveAndFlush(candidate);
        } catch (DataIntegrityViolationException e) {
            // Two requests with the same email can both pass the exists-check; the unique index is the real guard.
            throw duplicateEmail();
        }
    }

    private static ConflictException duplicateEmail() {
        return new ConflictException("A candidate with this email already exists");
    }

    private static void validate(CandidateSearchCriteria c) {
        if (c.query() != null && c.query().length() > MAX_QUERY_LENGTH) {
            throw new BadRequestException("q must be at most " + MAX_QUERY_LENGTH + " characters");
        }
        if ((c.minExperience() != null && c.minExperience() < 0) || (c.maxExperience() != null && c.maxExperience() < 0)) {
            throw new BadRequestException("Experience filters must be 0 or greater");
        }
        if (c.minExperience() != null && c.maxExperience() != null && c.minExperience() > c.maxExperience()) {
            throw new BadRequestException("minExperience must not be greater than maxExperience");
        }
    }

    private static CandidateSearchCriteria normalize(CandidateSearchCriteria c) {
        return new CandidateSearchCriteria(c.query(), c.statuses(), CandidateMapper.normalizeSkills(c.skills()),
                c.location(), c.minExperience(), c.maxExperience());
    }

    /**
     * Parses {@code "lastName,asc;createdAt,desc"}-style input. A stable tie-breaker on id is always appended,
     * so paging never shows the same candidate twice or skips one.
     */
    static Sort parseSort(String sort) {
        List<Sort.Order> orders = new ArrayList<>();
        if (sort != null && !sort.isBlank()) {
            for (String part : sort.split(";")) {
                String[] tokens = part.trim().split(",");
                String property = SORTABLE_FIELDS.get(tokens[0].trim());
                if (property == null) {
                    throw new BadRequestException("Cannot sort by '" + tokens[0].trim() + "'. Allowed: "
                            + SORTABLE_FIELDS.keySet().stream().sorted().collect(Collectors.joining(", ")));
                }
                Sort.Direction direction = Sort.Direction.ASC;
                if (tokens.length > 1) {
                    direction = switch (tokens[1].trim().toLowerCase(Locale.ROOT)) {
                        case "asc" -> Sort.Direction.ASC;
                        case "desc" -> Sort.Direction.DESC;
                        default -> throw new BadRequestException("Sort direction must be 'asc' or 'desc'");
                    };
                }
                orders.add(new Sort.Order(direction, property));
            }
        }
        orders.add(Sort.Order.asc("id"));
        return Sort.by(orders);
    }
}
