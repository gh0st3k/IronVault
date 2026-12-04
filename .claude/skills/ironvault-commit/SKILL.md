---
name: ironvault-commit
description: Use whenever you are about to commit in the IronVault repository - the atomic commit flow where the agent self-reviews each commit against a checklist, proves the build is green, and commits locally; the developer reviews the whole branch before any push. Covers splitting work into atomic commits, staging, the self-review checklist, Conventional Commit messages and what never goes into a commit.
---

# Committing in IronVault

One commit = one logical change that builds on its own. The agent reviews and commits locally; the developer
reviews the whole branch at the PR gate (`ironvault-pr`) before anything leaves the machine.

## 1. Is it one change?

Commits are many and small. A commit does one thing that makes sense on its own: one function, one test, one
config line, one migration, one rename, one documentation page. Every commit leaves the repo green (it builds
and its tests pass), and stays under about 200 changed lines unless it is a test or a document that cannot be
split. No filler commits: each one is useful on its own. If the working tree mixes several changes, commit them
separately, smallest first. Split by file with `git add <path>`; interactive
`git add -p` is not available, so plan the work so each change lives in its own files, or stash the
unrelated part (`git stash push -- <path>`) while you verify.

If a commit would introduce a bug that the next commit fixes, fold the fix in instead. History should not
show a bug arriving and leaving on the same branch.

## 2. Stage exact paths

```
git add path/one path/two
git diff --staged --stat
```

Never `git add .`, `git add -A` or `git commit -a`. The stat must list only the files you meant.

## 3. Self-review checklist (all must be true, or fix first)

1. The staged diff is exactly one logical change and matches the task. Nothing from outside your modules.
2. No personal tool files (under `.claude/` only the shared skills and settings, no `CLAUDE.local.md`,
   `.remember/`, `.mcp.json` or course notes), no secrets, no
   passwords, hashes, full card numbers or personal data in responses or logs.
3. Every annotation, class and property used is confirmed (course page, docs or jar), not remembered.
4. The API the course teaches for this topic is the one used (see the table in `ironvault`).
5. New behaviour has a positive and a negative test.
6. Comments are short, plain, say why. No numbered lists, no emojis, nothing that sounds generated.
7. **Fresh evidence the commit is green**: run the build on what is staged, with unstaged work stashed:

```
git stash push --keep-index -m wip      # only if there are unstaged changes
./gradlew build                         # needs Docker for Testcontainers
git stash pop                           # only if you stashed
```

Read the result: exit code 0, and the test counts in `build/test-results/test/*.xml` (no failures, no
errors, nothing skipped that should run). Never commit red. Never `--no-verify`.

If any point fails twice after honest attempts, stop and tell the developer what is wrong.

## 4. The message

Conventional Commits, English:

```
<type>: <imperative subject, 50 chars max, no period>

<body: why the change, what it enables, wrapped at 72. Optional when the subject says it all.>
```

Types: `feat` new behaviour, `fix` bug, `test` only tests, `refactor` same behaviour better code,
`docs`, `chore` config or tooling, `ci` pipeline, `build` dependencies.

- Subject describes this diff only, not what the next commits will do.
- Body says why, not a list of files. The diff already shows the files.
- No trailers of any kind (`Co-Authored-By`, `Generated with`, session ids), no emojis, no AI mentions.
  The `commit-msg` hook in `.githooks/` rejects them.

Good (from this repo):

```
feat: return 400 and 409 for client errors

InvalidInputException maps to 400 Bad Request and DuplicateResourceException to 409 Conflict,
both as ProblemDetail. Without a handler any exception becomes a 500, so the client could not
tell its own mistake from a server failure and fix the request.
```

Bad: `Fixed customers entity and sql, added added Argon2 pasword encoder with unit tests and added
dependencies` (past tense, several changes, no why).

## 5. Commit and note it

```
git commit -m "<subject>" -m "<body>"
git log --oneline -1
```

Then add one entry to the branch study note `../curso-notas/study/<branch-name>.md` (outside the repo):
the commit subject, two plain lines on why, and one question the teacher could ask about it with the answer.
The developer reads this note at the PR gate and uses it to defend the work on 16 Dec.

The commit uses the repo's configured identity. Never pass `--author` or `--date`, never set
`GIT_AUTHOR_*`/`GIT_COMMITTER_*`, never commit for the other teammate, never wait on purpose to space
commits out. `--amend` only on the last commit, only if it is not pushed, and only after checking nothing
else is staged (amend takes everything staged).

Do not push after each commit. Pushing is an outward action and goes through the PR gate in `ironvault-pr`.
