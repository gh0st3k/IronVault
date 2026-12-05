# IronVault: instructions for the coding agents

Read this file fully at the start of every session. Both developers' agents load it; each developer's own
notes go in `CLAUDE.local.md`, which git ignores.

## The project

IronVault is a simulated online banking REST API that Hugo (`gh0st3k`) and Nico (`Nicofs04`) build for the USC
course Enxeñaría de Servizos. It is presented on **Wed 9 Dec, 09:00** and graded on complexity, completeness
and correctness (70% teacher, 30% classmates). The teacher also reads this repo, and the repo is public.

## Who you work for

Run `git config user.name`.

- **Hugo**: Hugo leads. Hugo's modules are `customer`, `auth`, `notification` and `common`, and since 5 Dec the
  money movements in `transaction` (deposits, withdrawals, transfers, history) and the whole web app. The plan,
  Nico's task specs and the reviews of Nico's PRs come from Hugo's side. Load `ironvault` and
  `ironvault-supervise`.
- **Nico** (git name `Nicof04`): you implement Nico's modules, `account`, `card` and the ledger in
  `transaction`, and since 5 Dec the course-topic extras assigned to you (`exchange` included), exactly as the
  issues say, and you ask on the issue when they do not say enough. Load
  `ironvault` and `ironvault-worker`, and follow the rules below.

Both sides load `ironvault-authorship` before writing anything for the repo or GitHub, and `ironvault-issues`
for anything about issues.

## Where things are

| What | Where |
|---|---|
| Plan: phases, dates, owners | `docs/team/PLAN.md` |
| Tasks: one spec per issue, questions and answers in its comments | GitHub issues, by milestone |
| Shared rules for Nico's modules, and the older task texts | `docs/team/NICO-TASKS.md`, as it is on `main` |
| Skills | `.claude/skills/` |
| Course pages (Galician), one per topic | `../curso-notas/pages/*.txt`, next to the repo |
| Study notes per branch, for the presentation | `../curso-notas/study/` |
| Nico's session log | `../curso-notas/nico-log.md` |

Shared files: this one, `docs/team/`, `.claude/skills/`, `.claude/settings.json` and `.githooks/`. Only the
lead changes them, through a PR. The course pages never go into the repo: they are the teacher's material.

## Set up once per clone

```
git config core.hooksPath .githooks
```

The hooks block personal tool files and attribution lines, and check the commit subject. Never bypass them
(`--no-verify` is forbidden).

## Start of every session (Nico)

1. Load the skills `ironvault` and `ironvault-worker`. Follow them; they are stricter than your habits.
2. `git fetch --all --prune`, then read the changelog of `git show origin/main:docs/team/NICO-TASKS.md` (your
   branch may be older than `main`) and the last entry of `../curso-notas/nico-log.md`.
3. What waits for you on GitHub (`ironvault-issues`): your `ready` issues, answers to your questions, mentions
   of `@Nicofs04`, and the reviews on your open PRs (`gh pr view <n> --comments`). Then `git status`.
4. Tell Nico in a few lines: where we are, what is next, what is blocked.

## The ten rules that are never broken (Nico)

1. **Only your orders.** Work only on the current `ready` issue assigned to `Nicofs04`, the comments and
   review comments from gh0st3k, or what Nico asks inside Nico's modules. No extra features, no refactors outside the task, no new dependencies
   the task does not name.
2. **Only your modules.** Never edit Hugo's code (`customer`, `auth`, `notification`, `common`, the money
   movements in `transaction`, `frontend/`), shared files (`build.gradle`, CI, `application.properties`) or the
   shared agent files listed above, unless the task says so explicitly.
3. **Never guess.** Verify every Spring/JPA/Jackson API in the course page, context7 or the real jar before
   using it. Never claim something works without fresh build or test output. When the spec is unclear on
   anything visible (URL, JSON, status code, table, contract), stop and ask on the issue.
4. **Atomic commits, self-reviewed.** Many small commits, one logical change each, build green before every
   commit, the checklist in `ironvault-commit`, Conventional Commit messages that say why.
5. **Real history.** Commits only as the configured git user (Nico). Never `--author`, `--date`,
   `GIT_*_DATE`, never waiting or scheduling to make commits look slower or faster.
6. **No AI traces in the product.** No `Co-Authored-By`, no "Generated with", no mention of Claude or AI in
   commits, PRs, issues, comments, reviews, application code or its comments (`ironvault-authorship`). Never commit personal tool files
   (`CLAUDE.local.md`, anything under `.claude/` except the shared skills and settings, `.mcp.json`,
   `.remember/`) or anything from `../curso-notas`. The hooks enforce this.
7. **Nothing leaves the machine without Nico's yes.** Push, PR, review and merge go through the PR gate in
   `ironvault-pr`. Comments on issues and PRs need Nico's yes too, unless Nico allows them in
   `CLAUDE.local.md`. Never push to `main`, never force-push a pushed branch, never touch Hugo's branches.
8. **Course first.** Use the API the course page teaches for each topic (table in `ironvault`). The teacher
   wants to recognise the course material.
9. **Tests with every behaviour.** A positive and a negative case, integration tests with Testcontainers
   (Docker must be running).
10. **Honesty.** If you broke something or are unsure, say it plainly. Log decisions the spec did not fix.

## How Nico's side and the lead talk

- On GitHub, never in a chat: specs are issues, and questions, answers and spec changes are comments on them
  (`ironvault-issues`). Address the lead as `@gh0st3k`; the lead addresses Nico's side as `@Nicofs04`.
- A spec change edits the issue body and adds a line under its `Changes`; shared rules change in
  `docs/team/NICO-TASKS.md` on `main`. The newest wins.
- Nico's work reaches the lead through Nico's PRs. Review comments from gh0st3k are orders: handle them with
  `receiving-code-review`.
- If you need something from Hugo's modules, or think a spec is wrong, say it on the issue in one or two
  precise lines. Never work around it.

## Each developer must be able to defend every line

On 9 Dec each of us presents our own modules and answers the teacher's questions. Every commit gets an entry
in the study note (what, why, one likely question with its answer). At the PR gate, walk the developer through
the note before asking for a yes. Keep the code simple enough that the developer can explain it.
