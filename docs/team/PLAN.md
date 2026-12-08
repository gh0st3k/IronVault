# IronVault plan (Hugo + Nico)

Simulated online banking API for Enxeñaría de Servizos (USC, 2026/27).
Repo: https://github.com/gh0st3k/IronVault — course pages: `../curso-notas/pages/`, next to the repo (one file per Moodle page; not in the repo, they are the
teacher's material).

## Goal and grading

- Presentation: **Wed 9 Dec, 09:00-11:30, Aula de Proxectos ETSE** (it was planned for 16 Dec until 5 Dec).
  15 min talk + 5 min questions. The slot is booked.
- Attend the other days (10 and 16 Dec) too: it counts as attendance and we grade the other groups there.
- Grade: 70% teacher, 30% average of classmates. Everyone scores 0-10 on:
  - **complexity**: how complex the system is, how good the architecture decisions are
  - **completeness**: does it look like a complete v1?
  - **correctness**: does the design follow service oriented principles?
- The teacher also reviews the repo: everything pushed to GitHub by Tue 8 Dec at night.
- The talk must be balanced: each of us presents our own modules.

## Re-plan 5 Dec: one-day sprints until Wed 9 (#89)

The presentation moved to Wed 9 Dec, so phases 2 to 4 below give way to four one-day sprints. The method is
Scrum cut down to the time left:

- **Sprints:** one per day, each a GitHub milestone. Sprint planning is that milestone's list in the morning;
  the sprint review is what is merged on `main` that night and can be shown in `src/request.http` or the web app.
- **Priorities (MoSCoW labels):** `must` (the demo fails without it), `should`, `could`, `wont`. A late sprint
  drops `could` first, then `should`; `must` items never pass the freeze.
- **Daily standup:** one comment on #89 each morning per side: merged yesterday, next today, blocked by.
- **Work in progress:** since 6 Dec Nico's side may have up to three PRs open at once, each branched from
  `main` (never stacked) and merged by GitHub's auto-merge as soon as gh0st3k approves and CI is green; each
  spec reserves its migration number so parallel PRs never collide. Hugo's side batches its PRs for Hugo's
  review. Each PR stays small enough to review in minutes.
- **Definition of done:** the spec's acceptance met, positive and negative tests, CI green, merged, something
  to show, and the study note.
