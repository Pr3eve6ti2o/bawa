# Testing Strategy

Bawa uses layered testing because a wallet implementation can be internally consistent and still be wrong.

## Who this document is for

This document is for a reader who needs the testing strategy — what is covered, what is not, and where the gaps are. After reading it you will be able to state the deterministic standards vectors required, what the current automated coverage actually comprises, what independent differential verification checks, what the negative and security tests cover, what TON-specific coverage exists, what the application integration tests do, and how the wallet's privacy and sovereignty claims are verified instead of asserted — and what is still missing.

**Scope.** Five layers: deterministic standards vectors, independent differential verification, negative/security tests, TON-specific coverage, and application integration tests. The required coverage is not all implemented — this document says plainly what is missing. The current Trust Wallet Core generator contains public regression fixtures; full published-vector coverage is FAIL (vectors covering TRX and indices 1–2, not only BTC/ETH index 0). The root README used to carry this as a §18 table; the rewritten README no longer has that section, so the FAIL is recorded here instead.

**Why layered testing.** A wallet implementation can be internally consistent and still be wrong — internally consistent means it agrees with itself; it does not mean it agrees with the standard. That is why the strategy layers deterministic standards vectors, independent differential verification against a second implementation, negative and security tests, TON-specific coverage, and application integration tests.

## Terminology

- **Deterministic standards vectors:** the published BIP-39, BIP-32, BIP-84 and BIP-44 test vectors — fixed inputs with fixed expected outputs.
- **Differential verification:** comparing two independent implementations (Trust Wallet Core versus bip_utils) on the same vectors and the same addresses.
- **Negative/security tests:** tests that feed bad input (wrong checksum, bad path, tampered record) and require the code to refuse, not to produce a plausible wrong answer.
- **Fixture gate:** the offline check that the generator reproduces the published fixtures before anything else runs.

## Deterministic standards vectors

Required coverage — not all items below are implemented:

- BIP-39 mnemonic validation and mnemonic-to-seed vectors;
- BIP-32 master and child vectors, including hardened and leading-zero cases;
- BIP-84 Bitcoin native-SegWit outputs;
- BIP-44 Ethereum outputs;
- extended-key serialization and checksum behaviour.

Current automated coverage comprises BTC/ETH/TRX watch-only smoke derivations at indices 0–1 on both the receiving and change branches, CLI and daemon checks (including branch rejection), an address-only differential test for BIP-84 Bitcoin and BIP-44 Ethereum at indices 0–1, BIP-44 TRON at indices 0–1, BTC change 0, TON, BIP-84 abandon anchors, Hardhat account 0 and BIP-32 test-vector-1 xpubs (T30), and a payment-record schema/arithmetic check (`test/payment_record_check.py`, stdlib-only; shipped example PASS, tampered copy rejected). It does not cover BIP-39 mnemonic validation or mnemonic-to-seed vectors, BIP-32 master/child vectors including hardened and leading-zero cases, or extended-key serialisation/checksum behaviour.

The current Trust Wallet Core generator contains public regression fixtures. **Full published-vector coverage** is **FAIL**: vectors covering TRX and indices 1–2, not only BTC/ETH index 0. (The root README used to carry this as a §18 table; the rewritten README no longer has that section, so the FAIL is recorded here instead.)

## Independent differential verification

Bawa uses bip_utils only as an independent reference implementation for overlapping standards and paths.

~~~text
official vector
      ↓
Trust Wallet Core ──────┐
                        ├── compare public outputs
bip_utils ──────────────┘
~~~

The pinned bip-utils==2.14.1 dependency is not imported by runtime wallet-generation code. (Pin source: `requirements.txt` — corrected 2026-12-11; the 2.12.3 figure that stood in this file and in `docs/wallet-build-skill/status.md` and `process.md` was stale.)

Run from the repository root:

~~~bash
python3 -m venv .venv
. .venv/bin/activate
python3 -m pip install -r requirements.txt
python3 test/differential_test.py
~~~

Never put a real mnemonic, seed, xprv, hardware-wallet secret or production backup in tests.

## Negative/security tests

Required automated negative/security coverage — this is not a list of passing tests.

