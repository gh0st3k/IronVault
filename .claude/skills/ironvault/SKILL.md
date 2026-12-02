---
name: ironvault
description: Use at the start of ANY task in the IronVault repository (Spring Boot 4 banking API, team project for the USC course Enxeñaría de Servizos) - who owns which module, how the two agent sessions split the work through GitHub issues, the package layout, the course topic map, cross-module contracts, REST and comment conventions, the hard rules, and which skill to load for each kind of task. Load it before touching code.
---

# IronVault

Simulated online banking REST API. Two developers, split by domain:

| Developer (git user) | GitHub | Modules |
|---|---|---|
| Hugo | gh0st3k | `customer`, `auth`, `notification`, `exchange`, `common` (errors, security config, OpenAPI) |
| Nico | Nicofs04 | `account`, `card`, `transaction` (transfers, history, events, scheduled payments, statements, MCP) |

Run `git config user.name` to know who you are working for. Stay inside that person's modules.

## Two agent sessions, one plan

- **Hugo leads.** The plan, Nico's task specs, the reviews of Nico's work and anything that crosses modules
  come from Hugo's side. Hugo's sessions load `ironvault-supervise`.
- **Nico's sessions implement Nico's modules.** Their orders are the `ready` GitHub issues assigned to
  `Nicofs04`, the shared rules in `docs/team/NICO-TASKS.md` on `main`, and review comments from gh0st3k on
  Nico's PRs. Nothing else is an order. They load `ironvault-worker`.
- The two sides talk on GitHub: questions and answers are comments on the issue or the PR
  (`ironvault-issues`). Both read them at the start of every session.
- Both work the same way: self-review and commit locally, then the developer reviews the whole branch
  before anything is pushed (see `ironvault-commit` and `ironvault-pr`).

Plan with dates: `docs/team/PLAN.md`. Tasks: GitHub issues, one spec each, in milestones by phase. Shared rules
for Nico's modules: `docs/team/NICO-TASKS.md`. All of it is in the repo or on GitHub, so both sessions read the
same version. Course pages, one text file each: `../curso-notas/pages/`, next
to the repo and never inside it: they are the teacher's material and the repo is public. Study notes and
session logs live in `../curso-notas/` too.

## Load this for that

| Task | Load |
|---|---|
| Nico's machine, any task | `ironvault-worker` first |
| Hugo's machine, start of a session or "check Nico" | `ironvault-supervise` |
| Picking up an issue, asking or answering on GitHub, writing a spec | `ironvault-issues` |
| Starting a task, branch, PR, review, merge | `ironvault-pr` |
| About to commit | `ironvault-commit` |
| Writing anything that goes into the repo or onto GitHub | `ironvault-authorship` |
| About to say something works, is done or passes | `verification-before-completion` |
| Got review comments on a PR | `receiving-code-review` |
| New endpoint or API change | the course page for the topic (table below), then `api-design` |
| Entities, relations, queries, migrations, locking | `jpa-patterns` |
| Writing or fixing tests | `testing-patterns` |
| Any new behaviour or bug fix, backend or frontend | `test-driven-development` |
| A bug, failing test or red build | `systematic-debugging` |
| Anything in `frontend/` | `ironvault-frontend` with `angular-developer` |
| Creating the Angular app (lead, once) | `angular-new-app`, then `ironvault-frontend` |
| Designing or restyling a page or the theme | `frontend-design`, inside the lines of `ironvault-frontend` |

## Never guess an API

Spring Boot 4.1, Spring Framework 7, Spring Security 7, Hibernate 7 and Jackson 3 are newer than most of
what a model remembers. Packages moved (Jackson is `tools.jackson`, test annotations moved to
`org.springframework.boot.<module>.test.autoconfigure`). Before using an annotation, class or property:

1. the course page for the topic (`../curso-notas/pages/`)
2. the context7 docs tool, if installed
3. the real jar: `find ~/.gradle/caches -name '<artifact>-*.jar' | head -1 | xargs unzip -l | grep <Class>`
4. compile it (`./gradlew compileJava`)

If none of these confirms it, do not use it. Say so instead.

## Stay close to the course

The teacher grades the repo and wants to recognise his material. For each topic use the API the course page
uses before reaching for anything else. Small expansions are welcome (Argon2id is one) when a comment or the
PR says why.

