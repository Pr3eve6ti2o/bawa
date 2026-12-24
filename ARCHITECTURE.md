# Architecture

This is the code map for Bawa on the `main` line (base commit `5937f5d4`, 2026-12-07, main after the receive-fit merge; the live site serves the latest published build of this branch, see the dated change note below for the bundle; the map body was last re-verified at `5937f5d4` (2026-12-07, below); the token-gaps line is preserved as the `panel-rebuild/token-gaps` branch at `4668d8bd`). Read it alongside `README.md` and `CONTRIBUTING.md`.

After reading this file you will know where every part of the repository lives, which side of the trust boundary it sits on, what you may change there and what you must not, and where to look next for the detail behind each box. It is a map, not a manual: it names the component and its job, and points at the document that explains the component. If you need to change something, start from [Where to change what](#where-to-change-what) and follow the pointer; if you need to understand why something is shaped the way it is, start from the diagram and the invariants.

## Contents

- [Repository architecture](#repository-architecture)
- [Code map](#code-map)
 - [Root documents](#root-documents)
 - [`apps/web`](#appsweb)
 - [`apps/android`](#appsandroid)
 - [`tools/`](#tools)
 - [`registry/`](#registry)
 - [`scripts/`](#scripts)
 - [`packages/contracts`](#packagescontracts)
 - [`docs/`](#docs)
 - [`ai/`](#ai)
 - [Other top-level directories](#other-top-level-directories)
- [Architectural invariants](#architectural-invariants)
- [Boundaries and deliberate exclusions](#boundaries-and-deliberate-exclusions)
- [Where to change what](#where-to-change-what)
- [Change notes](#change-notes)

## Repository architecture

Branch state described here: `main`. The web wallet wires **95 chains** — curated chains plus expansion chains, all in `apps/web/src/wallet/chains.ts` in production; the 65-chain dataset is kept canonically in `apps/web/src/wallet/chains-expanded.ts` (`EXPANDED_CHAIN_COUNT = 65`; 45 EVM + 17 non-EVM (9 Cosmos-ecosystem + 8 other) + 3 OKX-reference: Cardano, Starknet, Kaspa). The registry lives in-tree at `registry/` (`capabilities.json` v4, 87 `chainSupport` keys) — see the chain diagram in `docs/12-chain-registry-and-assets/README.md` and the full 87-chain specification in `docs/CREATE-THIS-SPEC.md` §2.

The builder routes requests through `ai/` and selects from `registry/`. Build and check entry points live in `scripts/`. The starters under `apps/` are deployables; wallet generation and recovery are separate offline tools under `tools/`.

```mermaid
flowchart TB
    accTitle: Bawa wallet-builder repository architecture
    accDescr: ai/ classifies requests into twelve profiles. scripts/build-wallet.mjs selects only registry-defined stacks, then generates, verifies and reports. scripts/generate-project.mjs scaffolds generated/<profile-id>. apps/web alone consumes packages/contracts. Secrets never cross from offline generation or the web vault into watch-only or public network layers. Web broadcast is EVM-only behind the user's Send tap; Android has engine signing but no send flow and no broadcast.

    ai["ai/<br/>Request routing and prompts<br/>Classifies requests into 1 of 12 profiles"]
    registry["registry/<br/>Machine-readable JSON: profiles.json (12 profiles),<br/>capabilities.json (v4, 95 chains), engines.json, ui.json<br/>Builder selects from these; never invents a stack"]
    build["scripts/build-wallet.mjs<br/>One prompt: classify → generate → verify → report"]
    generate["scripts/generate-project.mjs<br/>Project scaffolding"]
    output["generated/&lt;profile-id&gt;<br/>Scaffolded project"]
    contracts["packages/contracts<br/>TypeScript contracts<br/>Consumed by apps/web only"]
    android["apps/android<br/>Kotlin + Compose; watch-only UI starter<br/>Steps 3–6 done: data layer, AAR, live balances/prices/history<br/>Engine signing, no send flow; no broadcast"]
    docs["docs/<br/>Guides 01–16 + mainnet docs + CREATE-THIS-SPEC"]

    subgraph secretBoundary["tools/ + apps/web vault — TRUST BOUNDARY<br/>Mnemonic, seed and private keys never enter apps/android or public network layers"]
        web["apps/web<br/>React 19 + Vite; 95 chains wired<br/>In-browser generation: Trust Wallet Core 4.11.1<br/>Vault: PBKDF2 + AES-GCM-256 in localStorage; optional auto-lock<br/>Offline signing (BTC/ETH/TRX/TON/SOL + 61 EVM); broadcast EVM-only<br/>broadcastSigned submits for EVM behind the Send tap (2026-11-29)"]

        subgraph offlineTools["tools/ — offline, TTY-gated"]
            hd["tools/hdwallet-gen<br/>Node; wallet-core 4.11.1<br/>derive.js, generate.js, compare.js,<br/>extended-key.js, derive-ton.js"]
            make["tools/make_wallet.py<br/>Python; bip-utils"]
            decrypt["tools/decrypt_seed.py<br/>Python; bip-utils"]
        end
    end

    ai --> build
    registry --> build
    build --> generate
    generate --> output
    contracts --> web
```

The trust boundary is the point of the diagram: everything inside the `secretBoundary` subgraph holds secrets; `apps/android` and the public network layers never receive them. The web wallet's component diagram (screens, state, vault, core, adapters) is in `docs/13-wallet-app-architecture/README.md`; the build flow (request → classify → plan → generate) is in `ai/request-routing.md`; chain support is in `docs/12-chain-registry-and-assets/README.md`.

Read the diagram in the order the arrows run: a request is classified by `ai/` into one of 12 profiles; `scripts/build-wallet.mjs` selects a stack from `registry/` (never an invented one), generates the project into `generated/<profile-id>`, verifies it and writes a JSON report. The two starters under `apps/` are the deployable outputs; the offline tools under `tools/` are where wallets are generated and recovered, behind a TTY gate, away from the network. The single arrow that matters most is the one that does not exist: no arrow carries a secret out of the boundary into `apps/android` or into any public network layer.

## Code map

Each section below names what lives in one part of the tree, what it does, and where its detail lives. The file counts are tracked files (`git ls-files`) at the base commit.

### Root documents

`README.md` is the front door. `CONTRIBUTING.md` covers contributing, `AGENTS.md` holds repository instructions, and `WALLET_BUILDER.md` describes builder routing.

`CHANGELOG.md` records changes, `SECURITY.md` is the security document, and the root `LICENSE` is MIT. Starter licenses are noted below.

### `apps/web`

The web starter is a deployable built with React 19, Vite and Tailwind. It is MIT-licensed and consumes the TypeScript contracts from `packages/contracts`. It performs in-browser wallet generation and recovery, read-only balances/history via adapters (balance on 66 chains, history on 30, BSC via NodeReal MegaNode, Base via the Ankr Advanced API multichain (both keyed, owner-provided 2026-12-04), Aptos via the Aptos Labs indexer, Starknet via Starkscan keyless JSON-RPC; the Etherscan V2 free tier still refuses chain 8453, so Base history is keyed, not keyless), prices via CoinGecko with CoinLore/Coinbase/DexScreener/TonAPI fallbacks (80 of 87 chains), and offline send signing, with Send broadcast EVM-only behind the user's explicit Send tap (owner order 2026-11-29; the first live mainnet send succeeded 2026-11-29, OP Mainnet; the non-EVM Send adapters do not broadcast (STON.fi swap orders broadcast to TON mainnet when the unverified paths are enabled)). Watch-only wallets show real balances on the dashboard and /assets (TRON falls back to the PublicNode RPC); /security offers change password (current verified by trial decrypt, vault re-encrypted); /wallets offers inline rename and per-account delete; an added token can be removed from its asset detail; asset charts retry with a Coinbase daily-candles fallback. The UI/UX next-phase programme landed at `0a1963f2` (2026-12-02): tokens and prices, live chart, swap panel, desktop shell, per-phrase API key on the Security page, Cryptomus-like payment pages. The 22 chains enabled by default are `DEFAULT_ENABLED_CHAINS` (`apps/web/src/wallet/tokens.ts:830`); a stored enabled-chains list wins over that default.

The receive-fit programme landed at `5937f5d4` (2026-12-07): the Receive screen was rebuilt so its content fits the viewport without excess scrolling — global footer hidden on Receive below desktop, main bottom padding 96 → 24 px on Receive, bottom nav fixed below 430 px on Receive, compact QR 160 → 120 px. The change is Receive-scoped: the global footer is not restyled site-wide, the nav is never cut or resized, and desktop is unchanged. Share fits at 1.00 viewports at 1280, 390 and 412 px widths.

### `apps/android`

The Android starter is a watch-only UI starter built with Kotlin, Compose and Material 3. It is Apache-2.0-licensed. Step 3 of the Android programme is done (commit `e20cee6`, 2026-11-28): the data layer exists over the Step 1 JSON export (`registry/chains.json` + `registry/tokens.json`) — chain registry, 174 RPCs, 23 tokens, Balance/History repositories and icon resolvers. Step 4 is done (commit `f9f312b`, 2026-11-28): Trust Wallet Core 4.8.4 AAR built from source + `:core` wired in (`apps/android/core/libs/wallet-core-4.8.4.aar`, `CoreWalletEngine.kt`, `TWC-AAR.md`), so `ENGINE_BINDING_AVAILABLE` is now `true` — on-device derivation is bound, not stubbed. Steps 5–6 are done (2026-12-01, Lane 1C): live balances, prices and history over keyless sources, on-device derivation behind the fixture gate (ran on-device on emulator AVD `p1c` and PASSED), Receive QR + scanner, SPL/Jetton token balances live — 381 unit tests (354 app + 27 core, counted first-hand at `dcbadaa0`, 2026-12-04; Gradle 381/381 ×2 at `77eea1c7`, UI/UX Redo 2 SG-02, 0 failures). Counting method: the count is the number of `@Test` annotations in `*.kt` files under `apps/android` (`grep -rho "@Test" apps/android --include="*.kt" | wc -l`); re-counted at `5937f5d4` in this lane, still 381, 354 app + 27 core across 32 files, and no file under `apps/android` changed between `5752aa86` and `5937f5d4`, so the Gradle executed-test counts per variant (354/354 + 27/27, 0 failures) stand. The Android toolchain runs on mild-elm (JDK 17, SDK with platforms android-34 + android-35; loud-stone is stopped). See `apps/android/README.md` and `apps/android/DATA-LAYER.md`.

It does not consume `packages/contracts` and does not perform offline wallet generation or recovery (wallets are created with the repo tools and imported by extended public key only).

### `tools/`

- `tools/hdwallet-gen` contains Node tools using `@trustwallet/wallet-core` 4.11.1: `derive.js`, `generate.js`, `compare.js`, `extended-key.js`, `derive-ton.js`, `derive-daemon.js` and `env-file.js`.
- `tools/make_wallet.py` and `tools/decrypt_seed.py` provide Python wallet generation and recovery using `cryptography` 51.0.1 and `bip-utils` 2.14.1.
- `tools/bawa_cli.py` is the launcher, with 5 options and `--route`.

Wallet generation and recovery here belong to the offline, TTY-gated side of the repository.

### `registry/`

Machine-readable JSON defines 12 wallet profiles, plus capability, engine and UI registries. `capabilities.json` (v4) covers 95 chains in `chainSupport`; its `coins` table holds 57 entries (53 prospective stubs, 4 with a slip44 coin type: scroll, smartchain, arbitrum, optimism). The validator (`scripts/validate-registry.mjs`) passes clean at this tip — 149 entries validated, exit 0, per the receive-fit gates at `5937f5d4` (2026-12-07); it was last re-run first-hand 2026-12-05 at `5752aa86` (docs-restructure): `OK: 10 files, 149 entries validated`, exit 0. `chainSupport` records 30 history chains and 66 balance chains; the drift this paragraph previously described (live 30 vs `chainSupport` 26 — bsc, base, aptos, starknet) was closed by the registry regeneration at `1f8bcb64` (docs-refresh-3, 2026-12-05).

These registries provide the builder's allowed choices. The builder selects from them; it never invents a stack.

### `scripts/`

Build, test and validation entry points live here:

`scripts/build-wallet.mjs`, `scripts/build-platforms.mjs`, `scripts/generate-project.mjs`, `scripts/validate-registry.mjs` and `scripts/quality-gates.mjs`.

scripts/setup.mjs no longer exists (removed 2026-12-02 as dead code; the Node-22 guard it once held now lives inline in `build-wallet.mjs`, `build-platforms.mjs` and `quality-gates.mjs` — keep all three in sync). scripts/run-test-suites.mjs is likewise gone.

### `packages/contracts`

`@bawa/contracts` is a TypeScript package consumed by `apps/web`.

It has one consumer today, not two. It is not a contract layer shared by the web and Android starters.

### `docs/`

`docs/` contains guides 01–16, the `web-wallet`, `android-wallet` and `mainnet` documentation, and the canonical guide `docs/CREATE-THIS-SPEC.md` (§0–§32) plus the design system `docs/DESIGN-SYSTEM.md`.

Decision records live in `docs/adr/` (11 ADRs + index); runbooks in `docs/runbooks/`; doc templates in `docs/templates/`; verification evidence in `docs/evidence/`; audit records in `docs/audits/`; preview screenshots in `docs/preview/`. The dated decision log is `docs/DECISIONS.md` (83 sections, §1–§83); the per-file doc inventory is `docs/inventory.md`.

Other named documents are `docs/CAPABILITY-MAP.md`, `docs/EXTERNAL-TOOLS.md` and the programme record (removed 2026-12-14).

### `ai/`

Request routing and prompts for the builder live here. Read them with `WALLET_BUILDER.md`; the available wallet, capability, engine and UI choices come from `registry/`.

### Other top-level directories

- `captcha/` (125 files) — a captcha challenge-solving toolkit: reference code plus a working runner (see `captcha/README.md`).
- `tests/` (41 files) — repo-root test suites (`tests/*.test.mjs`): the smoke + register-links suites behind the 457-check figure.
- `test/` (14 files) — Python test helpers (`test/differential_test.py`, `test/test_ecdsa_guard.py`).
- `.github/` (5 files) — CI workflows (`.github/workflows/ci.yml`).
- `styles/` (3 files) — Vale prose-lint styles (`styles/Bawa/`; see `docs/DOCUMENTATION.md`).
- `tasks/` (2 files) — working task notes (`tasks/plan.md`, `tasks/todo.md`).
- `templates/` (2 files) — upstream template records (two `UPSTREAM.md` files).
- `cdp-l7/` (1 file) — one programme record (`cdp-l7/LANE-7-REPORT.md`).
- `patches/` (1 file) — recorded dependency modifications, as replayable patches (see `patches/README.md`).

`generated/` is build output (scaffolded projects), not a tracked directory.

## Architectural invariants

An invariant is a rule that holds across the whole tree and that no single change may break. If a change would break one, the change is wrong, not the invariant. The invariants below are the ones this map is built on; `CONSTRAINTS.md` enforces them with commands.

### Derivation paths

| Asset | Path |
| --- | --- |
| BTC | `m/84'/0'/0'/0/i` |
| ETH | `m/44'/60'/0'/0/i` |
| TRX | `m/44'/195'/0'/0/i` |
| TON — generation-only | `m/44'/607'/0'` |

57 chains share the `m/44'/60'/0'/0/0` key (56 EVM chains plus Injective, which uses the same path but is Cosmos, not EVM) — see `docs/HOW-IT-WORKS.md`.

### Mnemonics, files and network behaviour

- **Mnemonic format:** BIP-39, 24 words, with an empty BIP-39 passphrase.
- **Secret permissions:** `secrets/` has mode `0700`; `seed.enc.json` has mode `0600`.
- **Broadcast:** Send broadcast is EVM only, behind the user's explicit Send tap (owner order 2026-11-29; the first live mainnet send succeeded 2026-11-29); the non-EVM Send adapters do not broadcast (STON.fi swap orders broadcast to TON mainnet when the unverified paths are enabled). Nothing auto-sends; signing stays offline.
- **Network direction:** mainnet-first in direction, testnet-safe in behaviour. Mainnet direction does not remove the broadcast rule above.
- **Fixtures:** published fixtures are public test vectors. Never fund them.

## Boundaries and deliberate exclusions

- **Offline secret handling:** wallet generation and recovery run offline and are TTY-gated. They do not run inside the online watch-only or payment layers.
- **Online public data:** the watch-only and payment layers are online and public-only. Secrets do not cross into them from generation or recovery. These sides never mix.
- **Builder choices:** the builder selects from registries, not from an invented stack.
- **Builder logs:** the builder never writes secrets to logs.
- **Contract consumption:** `packages/contracts` serves `apps/web` only today. Android is not a second consumer.

Each exclusion is deliberate, not an oversight. The Android starter has no vault design and no send flow because it is a watch-only UI starter; giving it one would be a new product decision, not a missing feature. The contracts package has one consumer because Android is Kotlin and cannot consume a TypeScript package; calling it shared would be a false claim about the architecture.

## Where to change what

| Change | Start here |
| --- | --- |
| Web starter | `apps/web` |
| Android starter | `apps/android` |
| TypeScript contracts used by web | `packages/contracts` and its consumer, `apps/web` |
| Derivation or offline generation/recovery | `tools/hdwallet-gen`, `tools/make_wallet.py`, `tools/decrypt_seed.py` |
| Launcher options or `--route` | `tools/bawa_cli.py` |
| Builder request routing or prompts | `ai/` and `WALLET_BUILDER.md` |
| Wallet profiles, capabilities, engines or UI choices | `registry/` |
| Build, tests or validation gates | `scripts/` |
| Guides, maps, audits or mainnet documentation | `docs/` |
| Entry, contribution or repository instructions | `README.md`, `CONTRIBUTING.md`, `AGENTS.md` |

Update this map when components, boundaries or invariants change—not for every implementation edit. A change that adds a component, moves a boundary or changes an invariant must update this file in the same change (`docs:affected`); a change that only edits an implementation inside an existing component does not need to touch it.

## Change notes

- 2026-12-07 (docs-rewrite, Lane W1): map re-verified section by section against main `5937f5d4`. Base commit moved to `5937f5d4`; the live site serves the `5937f5d4` build (`index-BXoaQnSf.js`, gh-pages `ef0d8003`, recorded by the receive-fit programme). Receive-fit paragraph added to the `apps/web` section (Receive-scoped chrome treatment, Share at 1.00 viewports at 1280/390/412). Android `@Test` count re-counted at `5937f5d4`, still 381 (354 app + 27 core across 32 files); no `apps/android` file changed between `5752aa86` and `5937f5d4`. Registry validator: 149 entries, exit 0, per the receive-fit gates at `5937f5d4`.
- 2026-12-05 (docs-restructure, Lane C): map re-verified section by section against main `5752aa86`. Base commit moved to `5752aa86`; the live site serves the `5752aa86` build (`index-CZ9fB8nh.js`, gh-pages `50df8683`, recorded by docs-refresh-3). Registry paragraph rewritten to the regenerated state: `chainSupport` records 30 history / 66 balance chains, validator `OK: 10 files, 149 entries validated` (re-run first-hand); the pre-regeneration drift note is retired. Tokens 22 → 23 (Starknet ETH); expansion breakdown corrected to 45 EVM + 17 non-EVM (9 Cosmos + 8 other); the default-22 mechanism named (`DEFAULT_ENABLED_CHAINS`, `tokens.ts:830`); the 10 undescribed top-level directories and the `adr/` / `runbooks/` / `templates/` / `evidence/` / `audits/` docs areas added to the map; short READMEs added for `apps/web/src/wallet/`, `adapters/` and `scripts/`. Android `@Test` counting method defined (381 = 354 app + 27 core across 32 files).
- 2026-12-04 (docs-followups): map re-verified section by section against main `dcbadaa0`. Base commit moved to `dcbadaa0`; the live site serves the `1ba17bac` build (`index-3mGo74Ci.js`, gh-pages `a66b816d`) — the Starknet poll republish, docs-only changes since. History I&V is now 30 chains (Aptos + Starknet + BSC + Base joined 2026-12-04; BSC via NodeReal MegaNode, Base via the Ankr Advanced API multichain); the registry still records 26 (validate-registry exits 1 on the drift — live 30 vs chainSupport 26, live-only bsc, base, aptos, starknet). Android tests now 381 (354 app + 27 core) at `77eea1c7`. The `4f9b33d9` base pin and the `index-C9wBy08H.js` live-bundle pin on line 3 are retired — the bundle hash failed check-live-claim (bundle hashes live only in dated bullets).
- 2026-12-04 (docs-refresh-2): main moved to `a3a9a246` (fix-audit-3, UI redo, fix-remainders and follow-ups landed); the live site serves `index-C9wBy08H.js` (gh-pages `e6c59778`). The map body was NOT re-verified at the new tip — it was last re-verified section by section at `4f9b33d9` (2026-12-02, below); a full re-verification at `a3a9a246` is still owed. History I&V is now 28 chains (Aptos + Starknet joined 2026-12-04; BSC/Base stay excluded); the registry still records 26.
- 2026-12-02 (fix-audit-3 Lane E, 1E-F61): map RESTORED and re-verified section by section against main `4f9b33d9`. The map body had been missing since merge `4459fef4` (docs-currency Lane B into token-gaps, 2026-11-29), which deleted 160 lines — both parents carried full maps (162/163 lines) and the merge resolution dropped the body unnoticed; the `2b93b609` base update then edited the 5-line stub. Restored from the token-gaps side of that merge (`7c28226e`, 163 lines; the docs-currency side `4addf11f` differed only in the base line and one change-note bullet). Re-verified at `4f9b33d9`: 12 profiles (was 8); EVM broadcast live since 2026-11-29, non-EVM still blocked (was "broadcast disabled"); Android Steps 5–6 done, 318 tests, toolchain on mild-elm (was "Steps 5–6 not started", loud-stone); history 26 chains with Base + bsc blocked (was 18); validator "OK: 8 files, 146 entries validated" (was "4 files, 33 entries"); `setup.mjs` and `run-test-suites.mjs` gone; CREATE-THIS-SPEC §0–§32 (was §0–§19); live site `4f9b33d9` / `index-BNPSPtru.js` (gh-pages `ba312f8f`). The 2026-11-29 "remaining gap" note is closed by this re-verification. Base moved from `0b787f8` (token-gaps) to main `4f9b33d9`.
- 2026-11-29 (docs-currency Lane A): base commit moved to the token-gaps tip `bcf180e` — fix-all programme (`358675b` import-local fix, `f10eee0` README live-claim unpin + `scripts/check-live-claim.mjs`, OKX lane B + WalletConnect lane C branches deleted); live site serves `index-G8M1DjxZ.js` (gh-pages `1a6c21a`, root 200, asset 200, verified first-hand); web gates at `bcf180e` (vitest 3,479 passed + 5 skipped, 130 files; total JS 4,536,948 / 6,000,000). Guide figures and file:line citations re-traced to this tip (CREATE-THIS-SPEC.md §21).
- 2026-11-28 (docs audit, Lane A): base commit moved to the token-gaps tip `ceade79` — honest remains (`ff63077` BSC third RPC, `3db591e` dashboard 43 linked rows, `1253bf6` BNB header icon, `98f6ad9` + `ceade79` docs); live site republished from this tip (gh-pages `c0cf697`, serving `index-Brm7r34g.js`, root 200); web gates at `1253bf6` (vitest 3,429 passed + 5 skipped, 129 files; total JS 4,509,662 / 6,000,000). Android Step 4 done (`f9f312b`, AAR in-tree, `ENGINE_BINDING_AVAILABLE` now `true`); the spec is now §0–§19.
- 2026-11-28 (Lane C, README-preview lane): base commit moved to the token-gaps tip `7f24ef1` — fix programme (`f77b803`–`4adbd30`: change password, remove token, Activity switcher, wallets rename/delete, chart retry + Coinbase fallback, watch-only balances + TRON fallback, Gnosis history), mobile-overflow fix (`aea4b58`) and Receive QR-card redesign (`fec71be`); history coverage 17 -> 18 chains (Gnosis via gnosisscan.io); Android Step 4 done (`f9f312b`, AAR in-tree, `ENGINE_BINDING_AVAILABLE` now `true`); web gates re-verified first-hand on loud-stone (Node 22): build PASS, total JS 4,509,097 / 6,000,000, vitest 3,416 passed + 5 skipped (129 files, 0 failures). Live site still serves `734cfef` until this tip is republished.
- 2026-11-28 (docs-currency Lane A): base commit moved to the token-gaps tip `734cfef`; Android Step 3 done (data layer, `e20cee6`), Step 4 running (owner-authorised, not done); web gates re-verified (vitest 3,351 passed + 5 skipped, bundle 4,482,622 / 6,000,000).
- 2026-11-27 (docs-currency Lane 2): base commit moved to the token-gaps tip; registry validator now passes (exit 0, fixed at `2a0fa75`); Android JSON export exists and the toolchain builds the app — steps 3–6 blocked, not the toolchain; `broadcastSigned` returns `{ status: 'disabled' }` (this file already said so — the spec's "throws" wording was the wrong one).
- 2026-11-26 (guide-update pass, `panel-rebuild/guide-update`): rewritten to the 87-chain token-gaps tree (`7a170f4`); 8 profiles; registry in-tree with its validator failure honestly stated; Android starter described as a watch-only UI starter with the §2.6 data gap; web box lists the 87-chain wiring, balances/history coverage and the price fallbacks.
- 2026-11-20 (Lane D, repo-organisation programme; merged into
 `panel-rebuild/adopt-proper` by Lane B): added the repository
 architecture diagram; fixed the stale "on `feature/ai-wallet-builder`"
 branch line; added pointers to the web-wallet component diagram, the build
 flow diagram and the chain diagram. No component, boundary or invariant
 changed.