- malformed JSON — **no automated coverage**;
- oversized JSON lines — **no automated coverage**;
- invalid chain names, **partial, daemon only**;
- negative indexes — **covered**;
- indexes at or above 2^31 — **no automated coverage**;
- malformed Base58/checksums — **no automated coverage**;
- private extended keys supplied where public keys are required — **covered** (`test/smoke.test.js`: `compare.js` rejects a private key with a non-zero exit, ZPRV case; `derive-daemon.js` likewise);

`compare.js` rejects private extended keys (`validateAccountKey` per chain xpub, `tools/hdwallet-gen/compare.js:126`; `tools/hdwallet-gen/extended-key.js:257-262`). The 2026-11-09 probe that fed an xprv to it and printed the same BTC address three times (exit 0) is superseded — the code now rejects private keys (exit 1), and `test/smoke.test.js` covers it. (Corrected 2026-12-02, fix-audit-3 C-H03.)

- corrupted AES-GCM ciphertext — **no automated coverage**;
- wrong data keys — **no automated coverage**;
- truncated recovery artifacts — **no automated coverage**;
- symlinked secret paths — **no automated coverage**;
- unexpected existing outputs — **no automated coverage**;
- missing.env — **no automated coverage**.

Implemented guards are not automated tests: `tools/hdwallet-gen/derive.js:156–165` enforces `MAX_INDEX 2147483647`, and `tools/hdwallet-gen/extended-key.js:261` rejects private extended keys (`validateAccountKey`); `tools/hdwallet-gen/derive-daemon.js:67` sets the same `MAX_INDEX`, and `:136,167–171` reject over-long lines ("request too large") and malformed JSON ("bad json").

## TON-specific coverage

TON needs explicit fixtures for:

- mnemonic scheme;
- derivation path;
- wallet contract/version;
- workchain;
- mainnet/testnet presentation;
- wallet/subwallet ID;
- bounceable/non-bounceable address forms.

The verified fixture is recorded in docs/11-trust-wallet-and-independent-verification: Wallet V4 R2, wallet ID 698983191, derivation path m/44'/607'/0', non-bounceable mainnet presentation UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn. The fixture IS asserted as a derivation: `apps/web/src/wallet/lane-c-vectors.test.ts:194-208` derives addresses from the ripple fixture mnemonic and asserts equality with the expected table, which includes TON index 0 = 'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn' (:49); the address string also appears in `apps/web/src/wallet/adapters/ton.test.ts:6` and `import-wallet.test.tsx:60`, not only in `boundary.test.ts`. (Correction 2026-12-01, Phase 4 Lane 4E.)

A syntactically valid TON address is not enough evidence of derivation correctness.

## Application integration tests

Planned application integration tests: no payment-tracking implementation, integration test harness or runnable integration-test command exists at this revision. Run it as an external manual procedure only when a tracking implementation exists.

Payment tracking must be tested separately from wallet derivation:

~~~text
address allocation
      ↓
known funding event
      ↓
chain observation
      ↓
payment match
      ↓
confirmation/finality
      ↓
atomic claim
      ↓
fulfillment
      ↓
reconciliation
~~~

Exercise duplicate observations, provider failures, restarts, reorgs and late payments.

## End-to-end tests: mocked in CI, live by opt-in (2026-12-12)

The suite is 19 spec files / 35 tests (E2E-01…E2E-19, contract in `apps/web/e2e/manifest.json`) driving the built app in Chromium through real UI flows: create/unlock/lock, balances, Add token, Send simulation, RPC failover and the RPC manager, devnet toggle, QR share cards, refresh failure. The same specs and the same assertions run in both modes; only the network differs.

**Mocked mode (default; what CI runs).** Unless `E2E_LIVE=1` is set, a `beforeEach` in `e2e/helpers.ts` installs `e2e/network-fixtures.ts`, which intercepts every non-local request (and closes price-feed WebSockets) and answers with protocol-shaped canned data: EVM JSON-RPC with per-host chain identity read from the app's own chain registry, Solana/TON/TRON/UTXO shapes, CoinGecko/DexScreener/CoinLore/Coinbase/DefiLlama/TonAPI prices, Blockscout/Routescan history. A spec's own routes (failover aborts, the G-02 simulation mock, the refresh-failure block) are registered after the fixture and take precedence. Run it with `npm run build:e2e` then `npm run test:e2e` in `apps/web`. This mode is deterministic and bounded, so the CI job `E2E (mocked, deterministic)` enforces it on every push and pull request. It proves UI flows, state handling, grouping, honest unavailable/price states, failover logic and error copy. It does not prove that any real endpoint answers today, that a real token contract still has the metadata the fixture pins, or that live prices/liquidity still match the pinned cases.

