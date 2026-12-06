---
name: ironvault-pr
description: Use when starting a task, creating an issue or branch, pushing, opening, updating, reviewing or merging a pull request in the IronVault repository - the issue -> branch -> small PR -> teammate review -> merge discipline, with the PR gate where the developer reviews the whole branch and approves every outward action.
---

# Issues, branches and PRs in IronVault

`main` is protected: changes arrive only through a PR with green CI and one approval from the other
teammate. Hugo is `gh0st3k`, Nico is `Nicofs04`. One task = one issue = one branch = one small PR that
closes it.

Everything visible on GitHub (issue, push, PR, review, comment, merge) is an outward action: show it to the
developer and do it only after an explicit yes, unless a standing permission below or in the developer's
`CLAUDE.local.md` covers it. Everything written there follows `ironvault-authorship`.

## Start a task

The lead creates the issues for both sides, with the spec in the body (`ironvault-issues`). Take the next
`ready` one assigned to you:

```
gh issue list --assignee @me --label ready --state open
git switch main && git pull --ff-only
git switch -c <branch from the issue>              # feat/account-iban, fix/customer-validation
```

Work that has no issue yet gets one before the first commit: the lead creates it; Nico's side asks for it in a
comment on the closest issue.

Branch types match commit types: `feat`, `fix`, `test`, `refactor`, `docs`, `chore`, `ci`.

## While working

Commit with `ironvault-commit`. Keep the PR under about 300 changed lines; if it grows, finish what is there
and open a follow-up issue for the rest.

If `main` moved on and the branch is not pushed yet: `git fetch origin && git rebase origin/main`, then build
again. Once a branch is pushed and reviewed, add new commits instead of rewriting history.

## The PR gate (before the first push of a branch, and before each later push)

1. `git fetch origin && git log --oneline origin/main..HEAD`: the commits are the ones you expect.
2. Run the `code-review` skill on the branch if it is available, otherwise review `git diff origin/main...HEAD`
   yourself against the checklist in `ironvault-commit`. Fix real findings with new commits.
3. `./gradlew build` on the final state: exit 0, read the test counts.
4. Check no tooling file and no AI mention is in the branch:
   `git diff --name-only origin/main...HEAD` and `git log --format=%B origin/main..HEAD | grep -iE "co-authored|claude|anthropic|generated with"` (must print nothing).
5. Show the developer, in this order:
   - the commit list and `git diff --stat origin/main...HEAD`
   - the study note `../curso-notas/study/<branch>.md`: per commit what and why, plus the questions the
     teacher could ask and the answers
   - the PR title and body you will use
6. Wait. Only an explicit yes pushes. Questions or changes: adjust and show again.

## Open the PR

```
git push -u origin HEAD
gh pr create --base main --title "<type>: <subject>" --reviewer <teammate> --assignee @me --body "<body>"
```

Body template (plain, no AI lines; the `attribution` setting keeps Claude Code from adding any):

```
## What
<one or two sentences>

## Why
<the reason, the course topic it covers if any>

## How to test
<request in src/request.http, test class names, or curl lines>

Closes #<issue>
```

Then `gh pr checks --watch` until CI finishes. Red CI: fix with a new commit, run the gate again, push.

## Review the teammate's PR

```
gh pr view <n> --comments
gh pr diff <n>
```

Build it in a separate worktree so your own work stays untouched:

```
git fetch origin pull/<n>/head:pr-<n>
git worktree add ../ironvault-pr-<n> pr-<n> && (cd ../ironvault-pr-<n> && ./gradlew build)
git worktree remove ../ironvault-pr-<n> && git branch -D pr-<n>
```

Look for: scope outside the task, wrong module boundaries, broken contracts (see `ironvault`), missing
tests, REST rules, money as anything but `BigDecimal`, secrets or hashes in responses, tooling files or AI
mentions in the diff. Draft the review and show it to the developer before posting:

```
gh pr review <n> --approve --body "<short, specific>"
gh pr review <n> --request-changes --body "<what and why>"
```

## Answer review comments on your PR

Load `receiving-code-review`. Comments from the other teammate are reviewed like any other feedback: check
them against the code, fix with new commits, reply in the thread. Show the replies to the developer first.

## Merge

Only when CI is green, the teammate approved, and the developer says merge:

```
gh pr merge <n> --merge --delete-branch           # merge commit, never squash: the atomic commits stay
git switch main && git pull --ff-only
```

Never merge without the approval, never push to `main`, never force-push `main`.

Nico's PRs (since 6 Dec): Nico's side turns on auto-merge right after opening the PR
(`gh pr merge <n> --auto --merge`), so GitHub merges it when gh0st3k approves and CI is green. The approval is
still the gate.

A PR based on another PR's branch (stacked) is retargeted before the lower one merges:

```
gh pr edit <upper> --base main                    # first, while the lower branch still exists
gh pr merge <lower> --merge --delete-branch
```

`--delete-branch` deletes the lower branch through the API, and GitHub then closes every PR based on it
instead of retargeting it. A PR closed that way reopens only once its base branch exists again.

Exception decided by Hugo on 1 Dec: Hugo's own PRs go through the gate above on his machine (with the
`code-review` skill) instead of waiting for Nico. Once CI is green and Hugo has said yes, Hugo merges them as
repository admin: `gh pr merge <n> --merge --delete-branch --admin`. Only after `gh pr checks <n>` shows every
check passed. Nico's PRs never use this: they need gh0st3k's approval.

Standing permission from Hugo (1 Dec, 18:04), on Hugo's machine only: for Hugo's own branches the gate no longer
waits for a yes. Once steps 1-4 pass, create the issue, push, open the PR, wait for green CI and merge as admin,
then report. Still ask first for: branch protection changes, anything that rewrites pushed history.

Since 2 Dec (10:02) reviews of Nico's PRs are also posted from Hugo's machine without asking, once the
`ironvault-supervise` check is done. Since 5 Dec (#89) the lead side also merges them once approved and green,
so Nico's side never waits for a merge; small findings become follow-up issues instead of change requests.
