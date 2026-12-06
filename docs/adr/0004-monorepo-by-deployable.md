# ADR-0004: One repository, organised by deployable

- **Status:** Accepted
- **Date:** 2026-11-14
- **Deciders:** Repository owner and the repository-organisation lane

## Context

Bawa ships more than one thing. There is a web wallet, an Android wallet,
a guide, and shared tooling. The question this record answers is how those
pieces are laid out in the repository: one repository with everything in
it, or several repositories, and — inside one repository — whether shared
code lives in a `packages/` directory or inside the app that uses it.

The decision matters because the wrong layout creates two failure modes.
Split the code across repositories and the guide, the web wallet, and the
Android wallet drift apart: a fix lands in one place and never reaches the
others. Put shared code in `packages/` too early and the repository grows
a layer of indirection — versioned packages, cross-package imports, build
ordering — before any second consumer exists to justify it.

A split test was run against the repository (recorded as R1) to check
whether the case for splitting had arrived. It tested four triggers — the
conditions under which a separate package or repository would be the right
call. All four triggers failed: no second consumer existed, no deployable
needed a separate release cycle, no boundary was being crossed by
unrelated teams, and no build or test isolation problem required it.

## Decision

- Bawa is one repository (a monorepo in the loose sense: one repo, one
  history, one clone that gives a reader everything).
- The repository is organised by deployable: `apps/web` is the web
  wallet, `apps/android` is the Android wallet. Each deployable owns its
  code, its tests, and its build.
- A `packages/` directory is created only when a second consumer exists —
  that is, only when some piece of code is genuinely shared by two
  deployables and needs one home. Until then, code lives in the
  deployable that uses it.

## Options considered

- **One repo organised by deployable (chosen).** One clone, one history,
  no cross-repo drift, and no premature packaging layer.
- **One repo with a `packages/` directory from the start.** Rejected. It
  adds indirection — package boundaries, import rules, build order —
  with no second consumer to benefit from it. The R1 split test confirmed
  the triggers for it had not fired.
- **Separate repositories per deployable.** Rejected. The guide's value
  is that it describes the wallet as it is; splitting the guide from the
  wallet, or the web wallet from the Android wallet, would let them drift
  and would force every cross-cutting change into several coordinated
  commits across several histories.

## Consequences

- A reader clones one repository and has the guide, both wallets, and the
  tooling. A change that touches the guide and the code lands in one
  commit, in one history.
- Code that is used by only one deployable lives in that deployable's
  directory, even if it looks reusable. Reuse is proven by a second
  consumer, not predicted.
- When a genuine second consumer appears, the shared code moves into
  `packages/` at that point, with its own record of the move. The move is
  a refactoring with a reason, not a reorganisation for its own sake.
- Each deployable keeps its own build, test, and lint gates, so a failure
  in one does not block verification of the other.

## Related records

- The repository layout is described in the root `README.md` and in
  `docs/ARCHITECTURE.md`.
- The R1 split test and its four triggers are recorded in the
  repository-organisation lane notes; the outcome (all four failed) is
  the evidence for this decision.
