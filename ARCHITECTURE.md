# Architecture

This is the code map for Bawa on the `main` line (body last re-verified 2026-12-07 at `5937f5d4`). Read it alongside `README.md` and `CONTRIBUTING.md`.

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

## Repository architecture

Branch state described here: `main`. The web wallet wires **95 chains** — curated chains plus expansion chains, all in `apps/web/src/wallet/chains.ts` in production; the 73-chain expansion dataset is kept canonically in `apps/web/src/wallet/chains-expanded.ts` (`EXPANDED_CHAIN_COUNT = 73`). The registry lives in-tree at `registry/` (`capabilities.json` v4, 95 `chainSupport` keys) — see the chain diagram in `docs/12-chain-registry-and-assets/README.md` and the chain specification in `docs/CREATE-THIS-SPEC.md` §2.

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
        web["apps/web<br/>React 19 + Vite; 95 chains wired<br/>In-browser generation: Trust Wallet Core 4.11.1<br/>Vault: PBKDF2 + AES-GCM-256 in localStorage; optional auto-lock<br/>Offline signing (BTC/ETH/TRX/TON/SOL + 65 EVM); broadcast EVM-only<br/>broadcastSigned submits for EVM behind the Send tap (2026-11-29)"]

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

The web starter is a deployable built with React 19, Vite and Tailwind. It is MIT-licensed and consumes the TypeScript contracts from `packages/contracts`. It performs in-browser wallet generation and recovery, read-only balances/history via adapters (balances and history per the registry counts in the root README; BSC via NodeReal MegaNode, Base via the Ankr Advanced API multichain (both keyed, owner-provided 2026-12-04), Aptos via the Aptos Labs indexer, Starknet via Starkscan keyless JSON-RPC; the Etherscan V2 free tier still refuses chain 8453, so Base history is keyed, not keyless), prices via CoinGecko with CoinLore/Coinbase/DexScreener/TonAPI fallbacks, and offline send signing, with Send broadcast EVM-only behind the user's explicit Send tap (owner order 2026-11-29; the first live mainnet send succeeded 2026-11-29, OP Mainnet; the non-EVM Send adapters do not broadcast (STON.fi swap orders broadcast to TON mainnet when the unverified paths are enabled)). Watch-only wallets show real balances on the dashboard and /assets (TRON falls back to the PublicNode RPC); /security offers change password (current verified by trial decrypt, vault re-encrypted); /wallets offers inline rename and per-account delete; an added token can be removed from its asset detail; asset charts retry with a Coinbase daily-candles fallback. The UI/UX next-phase programme landed at `0a1963f2` (2026-12-02): tokens and prices, live chart, swap panel, desktop shell, per-phrase API key on the Security page, Cryptomus-like payment pages. The 22 chains enabled by default are `DEFAULT_ENABLED_CHAINS` (`apps/web/src/wallet/tokens.ts:830`); a stored enabled-chains list wins over that default.

At `5937f5d4` (2026-12-07) the Receive screen was rebuilt to reduce scrolling: global footer hidden on Receive below desktop, main bottom padding 96 → 24 px on Receive, bottom nav fixed below 430 px on Receive, compact QR 160 → 120 px. The change is Receive-scoped: the global footer is not restyled site-wide, the nav is never cut or resized, and desktop is unchanged. Share fits at 1.00 viewports at 1280, 390 and 412 px widths.

### `apps/android`

The Android starter is a watch-only UI starter built with Kotlin, Compose and Material 3. Its UI layer is built on the Tether WDK Starter Kotlin foundation (Apache-2.0 upstream; see `templates/android/UPSTREAM.md`); there is no licence file under `apps/android/`. Step 3 of the Android programme is done (commit `e20cee6`, 2026-11-28): the data layer exists over the Step 1 JSON export (`registry/chains.json` + `registry/tokens.json`) — chain registry, 174 RPCs, 22 tokens, Balance/History repositories and icon resolvers. Step 4 is done (commit `f9f312b`, 2026-11-28): Trust Wallet Core 4.8.4 AAR built from source + `:core` wired in (`apps/android/core/libs/wallet-core-4.8.4.aar`, CoreWalletEngine.kt (starter-era, removed 2026-12-24), `TWC-AAR.md`), so `ENGINE_BINDING_AVAILABLE` is now `true` — on-device derivation is bound, not stubbed. Steps 5–6 are done (2026-12-01, Lane 1C): live balances, prices and history over keyless sources, on-device derivation behind the fixture gate (ran on-device on emulator AVD `p1c` and PASSED), Receive QR + scanner, SPL/Jetton token balances live — 381 unit tests (354 app + 27 core, counted first-hand at `dcbadaa0`, 2026-12-04; Gradle 381/381 ×2 at `77eea1c7`, UI/UX Redo 2 SG-02, 0 failures). Counting method: the count is the number of `@Test` annotations in `*.kt` files under `apps/android` (`grep -rho "@Test" apps/android --include="*.kt" | wc -l`); re-counted at `5937f5d4` in this lane, still 381, 354 app + 27 core across 32 files, and no file under `apps/android` changed between `5752aa86` and `5937f5d4`, so the Gradle executed-test counts per variant (354/354 + 27/27, 0 failures) stand. The Android toolchain runs on the build VM (JDK 17, SDK with platforms android-34 + android-35; loud-stone is stopped). See `apps/android/README.md` and apps/android/DATA-LAYER.md (starter-era, removed 2026-12-24).