**Live mode (explicit opt-in; never push/PR CI).** `E2E_LIVE=1` installs no fixture: the identical specs run against the real RPC, price and indexer endpoints, including the funded public watch address and real token contracts. Run it with `npm run test:e2e:live` in `apps/web`, or dispatch `.github/workflows/e2e-live.yml` (`E2E live network (opt-in, non-blocking)`, `workflow_dispatch` only). Live runs are slow (background refresh touches dozens of endpoints, with retry backoff) and can fail on a third-party outage or a changed token; that is why they are manual. A live failure is investigated as either a real product/endpoint change or an upstream flake — never by deleting the assertion, and never by quietly re-pinning the fixture to match a broken live answer.

When a mocked run fails, first decide which side is wrong: the app, the spec's picture of the UI, or the fixture's picture of the protocol. The split's first run found all three kinds, including real product bugs (pair-less tokens could not be added; an RPC switch inside the balance-freshness window claimed a refresh it never fetched; a cache-resolved balance lost its answering-host line) — those were fixed in the app, not mocked around.

## Clean-install recovery rehearsal (2026-12-24)

`apps/web/src/wallet/recovery-rehearsal.test.ts` (8 tests) rehearses the recovery procedure in `docs/RECOVERY.md` end to end against disposable wallets generated fresh in each test: create, record public addresses, store the vault, lock, wipe all storage (the simulated clean install), restore from the backed-up phrase alone, and verify the restored addresses match the originals. The password x BIP-39 passphrase matrix (neither, either, both) runs on representative chains (BTC, EVM, Solana, TON, Cosmos, XRP); one case restores and compares every supported chain. Negative cases pin the failure behaviour: a wrong vault password is rejected and the vault stays locked, an invalid or truncated phrase is rejected, and a wrong or omitted passphrase silently derives a different wallet — BIP-39 has no passphrase check, so the address comparison is the gate. The vault backup-envelope restore is covered too, including that the passphrase is never persisted and must be re-supplied after a backup restore. No real funds and no recorded secrets: phrases exist only in test memory, are never logged, and are compared by boolean equality so a failure diff cannot print one. This proves the code path at the tested commit; it does not prove any user's backup, and the simulated wipe is not a fresh-browser-profile install.

## Wallet verification methods (2026-12-11)

Privacy and sovereignty claims ("no address is linked to personal information", "the wallet works through the user's own node alone", "a lying provider cannot invent balances") are not proven by reading the code. Each needs a run. These are the methods; Bawa needs its own small equivalents (scripts + a test runbook), not a dependency on another project's tooling.

- **Traffic audit (mitmproxy).** Run the wallet in a dedicated browser profile (or an emulated Android device) behind a local proxy, capture every request, and annotate what each request carries: address? IP? seed or key material? browsing history? orderflow? The audit proves the address-correlation and privacy-hygiene rules in `docs/SECURITY.md` instead of asserting them. Any request that carries key material is a failure, not a finding to triage.
- **Lying-provider test.** Point the wallet at a local proxy that forwards to a real upstream but inflates every balance result (for example ×1,000,000) and see whether the wallet displays the fake balance, warns, or refuses. Adapt the lied-about method per chain's balance path (chains that read balances from an indexer API instead of a chain call need the lie adapted to their path). This is the cheap check that stands in for a full light-client integration — the light client itself is OPTIONAL (§33.3), the test is not.
- **Walk-away test.** Deny everything except the user's chosen RPC endpoint (and only plain chain-API methods), then test account creation (before and after RPC configuration), import, native + token balance lookups, a token send, and the balance update after the send — with only that endpoint reachable. This proves the provider-independence rule in §15.8. Generalise it across chains: "only the user's configured endpoints reachable".

**Clear-signing benchmark set (legibility acceptance test).** A signing screen is legible only if it renders every benchmark below in plain language — amount, recipient, chain, fees and outcome — at 390, 412 and 1280 px, without showing raw calldata as the explanation. The ten benchmarks, in rising difficulty:

