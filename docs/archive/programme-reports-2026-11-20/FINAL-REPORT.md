# Finalisation report — 2026-11-20

This file is the finalisation report for the 2026-11-20 programme,
written on the owner's order at about 13:56 IST on 2026-11-20. The
programme's job was to finalise the repository's organisation: freeze
the evidence, merge the organisation branches, verify the layout and the
security documents, and hand the repository over in a state the next
programme could build on. This report records what the programme did, in
phases, what it verified, what risks remained, and what decisions it
needed from the owner.

## Contents

- [Phases 0–5](#phases-05)
- [Verification](#verification)
- [Remaining risks](#remaining-risks)
- [Decisions needed from the owner](#decisions-needed-from-the-owner)
- [Sol calls](#sol-calls)
- [Skills used](#skills-used)
- [How to read this report](#how-to-read-this-report)

## Phases 0–5

- **Phase 0 — Archival tags.** The four archival tags were created (see
  `archival-tags.md` in `docs/archive/`): three annotated tags marking
  the programme archive and the pre- and post-merge states, and one
  lightweight tag for the desktop layout v2 state.
- **Phase 1 — Loss audit.** The audit checked what would be lost if the
  branches were deleted: which commits exist only on side branches, which
  files exist nowhere else, and which decisions are recorded only in a
  lane's notes. Nothing was found that would be lost without a record —
  the audit's job was to prove that before any deletion happened.
- **Phase 2 — Org finalisation merges.** The five organisation branches
  (org-docs, org-requirements, org-naming, org-diagrams,
  org-diagnostics) were merged into the adopt-proper line, ending at head
  `d6b993a`. The merges are recorded in detail in `ORG-FINALISATION.md`
  in this folder.
- **Phase 3 — Layout verification.** The desktop layout was verified
  against its specification (see the Lane F evidence in
  `lane-f-layout-evidence-2026-11-20/`).
- **Phase 4 — Security documents.** The security documentation — the
  vault, the CSP, the secret handling, and the `ecdsa` acceptance
  (ADR-0008) — was brought into its proper shape.
- **Phase 5 — Archival-tags document.** The archival-tags document
  (`archival-tags.md`) was written, recording the four tags, their SHAs,
  and the gh-pages orphan-history note.

## Verification

At the adopt-proper head `d6b993a`:

- **Vitest: 460 tests passed.** The web suite passed fully after the dead
  code removal (see `DIAGNOSTICS.md` in this folder).
- **Python: 89 tests passed, across 30 files.** The Python suite — the
  tooling and verification scripts — passed fully.
- **Preview: the pinggy link expired at about 15:48 IST.** The live
  preview link the programme used was a pinggy tunnel URL, and pinggy
  free tunnels die after 60 minutes. The link's expiry is not a failure:
  it is the known lifetime of the preview mechanism, and the verification
  it supported is recorded in the lane notes, not in the link.

## Remaining risks

- **The preview mechanism is ephemeral.** Every live preview in this
  programme depended on a pinggy tunnel with a 60-minute life. A reader
  who follows a preview link from this report will find it dead. The
  verification evidence is in the frozen files, not in the links.
- **The root suite was not green.** The diagnostics lane measured the
  root suite at 130 of 217 checks passing. The programme finalised the
  organisation anyway, because the root failures were in the docs system
  and the shared tooling, not in the wallet — but the failures were real,
  and they remained open after finalisation.
- **The M-31 test and the classifier sentence.** Both were open at the
  end of the programme's day (see `branch-doc-status.md`), and both were
  fixed later (M-31 at `9f06e41`, the classifier sentence at `e10794b`).

## Decisions needed from the owner

The programme needed five decisions from the owner. Their status at main
`4f9b33d9` on 2026-12-02 — twelve days after this report — is:

1. **Still open.** The decision had not been taken by 2026-12-02.
2. **Closed.** The owner decided it.
3. **Closed.** The owner decided it.
4. **Closed.** The owner decided it.
5. **Still open.** The decision had not been taken by 2026-12-02.

The decisions themselves are named in the programme's decision log; this
report records their status, not their content, because the content
belongs to the decisions record (`docs/DECISIONS.md`), and this report is
the finalisation record. Two of the five were still open twelve days
later — a programme can finalise the repository's organisation without
finalising every decision, and the open ones are carried forward, not
dropped.

## Sol calls

The programme made 7 Sol calls. 6 landed (their output was used) and 1
failed (its output was unusable or never arrived). The landed calls
produced the archival material, the merge summaries, and the documentation
that this report records. The verification above is hands-on, not
Sol-produced: the call count records the model's contribution, and the
verification records the proof.

## Skills used

The programme used the skills its lanes needed: the documentation skills
for the guide and the ADRs, the research skills for the verification, and
the repository skills for the merges and the tags. The per-lane skill
lists are in the lane reports in this folder; this report records only
that the skills were used as the lanes specified, not as an afterthought.

## How to read this report

Read this report as the record of a single day's finalisation: what was
merged, what was verified, what risks remained, and which decisions were
still open. The head it verifies (`d6b993a`) and the counts it cites (460
vitest, 89 Python) describe 2026-11-20. The decisions' status as of
2026-12-02 is given above so a reader can see which ones were still open
twelve days later without hunting through the decision log.

## Where to look next

- `ORG-FINALISATION.md` (this folder) — the merges this report
  summarises.
- `DIAGNOSTICS.md` (this folder) — the health measurements this
  report's verification rests on.
- `../archival-tags.md` — the tags created in Phase 0.
- `docs/DECISIONS.md` — the decisions this report needed from the owner.
