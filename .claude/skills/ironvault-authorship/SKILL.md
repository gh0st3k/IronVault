---
name: ironvault-authorship
description: Use in the IronVault repository before writing anything that goes into the repo or onto GitHub - commits, PR titles and bodies, issues, comments, reviews, code comments and documents - on either developer's machine. The work is the developer's - no AI attribution, trailers or mentions anywhere, commits only as the configured git user at their real time, nothing committed or pushed for the other developer, and personal tool files kept out. Covers what is enforced by the hooks and settings and what must be checked by hand.
---

# Authorship: the work is the developer's

Each developer is the author of everything that comes from their machine. The agent is a tool, like the IDE:
it does not sign, co-sign or appear anywhere. This holds on both sides, in every session.

## Never, anywhere

In commits, PRs, issues, comments, reviews, code, code comments, documents and the study notes:

- trailers or footers: `Co-Authored-By`, `Generated with ...`, `Claude-Session`, session links, bot emojis;
- the names of the tool or of its maker, "AI", "assistant", "language model", "as an AI", or a signature line
  of any kind;
- wording that says who typed it ("I generated", "the agent wrote"). Write as the developer: "we", or plain
  statements about the code.

The agent's shared instruction files (`CLAUDE.md`, `.claude/`) are the one place that names the tool, because
they are configuration for it.

## Who and when

- Commit only as the configured git user (`git config user.name`). Never `--author`, never `--date`, never
  `GIT_AUTHOR_*` or `GIT_COMMITTER_*`.
- Commit when the work is done and green, at its real time. Never wait, sleep or schedule to space commits
  out or bunch them up.
- Never commit, push or open a PR for the other developer, and never push to their branches.
- Commits are many and atomic (`ironvault-commit`): the history should show how the work was really built.

## What is enforced, and what is not

| Guard | Covers |
|---|---|
| `.claude/settings.json` (`attribution` empty) | the tool adds no commit trailer and no PR footer |
| `.githooks/commit-msg` | rejects trailers and any mention of the tool in commit messages |
| `.githooks/pre-commit` | blocks personal tool files and trailers in staged code |
| `.gitignore` | keeps `CLAUDE.local.md`, `.claude/settings.local.json`, `.remember/`, `.mcp.json` out |

The hooks need `git config core.hooksPath .githooks` once per clone, and are never bypassed
(`--no-verify` is forbidden).

Nothing guards GitHub text. Before posting a PR body, issue, comment or review, check the text:

```
grep -iE "claude|anthropic|co-authored|generated with|language model|as an ai" <file with the text>
```

It must print nothing. Before a push, the same check on the branch:

```
git log --format=%B origin/main..HEAD | grep -iE "co-authored|claude|anthropic|generated with"
git diff origin/main...HEAD -- . ':(exclude).claude' ':(exclude)CLAUDE.md' | grep -iE "^\+.*(co-authored|generated with)"
```

## If something slipped through

Say so plainly to the developer. A local commit: amend it if it is the last and unpushed, otherwise reword
before the push. A pushed commit: do not rewrite pushed history on your own; tell the developer. A GitHub
comment or body: edit it (`gh issue comment --edit-last`, `gh pr edit`, `gh issue edit`).