1. Transaction details: a plain native transfer with every field named.
2. ERC-20 transfer: token, amount and recipient, not a contract call.
3. ERC-721 transfer: collection, token id and recipient.
4. ERC-1155 transfer: token id, amount and recipient, including a batch.
5. USDC approval: which token, which contract, how many — and an unlimited approval called out as unlimited.
6. Failed simulation: a transaction that would revert, warned before signing, with the revert reason in plain language.
7. Aave supply: a DeFi deposit explained as an outcome (what leaves, what is received, what can be withdrawn).
8. Safe nested Aave supply: the same outcome reached through a multisig wrapper, decoded through the nesting.
9. Nested multisend: several transfers in one transaction, each listed, totalled, none hidden.
10. Nondeterministic outcome: a transaction whose result depends on state at inclusion, warned as nondeterministic with the range stated.

A benchmark that renders as a hash, an unknown contract call, or a missing amount fails the set, and the wallet fails rung 0.5.2 of the §33.1 ladder until it passes. Record the run with dated screenshots per benchmark; a claim without the screenshots is unknown under the §33.2 evidence discipline. The self-test page pattern makes this repeatable: a page in the wallet (or its test build) that fires each benchmark at the wallet's own signing screens with disposable fixtures, so any builder — or user — can re-run the acceptance test without constructing transactions by hand. Building that page is OPTIONAL (§33.3); passing the benchmarks is not. The full playground tab scope, when scoping that page, is wider than the benchmark subset: Transactions, Signatures, EIP support, app-isolation, transaction simulations, scam alerts, ERC-8213 digests, and custom calldata, with ERC-20 approve/transfer, a lending-supply call and a 7702 multi-call as fixtures.

**Self-assessment.** Score each requirement PASS / PARTIAL / FAIL / EXEMPT / UNRATED, with the worst-version rule: web and Android must both pass for the item to pass. Say how each claim is verified: self-evident (visible in UI / code), independently audited, or unverified — an unverified claim is not a requirement. The test for adding any new guide requirement is the rule-selection bar: objectively measurable, technology-neutral, immediately feasible, pragmatic, and raising the bar over time.

Entry point: the test taxonomy and the release gates for this revision live in docs/10-operations-and-testing/. The executable suites are the smoke suite at test/smoke.test.js plus the register-links suite at test/register-links.test.js, run together with npm test from tools/hdwallet-gen (429 smoke checks + 28 register-links checks = 457 total, re-run 2026-12-02 on the fix-audit-3 Lane E tree, base `4f9b33d9`), and the differential test at test/differential_test.py. (Corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F31; was "docs/10" and "412 + 28 = 440".) Use npm run check from tools/hdwallet-gen to verify the tools' syntax and the daemon's startup probe, and.github/workflows/ci.yml for the CI steps. The supported Node range is >=22 <23.

Verification record (2026-11-09, muse-vm, Node v24.22.2 — outside the declared >=22 <23 range): on commit 754721cd, smoke suite 28/28 exit 0; check exit 0; differential test exit 0 with the BTC bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd and ETH 0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7 addresses in the provisioned environment, and exit 1 in a clean venv with ModuleNotFoundError: No module named 'bip_utils' before installing the pinned requirements. Full published-vector coverage — FAIL (see "Deterministic standards vectors" above; the README §18 link it used to carry is gone with the README rewrite). The Node-version requirement has been verified in range on Node 22.23.4 (2026-11-08, 28/28); do not mark in-range validation as completed.

Verification record (2026-11-27, loud-stone, Node v22.23.4, token-gaps `33f1ff1`, docs-currency Lane 4): root `npm test` — smoke suite 412 ok / 0 not-ok, register-links 28 PASS, exit 0; web `npm run test` — 120 files, 3,216 passed + 5 skipped, 0 failed, 92.66 s; web `npm run build` exit 0, total JS 4,473,583 bytes, largest chunk 2,906,489 bytes.

Verification record (2026-11-28, loud-stone, publish gates at token-gaps `2205f15`, P2/P3 merge + bughunt-v2-fixes — NOT a fresh run, figures as verified first-hand before pushing): web typecheck 0, eslint 0, build 0; web `npm run test` — 129 files, 3,347 passed + 5 skipped, 0 failed; total JS 4,482,619 bytes (budget 6,000,000, passing by 1,517,381); diagram-references test 5/5; live site root 200 serving `index-B2tRFRuM.js` (gh-pages `5d64609`). A fresh full verification run at `2205f15`, including the root smoke and register-links suites, is still owed; these are the pre-push publish gates, not a re-run.

