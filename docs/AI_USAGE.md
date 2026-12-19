# AI-assisted development

**Tool used:** Claude Code (Anthropic), an AI coding assistant that can read files, write code and run
commands in the project.

**My role:** I set the requirements and constraints, reviewed every file, made the design decisions below,
and checked the result by building, testing and using the app myself. I can explain and change any part of it.

## 1. Where and how I used AI

| Phase | How AI helped |
|---|---|
| Understanding the brief | Understanding the assignment into a checklist (CRUD, search, multi-criteria filter, errors, persistence, tests, docs, scaling) that I used to check coverage at the end. |
| Design | Discussed options: framework, database, search approach, API shape, concurrency handling. I picked the ones in `DESIGN.md` §11. |
| Code generation | Drafted the entity, Flyway migration, DTOs, service, specifications, controller, error handler, security config and the small web page. |
| Tests | Drafted unit, integration and HTTP tests from a list of behaviours I wanted proven, including edge cases (wildcards, duplicate rows, races). |
| Verification | Built and ran the test suite, started the app, and used the web page in a browser to try every flow. |
| Documentation | First drafts of the README and design document, which I edited. |

## 2. How I validated the AI's output

I didn't accept code because it looked right. Each piece was checked in one or more of these ways:

1. **Compiled and tested.** `./mvnw verify` builds and runs all 32 tests (unit, database integration and full
   HTTP). CI runs the same on every push.
2. **Tests written against behaviour, not implementation.** For example, "a candidate with several matching
   skills appears only once and the count is right", or "`%` in a search matches a literal percent sign".
   These are the cases where generated code is often subtly wrong.
3. **Ran the real application** and used it in a browser: sign-in, search, combined filters, add with invalid
   data, add, edit, duplicate email, stale edit (409), delete, read-only user, Swagger UI, health check.
4. **Read the logs** to confirm every line carries a request id and that **no personal data** (emails, names,
   search terms) is logged.
5. **Line-by-line review** of security-relevant code (`SecurityConfig`, error handler, LIKE escaping,
   request-id handling).

## 3. Problems found and changes I made to AI output

| What happened | How it was caught | Change |
|---|---|---|
| The `/api/v1/me` endpoint returned `["FACTOR_PASSWORD", "VIEWER"]` as roles. Spring Security 7 adds a non-role "factor" authority that the generated code didn't expect. | Manual testing in the browser | Filter to `ROLE_*` authorities only, and added a test (`meEndpointReportsOnlyRoles`). |
| The first UI used a multi-select box for status, which rendered as a confusing "0 selected" control. | Looking at the page | Replaced it with a simple "Any status" dropdown (the API still accepts several statuses). |
| The browser's built-in form validation blocked submit before the server's error messages could be shown, so the UI's validation messages differed from the API's. | Testing invalid input in the UI | Turned off native validation (`novalidate`), so the API is the single source of truth and the user sees the same field messages an API client gets. |
| The H2 connection URL first included `AUTO_SERVER=TRUE`. | Review | Removed it: it opens a TCP port for the database, which a local single-user app doesn't need. |

**Risks I asked the AI to design against explicitly, and then proved with tests**, because they are where
generated code is most often subtly wrong:

| Risk | What could go wrong | What the code does | Proven by |
|---|---|---|---|
| Sorting | Spring's automatic `Pageable` accepts any property, so a typo or a probe becomes a `500` | Explicit `page`/`size`/`sort` parameters, sort whitelist, size cap, `id` tie-breaker | `parseSortRejectsUnknownFieldAndDirection`, `invalidIdOrFilterValueIsBadRequest` |
| Skill filter | A `JOIN` returns a candidate once per matching skill and breaks the total count | `EXISTS` sub-queries | `candidateWithSeveralMatchingSkillsIsReturnedOnce` |
| Free text | `%` and `_` typed by a user act as SQL wildcards | Wildcards escaped | `wildcardCharactersInSearchAreMatchedLiterally`, `likePatternEscapesWildcards` |
| Lost updates | JPA `@Version` alone doesn't catch a client saving an edit based on old data | Client must send `version`; mismatch is `409` | `updateWithStaleVersionIsRejected` |
| Duplicate email race | Two creates pass the "exists" check at the same moment | DB unique constraint is mapped to `409` | `createTurnsUniqueIndexViolationIntoConflict` |

## 4. AI suggestions and common AI defaults I chose not to follow

The most important one was scope: I told the assistant to keep the solution **simple rather than
impressive**. That ruled out several things AI tools typically suggest for this kind of task:

| Suggestion | Decision and reason |
|---|---|
| Use **Lombok** to cut boilerplate. | **No.** Records already remove most of it for DTOs. Lombok adds an annotation processor and hides generated code that reviewers and debuggers can't see. |
| Use **MapStruct** for mapping. | **No.** About ten fields; a 60-line hand-written mapper is easier to read, and it also does input normalisation, which would be awkward in MapStruct. |
| Let **Hibernate create the schema** (`ddl-auto=update`) "for simplicity". | **No.** It isn't safe for real data, and schema changes should be reviewed SQL. I used Flyway migrations with `ddl-auto=validate`. |
| Return Spring's **`Page` object** directly as JSON. | **No.** Its JSON shape is internal and not a stable contract. I used a small `PageResponse` record. |
| **Split into several microservices** (candidate, search, auth) to "show scalability". | **No.** For one small domain it adds complexity and failure modes without benefit. I kept one well-structured service and described *when* and *how* to split in `DESIGN.md` §12. |
| Disable security, or permit all requests, to make testing easier. | **No.** Tests authenticate as real roles (`recruiter`, `viewer`), so the security rules are tested too. |
| Log the full request (including query string and body) for debugging. | **No.** Candidate data is personal data. Logs hold ids, method, path, status and timing only. |

## 5. Takeaways

AI was most valuable for speed: drafting boilerplate, test scaffolding, and documentation structure. It also
helped as a sounding board for design options. Its weak spots were exactly where I focused review: new
framework-version behaviour (Spring Security 7's extra authority), subtle SQL semantics (JOIN duplicates,
LIKE wildcards), concurrency, and security/privacy defaults. Writing tests for those behaviours before
trusting the code was the most effective check.
