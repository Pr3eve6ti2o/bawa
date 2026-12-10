# Security release gates

## What this document is, and what you will be able to do after reading it

This document states the security release gates for the Bawa AI
Wallet Builder: the checks every release must pass at the candidate
commit, the transaction procedure a complete send path must follow,
the confirmation policy per chain, and the real-value blockers that
stay open until separately authorised. After reading it you will be
able to run the gates, explain what each gate requires as evidence,
state what passing the gates does and does not authorise, and list
which real-value blockers are open and what unblocks each one.

Every release of the Bawa AI Wallet Builder must pass the release gates below at the candidate commit. Real-value use has additional blockers; passing release checks does not authorise funding or mainnet activation. That last sentence is the most important one in this document: the release gates are about the quality of a release, and real-value use is a separate decision with separate gates. A release that passes every gate is still not authorised to touch real funds.

This page is policy, not a test-run report. A gate that did not run is **NOT-RUN**, never a pass. Any **FAIL** or **NOT-RUN** blocks release, even if a wrapper command exits successfully. The NOT-RUN rule exists because a gate that did not run cannot have passed, and a wrapper that exits 0 while skipping a check is the most dangerous kind of green: it looks like a pass and it is not one. (The secret-scan correction in `docs/SECURITY.md` is the worked example: a scanner with no CLI entry point exited 0 having scanned nothing.)

## Release gates

Run commands from the repository root. Record the commit SHA, date, exact commands, exit statuses and individual gate results. Keep evidence free of secrets. The recording requirement is part of the gate, not paperwork on top of it: a gate result that cannot be tied to a commit, a date, and an exact command is not evidence, because it cannot be reproduced or checked.

The first seven rows share the canonical runner, `scripts/quality-gates.mjs`. Run it once and require every listed sub-gate to pass; its overall status must not conceal skipped checks. If the runner reports an overall pass while a sub-gate was skipped, the overall status is wrong — check the sub-gates individually, not just the headline.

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

The last two rows use the clean-checkout workflow as the end-to-end route. The one-prompt workflow is `scripts/build-wallet.mjs`; testing a helper alone is not a substitute. Retain separate results for both requests and their detector checks. A test exit code alone does not establish that those checks ran. The clean-checkout test exists to prove the workflow works from nothing — a fresh checkout, no untracked files, no previously generated output. A test that passes only because a previous run left files behind proves nothing about a fresh user, which is why the evidence must show both requests and both detector checks, separately.

### Pinned baseline

- Engine: **`@trustwallet/wallet-core` 4.9.3**, the repository pin (upgraded 2026-11-13, R08 qualification + E02 application; the former pin 4.9.1 is superseded). **Do not substitute 4.9.2** or imply coverage beyond the qualified version. The 4.9.2 warning is specific: 4.9.2 is the guides' reference engine, not the pin, and a release built against it has not been qualified — so it must not be presented as if it had been.
- Web starter: derives **in-browser from extended public keys only**. This is not a signing capability. Deriving an address from an xpub is a read-only operation; it says nothing about whether the starter can sign, and it must not be presented as signing coverage.
- Android starter: on-device derivation is bound via the source-built Trust Wallet Core 4.8.4 AAR (Step 4, commit `f9f312b`, 2026-11-28 — `apps/android/core/libs/wallet-core-4.8.4.aar`, `ENGINE_BINDING_AVAILABLE` is `true`; see `apps/android/TWC-AAR.md`), but on-device derivation execution is now verified (Phase 1C fixture gate PASSED on-device); passing its unit tests does not demonstrate on-device derivation. (Correction 2026-12-01, Phase 4 Lane 4E.) The distinction is between *bound* and *executed*: the AAR is linked and the binding flag is true, which is a build-time fact; the Phase 1C fixture gate passing on-device is the runtime fact that derivation actually executes there. Unit tests passing on a host machine demonstrate neither.

| Chain | Derivation policy |
| --- | --- |
| BTC | `m/84'/0'/0'/0/i` |
| ETH | `m/44'/60'/0'/0/i` |
| TRX | `m/44'/195'/0'/0/i` |
| TON | `m/44'/607'/0'` — generation-only |

