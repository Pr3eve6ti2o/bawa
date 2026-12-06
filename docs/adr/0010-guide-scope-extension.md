# ADR-0010: Extend the guide scope to `docs/01`–`docs/16` plus the web, Android, and mainnet guides and the implementation plan

- **Status:** Accepted
- **Date:** 2026-11-20
- **Deciders:** Repository owner and the documentation lane
- **Supersedes:** [ADR-0006](0006-use-case-split.md)

## Context

ADR-0006 split the guide into ten numbered sections, `docs/01`–
`docs/10`. That split was recorded on 2026-11-20, and on the same day it
became clear that ten sections were not enough. The guide had grown past
the ten topics: the web wallet, the Android wallet, the mainnet rules, and
the implementation plan each needed their own home, and six more numbered
topics had earned a section of their own. Keeping the guide at ten
sections would have meant cramming new material into sections whose scope
did not fit it, which is how a guide becomes inaccurate.

This record extends the scope rather than replacing the split. The
ten-section structure from ADR-0006 stays — sections 01–10 keep the shape
and order that record gave them — and the guide grows around them.

## Decision

The guide's scope is:

- Numbered sections `docs/01`–`docs/16` (sixteen sections, extending the
  ten of ADR-0006).
- The web guide (the web wallet's guide material).
- The Android guide (the Android wallet's guide material).
- The mainnet guide (the mainnet rules from ADR-0003, written out as a
  guide).
- The implementation plan (the ordered plan for building the wallet).

This record supersedes ADR-0006's ten-section scope. It does not repudiate
the ten-section split: sections 01–10 remain as ADR-0006 defined them.

## Consequences

- The guide has sixteen numbered sections plus four named guides. A new
  topic that does not fit an existing section gets a new section or a new
  named guide, with its own record — it is not squeezed into a section
  whose scope does not fit it.
- The numbered order is still the reading order: section 01 first,
  section 16 last, with the named guides read alongside the sections they
  belong to.
- ADR-0006 stays in the record as the history of the split, marked
  superseded, so the growth from ten sections to sixteen is traceable.

## Related records

- [ADR-0006](0006-use-case-split.md) — the superseded ten-section split.
- [ADR-0003](0003-mainnet-first.md) — the mainnet rules the mainnet
  guide writes out.
- `docs/` — the guide itself, in the scope this record defines.
