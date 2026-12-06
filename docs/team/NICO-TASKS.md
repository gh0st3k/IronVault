# NICO-TASKS — shared rules for Nico's modules

Version 6 — 2026-12-06 (written by the lead, Hugo)

Changelog
- v6 (6 Dec): **you no longer wait for reviews.** Up to three of your PRs may be open at once, each branched
  from `main`, never from another open branch. Open each PR with auto-merge on (`gh pr merge <n> --auto
  --merge`): it merges by itself once gh0st3k approves and CI is green. Right after opening a PR, start the
  next `ready` issue; review comments still come first when they arrive, and a question never leaves you idle.
  Each spec reserves its migration number. The lead keeps at least five `ready` issues ahead of you
  (`ironvault-worker`, "The loop for each task").
- v5 (2 Dec, evening): **the tasks are now GitHub issues**, and so are the questions about them. Each issue's
  body is its spec; ask on the issue when it does not say enough (`ironvault-issues`), and the lead answers
  there. Your orders are the open issues assigned to `Nicofs04` labelled `ready`, in milestone order. N3-N8 are
  #44-#49 with the same text as below in v4.2, all `ready`. N9-N13 are #50-#54 and N14 is #55, outlines
  (`needs-spec`) until the lead writes them; N14 (only your own accounts) moved to phase 2, so deposits and
  transfers are born with it. The web app is Angular (`ironvault-frontend`): your pages are #72-#75, after
  Hugo's app shell (#59) and login (#61). This file keeps the shared design decisions below and the texts of
  N0-N2; the later task texts were moved into their issues.
- v4.2 (2 Dec, evening): this file now lives in the repo, in `docs/team/NICO-TASKS.md`, next to `PLAN.md`. The
  skills (`.claude/skills/`), `CLAUDE.md`, the shared agent settings and the git hooks (`.githooks/`) are in the
  repo too, so both sides read the same version from `main` and no zip is sent any more. Once your PR #39 or
  any branch has `main` merged in, the pulled `CLAUDE.md` and skills replace your local copies. Once per clone:
  `git config core.hooksPath .githooks` (the hooks of `.git/hooks` stop being used). Course pages, study notes
  and your session log stay in `../curso-notas/` as before. **v4.1 below never reached you as a zip: read it
  now.** It adds the "Access" rule to N2, which your PR #39 does not have yet.
- v4.1 (2 Dec, afternoon): Hugo's authentication is on `main`, a week early (#31 login, #33 a token on every
  request, #35 a customer only reaches their own data). Every endpoint except `POST /api/customers` and
  `POST /api/auth/login` now answers 401 without a token. In your MockMvc tests, every request to any other
  endpoint carries `.with(asCustomer(customerId))` (the customer who owns the data) or `.with(asAdmin())`, both
  static imports from `ghostek.ironvault.common.security.TestTokens`. That includes `DELETE /api/customers/{id}`
  when a test closes a customer: `asCustomer(id)` of that customer. Creating customers with
  `POST /api/customers` needs no token. N2 also gains one small rule (section "Access" in N2): the two
  `/api/customers/{customerId}/accounts` endpoints are for that customer or an admin, so its "unknown customer
  → 404" tests run `asAdmin()`. Nothing else changes.