Changes to the engine pin or derivation policy require an explicit decision and fresh evidence, not an incidental dependency refresh. A derivation path is a recovery-critical choice: changing it changes the addresses a seed recovers, so it is never changed as a side effect of a dependency bump.

**Closed documentation action:** the Doc 4 §5 step-4 SHA no longer names H5 (zero hits in docs/04-wallet-generation/README.md) — resolved, not open. (Correction 2026-12-01, Phase 4 Lane 4E.)

## Secret handling

The following must never appear in repository files or history, logs, reports or commits:

- Mnemonics and seeds.
- Private keys and private extended keys.
- Vault keys and data keys.
- `.env` files and seed bundles.

Do not put secret-bearing dumps, screenshots, exception objects or generated artefacts into release evidence. A scanner passing is not proof that every possible secret is absent. The list covers the evidence as well as the code: a screenshot of a wallet screen that shows a mnemonic, or an exception object that embeds a key, is a secret in the evidence, and it must be redacted or removed before the evidence is filed. The scanner is a tripwire, not a proof — it catches patterns it knows, and a secret in a form it does not recognise is still a secret.

**Boundary rule:** adapters never receive secrets. UI, logs and telemetry never carry secrets. Keep this boundary intact on success, validation failure, exceptions and debug paths. The boundary is tested hardest on the failure paths: a success path that never touches a secret is straightforward, but an exception handler that dumps its context, or a debug log that prints its inputs, is where secrets leak. The rule applies to all four paths, not just the happy one.

**R-01 — point validation:** a checksum-correct key with an invalid `secp256k1` point must be rejected **before derivation**. This includes imported extended public keys. Valid encoding, length, prefix or checksum is not point validation; retain a negative regression test for the invalid-point case. A *secp256k1 point* is a pair of coordinates on the elliptic curve Bitcoin and Ethereum use; a key can be correctly encoded, correctly checksummed, and still name a point that is not on the curve at all. Deriving from such a key produces garbage addresses silently, so the rejection must happen before derivation, and the negative test (a key that must be rejected) must be retained as a regression test, not deleted once it passes.

## Transaction gates

Broadcast is **implemented for EVM only** in the example web wallet (`apps/web/src/wallet/send.ts`: native + token signers, offline signing, EVM broadcast; first live mainnet send succeeded 2026-11-29 — OP Mainnet, tx 0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05, block 160,185,250, receipt status 1). On other chains broadcast stays disabled and has never been exercised. Transaction construction and offline signing exist in the web starter only; they have been exercised in tests and in the browser (SOL native + SPL signing verified in the browser; BTC exact-spend signing re-probed with the real WASM core), and on OP mainnet with real funds (the 2026-11-29 send). The procedure below is a requirement for a complete send path, not a description of today's starters. Read it as the bar a send path must meet, not as a claim that every starter meets it: only the EVM path in the web wallet does, and the other chains do not have a broadcast path at all.

The required procedure is:

1. **Freeze the intent.** Fix the chain, network, account, asset, destination, amount and units, fee limits, and applicable inputs, nonce or seqno. Assign an identifier to the frozen intent. *Freezing* means writing the intent down in a form that cannot change afterwards: if any field changes, it is a new intent, not the same one with an edit.
2. **Present human-readable details.** Show the complete proposed action, including fees, contract calls or additional messages where applicable. Require deliberate human review; never display secrets. The review screen is the user's last chance to catch a mistake, so it must show the complete action — not a summary that omits the parts that matter (the fee, the contract call, the extra message).
3. **Validate the payload against the intent.** Check the complete payload, not merely its displayed summary. Reject omissions, substitutions and extra actions. Sign only after validation and explicit human approval; verify that the signed result still represents the approved intent. The validation is against the *payload*, not the *display*: a display that says "send 0.001 ETH" while the payload sends 1 ETH is a substitution, and checking the display would miss it.
4. **Broadcast the exact signed payload.** Do not rebuild, replace or mutate it after signing. Any change requires a new intent, validation and approval. Track the resulting transaction against the applicable confirmation and outcome policy. The signed payload is the thing that was approved; rebuilding it after signing, even to "fix" something, produces a different transaction that was never approved.

### Confirmation policy

These are policy constraints, not evidence of an implemented or tested send path. The table states how many confirmations (or what finality condition) the project requires before a payment is treated as settled. It does not claim the code enforces them.

