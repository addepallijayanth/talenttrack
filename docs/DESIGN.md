# TalentTrack: technical design

## 1. Goal and scope

A service where recruiters manage candidate records: create, view, update, delete, search, and filter by
several criteria at once. The data must persist, invalid input must get clear errors, and the code must be
tested.

I aimed for **a small codebase that is easy to understand and follows production practice**: one deployable
service, a clear layering, a real schema-migration story, and security, logging and error handling built in
from the start rather than added later.

## 2. Architecture

```
 Browser page / Swagger UI / curl
              │  HTTP(S) + JSON (REST, /api/v1)
              ▼
 ┌──────────────────────────────────────────────────────────┐
 │ RequestLoggingFilter   request id, access log            │
 │ Spring Security        Basic auth, role checks           │
 │ CandidateController    HTTP only: routes, status codes   │
 │ GlobalExceptionHandler every error → problem JSON        │
 │ CandidateService       rules, transactions, validation   │
 │ CandidateSpecifications search/filter → one SQL query    │
 │ CandidateRepository    Spring Data JPA (Hibernate)       │
 └──────────────────────────────────────────────────────────┘
              │ JDBC
              ▼
 H2 (default, file) or PostgreSQL. Schema owned by Flyway.
```

* **Layered, package-by-feature.** Everything about candidates lives in `candidate/`; shared concerns are in
  `common/` and `config/`. Adding a feature like "interviews" means adding a sibling package without
  touching existing code.
* **Thin controller, plain service.** The controller only maps HTTP to service calls. Business rules (email
  uniqueness, version check, sort whitelist, search limits) live in the service, which is unit-tested
  without Spring.
* **DTOs are separate from the entity.** `CandidateRequest` and `CandidateResponse` are Java records, so the
  API contract does not change when the table changes, and internal fields can't leak.

## 3. Data model

```
candidate                                   candidate_skill
───────────────────────────────             ─────────────────────────
id                  UUID  PK                candidate_id  UUID  FK ─┐ PK
first_name          VARCHAR(100) NN         skill         VARCHAR(50) ┘ PK
last_name           VARCHAR(100) NN         (index on skill)
email               VARCHAR(254) NN UNIQUE
phone, location, current_title, current_company   (optional)
years_of_experience INT NN CHECK 0..60
status              VARCHAR(20) NN  NEW|SCREENING|INTERVIEWING|OFFERED|HIRED|REJECTED
created_at, updated_at  TIMESTAMPTZ NN
version             BIGINT NN   (optimistic locking)
```

| Decision | Why |
|---|---|
| **UUID primary key** | Ids can't be guessed or enumerated through the API, and can be generated anywhere (useful once there are several services or databases). |
| **Skills in their own table** | "Has skill X" becomes an indexed equality lookup. A comma-separated column would need a slow text search and couldn't be indexed properly. |
| **Email stored lower-case + UNIQUE** | Case-insensitive uniqueness enforced by the database itself, which also catches two simultaneous creates. |
| **Status as a string, not ordinal** | Adding or reordering statuses later can't corrupt existing data. |
| **`version` column** | Optimistic locking: see §5. |
| **Flyway migrations, Hibernate `ddl-auto=validate`** | The schema is versioned SQL that is reviewed and repeatable across environments. Hibernate only checks the entities match and never changes the schema itself. |
| **Indexes** on status, location, experience, created_at, name, skill | Match the filters and the default sort. |

## 4. API design

* **REST resources, versioned path** `/api/v1/candidates`, so a breaking change can ship as `/v2` alongside.
* **Correct status codes:** `201 + Location` on create, `204` on delete, `404` unknown id, `409` duplicate
  email or stale version, `400` invalid input, `401` / `403` for auth.
* **One search endpoint** (`GET /candidates`) where every filter is an optional query parameter combined with
  AND. Simpler for clients than separate "search" and "filter" endpoints, and any combination works.
* **Paging is mandatory and capped** (max 100 per page), so no request can pull the whole table. The response
  is our own `PageResponse` record (a stable contract), not Spring's internal `Page` JSON.
* **Sort whitelist.** Only listed fields can be sorted. An unknown field is a clear `400`, not a `500`, and
  internal properties can't be probed. A tie-breaker on `id` is always added, so paging is stable (no
  duplicates or gaps between pages).
* **PUT is a full replace and must include `version`** (see §5).
* **OpenAPI** is generated from the code (`/v3/api-docs`, Swagger UI), so docs can't drift from behaviour.

