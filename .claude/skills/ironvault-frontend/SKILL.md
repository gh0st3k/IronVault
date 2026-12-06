---
name: ironvault-frontend
description: Use for any work on the IronVault web app in frontend/ (Angular 22, Angular Material, Vitest) - the stack and why, the folder layout and who owns each feature folder, how pages call the API and show its problem details, how the access token is handled, the look of a banking app (money, IBANs, cards, states), accessibility, tests and the commands. Load it together with angular-developer before writing frontend code.
---

# IronVault frontend

The web app is how the teacher and the classmates will see IronVault work, so it must look like a real bank
and behave like one: precise numbers, clear errors, nothing that leaks.

## Stack, and why

| Choice | Why |
|---|---|
| Angular 22 (CLI, standalone components, signals, zoneless) | The framework banking platforms build on (Backbase's web apps among them); TypeScript first, with dependency injection and services, the same ideas as the Spring backend |
| Angular Material 22 (Material 3) + CDK | Official, released with Angular, accessible components (table, form field, dialog, snack bar); one theme for the whole app |
| Signal Forms | The forms API the official Angular skill recommends for new forms from v22 |
| `httpResource` for reads, `HttpClient` for writes | Reads become signals with loading and error states for free |
| Vitest (default runner of `ng test`) | Unit and component tests; Material component harnesses for dialogs and tables |

No other UI kit, no Tailwind, no state library, no new npm package unless the issue names it. Angular APIs
come from the `angular-developer` skill and its references, never from memory: Angular changes fast.

## Where things are

```
frontend/
  proxy.conf.json            /api -> http://localhost:8080 in development (same origin, no CORS)
  src/styles.scss            Material theme and design tokens: colors, type, spacing
  src/app/
    app.config.ts            providers (router, HTTP client with interceptors, locale)        Hugo
    app.routes.ts            lazy routes, one per feature                                     Hugo
    core/                    auth (session, interceptor, guards), error handling, shell       Hugo
    shared/                  pipes and small components every feature uses                    Hugo
    features/
      auth/  customer/  exchange/                                                             Hugo
      account/  card/  transaction/                                                           Nico
```

Each feature folder has its own `<feature>.routes.ts` (already registered in `app.routes.ts`), its API
service and its models. Nico's side works only inside `features/account`, `features/card` and
`features/transaction`. Anything in `core/`, `shared/`, the routes, the config, the theme or `package.json` is
the lead's: ask on the issue (a pipe you need in `shared/`, a new route).

File and class names follow the Angular style guide in `angular-developer` (`account-list.ts` holds
`AccountList`; no `.component` suffix).

## Calling the API

- One API service per feature (`features/account/account-api.ts`), the only place that knows URLs. Paths are
  relative (`/api/accounts/...`); the proxy and the interceptor do the rest.
- Types in `<feature>/models.ts` mirror the backend records field by field (`AccountResponse`,
  `AccountRequest`...). Read the record in the backend, never guess a field. Dates arrive as ISO strings.
- Errors are RFC 7807 problem details (`title`, `status`, `detail`, and `errors` with field → message on a
  400). Show `detail` to the user; put each `errors` entry under its form field. Never show a stack trace, an
  internal message or a raw status code alone. A 401 is handled once in `core/` (back to login); a 403 shows
  "You may not access this resource".
- Money: never do arithmetic on amounts in the browser; the backend computes balances. Display with Angular's
  `CurrencyPipe` and the account's currency; send amounts as the user typed them, validated to at most 2
  decimals and more than 0, like the backend.

## The access token

- The token from `POST /api/auth/login` lives in memory, in the session service in `core/auth`. Never in
  `localStorage`, `sessionStorage` or a cookie written by JavaScript: any script on the page could read it.
- A functional interceptor adds `Authorization: Bearer <token>` to requests for `/api/` only.
- Guards in `core/auth` protect routes (`canMatch`), by being logged in and by role (`ADMIN`).
- After a reload the user logs in again until the refresh tokens issue restores the session from an httpOnly
  cookie. Pages do not handle tokens at all.

## The look

Follow `frontend-design` for the process (a token plan first, reviewed against the brief, then code), inside
these fixed lines:

- Calm, precise, trustworthy: generous white space, one accent color, no decoration that is not information.
  The theme and tokens in `styles.scss` are the only source of colors, type and spacing: never a hex value or a
  pixel size inside a component.
- Amounts: right-aligned, tabular figures (`font-variant-numeric: tabular-nums`), currency always shown,
  incoming money marked as such; red is only for errors and warnings, not for every debit.
- IBANs in groups of four (`ES91 2100 0418 4502 0005 1332`) through the shared pipe, copyable as one string.
  Cards always masked (`•••• 1234`); the full number never reaches the browser.
- Every page has its four states designed: loading (skeleton or progress bar, never a blank page), empty (says
  what to do next, with the action), error (the problem detail and a retry) and loaded.
- UI language: English, like the API and its error messages. Dates and numbers formatted by Angular pipes.
- Accessible: WCAG 2.2 AA contrast, every control reachable and visible with the keyboard, labels on every
  field, `aria-live` for results that appear (a completed transfer, a new notification), reduced motion
  respected. Responsive down to 360 px wide.

## Tests and commands

Run inside `frontend/` (Node 22.22+, 24.15+ or 26):

```
npm ci                         # install exactly what package-lock.json says
npx ng serve                   # http://localhost:4200, with the backend running (./gradlew bootRun)
npx ng build                   # must end without errors or warnings
npx ng test --watch=false      # Vitest once, as CI runs it; plain `npx ng test` watches
```

Test first (`test-driven-development`): API services with `HttpTestingController`, pipes as plain functions,
components through their DOM and Material harnesses (`@angular/material/testing`), following the "act, wait,
assert" pattern of `angular-developer` (`await fixture.whenStable()`). Every page tests at least one success
and one error case. Commits follow `ironvault-commit`; frontend and backend changes never share a commit.

## Security

- Never bind server data with `[innerHTML]`; let Angular escape it.
- No secrets in `environment` files or anywhere in `frontend/`: everything there is public.
- No personal data in `console.log` or error reports, and no document numbers or passwords in URLs.