- v4 (2 Dec, midday): two changes to N2, nothing else. The accounts migration is **V3**: V2 went to
  `customers.closed_at` (Hugo's #29, customers can now be closed with `DELETE /api/customers/{id}`). And opening
  an account for a closed customer (`customer.isClosed()`) is a 409 `BusinessRuleException`. Hugo also merged
  `PATCH /api/customers/{id}` (#27); `CustomerResponse` gained `closedAt`, which your modules do not use.
- v3 (2 Dec, morning): new task N1b, a small follow-up of N1 found in review (check digits 00, 01 and 99 pass
  mod-97 but are not valid IBAN check digits; normalize should remove any whitespace). Hugo's `fix/customer`
  (#3) and `feat/common-errors` (#5) are on `main` since 1 Dec, so N2 only waits for N1 to merge. If your log
  still says insufficient funds is 409, you were on v1: v2 already made it 422, read the v2 line below.
- v2 (1 Dec, evening): insufficient funds is now **422** with `InsufficientFundsException extends
  ErrorResponseException`, exactly the course's `SaldoInsuficienteException` example (page 17), in N6 and N7.
  Hugo's error mappings are written (PR `feat/common-errors`): `BusinessRuleException` 409, constraint
  violations 409 (unique and foreign key only), lock conflicts 409, and validation errors carry an `errors` map
  (field → message).
  N0: Nico reads Hugo's PRs instead of approving them (Hugo reviews them).
- v1 (1 Dec): first version. Phases 1 and 2 in full detail, phase 3 outlined (refined before 9 Dec), phase 4 later.

How to read this file and the issues
- Every task is one GitHub issue, one branch, one PR. Do them in milestone order unless an issue says it can
  run in parallel. Up to three of your PRs may be open at once (v6). Only `ready` issues are orders; `needs-spec` ones are not started.
- Names written in `code` (classes, endpoints, columns, JSON fields, status codes) are part of the spec: use
  them exactly. Anything not named is yours to choose inside your module; write it under "Decisions I made".
- "Read first" pages are in `../curso-notas/pages/`. Read them before writing code for the task.
- The lead reviews every PR against its issue and the shared decisions below. Review comments and issue
  comments from gh0st3k are part of the orders.
- Rules for everything: skills `ironvault`, `ironvault-worker`, `ironvault-commit`, `ironvault-pr`.

## What Hugo delivers that you depend on

| What | When | You need it for |
|---|---|---|
| PR `fix/customer`: registration by DNI/NIE/passport, `GET /api/customers/{id}`, `201 + Location`, `@Valid`, CI | merged 1 Dec (#3) | N2 (accounts belong to customers) |
| `CustomerService.getById(Long id)` → `Customer` or `ResourceNotFoundException` (404) | merged 1 Dec (#3) | N2 |
| `Customer.isClosed()`: a closed customer keeps its row, with `closedAt` set | merged 2 Dec (#29) | N2 |
| PR `feat/common-errors`: `BusinessRuleException` → 409, `OptimisticLockingFailureException` → 409, `DataIntegrityViolationException` → 409, field errors in the 400 body | merged 1 Dec (#5) | N4 onwards |
| Auth (JWT, roles, `sub` = customer id), `@EnableMethodSecurity`, `TestTokens.asCustomer(id)` / `asAdmin()` for tests | merged 2 Dec (#31, #33, #35) | every endpoint test from N2 on, N14 |
| SSE notifications listening to your `TransferCompleted` | 9-11 Dec (#62) | N7 publishes the event |
| Web app shell, theme and feature folders (`frontend/`) | 4-6 Dec (#59) | #72-#75 |
| Logging in from the web app (session, interceptor, guards) | 6-8 Dec (#61) | #72-#75 |

If you reach a task and its dependency is not on `main` yet, do the next task that does not depend on it, and
say so in a comment on the blocked issue. Never write a substitute for Hugo's code.

## Shared design decisions (do not change)

- Money: `BigDecimal` in Java, `NUMERIC(19,2)` in SQL, amounts in requests have at most 2 decimals and are > 0.
- Currency: enum `AccountCurrency` (`EUR`, `USD`, `GBP`), stored as `VARCHAR(3)`. Not `CHAR`: Hibernate
  validation expects varchar for enums.
- Enums stored with `@Enumerated(EnumType.STRING)` plus a SQL `CHECK (... IN (...))` with the same values.
- Times: `OffsetDateTime`, column `TIMESTAMPTZ`, creation time with `@CreationTimestamp` and
  `@Column(nullable = false, updatable = false)`, like `Customer.createdAt`.
- Ids: `BIGINT GENERATED BY DEFAULT AS IDENTITY` / `@GeneratedValue(strategy = GenerationType.IDENTITY)`.
  The IBAN is a unique natural key used in URLs; the primary key is still the numeric id.
- Relations: `@ManyToOne(fetch = FetchType.LAZY, optional = false)` + `@JoinColumn(name = "..._id")`, a FK and
  an index in SQL. No `@OneToMany` collections unless a task asks for one.
- Transactions: `org.springframework.transaction.annotation.Transactional` only (never `jakarta.transaction`).
  Reads use `@Transactional(readOnly = true)`.
- Errors: throw the exceptions in `common.exception` (`ResourceNotFoundException` 404,
  `InvalidInputException` 400, `DuplicateResourceException` 409, `BusinessRuleException` 409 once Hugo's
  PR lands). Your own exceptions extend one of them, except the two `ErrorResponseException` ones the specs
  name (insufficient funds 422, idempotency key reused 422). Never build error JSON by hand.
  Already handled, do not catch them yourself: a UNIQUE or foreign key violation becomes 409 (NOT NULL or CHECK
  becomes 500, because it means your validation let bad data through); `ConcurrencyFailureException` (a `@Version`
  mismatch, a deadlock, a lock timeout) becomes 409 "Concurrent update"; a failed `@Valid` becomes 400 with
  `"errors": {"field": "message"}`. Every error has its own `title`: set one on yours too.
- Responses: records in `<module>.dto`, built with a static `from(entity)` like `CustomerResponse`. No entity
  ever leaves a controller. No internal ids, versions or customer data in account/card/transaction responses.
- Migrations: next free number on `origin/main` when you write it (V2, V3... in practice). Never edit a migration
  that is already on `main`; add a new one instead.
- Tests: integration tests with `@SpringBootTest`, `@AutoConfigureMockMvc`,
  `@Import(TestcontainersConfiguration.class)`, like `customer/CustomerRegistrationTest`. Create the customers
  you need through `POST /api/customers` in the test, not through Hugo's repository. Pure logic gets plain
  JUnit tests without Spring.
- Tokens in tests (since v4.1): every request except `POST /api/customers` and the login carries
  `.with(asCustomer(customerId))` or `.with(asAdmin())` from `ghostek.ironvault.common.security.TestTokens`.
  Without one the answer is 401; with another customer's id it is 403 wherever a rule says "that customer".

---

## Phase 0 — today, Tue 1 Dec

### N0 · Set up and read Hugo's first PRs (no issue)
- Run `setup.sh` from the pack (Nico does this), install context7 (see README-NICO).
- `git switch main && git pull`, `./gradlew build` must be green with Docker running.
- Read `PLAN.md`, the skills, and course pages 11, 14, 16, 17, 18, 23, 33.
- Read Hugo's PRs #3 (`fix/customer`) and the next one (`feat/common-errors`) with `gh pr view` and `gh pr diff`,
  and explain them to Nico: the customer contract and the error mappings are what your modules build on.
  Hugo reviews and merges his own PRs; Nico does not need to approve them. Your own PRs still need
  gh0st3k's approval before they merge.
- Do not touch `feature/card` yet: it is the reference for N4.

---

## Phase 1 — Tue 1 to Fri 4 Dec

### N1 · Generate and validate Spanish IBANs
- When: 1-2 Dec. Depends on: nothing, start right away from `main`.
- Branch: `feat/account-iban`
- Issue title: `Generate and validate Spanish IBANs`
- Issue body: `Accounts are identified by a Spanish IBAN. Add a utility that builds an IBAN from the bank code, branch code and an account number, with the Spanish control digits and the ISO 13616 mod-97 check digits, and validates IBANs sent by clients.`
- Read first: course page 16; `customer/DocumentValidator.java` (same style: final class, private constructor,
  static methods, short comments that explain the maths in plain words).

Build `ghostek.ironvault.account.Iban`:
- Constants `COUNTRY = "ES"`, `BANK_CODE = "9999"`, `BRANCH_CODE = "0001"` (comment: fictional bank code).
- `public static String generate(long accountNumber)`: accepts 0 to 9 999 999 999, otherwise
  `IllegalArgumentException`. Account number zero-padded to 10 digits. Spanish control digits (2): the first
  over `"00" + BANK_CODE + BRANCH_CODE`, the second over the 10-digit account number; each one is
  `11 - (sum of digit * weight) % 11` with weights `1, 2, 4, 8, 5, 10, 9, 7, 3, 6`, where 11 becomes 0 and 10
  becomes 1. BBAN = bank + branch + control digits + account (20 digits). IBAN check digits =
  `98 - (BBAN + "142800") mod 97`, two digits. Returns `"ES" + check + BBAN`, 24 characters, no spaces.
- `public static boolean isValid(String iban)`: false for null or blank. Removes spaces, uppercases, must match
  `ES\d{22}`, mod-97 check (move the first 4 characters to the end, letters to numbers A=10 ... Z=35, the
  number mod 97 must be 1; `BigInteger` is fine), and the two Spanish control digits must match.
- `public static String normalize(String iban)`: removes spaces, uppercases, null stays null (used by services
  before looking an IBAN up).

Tests `src/test/java/ghostek/ironvault/account/IbanTest.java`, plain JUnit:
- `generate(1)` returns `ES8099990001450000000001`; `generate(42)` returns `ES8399990001490000000042`;
  `generate(9999999999L)` returns `ES9199990001409999999999`.
- every generated IBAN passes `isValid`.
- `isValid("ES9121000418450200051332")` and `isValid("es91 2100 0418 4502 0005 1332")` are true.
- false for: one digit changed, wrong control digits with a correct mod-97 (build one), a French IBAN, 23 and
  25 characters, letters in the number, null, blank.
- `generate(-1)` and `generate(10_000_000_000L)` throw.

Out of scope: a Bean Validation annotation, other countries, formatting with spaces.
Acceptance: the class has no Spring dependency; all listed tests exist and pass; build green; PR < 200 lines.

### N1b · Tighten the IBAN checks (follow-up of N1, found in review of #13)
- When: right after N1 merges, before or alongside N2 (it touches only `Iban`). Must be on `main` before N7.
- Branch: `fix/account-iban-checks`
- Issue title: `Reject IBAN check digits 00, 01 and 99`
- Issue body: `ISO 13616 check digits go from 02 to 98. 00, 01 and 99 are the same as 97, 98 and 02 modulo 97, so isValid accepts a second spelling of the same IBAN that no bank would issue. Transfers rely on isValid to answer 400 for an invalid IBAN, so these must be rejected. normalize should also remove tabs and newlines from pasted IBANs, not only spaces.`

Two commits, each test first:
- `fix: reject IBAN check digits outside 02-98`: in `isValid`, after the pattern, the two check digits as a number
  must be between 2 and 98. Tests: `ES0099990001410000000085`, `ES0199990001450000000259` and
  `ES9999990001470000000046` are not valid (each passes mod-97 and the control digits, so only the new rule can
  reject them); `generate(85)`, `generate(259)` and `generate(46)` return `ES9799990001410000000085`,
  `ES9899990001450000000259` and `ES0299990001470000000046`, and those are valid.
- `fix: remove any whitespace when normalizing an IBAN`: `normalize` uses `replaceAll("\\s", "")` like
  `DocumentValidator.normalize`. Test: `"es91\t2100\n0418 4502 0005 1332"` normalizes to `ES9121000418450200051332`
  and is valid.

Out of scope: non-breaking spaces, hyphens, anything else in `Iban`.
Acceptance: both commits green on their own; the six IBANs above are tested; PR < 80 lines.

### N2 · Open accounts for customers
- When: 2-3 Dec. Depends on: Hugo's `fix/customer` merged (needs `CustomerService.getById`) and N1 merged.
- Branch: `feat/account-open`
- Issue title: `Open accounts for customers`
- Issue body: `A customer can open checking or savings accounts in EUR, USD or GBP. Each account gets a generated Spanish IBAN, starts with balance 0 and is ACTIVE. Accounts can be read by IBAN and listed per customer.`
- Read first: course pages 11, 14, 18; `customer/` package and `CustomerRegistrationTest`.

Migration `V3__create_accounts_table.sql` (V2 is `customers.closed_at`, #29; if `main` has a V3 by then, take the next free number):
```sql
CREATE SEQUENCE account_number_seq START WITH 1;

CREATE TABLE accounts (
    id          BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    iban        VARCHAR(24)   NOT NULL UNIQUE,
    customer_id BIGINT        NOT NULL REFERENCES customers (id),
    type        VARCHAR(20)   NOT NULL CHECK (type IN ('CHECKING', 'SAVINGS')),
    currency    VARCHAR(3)    NOT NULL CHECK (currency IN ('EUR', 'USD', 'GBP')),
    balance     NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (balance >= 0),
    status      VARCHAR(20)   NOT NULL CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    version     BIGINT        NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ   NOT NULL,
    closed_at   TIMESTAMPTZ
);

CREATE INDEX idx_accounts_customer_id ON accounts (customer_id);
```
(`CHECK (balance >= 0)`: the database itself refuses an overdraft, a second guard behind the service check.)

Code in `ghostek.ironvault.account`:
- Enums: `AccountType` becomes `CHECKING, SAVINGS` (joint accounts would need many owners, out of scope);
  `AccountStatus` becomes `ACTIVE, FROZEN, CLOSED`; `AccountCurrency` stays `EUR, USD, GBP`.
- Entity `Account` replaces the draft: `Long id`, `String iban`, `Customer customer` (`@ManyToOne` LAZY,
  `customer_id`), `AccountType type`, `AccountCurrency currency`, `BigDecimal balance`, `AccountStatus status`,
  `@Version Long version` (comment: optimistic locking for concurrent transfers), `OffsetDateTime createdAt`,
  `OffsetDateTime closedAt`. Lombok `@Getter @Setter @NoArgsConstructor` like `Customer`.
- `AccountRepository extends JpaRepository<Account, Long>`: `Optional<Account> findByIban(String iban)`,
  `List<Account> findByCustomerIdOrderByIdAsc(Long customerId)`,
  `@Query(value = "SELECT nextval('account_number_seq')", nativeQuery = true) long nextAccountNumber();`
- `AccountService`:
  - `AccountResponse open(Long customerId, AccountRequest request)`, `@Transactional`: customer from
    `customerService.getById` (404 if missing); if `customer.isClosed()`, throw
    `BusinessRuleException("Customer " + customerId + " is closed")` (409); number from the sequence, IBAN from
    `Iban.generate`, balance `BigDecimal.ZERO`, status `ACTIVE`.
  - `AccountResponse getByIban(String iban)`, read-only: `Iban.normalize`, 404 if missing.
  - `List<AccountResponse> listByCustomer(Long customerId)`, read-only: 404 if the customer does not exist,
    `[]` if it has no accounts.
  - `Account getEntityByIban(String iban)`: for your own other services (cards, transactions), 404 if missing.
- DTOs in `account.dto`: `AccountRequest(@NotNull AccountType type, @NotNull AccountCurrency currency)` and
  `AccountResponse(String iban, AccountType type, AccountCurrency currency, BigDecimal balance,
  AccountStatus status, OffsetDateTime createdAt)`. Delete the empty draft `AccountCreateRequest`.
- `AccountController` (`@RequestMapping("/api")`):
  - `POST /api/customers/{customerId}/accounts` with `@Valid` body → `201 Created`, header
    `Location: /api/accounts/{iban}` (built with `ServletUriComponentsBuilder`), body `AccountResponse`.
    400 invalid body, 404 unknown customer, 409 closed customer.
  - `GET /api/accounts/{iban}` → 200 or 404.
  - `GET /api/customers/{customerId}/accounts` → 200 list (`[]` when none) or 404 unknown customer.
- Access (since v4.1): put `@PreAuthorize("hasRole('ADMIN') or #customerId.toString() == authentication.name")`
  on the service methods behind `POST` and `GET /api/customers/{customerId}/accounts`. It is the rule of
  `CustomerService.getCustomer` (course page 26); `@EnableMethodSecurity` is already on. Anyone else gets a 403
  problem, even for a customer id that does not exist. `GET /api/accounts/{iban}` stays without a rule until
  N14, because its owner comes from the account and not from the path.
- `src/request.http`: one example per endpoint, with `Authorization: Bearer {{token}}` like Hugo's requests.

Tests `account/AccountApiTest.java` (integration): open → 201, `Location` ends with the IBAN, IBAN passes
`Iban.isValid`, balance 0, status ACTIVE; two accounts get different IBANs; get by IBAN → 200, also with
spaces and lowercase in the URL; unknown IBAN → 404; list → both accounts in order; customer without accounts
→ `[]`; unknown customer on open and on list → 404 (`asAdmin()`); closed customer on open → 409 (close it
first with `DELETE /api/customers/{id}` and `asCustomer(id)` in the test); missing `type` → 400; unknown
currency `"JPY"` → 400; another customer's token on open and on list → 403.

Out of scope: closing (N5), money movements, any security beyond the "Access" rule above.
Acceptance: all endpoints exactly as above; no customer data in responses; build green.

### Later tasks: in their issues

| Task | Issue | Phase | State |
|---|---|---|---|
| N3 · Store account movements in a ledger table | #44 | 1 | ready |
| N4 · Issue debit cards for accounts | #45 | 1 | ready |
| N5 · Close accounts with zero balance | #46 | 2 | ready |
| N6 · Deposit and withdraw money | #47 | 2 | ready |
| N7 · Transfer money between accounts | #48 | 2 | ready |
| N8 · List account transactions with pages, cursor and filters | #49 | 2 | ready |
| N14 · Only your own accounts, cards and movements | #55 | 2 | needs-spec, before #47 |
| N9 · Audit log of completed transfers | #50 | 3 | needs-spec |
| N10 · Standing orders | #51 | 3 | needs-spec |
| N11 · Monthly statements in the background | #52 | 3 | needs-spec |
| N12 · Summary and detail views of accounts | #53 | 3 | needs-spec |
| N13 · MCP server | #54 | 3 | needs-spec |
| Web app: accounts | #72 | 3 | needs-spec |
| Web app: cards | #73 | 3 | needs-spec |
| Web app: deposits, withdrawals and transfers | #74 | 4 | needs-spec |
| Web app: transaction history | #75 | 4 | needs-spec |

Phase 4 also brings Nico's half of the slides, the README sections for Nico's modules and the demo data for
them; the lead opens those issues with #76 and #78.
