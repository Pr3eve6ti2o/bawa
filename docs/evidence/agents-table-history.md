# AGENTS.md table history (evidence)

Moved out of `AGENTS.md` (audit finding D-02, 2026-11-30): the routing-table
cells used to carry full figure histories and build attributions inline. The
current figures stay in `AGENTS.md`; the history below is the record only.

## Web vitest figure history (D-06)

- 2026-11-30, token-gaps `2675504a` (internal VM): 137 files, 3,728 passed +
  5 skipped; 32 sandbox timeout failures, proven environment artefacts by
  reference comparison against pristine `9ff381eb` (DECISIONS §74).
- Earlier tips: 3,692 passed at the survey tip `9ff381eb` (loud-stone);
  3,591 at the bug-hunt fix-phase tip `75429bb9`; 3,578 at the Lanes A+C+D
  tip `ebc9758f`; 3,573 at the Lane C tip `7637f5b0`; 3,479 at `bcf180e`;
  3,437 at `1a85258`; 3,429 at `1253bf6`; 3,351 at the publish gates
  `734cfef`.
- Sandbox non-reproduction (superseded as a blanket claim): on Node 22 the
  suite did NOT reproduce cleanly in this sandbox — 104 failed / 2,841
  passed + 5 skipped on the guide-update tip; 79 failed / 2,866 passed +
  5 skipped on pristine token-gaps `7a170f4`; timeout-dominated, varying
  run to run. An external audit run on a 1-CPU sandbox (Node 22.23.5)
  passed all 130 files, 3,599 passed + 5 skipped in 564 s. The honest
  statement is now in `AGENTS.md` (§3, web-wallet row): full-suite runs in
  this sandbox are timeout-prone and sandbox results vary with machine
  load; a clean pass on a quieter/full VM is the reference.

## Android APK history

- Step 3 debug APK: 53,712,159 bytes (`e20cee6`) — built, installed and
  launched on an emulator; welcome and import screens verified visually.
- Step 6 debug APK: 133,213,068 bytes (survey follow-through Lane 4 tip,
  `./gradlew assembleDebug --offline`) — not installed or launched.
- Step 4: Trust Wallet Core 4.8.4 AAR built from source, commit `f9f312b`,
  2026-11-28; `apps/android/core/libs/wallet-core-4.8.4.aar`,
  `ENGINE_BINDING_AVAILABLE` is `true`, on-device derivation bound
  (see `apps/android/TWC-AAR.md`).

## Attributions removed from the honesty state

- The honesty-state corrections of 2026-11-29 were made by the bughunt
  fix-phase docs lane (Lane D). The live-send and swap-execution facts
  themselves stay in `AGENTS.md` §1.
