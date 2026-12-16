# Engine reproducibility

- **Repository:** `Pr3eve6ti2o/bawa`
- **Source baseline:** `51c7e39`; Phase 3 complete.
- **Evidence date:** 2026-11-10 (baseline); 4.9.1 qualification 2026-11-12 (T20); 4.9.3 qualification 2026-11-12 (R08), applied 2026-11-13 (E02).
- **Recorded H7 results:** suite **92/92**, differential test **PASS**, fixtures **exact**.
- **Recorded T20 results (2026-11-12):** differential run of 4.9.1 against 4.8.4 — tools smoke 130 ok / 0 fail on both; 9 derive + 9 compare addresses identical; TON fixture PASS; EIP-1559 chainId 1 local sign PASS with byte-identical signed bytes and independent sender recovery 12/12; web vitest 28/28, tsc + build exit 0 on both; mainnet endpoints eth_chainId 0x1 on two public RPCs (read-only).
- **Recorded E02 results (2026-11-13):** differential run of 4.9.3 against 4.9.1 (R08 qualification + E02 snapshot re-verification) — tools smoke 217 ok / 0 fail; 9 derive + 9 compare addresses identical; TON fixture PASS; EIP-1559 chainId 1 local sign PASS with byte-identical signed bytes and independent sender recovery 12/12; web vitest 144/144, tsc + build exit 0; mainnet endpoints per R08 (`eth_chainId` `0x1` on two public RPCs, read-only; not re-probed by E02). No regressions found.
- **Recorded E03 results (2026-11-13):** CVE-2023-31290 re-verified first-hand on the 4.9.3 artifact (WASM sha256 `13a18a380202879c6877bccd38621e1af58f65b923dbe4d438dbffdd32c77217`, 10,422,325 bytes): mechanism ABSENT. Deterministic-stream reconstruction reproduces both test mnemonics exactly (32 fresh host-CSPRNG draws per 256-bit mnemonic; one stir probe draw on first create); vendored trezor-crypto hop source-proven at tag 4.9.3 (`bip39.c` `mnemonic_generate` → `random_buffer(data, 32)` → `wasm/src/Random.cpp` → one `crypto.randomBytes(4)` per byte); `mt19937`/`mersenne` zero hits in the installed package and the 4.9.3 tree; derivation draws identified as EC Jacobian z-randomization (27 = 3x9 per address, 18 = 2x9 per extended pubkey), output-neutral. Residuals: one-time WASI `random_get` on first ETH/TON/SOL/COSMOS derivation (never during mnemonic creation; exact Rust caller unpinned); host CSPRNG soundness assumed throughout.

Version checks and environment observations below were recorded first-hand on 2026-11-10. Historical guide and Android-draft evidence is identified separately; citing it does not imply a re-test. **PROPOSED** and **OPEN** items are not validated toolchain choices.

## Who this document is for

This document is for a reader who needs the engine to reproduce — the same inputs producing the same outputs, on any machine, from the pinned toolchain. After reading it you will be able to state the engine decision, the pinned toolchain, the reproduction steps and the expected results against H7, the lockfile strategy, the Android toolchain position, what this document does not establish, and the engine smoke suite (440 checks, 2026-11-26).

**Evidence base.** Repository `Pr3eve6ti2o/bawa`, source baseline `51c7e39`, Phase 3 complete. Evidence date 2026-11-10 (baseline); 4.9.1 qualification 2026-11-12 (T20); 4.9.3 qualification 2026-11-12 (R08), applied 2026-11-13 (E02). Recorded results: H7 suite 92/92, differential test PASS, fixtures exact; T20 differential run of 4.9.1 against 4.8.4 (tools smoke 130 ok / 0 fail on both; 9 derive + 9 compare addresses identical; TON fixture PASS; EIP-1559 chainId 1 local sign PASS); E02 differential run of 4.9.3 against 4.9.1 (tools smoke 217 ok / 0 fail; same address and sign results); E03 CVE-2023-31290 re-verified first-hand on the 4.9.3 artifact (mechanism ABSENT). Version checks and environment observations were recorded first-hand on 2026-11-10.

**Scope.** The engine only — Trust Wallet Core, the pinned toolchain, the reproduction steps, the lockfile strategy, the Android toolchain, and the smoke suite. It does not establish anything outside the engine; §6 states what it does not establish.

## Terminology

