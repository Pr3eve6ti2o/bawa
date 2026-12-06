# Branch documentation status — docs lane, 2026-11-20

This file records what the documentation lane did on 2026-11-20, on the
`adopt-proper` branch at commit `e493720`, and what it found on the other
branches it checked. It is a status report, not a guide: it says what
changed, what was found, and what was still open at the end of the lane's
day.

## Contents

- [What the lane changed](#what-the-lane-changed)
- [Findings on the other branches](#findings-on-the-other-branches)
- [Open items](#open-items)
- [How to read this status](#how-to-read-this-status)

## What the lane changed

The lane worked on `adopt-proper` at `e493720`. Its job was the
documentation lane of the 2026-11-20 programme: bringing the guide, the
ADRs, and the archive into their proper shape. The changes it made are
recorded in its lane notes and in the commits on the branch; this file
summarises them rather than repeating them.

The lane's central change was the documentation structure itself: the
guide's numbered sections, the ADR sequence, and the archive's frozen
files, in the shape the archival programme specified. The lane also
recorded the findings below, which are the reason this file exists: the
findings are the things the lane noticed while doing the work, and they
needed writing down before the lane's day ended.

## Findings on the other branches

The lane checked three other branches against `adopt-proper`, and found
material differences on each. The branch tips are given so the findings
are reproducible.

### `main` at `74ae078`

The main line at `74ae078` was behind the documentation lane's work: it
did not contain the guide split, the ADR renumbering, or the archival
structure. That was expected — the lane had not merged yet — but it meant
that any reader on `main` was reading the old documentation shape, and
that the merge would be the moment the new shape became the one readers
saw.

### `main-adopt-fixes` at `df3dd25`

The adopt-fixes line at `df3dd25` carried fixes to the adoption work that
had not yet landed on `main` or on `adopt-proper`. The lane noted the
fixes so they would not be lost in the merge: a fix that exists only on a
side branch is a fix that can be forgotten.

### `multichain-create` at `40d8cc5`

The multichain-create line at `40d8cc5` carried the multichain registry
work — the 13-chain registry that Lane B verified (see
`lane-evidence-2026-11-20/report-b.md`). The lane found one issue on this
branch that mattered to the documentation: the ADR 0006 numbering
collision. Two records briefly claimed the number 0006 — the guide-split
record (originally ADR-0001 on its own branch, renumbered on import) and
another record that had taken the number in the meantime. The collision
was fixed on the `panel-rebuild/multichain-adr0007` branch at `b0365ba`,
and the fix is recorded here so a reader who finds the collision in an
old commit knows it was found and fixed, not overlooked.

## Open items

These items were open at the end of the lane's day on 2026-11-20. They are
recorded as they stood then; their later resolution (where it happened) is
noted in the lane's follow-up, not by editing this file.

- **M-31 test.** The M-31 test — the test that had been failing in the
  root suite — was still open. It was fixed later (see
  `programme-reports-2026-11-20/ORG-FINALISATION.md`, open item (c): the
  fix landed at `9f06e41`).
- **Quality gates FAILED.** The quality gates did not pass on the lane's
  branch at the end of the day. The failures are recorded in the lane's
  notes; the lane did not claim a green run it did not have.
- **Classifier sentence.** A sentence the classifier flagged — the
  automated check that classifies text — was still to be fixed. The fix
  landed later at `e10794b` (see ORG-FINALISATION.md, open item (d)).
- **Android 17 vs 57.** A count disagreement: the Android side reported
  17 of something where 57 was expected (or the reverse — the lane's
  note records the two numbers and the uncertainty). The discrepancy was
  a count to be reconciled, not a code failure, and it is recorded here
  so the reconciliation could be checked.
- **MAINNET-GUIDE pin.** The mainnet guide's pin — the reference that
  fixes which version of the mainnet guide the documentation points at —
  was still open. The pin needed setting so the guide would not drift
  from the mainnet rules it describes.

## How to read this status

This file is a status report from a single day. Its findings are dated to
2026-11-20 and to the branch tips named above. A finding that was true on
that date may have been fixed since — the open items say so where the fix
is known. Do not read an open item here as a current failure without
checking whether it was fixed after the lane's day ended.

## Where to look next

- `branch-audit.md` (this directory) — the branch snapshot from
  2026-11-14, including the five branches this file's findings touch.
- `programme-reports-2026-11-20/ORG-FINALISATION.md` — the org
  finalisation lane, which records the fixes for the M-31 test and the
  classifier sentence.
- `lane-evidence-2026-11-20/report-b.md` — the Lane B report on the
  13-chain registry this file cites.
- `docs/adr/0006-use-case-split.md` — the ADR numbering collision's
  context.