- **Freeze:** Tue 8 at 18:00. After it only fixes, then the rehearsal (#88).

| Sprint | Hugo's side: core, web app, demo | Nico's side: course-topic extras |
|---|---|---|
| 1 Sat 5 | Nico's stack reviewed and merged; deposits and withdrawals (#47); web app shell (#59), its CI job (#60) and login (#61); closing a customer with open accounts (#58) | `@JsonView` views (#53); exchange rates with retries and a cache (#63) |
| 2 Sun 6 | transfers (#48), history (#49); accounts (#72), money (#74) and register (#68) pages | statements with `@Async` (#52), rate limiting (#65), audit log (#50) |
| 3 Mon 7 | live notifications (#62, #70); history (#75) and cards (#73) pages; refresh tokens (#57); profile (#69) | standing orders (#51), MCP server (#54), API versioning (#64) |
| 4 Tue 8 | demo data (#76), one-command run (#77), README (#78), OpenAPI (#66), exchange page (#71), demo script and rehearsal (#88); freeze 18:00 | fixes; the part of the talk about the extras |
| Wed 9 | presentation | presentation |

## Decisions

| Topic | Decision |
|---|---|
| Packages | By feature: `customer/`, `auth/`, `notification/`, `exchange/`, `account/`, `card/`, `transaction/`, `common/`. Class names keep the layer (`XController`, `XService`, `XRepository`). |
| Auth | Own login + JWT with `spring-boot-starter-oauth2-resource-server` (Nimbus, HS256), refresh tokens with rotation, Argon2id. The course calls a hand written JWT filter an antipattern, so no custom filter. |
| Keycloak | Dropped on 5 Dec (#67): no time before 9 Dec. |
| PATCH | JSON Patch (RFC 6902, `application/json-patch+json`) with our own small util like the teacher's example repo (Jackson 3 safe). |
| Extras | SSE live notifications, MCP server. No gRPC and no Keycloak before the presentation. |
| Frontend | Angular 22 + Angular Material 3 in `frontend/` (decided 2 Dec): the framework banking platforms build on (Backbase among them), TypeScript and dependency injection like the Spring side. Built alongside the backend from phase 2, each of us doing the pages of our own modules (`ironvault-frontend`). UI in English like the API. |
| main | Protected: PR + green `build` check + 1 approval, no direct pushes. Nico's PRs merge after gh0st3k approves; since 6 Dec GitHub's auto-merge does it as soon as the approval and a green CI are there. Hugo's PRs go through the code review and the gate on his machine and are merged by Hugo as admin once CI is green (decided 1 Dec). |
| Working mode (1 Dec) | Each agent session self-reviews and commits locally; the developer reviews the whole branch with a study note at the PR gate before anything is pushed. Every outward action needs the developer's yes. |
| Coordination | Hugo is the lead: the specs and the reviews of Nico's PRs come from Hugo's side (`ironvault-supervise`). Since 2 Dec every task is a GitHub issue whose body is its spec, assigned to whoever builds it; questions and answers are comments on it (`ironvault-issues`). Nico's sessions build theirs (`ironvault-worker`). Both read this folder (`docs/team/`), the skills and `CLAUDE.md` from `main`. |

## Who owns what

Since 5 Dec (#89) Hugo's side builds everything the demo shows, and Nico's side the course-topic extras.

| Hugo | Nico |
|---|---|
| customers (CRUD, PATCH, validation, errors, 201 + Location) | accounts (Spanish IBAN with mod-97, link to customer, open/close) |
| auth (login, JWT, refresh rotation, roles, ownership with `@PreAuthorize`) | cards, account and card ownership rules |
| deposits, withdrawals, transfers (`@Transactional`, locks, idempotency key), `TransferCompleted` | the ledger table, audit log on `TransferCompleted`, `@Scheduled` standing orders, `@Async` statements |
| transaction history (Pageable + cursor, Query by Example filters) | `@JsonView` account views, MCP server |
| notifications (SSE, listens to `TransferCompleted`), OpenAPI | exchange rates (mock provider, `@Retryable`, `@ConcurrencyLimit`, Caffeine), Bucket4j rate limiting, API versioning |
| the whole web app, demo data, one-command run, README, demo script | |

Modules talk through events (transfers publish `TransferCompleted`, notifications and the audit log listen), not
by reaching into each other's internals.

## Phases

Every task = 1 GitHub issue = 1 branch = 1 small PR that closes it. Phases 0 and 1 are the history; from
5 Dec the sprints above replace phases 2 to 4, which stay below as the original list.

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

Nico
- [x] N0: set up the agent with the pack, read Hugo's first PRs
- [x] N1: IBAN utility (#13)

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

Nico (issues assigned to Nicofs04)
- [x] N1b: IBAN check digits 02-98, any whitespace (#36, PR #37)
- [x] N2: open accounts (#38, PR #39)
- [x] N3: ledger table, back to `ddl-auto=validate` (#44)
- [x] N4: debit cards (#45)
- Migration numbers: the next free one on `main` when the migration is written
- [x] Book the slot (it is Wed 9 Dec)

### Phase 2 — security and money (Sat 5 - Tue 8 Dec)
Hugo
- [x] `POST /api/auth/login` (Argon2id check, JWT with roles claim via `NimbusJwtEncoder`); a closed customer cannot log in (#31)
- [x] Resource server config (stateless, roles claim → `ROLE_`, 401 problem, issuer check), Swagger bearer scheme (#33)
- [x] `@EnableMethodSecurity`, `@PreAuthorize` ownership on customers, 403 problem, `TestTokens` (#35)
- [x] ADMIN login from configuration (#56, merged in #81 on 2 Dec)
- [x] Refresh tokens with rotation in an httpOnly cookie, logout revokes (#57)
- [x] Closing a customer with open accounts is 409, once N2 is merged (#58)
- [x] Web app: Angular 22 + Material, theme and shell (#59), CI job (#60), log in and out (#61)

Nico
- [x] N14: only your own accounts, cards and movements, before deposits (#55)
- [x] N5: close accounts (#46)
- [x] N6: deposits and withdrawals, 422 insufficient funds (#47, built by Hugo's side after the 5 Dec re-plan)
- [x] N7: transfers (`@Transactional`, `@Version`, `Idempotency-Key`, `TransferCompleted`) (#48, Hugo's side since 5 Dec)
- [x] N8: history with pages, Query by Example filters and a cursor feed (#49, Hugo's side since 5 Dec)

### 9 and 10 Dec — attend the other presentations (light coding)

### Phase 3 — advanced topics (Wed 9 - Sat 12 Dec)
Hugo
- [x] SSE notifications fed by `TransferCompleted` (#62)
- [x] Exchange rates: mock provider, `@Retryable` + `@ConcurrencyLimit`, Caffeine `@Cacheable` (#63)
- [x] API versioning with a request header (#64)
- [x] Bucket4j rate limiting on login and transfers, 429 + `Retry-After` (#65)
- [x] OpenAPI annotations and Scalar (#66)
- [ ] ~~Stretch: `keycloak` profile (#67)~~ dropped on 5 Dec
- [x] Web app: register (#68), profile (#69)
- [x] Follow-up: a notification stream that failed no longer breaks the others (#170)
- [x] Web app: set up a standing order (#179) and see the orders of an account being paid (#180)
- [x] Web app for the administrator: the audit log (#181)
- [x] Web app for the administrator: freezing an account (#182), reached from the list of a customer's
  accounts (#195)
- [x] Web app: rare faults of the account page, found by the two reviews of the freeze button (#197, #205)
- [x] Web app: the total balance on the accounts page (#183)
- [x] Demo script: the attacks on the bank as one story (#185), the web app steps (#184)
- [x] README: the endpoints and answers merged on 7 Dec (#210)
- [x] Demo script: the MCP step, with the raw requests and a question through an MCP client (#186)
- [x] Follow-ups of 7 Dec: the deprecation headers stay on the REST API (#217), the README describes the MCP
  server (#219), the administrator's menu leads only to pages that work for them (#221), an amount in a JSON
  Patch is never read as a `double` (#228), the README and this plan after the merges of the day (#235)

Nico
- [x] Audit log with `@TransactionalEventListener(AFTER_COMMIT)` (#50)
- [x] Standing orders with `@Scheduled` (#51)
- [x] Monthly statements with `@Async` (#52)
- [x] `@JsonView` summary/detail for accounts (#53)
- [x] MCP server: `get_balance`, `list_recent_transactions` (#54). Built by Nico (#159); Hugo's side merged
  `main` into it and brought it in (#215)
- [x] Web app: accounts (#72), cards (#73), built by Hugo's side since 5 Dec
- [x] Total balance of a customer in one currency (#131)
- [x] Follow-ups: idle rate-limit buckets forgotten and one cold rate call (#129), pending statements without
  empty figures (#130)
- [x] Follow-ups of 6 Dec: card issue and account close take the same row lock (#153), a pending statement is
  reused (#154), a balance that would not fit is a 409 (#155)
- [x] Merged on 7 Dec: an administrator freezes an account (#128), closing an account cancels its standing
  orders (#163), registrations are limited per address (#156), a statement that is never built ends `FAILED`
  (#171), the exchange rates answer `304` to a client that has them (#172)
- [x] API docs for the account, card, statement, exchange, audit and standing order endpoints (#127)
- [x] Merged on 7 Dec, after the API docs: a frozen account cannot be closed (#173), list the statements of
  an account (#174), fetch the rates again (#175), change a standing order with JSON Patch (#208), search the
  cards with Query by Example (#209), a nightly check that every balance matches its ledger (#212), the audit
  log of one account (#230), the total balance with its currency in version 2.0 (#231)
- [x] Merged on 7 Dec, in the afternoon: a search of the accounts with Query by Example (#232), the daily limit
  of a card with JSON Patch (#233), a nightly job that cancels the cards that have expired (#234), an amount
  converted between two currencies (#237), a statement can be deleted (#242), a standing order can be read at
  the URL its creation gives (#245), the money of the bank per currency in one grouped query (#247)
- [x] Merged on the evening of 7 Dec and that night: every card of a customer (#243), a card pays from its
  account within its daily limit (#252) and lists its payments (#255), with a cursor too (#278), what a card can
  still pay today (#264), a card answers `304` while it has not changed (#263), the audit log with a cursor (#253),
  statements in version 2.0 (#259), a limit per minute on statement requests (#254), the requests left in every
  limited answer (#275), a standing order retries a payment that lost a race (#276), the totals of the bank cached
  for a minute (#277), failed statements removed after a week (#279)
- [x] Merged on the evening of 7 Dec, lead side: the balance over gRPC with the same security as REST (#265), the
  rate limits count each client behind our proxy (#268), new customers get 1,000 EUR to try the bank (#269)
- [x] Merged in the night of 8 Dec, lead side: a landing page with a way in for visitors (#270), rebuilt to show
  what the bank does (#292); the classmates try IronVault during the talk through a Tailscale Funnel, with
  private demo passwords (#271); Keycloak as a second issuer of tokens (#293); the rate limit tests no longer
  depend on the clock (#294); the web app wears the brand, its pages use the width of the screen and movements
  read well on a phone (#304, #305, #306)
- [x] Merged in the night of 8 Dec, Nico's side: the requests left in every limited answer (#275), a standing
  order retries a payment that lost a race (#276), the totals of the bank cached for a minute (#277), the
  payments of a card with a cursor (#278), failed statements removed after a week (#279)
- [x] Rehearsal of the API steps on a fresh clone with private passwords, and of the public run through the
  Funnel, on 8 Dec at 03:00 (#88; the talk itself with a stopwatch is still to do)
- [x] Merged on the morning of 8 Dec, lead side: the MCP endpoint on the public address too (#313), the
  customer table fits a 360 px phone (#315), the tunnel opens well before the talk (#317)
- [x] Second rehearsal through the Funnel on a fresh stack with private passwords, 8 Dec at 10:15: the 31 API
  steps pass, MCP included, and every page as Ana and as the administrator at 1440, 390 and 360 px
- [x] Merged at noon on 8 Dec, Nico's side: a statement as a CSV file (#295), at most two statements built at once
  (#296), a daily quota on statement requests (#297), the card reads in version 2.0 (#298), example answers in
  the card API docs (#299). Next for Nico: #325 to #329

### Phase 4 — web app and wrap-up (Sun 13 - Tue 15 Dec)
- [x] Web app: live notifications (#70), money movements (#74), history (#75), all Hugo's side since 5 Dec
- [x] Web app: exchange rates (#71), once #63 is merged
- [x] Web app: monthly statements on the account page (#142)
- [x] Demo data (#76), one-command run with Docker Compose (#77), README with architecture and decisions (#78)
- [x] Feature freeze of Tue 8 Dec, 18:00: dropped on 8 Dec; small PRs keep merging on green CI until the talk
- [ ] Slides in Spanish (done on 8 Dec), backup demo video
- [ ] Tag `v1.0.0`, everything pushed by Tue 8 Dec at night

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
| 12 advanced queries | Query by Example filters on transactions and the search of accounts | both |
| 13 pagination + cursors | customers list, transaction history, audit log, card payments | both |
| 14 REST | all controllers | both |
| 15 PATCH / JSON Patch | `PATCH /customers/{id}`, card limit, standing orders | both |
| 16 validation | request DTOs, document and IBAN checks | both |
| 17 errors | `GlobalExceptionHandler`, ProblemDetail | Hugo |
| 18 status codes + headers | 201 + Location, 202, 204, 304 + ETag, 409, 429 + Retry-After | both |
| 19 Jackson | `@JsonView` accounts, date and money formats | Nico |
| 20 async + scheduled | statements, automatic payments | Nico |
| 21 versioning | API version header | Nico |
| 22 caches | exchange rates and bank totals (Caffeine), ETag of a card | both |
| 23 transactions | transfers | Hugo |
| 24 events | `TransferCompleted` -> notifications, audit | both |
| 25 OpenAPI | springdoc + Scalar | Hugo |
| 26 auth | login, JWT, roles, ownership | Hugo |
| 27 OAuth/OIDC | Keycloak as a second issuer, profile `keycloak` (#293) | Hugo |
| 28 SSE / MCP / gRPC | SSE (Hugo), MCP (Nico), gRPC (Hugo, #265) | both |
| 29 resilience | exchange rate client, standing order retry | Nico |
| 30 rate limiting | login, transfers, registrations, statements, per client behind a proxy | both |