- **Engine:** Trust Wallet Core — the library that derives addresses and signs.
- **H7:** the recorded baseline results (suite 92/92, differential test PASS, fixtures exact).
- **Differential test:** running two versions (or two implementations) on the same inputs and requiring identical outputs.
- **Pin:** the exact version fixed in place (Core 4.9.3, applied 2026-11-13, E02).
- **PROPOSED / OPEN:** items that are not validated toolchain choices.


Next: 1. Engine decision.
## 1. Engine decision

In this section you will learn 1. Engine decision.

**DECISION (E02 2026-11-13) — UPGRADE the tool pin to Trust Wallet Core 4.9.3, owner-approved 2026-11-13 (overriding the R08 HOLD).**

This replaces the Phase 4 resolution against **Doc 4, M-21** (stay on 4.8.4) on the strength of the T20 qualification run recorded below. T20 qualification completed on 2026-11-12; R08 qualification of 4.9.3 completed on 2026-11-12 and E02 applied the upgrade on 2026-11-13 on owner approval; 4.9.3 is now the selected tool pin.

- **4.8.4 — previously selected and verified; superseded as the active pin.** It was pinned in `tools/hdwallet-gen/package.json` and `tools/hdwallet-gen/package-lock.json`. The supporting H7 evidence is the 92/92 suite result, a passing differential test and exact fixtures.
- **4.9.1 — previously selected; superseded as the active pin by 4.9.3 (E02 2026-11-13).** Installed and tested in scratch copies against 4.8.4: tools smoke 130 ok / 0 fail on both versions, exact fixtures, TON fixture PASS, EIP-1559 chainId 1 local sign PASS with byte-identical signed bytes and independent sender recovery, web vitest 28/28 with tsc + build exit 0 on both. No regressions found; the only measured differences are WASM +33,286 bytes and bundle +14.87 kB. The 4.9.1 / 4.9.2 npm packages are byte-identical except the version field, so D21/D30/D31 evidence on 4.9.2 applies at the artifact level.
- **4.9.3, selected (R08 qualification 2026-11-12; applied by E02 2026-11-13 on owner approval).** Installed and tested in scratch copies against 4.9.1: tools smoke 217 ok / 0 fail on both versions (corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F33, this bullet said 213, contradicting the E02 record above and three other records: docs/archive/programme-reports-2026-11-20/DIAGNOSTICS.md, the programme record (removed 2026-12-14) and the programme record (removed 2026-12-14), all 217; 213 appears nowhere else), exact fixtures, TON fixture PASS, EIP-1559 chainId 1 local sign PASS with byte-identical signed bytes and independent sender recovery, web vitest 120/120 with tsc + build exit 0 on both. No regressions found; the only measured differences are WASM +2,503 bytes and bundle +5.79 kB. The 4.9.3 delta is Solana-only (a `TransferCoreAsset` proto addition); the JS/TS API surface and the coin registry are identical, and the EIP-1559 signed bytes are byte-identical.
- **4.9.2 — guides’ reference engine only.** It is a prerelease per **Doc 4, M-21**, referenced at tag `17e3cd4`, dated 2026-11-06. Signing demos D21/D31 were recorded on it. In-browser send, sign and broadcast were never exercised. It is not this tool’s pin.
- **4.8.5, 4.8.6, 4.8.7 and 4.9.0** also exist on npm, verified on 2026-11-10. None was evaluated or selected.

Neither 4.9.1, 4.9.2 nor 4.9.3 carries an Android AAR (**Doc 4, M-21**). Changing the npm engine version would not, by itself, settle Android integration.

### Upgrade gate

An upgrade requires a **separate decision**, followed by an intentional update of the tool manifest and lockfile. Re-run and record:

1. Installation from the updated lockfile.
2. `npm run check` and the complete test suite.
3. The Python differential test.
4. Exact comparison against the existing fixtures.

Do not regenerate fixtures merely to make a changed engine pass. Any intended derivation or fixture-contract change requires its own decision. Upgrade evidence was recorded by T20 on 2026-11-12 and by R08 on 2026-11-12 (see §1); acceptance is the owner's decision, expressed by merging this change.


Next: 2. Pinned toolchain.
## 2. Pinned toolchain

In this section you will learn 2. Pinned toolchain.

The table distinguishes declared constraints, checked-in pins and observed runtimes. An observation is not automatically a project pin.

