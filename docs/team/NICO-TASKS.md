# NICO-TASKS — orders for Nico's sessions

Version 4.2 — 2026-12-02 evening (written by the lead, Hugo)

Changelog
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

How to read this file
- Every task is one GitHub issue, one branch, one PR. Do them in order unless a task says it can run in parallel.
- Names written in `code` (classes, endpoints, columns, JSON fields, status codes) are part of the spec: use
  them exactly. Anything not named is yours to choose inside your module; write it under "Decisions I made".
- "Read first" pages are in `../curso-notas/pages/`. Read them before writing code for the task.
- The lead reviews every PR against this file. Review comments from gh0st3k are part of the orders.
- Rules for everything: skills `ironvault`, `ironvault-worker`, `ironvault-commit`, `ironvault-pr`.

## What Hugo delivers that you depend on

| What | When | You need it for |
|---|---|---|
| PR `fix/customer`: registration by DNI/NIE/passport, `GET /api/customers/{id}`, `201 + Location`, `@Valid`, CI | merged 1 Dec (#3) | N2 (accounts belong to customers) |
| `CustomerService.getById(Long id)` → `Customer` or `ResourceNotFoundException` (404) | merged 1 Dec (#3) | N2 |
| `Customer.isClosed()`: a closed customer keeps its row, with `closedAt` set | merged 2 Dec (#29) | N2 |
| PR `feat/common-errors`: `BusinessRuleException` → 409, `OptimisticLockingFailureException` → 409, `DataIntegrityViolationException` → 409, field errors in the 400 body | merged 1 Dec (#5) | N4 onwards |
| Auth (JWT, roles, `sub` = customer id), `@EnableMethodSecurity`, `TestTokens.asCustomer(id)` / `asAdmin()` for tests | merged 2 Dec (#31, #33, #35) | every endpoint test from N2 on, N14 |
| SSE notifications listening to your `TransferCompleted` | 9-11 Dec | N7 publishes the event |

If you reach a task and its dependency is not on `main` yet, do the next task that does not depend on it, and
say so in the log. Never write a substitute for Hugo's code.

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

### N3 · Store account movements in a ledger table
- When: 3-4 Dec. Depends on: N2 merged.
- Branch: `feat/transaction-ledger`
- Issue title: `Store account movements in a ledger table`
- Issue body: `Every movement of money becomes one row in a transactions ledger with the balance after it, so the history can always be rebuilt and audited. Also brings back Hibernate schema validation now that all entities have tables.`
- Read first: course pages 11 and 23; `jpa-patterns` skill.

Migration `V<next>__create_transactions_table.sql`:
```sql
CREATE TABLE transactions (
    id                BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    account_id        BIGINT        NOT NULL REFERENCES accounts (id),
    type              VARCHAR(30)   NOT NULL CHECK (type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER_IN',
                                                             'TRANSFER_OUT', 'CARD_PAYMENT', 'AUTOMATED_PAYMENT')),
    amount            NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    balance_after     NUMERIC(19,2) NOT NULL,
    currency          VARCHAR(3)    NOT NULL,
    counterparty_iban VARCHAR(34),
    description       VARCHAR(255),
    transfer_id       BIGINT,
    created_at        TIMESTAMPTZ   NOT NULL
);

CREATE INDEX idx_transactions_account_id_id ON transactions (account_id, id DESC);
```
(`amount` is always positive; the type says the direction. `transfer_id` gets its FK in N7.)

Code in `ghostek.ironvault.transaction`:
- `TransactionType`: `DEPOSIT, WITHDRAWAL, TRANSFER_IN, TRANSFER_OUT, CARD_PAYMENT, AUTOMATED_PAYMENT`, with a
  method `boolean isDebit()` (true for WITHDRAWAL, TRANSFER_OUT, CARD_PAYMENT, AUTOMATED_PAYMENT).
- Entity `Transaction` replaces the draft: `Long id`, `Account account` (`@ManyToOne` LAZY, `account_id`),
  `TransactionType type`, `BigDecimal amount`, `BigDecimal balanceAfter`, `AccountCurrency currency`,
  `String counterpartyIban`, `String description`, `Long transferId`, `OffsetDateTime createdAt`.
- Delete the drafts that no longer fit: `TransactionStatus`, the `transfer` method and DTOs with `int` amounts
  (`TransferRequest`, `TransferResponse`) and the empty request classes in `transaction.dto`. Keep
  `InsufficientFundsException` (it gets its body in N6).
- `TransactionService` stays with only what compiles cleanly (it gets methods in N6).
- Last commit of the task: in `application.properties` set `spring.jpa.hibernate.ddl-auto=validate`,
  replacing Hugo's temporary `none` and its comment, with the comment
  `# validate: at startup Hibernate checks every entity against the tables Flyway created`.
  The context test proves the mapping matches. If validation fails, fix the mapping or the migration, never
  go back to `none`.

Tests `transaction/TransactionLedgerTest.java` (integration): save a movement for a real account and read it
back with amount and balance scale 2; the database rejects `amount = 0` and `amount < 0`
(`JdbcTemplate` insert → `DataIntegrityViolationException`); `isDebit()` unit cases.

Out of scope: endpoints (N6, N7, N8).
Acceptance: `ddl-auto=validate` on and the build green; no `int` money left anywhere; build green.

### N4 · Issue debit cards for accounts
- When: 4 Dec. Depends on: N2 merged and Hugo's `feat/common-errors` merged (`BusinessRuleException`).
  Can run before N3 if N3 is blocked.
- Branch: `feat/card-issue` (a fresh branch from `main`; use `origin/feature/card` only as a reference)
- Issue title: `Issue debit cards for accounts`
- Issue body: `Customers can get debit cards linked to an active account. Card numbers are generated with a valid Luhn check digit and are never shown in full. Cards can be blocked, unblocked and cancelled.`
- Read first: course pages 18 and 19 (`@JsonFormat`); the old branch: `git show origin/feature/card --stat`.

Migration `V<next>__create_cards_table.sql`:
```sql
CREATE TABLE cards (
    id          BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    account_id  BIGINT        NOT NULL REFERENCES accounts (id),
    number      VARCHAR(16)   NOT NULL UNIQUE,
    expiry_date DATE          NOT NULL,
    type        VARCHAR(10)   NOT NULL CHECK (type IN ('DEBIT')),
    status      VARCHAR(20)   NOT NULL CHECK (status IN ('ACTIVE', 'BLOCKED', 'CANCELLED')),
    daily_limit NUMERIC(19,2) NOT NULL DEFAULT 1000.00,
    created_at  TIMESTAMPTZ   NOT NULL
);

CREATE INDEX idx_cards_account_id ON cards (account_id);
```

Code in `ghostek.ironvault.card`:
- `CardNumbers` utility (final, static, no Spring): `String generate()` 16 digits = prefix `999999` + 9 random
  digits from `SecureRandom` + Luhn check digit; `boolean isValid(String)` (Luhn); `String mask(String)` →
  `**** **** **** 1234`.
- Enums: `CardType` = `DEBIT` (fixes the old `DEBT`); `CardStatus` = `ACTIVE, BLOCKED, CANCELLED`.
- Entity `Card`: `Long id`, `Account account` (LAZY), `String number`, `LocalDate expiryDate` (last day of the
  month, 4 years after issue), `CardType type`, `CardStatus status`, `BigDecimal dailyLimit`,
  `OffsetDateTime createdAt`. Comment on `number`: a real bank would encrypt it; we never return it.
- Never generate, store or return a CVV.
- `CardService`: `issue(String iban)` (account must be `ACTIVE`, otherwise `BusinessRuleException`; retry the
  number if `existsByNumber` says it is taken), `getById(Long id)`, `listByAccount(String iban)`,
  `changeStatus(Long id, CardStatus newStatus)`. Allowed changes: ACTIVE→BLOCKED, BLOCKED→ACTIVE,
  ACTIVE or BLOCKED→CANCELLED. Same status → no change, 200. Anything from CANCELLED → `BusinessRuleException`.
- DTOs: `CardResponse(Long id, String maskedNumber, @JsonFormat(pattern = "MM/yy") YearMonth expiry,
  CardType type, CardStatus status, BigDecimal dailyLimit, String accountIban)` and
  `CardStatusRequest(@NotNull CardStatus status)`.
- `CardController`:
  - `POST /api/accounts/{iban}/cards` (no body) → 201, `Location: /api/cards/{id}`, body `CardResponse`.
    404 unknown account, 409 account not ACTIVE.
  - `GET /api/cards/{id}` → 200 or 404. `GET /api/accounts/{iban}/cards` → 200 list.
  - `PUT /api/cards/{id}/status` with `@Valid CardStatusRequest` → 200 `CardResponse`; 409 forbidden change;
    400 unknown status value.
- `src/request.http`: examples.

Tests: `CardNumbersTest` (16 digits, Luhn valid, known Luhn-valid and invalid numbers, mask);
`CardApiTest` (issue → 201 with masked number, and the response body never contains the stored full number;
list; every allowed and forbidden status change; frozen account → 409, set FROZEN through
`AccountRepository` in the test since closing comes later; unknown account and card → 404).

After merge: ask Nico whether to delete the old remote branch `feature/card` (outward action).
Acceptance: no full number or CVV in any response or log; build green.

---

## Phase 2 — Sat 5 to Tue 8 Dec

### N5 · Close accounts
- When: 5 Dec. Depends on: N4 merged.
- Branch: `feat/account-close`. Issue title: `Close accounts with zero balance`
- Issue body: `A customer can close an account only when its balance is zero. Closing keeps the account for history, cancels its cards and blocks any new movement.`
- `DELETE /api/accounts/{iban}` → 204. Balance not zero → 409 `BusinessRuleException`. Already closed → 204
  (DELETE is idempotent). Sets `status = CLOSED`, `closedAt`, and cancels the account's cards in the same
  `@Transactional` method. A closed account still answers `GET` with status `CLOSED`.
- Tests: close → 204 then GET shows CLOSED and cards CANCELLED; non-zero balance → 409 and nothing changed
  (set the balance through the repository in the test); unknown → 404; second DELETE → 204.

### N6 · Deposits and withdrawals
- When: 5-6 Dec. Depends on: N3 and N5 merged, Hugo's `feat/common-errors` merged.
- Branch: `feat/transaction-cash`. Issue title: `Deposit and withdraw money`
- Issue body: `Deposits and withdrawals change the balance and write a ledger row in one transaction. A withdrawal never leaves the balance below zero, and only active accounts can move money.`
- Read first: course pages 18 and 23.
- `InsufficientFundsException extends ErrorResponseException` with status 422
  (`HttpStatus.UNPROCESSABLE_CONTENT`, the RFC 9110 name of the course's `UNPROCESSABLE_ENTITY`), title
  `Insufficient funds`, and a `balance` property with the current balance, built like the course's
  `SaldoInsuficienteException` on page 17. Replace the empty draft class.
- `MovementRequest(@NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal amount,
  @Size(max = 255) String description)`.
- `TransactionResponse(Long id, TransactionType type, BigDecimal amount, BigDecimal balanceAfter,
  AccountCurrency currency, String counterpartyIban, String description, OffsetDateTime createdAt)`.
- `POST /api/accounts/{iban}/deposits` and `POST /api/accounts/{iban}/withdrawals` → 201,
  `Location: /api/transactions/{id}`, body `TransactionResponse`. Account not ACTIVE → 409. Insufficient
  funds → 422. Bad amount → 400. Unknown account → 404.
- `GET /api/transactions/{id}` → 200 or 404.
- Service: one `@Transactional` method per operation: load the account, check status and funds, change the
  balance, save the ledger row with `balanceAfter`. `@Version` on `Account` protects concurrent updates.
- Tests: deposit and withdrawal change balance and write one row each; withdrawal above balance → 422 with
  balance unchanged and no row; frozen and closed account → 409; amounts `0`, `-1`, `1.001` → 400;
  `GET /api/transactions/{id}` works.

### N7 · Transfers with idempotency
- When: 6-7 Dec. Depends on: N6 merged.
- Branch: `feat/transaction-transfer`. Issue title: `Transfer money between accounts`
- Issue body: `Transfers move money between two accounts atomically, protect against double submission with an Idempotency-Key header, use optimistic locking for concurrent transfers, and publish a TransferCompleted event after commit.`
- Read first: course pages 18, 23 and 24.
- Migration `V<next>__create_transfers_table.sql`:
```sql
CREATE TABLE transfers (
    id              BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    idempotency_key UUID          NOT NULL UNIQUE,
    from_account_id BIGINT        NOT NULL REFERENCES accounts (id),
    to_account_id   BIGINT        NOT NULL REFERENCES accounts (id),
    amount          NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    currency        VARCHAR(3)    NOT NULL,
    description     VARCHAR(255),
    created_at      TIMESTAMPTZ   NOT NULL,
    CHECK (from_account_id <> to_account_id)
);

ALTER TABLE transactions
    ADD CONSTRAINT fk_transactions_transfer FOREIGN KEY (transfer_id) REFERENCES transfers (id);
```
- Entity `Transfer`, repository with `findByIdempotencyKey(UUID key)`.
- `TransferRequest(@NotBlank String fromIban, @NotBlank String toIban, @NotNull @Positive
  @Digits(integer = 17, fraction = 2) BigDecimal amount, @Size(max = 255) String description)`;
  `TransferResponse(Long id, String fromIban, String toIban, BigDecimal amount, AccountCurrency currency,
  String description, OffsetDateTime createdAt)`.
- `POST /api/transfers` with required header `Idempotency-Key` (a UUID):
  - success → 201, `Location: /api/transfers/{id}`, body `TransferResponse`
  - same key and same from, to and amount again → the same 201 response for the original transfer, no new movement
  - same key with a different from, to or amount → 422 Unprocessable Content, thrown as
    `IdempotencyKeyReusedException extends ErrorResponseException` (the base `ResponseEntityExceptionHandler`
    already turns an `ErrorResponseException` into a ProblemDetail; check the 422 constant name in Spring 7's
    `HttpStatus` before using it)
  - missing header or not a UUID → 400; invalid IBAN (`Iban.isValid`) or from = to → 400
  - unknown account → 404; account not ACTIVE or different currencies → 409; insufficient funds → 422
- `GET /api/transfers/{id}` → 200 or 404.
- Service, one `@Transactional` method: debit row `TRANSFER_OUT` on the source, credit row `TRANSFER_IN` on the
  target, both with `counterpartyIban`, `balanceAfter` and `transferId`.
- Event (contract with Hugo, exactly this record, file `transaction/TransferCompleted.java`):
  `public record TransferCompleted(Long transferId, String fromIban, String toIban, Long fromCustomerId,
  Long toCustomerId, BigDecimal amount, AccountCurrency currency, OffsetDateTime completedAt)`, published with
  `ApplicationEventPublisher.publishEvent` inside the transfer transaction. Listeners use
  `@TransactionalEventListener(phase = AFTER_COMMIT)`, so a rolled-back transfer announces nothing.
- Tests: happy path (both balances and both rows); idempotent replay moves money once; key reused with another
  amount → 422; missing header → 400; insufficient funds → 422 and nothing changed; same account → 400;
  currency mismatch → 409; event published once after commit and not on failure (`@RecordApplicationEvents`
  or a test listener); **concurrency**: an account with 100.00, ten parallel transfers of 20.00 with different
  keys (`ExecutorService` + `CountDownLatch`): the balance never goes below 0, money is conserved
  (source + target total unchanged), and every request got 201, 409 or 422, never 500.

### N8 · Transaction history: pages, cursor and filters
- When: 7-8 Dec. Depends on: N6 merged (can run in parallel with N7).
- Branch: `feat/transaction-history`. Issue title: `List account transactions with pages, cursor and filters`
- Issue body: `Account history with classic page-based pagination and Query by Example filters, plus a cursor-based feed for infinite scrolling, as in the course.`
- Read first: course pages 12 and 13 (follow them closely).
- `GET /api/accounts/{iban}/transactions?page=0&size=20&type=DEPOSIT&description=rent`:
  - `Pageable` with `@PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC)`, size max 100.
  - filters with Query by Example as on page 12: a probe `Transaction` with the account and the given
    `type`/`description`, `ExampleMatcher.matching().withIgnoreNullValues()` and `description` as
    contains + ignore case. Repository `findAll(Example, Pageable)`.
  - the service returns `Page<TransactionResponse>`; the controller returns `new PagedModel<>(page)`
    (comment: Spring Data's stable JSON for a page instead of serialising `PageImpl` directly).
- `GET /api/accounts/{iban}/transactions/feed?cursor=<id>&limit=20`: newest first, response exactly as on
  page 13: `{"data": [...], "nextCursor": <id or null>}` as a record `TransactionFeed(List<TransactionResponse>
  data, Long nextCursor)`. The cursor is the last transaction `id` (comment: the course allows any unique,
  sortable field; ids grow with creation time and never tie, unlike two movements created in the same
  instant). `limit` 1 to 100, default 20. `nextCursor` is null on the last page.
- Unknown account → 404. No movements → 200 with an empty page / `data: []`.
- Tests: 25 deposits → page size 10 has 10 items and 25 in total; type filter; description contains with
  another case; the cursor walk returns all 25 exactly once in order and ends with `nextCursor: null`; limit
  0 and 101 → 400; unknown account → 404; empty account → 200.

---

## Phase 3 — Wed 9 to Sat 12 Dec (outline, refined in v2 before 9 Dec)

Do not start phase 3 before v2 of this file arrives, unless Nico says so.

- N9 · Audit log: `@Async @TransactionalEventListener(phase = AFTER_COMMIT)` listener for `TransferCompleted`
  (course page 24) writing an `audit_log` row.
- N10 · Standing orders: `/api/accounts/{iban}/standing-orders`, executed by `@Scheduled` (course page 20)
  through the transfer service, with an idempotency key derived from order id + date.
- N11 · Monthly statements: `@Async` + `CompletableFuture` generation (course page 20),
  `POST /api/accounts/{iban}/statements?month=2026-11` → 202 + `Location`.
- N12 · `@JsonView` summary/detail for accounts (course page 19).
- N13 · MCP server: `get_balance`, `list_recent_transactions` with `@McpTool`/`@McpToolParam` (course page 28).
  The dependency is not on the course page: confirm it with the docs and the Boot 4.1 BOM; if it does not
  resolve, stop and ask.
- N14 · Ownership: Hugo's auth is on `main` (v4.1). `@PreAuthorize` on the rest of your endpoints so a
  customer only sees their own accounts, cards and transactions (course page 26). The `{customerId}` routes
  already have it from N2; the IBAN and card routes need the owner from the account (details in v5).

## Phase 4 — Sun 13 to Tue 15 Dec (details in a later version)

Feature freeze Sun 14 evening. SPA pages for accounts, cards, transfers and history; Nico's half of the slides;
README section for Nico's modules; demo data.
