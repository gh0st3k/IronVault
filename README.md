# IronVault

A simulated online banking REST API built with Spring Boot, and the web app that uses it, for the course
Enxeñaría de Servizos (Universidade de Santiago de Compostela, 2026/27).

Customers register, log in, open accounts, get debit cards, deposit, withdraw and transfer money, set up
standing orders that the bank pays every month, read their history page by page and see a transfer arrive the
moment it happens. An administrator can see every customer, freeze an account and read the audit log of
completed transfers.

## Stack

- Java 25, Spring Boot 4.1 (Spring MVC, Spring Data JPA with Hibernate 7, Bean Validation, Spring Security
  as an OAuth2 resource server)
- PostgreSQL 18 with Flyway migrations
- Argon2id password hashing (Bouncy Castle)
- OpenAPI description with springdoc, shown in Swagger UI and Scalar
- MCP server with Spring AI: four read-only tools for agents
- gRPC server with Spring gRPC: the balance of an account, with the same token and rules as REST
- Web app: Angular 22 with Angular Material, in English, Spanish and Galician, tested with Vitest
- Tests with JUnit 5, MockMvc and Testcontainers
- Docker Compose runs everything; GitHub Actions builds and tests every pull request

## Architecture

```mermaid
---
title: Who calls whom
---
flowchart LR
    subgraph clients["Clients"]
        direction TB
        agent["MCP client<br/>an agent"]
        grpcclient["gRPC client<br/>another service"]
        web["Web app<br/>Angular, behind nginx"]
    end
    subgraph api["Spring Boot API"]
        auth["auth<br/>login, refresh, logout"]
        customer["customer"]
        account["account"]
        card["card"]
        transaction["transaction<br/>deposits, withdrawals,<br/>transfers, history"]
        notification["notification"]
        statement["statement<br/>monthly, in the background"]
        exchange["exchange<br/>rates, retries, cache"]
        audit["audit<br/>log of transfers"]
        standingorder["standingorder<br/>monthly payments,<br/>on a schedule"]
        mcp["mcp<br/>tools for agents"]
        grpc["grpc<br/>binary calls"]
    end
    db[("PostgreSQL")]
    provider["Rate provider<br/>(a mock for now)"]

    web -->|REST + Bearer token| api
    agent -->|JSON-RPC + Bearer token| mcp
    mcp -->|AccountService| account
    mcp -->|TransactionService| transaction
    grpcclient -->|Protobuf + Bearer token| grpc
    grpc -->|AccountService| account
    auth -->|CustomerService| customer
    account -->|CustomerService| customer
    customer -.->|CustomerAccounts| account
    card -->|AccountService| account
    account -.->|AccountClosed| card
    transaction -->|AccountService| account
    transaction -.->|TransferCompleted, after commit| notification
    transaction -.->|TransferCompleted, after commit| audit
    notification -.->|Server-Sent Events| web
    statement -->|ledger of the month| transaction
    standingorder -->|TransferService| transaction
    standingorder -->|AccountService| account
    exchange -->|retries, at most 5 at once| provider
    exchange -->|AccountService| account
    api --> db
```

Each package under `ghostek.ironvault` is one module with its own controller, service, repository, entities
and DTOs. A module never touches another module's repository: it asks that module's service (the solid
arrows), and only the entities and enums are shared, so a card can point to its account. The dashed arrows
are looser links:

- `customer` refuses to close a customer who still has open accounts, but it cannot depend on `account`,
  which already depends on it. So `customer` declares the interface `CustomerAccounts` and `account`
  implements it (`OpenAccountsCheck`).
- Closing an account publishes `AccountClosed`. `card` and `standingorder` listen with `@EventListener` and
  cancel the account's cards and its standing orders in the same transaction (course page 24).
- A transfer publishes `TransferCompleted`. `notification` listens with
  `@TransactionalEventListener(AFTER_COMMIT)`, so a transfer that rolls back is never announced, and sends it
  down the open `SseEmitter` streams of both customers (pages 24 and 28).
- `audit` listens to the same event, also after the commit, and writes one line per transfer to the audit
  log. Its listener is `@Async`, so the transfer does not wait for it, and it saves in a transaction of its
  own (`REQUIRES_NEW`), because the transfer's has already ended (pages 20 and 24).
- `statement` builds a monthly statement on another thread: the request saves it as `PENDING` and answers
  `202 Accepted` with its `Location`, and an `@Async` method adds up the month's ledger and marks it `READY`
  (pages 18 and 20). Until then its figures have no value, and `@JsonInclude(NON_NULL)` leaves them out of
  the answer (page 19).
- `standingorder` pays each order on its day without anyone calling the API. A `@Scheduled` job finds the
  orders that are due and makes a normal transfer for each through `TransferService`, so the balances, the
  ledger, the notification and the audit log work as for any other transfer. The job has no logged-in user,
  so it runs each payment as the order's owner, and it makes the `Idempotency-Key` from the order and its
  date: a run repeated for the same date pays once. Each order has its own transactions, so one that fails
  (no funds, a closed account) is marked `FAILED` and the rest go on. The cron is a property: every minute
  here, so a payment can be seen happening, where a real bank would run it once a day (pages 20 and 28).
