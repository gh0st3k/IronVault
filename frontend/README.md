# IronVault web app

The Angular web app of IronVault, in front of the REST API of this repository.

```
npm ci
npx ng serve
```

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

One family, IBM Plex Sans, served from npm. It was drawn for an engineering company, its figures have
tabular forms for amounts, and its `0`/`O` and `1`/`l`/`I` are easy to tell apart in an IBAN or a
reference. Weights: 400 for text, 500 for labels, navigation and buttons, 600 for headings and amounts.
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
