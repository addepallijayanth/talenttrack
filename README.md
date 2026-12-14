# TalentTrack

A small candidate-management service written in Java (Spring Boot). Recruiters can **create, view, update,
delete, search and filter** candidates through a REST API, a simple web page, or Swagger UI. Data is stored
in a database and survives restarts.

| | |
|---|---|
| Language / framework | Java 21, Spring Boot 4.1 (Spring MVC, Data JPA, Security, Validation) |
| Database | H2 file database by default (no setup); PostgreSQL via the `postgres` profile |
| Schema | Versioned Flyway migrations |
| API docs | OpenAPI 3 / Swagger UI |
| Tests | JUnit 5, Mockito, Spring MockMvc: 32 automated tests |

Docs:
- [docs/DESIGN.md](docs/DESIGN.md): technical design, decisions, and how the system would scale
- [docs/AI_USAGE.md](docs/AI_USAGE.md): how AI was used, checked and corrected

---

## Run it

**Only requirement: JDK 21 or newer** (`java -version`). Maven is not needed; the Maven Wrapper downloads it.

```bash
# macOS / Linux / Git Bash
./mvnw spring-boot:run
```

```powershell
# Windows PowerShell
.\mvnw.cmd spring-boot:run
```

Then open:

| URL | What |
|---|---|
| http://localhost:8080 | Web page: search, filter, add, edit, delete |
| http://localhost:8080/swagger-ui.html | Interactive API docs (click **Authorize** first) |
| http://localhost:8080/actuator/health | Health check |

**Demo users** (HTTP Basic auth):

| Username | Password | Can do |
|---|---|---|
| `recruiter` | `recruiter123` | everything |
| `viewer` | `viewer123` | read and search only |

Override the passwords with the environment variables `APP_SECURITY_RECRUITER_PASSWORD` and
`APP_SECURITY_VIEWER_PASSWORD`. Eight sample candidates are loaded on first start (set
`app.demo-data.enabled=false` to turn this off). Data is kept in `./data/`; delete that folder to start fresh.

### Run the tests

```bash
./mvnw test          # Windows: .\mvnw.cmd test
```

### Use PostgreSQL instead of H2 (optional, needs Docker)

```bash
docker compose up -d
./mvnw spring-boot:run -Dspring-boot.run.profiles=postgres
```

Connection settings can be overridden with `DB_URL`, `DB_USERNAME` and `DB_PASSWORD`.

### Build a runnable jar

```bash
./mvnw package
java -jar target/talenttrack-1.0.0-SNAPSHOT.jar
```

---

## API at a glance

Base path: `/api/v1`. All endpoints need authentication. Errors use the standard
[RFC 9457 problem detail](https://www.rfc-editor.org/rfc/rfc9457) JSON format.

| Method | Path | Role | Result |
|---|---|---|---|
| `POST` | `/candidates` | RECRUITER | `201` + `Location` header |
| `GET` | `/candidates/{id}` | any | `200`, or `404` |
| `PUT` | `/candidates/{id}` | RECRUITER | `200`, or `409` if someone else changed it first |
| `DELETE` | `/candidates/{id}` | RECRUITER | `204` |
| `GET` | `/candidates?…` | any | `200`, one page of results |
| `GET` | `/me` | any | current user and roles |

**Search and filter parameters** (all optional, combined with AND):

| Parameter | Example | Meaning |
|---|---|---|
| `q` | `q=java developer` | free text over name, email, title, company and skills |
| `status` | `status=NEW,SCREENING` | any of these statuses |
| `skills` | `skills=java,aws` | must have **all** of these skills |
| `location` | `location=bengal` | partial, case-insensitive |
| `minExperience` / `maxExperience` | `minExperience=3` | years of experience, inclusive |
| `page` / `size` | `page=0&size=20` | paging, size 1 to 100 |
| `sort` | `sort=lastName,asc;createdAt,desc` | allowed fields: `createdAt`, `updatedAt`, `firstName`, `lastName`, `yearsOfExperience`, `status` |

### Examples

```bash
# Create
curl -u recruiter:recruiter123 -H "Content-Type: application/json" \
  -d '{"firstName":"Asha","lastName":"Rao","email":"asha@example.com","yearsOfExperience":6,"skills":["Java","Spring Boot"]}' \
  http://localhost:8080/api/v1/candidates

# Search: Java developers in Bengaluru with 5+ years who are new or interviewing
curl -u viewer:viewer123 \
  "http://localhost:8080/api/v1/candidates?skills=java&location=bengaluru&minExperience=5&status=NEW,INTERVIEWING"

# Update: send the full candidate plus the version you read
curl -u recruiter:recruiter123 -X PUT -H "Content-Type: application/json" \
  -d '{"firstName":"Asha","lastName":"Rao","email":"asha@example.com","yearsOfExperience":7,"status":"INTERVIEWING","skills":["java"],"version":0}' \
  http://localhost:8080/api/v1/candidates/{id}
```

A validation error looks like this:

```json
{
  "type": "about:blank",
  "title": "Validation failed",
  "status": 400,
  "detail": "The request has 2 invalid field(s)",
  "instance": "/api/v1/candidates",
  "errors": [
    { "field": "email", "message": "must be a well-formed email address" },
    { "field": "yearsOfExperience", "message": "must be less than or equal to 60" }
  ]
}
```

---

## Project layout

```
src/main/java/com/talenttrack
├── TalentTrackApplication.java
├── candidate/                  the feature: everything about candidates in one package
│   ├── CandidateController     HTTP: routes, status codes
│   ├── CandidateService        business rules, transactions, logging
│   ├── CandidateSpecifications search/filter → one SQL query
│   ├── CandidateRepository     Spring Data JPA
│   ├── Candidate, CandidateStatus   JPA entity + enum
│   ├── CandidateMapper         entity ↔ DTO, input normalisation
│   └── dto/                    request/response records
├── common/
│   ├── error/                  exceptions + global handler (problem JSON)
│   └── logging/                request-id + access log filter
└── config/                     security, OpenAPI, demo data, /me endpoint
src/main/resources
├── db/migration/               Flyway SQL migrations
├── static/                     the web page (plain HTML/JS/CSS)
└── application*.yml
src/test/java/...               unit + integration tests
```