Verification record (2026-11-28, loud-stone, token-gaps `734cfef`, docs-currency Lane B — hands-on, 0 Sol calls): root `npm test` re-run first-hand, exit 0 — smoke suite 412 ok / 0 not-ok, register-links 28 PASS (440 checks, 0 fail); web gates as verified first-hand by the coordinator before pushing: typecheck 0, eslint 0, build 0, vitest 129 files / 3,351 passed + 5 skipped / 0 failed, total JS 4,482,622 bytes (budget 6,000,000, passing by 1,517,378); live site root 200 serving `index-BxW-qfX0.js` (gh-pages `43fe69f`). This closes the fresh-full-run item the `2205f15` record left open.

Verification record (2026-11-28, loud-stone, token-gaps `1253bf6`, honest-remains Lane 4 — hands-on, 0 Sol calls; tip `ceade79` is docs-only past it): web gates as verified first-hand by the lane before pushing: typecheck 0, eslint clean, build exit 0, vitest 129 files / 3,429 passed + 5 skipped / 0 failed, total JS 4,509,662 bytes (budget 6,000,000, passing by 1,490,338); live site root 200 serving `index-Brm7r34g.js` (gh-pages `c0cf697`). The root smoke + register-links suites were not re-run at this tip — the 440-check figure above (at `734cfef`) is the last fresh full run of those suites.

Verification record (2026-11-29, loud-stone, Node v22.23.4, token-gaps `bcf180e`, docs-currency Lane B — hands-on, 0 Sol calls): root `npm test` re-run first-hand, exit 0 — smoke suite 412 ok / 0 not-ok, register-links 28 PASS (440 checks, 0 fail); web gates re-run first-hand: typecheck 0, eslint clean, build exit 0, vitest 130 files / 3,479 passed + 5 skipped / 0 failed (96.14 s), total JS 4,536,948 bytes (budget 6,000,000, passing by 1,463,052), largest chunk (boundary) 2,906,616 bytes, entry `index-G8M1DjxZ.js` at that tip (the live site serves the latest published build of this branch). This supersedes the 440-check provenance in the `1253bf6` record above — the root suites are now freshly re-run at `bcf180e`.

Verification record (2026-11-29, loud-stone, Node v22.23.4, token-gaps `75429bb9`, bug-hunt fix-phase Lane D (docs) — hands-on, 0 Sol calls): root `npm test` re-run first-hand, exit 0 — smoke suite 412 ok / 0 not-ok, register-links 28 PASS (440 checks, 0 fail); web gates re-run first-hand: typecheck 0, eslint clean, build exit 0, vitest 130 files / 3,591 passed + 5 skipped / 0 failed (98.43 s), total JS 4,578,155 bytes (budget 6,000,000, passing by 1,421,845), largest chunk (boundary) 2,906,616 bytes, entry `index-Ba_-F3Kb.js` at that tip (the live site serves this build, gh-pages `4282736b`); `python tools/check-links.py` OK (185 files); `node scripts/check-live-claim.mjs` OK. This supersedes the `bcf180e` record above.

Verification record (2026-11-30, internal VM, Node v22.23.4, token-gaps `2675504a`, docs-currency audit — hands-on, 0 Sol calls): root `npm test` re-run first-hand, exit 0, smoke suite 412 ok / 0 not-ok, register-links 28 PASS (440 checks, 0 fail); web gates from DECISIONS.md §74 (internal VM, Node v22.23.4): typecheck 0, eslint clean, build exit 0, vitest 137 files / 3,728 passed + 5 skipped / 32 failed, the 32 failures are sandbox timeout artifacts, proven environment artifacts by reference comparison against pristine `9ff381eb` (no AssertionErrors; no gate weakened), total JS 4,687,695 bytes (budget 6,000,000, passing by 1,312,305), entry `index-BgG48cFs.js` at that tip (the live site serves the latest published build of this branch, gh-pages `1ca03abf`). This supersedes the `75429bb9` record above.

