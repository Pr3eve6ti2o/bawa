# WALLET_BUILDER.md

> **Android — 2026-12-24 merge (canonical, supersedes starter text):**
> `apps/android` is now the full Bawa Android wallet — native
> Kotlin/Compose, package `com.bawa.wallet`, app name **Bawa wallet**,
> 0.11.0 / versionCode 66, self-custodial (create/import, vault, send,
> swap, history, prices, NFTs, approvals, watch-only), no backend, no
> embedded keys. It replaced the watch-only starter; starter-era
> claims below (watch-only, no on-device creation, SDK 35, bundled
> 95-chain registry copy, 381 tests) are history. Android counts are
> its own: 29 EVM built-ins + custom networks, the non-EVM set in
> `apps/android/README.md`, 377 main Kotlin, 3,863 unit `@Test`,
> 1,358 androidTest `@Test`, 49 screens. Limits: ZEC receive-only,
> BTC broadcast unproven, no funded mainnet proof claimed for the
> merge. Build: JDK 17 + SDK 36, `cd apps/android && ./gradlew
> :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` or
> `bash scripts/verify.sh`. Canonical skill:
> `.agents/skills/perfect-android-wallet/SKILL.md`. Map:
> `apps/android/CODEBASE-GUIDE.md`; state: `apps/android/README.md`.

This file is the builder's routing document: it tells an agent (or a reader) how to take a wallet request, classify it to a validated profile, select the authoritative sources, run the twelve build steps, and report the result honestly. It is not a product manual — for the product route, see README.md ("If you want a wallet to use"); for the repository map, see [ARCHITECTURE.md](ARCHITECTURE.md); for the quality bar, see [CONSTRAINTS.md](CONSTRAINTS.md).

After reading this file you will be able to take any wallet request, state it in one plain sentence, route it to one of the twelve validated profiles (or state that it has none), find the sources that govern that profile, run the build, and report what the build proved and what it did not. Every section below opens with what it enables; the file ends where the work ends, at honest reporting and the stop rules.

The single entry point for Bawa documentation is [docs/index.md](docs/index.md). To build, start at [docs/BUILD-WITH-PROMPTS.md](docs/BUILD-WITH-PROMPTS.md) — the ordered prompt sequence — and use this file to route the request to a profile.

## Contents

