# Bawa

[![CI build status for main](https://github.com/Pr3eve6ti2o/bawa/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Pr3eve6ti2o/bawa/actions/workflows/ci.yml?query=branch%3Amain)
[![MIT licence](https://img.shields.io/github/license/Pr3eve6ti2o/bawa)](LICENSE)
[![GitHub stars](https://img.shields.io/github/stars/Pr3eve6ti2o/bawa?style=social)](https://github.com/Pr3eve6ti2o/bawa)
[![GitHub forks](https://img.shields.io/github/forks/Pr3eve6ti2o/bawa?style=social)](https://github.com/Pr3eve6ti2o/bawa/fork)
[![Last commit](https://img.shields.io/github/last-commit/Pr3eve6ti2o/bawa/main)](https://github.com/Pr3eve6ti2o/bawa/commits/main)
[![Live demo](https://img.shields.io/badge/demo-live-brightgreen)](https://pr3eve6ti2o.github.io/bawa)

**One plain request in, a real, buildable wallet project out.**

![Bawa architecture: purpose, HD core, vault, providers, outputs, send flow and storage](docs/diagrams/architecture.svg)

![One phrase, one account, 87 chains](docs/diagrams/explainer.svg)

How it fits together — the full box-by-box trace is in [How Bawa works](docs/HOW-IT-WORKS.md).

**[Try the example wallet live](https://pr3eve6ti2o.github.io/bawa)** — no install, no clone. It serves the latest build of this branch.

**87 chains** in the example wallet (22 enabled by default) · **168 chains** in the guide · **22 default tokens** · **455 checks** passing in a clean clone · **first live mainnet send succeeded 2026-11-29** — EVM broadcast via the single Send tap, never auto-send.

## Showcase

Real screenshots of the example web wallet running from this branch, taken with a fresh unfunded test wallet (zero balances, live prices). Desktop shots are 1280 px, mobile shots are 390 px. Both shots show the dashboard, the wallet homepage.

Every key screen of the wallet, desktop (1280 px) and mobile (390 px), shot 2026-12-01 from the live site serving the `41091d58` build (`index-BS8f8g4v.js`) — the build with the 12h programme + Phase 11 fixes. The live demo always serves the latest published build of this branch. The Receive shots here show Ethereum; the BNB QR card, with the real BNB header icon, is in `docs/preview/lane4-bnb-header/`. All shots use a fresh unfunded test wallet (zero balances, live prices); each Receive QR code encodes its own disposable wallet's address. No screen scrolls sideways at either width.

<!-- To extend this grid, add a cell to a table below: one image per cell, width="100%" on every image so each shot scales to its cell and the grid fits any viewport. Desktop and mobile shots live in separate grids because they are different shapes — mixing them in one row leaves a tall empty space under the desktop shot. Do not use a fixed height on the images — a fixed height forces the table wider than a phone. -->

### Desktop (1280 px)

<table width="100%">
  <tr>
    <td width="50%"><strong>Dashboard</strong><br><img src="docs/images/web-wallet-dashboard-desktop.png" alt="Dashboard of the Bawa web wallet on desktop" width="100%"></td>
    <td width="50%"><strong>Home</strong><br><img src="docs/preview/home-desktop.png" alt="Home dashboard of the Bawa web wallet on desktop" width="100%"></td>
  </tr>
  <tr>
    <td width="50%"><strong>Assets</strong><br><img src="docs/preview/assets-desktop.png" alt="Assets list of the Bawa web wallet on desktop" width="100%"></td>
    <td width="50%"><strong>Receive</strong><br><img src="docs/preview/receive-desktop.png" alt="Receive QR card of the Bawa web wallet on desktop" width="100%"></td>
  </tr>
  <tr>
    <td width="50%"><strong>Send</strong><br><img src="docs/preview/send-desktop.png" alt="Send flow of the Bawa web wallet on desktop" width="100%"></td>
    <td width="50%"><strong>Swap</strong><br><img src="docs/preview/swap-desktop.png" alt="Swap screen of the Bawa web wallet on desktop" width="100%"></td>
  </tr>
  <tr>
    <td width="50%"><strong>Add Token</strong><br><img src="docs/preview/add-token-desktop.png" alt="Add Token dialog of the Bawa web wallet on desktop" width="100%"></td>
    <td width="50%"><strong>Wallets</strong><br><img src="docs/preview/wallets-desktop.png" alt="Wallet management of the Bawa web wallet on desktop" width="100%"></td>
  </tr>
  <tr>
    <td width="50%"><strong>Security</strong><br><img src="docs/preview/security-desktop.png" alt="Security settings of the Bawa web wallet on desktop" width="100%"></td>
    <td width="50%"><strong>Activity</strong><br><img src="docs/preview/activity-desktop.png" alt="Activity history of the Bawa web wallet on desktop" width="100%"></td>
  </tr>
</table>

### Mobile (390 px)

<table width="100%">
  <tr>
    <td width="50%"><strong>Dashboard</strong><br><img src="docs/images/web-wallet-dashboard-mobile.png" alt="Dashboard of the Bawa web wallet on mobile" width="100%"></td>
    <td width="50%"><strong>Home</strong><br><img src="docs/preview/home-mobile.png" alt="Home dashboard of the Bawa web wallet on mobile" width="100%"></td>
  </tr>
  <tr>
    <td width="50%"><strong>Assets</strong><br><img src="docs/preview/assets-mobile.png" alt="Assets list of the Bawa web wallet on mobile" width="100%"></td>
    <td width="50%"><strong>Receive</strong><br><img src="docs/preview/receive-mobile.png" alt="Receive QR card of the Bawa web wallet on mobile" width="100%"></td>
  </tr>
  <tr>
    <td width="50%"><strong>Send</strong><br><img src="docs/preview/send-mobile.png" alt="Send flow of the Bawa web wallet on mobile" width="100%"></td>
    <td width="50%"><strong>Swap</strong><br><img src="docs/preview/swap-mobile.png" alt="Swap screen of the Bawa web wallet on mobile" width="100%"></td>
  </tr>
  <tr>
    <td width="50%"><strong>Add Token</strong><br><img src="docs/preview/add-token-mobile.png" alt="Add Token dialog of the Bawa web wallet on mobile" width="100%"></td>
    <td width="50%"><strong>Wallets</strong><br><img src="docs/preview/wallets-mobile.png" alt="Wallet management of the Bawa web wallet on mobile" width="100%"></td>
  </tr>
  <tr>
    <td width="50%"><strong>Security</strong><br><img src="docs/preview/security-mobile.png" alt="Security settings of the Bawa web wallet on mobile" width="100%"></td>
    <td width="50%"><strong>Activity</strong><br><img src="docs/preview/activity-mobile.png" alt="Activity history of the Bawa web wallet on mobile" width="100%"></td>
  </tr>
</table>

Home is the portfolio dashboard with one-tap Copy on the address. Assets lists every token with live price and 24h change. Receive is the redesigned flat QR card (Ethereum here — pick any chain, then any token). Send is a single tap — review, then Send signs offline and broadcasts on EVM chains. Swap executes: quotes, approval, signing, broadcast and confirmation. Add Token adds by contract address, verified by contract address, with a pre-add preview. Wallets renames accounts and deletes per-account. Security holds auto-lock, backup and the password form. Activity is the wallet-switchable transaction history.

### Create your own

Prefer to build one yourself? Follow [Create the example web wallet](docs/CREATE-EXAMPLE-WALLET.md) — or run it straight from a terminal:

```sh
git clone --branch main https://github.com/Pr3eve6ti2o/bawa.git
cd bawa
cd apps/web
npm ci
npm run build
npm run preview
```

Then open <http://localhost:4173>. No account, no API key, no funds needed — everything runs locally. Sending works on EVM chains via the single Send tap (never auto-send); non-EVM chains cannot broadcast.

Bawa is an open-source reference for HD-wallet workflows and an AI Wallet Builder. Give it one plain request — "Create a Web wallet" — and it produces a real project from resources that actually exist: real derivation, real balances and prices from public endpoints, no invented figures, no fake money. The example wallet can send on EVM chains via the single Send tap — the first live mainnet send succeeded 2026-11-29; non-EVM chains cannot broadcast, and nothing auto-sends. It is written for two readers: a developer — or an AI agent — building a wallet from scratch, and anyone who wants to understand how a self-custodial wallet actually works. If you want a wallet to hold funds, this is not it — see [If you want a wallet to use](#if-you-want-a-wallet-to-use). Unlike a generated wallet tutorial, every step resolves to something real — a file in this repo, an entry in the registry, or a public endpoint. Nothing in the guide is a placeholder. What it cannot do is stated as plainly as what it can: the [mainnet gap assessment](docs/archive/mainnet-gap-assessment.md) and [Security and honest limits](#security-and-honest-limits) list the gaps instead of hiding them.

**Ask yourself:**

1. Where do your wallet's keys live — on your machine, or on someone else's server?
2. Where does each balance come from — a real public endpoint, or a number something made up?
3. Could your wallet send funds without you meaning it to?

Bawa exists so you can answer all three from the code, not from a promise. Keys are generated and held locally in the browser. Balances and prices come from public read-only endpoints. Broadcast is EVM-only and only on your explicit Send tap, so the example wallet cannot send funds without you meaning it to.

- **Self-custodial by construction.** Keys are generated and held locally in the browser; your recovery phrase never leaves your machine. See [How Bawa works](docs/HOW-IT-WORKS.md).
- **Real data only.** Balances and prices come from public read-only endpoints. When a provider cannot be reached, a balance shows as unavailable — never as an invented figure. See [Chain support](#chain-support).
- **87 chains out of the box, 168 in the guide.** The example wallet ships with 87 chains (22 enabled by default) and 22 default tokens. The guide covers the full Trust Wallet Core registry of 168 chains. See [Chain support](#chain-support).
- **Built on Trust Wallet Core 4.9.3.** The wallet engine is Trust Wallet Core as WebAssembly, loaded by a React 19 + Vite + Tailwind web starter and a Kotlin + Compose + Material 3 Android starter. See [Configuration](#configuration).

> If Bawa helped you, please give it a star. ⭐ It costs nothing, it tells other builders this reference is worth their time, and it is the simplest way to support an open-source project maintained by one person. Thank you.

If you arrived looking for a wallet to hold funds, read [If you want a wallet to use](#if-you-want-a-wallet-to-use) first. Bawa is builder material, not a wallet product.

## Quickstart

Install Node **22** (`22.23.4` verified) and Python **3.12+**. For the Android starter, also install **JDK 17** and **Android SDK 35**.

```sh
git clone --branch main https://github.com/Pr3eve6ti2o/bawa.git
cd bawa
```

Start the one-prompt workflow from the repo root:

```sh
node scripts/build-wallet.mjs "Create a Web wallet"
```

Replace the Web request with a multi-chain request for those targets. There is no one-prompt Android create: the Android starter is watch-only and cannot create a wallet on-device, so `build-wallet` rejects Android create requests at the planner (`create: NOT_SUPPORTED` in `registry/profiles.json`). Scaffold the Android starter explicitly with `node scripts/generate-project.mjs android-wallet` — see [Sample requests](docs/sample-requests.md). Or use the menu launcher:

```sh
python3 tools/bawa_cli.py
```

To run the example web wallet directly, follow [Create the example web wallet](docs/CREATE-EXAMPLE-WALLET.md): `cd apps/web && npm ci && npm run build && npm run preview`.

Then open `http://localhost:4173`. You should see the Welcome screen, with Create, Import, and watch-only options.

Check the generator from the repo root:

```sh
cd tools/hdwallet-gen && npm ci && npm test
```

**Verified expected result:** in a clean clone of this branch, exit `0`, `455` checks pass, `0` fail. The output includes:

```text
All register-links checks passed
```

## The example web wallet

The web wallet in `apps/web` is a fully functional example wallet built using this guide. It runs entirely in the browser: create or import a wallet, add a watch-only wallet, and see real balances. It can send on EVM chains via the single Send tap (never auto-send); non-EVM chains cannot broadcast.

- Create, import (24/25 words) and watch-only wallets; multiple accounts from one phrase; bulk account creation. Accounts can be renamed inline on /wallets, and any account except the last can be deleted (deleting the current account moves to the first remaining).
- 22 native assets plus 22 default tokens (44 rows), with live prices and 24h change on every row. Watch-only wallets show real balances on the dashboard and /assets too, with a TRON fallback to the PublicNode RPC; a row whose balance cannot be checked stays visible with its honest error instead of vanishing.
- The dashboard hero shows the wallet's primary address with a one-tap Copy button (flips to "Copied!" for 2 s).
- Receive with a QR card — three QR modes (address, payment request, share link) and seven card templates — plus copy and share. The card is flat and hairline now, not wobbly-bordered paper.
- Add Token adds a token by contract address, and can enable any of the 87 chains. An added token can be removed again from its asset detail (two taps).
- Send is a single tap: review, then Send signs offline and broadcasts on EVM chains. Non-EVM chains cannot broadcast.
- Security holds auto-lock (off by default, with a duration) and change password: the current password is verified by trial decrypt, the vault is re-encrypted, and the old password stops working.
- Activity is the wallet-switchable transaction history with counted progress ("Checked N of 27 chains…") and auto-retry on /track. Asset price charts retry and fall back to Coinbase daily candles. History now covers 27 chains — the 9 Blockscout v2 chains joined in Phase 1 (2026-12-01); bsc, opbnb, metis, fantom, mode and hemi are still balance-only and need a keyed source (see [docs/DECISIONS.md](docs/DECISIONS.md)).
- Buy lists Ramp, MoonPay, Onramper, Banxa, Transak, Mercuryo and Coinbase on Receive — but none is set up yet, and each row says so plainly; no provider key has been configured. Swap executes: LI.FI + Velora quotes, exact-amount approval, offline signing, broadcast and confirmation (STON.fi for TON).

To run it, follow [docs/CREATE-EXAMPLE-WALLET.md](docs/CREATE-EXAMPLE-WALLET.md). To understand how it fits together, read [How Bawa works](docs/HOW-IT-WORKS.md) — two Mermaid diagrams (how it starts, what it can do), each box traced to a real file.

## What Bawa has produced

One prompt in, a real project out — the builder routes the request to a starter, and the starter is a complete project, not a sketch.

- **Web starter** (`apps/web`) — React 19 + Vite + Tailwind; MIT. The example wallet in this repo is built from it.
- **Android starter** (`apps/android`) — Kotlin + Compose + Material 3; Apache-2.0.
- **Machine-readable registries** (`registry/`) — capabilities, engines, profiles, and UI, so a builder (human or agent) works from data, not from prose.

If you build something with Bawa, tell us — open an issue and it will be listed here.

## Chain support

The example wallet supports **87 chains**: btc, eth, trx, ton, sol, bsc, matic, arb, op, base, avax, ltc, doge, gnosis, celo, linea, mantle, scroll, opbnb, metis, aurora, fantom, zksync, cronos, kava, filecoin, zora, mode, fraxtal, berachain, sei, arbnova, worldchain, manta, unichain, ink, abstract, soneium, apechain, sonic, hyperevm, monad, ronin, immutable, fuse, velas, syscoin, theta, iotex, xlayer, boba, taiko, astar, telos, conflux, core, songbird, rootstock, pulsechain, xdc, chiliz, etc, flare, zetachain, hemi, bob, flowevm, cosmos, osmosis, xrp, stellar, polkadot, near, aptos, tezos, algorand, hedera, injective, celestia, dydx, seicosmos, axelar, noble, juno, cardano, kaspa, starknet. Twenty-two are enabled by default (the curated set: btc, eth, trx, ton, sol, bsc, matic, arb, op, base, avax, ltc, doge, gnosis, celo, linea, mantle, scroll, opbnb, metis, aurora, fantom); the other 65 are reachable via Add Token. The list is `SUPPORTED_CHAINS` in `apps/web/src/wallet/chains.ts` and `chainSupport` in `registry/capabilities.json`.

Do not confuse that number with the guide's number. The guide covers the full Trust Wallet Core registry of **168 chains**. The example wallet supports 87 of them, 22 enabled by default. Add Token adds more tokens by contract address and can enable any of the 87 chains; a chain outside the 87 cannot be added from the wallet, it needs a change to the registry first.

Network operations are verified for btc, eth, trx, ton only. The other 83 chains are not network-verified; see the [docs index](docs/index.md) for the per-chain status.

## How it works

The guide (`docs/`, sixteen sections, plus the machine-readable `registry/`) tells a person — or an AI agent — how to build a complete wallet from resources that actually exist. The example web wallet (`apps/web/`) is the working proof of that guide. The builder (`scripts/build-wallet.mjs`, `tools/bawa_cli.py`) routes one plain request to the right starter and build steps.

[How Bawa works](docs/HOW-IT-WORKS.md) explains it in plain terms, with two Mermaid diagrams kept as text in the Markdown file — not images — so they stay in step with the code. The full step-by-step version is [Create the example web wallet](docs/CREATE-EXAMPLE-WALLET.md).

## Documentation

The single entry point for Bawa documentation is [docs/index.md](docs/index.md).

| You need | Read |
| --- | --- |
| Full manual | [docs/README-FULL.md](docs/README-FULL.md) — the previous 1,321-line README (82,055 bytes), substantially reworked from the e3b65fb8 root README — not a verbatim copy |
| Guide map | [docs/README.md](docs/README.md) |
| Docs index | [docs/index.md](docs/index.md) |
| How it works | [docs/HOW-IT-WORKS.md](docs/HOW-IT-WORKS.md) |
| Create the example wallet | [docs/CREATE-EXAMPLE-WALLET.md](docs/CREATE-EXAMPLE-WALLET.md) |
| Builder routing | [WALLET_BUILDER.md](WALLET_BUILDER.md) |
| Repository instructions | [AGENTS.md](AGENTS.md) |
| Capability map | [docs/CAPABILITY-MAP.md](docs/CAPABILITY-MAP.md) |
| Wallet lifecycle | [docs/wallet-lifecycle.md](docs/wallet-lifecycle.md) |
| Security | [SECURITY.md](SECURITY.md) |
| Changelog | [CHANGELOG.md](CHANGELOG.md) |
| Licence | [LICENSE](LICENSE) |

## Configuration

| Item | Value or command |
| --- | --- |
| Builder request | `"Create a Web wallet"`; use a multi-chain request for those targets. Android has no one-prompt create — scaffold it with `node scripts/generate-project.mjs android-wallet` (see [Sample requests](docs/sample-requests.md)) |
| Menu launcher | `python3 tools/bawa_cli.py` |
| Routed launcher | `python3 tools/bawa_cli.py --route "Create a Web wallet"` |
| Wallet engine | `@trustwallet/wallet-core` `4.9.3` |
| Web starter libraries | Dependencies: `@scure/bip39` `2.4.0`; devDependencies (test oracles): `bip39` `3.1.2` (bitcoinjs/bip39), `decimal.js` `10.6.0`, `mnemonic-words` `2.0.0`. (`dinero.js` was removed by the token-verify programme; `decimal.js` is the differential-test oracle for the BigInt `decimal.ts`.) Python requirement: `mnemonic==0.21` (trezor/python-mnemonic). See ADR-0005. |

Use the starters:

- [Web starter](WALLET_BUILDER.md): `apps/web` — React 19 + Vite + Tailwind; MIT.
- [Android starter](WALLET_BUILDER.md): `apps/android` — Kotlin + Compose + Material 3; Apache-2.0.

![Bawa Balanced UI direction for builder output](docs/ui-ux-assets/direction-04-bawa-balanced.png)

*Bawa Balanced UI direction for builder output — not a screenshot of the running starter.*

Design direction (owner decision, 2026-11-27): style B — polished financial style everywhere, illustration only for brand moments (the QR share-card templates, the Welcome illustration), with a tiny fraction of the paper/comic theme kept. The build live on GitHub Pages is always the latest published build of this branch. The design system ([docs/DESIGN-SYSTEM.md](docs/DESIGN-SYSTEM.md)) was rewritten to style B alongside it.

## Security and honest limits

Use Bawa as a reference for [HD-wallet workflows](docs/README-FULL.md) and as a [builder](WALLET_BUILDER.md) that turns one plain request into a real, buildable project. It is **not** a hosted wallet, custody service, or exchange.

- Mainnet send/broadcast is implemented for EVM chains only (single Send tap, never auto-send); the first live mainnet send succeeded 2026-11-29 (OP Mainnet, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250). Non-EVM chains cannot broadcast. The repository is mainnet-first in direction but testnet-safe in behaviour; read the [mainnet gap assessment](docs/archive/mainnet-gap-assessment.md).
- The example wallet has sent one transaction on OP Mainnet (2026-11-29, see above); it has no backup store for the vault, and recovery rehearsal has never been executed. If you want a ready-made wallet to hold funds, use a production wallet instead.

### Passphrase policy

Bawa uses BIP-39, 24 words, with an empty BIP-39 passphrase. Record the passphrase policy alongside the mnemonic: the same mnemonic with a different passphrase is a different wallet.

If a restored wallet looks empty, re-derive your recorded first address with the recorded path and recorded BIP-39 passphrase policy. If it matches, the restore used the recorded inputs — that alone does not prove funds exist. If the recorded first address itself shows no funds on the recorded network, do not conclude the funds were never sent to that address: the address may have received and subsequently spent funds. Never re-fund a guess. See the [full manual](docs/README-FULL.md) for the troubleshooting table.

Found a security issue? Report it through [GitHub Issues](https://github.com/Pr3eve6ti2o/bawa/issues), and never include a mnemonic, private key or other recovery material — in an issue, a screenshot, or a support message.

## If you want a wallet to use

Bawa is builder material: a reference and a starter kit, not a wallet product. If you arrived looking for a wallet to hold funds:

1. **Do not use this repository as your wallet.** The web starter is a reference implementation.
2. **Use a production wallet** (for example Trust Wallet, whose engine this repo's starter is built on) for real funds.
3. **If you want to try the starter**, cold-test it with a disposable wallet: create a fresh wallet in `apps/web`, write the phrase down on paper, lock and unlock it, import it watch-only, and delete the vault afterwards. Never fund it, and never import a phrase that holds real funds. The lifecycle is documented in [docs/wallet-lifecycle.md](docs/wallet-lifecycle.md).

## Contributing

Follow [CONTRIBUTING.md](CONTRIBUTING.md) when you contribute. Report bugs through [GitHub Issues](https://github.com/Pr3eve6ti2o/bawa/issues) using the bug report template there.

**First step:** open an issue before starting substantial work, so the approach can be agreed first.

## Contributors

Thanks to everyone who has contributed to Bawa.

<a href="https://github.com/Pr3eve6ti2o/bawa/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=Pr3eve6ti2o/bawa" alt="Bawa contributors" />
</a>

New contributors: open an issue first, so the approach can be agreed before substantial work starts (see [CONTRIBUTING.md](CONTRIBUTING.md)). You will be listed here.

## Licence

MIT — see [LICENSE](LICENSE).

## Maintainers

The repository owner, **Pr3eve6ti2o**, maintains Bawa.

## Project history

Recent programmes, each with its full record, gates and branch state in `docs/`:

- **UI/UX Fixes programme (2026-11-23)** — 21 items, merged into `panel-rebuild/token-gaps` (merge commit `4eb0242`). Record: [docs/UI-UX-FIXES-PROGRAMME.md](docs/UI-UX-FIXES-PROGRAMME.md).
- **UI/UX Round 2 programme (2026-11-23)** — 10 items, merged into `panel-rebuild/token-gaps` (merge commit `6147b74`). Record: [docs/UI-UX-ROUND2-PROGRAMME.md](docs/UI-UX-ROUND2-PROGRAMME.md).
- **Reverify + Professional Polish programme (2026-11-23)** — five lanes, merged into `panel-rebuild/token-gaps` (fast-forward to `ccb8195`). Record: [docs/REVERIFY-PROGRAMME.md](docs/REVERIFY-PROGRAMME.md).
- **Marketing Fix + Found-Bugs programme (2026-11-23)** — first-impression defects, found bugs, value proposition, README rewrite, architecture diagrams, branch cleanup, QR templates, browser-first re-verification; merged into `panel-rebuild/token-gaps` (merge commit `571f0fb`). Record: [docs/MARKETING-FIX-PROGRAMME.md](docs/MARKETING-FIX-PROGRAMME.md).
- **FIX-ALL programme (2026-11-24)** — branches under 4 (unique work merged into `token-gaps` first, only fully-merged branches deleted), file renames, the 980 px desktop-shell breakpoint ported from `desktop-layout-v2`, docs brought to the new state; merged into `token-gaps` (merge commit `7c98420`). Record: [docs/FIX-ALL-PROGRAMME.md](docs/FIX-ALL-PROGRAMME.md).
- **README Marketing programme (2026-11-24)** — Showcase grid, Create-your-own block, marketing gaps; 7 of 10 landed, the 3 blocked items later landed via the expansion programme. Merged into `token-gaps` (commit `f065128`); doc-only to `main` (`a550175`). Record: [docs/README-MARKETING-PROGRAMME.md](docs/README-MARKETING-PROGRAMME.md).
- **BSC native send fix (2026-11-24)** — generalised the EVM signer to chainId 56; merged into `token-gaps` (commit `31012a6`). Record: [docs/BSC-SEND-FIX.md](docs/BSC-SEND-FIX.md).
- **Token Everywhere programme (2026-11-24)** — Add Token by ticker, verified marks everywhere, token send/receive, full token names, Bitget-style QR card; merged into `token-gaps` (commit `047232e`). Record: [docs/TOKEN-EVERYWHERE-PROGRAMME.md](docs/TOKEN-EVERYWHERE-PROGRAMME.md).
- **Devnet Send crash fix (2026-11-24)** — picker offers only devnet chains in devnet mode; merged into `token-gaps` (commit `89a5804`). Record: [docs/DEVNET-SEND-CRASH-FIX.md](docs/DEVNET-SEND-CRASH-FIX.md).
- **Scan QR fix (2026-11-24)** — bare-address scan advances and prefills; merged into `token-gaps` (merge commit `2e8f128`). Record: [docs/SCAN-QR-FIX.md](docs/SCAN-QR-FIX.md).
- **Expansion programme (2026-11-24)** — diagrams redrawn, captcha merge + FuckCaptcha import onto `main`, Solana sending via @solana/web3.js, 22 → 84 chains, cold-load −43%; merged into `token-gaps` (commit `6c93e66`); `main` `7f9d364`. Record: [docs/EXPANSION-PROGRAMME.md](docs/EXPANSION-PROGRAMME.md).
- **Token Verify programme (2026-11-24)** — token verification by contract address, new-chains bug hunt, bundle gate kept under budget, npm audit 9 → 0, all 28 icon-less chains get real icons; merged into `token-gaps` (commit `7f12de4`); Pages republished from the final tip. Record: [docs/TOKEN-VERIFY-PROGRAMME.md](docs/TOKEN-VERIFY-PROGRAMME.md).
- **CI budget align (2026-11-25)** — CI bundle budget aligned to `CONSTRAINTS.md` (4,177,711); merged into `token-gaps` (commit `6a91cbd`). Superseded the same day by the owner-ordered re-baseline below.
- **Bundle budget re-baseline (2026-11-25)** — budget re-baselined to 4,650,000 by owner order; merged tree measures 4,648,952 total JS, passing by 1,048 bytes (commit `7a170f4`). Record: [docs/DECISIONS.md](docs/DECISIONS.md) §27.
- **Providers programme (2026-11-26)** — WalletConnect fully removed; Buy picker on Receive (Ramp, MoonPay, Onramper, Banxa, Transak, Mercuryo, Coinbase — none set up yet, no key invented); Swaps button with gas.zip refuel and Relay quotes-first; STON.fi as the TON corridor (SDK 0.8.13, live quote on screen); LI.FI stays as the broadest aggregator; merged into `token-gaps` (commit `e9d3d3d`). At this point Swap execution was not implemented and broadcast stayed disabled; both landed 2026-11-29 — see the Send-flow fix and Swap programme below.
- **Bundle budget re-baseline to 6,000,000 (2026-11-26)** — budget re-baselined to 6,000,000 by owner order (commit `2a0fa75`); the P0 build below measures 4,473,583 total JS. Record: [docs/DECISIONS.md](docs/DECISIONS.md).
- **Desktop-layout merge + bug hunt (2026-11-27)** — desktop layout merged into `token-gaps` (merge commit `34849a2`, then `b65e8c3`); full-repo bug hunt, 69 findings fixed (commit `7efba14`); Android registry export (commit `58d85c5`).
- **UI/UX style-B P0 build (2026-11-27)** — hero Copy button, 24h change on asset rows, no-wallet $0.00 rows hidden on /assets, /create hub deleted, Welcome shortened to one headline + one line + two cards, one error pattern everywhere (reason + gated Retry), Wallets desktop grid fixed at 1280 px, tx-detail resolves any real hash; merged into `token-gaps` (commit `33f1ff1`); was live on GitHub Pages (Pages `d50fda0`, serving `index-YvzSzcRD.js`). Gates at the push: typecheck 0, lint 0, build 0, vitest 3,216 passed + 5 skipped, diagram test 5/5, bundle 4,473,583 / 6,000,000.
- **UI/UX style-B P2/P3 + 122-defect bug hunt (2026-11-28)** — P2: ENS names resolve in Send, Slow/Standard/Fast fee tiers from real gas estimates, fee-breakdown disclosure, scan-or-paste as one row, persistent tx-lifecycle toast, tx detail resolves any real hash, Blockie identicons, asset-detail Send/Receive/Swap deep links, chain-family tabs in the picker (M9 okx-dex-market NOT built — needs an OKX API key or funded x402); P3: recovery phrase flat numbered mono tiles + Copy-all, money screens flat, 4 new semantic colours, solid 2px ink focus outline, DESIGN-SYSTEM.md rewritten; 122 defects fixed (merge commit `b64d83a`); merged into `token-gaps` (merge commit `2205f15`); live on GitHub Pages (Pages `5d64609`, serving `index-B2tRFRuM.js`, root 200). Gates at the push: typecheck 0, lint 0, build 0, vitest 3,347 passed + 5 skipped (129 files), diagram test 5/5, bundle 4,482,619 / 6,000,000.
- **Wobbly-cards lane (2026-11-28)** — money screens flattened (flat + hairline) across Network-selection, Wallet-management, Address-book and Backup; transaction-history and track-transaction were out of scope then; merged into `token-gaps` (commit `67c7610`); live on GitHub Pages (Pages `77a5e52`, serving `index-C1aZXmgC.js`, root 200). Gates at the push: build PASS, vitest 3,347 passed + 5 skipped (129 files), bundle 4,480,322 / 6,000,000.
- **Starknet QR warning (2026-11-28)** — receive-only warning for Starknet on the QR share card, all seven templates plus the PNG export; merged into `token-gaps` (commit `77e4473`); live on GitHub Pages (Pages `2d981c1`, serving `index-FDxC9g5C.js`, root 200). Gates at the push: build PASS, vitest 3,351 passed + 5 skipped (129 files), bundle 4,482,627 / 6,000,000.
- **Web follow-ups (2026-11-28)** — transaction-history and track-transaction flattened, dead Card `radius="xl"` branch removed, S3-a backup-done flag set at the end of Create; merged into `token-gaps` (commit `734cfef`); live on GitHub Pages (Pages `43fe69f`, serving `index-BxW-qfX0.js`, root 200, asset 200). Gates at the push: build PASS, typecheck 0, lint 0, vitest 3,351 passed + 5 skipped (129 files), bundle 4,482,622 / 6,000,000.
- **Fix programme — remove token, change password, watch balances, wallets rename/delete, TRON fallback, chart retry, Activity switcher, Gnosis history (2026-11-28)** — seven fixes on `token-gaps` (`f77b803`–`4adbd30`, hands-on, 0 Sol calls): change password on /security (current verified by trial decrypt, vault re-encrypted, old password rejected); remove an added token from asset detail; Activity wallet switcher with counted history progress and /track auto-retry (3 attempts); /wallets inline rename + per-account delete; asset chart retry + Coinbase daily-candles fallback; watch-only balances on dashboard + /assets with a TRON PublicNode fallback and failed rows kept visible; Gnosis history via keyless gnosisscan.io (browser fetch — plain curl is Cloudflare-403), so history now covers 18 chains. Four chains stay balance-only (bsc, opbnb, metis, fantom — no keyless source exists; they need a keyed source, owner decision pending). Gates at `4adbd30` (the programme's own verification): build PASS, typecheck 0, eslint 0, vitest 3,409 passed + 5 skipped (129 files), bundle 4,508,592 / 6,000,000. Record: [docs/DECISIONS.md](docs/DECISIONS.md) §46.
- **Mobile-overflow fix + Receive QR-card redesign + README preview (2026-11-28)** — Lane A fixed the horizontal overflow on the Add Token dialog at phone widths (helper text and chain tabs were cut off; the owner's phone showed "Search finds chain + contract. Not found? Add by contra" truncated mid-word) and Lane B redesigned the Receive QR card and all seven share templates A–G to the polished flat style; merged into `token-gaps` (merge commit `7f24ef1`, hands-on, 0 Sol calls). Lane C shot every key screen at 390 px and 1280 px from the merged build (see [Showcase](#showcase)) and brought the docs to the new state. Gates at `7f24ef1`, verified first-hand on loud-stone (Node 22): build PASS (tsc 0, palette audit passed), total JS 4,509,097 / 6,000,000, `index-DY516Vr9.js`; vitest 3,416 passed + 5 skipped (129 files, 0 failures). Republished as part of the honest-remains publish below.
- **Honest remains — BSC third RPC, dashboard 43 linked rows, BNB header icon (2026-11-28)** — three fixes on `token-gaps` (`ff63077`, `3db591e`, `1253bf6`, hands-on, 0 Sol calls), recorded in [docs/DECISIONS.md](docs/DECISIONS.md) §47–§48: a third BSC RPC (`https://bsc-dataseed1.defibit.io`) so CAKE adds by contract; every dashboard row is a link in every state so the linked-row count stays 43; the QR-card header resolves a real BNB icon (`qrCardHeaderLogoFor`) instead of the fallback mark. Gates at `1253bf6`: tsc 0, eslint clean, build exit 0, vitest 3,429 passed + 5 skipped (129 files), total JS 4,509,662 / 6,000,000. Pushed; live on GitHub Pages (Pages `c0cf697`, serving `index-Brm7r34g.js`, root 200).
- **Honest partials — Ethereum history via Routescan + Blockscout v2 fallback (2026-11-28)** — Ethereum history now reads the keyless Routescan Etherscan-compatible API, with a Blockscout v2 fallback after a transient primary error; the v1 429 was a tiny shared 10-request bucket, not a ban; attribution 'Powered by Routescan.io APIs' under the token-history and /track lists. Merged into `token-gaps` (merge commit `65daa64`, hands-on, 0 Sol calls); live on GitHub Pages (Pages `2189a27`, serving `index-CQv3c1AG.js`, root 200). Gates at `65daa64`: tsc 0, eslint clean, build exit 0, vitest 3,459 passed + 5 skipped (129 files), bundle 4,532,436 / 6,000,000. Record: [docs/DECISIONS.md](docs/DECISIONS.md) §53.
- **Password-only vault — autoUnlock removed, password optional (2026-11-28)** — no stored device key: password optional at create/import (≥8 chars when entered); no-password vaults derive the envelope key from the empty password; changing or removing the password re-encrypts under a new key and cancels existing Shamir share sets; any legacy stored key is deleted on boot. Merged into `token-gaps` (merge commit `658937d`, hands-on, 0 Sol calls); live on GitHub Pages (Pages `b3248ae`, serving `index-DShv8S5N.js`, root 200). Gates at `658937d`: tsc 0, eslint clean, build exit 0, vitest 3,477 passed + 5 skipped (129 files), bundle 4,536,937 / 6,000,000. Record: [docs/DECISIONS.md](docs/DECISIONS.md) §54.
- **Fix all found bugs from the last 3 messages (2026-11-29)** — import-wallet made purely local (no balance/history refresh on Add/Save; the phrase paths pass `skipBackgroundRefresh`; balances refresh once on mount via `useLiveBalances`), so the `ERR_NAME_NOT_RESOLVED` burst on import is gone; the README live-site claim unpinned (no build hash in present-tense claims) with `scripts/check-live-claim.mjs` enforcing it; the OKX lane B branch (`usable-lane-b-okx-chains`, `d50b72d`) and the WalletConnect lane C branch (`usable-lane-c-walletconnect`, `1cf3b3c`) deleted (both local-only, never on the remote; the WalletConnect commit survives via `usable-lane-h-mining`). Merged into `token-gaps` (merge commit `bcf180e`, hands-on, 0 Sol calls); live on GitHub Pages (Pages `1a6c21a`, serving `index-G8M1DjxZ.js`, root 200). Gates at `bcf180e`: tsc 0, eslint clean, build exit 0, vitest 3,479 passed + 5 skipped (130 files), bundle 4,536,948 / 6,000,000. Record: [docs/DECISIONS.md](docs/DECISIONS.md) §55.

- **Hero wallet-switcher placement fix (2026-11-28)** — the `#hero-wallet` switcher was a native select that read as an empty text input at 80% of the card; it is now a borderless button showing the current scope name + chevron, width-to-content, 44 px tall, opening a bottom sheet on mobile / dropdown on desktop. Merged into `token-gaps` (merge commit `d94d4b1`, hands-on, 0 Sol calls); live on GitHub Pages (Pages `94327f3`, serving `index-YSAVjlxk.js`). Gates at `d94d4b1`: tsc 0, eslint clean, build exit 0, vitest 3,479 passed + 5 skipped (130 files), bundle 4,536,877 / 6,000,000. Record: [docs/DECISIONS.md](docs/DECISIONS.md) §56.
- **QR-card colour fix (2026-11-28)** — the Receive screen + generated QR card colours "looked bad" (owner order 2026-11-29 ~01:34 IST): Template A stacked five near-identical Bitget darks inside one card and parsed as one uneven, dirty gradient. Template A was collapsed to one flat teal field + coral accents, mirroring template F's proven structure; B–G, the picker and the QR code are untouched. Lanes B (`7ae78e7`) and C (`a422f54`), merged `cc61f49` / `191dc58` (hands-on, 0 Sol calls); merged bundle 4,536,931 / 6,000,000, entry `index-DjmikQDB.js`; live on GitHub Pages (Pages `181d846`, serving `index-BH4UZJFr.js`). Record: [docs/DECISIONS.md](docs/DECISIONS.md) §57.
- **Send-flow fix programme — research + docs (2026-11-29)** — owner order 2026-11-29 ~01:54 IST; Lane E (research + docs, hands-on, 0 Sol calls) on `token-gaps` (`c631f65`): repo research recommends **BlueWallet** (`BlueWallet/BlueWallet`, MIT — stepped Send flow, Slow/Medium/Fastest fee tiers from mempool-histogram + Core `estimatefee`, full-screen camera scanner with 100 ms throttle, torch, zoom and a denied-permission screen; first surveyed source that actually *is* a wallet app with all three fix areas) with Electrum (MIT) as fee-methodology support; MetaMask rejected (proprietary ConsenSys non-commercial licence), Rainbow (GPL-3.0), Cake Wallet (Dart/Flutter), Taho (not locatable). Nothing copied, no dependency added. Pre-fix Send-flow reference at AI-usable depth (`docs/SEND-FLOW.md`: steps, vault-only sender, scan handling, gas-price source per chain, fee tiers, broadcast disabled on mainnet) and the research record (`docs/SENDFIX-REPO-RESEARCH.md`); `apps/web/README.md` signing line corrected (EVM chains + SOL/SPL were omitted). The fix itself has since landed — see the next bullet. Record: [docs/DECISIONS.md](docs/DECISIONS.md) §58.
- **Send-flow fix (2026-11-28)** — all 5 lanes merged (merge commit `9d0344b`, hands-on, 0 Sol calls): capped square scan window with a real scan frame + graceful no-camera state; amount clipping, garbled fee, 0 Gwei everywhere and the post-sign dead end fixed; gas fee shown from real estimates with Slow/Standard/Fast tiers from `maxFeePerGasWei`; EVM-only Send now path with review/sign. Merge-time fix (§60): the L1 fee broke signing on OP-stack chains. Merged into `token-gaps` (merge commit `9d0344b`); live on GitHub Pages (Pages `db8154e`, serving `index-DD5TdV2P.js`). Gates at `9d0344b`: tsc 0, eslint clean, build exit 0, vitest 3,516 passed + 5 skipped (130 files), bundle 4,550,937 / 6,000,000, entry `index-DORytyTW.js`. Records: [docs/DECISIONS.md](docs/DECISIONS.md) §59–§60.
- **QR-card colour deep re-fix (2026-11-28)** — Template A restructured toward the PNG composition (single-row band, label + two address lines left, copy pill right), PNG reconciled to in-app lockstep, locked-vault Receive state fixed. (The "Open the Bawa link ›" line was kept by this lane and removed later by Q1, §69.) Merged into `token-gaps` (`6395b91`, hands-on, 0 Sol calls); live on GitHub Pages (Pages `e7762f5`, serving `index-6MchxSZO.js`). Gates at `6395b91`: tsc 0, eslint clean, build exit 0, vitest 3,520 passed + 5 skipped (130 files), bundle 4,551,953 / 6,000,000. Record: [docs/DECISIONS.md](docs/DECISIONS.md) §61 (docs commit `0cf6ab2`).
- **Hero wallet-switcher v2 re-fix (2026-11-28)** — real per-wallet totals in the switcher menu, borderless menu button, bottom sheet on mobile / 26 rem dropdown on desktop; the select is gone for good. Merged into `token-gaps` (merge commit `86a7f5f`, hands-on, 0 Sol calls); live on GitHub Pages (Pages `0fac616`, serving `index-DbfJ3xut.js`). Gates at `86a7f5f`: tsc 0, eslint clean, build exit 0, vitest 3,521 passed + 5 skipped (130 files), bundle 4,556,423 / 6,000,000, entry `index-054NeaBu.js`. Record: [docs/DECISIONS.md](docs/DECISIONS.md) §62.
- **Polish programme (2026-11-29)** — F3 Security / Backup / Lock (§63), F2 Wallets + Address book (§64), F1 Swap — all 15 S3 survey issues (§65), F4 Activity / Track / Networks / Settings (§66), F5 asset detail + Assets screen (§67), H1 hero re-check — hide-balance scope, watch-section chain coverage, capped amounts, mobile Activity, progressive history (§68), Q1 QR re-check — double logo, dead PNG Copy, one Copy pill, link line gone (§69). Merged into `token-gaps` (combine tip `0b787f8`, hands-on, 0 Sol calls); live on GitHub Pages (Pages `4307145`, serving `index-DUbPZ0vn.js`, root 200). Gates at `0b787f8`: tsc 0, eslint clean, build exit 0, vitest 3,573 passed + 5 skipped (130 files), bundle 4,565,386 / 6,000,000. Records: [docs/DECISIONS.md](docs/DECISIONS.md) §63–§69.
- **Bug-hunt fix phase (2026-11-29)** — held-items from the 2026-11-28 bug hunt, fixed in four lanes on `token-gaps` and merged to tip `75429bb9` (hands-on, 0 Sol calls): Lane B wallet logic (`ccad793e`), Lane C Android + scripts + registry (`ebc9758f`, Android 148 → 175 `@Test` annotations), registry regeneration (`e1019b27`), AGENTS.md vitest figure fix (`75429bb9`); Lane D (docs) corrected the guide's line citations (re-traced at this tip), the broadcast state (mainnet broadcast implemented for EVM — two OP node refusals, no funds moved) and the headline gates. Live on GitHub Pages (Pages `4282736b`, serving `index-Ba_-F3Kb.js`, root 200). Gates at `75429bb9`, verified first-hand on loud-stone (Node v22.23.4): tsc 0, eslint clean, build exit 0, vitest 3,591 passed + 5 skipped (130 files), bundle 4,578,155 / 6,000,000, root smoke + register-links 440 checks pass.
- **Fix programme (2026-11-29)** — held-items from the 2026-11-28 bug hunt, fixed in six lanes and merged into `token-gaps` (merge tip `6d60fb53`, hands-on, 0 Sol calls): crypto-architecture tests fixed, WALLET_BUILDER marker regenerated, registry brought to the shipped state, docs fixed (Diátaxis spine, generated llms.txt, Vale + markdownlint in CI), beforeunload guard for vault creation. Record: [docs/DECISIONS.md](docs/DECISIONS.md) §71.
- **Send-flow fix (2026-11-29)** — Max leaves an L1-fee reserve and one tap sends (the two-step "Sign offline" → "Send now" is gone; Review's only action is a single Send button). Merged into `token-gaps` (tip `5c0eec98`, hands-on, 0 Sol calls); live on GitHub Pages (Pages `eedd7a99`, serving `index-C3lOhZM3.js`). Gates at `5c0eec98`: tsc 0, eslint clean, build 0, vitest 3,607 passed + 5 skipped (131 files), bundle 4,578,732 / 6,000,000. Record: [docs/DECISIONS.md](docs/DECISIONS.md) §73.
- **First live mainnet send (2026-11-29)** — the third attempt SUCCEEDED: 0.000048964274351392 ETH sent on OP Mainnet, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250, receipt status 1, gas used 21,000. The first two attempts were refused by the node (L1-fee shortfall); §73 fixed the root cause. Record: [docs/DECISIONS.md](docs/DECISIONS.md) §73 "Live validation".
- **Survey follow-through (2026-11-29)** — the repo survey's honest gaps closed in five lanes and merged into `token-gaps` (tip `9ff381eb`, hands-on, 0 Sol calls): Kenning address-poisoning defence in Send, price alerts V1 (foreground), design-system verification, address-book search, caching pattern, Kotlin `parsePaymentUri`, Tatum Fantom gateway, README Credits. Live on GitHub Pages (Pages `a87632f2`, serving `index-BBjEgs6m.js`). Gates at `9ff381eb`: tsc 0, lint clean, build 0, vitest 3,692 passed + 5 skipped (135 files, loud-stone), bundle 4,608,696 / 6,000,000. Record: [docs/DECISIONS.md](docs/DECISIONS.md) §75.
- **Swap programme (2026-11-30)** — Swap, Refuel, token balance and Add Token fixed in five lanes and merged into `token-gaps` (tip `2675504a`, hands-on, 0 Sol calls): swap execution (LI.FI + Velora quotes, exact-amount approval, offline signing, broadcast → submitted → confirmed), gas.zip refuel, token-balance refresh on Swap, Add Token rebuild (contract-address search + verification, pre-add preview). Live on GitHub Pages (Pages `1ca03abf`, serving `index-BgG48cFs.js`). Gates at `2675504a`: tsc 0, lint clean, build 0, vitest 3,728 passed + 5 skipped (137 files), bundle 4,687,695 / 6,000,000. `main` was then `e8bab15a`, fully current with `token-gaps` at that point; it has since moved to `41091d58` (see below). Record: [docs/DECISIONS.md](docs/DECISIONS.md) §74.
- **12h programme + Phase 11 remaining-findings fixes (2026-12-01)** — the deeper-audit remaining findings, fixed one by one (hands-on, 0 Sol calls): 9 findings, 8 fixed, 1 open with proof. Fixed: `llms-full.txt` one-liner, registry stamp regenerated + Android pin moved together, SEND-FLOW re-traced + 8 blank-line citations, check-wallet-cycles 14 violations fixed (0 cycles, 157 files / 763 edges), assembleRelease lintVitalRelease blocker fixed (4 invalid `device_*` domains removed), 6 Phase 3 UNCONFIRMED resolved (3 NOT-A-FLAW, 3 CONFIRMED + FIXED — incl. Bitget SafeMoon V2 100% buy tax now HIGH-RISK, vpub/tpub rejected pre-WASM), captcha/ F6/F93/F94 fixed on a separate main-based branch (`p11d-captcha-main` `3d91364d`, not merged here), template-aware test suite fixed (minimal vendored suite 84 failed → 0 failed, one-prompt build-wallet VERIFIED: 3,909 passed / 56 skipped / 0 failed). 9B-1b STON.fi pinning stays OPEN with proof: no STON.fi-published target set exists (the only observed target is the trader's own jetton wallet), so pinning would break working swaps; the sound fix needs payload-level decoding + a live native-TON escrow probe. Merged into `token-gaps` (tip `f386105f`); `main` `41091d58` (merge of `token-gaps` `f386105f` + captcha branch `3d91364d`). Gates at the merge (Phase 11 report): tsc 0, eslint 0, build 0, vitest 149 files, 3,960 passed + 5 skipped, 0 failed; root 448/448; Gradle 295/295 ×2; assembleRelease BUILD SUCCESSFUL; check-links OK 212; secret-scan OK; npm audit 0/0. Build + bundle re-verified first-hand on mild-elm (Node 22.23.4): build exit 0, total JS 4,752,338 / 6,000,000, entry `index-BS8f8g4v.js` — the entry the live site serves. Record: [docs/DECISIONS.md](docs/DECISIONS.md) §81.
- **12h programme push + republish (2026-12-01)** — `token-gaps` `843f0948` → `f386105f`, `main` `d23e92e2` → `41091d58`, `gh-pages` `c570a5be` → `8d0581e1` (hands-on, 0 Sol calls). The main merge had 7 conflicted files (13 markers), all resolved keeping both sides; one substantive catch: the incoming Phase 4 F-16 rework had silently dropped the M-09 Node v22 version gate from `_resolve_node` — the merged version now trust-checks AND version-checks (Python tests 108/108 pass on the merged tree). Live on GitHub Pages (Pages `8d0581e1`, serving `index-BS8f8g4v.js`, root 200).
No code from these programmes was merged into `adopt-proper`. Lanes E and F (captcha generalisation, FuckCaptcha guides) merged into `main` at `7f9d364`. The durable preview (GitHub Pages) serves the latest published `main` build. To preview this branch, check out `main` and run the web starter locally.

## Credits

Bawa stands on open-source work. The repositories below are the ones the
repo survey of 2026-11-29 surfaced as what Bawa uses, builds on, or learns
from. Licences were read from each repo's licence file or the survey's
licence verification. GPL and AGPL entries are study-only and are never
bundled; repos with no licence file are not reused.

### Web wallet

| Repo | What Bawa uses / learns | Licence |
| --- | --- | --- |
| [ethereum-lists/chains](https://github.com/ethereum-lists/chains) | Canonical EVM registry; Bawa validates its EVM entries and RPCs against it | MIT |
| [ethereum/clear-signing-erc7730-registry](https://github.com/ethereum/clear-signing-erc7730-registry) | Upstream ERC-7730 clear-signing metadata | CC0-1.0 |
| [LedgerHQ/clear-signing-erc7730-builder](https://github.com/LedgerHQ/clear-signing-erc7730-builder) | Dev tool for building ERC-7730 metadata | Apache-2.0 |
| [sourcifyeth/erc7730-spec-tests](https://github.com/sourcifyeth/erc7730-spec-tests) | Dev tool, ERC-7730 spec tests | CC0-1.0 |
| [VeloraDEX/sdk](https://github.com/VeloraDEX/sdk) | No-key EVM swap source | MIT |
| [1inch/fusion-sdk](https://github.com/1inch/fusion-sdk) | Keyed, MEV-protected swaps | MIT |
| [1inch/cross-chain-sdk](https://github.com/1inch/cross-chain-sdk) | Keyed cross-chain swaps | MIT |
| [Uniswap/token-lists](https://github.com/Uniswap/token-lists) | Token-list standard for Bawa's registry | MIT |
| [1inch/spot-price-aggregator](https://github.com/1inch/spot-price-aggregator) | Spot-price aggregation | MIT |
| [blockaid-official/blockaid-client-node](https://github.com/blockaid-official/blockaid-client-node) | Keyed transaction simulation for the Review screen | Apache-2.0 |
| [Tenderly/tenderly-sdk](https://github.com/Tenderly/tenderly-sdk) | Keyed simulation, second option to Blockaid | MIT |
| [toolcrypto/crypto-qr](https://github.com/toolcrypto/crypto-qr) | Correct per-chain payment URIs (EIP-681 / BIP-21 / Solana Pay / TON) | MIT |
| [Rabbit-Company/QRCode-JS](https://github.com/Rabbit-Company/QRCode-JS) | QR generation engine | MIT |
| [filipsobol/sonda](https://github.com/filipsobol/sonda) | Bundle analysis — what is inside the bundle | MIT |
| [nonzzz/vite-bundle-analyzer](https://github.com/nonzzz/vite-bundle-analyzer) | Vite bundle analysis | MIT |
| [adelzemzemi/CryptoBox](https://github.com/adelzemzemi/CryptoBox) | Browser vault hardening patterns | MIT |
| [LevCodeLab/browser-encrypted-vault](https://github.com/LevCodeLab/browser-encrypted-vault) | Browser encrypted-vault patterns | MIT |
| [iamnotstatic/multichain-crypto-wallet](https://github.com/iamnotstatic/multichain-crypto-wallet) | Multi-chain wallet reference | MIT |
| [getkenning/kenning](https://github.com/getkenning/kenning) | Address-poisoning detection rules + 17 test cases; address-book model | MIT |
| [jup-ag/jupiter-swap-api-client](https://github.com/jup-ag/jupiter-swap-api-client) | Solana swap API — Bawa uses the API, not the client (no licence file in the repo) | No licence file |
| GoPlus Security API (via the goplus-okx-plugin) | Token / contract risk scoring (no licence file in the plugin repo) | No licence file |

### Android wallet

| Repo | What Bawa uses / learns | Licence |
| --- | --- | --- |
| [horizontalsystems/unstoppable-wallet-android](https://github.com/horizontalsystems/unstoppable-wallet-android) | Whole-app reference; kit architecture and fee services | MIT |
| [bitcoindevkit/bdk-ffi](https://github.com/bitcoindevkit/bdk-ffi) | BTC stack candidate: descriptors, coin selection, PSBT | MIT / Apache-2.0 |
| [Kr1ptal/ethers-kt](https://github.com/Kr1ptal/ethers-kt) | EVM fee history + Solana fee RPCs in Kotlin | Apache-2.0 |
| [norsehorse-dev/QuorumPonyAndroid](https://github.com/norsehorse-dev/QuorumPonyAndroid) | Kotlin Shamir backup reference | Apache-2.0 |
| [muun/apollo](https://github.com/muun/apollo) | BIP-21 parsers; `BitcoinUri.kt` is the port source | MIT |

### Bot API

| Repo | What Bawa uses / learns | Licence |
| --- | --- | --- |
| [grammyjs/grammY](https://github.com/grammyjs/grammY) | Telegram bot framework | MIT |
| [grammyjs/awesome-grammY](https://github.com/grammyjs/awesome-grammY) | Curated index of the grammY ecosystem | CC0-1.0 |
| [EdJoPaTo/grammy-inline-menu](https://github.com/EdJoPaTo/grammy-inline-menu) | Inline menus for grammY | MIT |
| [Telegram-Mini-Apps/tma.js](https://github.com/Telegram-Mini-Apps/tma.js) | Mini App SDK + server-side init-data auth | MIT |
| [telegram-mini-apps-dev/TelegramUI](https://github.com/telegram-mini-apps-dev/TelegramUI) | Mini App UI kit | MIT |
| [telegram-mini-apps-dev/awesome-telegram-mini-apps](https://github.com/telegram-mini-apps-dev/awesome-telegram-mini-apps) | Index of Mini App resources | CC0-1.0 |
| [ton-connect/sdk](https://github.com/ton-connect/sdk) | Non-custodial TON wallet connection | Apache-2.0 |
| [ton-connect/demo-telegram-bot](https://github.com/ton-connect/demo-telegram-bot) | Reference TON Connect handshake | Apache-2.0 |
| [fastify/fastify](https://github.com/fastify/fastify) | API server for the bot API | MIT |
| [honojs/hono](https://github.com/honojs/hono) | API server, serverless / edge alternative | MIT |
| [taskforcesh/bullmq](https://github.com/taskforcesh/bullmq) | Queue: idempotent sends, retried alerts | MIT |
| [tdlib/telegram-bot-api](https://github.com/tdlib/telegram-bot-api) | Self-hosted Bot API server | BSL-1.0 (Boost, permissive) |
| [binwiederhier/ntfy](https://github.com/binwiederhier/ntfy) | Push fallback + self-hosted alerts | Apache-2.0 |
| [nikoksr/notify](https://github.com/nikoksr/notify) | Multi-channel send library | MIT |
| [aiogram/aiogram](https://github.com/aiogram/aiogram) | Bot framework if the bot is Python | MIT |
| [Tishka17/aiogram_dialog](https://github.com/Tishka17/aiogram_dialog) | Dialogs / state machines for aiogram | Apache-2.0 |
| [go-telegram/bot](https://github.com/go-telegram/bot) | Bot framework if the bot is Go | MIT |
| [nessshon/aiogram-tonconnect](https://github.com/nessshon/aiogram-tonconnect) | TON Connect for a Python bot | MIT |
| [xep1x/telegram-bot-payments](https://github.com/xep1x/telegram-bot-payments) | Telegram Stars payments reference | MIT |

### Future features

| Repo | What Bawa uses / learns | Licence |
| --- | --- | --- |
| [pimlicolabs/permissionless.js](https://github.com/pimlicolabs/permissionless.js) | Account-abstraction base | MIT |
| [zerodevapp/sdk](https://github.com/zerodevapp/sdk) | AA session-key / permission design | MIT |
| [alchemyplatform/aa-sdk](https://github.com/alchemyplatform/aa-sdk) | AA alternative SDK | MIT |
| [safe-global/safe-core-sdk](https://github.com/safe-global/safe-core-sdk) | Smart accounts (Safe) | MIT |
| [safe-fndn/safe-modules](https://github.com/safe-fndn/safe-modules) | Guardian social recovery (call-the-contracts, not bundled) | LGPL-3.0 |
| [safe-global/safe-modules-deployments](https://github.com/safe-global/safe-modules-deployments) | Safe module deployments | MIT |
| [stellar/passkey-kit](https://github.com/stellar/passkey-kit) | Passkey wallets (Stellar) | MIT |
| [aave/aave-sdk](https://github.com/aave/aave-sdk) | DeFi: lending | MIT |
| [morpho-org/sdks](https://github.com/morpho-org/sdks) | DeFi: yield vaults, the first DeFi screen | MIT |
| [lidofinance/lido-ethereum-sdk](https://github.com/lidofinance/lido-ethereum-sdk) | DeFi: one-tap ETH staking | MIT |
| [marinade-finance/marinade-ts-sdk](https://github.com/marinade-finance/marinade-ts-sdk) | DeFi: Solana liquid staking | ISC |
| [Kamino-Finance/klend-sdk](https://github.com/Kamino-Finance/klend-sdk) | DeFi: Solana lending | MIT |
| [metaplex-foundation/umi](https://github.com/metaplex-foundation/umi) | NFTs: Solana metadata / token standards | MIT |
| [helius-labs/helius-sdk](https://github.com/helius-labs/helius-sdk) | NFTs + Solana data (DAS API) | MIT |
| [wormhole-foundation/wormhole](https://github.com/wormhole-foundation/wormhole) | Cross-chain messaging / second bridging rail | Apache-2.0 |
| [debridge-finance/desdk](https://github.com/debridge-finance/desdk) | Cross-chain: deBridge SDK | LGPL-3.0 |
| [OffchainLabs/arbitrum-sdk](https://github.com/OffchainLabs/arbitrum-sdk) | L2: Arbitrum tooling | Apache-2.0 |
| [zksync-sdk/zksync-ethers](https://github.com/zksync-sdk/zksync-ethers) | L2: zkSync tooling | Apache-2.0 / MIT |
| [fluidkey/fluidkey-stealth-account-kit](https://github.com/fluidkey/fluidkey-stealth-account-kit) | Privacy: stealth receiving | MIT |
| [ScopeLift/stealth-address-erc-contracts](https://github.com/ScopeLift/stealth-address-erc-contracts) | Privacy: stealth-address contracts | CC0 |
| [LedgerHQ/ledger-live](https://github.com/LedgerHQ/ledger-live) | Hardware: `@ledgerhq/hw-transport-webhid` | MIT / Apache-2.0 |
| [swapkit/SwapKit](https://github.com/swapkit/SwapKit) | Hardware: Trezor / KeepKey in one package | Apache-2.0 |
| [KeystoneHQ/keystone-sdk-web](https://github.com/KeystoneHQ/keystone-sdk-web) | Hardware: Keystone web SDK | ISC |
| [foundry-rs/foundry](https://github.com/foundry-rs/foundry) | Test tooling: contract dev + fork testing | Apache-2.0 |
| [NomicFoundation/hardhat](https://github.com/NomicFoundation/hardhat) | Test tooling: contract dev | MIT |
| [crytic/slither](https://github.com/crytic/slither) | Test tooling: static analysis, CI only, not bundled | AGPL-3.0 |
| [trailofbits/echidna](https://github.com/trailofbits/echidna) | Test tooling: fuzzing, CI only, not bundled | AGPL-3.0 |
| [Reservoir SDK](https://www.npmjs.com/package/@reservoir0x/reservoir-sdk) | NFTs: display + actions (npm package only; repo not locatable) | MIT |

### Study references — read, not used

These repos were read for patterns only. Their code is not in Bawa and
their licences would block use, so they are credited here as study
references, not as dependencies.

| Repo | What was learned | Licence |
| --- | --- | --- |
| [RabbyHub/Rabby](https://github.com/RabbyHub/Rabby) | Security-engine reference (GitHub says NOASSERTION; the LICENSE text is MIT + brand reservation) | MIT + brand reservation |
| [freqtrade/freqtrade](https://github.com/freqtrade/freqtrade) | Remote-control pattern for a bot | GPL-3.0 |
| [python-telegram-bot/python-telegram-bot](https://github.com/python-telegram-bot/python-telegram-bot) | Bot framework patterns (GitHub says GPL-3.0, its docs say LGPL-3.0 — verify before any use) | GPL-3.0 / LGPL-3.0 disputed |
| [eternnoir/pyTelegramBotAPI](https://github.com/eternnoir/pyTelegramBotAPI) | Bot framework patterns | GPL-2.0 |
| [localzet/grammy-nestjs](https://github.com/localzet/grammy-nestjs) | grammY + NestJS patterns | AGPL-3.0 |
| [n8n-io/n8n](https://github.com/n8n-io/n8n) | Automation patterns | Sustainable Use Licence (not OSI) |

### Studied threats — not credits

Two repos the survey flagged are deliberately **not** listed above as
credits. Bawa does not use them, and listing them would mislead readers
into thinking Bawa uses or endorses them:

- `cryst4linqq/TurkoRat` — a wallet stealer, studied defensively only.
  See [docs/SECURITY-RESEARCH.md](docs/SECURITY-RESEARCH.md).
- `Xbener/TonTradingBot` — leaked a live bot token and a Redis URL in a
  public commit; recorded as a security finding in
  [docs/SECURITY-RESEARCH.md](docs/SECURITY-RESEARCH.md). The values were
  never used and are not recorded anywhere in this repo.
