# IronVault web app

The Angular web app of IronVault, in front of the REST API of this repository: Angular 22 with standalone
components and signals, Angular Material 3 for the components, Vitest for the tests.

## Run it next to the API

You need Node.js 22.22 or later (or 24.15+, or 26), and for the API JDK 25 and Docker running.

1. Start the API from the root of the repository. It listens on http://localhost:8080 and starts its own
   PostgreSQL container:

   ```
   ./gradlew bootRun
   ```

2. In a second terminal, start the web app from this folder:

   ```
   cd frontend
   npm ci
   npx ng serve
   ```

3. Open http://localhost:4200. In development the Angular server forwards every request under `/api` to the
   API on port 8080 (`proxy.conf.json`), so the browser talks to one origin and the API needs no CORS setup.

`bootRun` creates a development administrator: `admin@ironvault.example` with the password
`development-only-admin-password`. Customers register themselves through the API (`POST /api/customers`).

## Build and test

```
npx ng build                 # production build in dist/, must end without errors or warnings
npx ng test --watch=false    # the unit and component tests, once, as CI runs them
npx ng test                  # the same tests, again on every change
```

## Where things are

```
src/
  styles.scss                theme and design tokens (see "Look")
  _theme-colors.scss         Material 3 palettes of the brand colors
  app/
    app.config.ts            providers: router, HTTP client with the auth interceptor, icons, titles
    app.routes.ts            one lazy route per feature, inside the shell or outside it
    core/                    the shell, the session and its guards, API error messages
    shared/                  pipes and small components every feature uses, like the IBAN pipe
    features/<name>/         one folder per feature, with its own <name>.routes.ts
  testing/                   helpers for the tests only (a fake token, logging in)
```

Each feature adds its pages to its own `<name>.routes.ts`, never to `app.routes.ts`.

### The session

Logging in (`features/auth`) posts the email and password to `POST /api/auth/login`. The session service
(`core/auth/session.ts`) keeps the access token and its claims (`sub`, `roles`, `exp`) in signals, in memory
only, never in `localStorage`, `sessionStorage` or a cookie, so a reload means logging in again. A token
without valid `sub`, `exp` and `roles` claims is refused at login. The interceptor adds
`Authorization: Bearer <token>` to `/api/` requests and to nothing else, never to the login itself; when the
API answers 401 to a request that carried the current token, the session ends and the user goes back to the
login page with a notice and a `returnUrl`, which the login page follows only to a path inside the app. The
`loggedInGuard` and `adminGuard` (`canMatch`) keep pages from users who may not see them and end a session
whose `exp` has passed; the `guestGuard` keeps a logged-in user away from the login page. The API checks the
token and the role again on every request.

The fonts (Inter, Material Symbols) are installed from npm and bundled with the app, so nothing is loaded
from a CDN. Both are under the SIL Open Font License 1.1.

## Look

IronVault is a bank: people come to it to check what they have and to move it, and they have to trust
every figure on the screen. The look follows the name. A vault is a heavy iron frame around what matters,
so the app is an iron frame around a sheet of paper where the money is.

### Color

| Name | Hex | Role |
|---|---|---|
| Iron | `#18222D` | The frame: top bar and navigation rail. Blue-black steel, never pure black |
| Vault blue | `#2B4C72` | Seed of the primary palette: buttons, links, selected states (tone 40, `#406087`) |
| Brass | `#B8893A` | The only accent: the brand dial, the marker of the current page, focus on the frame |
| Paper | `#F3F5F7` | Background of the content area, a cool grey |
| Ink | `#16202B` | Text on paper; Slate `#55606E` for secondary text |
| Credit | `#1E6B47` | Incoming money only. Red (`#BA1A1A`) is kept for errors and warnings, not for debits |

The Material 3 palettes come from the seeds with the `@angular/material:theme-color` schematic
(`src/_theme-colors.scss`). Every color, size and font used by a component is a token in
`src/styles.scss`: components never contain a hex value or a pixel size.

### Type

One family, Inter, served from npm as a variable font: the face Revolut sets its text in. Revolut's headlines
use Aeonik Pro, a paid font that cannot be published in this repository; Inter's optical size axis gives big
headlines its display cut instead, set bold with tight spacing. Its figures have tabular forms for amounts,
and its `0`/`O` and `1`/`l`/`I` are easy to tell apart in an IBAN or a reference. Weights: 400 for text, 500
for labels, navigation and buttons, 600 for amounts, 700 for headings.
Scale in rem: 0.75, 0.875, 1, 1.25, 1.5, 2. Sentence case everywhere, no capital-letter labels.

### Layout

The frame is L-shaped: the iron top bar with the name and the user menu, and an iron rail with the six
sections. Inside it, the paper area holds the page, left aligned, at most 72 rem wide. Below 960 px the rail
folds away behind a menu button and opens over the content.

```
wide (960 px and more)                          narrow (down to 360 px)
+--------------------------------------------+  +----------------------------+
| (o) IronVault                       [ HG ] |  | [=] (o) IronVault   [ HG ] |
+------------+-------------------------------+  +----------------------------+
| | Accounts |  Accounts                     |  |  Accounts                  |
|   Cards    |                               |  |                            |
|   Transac. |  +-------------------------+  |  |  +----------------------+  |
|   Exchange |  | panel on paper          |  |  |  | panel                |  |
|   Notific. |  +-------------------------+  |  |  +----------------------+  |
|   Profile  |                               |  |                            |
+------------+-------------------------------+  +----------------------------+
  brass bar | marks the current page              [=] opens the rail over the page
```

### Principles

- The frame is iron, the money is paper. The chrome is dark and still; everything a customer reads sits
  on light paper with full contrast.
- Brass is spent in one place: it says where you are (the dial, the current page, keyboard focus on the
  frame). It is never decoration and never a button.
- Figures come first. Amounts are right aligned in tabular figures with the currency always shown, IBANs are
  printed in groups of four, cards only as `•••• 1234`.
- Motion only answers the user: a menu opens, the rail slides in. Nothing moves on its own, and nothing
  moves when the system asks for reduced motion.
- Every page designs its four states: loading, empty (with the next step), error (the API's problem detail
  and a retry) and loaded.