| Chain | Required policy |
| --- | --- |
| BTC | 6 confirmations. |
| ETH | `finalised`, plus `"12"` **only as an unsourced extra minimum**. `"12"` is not a sourced finality guarantee and cannot replace finalisation. |
| TRX | 19 of 27 super representatives. |
| TON | 1 masterchain seqno **plus an outgoing-message outcome check**. |

Address derivation, watch-only checks and receive-only rehearsals do not establish send/sign/broadcast coverage. Deriving an address proves derivation; watching an address proves watching; rehearsing a receive proves receiving. None of them proves the wallet can send, sign, or broadcast — and a gate report that cites them as send coverage is wrong.

## Real-value blockers

Every item below remains **OPEN** except where marked CLOSED. Release checks, review notes and proposed rehearsal amounts are not authorisation to use real funds. The blockers are the gates between "the code is good" and "real money may move". Each one names what unblocks it, and none of them is unblocked by a release passing its gates.

### CLOSED (review gate only) — Independent external review (M-31/M-15)

CLOSED 2026-11-13 (commit `18ce692`): the owner accepted Sol's (`gpt-6.1-sol`, API 2) fresh-context re-audit (R02) as the closure evidence for M-31/M-15, in place of the separate-context Astra audit originally named. This closure covers the review gate only; it does not authorise funding, rehearsal, or any real-funds use. The re-audit was a second-pass review, not a fully independent audit — never present it as independent. The Opus independent audit was dropped by owner decision 2026-11-10 ~14:28 IST (the Opus audit lane had already ended BLOCKED: 8 consecutive HTTP 503 "no available channel under current group probation"). The closure is carefully scoped: it closes the *review gate*, and nothing else. Funding, rehearsal, and real-funds use each need their own authorisation, and this closure grants none of them.

### CLOSED — M-35 rehearsal authorisation (funding declined)

**Funding DECLINED by the owner (2026-11-13; re-checked 2026-11-28).** The four rehearsal addresses in `docs/mainnet/M35-REHEARSAL-PROCEDURE.md` §2 are retired and must never be funded; the isolated test credentials were destroyed. The proposed amounts below are retained as the reviewed-draft record only — they are **not** an instruction to transfer funds, and M-35 stays closed unless the owner separately re-authorises it. Rehearsal execution needs **separate explicit approval**. The proposed amounts are **for review only**, all **receive-only**:

| Chain | Proposed amount |
| --- | --- |
| BTC | 0.0002 BTC |
| ETH | 0.001 ETH |
| TRX | 1 TRX |
| TON | 0.05 TON |

**Unblocks when:** explicit authorisation for the reviewed rehearsal plan, scope, operator and amounts is recorded before execution. Record execution results separately afterwards. This list is not an instruction to transfer funds, and rehearsal approval is not mainnet activation or send-path approval. The amounts are retained because the plan was reviewed with those amounts, and a future authorisation needs to name them — but retaining them is not authorising them, and the retired addresses must never be funded under any reading of this section.

### OPEN — M-39 GUI watch-only test

The next step is a **GUI watch-only test on a desktop machine**, or the **`@ton/ton` expert-assisted route**.

**Unblocks when:** the chosen route is completed and its expected versus observed results are reviewed and recorded without secrets. Do not substitute Android unit-test success for this check. (Correction 2026-12-01, Phase 4 Lane 4E: Android deriving on-device is now an established fact, Phase 1C fixture gate PASSED, AAR 4.8.4, ENGINE_BINDING_AVAILABLE true, so the blanket 'imply that Android derives on-device' wording is outdated; the prohibition on substituting unit-test success for the GUI watch-only test still stands. The M-39 GUI watch-only test itself remains OPEN.) The correction narrows the claim without weakening the gate: Android on-device derivation is now real, so the old wording that implied it was not is outdated — but a unit test passing on a host machine is still not a GUI watch-only test on a desktop, and it still does not unblock M-39.

### OPEN — Mainnet activation

Mainnet activation requires a **separate explicit approval**, plus all applicable release and real-value gates.

