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
npm run check-translations   # every text marked for translation is in Spanish and Galician (see "Languages")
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
only, never in `localStorage`, `sessionStorage` or a cookie written by JavaScript. A reload starts without
it: before the first page opens, `core/auth/restore-session.ts` asks for a new one with the HttpOnly refresh
cookie, so the session survives. A token without valid `sub`, `exp` and `roles` claims is refused at login.
The interceptor adds
`Authorization: Bearer <token>` to `/api/` requests and to nothing else, never to the login itself; when the
API answers 401 to a request that carried the current token, the session ends and the user goes back to the
login page with a notice and a `returnUrl`, which the login page follows only to a path inside the app. The
`loggedInGuard` and `adminGuard` (`canMatch`) keep pages from users who may not see them and end a session
whose `exp` has passed; the `guestGuard` keeps a logged-in user away from the login page. The API checks the
token and the role again on every request.

The fonts (Inter, Material Symbols) are installed from npm and bundled with the app, so nothing is loaded
from a CDN. Both are under the SIL Open Font License 1.1.

## Languages

The web app speaks English, Spanish and Galician, through the official Angular i18n (`@angular/localize`).
The templates keep their English text and mark it with `i18n`, or `i18n-<attribute>` for an `aria-label`, a
placeholder or an `alt`, and a readable id: `<h1 i18n="@@landing.hero.title">`. Text written in TypeScript,
such as a snack bar or a route title, uses `` $localize`:@@id:Text` ``. The translations are
`public/i18n/es.json` and `public/i18n/gl.json`, in the JSON format `ng extract-i18n` writes.

- Which language: the one the visitor chose with the globe, in the top bar, the landing header and the frame
  of log in and register, kept in `localStorage` under `iv-language`; otherwise the first language of the
  browser the app has (`gl-ES` is Galician); otherwise English. The globe names each language in its own
  language: English, Español, Galego.
- One build for the three: before the app starts, `main.ts` loads the file of that language and hands it to
  `loadTranslations`, sets `<html lang>` and provides `LOCALE_ID`, so dates, numbers and amounts follow the
  language: `€1,373.00` in English, `1.373,00 €` in Spanish and Galician. `$localize` translates each text
  once, so choosing another language reloads the page, and the refresh cookie keeps the session. A file that
  cannot be loaded leaves the app in English, and so do the tests, which load none.
- What stays in English: the API's own words. The problem details it sends (`title`, `detail`, the field
  errors) are shown as the server writes them. IronVault and IRON VAULT are never translated.
- A new text gets a new id and its translation in both files. `npm run check-translations` extracts the
  marked texts into `dist/i18n/messages.json` and fails when a file lacks one, when a translation lost a
  placeholder of its source (`{$INTERPOLATION}` for an amount, `{$START_TAG_STRONG}` for a bold part), since
  `$localize` would then show the English text, or when a file keeps a text the app no longer has.

Spanish and Galician address the customer as tú and ti, and the Galician follows the RAG norm. The same words
on every page:

| English | Spanish | Galician |
|---|---|---|
| Accounts | Cuentas | Contas |
| Cards | Tarjetas | Tarxetas |
| Movements, transactions | Movimientos | Movementos |
| Transfer | Transferencia | Transferencia |
| Deposit | Ingresar, ingreso | Ingresar, ingreso |
| Withdraw | Retirar, retirada | Retirar, retirada |
| Balance | Saldo | Saldo |
| Statement | Extracto | Extracto |
| Standing order | Transferencia periódica | Transferencia periódica |
| Exchange | Cambio de divisas | Cambio de divisas |
| Log in, log out | Iniciar sesión, cerrar sesión | Iniciar sesión, pechar sesión |
| Register | Registrarse | Rexistrarse |
| Password | Contraseña | Contrasinal |
| Notifications | Notificaciones | Notificacións |
| Audit log | Registro de auditoría | Rexistro de auditoría |
| Daily limit | Límite diario | Límite diario |
| Block | Bloquear | Bloquear |
| Try again | Reintentar | Tentar de novo |
| Load more | Cargar más | Cargar máis |
| Date of birth | Fecha de nacimiento | Data de nacemento |

## Look

IronVault is a bank: people come to it to check what they have and to move it, and they have to trust
every figure on the screen. Since 8 Dec the look follows Revolut's: black and white carry the app, and one
blue is kept for small details. The structure keeps the name: a black frame around a sheet of paper where
the money is.

### Color

| Name | Hex | Role |
|---|---|---|
| Iron | `#000000` | The frame: top bar, navigation rail, the total balance and the dark sections of the landing page. Filled buttons on light ground |
| White | `#FFFFFF` | Panels, text on the frame, filled buttons on black ground |
| Blue | `#0666EB` | Revolut's blue, only for details: links, focused fields, focus rings, the marker of the current page, the card chip, the dot on the bell. Seed of the primary palette. `#4D94FF` on black |
| Paper | `#F4F4F5` | Background of the content area, a neutral grey |
| Ink | `#191C1F` | Text on paper; Slate `#5F6168` for secondary text |
| Credit | `#1E6B47` | Incoming money only. Red (`#BA1A1A`) is kept for errors and warnings, not for debits |
| Night | `#0A3D9E`, `#0B1D4D` | Only behind the log in and register forms: a deep blue and a navy glow on black, blurred until they read as light. White text keeps 9.7:1 on the brighter one |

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

### The mark

The wordmark is the name in spaced Inter bold capitals, IRON VAULT, with the vault wheel as its O
(`shared/brand.ts`): the wheel is drawn at the size of Inter's capital O and stands on the baseline, and screen
readers hear "IronVault". Wheel and letters take the text color of their ground: white on the frame, ink on paper. The
wheel alone is the favicon, white on a black tile, and sits in the middle of the landing page's QR code.

### Layout

The frame is L-shaped: the iron top bar with the name and the user menu, and an iron rail with the six
sections. Inside it, the paper area holds the page, left aligned, at most 72 rem wide. Below 960 px the rail
folds away behind a menu button and opens over the content.

```
wide (960 px and more)                          narrow (down to 360 px)
+--------------------------------------------+  +----------------------------+
| IR(O)N VAULT                        [ HG ] |  | [=] IR(O)N VAULT    [ HG ] |
+------------+-------------------------------+  +----------------------------+
| | Accounts |  Accounts                     |  |  Accounts                  |
|   Cards    |                               |  |                            |
|   Transac. |  +-------------------------+  |  |  +----------------------+  |
|   Exchange |  | panel on paper          |  |  |  | panel                |  |
|   Notific. |  +-------------------------+  |  |  +----------------------+  |
|   Profile  |                               |  |                            |
+------------+-------------------------------+  +----------------------------+
   blue bar | marks the current page              [=] opens the rail over the page
```

### Principles

- The frame is iron, the money is paper. The chrome is dark and still; everything a customer reads sits
  on light paper with full contrast.
- Blue is spent on details: it says where you are and what you can follow (the current page, links,
  keyboard focus). It is never a button: buttons are black on light ground and white on black.
- Figures come first. Amounts are right aligned in tabular figures with the currency always shown, IBANs are
  printed in groups of four, cards only as `•••• 1234`.
- Motion only answers the user: a menu opens, the rail slides in. Nothing moves on its own, and nothing
  moves when the system asks for reduced motion.
- Every page designs its four states: loading, empty (with the next step), error (the API's problem detail
  and a retry) and loaded.