It does not consume `packages/contracts` and does not perform offline wallet generation or recovery (wallets are created with the repo tools and imported by extended public key only).

### `tools/`

- `tools/hdwallet-gen` contains Node tools using `@trustwallet/wallet-core` 4.11.1: `derive.js`, `generate.js`, `compare.js`, `extended-key.js`, `derive-ton.js`, `derive-daemon.js` and `env-file.js`.
- `tools/make_wallet.py` and `tools/decrypt_seed.py` provide Python wallet generation and recovery using `cryptography` 51.0.1 and `bip-utils` 2.14.1.
- `tools/bawa_cli.py` is the launcher, with 5 options and `--route`.

Wallet generation and recovery here belong to the offline, TTY-gated side of the repository.

### `registry/`

Machine-readable JSON defines 12 wallet profiles, plus capability, engine and UI registries. `capabilities.json` (v4) covers 95 chains in `chainSupport`; its `coins` table holds 57 entries (53 prospective stubs, 4 with a slip44 coin type: scroll, smartchain, arbitrum, optimism). The validator (`scripts/validate-registry.mjs`) passes clean at this tip — 149 entries validated, exit 0, per the receive-fit gates at `5937f5d4` (2026-12-07); it was last re-run first-hand 2026-12-05 at `5752aa86` (docs-restructure): `OK: 10 files, 149 entries validated`, exit 0. Current per-operation counts are in the root README and `registry/capabilities.json`.

These registries provide the builder's allowed choices. The builder selects from them; it never invents a stack.

### `scripts/`

Build, test and validation entry points live here:

`scripts/build-wallet.mjs`, `scripts/build-platforms.mjs`, `scripts/generate-project.mjs`, `scripts/validate-registry.mjs` and `scripts/quality-gates.mjs`.

The Node 22 guard is inline in `build-wallet.mjs`, `build-platforms.mjs` and `quality-gates.mjs`. Keep all three in sync.

### `packages/contracts`

`@bawa/contracts` is a TypeScript package consumed by `apps/web`.

It has one consumer today, not two. It is not a contract layer shared by the web and Android starters.

### `docs/`

`docs/` contains guides 01–16, the `web-wallet`, `android-wallet` and `mainnet` documentation, and the canonical guide `docs/CREATE-THIS-SPEC.md` plus the design system `docs/DESIGN-SYSTEM.md`.

Decision records live in `docs/adr/` (11 ADRs + index); runbooks in `docs/runbooks/`; doc templates in `docs/templates/`; verification evidence in `docs/evidence/`; audit records in `docs/audits/`; preview screenshots in `docs/preview/`. The dated decision log is `docs/DECISIONS.md`; the per-file doc inventory is `docs/inventory.md`.

Other named documents are `docs/CAPABILITY-MAP.md` and `docs/EXTERNAL-TOOLS.md`.

### `ai/`

Request routing and prompts for the builder live here. Read them with `WALLET_BUILDER.md`; the available wallet, capability, engine and UI choices come from `registry/`.

### Other top-level directories

- `captcha/` (125 files) — a captcha challenge-solving toolkit: reference code plus a working runner (see `captcha/README.md`).
- `tests/` (41 files) — repo-root Node test suites (`tests/*.test.mjs`).
- `test/` (14 files) — Python test helpers (`test/differential_test.py`, `test/test_ecdsa_guard.py`).
- `.github/` (5 files) — CI workflows (`.github/workflows/ci.yml`).
- `styles/` (3 files) — Vale prose-lint styles (`styles/Bawa/`; see `docs/DOCUMENTATION.md`).
- `tasks/` (2 files) — working task notes (`tasks/plan.md`, `tasks/todo.md`).
- `templates/` (2 files) — upstream template records (two `UPSTREAM.md` files).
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