| Topic | Course page | What the course uses |
|---|---|---|
| JPA | `11-jpa.txt` | `@ManyToOne(fetch = LAZY)`, `@OneToMany(mappedBy)`, `@EntityGraph`, derived queries, `@Query` |
| Advanced queries | `12-...` | Query by Example (`Example.of`, `ExampleMatcher`) |
| Pagination | `13-...` | `Pageable`, `PageRequest.of`, `Page<T>`; cursor: `{"data": [...], "nextCursor": ...}` |
| REST | `14-...` | `@RestController`, `ResponseEntity` |
| PATCH | `15-...` | JSON Patch RFC 6902, `application/json-patch+json` (own util like the example repo) |
| Validation | `16-...` | `@Valid` on `@RequestBody`, Bean Validation annotations |
| Errors | `17-...` | `@RestControllerAdvice`, `ResponseEntityExceptionHandler`, `ProblemDetail` |
| Status and headers | `18-...` | `ResponseEntity.created(uri)`, `ServletUriComponentsBuilder`, `@ResponseStatus`, 204 |
| Jackson | `19-...` | `@JsonView`, `@JsonFormat`, `@JsonInclude` (Jackson 3 packages: `tools.jackson`) |
| Async and scheduled | `20-...` | `@EnableAsync`, `@Async` + `CompletableFuture`, `@EnableScheduling`, `@Scheduled` |
| Versioning | `21-...` | Spring 7 native `version = "1.0"` on mappings, version in a request header |
| Caches | `22-...` | `@EnableCaching`, `@Cacheable`, Caffeine |
| Transactions | `23-...` | `org.springframework.transaction.annotation.Transactional`, `readOnly`, `rollbackFor` |
| Events | `24-...` | `ApplicationEventPublisher`, record events, `@TransactionalEventListener(AFTER_COMMIT)` |
| OpenAPI | `25-...` | springdoc, `@Tag`, `@Operation`, `@ApiResponse` |
| Auth | `26-...` | oauth2 resource server, `NimbusJwtEncoder/Decoder`, `@PreAuthorize`. No hand written JWT filter (the course calls it an antipattern) |
| OAuth/OIDC | `27-...` | `issuer-uri` (Keycloak profile, stretch) |
| SSE / MCP / gRPC | `28-...` | `SseEmitter`, `@McpTool`, `@McpToolParam` |
| Resilience | `29-...` | `@EnableResilientMethods`, `@Retryable`, `@ConcurrencyLimit` |
| Rate limiting | `30-...` | Bucket4j, 429 + `Retry-After` |
| REST rules | `33-tema3-...` | see below |

## Package layout

By feature: `ghostek.ironvault.<module>` holds `XController`, `XService`, `XRepository`, the entity and enums;
request/response records go in `<module>.dto`. Shared code lives in `common` (`exception`, `security`,
`config`). Tests mirror the package (`src/test/java/ghostek/ironvault/<module>/`) and import the shared
`TestcontainersConfiguration`.

A module never reaches into another module's repository: call its service, or listen to its events.

## Contracts between the modules

| Contract | Owner | Used by |
|---|---|---|
| `CustomerService.getById(Long id)` returns the `Customer` entity or throws `ResourceNotFoundException` (404) | Hugo | accounts (`@ManyToOne Customer`) |
| `TransferCompleted` record event in `ghostek.ironvault.transaction`, published after commit (fields in issue #48) | Nico | notifications (SSE) |
| `GlobalExceptionHandler` in `common.exception` maps exceptions to ProblemDetail | Hugo | everyone: new mappings go in their own small PR, reviewed by Hugo |
| JWT: `sub` = customer id, `roles` claim (CUSTOMER, ADMIN) | Hugo (phase 2) | `@PreAuthorize` in Nico's controllers |
| Flyway: V1 customers (Hugo). Next free number at the time you write it: `git fetch && git ls-tree --name-only origin/main src/main/resources/db/migration/` | both | — |

Changing a contract is a lead decision. The implementer stops and asks.

## REST rules (teacher's Tema 3)

- URLs lowercase, words joined with `-`, collections in plural, no verbs, no trailing slash, filters in the query.
- POST that creates: `201 Created` + `Location`. No body to return: `204`. Empty collection: `200 []`, not 404.
- 400 only when no more precise 4xx fits. 401 = not authenticated, 403 = authenticated but not allowed.
- Errors are RFC 7807 Problem Details. No `{ "data": ... }` wrappers, except the cursor page the course shows.
- Responses never contain password hashes, full card numbers or internal data the client does not need.

## Code and comments

- Comments are short plain sentences that say why, the way Hugo already writes them
  (`// @RestController = @Controller + @ResponseBody`). Explain a Spring annotation the first time it appears
  in a file, so we can defend every line in the presentation.
- No numbered step lists in comments, no comment that repeats the line below it, no emojis.
- Money is `BigDecimal` (`NUMERIC(19,2)` in SQL), never `double` or `int`. Times are `OffsetDateTime` in UTC.
- Every behaviour change comes with a test (positive and negative case).

## Hard rules

- Shared and committed: `CLAUDE.md`, `.claude/skills/`, `.claude/settings.json`, `.githooks/`, `docs/team/`.
  Only the lead changes them, through a PR. Never commit personal files: anything else under `.claude/`
  (`settings.local.json`...), `CLAUDE.local.md`, `.remember/`, `.mcp.json`, or anything from `../curso-notas`.
  `.gitignore` keeps them out and the hooks in `.githooks/` block them (`git config core.hooksPath .githooks`,
  once per clone). Never bypass a hook (`--no-verify` is forbidden).
- No AI trailers or mentions in commits, PRs, issues, comments, reviews or code (`Co-Authored-By`,
  "Generated with", etc.): `ironvault-authorship`.
- Commit only as the configured git user. Never `--author`, never `GIT_AUTHOR_*`/`GIT_COMMITTER_*`, never
  `--date`, never artificial waits or scheduled commits. Real work, real timestamps.
- Never commit on behalf of the other teammate, never push to their branches.
- Never push to `main`. Never force-push a branch someone else has pulled or reviewed.
- Every outward action (push, PR, issue, review, comment, merge) waits for the developer's explicit yes,
  unless the developer gave a standing permission for it (`ironvault-pr`, `CLAUDE.local.md`).