- `exchange` reads rates from a provider that is slow and fails now and then (a mock in this version).
  `@Retryable` tries again with growing delays, `@ConcurrencyLimit` keeps at most five calls at once, and
  `@Cacheable` keeps each answer for a minute in Caffeine, and with `sync = true` the requests that find the
  cache empty at the same moment wait for one call instead of each making its own. If the provider still
  fails, the client gets a `503` with `Retry-After` instead of a `500` (pages 22 and 29). The same module
  adds up a customer's accounts in one currency: it reads them through `AccountService` and converts with
  those cached rates.
- `mcp` is one more way in, for a client that is an agent instead of a browser (page 28). Spring AI's MCP
  server answers JSON-RPC at `/mcp` and offers four tools: `list_accounts`, `get_balance`,
  `list_recent_transactions` and `list_cards`. Each has a description in plain words, which in MCP is part of
  the contract: it is what the agent reads to decide when to call the tool. The tools call `AccountService`,
  `TransactionService` and `CardService` as the controllers do, and `/mcp` goes through the same security
  filter chain, so the caller's token and `@PreAuthorize` decide what an agent may read. Every tool only
  reads: nothing an agent can call moves money.
- `grpc` is one more way in, for another service that wants binary calls instead of JSON (page 28). The contract
  is `src/main/proto/bank.proto`, written first: one call, `BankService/GetBalance`, which answers the IBAN,
  the balance as a string with two decimals (Protobuf has no decimal type, and a double would lose cents) and
  the currency. `protoc` makes the Java classes at build time, and they are never committed. `BankGrpcService`
  is an adapter over `AccountService.getByIban`, like the controllers and the MCP tools. The server listens on
  port 9090, in plain text like the REST API. The client sends the same access token as for REST, as
  `authorization: Bearer <token>` in the metadata of the call. Spring gRPC's `GrpcSecurity` decodes it with the
  application's own `JwtDecoder` and roles converter and fills the `SecurityContextHolder`, so `@PreAuthorize`
  decides for a gRPC client as for a browser. The errors become status codes: no token or a bad one is
  `UNAUTHENTICATED`, another customer's account `PERMISSION_DENIED`, an unknown IBAN `NOT_FOUND` and anything
  else `INTERNAL` without details. Reflection and health answer without a token, so a client such as `grpcurl`
  can find the contract by itself.

`common` holds what every module shares: error handling, the security configuration, the OpenAPI setup, the
JSON Patch utility and the rate limiting filter. `demo` fills a demo database through the same services the API uses.

**Security.** Every request carries its own access token, a JWT signed with HS256 by `NimbusJwtEncoder` that
lasts 15 minutes. Spring's OAuth2 resource server checks it, so there is no hand-written filter (page 26). The
token's `sub` is the customer id, and its `roles` claim becomes `ROLE_CUSTOMER` or `ROLE_ADMIN`. Who may do
what is written on the service methods with `@PreAuthorize`: a customer reaches only their own records, an
admin reaches all of them.

**Transactions.** Writes run in `@Transactional` service methods (page 23). A transfer changes both balances,
stores the transfer and both ledger rows and publishes its event in one transaction. `@Version` on the account
turns two changes at the same time into a `409` instead of a lost update. The `Idempotency-Key` header makes
a retried transfer return the first one instead of moving the money twice.

**Errors.** One `GlobalExceptionHandler` answers every error as an RFC 9457 problem
(`application/problem+json`), with each invalid field listed in `errors` (page 17). A missing or bad token
(`401`) and a forbidden action (`403`) come in the same format from `SecurityProblemHandler`.

## Run it

### Everything with one command

With only Docker installed:

```
docker compose --profile app up --build
```

This starts PostgreSQL, the API with the demo data (see below) and the web app. Open http://localhost:4200
and log in as a demo customer, or as the admin `admin@ironvault.example` / `IronVault-Admin-26`. The API
itself answers on http://localhost:8080. These secrets are demo defaults for one machine; anywhere else, set
`JWT_SECRET`, `ADMIN_EMAIL` and `ADMIN_PASSWORD` in a `.env` file next to `compose.yaml`. If 8080, 9090 or 4200
are taken, set `API_PORT`, `GRPC_PORT` or `WEB_PORT` there too. `docker compose --profile app down -v` stops everything
and deletes the data.

### For development

You need JDK 25 and Docker running.

```
./gradlew bootRun
```

Spring Boot starts the PostgreSQL container from `compose.yaml` by itself, applies the migrations and serves
the API on http://localhost:8080. Stopping the app stops the container too.

The key that signs the access tokens comes from the `JWT_SECRET` environment variable (at least 32 bytes).
`bootRun` and the tests set a development key themselves; anything else, an IDE run configuration or the
packaged jar, needs `JWT_SECRET` set or the application refuses to start.

The administrator is not a customer: its login comes from `ADMIN_EMAIL` and `ADMIN_PASSWORD`, set the same way
(`bootRun` and the tests use `admin@ironvault.example` / `development-only-admin-password` unless the
variables are already set). A blank email or a password under 12 characters stops the application at startup.
Nobody can register or change their email to the admin's; pick one no customer already has, because the admin
is checked first and that customer could no longer log in.