## 5. Correctness under concurrency

Two recruiters open the same candidate. A saves, then B saves; without protection, B silently overwrites A.

* Every response contains `version`. `PUT` must send back the version the client read.
* The service compares versions and returns **409 Conflict** if they differ.
* JPA's `@Version` also guards the tiny window between that check and the write. A race there also becomes
  a 409.

Duplicate emails are handled the same way: a friendly pre-check gives a clear message, and the database unique
constraint is the real guarantee if two requests race.

## 6. Search implementation

`CandidateSpecifications` builds **one** SQL query from the criteria with the JPA Criteria API:

* Free text `q`: case-insensitive `LIKE` over full name, email, title, company, **or** any skill.
* `status`: `IN (…)`; `skills`: one `EXISTS` sub-query per skill (must have **all**); location: partial match;
  experience: inclusive range.
* **`EXISTS` rather than `JOIN`** for skills, so a candidate with several matching skills is not returned
  several times and the total count stays right. This is covered by a test.
* **No SQL injection:** user input is only ever passed as bind parameters. `%` and `_` typed by the user are
  escaped, so they match literally instead of acting as wildcards (tested).
* **No N+1 queries:** skills for a whole page are loaded in batches (`default_batch_fetch_size`), not one
  query per candidate.

## 7. Errors and validation

* **Bean Validation** on the request record (required fields, lengths, email format, phone pattern, 0-60
  years, at most 30 skills). The response lists **every** invalid field, not just the first.
* **Business checks** in the service (min ≤ max experience, page size, sort field, version present).
* **One `@RestControllerAdvice`** turns everything into RFC 9457 `application/problem+json`. Framework errors
  (malformed JSON, bad UUID, unknown enum value) become `400`s. Unexpected errors become a generic `500`
  without stack traces or internals; the details go to the log under the request id.
* Input is **normalised** (trim, lower-case email and skills, collapse spaces, blank → null), so
  "Java " and "java" are the same skill.

## 8. Security

* **Authentication:** HTTP Basic over in-memory users, with **bcrypt**-hashed passwords. Passwords come from
  environment variables (dev defaults only for local use).
* **Authorisation by role:** `VIEWER` can read and search; `RECRUITER` can also write. Enforced centrally in
  `SecurityConfig`, and everything not listed is denied (`denyAll`).
* **Stateless:** no session, no cookie. So CSRF protection is not needed and is disabled on purpose.
* **Safe outputs:** no stack traces in responses. The web page writes data with `textContent` only (no XSS).
  Spring Security's default security headers are on.
* **Personal data:** candidate records are PII. Logs contain ids only, never names, emails, phone numbers or
  search terms (the access log writes the path without the query string). Incoming `X-Request-Id` values are
  checked against a safe pattern, which prevents log injection.
* **What I'd change for production:** replace Basic auth with OAuth2/OIDC (JWT from an identity provider such
  as Keycloak, Okta or Entra ID), add HTTPS termination, rate limiting, and an audit trail of who changed what.

## 9. Logging and observability

* Every request gets an id (taken from `X-Request-Id` or generated). It is in **every log line** of that
  request (via MDC) and returned in the response header, so a user-reported error can be traced in seconds.
* One access-log line per API call: method, path, status, duration.
* Service logs record domain events (created, updated, deleted + id).
* `/actuator/health` (with liveness and readiness groups) for load balancers and Kubernetes probes.

## 10. Testing strategy

| Layer | Test class | What it proves |
|---|---|---|
| Unit (fast, no Spring) | `CandidateServiceTest` | normalisation, duplicate email (incl. race), not found, version conflict, search limits, sort parsing, LIKE escaping |
| Integration (real DB) | `CandidateSearchIntegrationTest` | each filter, combined filters, free text on every field, wildcard escaping, no duplicates with multi-skill matches, sorting and paging |
| End-to-end over HTTP | `CandidateApiIntegrationTest` | full CRUD lifecycle, status codes, Location header, validation error body, malformed JSON, bad UUID/enum/sort, 401/403 per role, stale-version 409, request id |

Integration tests run against H2 using **the same Flyway migrations** as production, so the schema itself is
tested too. `./mvnw verify` runs all 32 tests; GitHub Actions runs them on every push
(`.github/workflows/ci.yml`).

## 11. Trade-offs I made on purpose

