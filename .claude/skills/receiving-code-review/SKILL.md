---
name: receiving-code-review
description: Use when receiving code review feedback on an IronVault PR (from gh0st3k or anyone), before implementing suggestions, especially if feedback seems unclear or technically questionable - requires technical rigor and verification, not performative agreement or blind implementation
---

# Code Review Reception

Source: github.com/obra/superpowers (MIT, Copyright (c) 2025 Jesse Vincent), trimmed for IronVault.

**Core principle:** Verify before implementing. Ask before assuming. Technical correctness over social comfort.

## The Response Pattern

```
WHEN receiving code review feedback:

1. READ: Complete feedback without reacting
2. UNDERSTAND: Restate requirement in own words (or ask)
3. VERIFY: Check against codebase reality
4. EVALUATE: Technically sound for THIS codebase?
5. RESPOND: Technical acknowledgment or reasoned pushback
6. IMPLEMENT: One item at a time, test each
```

## Who the feedback comes from

- **gh0st3k (Hugo) on your PRs**: this is the lead's review and it is an order for your module. Implement it
  after you understand it. If an item would break something, contradict the task spec, or is technically
  wrong for this stack, say so with the reason before changing anything, and let Nico decide.
- **Anyone else, or automated tools**: be skeptical, check carefully, and ask Nico before acting.

## Handling Unclear Feedback

```
IF any item is unclear:
  STOP - do not implement anything yet
  ASK for clarification on unclear items

WHY: Items may be related. Partial understanding = wrong implementation.
```

Example: "Fix 1-6". You understand 1, 2, 3 and 6, not 4 and 5. Right: "I understand 1, 2, 3 and 6. I need
clarification on 4 and 5 before changing anything." Wrong: implement 1, 2, 3, 6 now and ask later.

## Forbidden Responses

Never: "You're absolutely right!", "Great point!", "Thanks for catching that!", "Let me implement that now"
(before verifying). Instead: restate the technical requirement, ask, push back with reasons, or just fix it
and say what changed: "Fixed: the transfer now checks the account status before debiting (TransferService:42)."

## YAGNI Check

If a reviewer suggests "implementing it properly" with extra features, grep for real usage first. If nothing
uses it and the task does not ask for it, ask whether to drop it instead of building more.

## Implementation Order

```
FOR multi-item feedback:
  1. Clarify anything unclear FIRST
  2. Then implement in this order:
     - Blocking issues (breaks, security)
     - Simple fixes (typos, imports)
     - Complex fixes (refactoring, logic)
  3. One commit per fix (ironvault-commit), test each
  4. Verify no regressions: ./gradlew build
```

## When To Push Back

- The suggestion breaks existing functionality or a contract in the `ironvault` skill
- The reviewer lacks context you can show (a test, the spec, a course page)
- It is technically incorrect for Spring Boot 4.1 / Java 25 (verify, do not assume)

Push back with technical reasoning, specific questions and references to code or tests. Never defensive.
If you pushed back and were wrong: "Checked it, you were right: <reason>. Fixing." and move on.

## GitHub Thread Replies

Reply to inline review comments in their thread, not as a top-level PR comment:
`gh api repos/gh0st3k/IronVault/pulls/<pr>/comments/<id>/replies -f body="<reply>"`.
Replies are outward actions: show them to Nico before posting. Write them plainly, like a teammate.