The web app needs Node.js 26 (the version CI and the Docker image use). With the API running, in another
terminal:

```
cd frontend
npm ci
npm start
```

It serves on http://localhost:4200 and sends every `/api` request to the API on 8080 (`proxy.conf.json`), so
the browser sees a single origin, as it does behind nginx in Docker Compose.

### Demo data

With the `demo` profile the application starts from a bank that looks used: three customers, five accounts,
two cards and a month of deposits, withdrawals and transfers, made through the same services as the API.
It is loaded once; later starts keep it. It goes only into an empty database: if the database already has
other customers, the API starts without the demo data and logs a warning, and
`docker compose --profile app down -v` starts again from an empty one.

```
./gradlew bootRun --args='--spring.profiles.active=demo'
```

| Customer | Email | Password |
|---|---|---|
| Ana García López | `ana@ironvault.example` | `IronVault-Demo-26` |
| Bruno Costa | `bruno@ironvault.example` | `IronVault-Demo-26` |
| Carla Méndez Rivas | `carla@ironvault.example` | `IronVault-Demo-26` |

These logins exist only with the demo profile, on a demo database.

- Example requests: `src/request.http` (IntelliJ HTTP client)
- API docs: http://localhost:8080/swagger-ui.html (Swagger UI) and http://localhost:8080/scalar (Scalar)
- Health: http://localhost:8080/actuator/health

### Signing in with Keycloak (optional)

IronVault issues its own tokens: the API checks the password and signs an HS256 token. A bank usually keeps
passwords in one identity provider and every API only checks the tokens it issues (course page 27). The
`keycloak` profile adds that as a second issuer, and nothing else changes: the services and their
`@PreAuthorize` rules are the same, and our own login keeps working next to it.

```
SPRING_PROFILES_ACTIVE=demo,keycloak docker compose --profile app --profile keycloak up --build
```

This also starts Keycloak 26 on http://localhost:8180 with the realm `ironvault` imported from
`keycloak/ironvault-realm.json`: the roles `CUSTOMER` and `ADMIN`, the client `ironvault-cli`, and two demo
users, `ana` / `IronVault-Demo-26` (customer 1, a `CUSTOMER`) and `bank-admin` / `IronVault-Admin-26` (an
`ADMIN`). The admin console uses `admin` / `admin` (`KEYCLOAK_ADMIN` and `KEYCLOAK_ADMIN_PASSWORD` change them).
All of these are demo values for one machine. Step H7 of `docs/demo.md` gets Ana's token with `curl` and reads
her account and Bruno's.

How the API decides: the resource server reads the `iss` of the token and picks the check. Our issuer goes to the
HS256 decoder; the Keycloak issuer (`app.keycloak.issuer`) goes to an RS256 decoder that takes the public keys
from `app.keycloak.jwk-set-uri`, and requires the issuer, the expiry and the audience `ironvault-api`. Any other
issuer is `401`. The roles come from `realm_access.roles` and the name of the user is the `customer_id` claim, so
`authentication.getName()` is the customer id as with our tokens. A token with no `customer_id` that is not an
administrator's is refused. The issuer and the keys address are two properties because the API in a container
reaches Keycloak as `keycloak:8180`, while a client on the host, and so the `iss`, say `localhost:8180`.

The client `ironvault-cli` allows the password grant (`curl` and the demo). A web app would use the
Authorization Code flow with PKCE, which the client allows too; the web app here does not sign in through
Keycloak, and refresh tokens from Keycloak are not used. The own login stays the default because the demo needs
nothing but Docker and one `docker compose --profile app up`: no second server to start, no realm to import.

## Test it

```
./gradlew build
```

Docker must be running: the integration tests start their own PostgreSQL 18 with Testcontainers.

The web app has its own tests (Vitest) and build:

```
cd frontend
npm test -- --watch=false
npm run build
```

## API

