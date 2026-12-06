# Branch audit — 2026-11-14 snapshot

This file is a snapshot of the repository's branches as they stood on
2026-11-14. A "branch audit" is a check of what branches exist, what each
one contains, and which ones are safe to delete. This audit records five
branches, their tips, and their purpose, so a later reader can tell what
the repository looked like before the 2026-11-20 deletions changed it.

## Contents

- [Status — read this first](#status--read-this-first)
- [The five branches](#the-five-branches)
- [What the audit found](#what-the-audit-found)
- [How to read this snapshot](#how-to-read-this-snapshot)

## Status — read this first

**This snapshot is superseded in one respect.** An archival banner dated
2026-12-02 records that the deletions of 2026-11-20 superseded the
audit's conclusion that "all five branches must stay". Some of the five
branches were deleted on 2026-11-20, as part of the archival programme,
and the audit's recommendation no longer stands. The snapshot below is
still accurate as a record of 2026-11-14: the branches, tips, and purposes
it lists are what they were on that date. What is superseded is the
recommendation, not the facts. For the current branch state, see the
repository itself; for what the 2026-11-20 deletions decided, see
`docs/DECISIONS.md` §20.

## The five branches

| Branch | Tip (2026-11-14) | Purpose |
| --- | --- | --- |
| `main` | `16c074e` | The main line: the wallet, the guide, and the programme's shared state |
| `docs-usecase-split` | `c0be1eb` | The documentation lane: the guide split into numbered sections (ADR-0006) |
| `feat` | `44ea253` | The feature branch: the feature work in progress at the time |
| `hd-wallet-professional` | `680c721` | The HD-wallet professional line: the wallet's HD derivation and vault work |
| `feature/ai-wallet-builder` | `42e765a` in the worktree, `85b8d47` live | The AI wallet-builder line: the pivot that made the repository the builder's source of truth (ADR-0002) |

Two tips are given for `feature/ai-wallet-builder` because the branch had
two states on the audit date: the worktree tip at `42e765a` and the live
state at `85b8d47`. The difference is the work that had been committed
live but not yet pulled into the worktree. Both are recorded so the audit
is reproducible from either side.

## What the audit found

- **Five branches, five purposes.** Each branch had a distinct job, and
  no two branches duplicated each other's work. The audit found no
  branch that was a pure copy of another.
- **The main line was behind the feature lines.** `main` at `16c074e`
  did not contain the work on the other four branches. That was expected:
  the branches were lanes in progress, not yet merged.
- **The AI wallet-builder line was the most active.** The
  `feature/ai-wallet-builder` branch carried the pivot work (ADR-0002)
  and the mainnet gap assessment's base (see
  `mainnet-gap-assessment.md`, which was assessed at the `85b8d47` tip).
- **The recommendation was to keep all five.** On 2026-11-14, with all
  five lanes in progress, deleting any branch would have lost work in
  progress. That recommendation was correct on its date and was
  superseded on 2026-11-20, when the lanes landed and the deletions
  became safe (see the status note above).

## How to read this snapshot

Treat the SHAs as the facts and the recommendation as history. If you
need the code as it stood on one of these branches, check out the SHA —
not the branch name, which may have been deleted on 2026-11-20 or moved
since. If you need to know why a branch was deleted, the deletion record
is in `docs/DECISIONS.md` §20 and in the archival programme reports in
`programme-reports-2026-11-20/`, not in this file.

## Where to look next

- `branch-doc-status.md` (this directory) — the documentation lane's
  status on 2026-11-20, including the ADR numbering collision and the
  quality-gate failures.
- `multibranch-report.md` (this directory) — the consolidated audit of
  the same five branches, with the lane-by-lane verification.
- `docs/DECISIONS.md` §20 — the decision that superseded this audit's
  recommendation.
- `programme-reports-2026-11-20/FINAL-REPORT.md` — the finalisation
  report for the 2026-11-20 programme that deleted the branches.
