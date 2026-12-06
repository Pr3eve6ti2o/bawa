# Org finalisation — Lane B, 2026-11-20

This file is the report of the organisation finalisation lane (Lane B) of
the 2026-11-20 programme, written on the `adopt-proper` branch at head
`c2c1fca`. The lane's job was to merge the five organisation branches
into one line, exclude the scratch files that should never be merged, and
record what was still open when the merges landed.

## Contents

- [The five merges](#the-five-merges)
- [Scratch files excluded](#scratch-files-excluded)
- [Open items](#open-items)
- [Sol calls](#sol-calls)
- [Skills used](#skills-used)
- [Amendment, 2026-12-02](#amendment-2026-12-02)
- [How to read this report](#how-to-read-this-report)

## The five merges

Five organisation branches were merged into the adopt-proper line, in
order, ending at head `c2c1fca`:

| Branch | Head merged | What it carried |
| --- | --- | --- |
| `org-docs` | `a6a8953` | The documentation organisation: the guide's structure, the ADR sequence, and the documentation rules |
| `org-requirements` | `abc15d6` | The requirements organisation: the dependency files and their inventory |
| `org-naming` | `6279a59` | The naming organisation: the names of things — branches, directories, and variables — made consistent |
| `org-diagrams` | `2316e9a` | The diagrams organisation: the diagram audit and the diagram files |
| `org-diagnostics` | `c2c1fca` | The diagnostics organisation: the health measurements and the dead-code removal |

The order matters: docs first (so the structure the other merges
referenced was in place), requirements and naming next, diagrams after
them, and diagnostics last (so the health measurements described the
merged line, not a branch of it). Each merge was verified before the next
began — a merge that breaks the build stops the sequence, it does not get
carried forward on the hope that a later merge fixes it.

## Scratch files excluded

Scratch files were excluded from the merges: the temporary files, the
probe scripts, the one-off notes, and the run logs that a lane produces
while working but that are not part of the repository. A scratch file that
is merged becomes a permanent file, and a permanent file that nobody owns
becomes a mystery for the next reader. The exclusion rule is simple: if a
file was created to do the work, rather than to record the work's result,
it stays out. The lane notes and the frozen evidence in `docs/archive/`
are the record; the scratch files are not.

## Open items

Four items were open when the merges landed. Each is recorded with its
resolution where it is known.

- **(a) ADR 0006 collision — fixed on `panel-rebuild/multichain-adr0007`
  at `b0365ba`.** Two records briefly claimed the number 0006 (see
  `branch-doc-status.md`). The collision was fixed on the
  multichain-adr0007 branch at `b0365ba`: the guide-split record kept the
  number 0006, and the other record was renumbered. The fix is recorded
  here so a reader who finds the collision in an old commit knows it was
  found and fixed.
- **(b) `lane/` left as-is.** The `lane/` directory — the lanes' working
  notes — was left as it was, not reorganised or merged. It is working
  material, not documentation, and reorganising it would have destroyed
  the lanes' own record of what they did. It stays as-is until a lane
  decides otherwise.
- **(c) M-31 test — fixed at `9f06e41`.** The M-31 test, the failing root
  test, was fixed at commit `9f06e41`. The fix landed after the merges,
  so the merged line as recorded here still carried the failure; the fix
  is recorded here so the merged line's state is not mistaken for the
  current state.
- **(d) Classifier sentence — fixed at `e10794b`.** The sentence the
  classifier flagged was fixed at commit `e10794b`. As with M-31, the fix
  landed after the merges, and it is recorded here for the same reason.

## Sol calls

The lane made 1 Sol call. It landed. The call produced the merge summary
that this report is built from, and the merges themselves were done and
verified hands-on. One call, one landing, and the rest of the work done
by hand is the pattern this programme follows: the model summarises, the
hands verify.

## Skills used

The lane used the repository skills for the merges, the documentation
skills for the merge summaries, and the verification skills for the
checks between merges. The skill list is recorded in the lane's notes.

## Amendment, 2026-12-02

- **C-M29: no `lane-d/*.svg` was ever committed.** A note in the
  programme's records refers to `lane-d/*.svg` files — SVG renders of
  the Lane D diagrams — as if they were committed to the repository. They
  were not: the sizes recorded for them were the sizes of ephemeral
  outputs in `/tmp/mmd`, the temporary directory the render step used,
  and no SVG file was ever committed. A reader searching the repository
  for `lane-d/*.svg` will find nothing, and this amendment is the reason:
  the files never existed in the tree, only in `/tmp`.

## How to read this report

Read this report as the record of five merges on 2026-11-20, ending at
`c2c1fca`, with four open items of which two were fixed after the merges
and two were deliberate (the `lane/` directory left as-is) or resolved
(the ADR collision). The merged line's head after this lane is `c2c1fca`;
the finalisation report's head (`d6b993a`) is the head after the later
phases of the same day. Do not confuse the two.

## Where to look next

- `FINAL-REPORT.md` (this folder) — the finalisation report for the
  programme this lane belonged to, at head `d6b993a`.
- `DIAGNOSTICS.md` (this folder) — the health measurements the
  diagnostics merge carried.
- `../branch-doc-status.md` — the ADR 0006 collision this report
  records as fixed.
- `../archival-tags.md` — the tags that bracket these merges.
