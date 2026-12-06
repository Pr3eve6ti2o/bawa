# ADR-0002: The repository is the source of truth for an AI wallet builder

- **Status:** Accepted
- **Date:** 2026-11-10 (amended 2026-11-28)
- **Deciders:** Repository owner

## Context

On 2026-11-10 the owner pivoted the repository's purpose. Bawa stopped
being only a wallet and became two things at once: a working, self-custodial
multi-chain wallet, and the guide and reference implementation for building
one. The repository is the builder's source of truth — the place an AI
agent, or a human developer, reads to learn how to build a wallet like
this, and the place the working wallet itself lives. That dual purpose
shapes every later decision: the guide must describe what the code actually
does, and the code must stay clean enough to be read as an example.

Two foundations were chosen at the pivot. The web wallet builds on
token-ui, a vendored component library (see `apps/web/src/ui/NOTICE.md`
for its provenance), which gives the web screens their base components.
The Android wallet takes its UI direction from the Tether WDK Starter, used
as a UI-only reference — its screens are the model for the Android layout,
not a codebase Bawa depends on.

The visual direction was decided separately, and later. On 2026-11-27 the
owner picked style B — a polished financial style — as the wallet's look.
An amendment dated 2026-11-28 records that style B supersedes the earlier
"Bawa Balanced" direction (direction-04), which had been the working style
up to that point. The earlier direction is kept in the record so the change
is traceable; it is not the current style.

## Decision

- The Bawa repository is the single source of truth for the AI wallet
  builder: the guide, the working web wallet, and the Android wallet all
  live here, and the guide describes the code as it is.
- The web wallet's foundation is token-ui (vendored; see
  `apps/web/src/ui/NOTICE.md`).
- The Android wallet's UI reference is the Tether WDK Starter, used for
  its screens only.
- The visual style is style B (polished financial), chosen by the owner
  on 2026-11-27, superseding Bawa Balanced.

## Options considered

- **Keep the repository as a wallet only, with the builder guide
  elsewhere.** Rejected by the owner's pivot: the guide and the wallet
  belong together, because the guide's value is that it describes a
  working wallet the reader can run.
- **Build the web UI from scratch instead of token-ui.** Rejected. The
  vendored library gave the project a working component base immediately,
  and its provenance and licence are recorded in `NOTICE.md`.
- **Adopt the Tether WDK Starter as a code dependency for Android.**
  Rejected. It is a UI-only reference; depending on its code would have
  tied Bawa's Android app to another project's release cycle.
- **Bawa Balanced (direction-04) as the visual style.** Adopted first,
  then superseded by style B on the owner's pick of 2026-11-27. The
  hand-drawn, uneven-card character of the earlier direction was judged
  to read as a prototype rather than a polished financial application.

## Consequences

- Every change to the wallet's behaviour must be reflected in the guide,
  and every guide claim must be checkable against the code. A guide that
  drifts from the code loses its purpose.
- The vendored token-ui components are Bawa's to maintain: upstream
  changes do not flow in automatically, and removals are recorded (12
  components were removed on 2026-11-23; see `NOTICE.md`).
- The Android UI follows the Tether WDK Starter's screens as a reference,
  not as a dependency, so Android work is free to diverge where Bawa's
  needs differ.
- Style B is the current visual direction. Any screen still carrying the
  Bawa Balanced look is out of date, not a deliberate exception.

## Amendments

- **2026-11-28:** Style B (polished financial, owner pick 2026-11-27)
  supersedes Bawa Balanced (direction-04) as the wallet's visual style.

## Related records

- `apps/web/src/ui/NOTICE.md` — token-ui provenance, licence, and the
  current component count.
- `apps/web/UI-UX-REFERENCE.md` — the per-screen UI specification; its
  dark-navy tokens section is the superseded Bawa Balanced material and
  is marked as such in that file.
