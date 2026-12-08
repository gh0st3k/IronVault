# Demo script

The presentation is on Wed 9 Dec, 15 minutes and 5 of questions, half each. The demo runs on one laptop
from a fresh database, so every IBAN and balance below is the same each time. The requests that the web app
does not show are in [`demo.http`](demo.http), numbered like the steps here.

## Before the class (30 minutes before)

1. Stop every container that is not IronVault (`docker ps`). Logging in hashes with Argon2id (64 MB, three
   passes): on a quiet machine it takes 0.2 s, next to other busy containers it reached 3.5 s.
2. Start from an empty database, so the demo data loads:

   ```
   docker compose --profile app down -v
   docker compose --profile app up --build -d
   docker compose --profile app logs api | grep "Demo data"
   ```

   The last line must say `Demo data loaded`. If it says `Demo data not loaded`, the database was not empty:
   run the two commands again.
3. Window A, a normal browser window: http://localhost:4200, which opens on the landing page: press `Log in`
   and log in as Ana. Window B, a private window: log in
   as Bruno. Window C, another browser or another browser profile: log in as the administrator and open Audit
   log. The session cookie is per browser profile, so two users in two tabs of one window would share it, and
   so would two private windows. Zoom the three to 125 % for the projector.
4. Other tabs: the README on GitHub (architecture diagram), http://localhost:8080/scalar (API docs), and the
   IDE with `docs/demo.http` open and its step 0 run (it logs everyone in and keeps the tokens). For the
   question to the MCP server, a terminal with an MCP client: N5 says how to point it at the bank.
5. Log in before the talk, not during it: logins are limited to 5 a minute per address, and every window on
   the laptop has the same one. The three windows and step 0 of `demo.http` are five logins: leave a minute
   between the windows and `demo.http`, so that a mistyped password is not the sixth.

## Classmates try it (public run, #271)

During the talk the classmates open IronVault on their phones through a Tailscale Funnel to this laptop, register
and get the welcome credit of 1,000.00 EUR. The passwords of the demo are public in this repository, so this run
uses its own, and nobody can log in as Ana, Bruno, Carla or the administrator.

