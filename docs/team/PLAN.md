# IronVault plan (Hugo + Nico)

Simulated online banking API for Enxeñaría de Servizos (USC, 2026/27).
Repo: https://github.com/gh0st3k/IronVault — course pages: `../curso-notas/pages/`, next to the repo (one file per Moodle page; not in the repo, they are the
teacher's material).

## Goal and grading

- Presentation: **Wed 16 Dec, 09:00-11:30, Aula de Proxectos ETSE**. 15 min talk + 5 min questions.
  **Book the slot before Fri 4 Dec** (Microsoft Bookings link on Moodle, one of us is enough).
- Attend 9 and 10 Dec too: it counts as attendance and we grade the other groups there.
- Grade: 70% teacher, 30% average of classmates. Everyone scores 0-10 on:
  - **complexity**: how complex the system is, how good the architecture decisions are
  - **completeness**: does it look like a complete v1?
  - **correctness**: does the design follow service oriented principles?
- The teacher also reviews the repo: everything pushed to GitHub by 16 Dec.
- The talk must be balanced: each of us presents our own modules.

## Decisions

| Topic | Decision |
|---|---|
| Packages | By feature: `customer/`, `auth/`, `notification/`, `exchange/`, `account/`, `card/`, `transaction/`, `common/`. Class names keep the layer (`XController`, `XService`, `XRepository`). |
| Auth | Own login + JWT with `spring-boot-starter-oauth2-resource-server` (Nimbus, HS256), refresh tokens with rotation, Argon2id. The course calls a hand written JWT filter an antipattern, so no custom filter. |
| Keycloak | Stretch in phase 3: a `keycloak` Spring profile that only switches the token issuer (`issuer-uri`). |
| PATCH | JSON Patch (RFC 6902, `application/json-patch+json`) with our own small util like the teacher's example repo (Jackson 3 safe). |
| Extras | SSE live notifications, MCP server, Keycloak profile. gRPC: decide on 12 Dec only if everything else is done. |
| Frontend | Small SPA at the end (13-15 Dec), only once the backend v1 is done. AI built is fine. |
| main | Protected: PR + green `build` check + 1 approval, no direct pushes. Nico's PRs merge after gh0st3k approves. Hugo's PRs go through the code review and the gate on his machine and are merged by Hugo as admin once CI is green (decided 1 Dec). |
| Working mode (1 Dec) | Each agent session self-reviews and commits locally; the developer reviews the whole branch with a study note at the PR gate before anything is pushed. Every outward action needs the developer's yes. |
| Coordination | Hugo is the lead: the specs and the reviews of Nico's PRs come from Hugo's side (`ironvault-supervise`). Since 2 Dec every task is a GitHub issue whose body is its spec, assigned to whoever builds it; questions and answers are comments on it (`ironvault-issues`). Nico's sessions build theirs (`ironvault-worker`). Both read this folder (`docs/team/`), the skills and `CLAUDE.md` from `main`. |

## Who owns what

