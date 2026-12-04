# Security release gates

Every release of the Bawa AI Wallet Builder must pass the release gates below at the candidate commit. Real-value use has additional blockers; passing release checks does not authorise funding or mainnet activation.

This page is policy, not a test-run report. A gate that did not run is **NOT-RUN**, never a pass. Any **FAIL** or **NOT-RUN** blocks release, even if a wrapper command exits successfully.

## Release gates

Run commands from the repository root. Record the commit SHA, date, exact commands, exit statuses and individual gate results. Keep evidence free of secrets.

The first seven rows share the canonical runner, `scripts/quality-gates.mjs`. Run it once and require every listed sub-gate to pass; its overall status must not conceal skipped checks.

| Gate | Exact command | Required evidence |
| --- | --- | --- |
| Registry validation + tests | `node scripts/quality-gates.mjs` | Registry validation and registry tests both pass. |
| Negative-input tests | `node scripts/quality-gates.mjs` | Invalid and unsupported inputs are rejected as expected; no skipped cases counted as passes. |
| Engine suite | `node scripts/quality-gates.mjs` | The complete engine suite passes against the pinned engine. |
| Web typecheck/tests/build | `node scripts/quality-gates.mjs` | Typecheck, tests and production build all pass separately. |
| Android unit tests | `node scripts/quality-gates.mjs` | Android unit tests actually execute and pass. Missing tooling is NOT-RUN, not an exemption. |
| Secret scan | `node scripts/quality-gates.mjs` | Scan completes with no unresolved findings. Do not copy secret-bearing matches into reports. |
| Lockfile pins | `node scripts/quality-gates.mjs` | Lockfile and pin checks pass, with no unreviewed pin changes or lockfile drift. |
| Clean-checkout tests — 2 requests | `node --test tests/clean-checkout.test.mjs` | Both requests execute successfully from clean checkouts, without relying on untracked files or previous generated output. |
| Detector — profiles + starters | `node --test tests/clean-checkout.test.mjs` | For both request runs, retain detector evidence showing both `profiles` and `starters` as `ok`. Missing detector evidence is NOT-RUN. |

The last two rows use the clean-checkout workflow as the end-to-end route. The one-prompt workflow is `scripts/build-wallet.mjs`; testing a helper alone is not a substitute. Retain separate results for both requests and their detector checks. A test exit code alone does not establish that those checks ran.

### Pinned baseline

- Engine: **`@trustwallet/wallet-core` 4.9.3**, the repository pin (upgraded 2026-11-13, R08 qualification + E02 application; the former pin 4.9.1 is superseded). **Do not substitute 4.9.2** or imply coverage beyond the qualified version.
- Web starter: derives **in-browser from extended public keys only**. This is not a signing capability.
- Android starter: on-device derivation is bound via the source-built Trust Wallet Core 4.8.4 AAR (Step 4, commit `f9f312b`, 2026-11-28 — `apps/android/core/libs/wallet-core-4.8.4.aar`, `ENGINE_BINDING_AVAILABLE` is `true`; see `apps/android/TWC-AAR.md`), but on-device derivation execution is now verified (Phase 1C fixture gate PASSED on-device); passing its unit tests does not demonstrate on-device derivation. (Correction 2026-12-01, Phase 4 Lane 4E.)

| Chain | Derivation policy |
| --- | --- |
| BTC | `m/84'/0'/0'/0/i` |
| ETH | `m/44'/60'/0'/0/i` |
| TRX | `m/44'/195'/0'/0/i` |
| TON | `m/44'/607'/0'` — generation-only |

Changes to the engine pin or derivation policy require an explicit decision and fresh evidence, not an incidental dependency refresh.

**Closed documentation action:** the Doc 4 §5 step-4 SHA no longer names H5 (zero hits in docs/04-wallet-generation/README.md) — resolved, not open. (Correction 2026-12-01, Phase 4 Lane 4E.)

## Secret handling

The following must never appear in repository files or history, logs, reports or commits:

- Mnemonics and seeds.
- Private keys and private extended keys.
- Vault keys and data keys.
- `.env` files and seed bundles.

Do not put secret-bearing dumps, screenshots, exception objects or generated artefacts into release evidence. A scanner passing is not proof that every possible secret is absent.

**Boundary rule:** adapters never receive secrets. UI, logs and telemetry never carry secrets. Keep this boundary intact on success, validation failure, exceptions and debug paths.

**R-01 — point validation:** a checksum-correct key with an invalid `secp256k1` point must be rejected **before derivation**. This includes imported extended public keys. Valid encoding, length, prefix or checksum is not point validation; retain a negative regression test for the invalid-point case.

## Transaction gates

Broadcast is **implemented for EVM only** in the example web wallet (`apps/web/src/wallet/send.ts`: native + token signers, offline signing, EVM broadcast; first live mainnet send succeeded 2026-11-29 — OP Mainnet, tx 0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05, block 160,185,250, receipt status 1). On other chains broadcast stays disabled and has never been exercised. Transaction construction and offline signing exist in the web starter only; they have been exercised in tests and in the browser (SOL native + SPL signing verified in the browser; BTC exact-spend signing re-probed with the real WASM core), and on OP mainnet with real funds (the 2026-11-29 send). The procedure below is a requirement for a complete send path, not a description of today's starters.

The required procedure is:

