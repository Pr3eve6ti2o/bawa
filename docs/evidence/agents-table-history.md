# AGENTS.md table history (evidence)

> **Scope:** this file is the historical record that used to live inline in `AGENTS.md`. It was moved here by audit finding D-02 (2026-11-30): the routing-table cells used to carry full figure histories and build attributions inline, which made the table unreadable. **The current figures stay in `AGENTS.md`** — this file is the record only. Do not quote a figure from this page as current; quote it as "the figure at commit X on date Y".
>
> **What you will be able to do after reading this page:** trace how the web test-suite pass count and the Android APK sizes changed over time, know which figures were superseded and why, and know who made the honesty-state corrections of 2026-11-29.

## Contents

- [Web vitest figure history (D-06)](#web-vitest-figure-history-d-06)
- [Android APK history](#android-apk-history)
- [Attributions removed from the honesty state](#attributions-removed-from-the-honesty-state)

## Web vitest figure history (D-06)

The web wallet test suite is vitest, run against `apps/web`. "Passed" counts tests that passed; "skipped" counts tests deliberately skipped (5, throughout); "failed" counts tests that failed. A figure is only meaningful with its commit: the suite grows as tests are added, so a higher pass count at a later commit may mean more tests, not fewer failures.

- 2026-11-30, token-gaps `2675504a` (internal VM): 137 files, 3,728 passed + 5 skipped; 32 sandbox timeout failures, proven environment artefacts by reference comparison against pristine `9ff381eb` (DECISIONS §74). The 32 failures were timeouts in the sandbox environment, not test failures — the same code passed on the reference commit, which is what "proven environment artefacts" means here.
- Earlier tips: 3,692 passed at the survey tip `9ff381eb` (loud-stone); 3,591 at the bug-hunt fix-phase tip `75429bb9`; 3,578 at the Lanes A+C+D tip `ebc9758f`; 3,573 at the Lane C tip `7637f5b0`; 3,479 at `bcf180e`; 3,437 at `1a85258`; 3,429 at `1253bf6`; 3,351 at the publish gates `734cfef`. Read down the list: the pass count climbs as the suite grows and as fixes land. A drop between two adjacent tips would mean tests were removed or started failing — none of the steps above is a drop.
- Sandbox non-reproduction (superseded as a blanket claim): on Node 22 the suite did NOT reproduce cleanly in this sandbox — 104 failed / 2,841 passed + 5 skipped on the guide-update tip; 79 failed / 2,866 passed + 5 skipped on pristine token-gaps `7a170f4`; timeout-dominated, varying run to run. An external audit run on a 1-CPU sandbox (Node 22.23.5) passed all 130 files, 3,599 passed + 5 skipped in 564 s. The honest statement is now in `AGENTS.md` (§3, web-wallet row): full-suite runs in this sandbox are timeout-prone and sandbox results vary with machine load; a clean pass on a quieter/full VM is the reference. The lesson: a sandbox failure count is evidence about the sandbox, not about the code, until a clean-environment run says otherwise — which is why the blanket "does not reproduce" claim was superseded rather than left standing.

## Android APK history

An APK is the Android installable package. Its size in bytes is a rough proxy for what is bundled: a debug APK is larger than a release APK because it carries debugging symbols and is unoptimised.

- Step 3 debug APK: 53,712,159 bytes (`e20cee6`) — built, installed and launched on an emulator; welcome and import screens verified visually. This is the APK that was actually run and seen working.
- Step 6 debug APK: 133,213,068 bytes (survey follow-through Lane 4 tip, `./gradlew assembleDebug --offline`) — not installed or launched. It is more than twice the Step 3 size and was never run — the size jump is unexplained in this record, and the APK is evidence of a build, not of a working app.
- Step 4: Trust Wallet Core 4.8.4 AAR built from source, commit `f9f312b`, 2026-11-28; `apps/android/core/libs/wallet-core-4.8.4.aar`, `ENGINE_BINDING_AVAILABLE` is `true`, on-device derivation bound (see `apps/android/TWC-AAR.md`). An AAR is Android's library package format; this one is Trust Wallet Core built from source, and the flag confirms the on-device derivation binding is available.

## Attributions removed from the honesty state

- The honesty-state corrections of 2026-11-29 were made by the bughunt fix-phase docs lane (Lane D). The live-send and swap-execution facts themselves stay in `AGENTS.md` §1. Attribution matters here because the honesty state is a record of who verified what; moving the attribution out of the table keeps the table readable while preserving who did the work.

## Next step

For the current figures, see [`AGENTS.md`](../../AGENTS.md) — the web-wallet row in §3 for the test suite, §1 for the live-send and swap-execution facts. For the decisions behind the figures, see [`docs/DECISIONS.md`](../DECISIONS.md) §74.
