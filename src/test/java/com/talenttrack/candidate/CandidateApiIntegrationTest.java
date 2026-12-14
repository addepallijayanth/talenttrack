package com.talenttrack.candidate;

import com.jayway.jsonpath.JsonPath;
import com.talenttrack.common.logging.RequestLoggingFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end tests through the real HTTP layer, security, validation, service and database (in-memory H2,
 * same Flyway migrations as production).
 */
@SpringBootTest
@ActiveProfiles("test")
class CandidateApiIntegrationTest {

    private static final String API = "/api/v1/candidates";
    private static final RequestPostProcessor RECRUITER = httpBasic("recruiter", "recruiter-test");
    private static final RequestPostProcessor VIEWER = httpBasic("viewer", "viewer-test");

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private RequestLoggingFilter requestLoggingFilter;
    @Autowired
    private CandidateRepository repository;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(requestLoggingFilter)
                .apply(springSecurity())
                .build();
        repository.deleteAll();
    }

    // ---------- CRUD ----------

    @Test
    void fullLifecycleCreateReadUpdateDelete() throws Exception {
        String body = create(candidateJson("Asha", "asha.rao@example.com", "[\"Java\", \"Spring Boot\"]"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString(API + "/")))
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.email").value("asha.rao@example.com"))
                .andExpect(jsonPath("$.status").value("NEW"))
                .andExpect(jsonPath("$.skills[0]").value("java"))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.id");

        mvc.perform(get(API + "/" + id).with(VIEWER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Asha"));

        mvc.perform(put(API + "/" + id).with(RECRUITER).contentType(MediaType.APPLICATION_JSON)
                        .content(candidateJson("Asha", "asha.rao@example.com", "[\"kotlin\"]")
                                .replace("\"status\": \"NEW\"", "\"status\": \"INTERVIEWING\"")
                                .replace("}", ", \"version\": 0}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INTERVIEWING"))
                .andExpect(jsonPath("$.skills", hasSize(1)))
                .andExpect(jsonPath("$.skills[0]").value("kotlin"))
                .andExpect(jsonPath("$.version").value(1));

        mvc.perform(delete(API + "/" + id).with(RECRUITER))
                .andExpect(status().isNoContent());

        mvc.perform(get(API + "/" + id).with(RECRUITER))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Not found"));
    }

    @Test
    void dataIsPersisted() throws Exception {
        create(candidateJson("Asha", "asha.rao@example.com", "[]")).andExpect(status().isCreated());

        assertThatRepositoryHas(1);
    }

    @Test
    void updateWithStaleVersionIsRejected() throws Exception {
        String id = createAndGetId("Asha", "asha.rao@example.com");
        String update = candidateJson("Asha", "asha.rao@example.com", "[]").replace("}", ", \"version\": 0}");

        mvc.perform(put(API + "/" + id).with(RECRUITER).contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isOk());
        // Second writer still holds version 0.
        mvc.perform(put(API + "/" + id).with(RECRUITER).contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("modified by someone else")));
    }

    // ---------- Validation and errors ----------

    @Test
    void invalidBodyListsEveryFieldError() throws Exception {
        String invalid = """
                {"firstName": "", "lastName": "Rao", "email": "not-an-email", "yearsOfExperience": 99}
                """;
        create(invalid)
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", startsWith("application/problem+json")))
                .andExpect(jsonPath("$.title").value("Validation failed"))
                .andExpect(jsonPath("$.instance").value(API))
                .andExpect(jsonPath("$.errors", hasSize(3)))
                .andExpect(jsonPath("$.errors[0].field").value("email"))
                .andExpect(jsonPath("$.errors[1].field").value("firstName"))
                .andExpect(jsonPath("$.errors[2].field").value("yearsOfExperience"));
    }

    @Test
    void duplicateEmailIsConflictEvenWithDifferentCase() throws Exception {
        createAndGetId("Asha", "asha.rao@example.com");

        create(candidateJson("Other", "ASHA.RAO@example.com", "[]"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("A candidate with this email already exists"));
    }

    @Test
    void malformedJsonIsBadRequest() throws Exception {
        create("{\"firstName\": ").andExpect(status().isBadRequest());
    }

    @Test
    void invalidIdOrFilterValueIsBadRequest() throws Exception {
        mvc.perform(get(API + "/not-a-uuid").with(RECRUITER)).andExpect(status().isBadRequest());
        mvc.perform(get(API).param("status", "SLEEPING").with(RECRUITER)).andExpect(status().isBadRequest());
        mvc.perform(get(API).param("sort", "password,asc").with(RECRUITER))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("Cannot sort by 'password'")));
    }

    // ---------- Security ----------

    @Test
    void requestsWithoutCredentialsAreUnauthorized() throws Exception {
        mvc.perform(get(API))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("WWW-Authenticate"))
                .andExpect(jsonPath("$.status").value(401));
        mvc.perform(get(API).with(httpBasic("recruiter", "wrong-password")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void viewerCanReadButNotWrite() throws Exception {
        mvc.perform(get(API).with(VIEWER)).andExpect(status().isOk());
        mvc.perform(post(API).with(VIEWER).contentType(MediaType.APPLICATION_JSON)
                        .content(candidateJson("Asha", "asha@example.com", "[]")))
                .andExpect(status().isForbidden());
        assertThatRepositoryHas(0);
    }

    @Test
    void meEndpointReportsOnlyRoles() throws Exception {
        mvc.perform(get("/api/v1/me").with(VIEWER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("viewer"))
                .andExpect(jsonPath("$.roles", hasSize(1)))
                .andExpect(jsonPath("$.roles[0]").value("VIEWER"));
    }

    @Test
    void everyResponseCarriesRequestId() throws Exception {
        mvc.perform(get(API).with(VIEWER).header("X-Request-Id", "trace-123"))
                .andExpect(header().string("X-Request-Id", "trace-123"));
        // Unsafe ids (log injection attempts) are replaced with a generated one.
        mvc.perform(get(API).with(VIEWER).header("X-Request-Id", "bad\nid"))
                .andExpect(header().string("X-Request-Id", org.hamcrest.Matchers.not("bad\nid")));
    }

    // ---------- Search, filter, paging ----------

    @Test
    void searchFiltersAndPagesThroughHttp() throws Exception {
        createAndGetId("Asha", "asha@example.com");
        createAndGetId("Rahul", "rahul@example.com");
        createAndGetId("Priya", "priya@example.com");

        mvc.perform(get(API).with(VIEWER).param("q", "rahul"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].firstName").value("Rahul"));

        mvc.perform(get(API).with(VIEWER).param("size", "2").param("page", "1").param("sort", "firstName,asc"))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].firstName").value("Rahul"));
    }

    private ResultActions create(String json) throws Exception {
        return mvc.perform(post(API).with(RECRUITER).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String createAndGetId(String firstName, String email) throws Exception {
        String body = create(candidateJson(firstName, email, "[\"java\"]"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private void assertThatRepositoryHas(long count) {
        org.assertj.core.api.Assertions.assertThat(repository.count()).isEqualTo(count);
    }

    private static String candidateJson(String firstName, String email, String skillsJson) {
        return """
                {"firstName": "%s", "lastName": "Rao", "email": "%s", "location": "Bengaluru",
                 "yearsOfExperience": 5, "status": "NEW", "skills": %s}
                """.formatted(firstName, email, skillsJson).strip();
    }
}
