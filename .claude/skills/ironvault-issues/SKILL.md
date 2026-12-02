---
name: ironvault-issues
description: Use in the IronVault repository when picking up a GitHub issue, asking or answering a question on an issue or PR, writing or updating a task spec, or checking what the other side said - issues are the specs and the channel between Hugo's and Nico's sessions. Covers labels and milestones, the spec template, how to ask (one question per comment, options and a recommendation), how to answer and change a spec, and how to find what waits for you.
---

# Issues: the specs and the channel

Hugo's and Nico's sessions run on different machines and never share a chat. GitHub is where they meet:

- every task is one issue; its body is the spec, its assignee is who builds it;
- questions, answers and spec changes are comments on that issue (or on its PR, for review matters);
- both sides read what waits for them at the start of every session.

Comments appear under the developer's GitHub account and the repo is public: write as that developer would,
plainly, and follow `ironvault-authorship`.

## Labels and milestones

| Label | Meaning |
|---|---|
| `ready` | The spec is complete. The assignee may start. |
| `needs-spec` | An outline. Nobody starts it; the lead turns it into a spec before its milestone. |
| `question` | A question in the thread waits for an answer. Whoever answers removes the label. |
| `backend`, `frontend` | Which part of the repo it touches. |

Milestones are the phases of `docs/team/PLAN.md`, with their due dates. Work in milestone order, then in issue
number order, unless the issue says it can run in parallel.

## Find what waits for you

```
gh issue list --assignee @me --label ready --state open            # what to build next
gh issue list --label question --state open                        # questions still open
gh search issues --repo gh0st3k/IronVault --mentions <your login> --state open --sort updated
gh pr list --author @me --state open                               # your PRs: reviews and comments
gh issue view <n> --comments                                       # one issue with its thread
```

## Ask a question

When the spec does not say enough (see "No guessing" in `ironvault-worker`), ask on the issue, never in code:

```
gh issue comment <n> --body-file <file>
gh issue edit <n> --add-label question
```

One question per comment, in this shape:

```
@gh0st3k Question about <the exact point of the spec>.
<What is unclear, in one or two sentences, with the file or endpoint it affects.>
Options: A) <...> B) <...>. I would take A because <reason>.
Meanwhile: <I wait / I continue with #<n>, which does not depend on it>.
```

Address the other side by login: `@gh0st3k` for the lead, `@Nicofs04` for Nico. Then stop working on the
unclear point. Do not implement your recommendation "provisionally".

## Answer a question

Answer in the same thread, so the history stays with the task:

```
@Nicofs04 <A or B, or the new rule>. <Why, in one sentence.>
```

If the answer changes the spec, also edit the issue body (`gh issue edit <n> --body-file <file>`) and add a
line under `Changes` at its end: `<date>: <what changed>`. Remove the `question` label.

## Write a spec (lead side)

Title: what the user or client gets, in plain words (`Open accounts for customers`). Body:

```
<Why this exists, in two or three sentences.>

Depends on: #<n> merged / nothing
Branch: <type>/<module>-<thing>
Read first: course pages <numbers>; <files in the repo>

Spec
<Endpoints, status codes, JSON fields, tables, class names: anything written in `code` is exact.>

Tests
<The cases, positive and negative.>

Out of scope: <what not to do>
Acceptance: <a short checklist>

Changes
<date>: <what changed>        (empty at first)
```

Label it `ready` only when someone else could build it without asking. Otherwise `needs-spec`.

## Progress and closing

- Starting: one comment with the branch name.
- Blocked: say so in the thread with what blocks it.
- The PR says `Closes #<n>`; the issue closes when the PR merges. Never close an issue by hand, except one the
  lead drops, with a comment saying why.
- New work found while building (a bug, a follow-up): the lead opens a new issue. Nico's side proposes it in a
  comment on the closest issue.
