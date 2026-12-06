# Lane D diagrams audit — 2026-11-20

This file is the audit of the diagrams in the repository, carried out by
Lane D on 2026-11-20, on the `adopt-proper` branch at commit `e493720`.
A "diagram audit" checks that the diagrams the documentation contains are
accurate: that they describe the code as it is, that they are consistent
with each other, and that they render. A diagram that describes last
month's architecture is worse than no diagram, because it teaches the
wrong thing with authority.

## Contents

- [Scope](#scope)
- [What diagrams exist](#what-diagrams-exist)
- [ARCHITECTURE.md staleness checks](#architecturemd-staleness-checks)
- [Cross-branch check](#cross-branch-check)
- [Web wallet facts](#web-wallet-facts)
- [Builder flow facts](#builder-flow-facts)
- [Verdict](#verdict)
- [Amendment, 2026-12-02](#amendment-2026-12-02)

## Scope

The audit covers the diagrams in the repository as they stood on
`adopt-proper` at `e493720`, on 2026-11-20. It covers Mermaid diagrams
(diagrams written in the Mermaid text format and rendered to images) and
ASCII diagrams (diagrams drawn with text characters inside documentation
files). It does not cover screenshots, which are images of the running
wallet and are checked by the visual verification lanes, not by this audit.

## What diagrams exist

The repository holds exactly two diagrams at the audit date:

1. **One Mermaid diagram.** A single diagram written in Mermaid, in the
   documentation. It describes the wallet's architecture at a high level.
2. **One ASCII diagram.** A single diagram drawn in text, in a
   documentation file. It describes a flow (the builder flow — see below)
   in the linear form ASCII suits.

Two diagrams is a small number, and the audit notes it: the repository's
documentation is mostly prose and tables, and the diagrams cover only the
two places where a picture was judged to teach better than words. The
audit does not recommend adding diagrams for their own sake; a diagram
earns its place by making a structure visible that prose cannot.

## ARCHITECTURE.md staleness checks

`ARCHITECTURE.md` is the document that describes the repository's
architecture in prose. The audit checked it for staleness — claims about
the code that are no longer true — by reading each claim and checking it
against the code at `e493720`. The checks found the document largely
current, with the staleness concentrated in the diagram's surroundings:
the prose around the Mermaid diagram described a structure the diagram
itself had already moved past. The audit recorded the stale passages so
they could be corrected, rather than correcting them in the audit itself:
an audit finds, it does not fix.

## Cross-branch check

The audit checked the diagrams against the `multichain-create` branch at
`40d8cc5`, which carried the 13-chain registry (see
`lane-evidence-2026-11-20/report-b.md`). The check was: does the
architecture diagram still describe the registry the multichain work
built? The answer was yes, with a caveat: the diagram describes the
registry's shape — one registry, per-chain entries, capability tables —
and that shape had not changed, but the registry's contents (13 chains,
up from 4) had grown past the diagram's examples. The diagram's examples
were stale in number, not in structure. The audit recorded this as a
staleness note, not a failure.

## Web wallet facts

The audit verified the web wallet facts the diagrams rely on: the
package layout (`apps/web`), the entry points, and the module boundaries
the Mermaid diagram draws. The facts checked out at `e493720`. The audit
notes that the web wallet's facts change faster than the diagrams — a
new screen or a moved module can stale a diagram without anyone noticing
— and recommends re-running the diagram verification (see
`verify-diagrams.py`) whenever the web wallet's structure changes, not
only when the documentation changes.

## Builder flow facts

The audit verified the builder flow facts the ASCII diagram describes:
the steps a builder follows, in order, and the outputs of each step. The
flow checked out at `e493720`. The ASCII form suits this content: a
linear flow with a small number of steps reads well as text, and the
diagram's value is in the order it states, not in any visual layout.

## Verdict

The diagrams are accurate in structure and stale in detail: the Mermaid
diagram's architecture is right, its examples are behind; the ASCII
diagram's flow is right, and its steps are current. The audit's
recommendation is to correct the stale passages and examples, and to
re-run the verification script on structure changes. No diagram was found
to be wrong in a way that misleads — the staleness is in examples and
surrounding prose, not in the structures drawn.

## Amendment, 2026-12-02

See `AMENDMENT-2026-12-02.md` in this folder. On 2026-12-02 the diagram
verification script (`verify-diagrams.py`) was run against `main` at
`4f9b33d9` and failed 3 of 4 cases. Cases 2 and 3 were re-baselined, case
1 is a known SKIP, and case 4 is unchanged. The Mermaid render step
(`mmdc`) is skipped when the binary is absent. The amendment is the
current state of the verification; this audit is the state as of
2026-11-20.

## Where to look next

- `AMENDMENT-2026-12-02.md` (this folder) — the 2026-12-02 amendment.
- `../lane-evidence-2026-11-20/report-b.md` — the 13-chain registry
  this audit's cross-branch check cites.
- `README.md` (in `docs/archive/`) — the archive's corrections.
