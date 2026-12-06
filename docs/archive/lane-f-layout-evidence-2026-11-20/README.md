# Lane F layout evidence — 2026-11-20

This file is the index of the evidence Lane F produced on 2026-11-20 for
the desktop layout: the design specification for the wallet's desktop
screens, the Sol prompts that produced it, and the Sol outputs that came
back. The evidence is frozen as it was produced, including the places
where the Sol outputs disagree with each other — the disagreements are
part of the record, and the notes below name them so a reader is not
misled by them.

## Contents

- [What this evidence is](#what-this-evidence-is)
- [The files](#the-files)
- [The Sol prompt and output naming note](#the-sol-prompt-and-output-naming-note)
- [Known issues in this evidence](#known-issues-in-this-evidence)
- [How to read this evidence](#how-to-read-this-evidence)

## What this evidence is

Lane F's job on 2026-11-20 was the desktop layout: the wallet's screens
as they appear on a desktop browser, with a sidebar, a workspace, and the
content widths that make the wallet readable at desktop sizes. The lane
worked on the `panel-rebuild/desktop-layout` branch, from the
`multichain-create` base at `40d8cc5`. Its output was a design
specification (the screens, the grids, the breakpoints, and the
performance budget) and the sidebar navigation code that implements the
layout's navigation.

The direction was Bawa Balanced (direction-04). That direction has since
been superseded by style B (owner pick, 2026-11-27). The specification
below is therefore a historical record of the layout as designed under the
earlier direction, not the current visual specification. Its grids,
breakpoints, and performance numbers remain useful as engineering facts;
its visual tokens do not.

## The files

| File | What it is |
| --- | --- |
| `DESIGN-SPEC.md` | The desktop layout design specification as built: breakpoints, frame, shell, screens, performance, and verification |
| `sol-prompt-design-spec.md` | The prompt that asked Sol for the design specification |
| `sol-output-design-spec.md` | Sol's design specification, as returned |
| `sol-prompt-sidebar-nav.md` | The prompt that asked Sol for the sidebar navigation code |
| `sol-output-sidebar-nav.md` | Sol's sidebar navigation code, as returned |
| `sol-prompt-app-layout.md` | The prompt that asked Sol for the revised app layout |
| `sol-output-app-layout.md` | Sol's response to the app-layout prompt (a failed-no-emit — see below) |

## The Sol prompt and output naming note

The files are named in pairs: `sol-prompt-<name>.md` is the prompt that
was sent, and `sol-output-<name>.md` is what came back. The pairing is
exact — the output file's name matches the prompt file's name — so a
reader can trace any passage in an output to the prompt that asked for
it. A prompt that did not paste the current code failed by asking for the
file back (see `sol-output-app-layout.md` below); the prompts that
landed pasted the code in. That lesson is recorded in the lane notes and
in the implementation report's Sol-call record.

## Known issues in this evidence

Two issues in this evidence were noted on 2026-12-02. They are recorded
here, not fixed in the frozen files.

- **C-M31 — the after-probes span three builds.** The "after" probes —
  the measurements taken after the layout change — span three different
  builds, not one. A reader comparing a before-measurement with an
  after-measurement must check which build each one came from; the
  measurements are not all from the same build, and treating them as if
  they were would overstate the improvement.
- **C-M33 — `after-home-390-more.png` is mislabelled.** The screenshot
  file `after-home-390-more.png` is mislabelled: its name says it shows
  the home screen at 390px width with the "more" state, and it shows
  something else. The image itself is genuine; the name is wrong. Do not
  cite it by name without checking what it shows.

A third issue is in the Sol outputs themselves, and is recorded in the
archive's corrections (see `README.md` in `docs/archive/`, entry L10):
the design-spec output says the Receive icon is `ArrowDownLeft`, while
the sidebar-nav output — and the prompt it was answering, which said
Receive keeps `ArrowDownToLine` — says `ArrowDownToLine`. The code is
right: Receive uses `ArrowDownToLine`. The `ArrowDownLeft` mention is a
Sol invention that contradicts its own prompt, and it is preserved here
as evidence of that failure mode, not as a specification.

## How to read this evidence

Read `DESIGN-SPEC.md` as the lane's specification, and the Sol
prompt/output pairs as the material it was built from. Where a Sol output
and the specification disagree, the specification wins — it is the lane's
verified work, and the Sol output is the research behind it. Where two
Sol outputs disagree with each other, neither wins on its own authority:
the disagreement is the finding, and the notes above say which side the
code supports.

## Where to look next

- `DESIGN-SPEC.md` (this folder) — the layout specification.
- `../programme-reports-2026-11-20/FINAL-REPORT.md` — the finalisation
  report for the programme this lane belonged to.
- `README.md` (in `docs/archive/`) — the archive's corrections,
  including L10 (the Receive icon) and the C-M31/C-M33 notes.
- `apps/web/UI-UX-REFERENCE.md` — the current per-screen specification.
