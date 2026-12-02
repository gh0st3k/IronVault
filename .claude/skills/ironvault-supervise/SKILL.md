---
name: ironvault-supervise
description: Use on Hugo's machine at the start of every IronVault session, when Hugo says "check Nico", or before reviewing any PR from Nicofs04 - the lead's check of Nico's Claude against NICO-TASKS.md: what moved on GitHub, is it on schedule, does each PR match its spec and the rules, and what feedback or spec update to send back.
---

# Supervising Nico's work (lead side)

Hugo leads; Nico's sessions implement `docs/team/NICO-TASKS.md`. This check finds out what they
did, compares it with the spec, and prepares feedback. It never pushes to Nico's branches and never posts
anything without Hugo's yes.

## 1. What moved

```
git fetch --all --prune
gh pr list --author Nicofs04 --state all --limit 20
gh issue list --assignee Nicofs04 --state all --limit 30
git log --oneline --all --author=Nico --since="3 days ago"
git branch -r --no-merged origin/main
```

## 2. On schedule?

Map each task in NICO-TASKS.md to its state: not started, branch only, PR open, changes requested, merged.
Compare with the phase dates in `docs/team/PLAN.md`. A task that should be merged and has no PR is late.
Report late tasks first, with the date they were due.

## 3. Review each open PR against its spec

Build it in a worktree inside the scratchpad, never in Hugo's working tree:

```
git fetch origin pull/<n>/head:pr-<n>
git worktree add <scratchpad>/pr-<n> pr-<n>
(cd <scratchpad>/pr-<n> && ./gradlew build)          # exit code and test counts
git worktree remove --force <scratchpad>/pr-<n> && git branch -D pr-<n>
```

Then read `gh pr diff <n>` against the task's acceptance checklist, point by point. Also check:

- scope: only files the task allows; no new dependency, contract or endpoint the spec does not name
- contracts: URLs, JSON fields, status codes, table and column names exactly as specified
- course APIs used for the topic (`ironvault` table); APIs that exist (compile is green, no invented ones)
- money `BigDecimal`/`NUMERIC(19,2)`, times `OffsetDateTime`, `@Version` where the spec asks
- tests: positive and negative per behaviour; integration tests use `TestcontainersConfiguration`
- migrations: next free number, never an edit of a migration already on `main`
- commits: atomic, Conventional, body says why, no trailers or AI mentions:
  `gh pr view <n> --json commits --jq '.commits[].messageBody' | grep -iE "co-authored|claude|anthropic|generated with"` prints nothing
- no tooling files in the diff; comments plain and short

Use the `code-review` skill on the PR for a second look when it is available; report only findings you
checked yourself.

## 4. Report to Hugo

Short, in this shape:

```
Nico status <date>
| Task | State | On time? |
Findings on PR #n: <file:line - problem - fix>, most important first
Verdict: approve / request changes
Spec changes needed: <none / what>
```

Then draft the review (`gh pr review <n> --approve|--request-changes --body ...`) and post it only after
Hugo's yes. Reviews are short, specific and written plainly, like a teammate.

## 5. Updating the orders

When the spec was wrong, unclear, or the plan changes: edit `docs/team/NICO-TASKS.md`, bump its version and add
a line to its changelog, in a small `docs:` PR of Hugo's (same gate and merge as his other PRs). Nico's sessions
read it from `main`. Tell Hugo what changed in one or two lines, so Nico knows to pull.
Never change a task Nico's Claude already finished without saying so in the changelog.
