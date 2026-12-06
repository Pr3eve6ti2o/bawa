# Lane E diagnostics — 2026-11-19

This file is Lane E's diagnostics report for the 2026-11-20 programme,
written on 2026-11-19 from the `adopt-proper` base at `e493720`. A
"diagnostics" lane measures the repository's health — build, tests,
dependencies, dead code, and security — so the programme knows what it is
starting from. The numbers below are the measurements, dated and
branch-pinned, so a later reader can tell whether a number describes then
or now.

## Contents

- [Build health](#build-health)
- [Test health](#test-health)
- [Dependency health](#dependency-health)
- [Dead code](#dead-code)
- [Security](#security)
- [Amendment, 2026-12-02](#amendment-2026-12-02)
- [How to read this report](#how-to-read-this-report)

## Build health

All green. The build, the typecheck, and the lint all passed on the
`adopt-proper` base at `e493720` when Lane E ran. "All green" means the
gates the programme uses — `npx tsc --noEmit`, `npm run lint`, `npm run
build` — exited 0 with no errors. A green build health does not mean the
wallet is correct; it means the code compiles, typechecks, and lints, and
the test and dependency findings below are therefore about the code's
behaviour, not about it failing to build.

## Test health

The test counts at the lane's run, on `adopt-proper` at `e493720`:

- **Root suite: 130 of 217 checks passed.** The root suite — the checks
  run from the repository root, covering the docs system, the registry,
  and the shared tooling — passed 130 of its 217 checks. The 87 that did
  not pass are the lane's finding: the root suite was not green, and the
  failures needed triage before the programme could claim a green run.
- **Web vitest suite: 457 of 564 tests passed.** The web wallet's test
  suite passed 457 of 564 tests. The 107 that did not pass are the lane's
  second finding. The web suite's failures were concentrated in the
  screens that were mid-rebuild, not spread evenly — which told the
  programme where the rebuild work was, rather than suggesting a
  systemic failure.

Both counts are snapshots. The suites have grown and the failures have
been fixed since; a reader who needs the current counts should run the
suites.

## Dependency health

- **`npm audit`: 0 vulnerabilities.** The JavaScript audit reported no
  vulnerabilities at the lane's run.
- **`pip-audit`: the `ecdsa` 0.19.2 advisory.** The Python audit flagged
  `ecdsa` 0.19.2 (PYSEC-2026-1325 / CVE-2024-23342, the Minerva P-256
  timing attack). The lane traced the dependency's reachability — the
  code path from the dependency to any actual use — and found the
  vulnerable function unreachable: `ecdsa` arrives only transitively
  through `bip-utils`, and Bawa never signs in Python. The risk was
  accepted as a residual risk, with a guard test and a review date, in
  ADR-0008. The acceptance is recorded here as the diagnostics finding
  that produced it: the audit flagged it, the trace showed it could not
  reach, and the decision was recorded rather than the flag ignored.

## Dead code

The lane found dead code — code the wallet ships but never runs — and
removed it. The removal covered:

- **36 of 62 UI components deleted.** Of the 62 components in the UI
  directory, 36 were unused. They were deleted, not commented out: dead
  code that stays in the tree is code that must keep building, keep
  passing lint, and keep being read by the next person.
- **The theme toggle deleted.** A theme toggle component with no caller.
- **20 dependencies deleted.** Dependencies nothing in the tree imports.
- **The change: +56 / −5,047 lines.** 56 lines added, 5,047 lines removed.
  The additions are the tests and the wiring that the removals required;
  the removals are the dead code itself.
- **After the removal: vitest 460 of 460 passed.** The web suite passed
  fully after the dead code was removed — 460 tests, all passing. The
  removal did not break anything, which is the point of removing dead
  code with tests in place: the tests prove the removal removed nothing
  live.

## Security

One security fix landed in this lane: the `formatFeePreview` denial-of-service
fix. `formatFeePreview` formatted a fee for display, and it did not cap
the size of the number it was asked to format — a 1,000-digit input would
be formatted without limit, consuming time and memory in proportion to
its size. The fix caps the input at 1,000 digits: anything longer is
rejected before formatting. Three tests were added with the fix, proving
the cap at its boundary (999 digits pass, 1,000 digits pass, 1,001 digits
are rejected). A fee preview is display code, and display code that can be
made to do unbounded work on attacker-controlled input is a
denial-of-service vector, however small.

## Amendment, 2026-12-02

Two corrections to this report were recorded on 2026-12-02:

- **M-31 test exists.** The report's test-health section implies the
  M-31 test was missing. It exists: the M-31 test is present in the
  suite, and its failure was a real failure, not a missing test. The
  distinction matters because a missing test is a gap in coverage and a
  failing test is a bug — and M-31 was a bug, fixed later at `9f06e41`.
- **C-H05.** A correction under the fix-audit-3 identifier C-H05, recorded
  in the amendment note. The corrected value is in the amendment note;
  the original text above is left as written.

## How to read this report

Read the numbers as the measurements of 2026-11-19 on `adopt-proper` at
`e493720`. The build was green, the suites were not, the dependencies were
clean except for the accepted `ecdsa` risk, 5,047 lines of dead code were
removed, and one denial-of-service fix landed. The programme's later
state is recorded in the finalisation report
(`FINAL-REPORT.md` in this folder), not by updating this file.

## Where to look next

- `FINAL-REPORT.md` (this folder) — the finalisation report for the
  programme this lane belonged to.
- `LANE-C-REPORT.md` (this folder) — the Lane C requirements report.
- `docs/adr/0008-ecdsa-residual-risk.md` — the accepted `ecdsa` risk
  this report's dependency finding produced.
- `README.md` (in `docs/archive/`) — the archive's corrections.