One row per endpoint with its main answers. Scalar (http://localhost:8080/scalar) lists every answer with
its body, and `src/request.http` has a request for each.

| Method | Path | Answers |
|---|---|---|
| `POST` | `/api/customers` | `201 Created` + `Location`, `400` invalid data or under 18, `409` document or email already registered. A new customer also gets a EUR current account with a welcome credit of 1,000.00 (`app.welcome-credit.amount`, 0 turns it off) |
| `GET` | `/api/customers?page=0&size=20` | Admin only (`403` for a customer). `200` with one page ordered by id (`content` + `page` totals), at most 100 per page; a `sort` parameter is ignored |
| `GET` | `/api/customers/{id}` | The customer themselves or an admin. `200` with the whole record except the password (document, names, birth date, email, phone, address, and `closedAt`, null while active), or `404` |
| `PATCH` | `/api/customers/{id}` | The customer themselves or an admin. JSON Patch (`application/json-patch+json`) on `/email`, `/phone`, `/address`: `204`, `400` malformed patch, `404`, `409` failed `test`, email of another customer or closed customer, `415` other media type, `422` other path or invalid result |
| `DELETE` | `/api/customers/{id}` | The customer themselves or an admin. `204`, also when already closed (the first closing date is kept); the customer stays as a record with `closedAt`, and its document and email stay taken, so registering them again is `409`; `409` while the customer still has open accounts; `404` |
| `POST` | `/api/auth/login` | `{email, password}` → `200` with `{accessToken, tokenType: "Bearer", expiresIn: 900}` (JWT: `sub` = customer id, or `admin` for the administrator, and `roles`); `401` wrong email or password or closed customer (one message for all); `400` blank field. Also sets the `refresh_token` cookie (below) |
| `POST` | `/api/auth/refresh` | No access token, only the `refresh_token` cookie. `200` with a new access token and a new cookie; the cookie sent is used up. `401` "Session ended" when the cookie is missing, unknown, expired, already used (then every token of that login is revoked) or the customer was closed |
| `POST` | `/api/auth/logout` | Revokes every refresh token of that login and clears the cookie. `204`, also without a cookie |
| `POST` | `/api/customers/{id}/accounts` | The customer themselves or an admin. `{type, currency}` (`CHECKING` or `SAVINGS`; `EUR`, `USD` or `GBP`) → `201` + `Location` `/api/accounts/{iban}`, with a new IBAN and a zero balance; `400` missing field; `409` closed customer; `404` unknown customer for an admin |
| `GET` | `/api/customers/{id}/accounts` | The customer themselves or an admin. `200` with the list, `[]` when there is none |
| `GET` | `/api/accounts?status=&type=&currency=&page=0&size=20` | Admin only (a customer gets `403`). Every account of the bank, closed ones too, filtered by `status`, `type` and `currency` when given (Query by Example), by `id`, 20 per page: `200` with `{content, page}`, each account with all its fields. The same in `1.0` and `2.0`. `400` for a value that does not exist |
| `GET` | `/api/account-totals` | Admin only (a customer gets `403`). `200` with one element per currency the bank holds, in code order: `{currency, accounts, total}`, the active and frozen accounts counted and their balances added up by the database; closed accounts are left out. `[]` when there is none. Kept a minute in a cache (`@Cacheable`), which opening, closing or changing the status of an account empties; after a deposit, a withdrawal or a transfer a total can be up to a minute old. The same in `1.0` and `2.0` |
| `GET` | `/api/accounts/{iban}` | The owner or an admin. `200`; another customer gets `403`, also for an IBAN that does not exist; an admin gets `404`. The one endpoint with two versions: see [API versions](#api-versions) |
| `DELETE` | `/api/accounts/{iban}` | The owner or an admin. `204`, also when already closed; `409` while the balance is not zero, and while the account is frozen: an administrator unfreezes it first. The account stays as `CLOSED`, and its cards and its standing orders are cancelled |
| `PUT` | `/api/accounts/{iban}/status` | Admin only (the owner gets `403` too). `{status}`: `FROZEN` or `ACTIVE` → `200` with the account, also for the same status again. A frozen account keeps its balance and refuses deposits, withdrawals, transfers in and out and new cards with `409` until it is active again. `400` for `CLOSED` (closing is the `DELETE`) or an unknown status; `404` unknown IBAN; `409` on a closed account |
| `POST` | `/api/accounts/{iban}/cards` | The owner or an admin. No body: `201` + `Location` with a debit card that shows only the last four digits of its number; `409` account not active |
| `GET` | `/api/accounts/{iban}/cards` | The owner or an admin. `200` with the list, `[]` when there is none. Two versions: see [API versions](#api-versions) |
| `GET` | `/api/customers/{customerId}/cards` | The customer themselves or an admin. `200` with every card of every account of the customer, in `id` order, cancelled ones too, each with its `status` and `accountIban`; numbers masked; `[]` without cards. Another customer `403`; an admin `404` for an unknown customer. Two versions: see [API versions](#api-versions) |
| `GET` | `/api/cards?status=&type=&page=0&size=20` | Admin only (a customer gets `403`). Every card of the bank, filtered by `status` and `type` when given (Query by Example), by `id`, 20 per page: `200` with `{content, page}`; numbers masked. `400` for a status or type that does not exist |
| `GET` | `/api/cards/{id}` | The owner of its account or an admin. `200`; another customer gets `403`, an admin `404` for an unknown id. The answer carries an `ETag` (the card's version) and `Cache-Control: private, no-cache`; sent back in `If-None-Match`, the answer is `304` with no body while the card has not changed. Two versions: see [API versions](#api-versions) |
| `PUT` | `/api/cards/{id}/status` | The owner or an admin. `{status}`: `ACTIVE` and `BLOCKED` go back and forth, `CANCELLED` is final. `200`, also for the same status again; `409` to leave `CANCELLED`; `400` unknown status. Every night at 03:30 a job cancels the cards whose expiry date has passed, blocked ones too |
| `PATCH` | `/api/cards/{id}` | The owner or an admin. JSON Patch (`application/json-patch+json`, otherwise `415`) on `/dailyLimit` only, from `1.00` to `5000.00` with two decimals at most: `204`. `422` for another path (the status has its own endpoint), a value in quotes, a removed limit or one out of range; `409` for a failed `test` or a cancelled card; another customer `403`, an admin `404` for an unknown id |
| `GET` | `/api/cards/{id}/daily-limit` | The owner of its account or an admin. `200` with `{cardId, dailyLimit, paidToday, left, currency, day}`: what the card paid since the start of today in UTC and what it can still pay, the same numbers a payment checks; `left` is `0.00` when the limit was lowered under what was paid. Any status answers. Unknown card: `403` for a customer, `404` for an admin |
| `POST` | `/api/cards/{id}/payments` | The owner only (an admin gets `403`). `{amount, merchant}` → `201` + `Location` `/api/cards/{id}/payments/{paymentId}` with `{id, cardId, amount, currency, merchant, transactionId, createdAt}`; the money leaves the account as a `CARD_PAYMENT` movement with the merchant as its description. `409` card not `ACTIVE` or expired, the daily limit would be passed (the detail says what is left), or the account is not active; `422` not enough money; `400` invalid amount or blank merchant |
| `GET` | `/api/cards/{id}/payments?page=0&size=20` | The owner of the card or an admin. `200` with `{content, page}`, newest first whatever `sort` says, 20 per page by default; an empty page when there is none. A cancelled or expired card keeps its list. Unknown card: `403` for a customer, `404` for an admin |
| `GET` | `/api/cards/{id}/payments/feed?cursor=&limit=20` | The same payments as a cursor feed: `200` with `{data, nextCursor}`, newest first; send `nextCursor` back as `cursor` for the older ones, `null` on the last page. New payments never shift a page. `limit` from 1 to 100, otherwise `400`. Same access as the list |
| `GET` | `/api/cards/{id}/payments/{paymentId}` | The owner of the card or an admin. `200` with the payment; `404` for one that does not exist or belongs to another card |
| `POST` | `/api/accounts/{iban}/deposits` | The owner only (an admin gets `403`). `{amount, description}` → `201` + `Location` `/api/transactions/{id}`, the movement with `balanceAfter`; `400` amount not positive or with more than two decimals; `409` account not active, or a balance that would pass `99999999999999999.99`, the most an account can hold. An optional `Idempotency-Key` header (a UUID) makes it safe to send again: the same key with the same amount answers the movement already made and moves nothing, another amount is `422` |
| `POST` | `/api/accounts/{iban}/withdrawals` | As deposits, without the limit on the balance, which a withdrawal only lowers; plus `422` insufficient funds, with the current balance in the problem |
| `GET` | `/api/transactions/{id}` | The owner of its account or an admin. `200` |
| `POST` | `/api/transfers` | The owner of the source account; anyone may receive. `Idempotency-Key` header (a UUID) and `{fromIban, toIban, amount, description}` → `201` + `Location`. The same key again returns the same transfer and moves nothing; the same key with another transfer is `422`. `400` same account, invalid destination IBAN or no key; `403` not the owner of `fromIban`; `404` unknown destination; `409` different currencies, an account not active, a destination that cannot hold that much money or a change to the same account at the same time; `422` insufficient funds |
| `GET` | `/api/transfers/{id}` | Either side or an admin. `200` |
| `POST` | `/api/accounts/{iban}/standing-orders` | The owner only (an admin gets `403`). `{toIban, amount, description, dayOfMonth}`, with the day from 1 to 28 so every month has it → `201` + `Location` `/api/standing-orders/{id}`, with `nextRunOn`: today when the day matches. `400` invalid field, invalid destination or same account; `404` unknown destination; `409` closed account, or a destination that is not active or in another currency, as a transfer |
| `GET` | `/api/accounts/{iban}/standing-orders` | The owner or an admin. `200` with the active orders, oldest first, each with `nextRunOn`, `lastRunOn` and `lastStatus` (`PAID` or `FAILED`); `[]` when there is none |
| `GET` | `/api/standing-orders/{id}` | The owner of its account or an admin. `200` with the order, the URL the `Location` of the `POST` points to; a cancelled order too, with `cancelledAt`. Another customer `403`, also for an id that does not exist; an admin `404` |
| `DELETE` | `/api/standing-orders/{id}` | The owner of its account or an admin. `204`, also when already cancelled; the order stays as a record with `cancelledAt` and is not paid again |
| `PATCH` | `/api/standing-orders/{id}` | The owner of its account only (an admin gets `403`). JSON Patch (`application/json-patch+json`, else `415`) on `/amount` and `/description` only → `204`; the next payment sends the new amount, the day and the destination stay. `400` malformed operation; `409` cancelled order or failed `test`; `422` another path, a value of the wrong type or an invalid amount |
| `GET` | `/api/audit-log?iban=&page=0&size=20` | Admin only (`403` for a customer). `200` with one page, newest first: one line per completed transfer with its id, both IBANs, the amount and currency, when it completed and when the line was written. With `iban`, only the lines that account sent or received; an IBAN no line has gives `content` `[]` |
| `GET` | `/api/audit-log/feed?cursor=&limit=20` | Admin only (`403` for a customer). The audit log read with a cursor: `200` with `{data, nextCursor}`, newest first; send `nextCursor` back as `cursor` for the older lines, `null` on the last page. New lines never shift a page. `limit` from 1 to 100, otherwise `400` |
| `GET` | `/api/ledger-check` | Admin only (`403` for a customer). Runs the nightly check now: `200` with `{checkedAt, consistent, mismatches}`, each mismatch `{iban, balance, ledgerBalance, lastTransactionId}` for an account whose balance is not the `balanceAfter` of its newest movement; `[]` when the books add up. The same check runs every night at 03:00 and logs its result |
| `GET` | `/api/accounts/{iban}/transactions?page=0&size=20&type=DEPOSIT&description=rent` | The owner or an admin. `200` with one page, newest first, 20 by default and 100 at most. `type` must match and `description` must contain the text, whatever the case (Query by Example) |
| `GET` | `/api/accounts/{iban}/transactions/feed?cursor=&limit=20` | The same history as a cursor feed for infinite scrolling: `200` with `{data, nextCursor}`; send `nextCursor` back as `cursor` for the older ones. `limit` from 1 to 100, `400` outside |
| `POST` | `/api/accounts/{iban}/statements?month=2026-11` | The owner or an admin. `202 Accepted` + `Location` `/api/statements/{id}`, with the statement `PENDING`: it is built in the background. Asking again while it is still `PENDING` answers with that same statement and starts no second job. `400` missing, malformed or future month |
| `GET` | `/api/accounts/{iban}/statements?page=0&size=20` | The owner or an admin. `200` with one page of the account's statements, newest first, whatever their status; the figures only on those that are `READY`. An account without statements gives an empty `content`. Two versions: see [API versions](#api-versions) |
| `GET` | `/api/statements/{id}` | The owner of its account or an admin. `200`: `PENDING`, then `READY` with the opening and closing balance, total in, total out and number of movements, or `FAILED`. With `Accept: text/csv` a `READY` statement answers its month's movements as a CSV file to save, with a `'` before any description that a spreadsheet would run as a formula (`409` otherwise, and a type the API does not produce is `406`). Until it is `READY` the figures are left out of the JSON, not sent as null. A statement still `PENDING` five minutes after it was asked for has lost its job (the application stopped before running it): a cleanup that runs every minute marks it `FAILED`, and asking again builds a new one. Two versions: see [API versions](#api-versions) |
| `DELETE` | `/api/statements/{id}` | The owner of its account or an admin. `204`: a `READY` or `FAILED` statement is removed for good, so afterwards its id answers like one that never was (`404` for an admin, `403` for a customer), a second `DELETE` too. `409` while it is `PENDING` |
| `GET` | `/api/exchange-rates?base=EUR` | Any logged-in user. `200` with `{base, rates, fetchedAt}`: what one unit of `base` buys of the other two currencies, with four decimals; the same answer for a minute. It carries an `ETag` and `Cache-Control: no-cache, private`: a client that sends the `ETag` back in `If-None-Match` gets `304 Not Modified` with no body while the rates are the same. `400` missing or unknown base; `503` with `Retry-After: 30` when the provider keeps failing |
| `DELETE` | `/api/exchange-rates` | Admin only (`403` for a customer). `204`: the bank forgets the stored rates of every base, so the next request asks the provider again. `204` too when there was nothing to forget |
| `GET` | `/api/exchange-rates/conversion?from=EUR&to=USD&amount=100.00` | Any logged-in user. `200` with `{from, to, amount, rate, converted, fetchedAt}`: `amount` times the cached `rate`, rounded to two decimals half to even, as the total balance. The same currency gives the amount, `rate` `1.0000` and `fetchedAt` null. `400` for a missing parameter, an unknown currency or an amount that is not a number, not positive or with more than two decimals; `503` with `Retry-After` when the provider keeps failing |
| `GET` | `/api/customers/{id}/total-balance?currency=EUR` | The customer themselves or an admin. `200` with `{currency, total, accounts, fetchedAt}`: the open and frozen accounts added up in one currency. Those in another currency are converted with the cached rates, and the total is rounded once at the end, half to even. `fetchedAt` is the oldest rate used, null when nothing was converted. `400` missing or unknown currency; `503` with `Retry-After` when the provider keeps failing. Two versions: see [API versions](#api-versions) |
| `POST` | `/mcp` | For MCP clients: JSON-RPC 2.0 over stateless HTTP, with the same access token (`401` without one). `tools/list` names four read-only tools. `list_accounts()` answers the caller's accounts, with their IBANs, so an agent can find them first, and `list_cards()` the caller's cards, masked, with status, daily limit and account (both empty for an admin); `get_balance(iban)` answers the account's type, currency, balance and status; `list_recent_transactions(iban, limit)` its last movements, newest first, each with its amount and the balance after it (`limit` from 1 to 20, 5 when left out). A refusal, such as another customer's IBAN, is not an HTTP error: the answer is `200` with `"isError": true` and the reason as text |
| `GET` | `/api/notifications/stream` | Customers only (an admin gets `403`). `text/event-stream`: `connected`, then `transfer-received` and `transfer-sent` for the customer's own transfers, and a heartbeat comment every 20 seconds. The stream ends when the access token expires |

The access token lasts 15 minutes. The refresh token lasts 7 days and travels only in a cookie that is
`HttpOnly` (no script in the page can read it), `Secure`, `SameSite=Strict` and limited to `/api/auth`; the
server keeps only its SHA-256. Each refresh token works once (rotation, course page 26): if a used one comes
back, someone holds a copy, so the whole login is ended. The one exception is a used token coming back within
10 seconds while its login is still alive: two tabs reloading at once, not a theft.

Errors follow RFC 9457 (`application/problem+json`). Validation errors list each wrong field in `errors`.

Logging in is limited to 5 attempts a minute per address, transfers to 10 a minute per customer, registering to 3 a
minute per address, and asking for statements to 10 a minute per customer, whatever the account (each request
starts a job on another thread). Statements also have a daily quota of 50 requests per customer, which comes back
whole when the day has passed: the limit per minute stops bursts, the quota steady use. Over the limit the answer
is `429 Too Many Requests` with a `Retry-After` header in seconds and a problem body (course page 30). Every answer
of a limited route carries `X-Rate-Limit-Remaining`, the requests left in that bucket after this one (`0` on a
`429`). Refreshing, logging out and listing, reading or deleting statements are not limited. The counters are kept
in a Caffeine cache, so a client that sends nothing for an hour is forgotten instead of staying in memory.

Every endpoint needs the access token from `POST /api/auth/login` in an `Authorization: Bearer <accessToken>`
header, except registering (`POST /api/customers`), logging in, refreshing, logging out, the API docs and
`/actuator/health`. Without a
valid token (missing, expired, tampered with or issued by someone else) the answer is a `401` problem with a
`WWW-Authenticate: Bearer` header. A valid token that may not do something gets a `403` problem: a customer
reaches only their own record (the token's `sub` is the customer id), even an id that does not exist is `403`
for them, and only an admin lists customers or reaches any record. In Swagger UI (http://localhost:8080/swagger-ui.html), paste the token
with the Authorize button.

## API versions

The API has two versions, and the client names the one it wants in the `API-Version` request header
(Spring 7's own versioning, course page 21). Without the header the answer is version `1.0`, so clients
written before the header existed, the web app among them, keep working.

Seven endpoints differ: `GET /api/accounts/{iban}`, `GET /api/customers/{id}/total-balance`, the statements,
`GET /api/statements/{id}` and `GET /api/accounts/{iban}/statements`, and the card reads, `GET /api/cards/{id}`,
`GET /api/accounts/{iban}/cards` and `GET /api/customers/{customerId}/cards`. In `2.0` an amount never travels without its
currency:

| `API-Version` | The account's balance | The total balance |
|---|---|---|
| `1.0`, or no header | `"balance": 886.45, "currency": "EUR"` | `"currency": "USD", "total": 1730.45` |
| `2.0` | `"balance": {"amount": 886.45, "currency": "EUR"}` | `"total": {"amount": 1730.45, "currency": "USD"}` |

A statement in `2.0` sends its four figures (`openingBalance`, `closingBalance`, `totalIn`, `totalOut`) the same
way, as `{"amount": 250.00, "currency": "EUR"}` in the currency of its account; until it is `READY` they are left
out, as in `1.0`. Asking for a statement (`POST`) has no version: its answer is always `PENDING`, with no figures.
A card in `2.0` sends its `dailyLimit` as `{"amount": 1000.00, "currency": "EUR"}` in the currency of its account,
with its own `ETag` (`"3-v2"` where `1.0` sends `"3"`) and `Vary: API-Version`, so a cached answer of one version
is never used for the other.

Every other endpoint answers the same in both versions. A version that does not exist (`3.0`, `abc`) is a
`400` problem.

Version `1.0` is deprecated since 9 Dec 2026 and will stop working on 30 Jun 2027. Until then every `1.0`
answer under `/api/` says so in its headers: `Deprecation` (RFC 9745) with the date it became deprecated,
`Sunset` (RFC 8594) with the date it ends, and a `Link` with `rel="sunset"` to this section. To move to
`2.0`, send `API-Version: 2.0` and read `balance.amount` and `balance.currency` where the client read
`balance` and `currency`, and `total.amount` and `total.currency` where it read `total` and `currency`.

## Decisions

| Decision | Why | Course page |
|---|---|---|
| Packages by feature, and a module reaches another only through its service | Each module can be read, tested and owned on its own | — |
| `customer` asks `account` about open accounts through its own `CustomerAccounts` interface | `account` already depends on `customer`; the interface avoids a cycle | — |
| Flyway migrations and `ddl-auto=validate` | The schema is versioned and reviewed like code; Hibernate only checks it | — |
| Money as `BigDecimal` and `NUMERIC(19,2)`, times as `OffsetDateTime` and `TIMESTAMPTZ` | No rounding errors, and every time keeps its offset | — |
| JSON Patch with `test` operations for contact changes | Only the fields named change, and a `test` refuses a change made on stale data | 15 |
| Errors as `ProblemDetail` from one `@RestControllerAdvice` | One error format for every endpoint, the one the RFC defines | 17 |
| `201` + `Location`, `204` without body, `[]` for an empty list | The status code says what happened, as the REST rules ask | 14, 18, 33 |
| History in pages with Query by Example filters, plus a cursor feed | Pages for a table, a cursor for infinite scrolling that new movements cannot shift | 12, 13 |
| A transfer is one `@Transactional` method, with `@Version` on the account | All or nothing, and two changes at once give a `409` instead of a lost update | 23 (`@Version` is our addition) |
| Closing a customer or an account reads its row with `SELECT ... FOR UPDATE`; opening an account or issuing a card reads the same row with `FOR SHARE` (`@Lock`) | A check and the write after it cannot be overtaken: the second one waits, so no account is opened for a customer being closed and no card is issued on an account being closed | 23 (the row locks are our addition) |
| `Idempotency-Key` on transfers, stored with a `UNIQUE` constraint | `POST` is not idempotent; with the key, a retried request never moves the money twice | — |
| Events for what another module must react to (`AccountClosed`, `TransferCompleted`) | The module that publishes does not know who listens | 24 |
| An audit log written after commit by an `@Async` listener, with no foreign key to the transfer | A rolled-back transfer is never logged, the transfer does not wait for the log, and the log outlives the rows it describes | 20, 24 |
| Notifications sent after commit through Server-Sent Events | A rolled-back transfer is never announced, and the browser needs no polling | 24, 28 |
| JWT access tokens checked by Spring's resource server, rules in `@PreAuthorize` | No hand-written filter, which the course calls an antipattern; the rule sits on the method it protects | 26 |
| A customer gets `403` for any record that is not theirs, even one that does not exist | A `404` would tell them which ids exist | 26 |
| Refresh token in an `HttpOnly` cookie, rotated on every use | No script can read it, and a stolen copy ends the whole login | 26 (rotation; the cookie is our addition) |
| Statements built with `@Async` behind a `202 Accepted` | A slow job does not hold the request; the client asks the `Location` until it is ready | 18, 20 |
| Standing orders paid by a `@Scheduled` job as normal transfers, with an `Idempotency-Key` made from the order and its date | Everything a transfer does comes for free, and a run repeated for the same date never pays twice | 20 |
| Exchange rates through `@Retryable` and `@ConcurrencyLimit`, cached a minute in Caffeine | A slow, failing provider is called at most once a minute per currency, and an outage is a `503` the client can retry | 22, 29 |
| Rate limits in a servlet filter with Bucket4j token buckets | Slows down password guessing and runaway clients; the filter runs after the security chain, so transfers are counted per customer | 30 |
| The API version in a request header, `1.0` by default and deprecated with the standard headers | A response can change without breaking the clients that exist, and each answer tells them when the old version ends | 21 |
| Argon2id for passwords | Memory-hard, the OWASP recommendation; an expansion over the course | — |
| OpenAPI annotations with Swagger UI and Scalar | The contract clients read, generated from the code | 25 |
| An Angular web app behind nginx, on the same origin as the API | The refresh cookie stays `SameSite=Strict` and no CORS is needed | — |

## Project layout

The API's packages are split by feature, each with its own controller, service, repository, entities and
DTOs; the web app's folders follow the same modules:

```
src/main/java/ghostek/ironvault/
├── customer/       registration, lookup, contact changes with JSON Patch, closing
├── auth/           login, refresh tokens, logout
├── account/        accounts and their IBANs
├── card/           debit cards
├── transaction/    ledger, deposits, withdrawals, transfers, history
├── notification/   live notifications over Server-Sent Events
├── statement/      monthly statements, built in the background
├── exchange/       exchange rates (provider, retries, cache) and the total balance in one currency
├── audit/          audit log of completed transfers, written after commit
├── standingorder/  monthly payments, made by a scheduled job
├── mcp/            tools for MCP clients: a balance and the recent movements
├── common/         errors, security, OpenAPI setup, JSON Patch, rate limiting
└── demo/           demo data for the demo profile
src/main/resources/db/migration/   Flyway migrations
src/test/java/ghostek/ironvault/   tests, one package per module
src/request.http                   example requests
frontend/src/app/
├── core/           session and tokens, the notification stream, the shell
├── shared/         money, IBAN and error display, confirm dialog
└── features/       one folder per module: pages and their API services
compose.yaml, Dockerfile, frontend/Dockerfile   everything with one command
```

## Team

| | Modules |
|---|---|
| Hugo ([@gh0st3k](https://github.com/gh0st3k)) | customers, authentication, notifications, money movements (deposits, withdrawals, transfers, history), the web app, shared configuration |
| Nico ([@Nicofs04](https://github.com/Nicofs04)) | accounts, cards, the ledger, and the course-topic extras: account views, exchange rates, rate limiting, statements, the audit log, API versions, standing orders, freezing accounts and the MCP server |

Every change reaches `main` through a pull request with a green build. The plan, with its sprints, is in
`docs/team/PLAN.md`, and each task is a GitHub issue.