Verification record (2026-12-01, main `41091d58`, docs-refresh Lane D — gates parent-verified first-hand, not a fresh run in this lane: the fresh worktree has no `node_modules`): root `npm test` 448/448 (correction 2026-12-02, fix-audit-2 Lane A: 448 was the `23ed9952` figure; at `41091d58` the root suite was 449); web typecheck 0, eslint 0, build 0; web vitest 149 files, 3,960 passed + 5 skipped, 0 failed; total JS 4,752,338 bytes (budget 6,000,000); live site root 200 serving `index-BS8f8g4v.js`; `python tools/check-links.py` OK (212 files) (correction 2026-12-02: the true count at this tip was 255 — 256 tracked `*.md` minus the single `docs/README-FULL.md` exclusion; 212 was never right); secret-scan OK; `npm audit` 0/0 (does not reproduce against the live advisory DB today — the `41091d58` lockfile audits 4 high, re-checked 2026-12-02; see `docs/CAPABILITY-MAP.md`); Gradle 295/295 ×2. This supersedes the `2675504a` record above.

Verification record (2026-12-06, main `e3b89f10`, Deep Audit 2 — hands-on, 0 Sol calls): tsc 0, eslint 0, vitest 185 files / 4,778 passed + 5 skipped / 0 failed, build 0 (total JS 5,049,194 bytes, budget 6,000,000, passing by 950,806; gate build entry `index-DueOzV9_.js`; live republish build entry `index-C4hFKQHl.js`, gh-pages `3c60b1af`, main `e3b89f10`, republished 2026-12-06); secret-scan OK; check-links OK (263 files); llms --check OK; validate-registry OK (10 files, 149 entries); check-wallet-cycles OK (181 files, 950 edges, 0 cycles); timeline `--check` exits 0; drift OK. Root suite and Gradle not re-run in this programme (carried from `1f8bcb64`). This supersedes the `1f8bcb64` record below.

Verification record (2026-12-05, main `1f8bcb64`, docs-refresh-3 — hands-on, 0 Sol calls): tsc 0, eslint 0, vitest 184 files / 4,722 passed + 5 skipped / 0 failed (103.51 s), build 0 (total JS 5,021,850 bytes local merge-tip build, budget 6,000,000, passing by 978,150; live republish build 5,022,560 bytes, entry `index-CePS6jUg.js`, gh-pages `b3956e10`, main `1f8bcb64`, republished 2026-12-05); secret-scan OK; root 429 ok + 28 PASS register-links (457 checks), re-run first-hand; check-links OK (259 files); check-wallet-cycles OK (178 files, 943 edges, 0 cycles); timeline `--check` exits 0; Gradle 381/381 ×2 carried from `a3a9a246` (Android tree unchanged since `a3a9a246`, verified via git log). This supersedes the `cafe6cf0` record below.

Verification record (2026-12-04, main `cafe6cf0`, BSC/Base finish — gates at the merge tip `98c49ee1`, finish coordinator first-hand, 0 Sol calls): tsc 0, eslint 0, vitest 180 files / 4,678 passed + 5 skipped / 0 failed, build 0 (total JS 5,023,538 bytes, budget 6,000,000, passing by 976,462), entry `index-DzbtQvUh.js` at the merge tip; republish build `index-CUfsEb2B.js` 5,024,248 bytes (the live site serves `index-CUfsEb2B.js`, gh-pages `d83dc134`, main `cafe6cf0`, republished 2026-12-04); secret-scan OK; CI final run 47354141484 at `98c49ee1` — all 10 jobs match-or-better vs baseline 47304297871. Root 429 ok + 28 PASS register-links (457 checks), Gradle 381/381 ×2, check-links, check-wallet-cycles and timeline `--check` were not re-run at `cafe6cf0` (carried from `a3a9a246`). This supersedes the `a3a9a246` record below.