| Hugo | Nico |
|---|---|
| customers (CRUD, PATCH, validation, errors, 201 + Location) | accounts (Spanish IBAN with mod-97, link to customer, open/close) |
| auth (login, JWT, refresh rotation, roles, ownership with `@PreAuthorize`) | cards (port `feature/card`) |
| notifications (SSE, listens to Nico's events) | transfers, deposits, withdrawals (`@Transactional`, `@Version`, idempotency key) |
| exchange rates (mock external API, `@Retryable`, `@ConcurrencyLimit`, Caffeine cache) | transaction history (Pageable + cursor, Query by Example filters) |
| API versioning, Bucket4j rate limiting, OpenAPI, Keycloak profile | events, scheduled automatic payments, `@Async` statements, `@JsonView`, MCP server |

Modules talk through events (Nico publishes `TransferCompleted`, Hugo's notifications listen), not by reaching into each other's internals.

## Phases

Every task = 1 GitHub issue = 1 branch = 1 small PR that closes it.

### Phase 0 — foundation (Sun 29 Nov - Tue 1 Dec, one day late)
Hugo
- [x] Customer rework commit, with the 409 exception and `createdAt` fixed inside it
- [x] Test cleanup, registration integration test with Testcontainers
- [x] Spring `@Transactional`, `@Valid`, `GET /api/customers/{id}` + `CustomerService.getById`, `201 + Location`, `request.http`
- [x] CI: GitHub Actions running `./gradlew build` (JDK 25, Testcontainers)
- [x] PR `fix/customer` -> `main` (#3), reviewed by Hugo, merged 1 Dec
- [x] PR `feat/common-errors` (#5): `BusinessRuleException` 409, lock conflicts 409, UNIQUE/FK violations 409, field errors in 400, merged 1 Dec
- [x] Protect `main` (PR + `build` check + 1 approval, admin exempt), delete stale local branches `help` and `list`
- [x] README skeleton (what it is, how to run, team) (#11)
- [x] Send Nico his pack (1 Dec). Since 2 Dec the plan, the specs, the skills and the hooks are in the repo (issue #40)

Nico (tasks in `NICO-TASKS.md`)
- [ ] N0: set up the agent with the pack, review and approve Hugo's first PRs
- [ ] N1: IBAN utility (starts right away, no dependency)
- [ ] N1b: IBAN follow-up from review of #13 (check digits 02-98, any whitespace), before N7

### Phase 1 — core REST (Tue 1 - Fri 4 Dec)
Hugo
- [x] `GET /api/customers/{id}` (404 as ProblemDetail, #3) and `GET /api/customers` paged (#23)
- [x] `201 Created` + `Location` on registration
- [x] `PATCH /api/customers/{id}` with JSON Patch (contact fields only), `PUT` if needed (#27; no PUT: every editable field is reachable with PATCH)
  - [x] JSON Patch utility in `common.patch` (#25); next: the endpoint itself
- [x] Close a customer (`DELETE` -> 204, soft close, `closedAt` in GET, PATCH on a closed one is 409) (#29)
- [x] Field errors in the 400 body (`errors`), `DataIntegrityViolationException` -> 409 (done in #5)
- [x] Tests: `DocumentValidator` unit (#15)
- [x] Tests: `CustomerService` unit (Mockito) (#17)
- [x] Tests: `CustomerController` `@WebMvcTest` (#19)
- [x] `build:` load Mockito as `-javaagent` in the test task (#21)
- [x] Minimum age 18 on registration (found in review) (#9)
- [x] `build: ` cleanup PR: drop H2, duplicate test deps, pinned Testcontainers versions, tests on postgres:18 (#7)

Nico (tasks in `NICO-TASKS.md`)
- [ ] N2: open accounts (accounts table, IBAN, `@ManyToOne` customer, open/get/list)
- [ ] N3: ledger table (transactions), back to `ddl-auto=validate`
- [ ] N4: debit cards (cards table, Luhn, masked number, status changes), replaces `feature/card`
- Migration numbers: the next free one on `main` when the migration is written. V2 went to `customers.closed_at` (#29), so accounts will be V3 or later
- [ ] **Book the 16 Dec slot (whoever does it first, before Fri 4)**

### Phase 2 — security and money (Sat 5 - Tue 8 Dec)
Hugo
- [x] `POST /api/auth/login` (Argon2id check, JWT with roles claim via `NimbusJwtEncoder`); a closed customer cannot log in (found in review of #29) (#31)
- [x] Resource server config (stateless, roles claim → `ROLE_`, 401 problem, issuer check), Swagger bearer scheme (#33)
- [ ] ADMIN login: one admin from configuration (`ADMIN_EMAIL`/`ADMIN_PASSWORD`, `sub` = "admin"), not a customer
- [ ] Refresh tokens with rotation, logout revokes
- [x] `@EnableMethodSecurity`, `@PreAuthorize` ownership on customers, 403 problem, `TestTokens` (#35)
- [x] `GET /api/customers` (list) ADMIN only (#35)
- [x] `GET`, `PATCH` and `DELETE /api/customers/{id}`: the customer or ADMIN (#35)
- [ ] Closing a customer with open accounts is 409, once N2 is merged (opening an account for a closed customer is already 409 in N2, NICO-TASKS v4)
- [ ] Security tests

Nico (tasks in `NICO-TASKS.md`)
- [ ] N5: close accounts (204, 409 with money left, cards cancelled)
- [ ] N6: deposits and withdrawals (ledger rows, 409 insufficient funds)
- [ ] N7: transfers (`@Transactional`, `@Version`, `Idempotency-Key`, `TransferCompleted` event, concurrency test)
- [ ] N8: history page based + Query by Example filters, cursor feed as in the course

### 9 and 10 Dec — attend the other presentations (light coding)

### Phase 3 — advanced topics (Wed 9 - Sat 12 Dec)
Hugo
- [ ] SSE `GET /api/notifications/stream` fed by the `TransferCompleted` listener
- [ ] Exchange rate client: mock external API with `@Retryable` + `@ConcurrencyLimit`, Caffeine `@Cacheable`
- [ ] API versioning with a request header (Spring 7 native), one deprecated version
- [ ] Bucket4j rate limiting on login and transfers (429 + `Retry-After`)
- [ ] OpenAPI annotations (the bearer security scheme is done, #33)
- [ ] Stretch: `keycloak` profile

Nico
- [ ] `TransferCompleted` event, `@TransactionalEventListener(AFTER_COMMIT)` audit log
- [ ] Scheduled automatic payments (`@Scheduled`)
- [ ] `@Async` monthly statement generation
- [ ] `@JsonView` summary/detail for accounts
- [ ] MCP server: `get_balance`, `list_recent_transactions`

12 Dec: decide on gRPC.

### Phase 4 — wrap up (Sun 13 - Tue 15 Dec)
- [ ] Feature freeze Sun 14 evening
- [ ] SPA: login, accounts, transfer, live notifications (each builds the pages for their own modules)
- [ ] README: architecture diagram, how to run, decisions
- [ ] Slides split 50/50, backup demo video
- [ ] Tag `v1.0.0`, everything pushed by Tue 15

## How we work

- Branches: `feat/<module>-<thing>`, `fix/...`, `test/...`, `docs/...`, `chore/...`
- Tasks: one GitHub issue each, written from the lead's side, `ready` when its spec is complete, in a milestone per phase. Questions go in its comments, never in chat.
- Commits: Conventional Commits (`feat:`, `fix:`, `test:`, `refactor:`, `docs:`, `chore:`, `ci:`), imperative subject under 50 chars, body says why. Many small commits, one logical change each, every commit green, about 200 lines at most.
- PRs: `Closes #N`, under ~300 lines, green CI, reviewed by the other person, merged without squash so the commits stay visible. Delete the branch after.
- Comments: short sentences that say why, not what the line already says. No numbered lists.
- Tests: plain unit tests for logic, `@WebMvcTest` for controllers, Testcontainers for repositories and full flows.
- REST (Tema 3): lowercase plural nouns, no verbs in URLs, 201 + Location, 204 without body, RFC 7807 errors, no `{data: ...}` wrapper.
- Shared agent files are committed (`CLAUDE.md`, `.claude/skills/`, `.claude/settings.json`, `.githooks/`, `docs/team/`); personal ones (`CLAUDE.local.md`, local settings, notes) stay out through `.gitignore` and the hooks in `.githooks/`, which also reject AI trailers. No AI mention anywhere (`ironvault-authorship`).
- Real history: commits as yourself, at their real time. No fake dates, no artificial waits.

## Course topic -> where it shows up

| Course page | In IronVault | Owner |
|---|---|---|
| 11 JPA | entity relations customer -> accounts -> cards/transactions | both |
| 12 advanced queries | Query by Example filters on transactions | Nico |
| 13 pagination + cursors | customers list, transaction history | both |
| 14 REST | all controllers | both |
| 15 PATCH / JSON Patch | `PATCH /customers/{id}` | Hugo |
| 16 validation | request DTOs, document and IBAN checks | both |
| 17 errors | `GlobalExceptionHandler`, ProblemDetail | Hugo |
| 18 status codes + headers | 201 + Location, 204, 409, 429 + Retry-After | both |
| 19 Jackson | `@JsonView` accounts, date and money formats | Nico |
| 20 async + scheduled | statements, automatic payments | Nico |
| 21 versioning | API version header | Hugo |
| 22 caches | exchange rates (Caffeine) | Hugo |
| 23 transactions | transfers | Nico |
| 24 events | `TransferCompleted` -> notifications, audit | both |
| 25 OpenAPI | springdoc + Scalar | Hugo |
| 26 auth | login, JWT, roles, ownership | Hugo |
| 27 OAuth/OIDC | Keycloak profile (stretch) | Hugo |
| 28 SSE / MCP / gRPC | SSE (Hugo), MCP (Nico), gRPC maybe | both |
| 29 resilience | exchange rate client | Hugo |
| 30 rate limiting | login, transfers | Hugo |