1. **Freeze the intent.** Fix the chain, network, account, asset, destination, amount and units, fee limits, and applicable inputs, nonce or seqno. Assign an identifier to the frozen intent.
2. **Present human-readable details.** Show the complete proposed action, including fees, contract calls or additional messages where applicable. Require deliberate human review; never display secrets.
3. **Validate the payload against the intent.** Check the complete payload, not merely its displayed summary. Reject omissions, substitutions and extra actions. Sign only after validation and explicit human approval; verify that the signed result still represents the approved intent.
4. **Broadcast the exact signed payload.** Do not rebuild, replace or mutate it after signing. Any change requires a new intent, validation and approval. Track the resulting transaction against the applicable confirmation and outcome policy.

### Confirmation policy

These are policy constraints, not evidence of an implemented or tested send path.

| Chain | Required policy |
| --- | --- |
| BTC | 6 confirmations. |
| ETH | `finalised`, plus `"12"` **only as an unsourced extra minimum**. `"12"` is not a sourced finality guarantee and cannot replace finalisation. |
| TRX | 19 of 27 super representatives. |
| TON | 1 masterchain seqno **plus an outgoing-message outcome check**. |

Address derivation, watch-only checks and receive-only rehearsals do not establish send/sign/broadcast coverage.

## Real-value blockers

Every item below remains **OPEN** except where marked CLOSED. Release checks, review notes and proposed rehearsal amounts are not authorisation to use real funds.

### CLOSED (review gate only) — Independent external review (M-31/M-15)

CLOSED 2026-11-13 (commit `18ce692`): the owner accepted Sol's (`gpt-6.1-sol`, API 2) fresh-context re-audit (R02) as the closure evidence for M-31/M-15, in place of the separate-context Astra audit originally named. This closure covers the review gate only; it does not authorise funding, rehearsal, or any real-funds use. The re-audit was a second-pass review, not a fully independent audit — never present it as independent. The Opus independent audit was dropped by owner decision 2026-11-10 ~14:28 IST (the Opus audit lane had already ended BLOCKED: 8 consecutive HTTP 503 "no available channel under current group probation").

### CLOSED — M-35 rehearsal authorisation (funding declined)

**Funding DECLINED by the owner (2026-11-13; re-checked 2026-11-28).** The four rehearsal addresses in `docs/mainnet/M35-REHEARSAL-PROCEDURE.md` §2 are retired and must never be funded; the isolated test credentials were destroyed. The proposed amounts below are retained as the reviewed-draft record only — they are **not** an instruction to transfer funds, and M-35 stays closed unless the owner separately re-authorises it. Rehearsal execution needs **separate explicit approval**. The proposed amounts are **for review only**, all **receive-only**:

| Chain | Proposed amount |
| --- | --- |
| BTC | 0.0002 BTC |
| ETH | 0.001 ETH |
| TRX | 1 TRX |
| TON | 0.05 TON |

**Unblocks when:** explicit authorisation for the reviewed rehearsal plan, scope, operator and amounts is recorded before execution. Record execution results separately afterwards. This list is not an instruction to transfer funds, and rehearsal approval is not mainnet activation or send-path approval.

### OPEN — M-39 GUI watch-only test

The next step is a **GUI watch-only test on a desktop machine**, or the **`@ton/ton` expert-assisted route**.

**Unblocks when:** the chosen route is completed and its expected versus observed results are reviewed and recorded without secrets. Do not substitute Android unit-test success for this check. (Correction 2026-12-01, Phase 4 Lane 4E: Android deriving on-device is now an established fact — Phase 1C fixture gate PASSED, AAR 4.8.4, ENGINE_BINDING_AVAILABLE true — so the blanket 'imply that Android derives on-device' wording is outdated; the prohibition on substituting unit-test success for the GUI watch-only test still stands. The M-39 GUI watch-only test itself remains OPEN.)

### OPEN — Mainnet activation

Mainnet activation requires a **separate explicit approval**, plus all applicable release and real-value gates.

**Unblocks when:** those gates are satisfied for the named commit, network and scope, and activation approval is recorded. Any sending scope additionally requires the transaction procedure to be implemented, reviewed and exercised; offline signing exists in the web starter; EVM broadcast is implemented (first live mainnet send 2026-11-29, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250); non-EVM broadcast does not exist. (Correction 2026-12-01, Phase 4 Lane 4E.) A release tag or M-35 approval cannot authorise it by implication.

### CLOSED — `SECURITY.md` disclosure procedure

`docs/SECURITY.md` now documents a vulnerability-disclosure procedure, with private reporting through GitHub's private vulnerability reporting for this repository (verified 2026-11-28, token-gaps `ceade79`). No private email contact is published. Do not post exploit details publicly.

### CLOSED — D06 F8 environment-name collision

The `NOVA_*` collision required a rename to **`BAWA_*` with guarded migration** — done: `apps/web/src` has 0 `NOVA_` refs and 11 `BAWA_` refs; `tools/hdwallet-gen` uses `BAWA_ENV_FILE`/`BAWA_SECRETS_DIR`/`BAWA_BACKUP_DIR` as canonical names with the `NOVA_` names as deprecated aliases that warn and refuse on conflict (`generate.js:134,149,154,159,172`; `compare.js:3,16,23,27,29`). (Correction 2026-12-01, Phase 4 Lane 4E.)

**Unblocks when:** consumers, configuration, documentation and tests use the new namespace, and the migration is implemented and tested. Guard legacy-variable use explicitly, reject conflicting or ambiguous old/new values, and prevent silent reuse of another application's `NOVA_*` settings. Migration diagnostics must not print secret values.

## What this repo is not

This repo is not a hosted wallet, a custody service or an exchange. It is not production-ready or audited.

Neither starter is claimed safe for real funds. A green gate report, an Astra second-pass review or successful public-key derivation does not change that.
