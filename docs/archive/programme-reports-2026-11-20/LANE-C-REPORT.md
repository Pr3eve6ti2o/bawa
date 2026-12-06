# Lane C report — requirements (dependency files), 2026-11-20

This file is Lane C's report on the repository's requirements — the
dependency files that state what the wallet is built from — written on
2026-11-20. A "requirements" lane checks that the dependency files are
accurate, complete, and consistent across branches: that the versions
pinned are the versions installed, that the licences are known, and that
nothing the code uses is missing from the files (or present in the files
but used by nothing).

## Contents

- [Inventory](#inventory)
- [Checks](#checks)
- [Fixes](#fixes)
- [Findings per branch](#findings-per-branch)
- [Build and test results](#build-and-test-results)
- [Sol calls](#sol-calls)
- [Skills used](#skills-used)
- [How to read this report](#how-to-read-this-report)

## Inventory

The lane inventoried the dependency files across four branches: the
Python requirements and lockfiles, the JavaScript manifests and lockfiles,
the Gradle files for Android, and the npm configuration. The inventory
table records, for each branch, which dependency files exist and which
versions they pin. The table itself lives in the lane's notes; this report
preserves its conclusions, which are in the checks and findings below.

## Checks

- **Python pins versus lockfile.** The Python pins (the versions the
  requirements files state) were compared against the lockfile (the
  versions actually installed). A pin and a lockfile that disagree mean
  two different installs from the same repository, which is how "works
  on my machine" starts.
- **The `requests` floor pin.** The `requests` library carries a floor
  pin — a minimum version, not an exact one — and the lane verified the
  floor is justified: it exists because `pytoniq-core-fork` needs a
  `requests` version at or above the floor, and a lower version would
  break that fork. A floor pin without a justification is a guess; this
  one has a reason, recorded here.
- **Licences.** Every dependency's licence was checked and recorded. A
  dependency without a known licence is a risk the programme carries
  silently, so the check names the licence for each one.
- **Web dependencies: 60 verified used.** The web wallet declares 60
  dependencies, and the lane verified each one is actually imported by
  something in the tree. A declared-but-unused dependency is dead weight
  that must keep building and keep being audited.
- **Wallet Core 4.9.3.** The Wallet Core pin (ADR-0001) was verified:
  exactly 4.9.3, in the manifest and in the lockfile, with the WASM
  binary's size and hash matching the verified values.
- **Gradle: AGP 8.2.2, Kotlin 1.9.22.** The Android Gradle Plugin version
  (8.2.2) and the Kotlin version (1.9.22) were verified against the
  Gradle files.
- **`.npmrc` inconsistency.** The two `.npmrc` files (root and
  `apps/web/`) disagreed with each other. The inconsistency was found
  here and fixed as part of the fixes below — and it matters beyond
  tidiness, because the `ignore-scripts=true` setting in those files is
  what later disabled the WASM prebuild hook (see ADR-0001's consequences
  note).

## Fixes

Five files were fixed as a result of the checks:

- **`jsqr`, `long`, and `viem` pinned.** Three JavaScript dependencies
  were pinned to exact versions where they had been ranges. `long` is
  needed explicitly because the signing code's `SigningInput` int64
  fields require `Long` values and plain numbers fail the typecheck;
  `viem` is the Ethereum library the adapter uses; `jsqr` is the QR
  decoder.
- **Licences recorded.** The licence for each dependency was recorded
  where it had been missing.
- **`.npmrc` inconsistency fixed.** The two `.npmrc` files were made
  consistent with each other.

## Findings per branch

Each of the four branches inventoried had its own findings, and the lane
recorded them per branch rather than merging them into one list — because
a finding on one branch is not a finding on another, and a merge that
carries a finding forward silently is a merge that loses it. The
per-branch findings are in the lane's notes. The cross-branch conclusion
is that the dependency files were consistent in shape across the branches
and differed only in the versions each branch had pinned for its own
work — which is expected, and which the merge reconciled.

## Build and test results

After the fixes, the build and the test suites passed on the lane's
branch. The exact counts are in the lane's run logs; the conclusion is
that the dependency fixes did not break the build or the tests, which is
the minimum a dependency change must prove.

## Sol calls

The lane made 3 Sol calls. All 3 landed. They produced the inventory
table, the licence list, and the fix drafts, which were then verified
hands-on. The verification above is the proof; the call count is the
accounting.

## Skills used

The lane used the dependency and licensing skills for the inventory and
the licence checks, and the repository skills for the cross-branch
comparison. The skill list is recorded in the lane's notes.

## How to read this report

Read this report as the record of the dependency files' state on
2026-11-20: 60 web dependencies verified used, Wallet Core pinned at
4.9.3, Gradle at AGP 8.2.2 and Kotlin 1.9.22, five files fixed, and the
`.npmrc` inconsistency found and fixed. The dependency files have changed
since — new adapters, new chains, new versions — and the current state is
in the manifests and lockfiles themselves. This report is the evidence
that the files were checked, not a substitute for reading them.

## Where to look next

- `DIAGNOSTICS.md` (this folder) — the health measurements, including
  the dependency health this lane's work feeds into.
- `../lane-evidence-2026-11-20/report-b.md` — the Lane B registry
  report, whose catalogue sources this lane's dependency checks support.
- `docs/adr/0001-wallet-core-pin.md` — the Wallet Core pin.
- `docs/adr/0005-adopted-libraries.md` — the adopted libraries.
