# Archive

This directory holds frozen evidence from the Bawa programme: reports,
audits, handoffs, and verification records from November and December
2026. Every file in this directory is a historical record. Nothing here is
live, and nothing here is edited. If a file in this directory turns out to
contain an error, the correction is recorded here, in this README, and in
the dated amendment notes — the frozen file itself is left as it was,
because it is evidence of what was known and believed at the time it was
written.

## Contents

- [What "frozen" means](#what-frozen-means)
- [Folders](#folders)
- [Held items](#held-items)
- [Corrections](#corrections)
- [How to read an archived file](#how-to-read-an-archived-file)

## What "frozen" means

A frozen file is a record of a moment: the programme, the branch, the
commit, and the date are part of its meaning. The files were frozen on
2026-11-20, when the archival programme ran, and later additions were
frozen as they landed. Freezing protects the programme's memory: a later
reader can reconstruct what was decided, what was verified, and what was
still open, without wondering whether the file was quietly updated after
the fact.

Concretely, frozen means three things. First, no file in this directory
is edited after freezing — not to fix a typo, not to update a number, not
to correct a claim. Second, corrections are recorded separately, in the
Corrections section below and in the amendment notes attached to the
affected files. Third, the files are not used as live documentation: a
reader who wants the current state of the wallet reads the guide, the
ADRs, and `apps/web/README.md`, not this directory.

## Folders

| Folder | What it holds |
| --- | --- |
| `lane-d-diagrams-2026-11-20/` | Lane D's diagram audit and its 2026-12-02 amendment |
| `lane-evidence-2026-11-20/` | Lane B's multichain-registry evidence (JSON extracts and probe logs) |
| `lane-f-layout-evidence-2026-11-20/` | Lane F's desktop-layout evidence: the design spec, the Sol prompts and outputs, and the layout notes |
| `programme-reports-2026-11-20/` | The 2026-11-20 programme reports: diagnostics, finalisation, Lane C requirements, the multichain assessment, and org finalisation |
| `web-verification-2026-11-20/` | The web verification evidence: the implementation report, the rebuild evidence, and the six Verify A–F reports |

The top-level files in this directory (`archival-tags.md`,
`bawa-env-rename-plan.md`, `branch-audit.md`, `branch-doc-status.md`,
`handoff-2026-11-10.md`, `mainnet-gap-assessment.md`,
`multibranch-report.md`) are the cross-cutting records: the archival tags,
the environment rename plan, the branch audit, the documentation status,
the handoff, the mainnet gap assessment, and the consolidated multi-branch
audit.

## Held items

Some material is held, not archived: it exists, but it is not part of the
frozen record, and it is not published here. The held items are the 23
Lane F log files (`Lane F.log` and its siblings). They are held because
they are raw run logs — verbose, repetitive, and superseded by the Lane F
reports that summarise them. A reader who needs the raw logs can ask for
them; they are not lost, only held back from this directory so the archive
stays readable.

## Corrections

The corrections below are recorded here, not in the frozen files. Each
entry names the frozen file, the error, and the corrected value, so a
reader who finds the error in the file can find the correction here. The
entries are numbered L1–L20, in the order they were found.

- **L1 — Verify F hit count.** `web-verification-2026-11-20/verify-f-secrets.md`
  says the source grep found 196 hits in 24 files. The correct file count
  is 22 files, not 24. The hit count (196) and the classification (zero
  leaks) are unchanged.
- **L2 — Verify F mislabelled block.** In the same file, a grep output
  block is mislabelled. The block shows the results of the secrets grep,
  not of the fetch-site grep as its heading says.
- **L3 — JavaScript bundle size.** Two figures disagree: the
  implementation report says the JS chunk is 3,770.40 kB and another note
  says 3,772.36 kB. The correct figure is 3,770.40 kB.
- **L4 — EIP-155 yParity formula.** The formula for deriving yParity from
  v is given incorrectly in one place. The correct formula is
  yParity = v − 35 − 2 × chainId.
- **L5 — Placeholder timestamps.** Some log entries carry placeholder
  timestamps (midnight or round-hour values) rather than the real time
  of the run. The runs happened; the timestamps are not reliable.
- **L6 — 14-byte dist mismatch.** A recorded `dist/` size differs by 14
  bytes from the size measured on re-check. The re-checked size is the
  correct one; the 14-byte difference is a measurement artefact, not a
  code change.
- **L7 — Baseline log and JSON timing mismatch.** A baseline log and its
  JSON record disagree about timing by a small amount. The JSON record is
  the authoritative one.
- **L8 — Duplicate logs and screenshots.** Some lane evidence contains
  duplicate log files and screenshots (the same run captured twice under
  different names). The duplicates are redundant, not contradictory.
- **L9 — Two pinggy URLs.** Two different pinggy tunnel URLs are
  recorded for the same preview. Both were live at different times; the
  later one supersedes the earlier.
- **L10 — Receive icon.** One place says the Receive icon is
  `ArrowDownLeft`; the sidebar-nav code says `ArrowDownToLine`. The code
  is right: Receive uses `ArrowDownToLine`. The `ArrowDownLeft` mention
  comes from a Sol output that contradicted the prompt it was answering.
- **L16 — Test count.** A verification note says 380 of 382 tests passed.
  The correct figures are 381 of 382. One test was miscounted, not
  missing.
- **L18 — Stale lane and evidence path.** A note cites a lane path and an
  evidence path that have since moved. The material exists at its new
  path; the old citation is stale.
- **L19 — Placeholder timestamps.** As L5: further log entries carry
  placeholder timestamps rather than real ones.
- **L20 — Backticked citations exempt.** Citations inside backticks are
  exempt from the link checker: they are code references, not links, and
  the checker correctly ignores them.

Entries L11–L15 and L17 are not listed because they were found to be
non-errors on re-check: the text as written was correct, and no correction
was needed. They are omitted rather than listed as "no correction", so
this section contains only genuine corrections.

## How to read an archived file

Read an archived file as a record of its moment, not as a description of
today. Check three things before relying on anything in it: the date and
branch at the top of the file, the Corrections section above for any
entry that touches it, and the amendment notes attached to it (several
files carry a dated amendment from 2026-12-02). If the file's claim and
the current code disagree, the code is right and the file is history —
that is what an archive is for.

The next section of this programme's memory is the guide itself (`docs/`),
the ADRs (`docs/adr/`), and the web wallet's own documentation
(`apps/web/`). This directory is the evidence behind them, not a
replacement for them.