Verification record (2026-12-04, main `a3a9a246`, docs-refresh-2 follow-ups — hands-on, 0 Sol calls): root `npm test` re-run first-hand, exit 0 — smoke suite 429 ok / 0 not-ok, register-links 28 PASS (457 checks, 0 fail); web gates re-run first-hand: typecheck 0, eslint 0, vitest 178 files / 4,613 passed + 5 skipped / 0 failed (88.60 s), total JS 4,997,569 bytes (budget 6,000,000, passing by 1,002,431), largest chunk (boundary) 2,906,626 bytes, entry `index-C9wBy08H.js` 410,877 B at this tip (the live site serves `index-C9wBy08H.js`, gh-pages `e6c59778`, main `a3a9a246`, republished 2026-12-04); build 0 is the follow-ups lane gate (the dist on disk is that build — total JS re-measured first-hand here); `python tools/check-links.py` OK (259 files); secret-scan OK; check-wallet-cycles OK (173 files, 914 edges, 0 cycles); timeline `--check` exits 0; Gradle 381/381 ×2 (354 app + 27 core, follow-ups lane gates — not re-run in this lane); `npm audit` web 3 high (one `ws` advisory, GHSA-37g9-w4hg-h9qr, via 3 paths — was 4 paths at the merged tip), root 0. This supersedes the `9a8c5477` record below.
Verification record (2026-12-03, merged fix-audit-3 tip `9a8c5477`, final re-pin pass — hands-on, 0 Sol calls): root `npm test` re-run first-hand, exit 0, smoke suite 429 ok / 0 not-ok, register-links 28 PASS (457 checks, 0 fail); web gates re-run first-hand: typecheck 0, eslint 3 errors (new at the merged tip, `decodeTrc20TransferData` unused in `send.ts:78`, `_chainId`/`_from` unused in `velora-quotes.test.ts:242,246`; reported, not fixed), build exit 0, vitest 171 files / 4,393 passed + 5 skipped / 0 failed (90.43 s), total JS 4,908,031 bytes (budget 6,000,000, passing by 1,091,969), largest chunk (boundary) 2,906,626 bytes, entry `index-DIBfX5lv.js` 408,601 B at that tip (the live site serves `index-BNPSPtru.js`, gh-pages `ba312f8f`, main `4f9b33d9`, until the fix-audit-3 merge is republished); `python tools/check-links.py` 4 broken links (new at the merged tip — `ARCHITECTURE.md:88` scripts/setup.mjs + run-test-suites.mjs, the implementation plan record docs/DEVNET-ISSUES.md, docs/SECURITY-FINDINGS.md:136 apps/web/src/app/theme-toggle.tsx; reported, not fixed); secret-scan 10 flagged locations (new at the merged tip — test vectors / false positives, reported); Gradle 381/381 ×2 (354 app + 27 core, 0 failures); timeline `--check` exits 0 at the final tip (data regenerated after the re-pin commit). This supersedes the `fix-audit-3-b` record below.

Verification record (2026-12-04, main `d436dfe3`, fix-remainders R1-pins lane — hands-on, 0 Sol calls): fix-remainders merged (R2 `44729dbd` + timeline regen); gates from CI run 47204035334 attempt 2 on `44729dbd` (code-identical to `d436dfe3` except timeline data): typecheck 0, eslint 0, vitest 172 files / 4,463 passed + 5 skipped / 0 failed, total JS 4,928,590 bytes (budget 6,000,000, passing by 1,071,410), largest chunk (boundary) 2,906,626 bytes, entry `index-CIFdVPkO.js` 410,523 B, live site serves main `d436dfe3` (gh-pages `5e2b8499`); `python tools/check-links.py` OK (259 files); secret-scan OK; Gradle 381/381 ×2 (354 app + 27 core, 0 failures); root suite 429 ok + 28 PASS register-links (457 checks, carried, not re-executed at `d436dfe3`); check-wallet-cycles established by owner waiver (no run at `d436dfe3` — the standalone check could not run and CI cannot evidence cycles); `npm audit` web 4 high (one `ws` advisory, GHSA-37g9-w4hg-h9qr, via 4 paths), root 0. This supersedes the 2026-12-03 record above.

