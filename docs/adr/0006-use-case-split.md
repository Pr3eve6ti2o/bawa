# ADR-0006: Split the guide into ten numbered sections

- **Status:** Superseded by [ADR-0010](0010-guide-scope-extension.md) (2026-11-20)
- **Date:** 2026-11-20
- **Deciders:** Repository owner and the documentation lane

## Context

When this record was written, the Bawa guide was growing into a single
large document that tried to cover everything: the wallet's purpose, the
architecture, the chain-by-chain details, the security model, and the
build instructions. A single document at that size is hard to navigate, hard
to keep accurate, and hard to assign: a change to one topic forces a reader
to re-read the whole file to find what moved.

The documentation lane proposed splitting the guide into numbered
sections, one directory per section, so each topic has its own home, its
own scope, and its own place in the table of contents. The split chosen
was ten sections, `docs/01` through `docs/10`, covering the wallet's
purpose, architecture, chains, security, and build in that order.

This record was originally written as ADR-0001 on the
`docs-usecase-split` branch, at commit `7e543ec`. When the branch was
imported into the main ADR sequence, the record was renumbered to 0006
because the numbers 0001–0005 were already taken. The content is unchanged
by the renumbering; only the number moved. (A numbering collision from
that import, two records briefly claiming the same number, was found and
fixed on the `panel-rebuild/multichain-adr0007` branch at `b0365ba`; see
the programme record (removed 2026-12-14) for the contemporaneous note.)

## Decision

Split the guide into ten numbered sections, `docs/01`–`docs/10`, one
section per directory, each covering one topic of the wallet guide.

## What this decision was superseded by

On 2026-11-20, the same day this split was recorded, ADR-0010 extended
the guide's scope beyond ten sections: the guide now runs `docs/01`–
`docs/16`, plus the web guide, the Android guide, the mainnet guide, and
the implementation plan. ADR-0010 supersedes this record's ten-section
scope. The ten-section split itself is not repudiated — the first ten
sections still exist in the shape this record gave them — but the scope
this record fixed is no longer the guide's scope. A reader who wants the
current scope should read ADR-0010.

## Consequences (as recorded at the time)

- Each guide topic has its own directory, so a change to one topic touches
 one directory and a reader looking for one topic opens one directory.
- The numbered order gives the guide a reading order: section 01 first,
 section 10 last, with later sections allowed to assume the earlier ones.
- Cross-references between sections name the target section explicitly,
 so a moved section is findable rather than silently dangling.

## Related records

- [ADR-0010](0010-guide-scope-extension.md) — the superseding record:
 the guide scope is now `docs/01`–`docs/16` plus the web, Android, and
 mainnet guides and the implementation plan.
- the programme record (removed 2026-12-14) — the contemporaneous note on the
 ADR numbering collision from the branch import and its fix.