1. Set the private passwords, a private secret for the tokens and the limits in the shell, never in a file of the
   repository, and start from an empty database (this replaces step 2 of "Before the class"). The secret that
   signs the access tokens has a public default in `compose.yaml` too: without a new one, anybody could sign a
   token of the administrator.

   ```
   export DEMO_PASSWORD='<new password of the three customers>' ADMIN_PASSWORD='<new password of the admin>'
   export JWT_SECRET="$(openssl rand -base64 48)"
   export APP_RATE_LIMIT_LOGIN_PER_MINUTE=60 APP_RATE_LIMIT_REGISTRATIONS_PER_MINUTE=60
   docker compose --profile app down -v
   docker compose --profile app up --build -d
   docker compose --profile app logs api | grep "Demo data"
   ```

   Through the Funnel each visitor is counted by their own public address (the Funnel replaces any
   `X-Forwarded-For` a client writes with the real one, and #268 reads it), but every phone on the faculty
   Wi-Fi shares one address, and registering logs in at once: hence 60 a minute for this run.
2. The same passwords for `demo.http`: copy `docs/http-client.env.json` to
   `docs/http-client.private.env.json` (git ignores it), write the two new passwords there, and pick the
   environment `demo`. The windows A, B and C log in with them too.
3. Open the tunnel before the class, at least 20 minutes ahead, and check it from a phone on mobile data and
   from the laptop. Right after it opens, the laptop's own DNS may still say for about 15 minutes that the
   name does not exist, because it remembers the answer from while the tunnel was closed (rehearsal of 8 Dec,
   10:10); phones on mobile data see it at once:

   ```
   tailscale funnel --bg 4200
   ```

   The address is https://kyros.tail7bb590.ts.net/: the landing page, `Register`, and after registering an
   account with 1,000.00. The first request after opening the tunnel takes about ten seconds while it connects;
   then pages and the live bell are as quick as on the laptop (checked in the rehearsal of 8 Dec). Window A shows the landing page at that address, not at localhost: its QR code is
   drawn from the address the page is served from, so the projector shows the public one.
4. After the talk: `tailscale funnel reset`, then `docker compose --profile app down`. Nothing stays public.

## The data

Password of the three customers: `IronVault-Demo-26`. Administrator: `admin@ironvault.example` /
`IronVault-Admin-26`.

| Customer | Email | Accounts (fresh database) | Card |
|---|---|---|---|
| Ana García López (id 1, DNI) | `ana@ironvault.example` | `ES80 9999 0001 4500 0000 0001` checking EUR 886.45, `ES10 9999 0001 4100 0000 0002` savings EUR 450.00 | on the checking account |
| Bruno Costa (id 2, passport) | `bruno@ironvault.example` | `ES88 9999 0001 4400 0000 0003` checking EUR 1,660.20, `ES42 9999 0001 4900 0000 0004` checking USD 455.00 | on the EUR account |
| Carla Méndez Rivas (id 3, NIE) | `carla@ironvault.example` | `ES96 9999 0001 4300 0000 0005` checking EUR 1,834.60 | none |

Each customer has a month of salary, rent, shopping and transfers between them.

## Timeline

| Time | Who | What |
|---|---|---|
| 0:00 | Hugo | What IronVault is and the architecture diagram: modules by feature, events between them, one database, the web app behind nginx |
| 1:30 | Hugo | H1 to H3: the bank at work in the web app, and a standing order left for the bank to pay. H4 to H6: five ways to cheat it, and what stops each |
| 7:00 | Nico | N1 to N5: accounts, cards and the course-topic extras |
| 13:00 | Hugo | How we know it works: the tests with Testcontainers, CI on every PR, the OpenAPI docs |
| 14:00 | Nico | What a v2 would add, and questions |

## Hugo

**H1. Ana's bank** (window A). Accounts: two accounts, what each holds and their total above them. Open the
checking account: the balance and the recent activity, newest first. *REST resources and JPA relations, pages
11 and 14.*

**H2. Finding a movement** (window A). Transactions: type `Withdrawal`, then "Description contains"
`super`. The filters are a Query by Example and the list comes in pages. *Pages 12 and 13.*

**H3. A transfer arrives live.** In window A, on the checking account, Transfer: to `ES88 9999 0001 4400 0000
0003`, 25.00, "Coffee". Review it, send it: the reference and the new balance (€861.45). In window B, a notice
appears at the bottom and Bruno's bell shows one unread within about a second, without reloading; open it.
Both balances, the transfer and its two ledger rows change in one `@Transactional` method; `TransferCompleted`
is published, and the notification goes out only after the commit
(`@TransactionalEventListener(AFTER_COMMIT)`) through an `SseEmitter`. *Pages 23, 24 and 28.*

**H3, before moving on** (window A). Still on the checking account, under Standing orders, New standing order:
to `ES88 9999 0001 4400 0000 0003`, 15.00, "Gym"; the day of the month already is today's. Set it up: the order
says "Due today". Leave it and go on: nobody touches it again. Within a minute Bruno's bell rings a second time
in window B, in the middle of H4 or H5: that is the bank paying on its own, and N5 comes back to it.

### Five ways to cheat a bank

H4 to H6 are one story: someone tries to cheat the bank, and each time the API refuses with the right status
code and a Problem Details body. The fifth attempt closes the whole demo, in N5.

| # | The attempt | The answer | What stops it |
|---|---|---|---|
| 1 | Spend money the account does not have (H4) | `422`, with the balance | The funds check inside the transfer's transaction. *Pages 17, 18 and 23* |
| 2 | Read or list what belongs to someone else (H5) | `403`, and `401` without a token | `@PreAuthorize` on the services, with the customer id and the roles of the JWT. *Page 26* |
| 3 | Send the same transfer twice (H6) | The same transfer again, and the money moves once | The `Idempotency-Key`, stored with a `UNIQUE` constraint |
| 4 | Change one balance from two requests at the same time (H6) | `409` instead of a lost update | `@Version` on the account. *Page 23* |
| 5 | Guess a password (N5, always last) | `429` with `Retry-After` at the sixth login in a minute | Bucket4j token buckets. *Page 30* |

**H4. Spending money that is not there** (window A). A transfer of 5,000.00 to Bruno: 422, the account "does
not have enough money", with its balance; the form keeps what was typed. One to Bruno's dollar account `ES42
9999 0001 4900 0000 0004`: 409, the currencies differ. Every error is a Problem Details body, the web app shows
its `detail`. *Pages 17 and 18, Tema 3 status codes.*

**H5. Reading what is not yours** (`demo.http`, step H5). Ana reads Bruno's account: 403. No token: 401. Ana
lists all customers: 403; the administrator: 200. The JWT carries the customer id and the roles, and
`@PreAuthorize` on the services decides. *Page 26.*

**H6. The same transfer twice, and two at once** (`demo.http`, step H6). The same `Idempotency-Key` twice:
the same transfer comes back and the money moves once. The same key with another amount: 422. Two requests
that change one balance at the same time cannot be shown by hand: `@Version` on the account turns the lost
update into a 409, and `TransferApiTest` sends ten transfers at the same time and checks that no money appears
or disappears.

**H7, optional: the same API with another issuer** (a terminal, only if the stack runs with the keycloak profile,
see "Signing in with Keycloak" in the README). Ana gets her token from Keycloak instead of from the API, and
the API accepts it as long as it is signed by Keycloak's keys, has the right issuer and has `ironvault-api` as
audience:

```
TOKEN=$(curl -s http://localhost:8180/realms/ironvault/protocol/openid-connect/token \
  -d grant_type=password -d client_id=ironvault-cli -d username=ana -d password=IronVault-Demo-26 \
  | python3 -c 'import json,sys; print(json.load(sys.stdin)["access_token"])')
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/accounts/ES8099990001450000000001
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/accounts/ES8899990001440000000003
```

The first answers `200`, Ana reading herself; the second `403`, Ana reading Bruno. Nothing in the services
changed: a converter reads the roles in `realm_access.roles` and the `customer_id` claim, and
`@PreAuthorize` decides as for our own tokens. *Page 27.*

## Nico

**N1. A new account** (window A). Accounts, open an account: savings in USD. It appears in the list with a
Spanish IBAN whose check digits are computed with mod-97; the API answered 201 with its `Location`. *Pages 11
and 18.*

**N2. A card** (window A). Open the new account and issue a card: only the last four digits and the expiry
ever leave the server. Block it, unblock it. *Tema 3: no internal data in responses.*

**N3. Two views of one account** (`demo.http`, step N3). The list of Ana's accounts has five fields per
account, the detail of one has seven: the same record, two `@JsonView` views. *Page 19.*

**N4. Closing** (window A, then `demo.http` step N4). Close the new, empty account: 204. Ana's checking
account still has money: 409. Ana herself still has open accounts, so closing her profile is 409 too.

**N5. The course-topic extras** (windows A and C, and `demo.http`, steps N5). Each one only if it is merged
by the freeze:

- exchange rates (#63, in window A): Exchange, EUR. The first read can take a second or two: the provider
  is a mock that fails 30 % of the time, and `@Retryable` tries again. Refresh: the rates come back at
  once with the same provider time, from the Caffeine cache. *Pages 22 and 29.*
- total balance (#131, in window A): Accounts. Above the list, what Ana holds in all her open accounts,
  added up by the bank. Choose USD: the bank converts with the same cached rates, and the line says their
  time. Nothing is added or converted in the browser. *Pages 22 and 29.*
- monthly statements (#52, in window A): Ana's checking account, Monthly statement, November, Get
  statement. "Building the statement in the background" shows for a second or two, then the figures. The
  API answered 202 with a `Location`, and the page reads that address until the job, run with `@Async`,
  is READY; `demo.http` shows the raw 202. *Pages 18 and 20.*
- standing orders (#51, in window A): Ana's checking account again. The order set up after H3 now says
  "Paid on" today and "Next payment" a month from now, "Gym" is in the recent activity, the balance is
  €836.45 (the 15.00 of the order and the 10.00 of H6 left it), and Bruno's bell rang a second time. Nobody
  sent that transfer: `@Scheduled` did, as Ana, with a key made from the order and its date, so a second
  run of the job cannot pay twice. *Page 20.*
- audit log (#50, in window C): the administrator's Audit log has the transfer of H3, the payment of the
  standing order and the transfer of H6 at the top, and nobody reloaded it: the page reads its first page
  again every five seconds. Each line was written after its transfer committed, on another thread. *Pages
  20 and 24.*
- freezing an account (#128, in windows C and A): in window C, Accounts, "Show accounts" of Ana, open her
  savings account and press Freeze account; the page asks first and says what the account will refuse. In
  window A, open Ana's savings account: it says "Frozen", and Deposit, Withdraw and Transfer are disabled.
  Only an administrator may freeze, not even the owner (`@PreAuthorize("hasRole('ADMIN')")`), and nothing
  new was written for the refusals: every money movement already refused an account that is not active.
  Unfreeze it in window C. *Page 26.*
- API versions (#64): the same account with `API-Version: 1.0` and `2.0`, and the deprecation headers of
  1.0. *Page 21.*
- MCP server (#54, `demo.http`): the same bank for a client that nobody programmed against it: an agent,
  which finds out at run time what it can call. `tools/list`: four tools, `list_accounts`,
  `get_balance`, `list_recent_transactions` and `list_cards`, each with a description in plain words, the JSON Schema of its arguments and
  `readOnlyHint`. In MCP the description is part of the contract: it is what the agent reads to decide
  when to call a tool. `get_balance` with Ana's token: €836.45, the balance window A shows. The same call
  with Bruno's IBAN: HTTP 200 with `"isError": true`, access is denied and no balance comes back. Nothing
  was written for that refusal: the tools are one more adapter in front of `AccountService` and
  `TransactionService`, like the controllers, so `@PreAuthorize` decides for an agent as it does for a
  browser. Every tool only reads: nothing an agent can call moves money. *Page 28.*
- gRPC (#265, terminal with `grpcurl`): the same balance for a client that wants binary calls. Reflection
  answers without a token and lists `ironvault.bank.BankService`, so the contract is found at run time. The call
  with Ana's token returns her IBAN, her balance as text with two decimals and the currency. Bruno's IBAN with
  her token: `PermissionDenied`, and no balance. No token: `Unauthenticated`. Nothing was written for these
  refusals: `BankGrpcService` is one more adapter in front of `AccountService`, so `@PreAuthorize` decides for
  gRPC as for REST, with the same login token in the `authorization` metadata. *Page 28.*
- rate limiting (#65), always last: the fifth way to cheat the bank, guessing a password. Six wrong logins
  and the sixth is 429 with `Retry-After`. It blocks logins from the laptop for up to a minute, which is why
  it goes at the end. In the public run the limit is 60, and the bucket refills one attempt a second, so send
  100 logins, ten at a time, and count the answers (about 60 `401`, then `429`; it takes two seconds):
  `seq 100 | xargs -P 10 -I{} curl -s -o /dev/null -w "%{http_code}\n" -H "Content-Type: application/json" -d
  '{"email":"ana@ironvault.example","password":"not-her-password"}' localhost:8080/api/auth/login | sort | uniq -c`.
  *Page 30.*

**N5, only with network: asking the bank in plain words** (a terminal with an MCP client). The requests of
the MCP step are what a client sends by itself. Any client that speaks MCP over HTTP needs two things: the
address `http://localhost:8080/mcp` and the header `Authorization: Bearer` with Ana's access token. For a
client that reads a JSON configuration:

```json
{
  "mcpServers": {
    "ironvault": {
      "type": "http",
      "url": "http://localhost:8080/mcp",
      "headers": {"Authorization": "Bearer <Ana's access token>"}
    }
  }
}
```

During the public run the same endpoint also answers at https://kyros.tail7bb590.ts.net/mcp, through the
web app's nginx (#313), with the private password's token.

The token is the `accessToken` in the answer of step 0a or 0c of `demo.http`. It lasts 15 minutes: take it
right before this step. Ask "How much money is in my account ES80 9999 0001 4500 0000 0001, and what were
its last three movements?": the client calls both tools and answers in words, in a few seconds. Then ask
for the balance of `ES88 9999 0001 4400 0000 0003`: the bank refuses, and all the client can say is that
access was denied. Go on to the rate limiting after it, which stays last.

**N6, gRPC with `grpcurl`** (a terminal; the server listens on port 9090, `GRPC_PORT` moves it). The token is
the `accessToken` of step 0a or 0c of `demo.http`, and it lasts 15 minutes. Put it in a variable first, with
the `accessToken` of Ana (the line below has the placeholder):

```
TOKEN='<access token of Ana>'
grpcurl -plaintext localhost:9090 list
grpcurl -plaintext -H "authorization: Bearer $TOKEN" \
  -d '{"iban": "ES8099990001450000000001"}' localhost:9090 ironvault.bank.BankService/GetBalance
grpcurl -plaintext -H "authorization: Bearer $TOKEN" \
  -d '{"iban": "ES8899990001440000000003"}' localhost:9090 ironvault.bank.BankService/GetBalance
grpcurl -plaintext \
  -d '{"iban": "ES8099990001450000000001"}' localhost:9090 ironvault.bank.BankService/GetBalance
```

The first line lists the services without a token: health, reflection and the bank. The second answers Ana's
IBAN, the balance with two decimals and `EUR`. The third, Bruno's IBAN with Ana's token, ends with
`Code: PermissionDenied`. The last one, with no token, ends with `Code: Unauthenticated`.

## Plan B

| What goes wrong | What to do |
|---|---|
| The images do not build at the faculty (no network) | Build at home the night before: once built, nothing in the demo needs the network. The exchange rate provider is a mock inside the API |
| Only the web app fails | The API still answers on 8080: the same steps with `docs/demo.http` and Scalar |
| Nothing starts | The backup video recorded at the rehearsal |
| `Demo data not loaded` in the API log | `docker compose --profile app down -v`, then `up --build -d` again: one minute |
| 8080 or 4200 are taken | `API_PORT` or `WEB_PORT` in a `.env` next to `compose.yaml`; `docs/demo.http` then needs the new API port |
| Bruno's bell does not ring in H3 | Reload Bruno's accounts: the 25.00 is there, because the transfer committed. Then say why the stream is live: the notification is sent after the commit |
| The standing order still says "Due today" in N5 | The job runs once a minute: stay on the account, which reads the order again by itself for two minutes. If it stays due, `demo.http` step N5 lists the order as the API has it |
| Window C is back on the login page | It shares its browser profile with window A or B, and the last login took the session. Open it in another browser and log in again: one more of the five logins a minute |
| The freeze button shows a problem in N5 | `demo.http` step N5 has the same request: send it as the administrator, then open the account in window A |
| A login takes seconds | Other containers are running: stop them. Argon2id is slow on purpose, against password guessing |
| A login answers 429 | Six logins in a minute from the laptop: wait the `Retry-After` seconds. Open sessions keep working, refreshing is not limited |
| The Funnel address does not load on a phone | `tailscale funnel status`; if it is off, `tailscale funnel --bg 4200` again. If the faculty network blocks it, the classmates watch the projector: nothing else depends on it |
| A classmate gets 429 when registering or logging in | Many phones on one Wi-Fi share an address: they wait the `Retry-After` seconds, or use mobile data |
| A token expired in `demo.http` (401) | Run step 0c: new tokens without logging in again |
| The MCP client does not answer, or cannot connect | No network, or its token is older than 15 minutes. The requests of `demo.http` step N5 are the step: they need neither |

## Rehearsal

On 8 Dec at 03:00 every API step of this script ran on a fresh clone of `main` with private passwords and the
public-run limits, and the landing page, registration with the welcome credit and the live bell were checked
through the Funnel. What is left is the talk itself, with a stopwatch:


1. Fresh clone of `main` in another folder, then "Before the class" from step 1, with a stopwatch.
2. Every step in order, with the extras merged by then; note the time of each in the table below.
3. Record the whole demo once as the backup video.
4. Fix what failed in a `fix:` PR, and change this script where the real demo differs from it.

| Part | Planned | Rehearsal | Fix needed |
|---|---|---|---|
| Introduction and architecture | 1:30 | | |
| H1 to H6 | 5:30 | | |
| N1 to N5 | 6:00 | | |
| Tests, CI, docs, closing | 2:00 | | |
