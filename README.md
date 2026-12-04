# Bawa

[![CI build status for main](https://github.com/Pr3eve6ti2o/bawa/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Pr3eve6ti2o/bawa/actions/workflows/ci.yml?query=branch%3Amain)
[![MIT licence](https://img.shields.io/github/license/Pr3eve6ti2o/bawa)](LICENSE)
[![GitHub stars](https://img.shields.io/github/stars/Pr3eve6ti2o/bawa?style=social)](https://github.com/Pr3eve6ti2o/bawa)
[![GitHub forks](https://img.shields.io/github/forks/Pr3eve6ti2o/bawa?style=social)](https://github.com/Pr3eve6ti2o/bawa/fork)
[![Last commit](https://img.shields.io/github/last-commit/Pr3eve6ti2o/bawa/main)](https://github.com/Pr3eve6ti2o/bawa/commits/main)
[![Live demo](https://img.shields.io/badge/demo-live-brightgreen)](https://pr3eve6ti2o.github.io/bawa)

**One plain request in, a real, buildable wallet project out.**

![Home dashboard of the Bawa example web wallet on desktop](docs/preview/home-desktop.png)

**[Try the example wallet live](https://pr3eve6ti2o.github.io/bawa)** — no install, no clone. It serves the latest build of this branch.

**Known limitation (GitHub Pages hosting):** deep links (e.g. `/send`, `/swap`, `/activity-timeline`) return HTTP 404 — Pages has no server-side SPA rewrites — but the app still boots via the `404.html` fallback and renders the correct screen (verified in a real browser, 2026-12-02). Anything that judges by status (link unfurlers, crawlers, uptime monitors) sees the page as missing; each deep-link load also logs one console error for the document's own 404. Serving from hosting that rewrites all paths to `index.html` with a 200 would fix the status. (Recorded 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1I-F01.)

**87 chains** in the example wallet (22 enabled by default) · **168 chains** in the guide · **22 default tokens** · **457 checks** passing in a clean clone · **first live mainnet send succeeded 2026-11-29** — EVM broadcast via the single Send tap, never auto-send.

<details>
<summary>Contents</summary>

- [Showcase](#showcase)
- [Create your own](#create-your-own)
- [Quickstart](#quickstart)
- [The example web wallet](#the-example-web-wallet)
- [What Bawa has produced](#what-bawa-has-produced)
- [Chain support](#chain-support)
- [Project history](#project-history)
- [How it works](#how-it-works)
- [Documentation](#documentation)
- [Configuration](#configuration)
- [Security and honest limits](#security-and-honest-limits)
- [If you want a wallet to use](#if-you-want-a-wallet-to-use)
- [Contributing](#contributing)
- [Licence](#licence)
- [Maintainers](#maintainers)
- [Credits](#credits)

</details>

## Showcase

Real screenshots of the example web wallet running from this branch, shot 2026-12-01 from the live site — the build with the 12h programme + Phase 11 fixes (see [Project history](#project-history) for the build they show). The shots predate the UI/UX next-phase changes — S1 tokens/prices, S2 live chart, S3 swap panel, S4 desktop shell, S5 API key, S6 payment pages — the UI/UX next-phase redo (193/193 ledger rows, merged 2026-12-03) and UI/UX Redo 2 (published 2026-12-04), none of which are shown here. Re-shooting needs a live-browser pass; not done in this lane. The live demo always serves the latest published build of this branch. Desktop shots are 1280 px, mobile shots are 390 px; the Home shot shows the dashboard, the wallet homepage. All shots use a fresh unfunded test wallet (zero balances, live prices); each Receive QR code encodes its own disposable wallet's address. The Receive shots here show Ethereum; the BNB QR card, with the real BNB header icon, is in `docs/preview/lane4-bnb-header/`. No screen scrolls sideways at either width. Click any shot to open it full-size.

<!-- Showcase grids: Desktop is a 3-column table, Mobile is a 3-column table, in the style of the Ivy Wallet README. Both grids are RAW HTML <table> on purpose — do NOT convert them back to Markdown tables. A Markdown table forces an empty <thead> row (a 13 px blank strip) and GitHub's primer CSS stripes every second <tr> pale grey (.markdown-body table tr:nth-child(2n), primer.css) — no Markdown or inline style can switch either off. A raw table with no <thead> has no blank row, and one <tbody> per data row makes every row the first child of its parent, so nth-child(2n) never matches and there is no striping. Both verified 2026-12-01: the render API returns the <tbody>-per-row structure unchanged, and a local harness using GitHub's own primer CSS reproduces the live page's measurements exactly. Each cell is a small title above a fixed-width image: <sub><sub><strong>Name</strong></sub></sub><br><img ... width="270"> (Desktop) or width="150" (Mobile). GitHub renders a table column by dividing the content width, and an image can never render wider than its cell (img max-width:100%): at 390 px the table is ~324 px wide, so a 3-across cell is ~108 px (minus ~27 px cell padding) and shots render ~81 px. That is why both grids are 3-across: a width attribute alone cannot make a phone shot bigger — only fewer columns can. Desktop shots are width="270" so the 3-column table fills the ~838-861 px article (max-content 3 x (270+26) = ~888 px, capped at the article width by max-width:100%, images then render at the cell width, ~252-260 px); width="250" leaves the table 832 px wide. Desktop 3-across also fixes round 4's row of one shot plus three empty cells, and lifts the desktop phone render from ~54 px to ~81 px. Mobile stays width="150" even though its table is only ~532 px wide on desktop: widening portrait shots is expensive — width="180" costs +195 px of page height for +90 px of table width, and filling the article would cost about +700 px of page height — so the Mobile table is centred with align="center" and the void is split evenly on both sides. Do NOT go back to 4-across for Desktop (the 9th shot leaves a row with one shot and three empty cells) or to 4-across for Mobile (phone shots shrink to ~54 px) or to 2-across (the grids grow taller than the round-2 page the owner rejected as too big). Titles MUST stay in nested <sub><sub>: GitHub strips <small> entirely (proven 2026-12-01 via the markdown render API), so <small> titles render full-size and the long words (Security, Activity) force the columns past a phone and clip the last column; <sub> survives sanitisation and shrinks the words enough to fit. Desktop and mobile shots live in separate grids because they are different shapes. To extend a grid, add a <td> cell to a <tr> (three per row) with a title and descriptive alt text, keeping one <tbody> per row. Option E (2026-12-04, owner-delegated decision): the grid shots are CROPPED THUMBNAILS, new assets docs/preview/*-thumb.png — the full desktop + mobile showcase is kept (Option B, dropping the desktop grid, was rejected). Each thumbnail is the top 65% of its screenshot (desktop 1280x520, mobile 390x548), so the @1280 grid total falls from 1,727 px to ~1,275 px and the @390 total from 954 px to ~641 px (computed from the thumbnail sizes on the round-5 measurement model; live re-measurement owed after merge). Two exceptions keep their QR code whole: receive-mobile-thumb is 390x735 (87%) and receive-desktop-thumb is 1280x700 (87.5%), cut just below the QR box — a half QR would be unscannable and look broken. Every thumbnail is wrapped in <a href> to its full-size source, so the intro's 'Click any shot to open it full-size' is true. The hero above (line 12) stays the full home-desktop.png. To re-shoot, replace both the full shot and its thumbnail; to re-crop, re-run the crop from the full shot. -->

### Desktop (1280 px)

<table>
<tbody><tr><td><sub><sub><strong>Home</strong></sub></sub><br><a href="docs/preview/home-desktop.png"><img src="docs/preview/home-desktop-thumb.png" alt="Home dashboard of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Assets</strong></sub></sub><br><a href="docs/preview/assets-desktop.png"><img src="docs/preview/assets-desktop-thumb.png" alt="Assets list of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Receive</strong></sub></sub><br><a href="docs/preview/receive-desktop.png"><img src="docs/preview/receive-desktop-thumb.png" alt="Receive QR card of the Bawa web wallet on desktop" width="270"></a></td></tr></tbody>
<tbody><tr><td><sub><sub><strong>Send</strong></sub></sub><br><a href="docs/preview/send-desktop.png"><img src="docs/preview/send-desktop-thumb.png" alt="Send flow of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Swap</strong></sub></sub><br><a href="docs/preview/swap-desktop.png"><img src="docs/preview/swap-desktop-thumb.png" alt="Swap screen of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Add Token</strong></sub></sub><br><a href="docs/preview/add-token-desktop.png"><img src="docs/preview/add-token-desktop-thumb.png" alt="Add Token dialog of the Bawa web wallet on desktop" width="270"></a></td></tr></tbody>
<tbody><tr><td><sub><sub><strong>Wallets</strong></sub></sub><br><a href="docs/preview/wallets-desktop.png"><img src="docs/preview/wallets-desktop-thumb.png" alt="Wallet management of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Security</strong></sub></sub><br><a href="docs/preview/security-desktop.png"><img src="docs/preview/security-desktop-thumb.png" alt="Security settings of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Activity</strong></sub></sub><br><a href="docs/preview/activity-desktop.png"><img src="docs/preview/activity-desktop-thumb.png" alt="Activity history of the Bawa web wallet on desktop" width="270"></a></td></tr></tbody>
</table>

### Mobile (390 px)

<table align="center">
<tbody><tr><td><sub><sub><strong>Home</strong></sub></sub><br><a href="docs/preview/home-mobile.png"><img src="docs/preview/home-mobile-thumb.png" alt="Home dashboard of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Assets</strong></sub></sub><br><a href="docs/preview/assets-mobile.png"><img src="docs/preview/assets-mobile-thumb.png" alt="Assets list of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Receive</strong></sub></sub><br><a href="docs/preview/receive-mobile.png"><img src="docs/preview/receive-mobile-thumb.png" alt="Receive QR card of the Bawa web wallet on mobile" width="150"></a></td></tr></tbody>
<tbody><tr><td><sub><sub><strong>Send</strong></sub></sub><br><a href="docs/preview/send-mobile.png"><img src="docs/preview/send-mobile-thumb.png" alt="Send flow of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Swap</strong></sub></sub><br><a href="docs/preview/swap-mobile.png"><img src="docs/preview/swap-mobile-thumb.png" alt="Swap screen of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Add Token</strong></sub></sub><br><a href="docs/preview/add-token-mobile.png"><img src="docs/preview/add-token-mobile-thumb.png" alt="Add Token dialog of the Bawa web wallet on mobile" width="150"></a></td></tr></tbody>
<tbody><tr><td><sub><sub><strong>Wallets</strong></sub></sub><br><a href="docs/preview/wallets-mobile.png"><img src="docs/preview/wallets-mobile-thumb.png" alt="Wallet management of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Security</strong></sub></sub><br><a href="docs/preview/security-mobile.png"><img src="docs/preview/security-mobile-thumb.png" alt="Security settings of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Activity</strong></sub></sub><br><a href="docs/preview/activity-mobile.png"><img src="docs/preview/activity-mobile-thumb.png" alt="Activity history of the Bawa web wallet on mobile" width="150"></a></td></tr></tbody>
</table>

Home is the portfolio dashboard with one-tap Copy on the address. Assets lists every token with live price and 24h change. Receive is the redesigned flat QR card (Ethereum here — pick any chain, then any token). Send is a single tap — review, then Send signs offline and broadcasts on EVM chains. Swap executes: quotes, approval, signing, broadcast and confirmation. Add Token adds by contract address, verified against the contract, with a pre-add preview. Wallets renames accounts and deletes per-account. Security holds auto-lock, backup and the password form. Activity is the wallet-switchable transaction history.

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

## Project history

Dated record of the build served by the live site (GitHub Pages). The live site always serves the latest published build of this branch; the bullets below record what was live, when. Bundle hashes belong here only — never in live claims (see `scripts/check-live-claim.mjs`).

- **Live build (2026-12-04)** — main `1ba17bac`, `index-3mGo74Ci.js` (gh-pages `a66b816d`); Starknet payer-page poll 3s to 10s (owner-delegated decision), vitest 180 files / 4,680 passed + 5 skipped, bundle total JS 5,008,658 / 6,000,000.
- **Live build (2026-12-04)** — main `cafe6cf0`, `index-CUfsEb2B.js` (gh-pages `d83dc134`); BSC + Base finish published (BSC via NodeReal, Base via Ankr Advanced API; payable 28 → 30), vitest 180 files / 4,678 passed + 5 skipped, bundle total JS 5,008,587 / 6,000,000.
- **Live build (2026-12-04)** — main `a3a9a246`, `index-C9wBy08H.js` (gh-pages `e6c59778`); follow-ups merged (balances-cache mode-scope fix, drift inventory 223 → 226), vitest 178 files / 4,613 passed + 5 skipped, bundle total JS 4,997,569 / 6,000,000.
- **Live build (2026-12-04)** — main `362ae228`, `index-BM0XGzmr.js` (gh-pages `5343647e`); residuals finish published.
- **Live build (2026-12-04)** — `index-C0k3mBlY.js` (gh-pages `e9a392fc`); payment-chain allowlist expansion published (Aptos + Starknet join, payable 26 → 28).
- **Live build (2026-12-04)** — main `77eea1c7`, `index-DMcxmDmV.js` (gh-pages `57f0b1ab`); UI/UX Redo 2 published.
- **Live build (2026-12-03)** — main `a93227b4`, `index-CkswwYQl.js` (gh-pages `a615e8c3`); fix-remainders R1-pins published — first published build to include the UI/UX next-phase redo (193/193 ledger rows, merged 2026-12-03).
- **Live build (2026-12-04)** — main `d436dfe3`, `index-CIFdVPkO.js` (gh-pages `5e2b8499`); fix-remainders merged (R2: TRX/TON chain-view fetchers, sign flips, stale-copy fixes, lint fix), vitest 172 files / 4,463 passed + 5 skipped. The fix-audit-3 branch build `index-DIBfX5lv.js` was superseded by the republish.
- **Live build (2026-12-02)** — main `4f9b33d9`, `index-BNPSPtru.js` (gh-pages `ba312f8f`); 56 fixes merged, vitest 163 files / 4,151 passed + 5 skipped. The branch build at the merged fix-audit-3 tip `9a8c5477` is `index-DIBfX5lv.js`, superseded by the 2026-12-04 republish.
- **Live build (2026-12-02)** — main `0a1963f2`, `index-4DSoDyeg.js` (gh-pages `4fd2a9ed`); UI/UX next-phase build, live earlier the same day (S1 tokens/prices, S2 live chart, S3 swap panel, S4 desktop shell, S5 API key, S6 payment pages).
- **Live build (2026-12-01)** — main `41091d58`, `index-BS8f8g4v.js`; the Showcase screenshots above were shot from this build (12h programme + Phase 11 fixes).

## Quickstart

Install Node **22** (`22.23.4` verified) and Python **3.13** (`3.13.18` verified). For the Android starter, also install **JDK 17** and **Android SDK 35**.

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

**Verified expected result:** in a clean clone of this branch, exit `0`, `457` checks pass, `0` fail. The output includes:

```text
All register-links checks passed
```

Bawa is an open-source reference for HD-wallet workflows and an AI Wallet Builder. Give it one plain request — "Create a Web wallet" — and it produces a real project from resources that actually exist: real derivation, real balances and prices from public endpoints, no invented figures, no fake money.

The example wallet can send on EVM chains via the single Send tap — the first live mainnet send succeeded 2026-11-29; non-EVM chains cannot broadcast, and nothing auto-sends. It is written for two readers: a developer — or an AI agent — building a wallet from scratch, and anyone who wants to understand how a self-custodial wallet actually works. If you want a wallet to hold funds, this is not it — see [If you want a wallet to use](#if-you-want-a-wallet-to-use).

Unlike a generated wallet tutorial, every step resolves to something real — a file in this repo, an entry in the registry, or a public endpoint. Nothing in the guide is a placeholder. What it cannot do is stated as plainly as what it can: the [capability map](docs/CAPABILITY-MAP.md) (the live readiness record) and the [mainnet gap assessment](docs/archive/mainnet-gap-assessment.md) (2026-11-14 record, superseded in part 2026-11-29 — EVM broadcast is live) and [Security and honest limits](#security-and-honest-limits) list the gaps instead of hiding them.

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

## The example web wallet

The web wallet in `apps/web` is a fully functional example wallet built using this guide. It runs entirely in the browser: create or import a wallet, add a watch-only wallet, and see real balances. It can send on EVM chains via the single Send tap (never auto-send); non-EVM chains cannot broadcast.

- Create, import (24/25 words) and watch-only wallets; multiple accounts from one phrase, bulk creation, inline rename and per-account delete on /wallets.
- 44 rows (22 native assets + 22 default tokens) with live prices and 24h change on every row. Watch-only wallets show real balances on the dashboard and /assets too, and a row whose balance cannot be checked stays visible with its honest error instead of vanishing.
- Receive with a QR card — three QR modes (address, payment request, share link) and seven card templates — plus copy and share. The dashboard hero shows the wallet's primary address with a one-tap Copy button (flips to "Copied!" for 2 s).
- Add Token adds a token by contract address, and can enable any of the 87 chains. An added token can be removed again from its asset detail (two taps).
- Send is a single tap: review, then Send signs offline and broadcasts on EVM chains. Swap executes: LI.FI + Velora quotes, exact-amount approval, offline signing, broadcast and confirmation (STON.fi for TON). Buy lists Ramp, MoonPay, Onramper, Banxa, Transak, Mercuryo and Coinbase on Receive — but none is set up yet, and each row says so plainly; no provider key has been configured.
- Security holds auto-lock (off by default, with a duration) and change password: the current password is verified by trial decrypt, the vault is re-encrypted, and the old password stops working. Activity is the wallet-switchable transaction history with counted progress ("Checked N of 30 chains…") and auto-retry on /track. History now covers 30 chains — the 9 Blockscout v2 chains joined in Phase 1 (2026-12-01), Aptos + Starknet joined with the payment-chain allowlist expansion (2026-12-04), and BSC + Base joined with the BSC/Base finish (2026-12-04) — BSC via NodeReal, Base via Ankr Advanced API; opbnb, metis, fantom, mode and hemi are still balance-only and need a keyed source (see [docs/DECISIONS.md](docs/DECISIONS.md)). (Corrected 2026-12-02, fix-audit-3 C-M15: was 27. Updated 2026-12-04: 26 → 28, Aptos + Starknet joined; 28 → 30, BSC + Base joined.)

To run it, follow [docs/CREATE-EXAMPLE-WALLET.md](docs/CREATE-EXAMPLE-WALLET.md). To understand how it fits together, read [How Bawa works](docs/HOW-IT-WORKS.md) — two Mermaid diagrams (how it starts, what it can do), each box traced to a real file.

## What Bawa has produced

One prompt in, a real project out — the builder routes the request to a starter, and the starter is a complete project, not a sketch: the **Web starter** (`apps/web`, React 19 + Vite + Tailwind, MIT), the **Android starter** (`apps/android`, Kotlin + Compose + Material 3, Apache-2.0), and the **machine-readable registries** (`registry/` — capabilities, engines, profiles, and UI), so a builder (human or agent) works from data, not from prose.

## Chain support

The example wallet supports **87 chains**: btc, eth, trx, ton, sol, bsc, matic, arb, op, base, avax, ltc, doge, gnosis, celo, linea, mantle, scroll, opbnb, metis, aurora, fantom, zksync, cronos, kava, filecoin, zora, mode, fraxtal, berachain, sei, arbnova, worldchain, manta, unichain, ink, abstract, soneium, apechain, sonic, hyperevm, monad, ronin, immutable, fuse, velas, syscoin, theta, iotex, xlayer, boba, taiko, astar, telos, conflux, core, songbird, rootstock, pulsechain, xdc, chiliz, etc, flare, zetachain, hemi, bob, flowevm, cosmos, osmosis, xrp, stellar, polkadot, near, aptos, tezos, algorand, hedera, injective, celestia, dydx, seicosmos, axelar, noble, juno, cardano, kaspa, starknet. Twenty-two are enabled by default (the curated set: btc, eth, trx, ton, sol, bsc, matic, arb, op, base, avax, ltc, doge, gnosis, celo, linea, mantle, scroll, opbnb, metis, aurora, fantom); the other 65 are reachable via Add Token. The list is `SUPPORTED_CHAINS` in `apps/web/src/wallet/chains.ts` and `chainSupport` in `registry/capabilities.json`.

Do not confuse that number with the guide's number. The guide covers the full Trust Wallet Core registry of **168 chains** (168 entries re-counted at the 4.9.3 tag, 2026-12-02, fix-audit-2 Lane B). The example wallet supports 87 of them, 22 enabled by default. Add Token adds more tokens by contract address and can enable any of the 87 chains; a chain outside the 87 cannot be added from the wallet, it needs a change to the registry first.

Network operations are verified for btc, eth, trx, ton only. The other 83 chains are not network-verified; see the [docs index](docs/index.md) for the per-chain status.

## How it works

![Bawa architecture: purpose, HD core, vault, providers, outputs, send flow and storage](docs/diagrams/architecture.svg)

![One phrase, one account, 87 chains](docs/diagrams/explainer.svg)

How it fits together — the full box-by-box trace is in [How Bawa works](docs/HOW-IT-WORKS.md).

The guide (`docs/`, sixteen sections, plus the machine-readable `registry/`) tells a person — or an AI agent — how to build a complete wallet from resources that actually exist. The example web wallet (`apps/web/`) is the working proof of that guide. The builder (`scripts/build-wallet.mjs`, `tools/bawa_cli.py`) routes one plain request to the right starter and build steps.

[How Bawa works](docs/HOW-IT-WORKS.md) explains it in plain terms, with two Mermaid diagrams kept as text in the Markdown file — not images — so they stay in step with the code. The full step-by-step version is [Create the example web wallet](docs/CREATE-EXAMPLE-WALLET.md).

## Documentation

The single entry point for Bawa documentation is [docs/index.md](docs/index.md).

| You need | Read |
| --- | --- |
| Full manual | [docs/README-FULL.md](docs/README-FULL.md) — the previous 1,333-line README (89,229 bytes), substantially reworked from the e3b65fb8 root README — not a verbatim copy |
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
| Credits | [docs/CREDITS.md](docs/CREDITS.md) |
| Licence | [LICENSE](LICENSE) |

## Configuration

| Item | Value or command |
| --- | --- |
| Builder request | `"Create a Web wallet"`; use a multi-chain request for those targets |
| Android create | No one-prompt create — scaffold it with `node scripts/generate-project.mjs android-wallet` (see [Sample requests](docs/sample-requests.md)) |
| Menu launcher | `python3 tools/bawa_cli.py` |
| Routed launcher | `python3 tools/bawa_cli.py --route "Create a Web wallet"` |
| Wallet engine | `@trustwallet/wallet-core` `4.9.3` |
| Web starter libraries | `@scure/bip39` `2.4.0`; test oracles `bip39` `3.1.2` (bitcoinjs/bip39), `decimal.js` `10.6.0`, `mnemonic-words` `2.0.0`; Python `mnemonic==0.21` (trezor/python-mnemonic). See ADR-0005. |

`decimal.js` is the differential-test oracle for the BigInt `decimal.ts`; `dinero.js` was removed by the token-verify programme.

Use the starters:

- [Web starter](WALLET_BUILDER.md): `apps/web` — React 19 + Vite + Tailwind; MIT.
- [Android starter](WALLET_BUILDER.md): `apps/android` — Kotlin + Compose + Material 3; Apache-2.0.

![Bawa Balanced UI direction for builder output](docs/ui-ux-assets/direction-04-bawa-balanced.png)

*Bawa Balanced UI direction for builder output — not a screenshot of the running starter.*

Design direction (owner decision, 2026-11-27): style B — polished financial style everywhere, illustration only for brand moments (the QR share-card templates, the Welcome illustration), with a tiny fraction of the paper/comic theme kept. The build live on GitHub Pages is always the latest published build of this branch. The design system ([docs/DESIGN-SYSTEM.md](docs/DESIGN-SYSTEM.md)) was rewritten to style B alongside it.

## Security and honest limits

Use Bawa as a reference for [HD-wallet workflows](docs/README-FULL.md) and as a [builder](WALLET_BUILDER.md) that turns one plain request into a real, buildable project. It is **not** a hosted wallet, custody service, or exchange.

- Mainnet send/broadcast is implemented for EVM chains only (single Send tap, never auto-send); the first live mainnet send succeeded 2026-11-29 (OP Mainnet, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250). Non-EVM chains cannot broadcast. The repository is mainnet-first in direction but testnet-safe in behaviour; read the [capability map](docs/CAPABILITY-MAP.md) and the [mainnet gap assessment](docs/archive/mainnet-gap-assessment.md) (2026-11-14 record, superseded in part 2026-11-29).
- The example wallet has sent one transaction on OP Mainnet (2026-11-29); it has no backup store for the vault, and recovery rehearsal has never been executed. If you want a ready-made wallet to hold funds, use a production wallet instead.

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

If you build something with Bawa, open an issue and it will be listed under [What Bawa has produced](#what-bawa-has-produced).

## Contributors

Thanks to everyone who has contributed to Bawa.

<a href="https://github.com/Pr3eve6ti2o/bawa/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=Pr3eve6ti2o/bawa" alt="Bawa contributors" />
</a>

You will be listed here.

## Licence

MIT — see [LICENSE](LICENSE).

## Maintainers

The repository owner, **Pr3eve6ti2o**, maintains Bawa.

## Credits

Bawa stands on open-source work — the full list, with licences, is in [docs/CREDITS.md](docs/CREDITS.md). The engine is [Trust Wallet Core](https://github.com/trustwallet/wallet-core); the EVM registry is validated against [ethereum-lists/chains](https://github.com/ethereum-lists/chains); swaps run on [Velora](https://github.com/VeloraDEX/sdk) and LI.FI; address-poisoning rules come from [Kenning](https://github.com/getkenning/kenning).

Two repos the survey flagged — a wallet stealer and a bot that leaked credentials — are deliberately not credited here; both were studied defensively only. See [docs/SECURITY-RESEARCH.md](docs/SECURITY-RESEARCH.md).