| Component | Pin or recorded value | Where the pin lives / evidence | Status |
|---|---|---|---|
| Trust Wallet Core, generator | **4.11.1** (web and tools; Android AAR 4.8.4) | `tools/hdwallet-gen/package.json` and `tools/hdwallet-gen/package-lock.json` | verified (landed 2026-12-16, launch-loop iteration 32, DECISIONS section 182; R08/E02 qualified the earlier 4.9.3 pin) |
| Node.js requirement | `>=22 <23`; CI uses Node 22 | Recorded runtime policy; CI Node selection | verified |
| Node.js on this VM | `v24.22.2` | VM observation; not the declared project range | observed — deviation |
| Python requirement | `>=3.11`; CI uses 3.13 | Recorded runtime policy; CI Python selection | verified |
| Python on this VM | `3.12.3` | VM observation | observed |
| npm on this VM | `11.19.1` | VM observation; not a separate CI pin | observed |
| npm in CI | Whatever ships with Node 22; no separate npm pin | CI Node installation | verified — unpinned separately |
| `cryptography` | `==51.0.1` | `requirements.txt` | verified |
| `bip-utils` | `==2.14.1` | `requirements.txt` | verified |
| `@ton/ton` cross-check | No numerical version asserted here; derivation cross-check only | M-39 T1 | verified — narrowly scoped |
| Gradle | `8.7` (wrapper, `gradle-8.7-bin.zip`; 8.9 was the Android draft's version only) | `apps/android/gradle/wrapper/gradle-wrapper.properties` | verified — Phase 7 build evidence (`android-evidence.md`) |
| JDK | **17 PROPOSED** | Proposal motivated by the Android Gradle Plugin 8.x requirement; starter compatibility still to be confirmed | PROPOSED |
| Android engine binding | Trust Wallet Core 4.8.4 AAR (Step 4, `f9f312b`, 29,994,177 bytes) | On-device execution verified Phase 1C (fixture gate PASSED) | CLOSED |

M-39 T1 establishes only the narrow `@ton/ton` derivation cross-check. It does not establish a broader engine substitution, signing capability or network-operation capability.

No JDK is installed on this VM. Gradle 8.7 is the grounded Gradle version (wrapper, `gradle-8.7-bin.zip`; Phase 7 build evidence in `android-evidence.md`) — 8.9 was the Android draft's version only, superseded when the starter chose 8.7. (Corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F33; was "Gradle 8.9 is the only grounded Gradle version".)


Next: 3. Reproduction steps.
## 3. Reproduction steps

In this section you will learn 3. Reproduction steps.

Use **Node 22** and **Python >=3.11** for a range-compliant reproduction. CI uses Python 3.13. The recorded VM’s Node v24.22.2 result must remain labelled as an out-of-range observation.

The following commands use a POSIX shell. Run the generator and Python checks from `tools/hdwallet-gen`, then return to the repository root for registry validation.

```sh
git clone https://github.com/Pr3eve6ti2o/bawa.git
cd bawa
git checkout --detach 51c7e39

cd tools/hdwallet-gen
npm ci
npm run check
npm test

python3 -m venv .venv
. .venv/bin/activate
python -m pip install -r requirements.txt
python test/differential_test.py
deactivate

cd ../..
node scripts/validate-registry.mjs
```

### Expected results against H7

The recorded H7 outcomes are **92/92**, **PASS** and **exact fixtures**. For setup, check and registry-validation commands, the table gives the expected success condition rather than claiming an additional recorded transcript or output count.

| Step | Expected result |
|---|---|
| Fresh clone and checkout | Checkout succeeds and `HEAD` resolves to the baseline identified by `51c7e39`. |
| `npm ci` in `tools/hdwallet-gen` | Installation succeeds using the committed lockfile, retaining the lockfile pin rather than resolving an upgrade (4.9.3 at H7; 4.11.1 now). |
| `npm run check` | The checked-in check script completes successfully. |
| `npm test` | **92/92 passing**, matching H7. |
| Create and activate the Python venv | An isolated environment is active under a Python version satisfying `>=3.11`. |
| `python -m pip install -r requirements.txt` | Installation succeeds with the pinned requirements (cryptography 50.0.2 and bip-utils 2.12.3 at H7; 51.0.1 and 2.14.1 now). |
| `python test/differential_test.py` | **PASS**, matching H7. |
| `node scripts/validate-registry.mjs` from the repository root | Registry validation completes successfully, without validation failures. No validator count is asserted here. |
| Fixture acceptance across the reproduction | Existing fixtures remain an **exact match**, as recorded at H7. |

This procedure is not a claim that a new clean-room run has been performed, or that CI already uses these installation commands.

### Fixed derivation and fixture contract

Use **BIP-39, 24 words, with an empty passphrase**. Account **0** is fixed. Where a receiving branch is present, only branch **0** is in policy; `i` denotes the receiving address index.

| Chain | Fixed derivation policy | Scope |
|---|---|---|
| BTC | `m/84'/0'/0'/0/i` | Account 0, receiving branch 0 |
| ETH | `m/44'/60'/0'/0/i` | Account 0, receiving branch 0 |
| TRX | `m/44'/195'/0'/0/i` | Account 0, receiving branch 0 |
| TON | `m/44'/607'/0'` | Generation-only; do not append a receiving branch or index |

**Documented deviation:** BTC testnet4 uses the **mainnet derivation path** by policy. Do not silently substitute a different derivation when reproducing its fixtures.

BTC, ETH and TRX xpubs share version `0488b21e`. Cross-chain xpub misuse among those three is therefore **undetectable from serialisation alone**. Preserve chain and derivation context; the version bytes are not a chain-identity check.


Next: 4. Lockfile strategy.
## 4. Lockfile strategy

In this section you will learn 4. Lockfile strategy.

**Plan decision 6: per-app lockfiles.**

- Lockfiles today: `tools/hdwallet-gen/package-lock.json`, `apps/web/package-lock.json` and a root `package-lock.json` (since the 2026-11-26 lockfile repair; see `docs/SECURITY.md`). (Corrected 2026-11-28, docs-currency Lane B.)
- `apps/web` and `apps/android` must each receive their own lockfile during **Phases 6–7**. [Correction 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F33: Phase 7 is complete and `apps/android` has no lockfile — no `gradle.lockfile` or `libs.versions.toml` exists in the tree at main `4f9b33d9`. The Android lockfile was never created; this stands as an open reproducibility gap. Creating it is separate work, not done in this lane.] [Re-verified 2026-12-04, docs-refresh-2: still no `gradle.lockfile` or `libs.versions.toml` at main `a3a9a246`; the gap stands.] [Re-verified 2026-12-05, docs-refresh-3: still no `gradle.lockfile` or `libs.versions.toml` at main `1f8bcb64`; the gap stands.]
- A root lockfile now exists (2026-11-26 repair); the per-app lockfiles above stand, and the root lockfile covers the root workspace. (Corrected 2026-11-28, docs-currency Lane B.)
- The generator’s lockfile must not be treated as a lockfile for either application.

### Known CI drift

CI runs `npm ci` (verified first-hand in `.github/workflows/ci.yml`, 2026-11-28, docs-currency Lane B) — the `npm install` drift recorded here is closed.

Record this as an unresolved reproducibility gap. **Do not claim CI reproducibility** from the presence of the lockfile or from the passing H7 suite. A CI installation change and its verification are separate implementation work, not completed by this document.


Next: 5. Android toolchain.
## 5. Android toolchain

In this section you will learn 5. Android toolchain.

### Grounded evidence

- **Gradle 8.9** was recorded in the Android draft’s `gradle-wrapper.properties`. [Correction 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F33: the built starter's wrapper is Gradle **8.7** (`gradle-8.7-bin.zip`), chosen over the draft's 8.9; Phase 7 grounds 8.7 with a successful build (`android-evidence.md`). 8.7, not 8.9, is the grounded Gradle version.]
- **JDK 17 is PROPOSED**, motivated by the Android Gradle Plugin 8.x requirement. This does not select an AGP version or establish compatibility with the WDK starter.
- **No JDK is installed on this VM.**
- The local Android draft’s Gradle execution was blocked by **sandbox loopback interception in its own environment**. This is a recorded result, **not re-tested here**, and is not successful build evidence.

### Binding remains OPEN

As of the evidence date, **no wallet-core version ships a downloadable Android AAR**. In particular, neither 4.9.1, 4.9.2 nor 4.9.3 carries one (**Doc 4, M-21**). The verified npm tool pin does not establish an Android binding or native dependency delivery route.

**Phase 5 must:**

1. Settle the Android engine-binding question **before any starter integrates it**.
2. Establish the binding’s source, dependency and build requirements.
3. Confirm the WDK starter’s own toolchain requirements, including whether the proposed JDK 17 and the draft’s Gradle 8.9 are appropriate.

**Phase 7 must:**

1. Produce real Android build evidence for the settled binding.
2. Confirm the toolchain through that build, rather than treating the draft wrapper or JDK proposal as proof.
3. Record the actual versions, lockfiles, commands and build outcome.

The binding remains **OPEN**, and JDK 17 remains **PROPOSED**, until the corresponding decisions and verification are completed.

**Update 2026-11-28 (docs-currency Lane B, corrected 2026-11-28 by Lane A docs audit):** the toolchain is installed and proven on loud-stone (JDK 17.0.21.1, SDK platforms 34+35, `./gradlew assembleDebug` BUILD SUCCESSFUL); an APK was built and run on an emulator (Phase 7, `docs/android-evidence.md`); Android Step 3 is done (`e20cee6`: data layer from the versioned JSON export, 87 chains, 169 RPCs, 4 testnets, 21 tokens, 77 unit tests, APK 53,712,159 bytes); Step 4 is DONE (`f9f312b`, 2026-11-28): the Trust Wallet Core 4.8.4 AAR is built from source and in-tree (`apps/android/core/libs/wallet-core-4.8.4.aar`; see `apps/android/TWC-AAR.md`), `ENGINE_BINDING_AVAILABLE` is `true` (`DerivationPolicy.kt:201`) — on-device derivation is bound, not stubbed. Execution on-device is now verified (Phase 1C fixture gate PASSED on-device). The binding is therefore no longer OPEN for the AAR's existence — and the on-device execution proof, the remaining open item, is now closed too. (Update 2026-12-01, Phase 4 Lane 4E.) 'No JDK installed' and 'no Android build yet' above are stale as of 2026-11-27.


Next: 6. What this document does NOT establish.
## 6. What this document does NOT establish

In this section you will learn 6. What this document does NOT establish.

- **No signing/broadcast code:** this reproduction procedure supplies or validates no signing or broadcast implementation. D21/D31 are historical reference-engine demos, not evidence of working browser integration. In-browser send, sign and broadcast HAVE been exercised: in-browser SOL native + SPL signing verified in the browser; BTC exact-spend signing re-probed with the real WASM core; EVM broadcast exercised live on mainnet (first send 2026-11-29, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250). (Correction 2026-12-01, Phase 4 Lane 4E.)
- **No mainnet use:** derivation paths, xpubs and exact fixtures are not evidence of mainnet operation or production readiness. Mainnet transactions and real funds are outside this procedure.
- **No Android build yet:** there is no successful Android build evidence here. The binding is OPEN; the draft’s sandbox blockage was not re-tested. (Superseded — see the §5 update, 2026-11-28: the toolchain is installed, an APK was built and run, Step 3 is done.)
- **No expansion of the Node range:** this VM’s Node v24.22.2 is outside `>=22 <23`. Tests passing anyway is a recorded deviation, not a change to the supported range.
- **No automatic upgrade or CI reproducibility claim:** npm release availability does not validate an upgrade, and the `npm install` drift is closed (CI runs `npm ci`, verified 2026-11-28).


Next: 7. Engine smoke suite — 440 checks.
## 7. Engine smoke suite — 440 checks (2026-11-26)

In this section you will learn 7. Engine smoke suite — 440 checks (2026-11-26).

> **Update 2026-12-03 (final re-pin pass):** the current total is **457 checks** (429 smoke + 28 register-links, re-run 2026-12-03 at the merged fix-audit-3 tip `9a8c5477` on mild-elm). The 455 figure below is the 2026-12-02 record, kept as written.
>
> **Update 2026-12-02 (fix-audit-3 Lane F, audit-redo finding 1F-F33):** the current total is **455 checks** (427 smoke + 28 register-links, re-run 2026-12-02 at `0a1963f2` on mild-elm). The 440 figure below is the 2026-11-26 record, kept as written.

Re-run first-hand by the guide-update pass on 2026-11-26, Node v22.23.4,
in `tools/hdwallet-gen` (`npm ci` then `npm test`, exit 0): **412** smoke
`ok` checks + **28** register-links `PASS` checks = **440, 0 fail**.
This matches the 2026-11-24 record in
the readme marketing programme record, so the 440 citation lands
on this tree. Setup note: the first run failed `MODULE_NOT_FOUND`
(`@trustwallet/wallet-core`) because `tools/hdwallet-gen/node_modules`
was not installed — `npm ci` in that directory is required before
`npm test`; that is a setup step, not a product failure.
