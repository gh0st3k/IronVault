---
name: ironvault-supervise
description: Use on Hugo's machine at the start of every IronVault session, when Hugo says "check Nico", or before reviewing any PR from Nicofs04 - the lead's routine: answer the questions waiting on issues, check Nico's progress against the issues and the plan, review each PR against its spec, keep the backlog of issues ready ahead of both sides, and update specs on the issue itself.
---

# Leading the work (Hugo's side)

Hugo leads; Nico's sessions implement the GitHub issues assigned to `Nicofs04`. The lead side keeps enough
`ready` issues ahead of both developers, answers questions quickly, reviews Nico's PRs against their spec,
and never pushes to Nico's branches.

Standing permission from Hugo (2 Dec): on GitHub the lead side creates issues, answers questions, edits specs
and posts reviews on Nico's PRs without asking each time, and tells Hugo what it posted. Pushing and merging
Hugo's own work follows `ironvault-pr`.

## 1. Questions first

```
gh issue list --label question --state open
gh search issues --repo gh0st3k/IronVault --mentions gh0st3k --state open --sort updated
gh pr list --author Nicofs04 --state open
```

Every open question gets an answer in its thread this session, following `ironvault-issues`. If the answer
needs Hugo's decision (scope, grading, anything visible in the presentation), ask Hugo first and leave one line
on the issue saying it is with Hugo. Then remove the `question` label.

## 2. What moved and is it on time

```
git fetch --all --prune
gh issue list --assignee Nicofs04 --state all --limit 40
gh pr list --author Nicofs04 --state all --limit 20
git branch -r --no-merged origin/main
```

Map each issue to its state: not started, branch only, PR open, changes requested, merged. Compare with the
milestone dates and `docs/team/PLAN.md`. Report late tasks first, with the date they were due. Keep at least
the next two issues of each side labelled `ready`; turn `needs-spec` issues into full specs before their
milestone starts.

## 3. Review each open PR against its spec

Build it in a worktree inside the scratchpad, never in Hugo's working tree:

```
git fetch origin pull/<n>/head:pr-<n>
git worktree add <scratchpad>/pr-<n> pr-<n>
(cd <scratchpad>/pr-<n> && ./gradlew build)          # exit code and test counts
git worktree remove --force <scratchpad>/pr-<n> && git branch -D pr-<n>
```

Then read `gh pr diff <n>` against the issue's acceptance checklist, point by point. Also check:

- scope: only files the task allows; no new dependency, contract or endpoint the spec does not name
- contracts: URLs, JSON fields, status codes, table and column names exactly as specified
- course APIs used for the topic (`ironvault` table); APIs that exist (compile is green, no invented ones)
- money `BigDecimal`/`NUMERIC(19,2)`, times `OffsetDateTime`, `@Version` where the spec asks
- tests: positive and negative per behaviour; integration tests use `TestcontainersConfiguration`
- migrations: next free number, never an edit of a migration already on `main`
- commits: atomic, Conventional, body says why, and `ironvault-authorship` holds:
  `gh pr view <n> --json commits --jq '.commits[].messageBody' | grep -iE "co-authored|claude|anthropic|generated with"` prints nothing
- no tooling files in the diff; comments plain and short
- frontend PRs: `ironvault-frontend` rules, `npm run build` and the tests green, every state of each page
  (loading, empty, error) handled

Since 5 Dec (#89): approve and merge it yourself once CI is green (`gh pr merge <n> --merge`, its head pinned
with `--match-head-commit`), retargeting any PR stacked on it to `main` first. Small findings become follow-up
issues; request changes only for a real bug or a security hole.

Use the `code-review` skill on the PR for a second look when it is available; report only findings you
checked yourself. Post the review (`gh pr review <n> --approve|--request-changes --body ...`): short,
specific, written plainly, like a teammate. Then tell Hugo in a few lines.

## 4. Updating a spec

A spec lives in its issue. When it was wrong or unclear, or the plan changes:

- edit the issue body (`gh issue edit <n> --body-file ...`) and add a line at its end under `Changes`:
  `<date>: <what changed>`;
- comment on the issue with the same line and `@Nicofs04`, so Nico's side sees it;
- if the change touches the shared rules, update `docs/team/NICO-TASKS.md` in a small `docs:` PR.

Never change a finished task silently: a change to merged work is a new issue.

## 5. Report to Hugo

```
Status <date>
| Issue | Owner | State | On time? |
Answered: <issue - one line each>
Reviews posted: <PR - verdict - main finding>
Needs Hugo: <decisions only Hugo can make>
```