| Chose | Instead of | Because |
|---|---|---|
| Single deployable service | Microservices | One domain, one team: microservices would add network calls and ops cost with no benefit yet. |
| H2 by default, PostgreSQL profile | PostgreSQL only | The reviewer can run it with only a JDK. The SQL is written to run on both. |
| Hard delete | Soft delete | Simpler, and matches "right to erasure" for personal data. An audit/archive table would be the next step. |
| `LIKE` search | Full-text engine | Correct and fast enough at this size. The upgrade path is in §12. |
| Offset paging | Keyset (cursor) paging | Simple and lets the UI jump to page N; fine for thousands of rows. See §12 for large data. |
| Basic auth | OAuth2/JWT | Keeps the project self-contained. The security config is the only place that would change. |
| Hand-written mapper | MapStruct / Lombok | Few fields; explicit code is easier to read and debug, and avoids annotation-processor magic. |

---

## 12. Scaling: how this evolves for many more users and records

The current design already avoids the usual early blockers: the app is **stateless** (no sessions), every
list is **paged and capped**, queries are **indexed** and free of N+1, and ids are UUIDs. Growth would then
be handled in steps, each driven by measurements rather than done up front.

### Step 1: one strong database, many app instances (≈ up to a few million candidates)
* **PostgreSQL in production** (already supported), managed (RDS / Cloud SQL), with connection pooling
  (HikariCP, then PgBouncer as the instance count grows).
* **Run N copies of the app** behind a load balancer (Kubernetes with autoscaling on CPU / latency). This
  works because the app is stateless.
* **Faster text search inside Postgres:** add `pg_trgm` GIN indexes so `LIKE '%term%'` stops scanning the
  table; this is a migration-only change.
* **Keyset (cursor) pagination** for deep pages (`WHERE (created_at, id) < (:lastCreatedAt, :lastId)`),
  because `OFFSET 100000` gets slower as it grows. Keep offset paging for the first pages of the UI.
* **Avoid expensive counts:** cap or estimate `totalElements` for very broad searches.
* **Replace Basic auth with JWT/OIDC.** Besides being more secure, this matters for performance: with Basic
  auth every request runs bcrypt (by design, about 50-80 ms of CPU, which I saw in the access log while
  testing), whereas checking a JWT signature is close to free.

### Step 2: separate reads from writes
* **Read replicas** for search and view traffic (route read-only transactions to replicas); writes stay on
  the primary.
* **Caching** of hot single-candidate reads (Redis), plus `ETag` / `If-None-Match` so clients skip downloads
  that haven't changed. Search results are rarely worth caching because filter combinations vary too much.
* **Rate limiting** per user/client at the API gateway to protect the database from abusive or buggy clients.

### Step 3: a dedicated search engine (tens of millions of records, rich search)
* When recruiters need relevance ranking, typo tolerance, synonyms ("JS" = "JavaScript"), resume full-text
  or faceted counts, move search to **OpenSearch / Elasticsearch**.
* PostgreSQL stays the **source of truth**. Changes flow to the index through the **transactional outbox**
  pattern (or CDC with Debezium → Kafka), so the database and index cannot drift if a write fails halfway.
* The `GET /candidates` contract stays the same; only the implementation behind `CandidateService.search`
  changes. This is why search is isolated behind one method today.

### Step 4: organisational and data growth
* **Multi-tenancy** (many agencies or companies): a `tenant_id` on every row, enforced by PostgreSQL row-level
  security, and later partitioning or sharding by tenant for the largest customers.
* **Async work** for slow jobs: bulk CSV import, resume parsing and email notifications go through a queue
  (Kafka / SQS) and workers, so API latency stays flat.
* **Data lifecycle:** audit table (who changed what), retention rules and anonymisation for GDPR, archiving of
  old records, and time-ordered **UUIDv7** ids for better index locality on very large tables.
* **Split into services only where it pays off**, e.g. a separate search service or document/resume
  service, once teams or scaling needs differ. Package-by-feature makes that split mechanical.

### Observability at scale
* JSON structured logs shipped to a central store (ELK / Loki). The request id is already in place.
* Metrics with Micrometer → Prometheus/Grafana (p95 latency per endpoint, DB pool usage, error rate) with
  alerts.
* Distributed tracing with OpenTelemetry once there is more than one service.
* Load tests (k6 / Gatling) in CI against realistic data volumes, to catch regressions before users do.