**Unblocks when:** those gates are satisfied for the named commit, network and scope, and activation approval is recorded. Any sending scope additionally requires the transaction procedure to be implemented, reviewed and exercised; offline signing exists in the web starter; EVM broadcast is implemented (first live mainnet send 2026-11-29, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250); non-EVM broadcast does not exist. (Correction 2026-12-01, Phase 4 Lane 4E.) A release tag or M-35 approval cannot authorise it by implication. The last sentence closes a loophole that is often fallen into: a release tag says "this code is releasable", and an M-35 approval says "this rehearsal may run" — neither says "mainnet is activated", and neither can be read as saying so.

### Closed — `SECURITY.md` disclosure procedure

`docs/SECURITY.md` now documents a vulnerability-disclosure procedure, with private reporting through GitHub's private vulnerability reporting for this repository (verified 2026-11-28, token-gaps `ceade79`). No private email contact is published. Do not post exploit details publicly.

### CLOSED — D06 F8 environment-name collision

The `NOVA_*` collision required a rename to **`BAWA_*` with guarded migration** — done: `apps/web/src` has 0 `NOVA_` refs and 11 `BAWA_` refs; `tools/hdwallet-gen` uses `BAWA_ENV_FILE`/`BAWA_SECRETS_DIR`/`BAWA_BACKUP_DIR` as canonical names with the `NOVA_` names as deprecated aliases that warn and refuse on conflict (`generate.js:134,149,154,159,172`; `compare.js:3,16,23,27,29`). (Correction 2026-12-01, Phase 4 Lane 4E.) The collision was between Bawa's environment variables and Nova Shop's: both used the `NOVA_*` prefix, so a machine with both installed could silently read the other application's settings. The fix renames Bawa's to `BAWA_*` and keeps the old names only as deprecated aliases that warn — and refuse outright if both old and new are set to conflicting values, because a silent choice between two conflicting settings would be a guess.

**Unblocks when:** consumers, configuration, documentation and tests use the new namespace, and the migration is implemented and tested. Guard legacy-variable use explicitly, reject conflicting or ambiguous old/new values, and prevent silent reuse of another application's `NOVA_*` settings. Migration diagnostics must not print secret values.

## Update, migration and rollback procedure (2026-12-11)

Recorded 2026-12-11, WalletBeat Lane E. This is the app-level procedure that was previously missing — it closes the "no documented update, migration or rollback procedure exists" gap in `docs/wallet-build-skill/status.md` for the update and rollback parts.

- **Update.** Merge the change to `main` on one short-lived branch, then republish per WALLET-BUILD-SKILL.md Workflow 3: Node 22 first, `npm ci` at root and `apps/web`, build in `apps/web`, load keys from `.bawa-payment-keys` (never print a key value), rsync `dist`, copy `index.html` to `404.html` where the published tree is staged, push HEAD to `gh-pages`, then verify the live root serves the new bundle and the old bundle count is zero. A republish without the verify step is not a completed update.
- **Rollback.** Republish the previous main build: rebuild from the previous main commit, push to `gh-pages`, and run the same verify step as a republish (live root serves the previous bundle, the broken bundle count is zero). The rollback target is the previous main commit, not a hand-edited live tree — never patch the published tree directly.
- **Migration.** None documented for local vault / cache data. Vault and cache keys are versioned; a format change needs its own owner decision and its own migration step, recorded here before it ships.
- **Still open.** Signed-release verification, release checksums and provenance are not recorded in the repository. Recording the commit is the minimum check, not proof of authenticity.

## What this repo is not

This repo is not a hosted wallet, a custody service or an exchange. It is not production-ready or audited.

Neither starter is claimed safe for real funds. A green gate report, an Astra second-pass review or successful public-key derivation does not change that. This section is the final answer to the question "but the gates passed — so it is safe for real funds, right?" The answer is no: the gates measure the quality of a release, and safety for real funds is a separate judgement that has not been made. Do not let a green report imply it.

## Where to go next

- For the security posture and disclosure procedure, read
 `docs/SECURITY.md`.
- For the accepted residual risk and its adjudication, read ADR-0008
 (`docs/adr/0008-ecdsa-residual-risk.md`).
- For the audit toolchain, read `docs/SECURITY-AUDIT-TOOLCHAIN.md`.
- For the mainnet procedure and its rehearsal record, read
 `docs/mainnet/MAINNET-GUIDE.md` and
 `docs/mainnet/M35-REHEARSAL-PROCEDURE.md`.