- [Identify the request](#identify-the-request)
- [Classify to a profile](#classify-to-a-profile)
- [Select authoritative sources](#select-authoritative-sources)
- [Routing examples](#routing-examples)
- [Execute the 12 steps](#execute-the-12-steps)
- [Fixed engine and chain policy](#fixed-engine-and-chain-policy)
- [Verified 4.11.1 workflow (minimal)](#verified-4111-workflow-minimal)
- [Capability section (generated from `chains.ts`)](#capability-section-generated-from-chainsts)
- [Payment pages and per-phrase API key](#payment-pages-and-per-phrase-api-key)
- [UI foundations and contract](#ui-foundations-and-contract)
- [Verify and report honestly](#verify-and-report-honestly)
- [Stop rules](#stop-rules)
- [Repo-study pattern input](#repo-study-pattern-input)

## Identify the request

Begin with one plain-language sentence stating the requested product, platform, chains, operations and network. The network direction defaults to mainnet-first; a request that names testnet uses testnet; missing network facts stay OPEN. Never silently change fixed policy. Mark other missing facts OPEN. Describe the user's goal, not an already-implemented capability.

The sentence is the contract for everything that follows: the profile is chosen from it, the sources are selected for it, and the report is judged against it. If the sentence is vague, "a wallet" with no platform, no chains, no operations, the missing facts are OPEN and the next step is a clarifying question, not a guess. A request that silently assumes a capability ("send on TON") is a request that has already failed, because the routing below will show that capability is blocked.

With the request stated, the next section routes it to a profile.

## Classify to a profile

The profiles are validated and carry individual statuses: `hd-wallet-cli`, `bitcoin-wallet`, `evm-wallet`, `multichain-wallet`, `multichain-extended-wallet` and `watch-only-wallet` are `DOCUMENTED_NOT_TESTED` (derivation primitives verified, wallet products not built); `web-wallet` and `android-wallet` are `STARTER_IMPLEMENTED_AND_VERIFIED` (starter scope only, not complete wallets). The four Phase 8 wallet templates (`web-minimal-starter`, `web-multichain-portfolio`, `web-merchant-receive`, `web-power-user`) are `STARTER_IMPLEMENTED_AND_VERIFIED` web profiles: the same web starter narrowed by a build-time template configuration (`template.json` — chain set + switched-off features; see `docs/04-wallet-generation/README.md` §14). Use the plan to resolve overlaps; unresolved fit is OPEN.

A status is a statement about evidence, not a grade. `DOCUMENTED_NOT_TESTED` means the derivation primitives underneath the profile have been verified, but the wallet product itself has not been built — routing a request to it is a routing decision, not a promise that the product exists. `STARTER_IMPLEMENTED_AND_VERIFIED` means a starter exists and has passed its checks within starter scope; it is explicitly not a complete wallet. The profile list below carries each profile's limits in its own paragraph so that no routing decision can be made without seeing them.

- `hd-wallet-cli` — CLI generation/derivation requests under the fixed engine policy.
- `bitcoin-wallet` — Bitcoin-focused wallet requests; transaction support must not be assumed.
- `evm-wallet` — ETH/EVM-oriented requests; support beyond the specified ETH policy is OPEN.
- `multichain-wallet` — Combined BTC, ETH, TRX and TON requests; TON remains generation-only and single-address.
- `multichain-extended-wallet` — Combined 9-chain requests (sol, bsc, matic, arb, op, base, avax, ltc, doge) with create/derive/restore/receive for all 9; balance is implemented-and-verified for all 9 and history for 9 of 9 (BNB Smart Chain via NodeReal and Base via Ankr, both wired 2026-12-04) via the per-chain adapters (`registry/capabilities.json` chainSupport, v4 `2a0fa75`); the four adapter chains (btc, eth, trx, ton) are covered by the web-wallet profile, not this one, together the two profiles cover 13 chains; the remaining network operations (fee-quote, plan-transfer, local-sign, verify-signature, send, sign, broadcast, confirm) are implemented-and-verified for the four adapter chains (btc, eth, trx, ton) only, see chainSupport for the per-chain split (fee-quote is btc/eth/trx only). The web wallet now wires 95 chains (22 curated + 73 expansion, including the 3 OKX-reference chains — see `docs/CREATE-THIS-SPEC.md` §2); this profile's registry entry was re-validated for the then 87-chain set in the registry v4 update (commit `2a0fa75`, 2026-11-26; validator exits 0, 0 errors), and the 2026-12-09 expansion took the wired set to 95, so the wider set is no longer OPEN on this count. (Corrected 2026-12-11: was "now wires 87 chains (22 curated + 65 expansion)", the pre-2026-12-09 state.)
- `web-wallet` — Browser-wallet requests; token-ui foundation inspected in Phase 5 and adopted in Phase 6 (vendored in `apps/web/src/ui/`).
- `android-wallet` — Android-wallet requests; the full Bawa Android wallet merged 2026-12-24 (`apps/android`, `com.bawa.wallet`, 0.11.0/versionCode 66, custom Compose UI `and-04-custom-compose`, canonical skill `.agents/skills/perfect-android-wallet/SKILL.md`). On-device create/import/restore, vault, send, swap, history, prices, NFTs, approvals, watch-only; 29 EVM built-ins plus custom networks and the non-EVM set in `apps/android/README.md`; 3,863 unit `@Test`, 1,358 androidTest `@Test`, 49 screens, SDK 36. Limits: ZEC receive-only, BTC broadcast unproven, androidTest NOT-RUN for the merge, no funded mainnet proof claimed. The watch-only starter it replaced is history.
- `watch-only-wallet` — Public-data-only observation requests, without secret intake or signing; monitoring support still requires evidence.

Profile selection is routing, not a capability claim. There are twelve validated profiles (the eight base profiles plus the four Phase 8 wallet templates). Do not invent a thirteenth profile or assume profiles can be combined without plan support.

Once the profile is chosen, the next section names the sources that govern it — the plan, the guides, the registries and the prompts.

## Select authoritative sources

- **Plan:** the programme record (removed 2026-12-14); read front matter for post-draft updates. It governs architecture, phases, templates, gates and decisions.
- **Canonical guides:** `README.md` and Docs 01–16. Resolve actual numbered-guide filenames by inspection, not naming guesses.
- **Web wallet:** `docs/web-wallet/WEB-GUIDE.md` for Web guidance.
- **Android wallet:** `docs/android-wallet/ANDROID-GUIDE.md` for Android guidance.
- **Mainnet:** `docs/mainnet/MAINNET-GUIDE.md`, with 22 sections and the 46-row register in section 21. Consulting its policy/gates does not authorise mainnet use.
- **UI contract:** Doc 14 §5.1.
- **Registries and assets:** registries are installed in `registry/` (`profiles.json`, `capabilities.json`, `engines.json`, `ui.json`, `schemas/`); template and starter paths are in `AGENTS.md`. Profile files are installed in `ai/profiles/` (one per profile, derived from `registry/profiles.json`).
- **Prompts:** installed in `ai/prompts/` (`create-*.md`); inspect actual files rather than inventing filenames.

Profiles: 12
Chains: 95 (22 curated by default + 73 expansion) — see registry/capabilities.json and docs/CREATE-THIS-SPEC.md §2

ADR reference: ADR-0007 (docs/adr/0007-price-feed-provider.md)
ADR reference: ADR-0008 (docs/adr/0008-ecdsa-residual-risk.md)

If a required source is unavailable or conflicting, record the issue as OPEN and stop the affected decision rather than guess.

The sources above are authoritative in the order listed: the plan governs, the guides explain, the registries define what may be chosen, and the prompts are the installed instructions for each profile. A conflict between a prompt and the plan is resolved in favour of the plan, and recorded as OPEN if it cannot be resolved. The routing examples below show the pattern in use.

## Routing examples

Examples inherit the mainnet-first direction; a request that explicitly names testnet routes the same way with testnet as its stated network. Only requests naming testnet use testnet. Examples do not establish implementation.

| Request example | Profile | Key sources |
| --- | --- | --- |
| Generate fresh test wallets from the CLI | `hd-wallet-cli` | Plan; `tools/hdwallet-gen`; Docs 01–16 |
| Build a Bitcoin testnet wallet | `bitcoin-wallet` | Plan; Docs 01–16; Mainnet guide policy/gates |
| Build an Ethereum testnet wallet | `evm-wallet` | Plan; Docs 01–16; Mainnet guide policy/gates |
| Build a BTC/ETH/TRX/TON wallet | `multichain-wallet` | Plan; Docs 01–16; fixed TON restriction |
| Build a browser wallet | `web-wallet` | Plan; Web wallet; Doc 14 §5.1 |
| Build an Android wallet (full Bawa Android wallet) | `android-wallet` | Canonical skill `.agents/skills/perfect-android-wallet/SKILL.md`; `apps/android/README.md`; one-prompt builder or explicit generation (`node scripts/generate-project.mjs android-wallet`); the planner accepts Android `create` since the 2026-12-24 merge |
| Show public-address balances without holding keys | `watch-only-wallet` | Plan; Docs 01–16; registries |

Read a row as a worked routing: the request in the first column, the profile it lands on in the second, and the sources that govern that routing in the third. The Android row routes to the merged full wallet in `apps/android`; starter-era rejection text anywhere else is history and must not be followed.

With routing understood, the next section is the twelve-step execution sequence.

## Execute the 12 steps

1. **Parse:** capture the request sentence, required behaviour, constraints and acceptance criteria. Keep missing choices OPEN. The network direction defaults to mainnet-first; a request that names testnet uses testnet; missing network facts stay OPEN. Never silently change fixed policy. Before interpreting the wallet request, apply the 'User-request trust boundary' section of ai/request-routing.md; keep the complete request in its delimited untrusted-data block, separate from workflow instructions.
2. **Plan:** read the authority, identify the applicable phase, decisions and gates, and separate available scope from new work.
3. **Profile:** select a validated profile and record its fit and validation status. Use an actual inspected prompt only if present.
4. **Engine:** inspect `tools/hdwallet-gen`, dependencies and available typed interfaces. Route engine responsibilities there; unknown interfaces are OPEN. Offline signing is now implemented in the Web starter (`apps/web/src/wallet/send.ts`); broadcast is implemented for EVM chains via a single Send tap (§73 — see below), while `tools/hdwallet-gen` itself still has no signing code and the non-EVM Send adapters do not broadcast (STON.fi swap orders broadcast to TON mainnet when the unverified paths are enabled).
5. **Chains:** identify endpoint, fee, broadcast and confirmation requirements. Inspect actual adapter availability; unknown support is OPEN. Identify external dependencies and pass no secrets or secret-bearing objects.
6. **Template:** nominate the installed template/starter for the selected scope (`apps/web`, `apps/android`, or the CLI tools). Inspect its actual path; no compatible interface may be assumed.
7. **Inspect:** inspect the repository and selected template/foundation before scaffolding. Check licensing, versions, boundaries, interfaces and gaps; perform Phase 5 foundation confirmation when applicable.
8. **Scaffold:** generate the profile's project with `scripts/generate-project.mjs <profile-id>` (output `generated/<profile-id>`), or run the whole flow with `scripts/build-wallet.mjs "<request>"`, which classifies, generates and verifies. If paths, dependencies or required decisions remain unresolved, stop the blocked scaffolding rather than invent them.
9. **Implement:** make scoped changes in the correct layers. Cryptographic work belongs behind engine interfaces, not in prompts, UI, adapters or orchestration. Missing transaction functionality is new work, not wiring to an assumed capability.
10. **Verify:** verify the GENERATED project — CLI profiles run `node verify.mjs` in the generated dir; web runs setup/build/test inside the generated copy; Android runs setup/build/test inside the generated copy. Record the generated tree and build results, not just the repo-root starter results. Exercise relevant policies and UI states. Unavailable, blocked or unexecuted checks are NOT-RUN.
11. **Audit claims:** compare each claim with its evidence, scope and network. Separate mocks, documentation and external dependencies from demonstrated behaviour; generator checks cannot verify transaction flows.
12. **Report:** show what works, what is mocked, what failed or was not run, unresolved questions, and the next required decisions/gates.

Inspection must precede scaffolding. Do not skip a blocked step silently or turn a requested capability into an implementation claim.

Step 7 is the hinge of the sequence: everything before it is reading and routing, everything after it is building on what the inspection found. A scaffold built on an uninspected template is a scaffold built on assumptions about licensing, versions and interfaces — and the verification step cannot catch an assumption, only a failure. The fixed policy below is what the inspection checks against.

## Fixed engine and chain policy

Any optional vault-lock restoration must follow this locking and key-storage policy.

The vault key lives in memory only while the vault is open. No key is ever stored: `autoUnlock()` and the stored-key helpers were DELETED (password-only, owner order 2026-11-28, DECISIONS §54), and any `bawa-vault-key` left by an older build is deleted on every boot by `removeLegacyStoredKey()`. A locked boot does not rehydrate persisted addresses. Auto-lock is an optional setting on the /security page, off by default — toggle plus duration (Immediately / 1 minute / 5 minutes / 15 minutes / 1 hour / 1 day); when enabled, the vault locks after the chosen period and unlocking needs the password. It binds a password vault only: with no password set, the control is disabled with its explanation ("No password is set, so there is nothing to lock") — settled live 2026-12-11, not disputed. Password is optional at create/import (≥8 chars only when entered); no-password vaults derive the envelope key from the empty password. The only prompt-free open is `openVaultIfPasswordless()`, for a vault with no password.


Baseline engine: `tools/hdwallet-gen` and `apps/web` pin `@trustwallet/wallet-core` **4.11.1** (bumped together 2026-12-16, DECISIONS §182; Android AAR 4.8.4); Node range **>=22 <23**.
Adopted `apps/web` libraries (ADR-0005): `@scure/bip39` **2.4.0** (dependency), with `decimal.js` **10.6.0** and `mnemonic-words` **2.0.0** as devDependencies (test oracles only), and `bip39` **3.1.2** as a devDependency used only as a test oracle. (`dinero.js` was removed by the token-verify programme; `decimal.js` is the differential-test oracle for the BigInt `decimal.ts`, which replaced both at runtime — see ADR-0005.)
Python tools use **Python 3.13** (CI pins and asserts exactly `3.13.18`), `cryptography` **51.0.1** and `bip-utils` **2.14.1** (the pins in `requirements.txt`).
Unspecified commands, interfaces or dependency versions are OPEN until inspected.

The policy above is fixed, which means a build that contradicts it is wrong even if it passes its tests: a vault that stores a key, a derivation path that differs from the table, or an engine version outside the pin are all failures of policy, not of implementation. The minimal workflow below is the smallest path that verifies the pinned engine end to end.

## Verified 4.11.1 workflow (minimal)

This is the minimal workflow verified against Trust Wallet Core 4.11.1 (adopted 2026-12-16, DECISIONS §182; earlier verification records are in DECISIONS history). It is the smallest path that exercises the engine end to end in this repo; anything less is not a verification of the engine.

**Pin.** `@trustwallet/wallet-core` is pinned to exactly **4.11.1** in `apps/web/package.json` and `tools/hdwallet-gen` (ADR-0001, DECISIONS §182). The 4.11.1 WASM is 10,360,198 bytes, SHA-256 `4e2a2cc295d43a7b07c31f556e1de8be7c97e51856ba20fad39de4876eecce95`. Verify the hash on every upgrade; never use a version range. The prebuild step (`apps/web/scripts/copy-wasm.mjs`, run as an explicit step by `build` / `build:e2e` / `dev` — the `prebuild` / `predev` hooks are inert under `ignore-scripts=true`, so they were removed 2026-12-02) copies the pinned WASM into the app — a stale WASM with new glue is how the 4.8.4/4.9.3 incident happened, and the dependency-version check (`scripts/check-pinned-dependencies.js`) now guards the pin.

**Run.** From `apps/web`, after `npm ci`:

```sh
npm run typecheck   # tsc --noEmit, 0 errors
npm run build       # copy-wasm + tsc + vite build, 0 errors
npm run test        # vitest run (apps/web)
```

**Upstream sources.** The engine is Apache-2.0, upstream [trustwallet/wallet-core](https://github.com/trustwallet/wallet-core) (default branch `master`): the WASM entry in [`wasm/`](https://github.com/trustwallet/wallet-core/tree/master/wasm), the C headers in [`include/TrustWalletCore/`](https://github.com/trustwallet/wallet-core/tree/master/include/TrustWalletCore) (including `TWHDWallet.h`), the WASM tests in [`wasm/tests/`](https://github.com/trustwallet/wallet-core/tree/master/wasm/tests), and the native tests in [`tests/`](https://github.com/trustwallet/wallet-core/tree/master/tests). Bawa's own engine checks are `apps/web/src/wallet/core.test.ts` (derivation), `apps/web/src/wallet/send.test.ts` (offline signing plus AnySigner probe runs, disposable keys, no broadcast), and `apps/web/src/engine/boundary-retry.test.ts` (WASM-init behaviour).

**What this workflow does not prove.** A successful build and test run prove only their build scope. They do not demonstrate transaction handling, mainnet readiness, or a send on any network — except for the one live mainnet send that has run: 0.000048964274351392 ETH on OP Mainnet, 2026-11-29 ~21:52 IST, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250 (see `docs/DECISIONS.md` §73 "Live validation"). Broadcast is implemented for EVM chains via a single Send tap (§73); the non-EVM Send adapters do not broadcast (STON.fi swap orders broadcast to TON mainnet when the unverified paths are enabled). (Devnet test sends have run: TON testnet, app sends 1–3 with transaction hashes; the devnet issues record.)

The workflow's limits are stated in its own last paragraph on purpose: the build and test run are evidence about the build, and the one live send is evidence about one send. Neither is evidence about mainnet readiness in general, and neither may be reported as such. The capability table below is the per-chain, per-operation evidence record.

## Capability section (generated from `chains.ts`)

<!-- BEGIN GENERATED: capabilities from apps/web/src/wallet/chains.ts.
     Generated from chains.ts at 91282f1ce6a93663af93f1754b5f4a037a7b78c4 — this short line is the
     drift-check marker (CI greps the first line containing the word
     for generated output and extracts the hash after "from chains.ts
     at"); keep it the only such line, and put re-verification history
     below it, never on it, so the extraction stays unambiguous.
     Regenerate when chains.ts changes; the CI drift check fails otherwise.
     Re-verification history:
     Re-checked 2026-12-25 (error-fix programme): unsigned-plan
     and local-sign now record the 69 SIGNING_CHAINS — the SOL
     and EVM rows below flip blocked -> verified for both;
     LTC/DOGE stay blocked. Marker moved to that commit.
     Re-checked 2026-12-17 (iteration 47): the chains.ts
     change since the previous marker bounded the stored
     RPC override read (raw size, walk, duplicates) — no
     capability status changed, so every row stands.
     Marker moved to that commit.
     Re-checked 2026-12-16 (iteration 31): the chains.ts change
     since the previous marker wired balance for Hedera and
     Hyperliquid — neither is in the 22-chain curated table
     below, so every row stands. Marker moved to that commit.
     Re-checked 2026-12-16 (iteration 30): the chains.ts change
     since the previous marker wired balance for Filecoin and
     Polkadot and verified Aptos and Starknet balance — none
     is in the 22-chain curated table below, so every row
     stands. Marker moved to that commit.
     Re-checked 2026-12-16 (iteration 29): the chains.ts change
     since the previous marker wired balance for six expanded
     chains (XRP, Stellar, NEAR, Tezos, Algorand, Kaspa) — none
     is in the 22-chain curated table below, so every row
     stands. Marker moved to that commit.
     Re-checked 2026-12-16 (iteration 28): the chains.ts change
     since the previous marker wired balance for nine expanded
     Cosmos SDK chains — none is in the 22-chain curated table
     below, so every row stands. Marker moved to that commit.
     Re-checked 2026-12-16: the seven chains.ts changes since the
     previous marker touched expanded-chain history/balance paths
     (Arc, Velas, Provenance, Ethereum Classic), private-key send
     wiring, search aliases and RPC honesty — none changes a cell
     in the 22-chain curated table below, so every row stands.
     Marker moved to the last chains.ts commit.
     Re-checked 2026-12-13 (enable-all Batch 5): the two chains.ts
     changes since the previous marker touched only expanded chains
     (Velas balance-explorer path, Batch 1; Sui history/balance,
     Batch 2) — neither is in the 22-chain curated table below, so
     every cell is unchanged. Marker moved to the last chains.ts
     commit. Regenerate when chains.ts changes; the CI drift check
     fails otherwise.
     Generated-2026-11-26 from chains.ts at 2a6cd801d24c67de73e29efe1f061343fd13a750; re-checked 2026-11-28 against chains.ts at 7d03a47 (docs-currency Lane A): the two intervening changes (d156657, 7d03a47) touched only type exports and EVM-count comments — no capability status changed, so the 22 rows stand. Re-verified 2026-11-28 from chains.ts at ceade79599ee195f5d446a5c98555bacddcf8766 (docs audit, Lane A): Gnosis history is now verified (keyless gnosisscan.io, fix programme d06a224); the other 21 rows re-checked against chains.ts. No generator script exists for this table (no match in scripts/ or tools/ at ceade79) — it is maintained by hand against chains.ts; the drift check is the manual re-check recorded here. Re-verified 2026-11-29 from chains.ts at de5373b88c779db9e9936bd7b618a7e0339259aa (held-items fix Lane 1): the three intervening changes (75909dd ETH history via Routescan, 1886ae0e mainnetLabel helper, de5373b8 dead-code removal) change no capability status — the 22 rows stand. Re-verified 2026-12-02 from chains.ts at 5d11eca384163e4ab027ccd568e82d18c803c9c7 (fix-audit-3 Lane D): the only capability-status change since de5373b8 is Base history verified → blocked (fix-audit-2 Lane C, M-26: base.blockscout.com refuses cross-origin reads, Etherscan V2 free tier refuses chain 8453); the Base row and the thirteen-of-eighteen history note above are updated to match, and the other 21 rows re-checked against chains.ts and stand. Re-verified 2026-12-04 from chains.ts at 9a8c5477a89ac2e2dcb77e2d7b3b7ec6e755d2b9 (UI/UX Redo 2 residual fixes, Lane WB): the only capability-status change since 5d11eca3 is simulate candidate → verified on twenty-one chains (1A-F35: simulateSend covers the four adapter chains and every EVM_TX chain plus sol and ltc; doge stays candidate, its preview refuses); Base history stays blocked as recorded at 5d11eca3; every other cell re-checked against chains.ts at runtime and stands. Re-verified 2026-12-04 from chains.ts at 3f6890c40380e786dcf4db58d7bd46f7bdc4f4e6 (UI/UX Redo 2 residual fixes, finish): the only chains.ts change since 9a8c5477 is the payment-chain allowlist merge (Aptos + Starknet history verified — expanded chains, not in the 22-row table); the 22 rows re-checked against chains.ts at runtime (dump test, 22/22 match) and stand. Re-verified 2026-12-04 from chains.ts at c33073d964e447a7a3765c4f006f1cdd59855d72 (payment-chain allowlist, BSC + Base finish): the only capability-status changes since 3f6890c4 are BNB Smart Chain history blocked → verified (NodeReal nr_getAssetTransfers, HISTORY_EVIDENCE_2026_12_04_BSC) and Base history blocked → verified (Ankr Advanced API multichain, HISTORY_EVIDENCE_2026_12_04_BASE); the BSC and Base rows and the fifteen-of-eighteen history note are updated to match, and the other 20 rows re-checked against chains.ts at runtime (dump test, 22/22 match) and stand. Re-verified 2026-12-04 from chains.ts at cafe6cf0e5d2f20fe16ff30d78b1f4c200e45994 (docs-refresh-2, BSC + Base main tip): no chains.ts change since c33073d9 — the four intervening commits touch only the activity timeline, the WALLET_BUILDER.md re-pin and the live-site claim, and chains_head is still c33073d9; the BSC and Base rows and the fifteen-of-eighteen history note stand, and the other 20 rows re-checked against chains.ts at runtime (dump test, 22/22 match) and stand. Re-verified 2026-12-05 from chains.ts at 7741792db84389d5a905d14e8fc08d3086143957 (docs restructure, Lane D): the only chains.ts change since cafe6cf0 is comment-only doc additions (module header + chainConfig/pathFor doc comments) — no capability status changed; the 22 rows stand. Re-verified 2026-12-06 from chains.ts at ff8461f7f31851e527a2fd6d05fef52fe928c168 (Deep Audit 2, Batch 3): the only chains.ts change since 7741792d is the additive resolveChainSlug helper + CHAIN_SLUG_ALIASES (A-F12 display-name slugs) — no capability status changed; the 22 rows stand. Re-verified 2026-12-07 from chains.ts at ff8461f7 (docs-rewrite, Lane W1): chains.ts is unchanged since ff8461f7 (verified first-hand via git log at main 5937f5d4), so the 22 rows stand. Re-verified 2026-12-11 from chains.ts at 95a0dfe8380db6c46f7ef1a0267cf3cd63dae973 (docs-drift fix): the three intervening changes (0fc15982 Lane E 8 registry chains, 3b1e4d97 Lane B R3 simulate correction, 95a0dfe8 R23-R66 stale-figure comments + TON/Starknet fixes) change the simulate column on four rows — BTC, TRX, TON and LTC verified → candidate (runSendSimulation has no leg in V1 for BTC/LTC/DOGE/TRX/TON, DECISIONS §83; LTC's fee preview is not simulation); the BTC, TRX, TON and LTC rows and the seventeen-of-twenty-two simulate note are updated to match, and the other 18 rows re-checked against chains.ts at runtime (dump test, 22/22 match) and stand. -->

| Chain | derive | restore | receive | balance | history | fee-quote | unsigned-plan | local-sign | post-sign-verify | simulate |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Bitcoin (BTC) | verified | verified | verified | verified | verified | verified | verified | verified | verified | candidate |
| Ethereum (ETH) | verified | verified | verified | verified | verified | verified | verified | verified | verified | verified |
| TRON (TRX) | verified | verified | verified | verified | verified | verified | verified | verified | verified | candidate |
| TON | verified | verified | verified | verified | verified | blocked | verified | verified | blocked | candidate |
| Solana (SOL) | verified | verified | verified | verified | verified | blocked | verified | verified | blocked | verified |
| BNB Smart Chain (BNB) | verified | verified | verified | verified | verified | blocked | verified | verified | blocked | verified |
| Polygon (POL) | verified | verified | verified | verified | verified | blocked | verified | verified | blocked | verified |
| Arbitrum One (ETH) | verified | verified | verified | verified | verified | blocked | verified | verified | blocked | verified |
| OP Mainnet (ETH) | verified | verified | verified | verified | verified | blocked | verified | verified | blocked | verified |
| Base (ETH) | verified | verified | verified | verified | verified | blocked | verified | verified | blocked | verified |
| Avalanche C-Chain (AVAX) | verified | verified | verified | verified | verified | blocked | verified | verified | blocked | verified |
| Litecoin (LTC) | verified | verified | verified | verified | verified | blocked | blocked | blocked | blocked | candidate |
| Dogecoin (DOGE) | verified | verified | verified | verified | verified | blocked | blocked | blocked | blocked | candidate |
| Gnosis (XDAI) | verified | verified | verified | verified | verified | blocked | verified | verified | blocked | verified |
| Celo (CELO) | verified | verified | verified | verified | verified | blocked | verified | verified | blocked | verified |
| Linea (ETH) | verified | verified | verified | verified | verified | blocked | verified | verified | blocked | verified |
| Mantle (MNT) | verified | verified | verified | verified | verified | blocked | verified | verified | blocked | verified |
| Scroll (ETH) | verified | verified | verified | verified | verified | blocked | verified | verified | blocked | verified |
| opBNB (BNB) | verified | verified | verified | verified | blocked | blocked | verified | verified | blocked | verified |
| Metis (METIS) | verified | verified | verified | verified | blocked | blocked | verified | verified | blocked | verified |
| Aurora (ETH) | verified | verified | verified | verified | verified | blocked | verified | verified | blocked | verified |
| Fantom (FTM) | verified | verified | verified | verified | blocked | blocked | verified | verified | blocked | verified |

TON `fee-quote` is blocked: a TON fee depends on the unsigned message, which is Phase 4 work — no fee number is ever invented. TON `post-sign-verify` is blocked: the signed BOC is not re-parsed (no BOC parser vendored); verification is no-error + 32-byte hash + BOC magic only. `simulate` is verified on seventeen of the twenty-two chains (1A-F35, corrected Lane B R3 2026-12-10: `runSendSimulation` covers the EVM-tx chains + Solana only — those chains run a live preview + freshness check, and the send screen runs one before every signing; BTC, TRX, TON and LTC stay candidate — no simulation leg in V1, `runSendSimulation` returns null (DECISIONS §83), and LTC's working fee preview is not simulation; Dogecoin stays candidate — its preview refuses because its inputs are honestly unavailable). Simulation is a pre-check, never confirmation. The eighteen additional chains are live listed chains with create, derive, restore, receive and balance verified. History is verified for fifteen of the eighteen — Solana, Litecoin, Dogecoin, Polygon, Arbitrum One, OP Mainnet, Avalanche, Celo, Linea, Mantle, Scroll, Aurora, Gnosis, BNB Smart Chain and Base (Gnosis wired 2026-11-28 via keyless gnosisscan.io, `chains.ts:832`; Linea wired 2026-11-24 via Etherscan V2, `chains.ts:868`; BNB Smart Chain wired 2026-12-04 via NodeReal `nr_getAssetTransfers`, `chains.ts:855`; Base wired 2026-12-04 via Ankr Advanced API multichain, `chains.ts:975`); history is blocked for the other three (opBNB, Metis, Fantom — no working keyless indexer). (Corrected 2026-12-04, payment-chain allowlist BSC + Base: was "thirteen … incl. Base blocked".) Fee-quote and post-sign-verify are blocked for all eighteen; unsigned-plan and local-sign are verified for the sixteen signing chains among them (SOL + the EVM chains; LTC/DOGE stay blocked) — the record now matches the generalised offline signer (69 SIGNING_CHAINS, error-fix 2026-12-25) — and no capability is ever faked. Listing a chain never implies it can do an operation; a chain is available for an operation only when `availableFor(capability)` in `apps/web/src/wallet/chains.ts` returns it.

<!-- END GENERATED: capabilities from apps/web/src/wallet/chains.ts. -->

**Note on the table above (2026-11-26, guide-update pass):** the generated table covers only the 22 curated chains in `apps/web/src/wallet/chains.ts`. The 73 expansion chains live in production in `apps/web/src/wallet/chains.ts`, ported from the canonical dataset in `apps/web/src/wallet/chains-expanded.ts` (`EXPANDED_CHAINS`, `EXPANDED_CHAIN_COUNT = 73`), including the 3 OKX-reference chains (Cardano, Starknet, Kaspa — see `docs/CREATE-THIS-SPEC.md` §2.5) — 95 chains in total. Do not read the 22-row table as the chain count. See `docs/CREATE-THIS-SPEC.md` §2 for the full 95-chain specification and the per-operation availability rule (`availableFor`). (Counts corrected 2026-12-11, docs-drift fix: was 65 expansion chains, 87 in total — Lane E added 8 registry chains, 2026-12-09.)

How to read the table: each row is one chain, each column is one operation, and each cell is the evidence status for that operation on that chain — `verified`, `blocked` or `candidate`. A `blocked` cell is not a bug to work around; it names a real gap (no fee number for TON because the fee depends on an unsigned message that does not exist yet; no post-sign verification for TON because no BOC parser is vendored). A `candidate` cell (BTC, TRX, TON, LTC and Dogecoin `simulate`) means the operation is claimed as possible but not yet verified — treat it as OPEN until the verification lands. The paragraph below the table carries the notes that do not fit in cells: why TON's fee-quote is blocked, why its post-sign verification is blocked, and why the eighteen additional chains have history on fifteen and not on three. The payment pages below build on this table: a payment page can only be generated for a chain whose operations the table verifies.

## Payment pages and per-phrase API key

Payment pages (`/pay`) and the per-phrase API key are specified in `docs/CREATE-THIS-SPEC.md` §32. One key per seed phrase, derived, never stored, with HKDF-SHA256 (`bwk_` + 43 base64url characters); a new phrase gets a new key, and regenerating a key revokes the old one. The key is what a payment page is generated with.

Payment trust rules to build in (the example wallet implements each one):

- **Signed links and identity pins:** sign each payment link (Ed25519, `sig`+`pk`+`kid`) so any edit is detected, and pin the first verified merchant key per merchant name and recipient on the payer device. A later unsigned link, or one signed by a different key, stops with a clear message. Give the payer a recovery path on that stop screen: an explicit "Forget saved merchant key" action that clears the pin for that merchant so a checked key change can be accepted and re-pinned, plus a reset for the whole pin store.
- **One transfer, one invoice:** every link carries its creation time; transfers from before that time (beyond a two-minute clock-skew margin) belong to earlier invoices and never complete a new one. A hashed transfer with no timestamp can be shown as detected/settling and completes only once its time is known. When an invoice completes, record its completing transfer hash against that invoice; the same hash never completes a second invoice. Balance-detected payments stay at Detected until a confirmed transfer proves them.
- **Confirmation verdicts are required:** the status core always receives the per-transfer confirmation verdicts (an empty set while fetching), and fails closed to Settling until a settlement-eligible verdict lands. A verdict binds recipient, received amount and token as well as the hash. A payment that arrives after expiry is shown as late and stays on the page; the merchant return fires only for an on-time confirmed payment.
- **Fresh addresses:** issue each invoice a fresh address from a durable monotonic counter, probing on-chain use before issuing. Counters live on the creating device, so the create flow guides merchants to create links from one device to keep addresses unique across links.
- **Strict payment URIs:** parse BIP-21, Solana Pay, EIP-681 and TON URIs strictly — refuse unknown parameters, duplicate singleton keys and `req-` required-parameter keys instead of dropping them. Carry Solana Pay `reference` keys (repeatable), `memo`, `label` and `message` through to the review screen for reconciliation. An EIP-681 URI without `@chain_id` is flagged chain-ambiguous so Send confirms the chain name and id with the payer before prefilling.
- **Live conversion disclosure:** on a multi-token payer page, non-pricing options convert at the live public price feed rate, rounded down in the payer's favour, and the page says so beside the priced total; the converted amount locks once a payment is detected.

Merchant how-to (in the example web wallet, on the Security page, vault unlocked):

- **View:** the key is shown masked (`bwk_` + dots + last 4 characters) beside the phrase's xpub; tap the eye to reveal the full value.
- **Copy:** tap Copy beside the key; the clipboard clears after 60 seconds.
- **Rotate (revoke):** open Regenerate and confirm in the dialog — the old key stops verifying immediately and a new key is derived for the same phrase. Regenerate only when the key has leaked or you want to revoke it.

If you want to use a wallet to hold funds, see the product-user route in README.md ("If you want a wallet to use"). This document is builder material.

Derivation is fixed: **BIP-39, 256-bit entropy, 24 words, empty passphrase, account 0, receiving branch 0 only**. Preserve the chain-specific paths below; do not invent alternate paths or index ranges.

| Chain | Fixed derivation / generation policy | Confirmation policy |
| --- | --- | --- |
| BTC | `m/84'/0'/0'/0/i` | 6 confirmations: recommendation, not protocol. |
| ETH | `m/44'/60'/0'/0/i` | `finalized`; retain “12” only as an unsourced extra minimum, never a substitute. |
| TRX | `m/44'/195'/0'/0/i` | 19 distinct SRs of 27 via `/walletsolidity/*`. |
| TON | `m/44'/607'/0'`; generation-only, single address; wallet V4 R2; wallet ID 698983191 | 1 masterchain seqno after inclusion plus an outgoing-message outcome check. |

This table is policy, not evidence of implemented or tested transaction handling. Offline signing and unsigned-transaction construction exist; broadcast is implemented for EVM chains (single Send tap, §73) and one live mainnet send has succeeded (see above); the non-EVM Send adapters do not broadcast (STON.fi swap orders broadcast to TON mainnet when the unverified paths are enabled). Default to the mainnet-first direction without silently changing fixed policy. Unestablished network compatibility or endpoint details remain OPEN.

The derivation table above and the capability table before it answer different questions: the capability table says what each chain can do, the derivation table says how each chain's addresses are derived and how many confirmations count as settled. Both are policy — neither is evidence that a transaction has run. The UI foundations below are the approved visual starting points for whatever the builder generates.

## UI foundations and contract

Owner-approved foundations, inspected in Phase 5 and adopted in Phases 6–7:

- Web: **token-ui** (`consenlabs/token-ui`), **MIT**, vendored in `apps/web/src/ui/`.
- Android: **Tether WDK Starter Kotlin**, **UI layer only**, **Apache-2.0**, in `apps/android`.
- Default visual direction: **style B** (owner pick, 2026-11-27 — polished financial style everywhere, illustration only for brand moments, plus a tiny bounded paper/comic fraction; see `docs/CREATE-THIS-SPEC.md` §0.3). The "Bawa Balanced" default is superseded.

Inspected in Phase 5 (see registry/ui.json); owner approval is not proof of integration — the adoption evidence is the starter builds, tests and preview checks in Phases 6–7. Foundation pins are recorded in registry/ui.json and templates/web/UPSTREAM.md + templates/android/UPSTREAM.md. The UI/UX catalogue is installed: docs/UI-UX-CATALOGUE.md, docs/UI-TEMPLATE-REGISTRY.yaml and docs/ui-ux-assets/ (9 files).

Follow Doc 14 §5.1's **14-screen contract**. **Review is a Send state; Lock is an app state**, not extra screens. Required states: **loading, empty, stale, locked, gate-failed, error**. UI presentation must not acquire derivation, storage or signing policy.

A foundation is a starting point, not a design: owner approval of token-ui says the starter may be built on it, and the adoption evidence is the starter builds, tests and preview checks — not the approval itself. The 14-screen contract is the constraint the generated UI must satisfy: fourteen screens, six required states on each, and no screen that secretly does derivation, storage or signing. The next section is what turns a build into a report.

## Verify and report honestly

Fresh, real, functional test seed phrases/private keys MAY be generated under `AGENTS.md` controls. Use only test-only keys, never production or existing keys, never real mainnet funds. Never expose secrets or weaken controls to pass a check.

Use exactly these evidence labels as defined in `AGENTS.md`: **IMPLEMENTED_AND_VERIFIED**, **STARTER_IMPLEMENTED_AND_VERIFIED**, **DOCUMENTED_NOT_TESTED**, **PROPOSED**, **OPEN**, **EXTERNALLY_DEPENDENT**, **UNVERIFIED**.

For each scoped claim/check, populate an evidence table with these columns:

| Claim / scope | Evidence label | Revision / network | Actual command or artifact and observed result | PASS / FAIL / NOT-RUN | Mock / limitation / next gate |
| --- | --- | --- | --- | --- | --- |

Report changed files, demonstrated behaviour, mocked behaviour and unresolved work separately. Redact secrets; missing evidence is OPEN. The current verified baseline is 457 engine smoke checks, 0 fail (429 smoke + 28 register-links, re-verified 2026-12-03 on the merged fix-audit-3 tree, tip `9a8c5477`; docs/engine-reproducibility.md); the older 130-check and 217-check figures are superseded. A successful build proves only its build scope; a tested mock proves only mock behaviour. Neither demonstrates real transaction handling or mainnet readiness.

The evidence table is the report: a claim without a row is a claim without evidence, and a row whose result is NOT-RUN is a claim that has not been checked. The baseline figures at the end of the paragraph are the reference the report is measured against — 457 engine smoke checks, 0 fail, at `9a8c5477` — and a report that claims a higher figure without a re-run is claiming a verification that never happened. The stop rules below say when to stop instead of reporting.

## Stop rules

- Stop the affected work when a required source, interface, approval, secret boundary or gate cannot be satisfied. State unsupported scope explicitly; do not fabricate substitutes or successful outcomes.
- Never claim a build, a test pass or mainnet readiness without scoped evidence.
- Never route mainnet use without separate approval. Approval does not replace applicable plan gates or mandatory real-funds gates; without approval, route the request as planning/documentation work only and do not execute mainnet use.

A stop is not a failure of the work — it is the work, done correctly. The builder's job is to produce a real, buildable project; when a required source, interface or approval is missing, the honest output is a stopped build with the gap stated, not a build that invents the missing piece. The repo-study input below is the last input to the build: patterns from sixty studied repositories, cited by source.

## Repo-study pattern input

- Before planning or implementing rebuild changes, please consult the repo-study application plan (`APPLY-PLAN.md`) and the lane `FINDINGS.md` files. The study covers 60 repositories, 381 patterns, and a 36-item application plan. (The plan used to be cited by an absolute path on a decommissioned machine; that path no longer exists — request the records rather than assuming access, per the bullet below.)
- For each adopted pattern, cite its source repository and supporting study entry.
- Explain any deferral of a relevant pattern or application-plan item.
- These records live outside this repo. If unavailable, request them rather than assuming access or contents.