Verification record (2026-12-02, fix-audit-3-b tip, fix-audit-3 Lane B — hands-on, 0 Sol calls): root `npm test` re-run first-hand, exit 0 — smoke suite 427 ok / 0 not-ok, register-links 28 PASS (455 checks, 0 fail); web gates re-run first-hand: typecheck 0, eslint clean, build exit 0, vitest 164 files / 4,182 passed + 5 skipped / 0 failed (85.49 s), total JS 4,871,797 bytes (budget 6,000,000, passing by 1,128,203), largest chunk (boundary) 2,906,418 bytes, entry `index-M2AvLWiE.js` at that tip (the entry was `index-Ch3DDkhk.js` at `f4abd00c` — same total and sizes; the hash moved when the timeline data was regenerated at `d4ca7a97`; the live site serves `index-BNPSPtru.js`, gh-pages `ba312f8f`, main `4f9b33d9`, until the fix-audit-3 merge is republished); `python tools/check-links.py` OK (256 files); secret-scan OK; Gradle 335/335 ×2 (317 app + 18 core, 0 failures); timeline `--check` exits 0 at the `d4ca7a97` regen tip and 1 at this tip, stale by this final docs commit only — the same standing state as main `0a1963f2`, where `--check` also exits 1. This supersedes the `0a1963f2` record above.

Verification record (2026-12-02, main `0a1963f2`, fix-audit-2 Lane A — hands-on, 0 Sol calls): root `npm test` re-run first-hand, exit 0 — smoke suite 427 ok / 0 not-ok, register-links 28 PASS (455 checks, 0 fail); web gates re-run first-hand: typecheck 0, eslint clean, build exit 0, vitest 163 files / 4,141 passed + 5 skipped / 0 failed (101.81 s), total JS 4,863,330 bytes (budget 6,000,000, passing by 1,136,670), largest chunk (boundary) 2,906,418 bytes, entry `index-4DSoDyeg.js` at that tip (the live site serves this build, gh-pages `4fd2a9ed`); `python tools/check-links.py` OK (255 files); secret-scan OK; `npm audit` web 4 high (one `ws` advisory, GHSA-37g9-w4hg-h9qr, via 4 paths), root 0; Gradle 318/318 ×2 (303 app + 15 core); registry `--check` pass (regenerated stamp-only in this lane, `2b8b1bf3`). Quality-gates `--skip-android` FAILED (2 gates: `root-suite` — the `android-registry` `--check` leg, fixed by the regen, 18/18 on re-run; `web-tests` — 1 flake in `lane-a-derivation.test.ts`, 13/13 on direct re-run); `phase9-tests` PASS (stale-data 7/7), `secret-scan` PASS. This supersedes the `41091d58` record above.

## Required test matrix (audit B81, 2026-12-26)

Each required slice, where its evidence lives, and what is still
open. A slice is only as strong as the test named; existence of a
file is not a pass — CI is the pass evidence.

| Slice | Evidence in tree | State |
| --- | --- | --- |
| Signing KATs | `apps/web/src/wallet/signing-kat.test.ts` — pinned secp256k1 (ETH, viem-recovered) and Ed25519 (TON) signature bytes for the published fixture phrase | Landed 2026-12-26 |
| Address vectors | `lane-c-vectors.test.ts` (95 chains, indices 0/1/2/5), `bip39-vectors.test.ts`, `test/differential_test.py` (bip_utils oracle) | Present |
| Vault tamper / downgrade | Vault test files beside `apps/web/src/wallet/vault*.ts` | Present; owned by the vault lane |
| Entropy fail-closed | `signing-kat.test.ts` entropy block + constant-bytes refusal in `core.ts` `createWallet` | Landed 2026-12-26 |
| Canary secrets | `tests/build-wallet-canary.test.mjs`, `scripts/secret-scan.mjs` in CI | Present |
| Dependency canary | `scripts/check-pinned-dependencies.js`, `scripts/check-lockfiles.mjs`, npm audit steps in CI (web, root, captcha) | Present; captcha/root audit added 2026-12-26 |
| Lying RPC provider | `apps/web/src/wallet/rpc-quorum.test.ts` (2-of-3 quorum, disagreement fails closed) | Landed 2026-12-26 |
| Wycheproof / fuzz / property | `apps/web/src/wallet/signing-wycheproof.test.ts` — Wycheproof-style invalid secp256k1/Ed25519 cases (malleation, out-of-range, small-order, bit flips) + seeded property loops (200+200 sign/verify, BIP-39 mutation) with expected-count assertions | Landed 2026-12-26 wave 2; coverage-guided fuzzing remains a toolchain choice |
| Android MASTG / MobSF | MobSF pinned in `docs/SECURITY-AUDIT-TOOLCHAIN.md`; not run in CI | Open |

The CI workflow is `.github/workflows/ci.yml`.
