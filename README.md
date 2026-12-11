# Bawa

[![CI build status for main](https://github.com/Pr3eve6ti2o/bawa/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Pr3eve6ti2o/bawa/actions/workflows/ci.yml?query=branch%3Amain)
[![MIT licence](https://img.shields.io/github/license/Pr3eve6ti2o/bawa)](LICENSE)
[![GitHub stars](https://img.shields.io/github/stars/Pr3eve6ti2o/bawa?style=social)](https://github.com/Pr3eve6ti2o/bawa)
[![GitHub forks](https://img.shields.io/github/forks/Pr3eve6ti2o/bawa?style=social)](https://github.com/Pr3eve6ti2o/bawa/fork)
[![Last commit](https://img.shields.io/github/last-commit/Pr3eve6ti2o/bawa/main)](https://github.com/Pr3eve6ti2o/bawa/commits/main)
[![Live demo](https://img.shields.io/badge/demo-live-brightgreen)](https://pr3eve6ti2o.github.io/bawa)
[![Free or Paid guide](https://img.shields.io/badge/free%20%2F%20paid-guide-blue)](docs/FREE-PAID-GUIDE.md)

**One plain request in, a real, buildable wallet project out.**

![Home dashboard of the Bawa example web wallet on desktop](docs/preview/home-desktop.png)

**[Try the example wallet live](https://pr3eve6ti2o.github.io/bawa)** — no install, no clone. It serves the latest build of this branch.

**Known limitation (GitHub Pages hosting):** deep links (e.g. `/send`, `/swap`, `/activity-timeline`) return HTTP 404, Pages has no server-side SPA rewrites, but the app still boots via the `404.html` fallback and renders the correct screen (verified in a real browser, 2026-12-02). Anything that judges by status (link unfurlers, crawlers, uptime monitors) sees the page as missing; each deep-link load also logs one console error for the document's own 404. Serving from hosting that rewrites all paths to `index.html` with a 200 would fix the status. (Recorded 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1I-F01.)

**95 chains** in the example wallet (22 enabled by default) · **168 chains** in the guide · **23 default tokens** · **457 checks** (429 smoke + 28 register-links, `tools/hdwallet-gen`) passing in a clean clone · **first live mainnet send succeeded 2026-11-29** — EVM broadcast via the single Send tap, never auto-send.

New here? Read [What Bawa is](#what-bawa-is), then [Create your own](#create-your-own) to build one. Building with an AI agent? Start at [docs/BUILD-WITH-PROMPTS.md](docs/BUILD-WITH-PROMPTS.md) — the ordered prompt sequence every entry document routes to. If you want the code map instead, read [ARCHITECTURE.md](ARCHITECTURE.md); if you want the build rules, read [CONSTRAINTS.md](CONSTRAINTS.md).

<details>
<summary>Contents</summary>

- [Showcase](#showcase)
- [Create your own](#create-your-own)
- [Getting started](#getting-started)
- [The example web wallet](#the-example-web-wallet)
- [What Bawa has produced](#what-bawa-has-produced)
- [Chain support](#chain-support)
- [What's new — development timeline](#whats-new--development-timeline)
- [How it works](#how-it-works)
- [Documentation](#documentation)
- [Configuration](#configuration)
- [Security and honest limits](#security-and-honest-limits)
- [If you want a wallet to use](#if-you-want-a-wallet-to-use)
- [Contributing](#contributing)
- [Contributors](#contributors)
- [Licence](#licence)
- [Maintainers](#maintainers)
- [Credits](#credits)

</details>

## What Bawa is

Bawa is an open-source reference for HD-wallet workflows and an AI Wallet Builder: give it one plain request, "Create a Web wallet", and it produces a real, buildable wallet project from resources that actually exist (real derivation, real balances and prices from public endpoints, no invented figures, no fake money).

**What it builds:** a self-custodial multi-chain HD wallet, a web starter (React 19 + Vite + Tailwind) and an Android watch-only starter (Kotlin + Compose + Material 3), plus the machine-readable registries the builder routes from. The example web wallet in `apps/web` is the working proof: create or import a wallet, see real balances, send on EVM chains.

**Who it is for:** a developer, or an AI agent, building a wallet from scratch, and anyone who wants to understand how a self-custodial wallet actually works. If you want a wallet to hold funds, this is not it — see [If you want a wallet to use](#if-you-want-a-wallet-to-use).

## Showcase

Real screenshots of the example web wallet running from this branch, shot 2026-12-05 from the live site — the build published 2026-12-04 (UI/UX Redo 2; see [What's new — the development timeline](docs/DEVELOPMENT-TIMELINE.md) for the dated build record). The shots show the post-Redo-2 UI, including the S1 tokens/prices, S2 live chart, S3 swap panel, S4 desktop shell, S5 API key and S6 payment pages work. The live demo always serves the latest published build of this branch. **The Receive shots predate the 2026-12-07 receive-fit rebuild**, which compacted the Receive screen (QR 160 → 120 px, footer hidden on Receive below desktop, main bottom padding 96 → 24 px, bottom nav fixed below 430 px) so Share fits at 1.00 viewports at 1280, 390 and 412 px — the live wallet's Receive screen is shorter than the shot shows. Desktop shots are 1280 px, mobile shots are 390 px; the Home shot shows the dashboard, the wallet homepage. All shots use a fresh unfunded test wallet (zero balances, live prices); each Receive QR code encodes its own disposable wallet's address. The Receive shots here show Ethereum; the BNB QR card, with the real BNB header icon, is in `docs/preview/lane4-bnb-header/`. No screen scrolls sideways at either width. Click any shot to open it full-size.

<!-- Showcase grids: Desktop is a 3-column table, Mobile is a 3-column table, in the style of the Ivy Wallet README. Both grids are RAW HTML <table> on purpose — do NOT convert them back to Markdown tables. A Markdown table forces an empty <thead> row (a 13 px blank strip) and GitHub's primer CSS stripes every second <tr> pale grey (.markdown-body table tr:nth-child(2n), primer.css) — no Markdown or inline style can switch either off. A raw table with no <thead> has no blank row, and one <tbody> per data row makes every row the first child of its parent, so nth-child(2n) never matches and there is no striping. Both verified 2026-12-01: the render API returns the <tbody>-per-row structure unchanged, and a local harness using GitHub's own primer CSS reproduces the live page's measurements exactly. Each cell is a small title above a fixed-width image: <sub><sub><strong>Name</strong></sub></sub><br><img ... width="270"> (Desktop) or width="150" (Mobile). GitHub renders a table column by dividing the content width, and an image can never render wider than its cell (img max-width:100%): at 390 px the table is ~324 px wide, so a 3-across cell is ~108 px (minus ~27 px cell padding) and shots render ~81 px. That is why both grids are 3-across: a width attribute alone cannot make a phone shot bigger — only fewer columns can. Desktop shots are width="270" so the 3-column table fills the ~838-861 px article (max-content 3 x (270+26) = ~888 px, capped at the article width by max-width:100%, images then render at the cell width, ~252-260 px); width="250" leaves the table 832 px wide. Desktop 3-across also fixes round 4's row of one shot plus three empty cells, and lifts the desktop phone render from ~54 px to ~81 px. Mobile stays width="150" even though its table is only ~532 px wide on desktop: widening portrait shots is expensive — width="180" costs +195 px of page height for +90 px of table width, and filling the article would cost about +700 px of page height — so the Mobile table is centred with align="center" and the void is split evenly on both sides. Do NOT go back to 4-across for Desktop (the 9th shot leaves a row with one shot and three empty cells) or to 4-across for Mobile (phone shots shrink to ~54 px) or to 2-across (the grids grow taller than the round-2 page the owner rejected as too big). Titles MUST stay in nested <sub><sub>: GitHub strips <small> entirely (proven 2026-12-01 via the markdown render API), so <small> titles render full-size and the long words (Security, Activity) force the columns past a phone and clip the last column; <sub> survives sanitisation and shrinks the words enough to fit. Desktop and mobile shots live in separate grids because they are different shapes. To extend a grid, add a <td> cell to a <tr> (three per row) with a title and descriptive alt text, keeping one <tbody> per row. Option E (2026-12-04, owner-delegated decision): the grid shots are CROPPED THUMBNAILS, new assets docs/preview/*-thumb.png — the full desktop + mobile showcase is kept (Option B, dropping the desktop grid, was rejected). Each thumbnail is the top 65% of its screenshot (desktop 1280x520, mobile 390x548). The round-5 model estimated the @1280 grid total at ~1,275 px and the @390 total at ~641 px, but the live re-measurement (2026-12-06) found the whole Showcase section spans 1,927 px @1280 and 1,994 px @390 (content 1,705 px / 1,532 px) — the estimate counted only the image grids, not the intro paragraph, per-shot descriptions and 'Create your own' block. (Re-measured 2026-12-06 after the Showcase re-shoot: desktop QR bottom still 714 px, mobile QR bottom 690 px; both QR exceptions unchanged.) Two exceptions keep their QR code whole: receive-mobile-thumb is 390x735 (87%) and receive-desktop-thumb is 1280x732 (91.5%), cut just below the QR box — a half QR would be unscannable and look broken. (Re-measured 2026-12-05: the redesigned QR card sits lower, QR bottom 714 px in the 800 px desktop shot, so the desktop exception grew from 700 to 732; mobile unchanged.) Every thumbnail is wrapped in <a href> to its full-size source, so the intro's 'Click any shot to open it full-size' is true. The hero above (line 12) stays the full home-desktop.png. To re-shoot, replace both the full shot and its thumbnail; to re-crop, re-run the crop from the full shot. -->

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

## Create your own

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

## Getting started

Install Node **22** (`22.23.4` verified) and Python **3.13** (`3.13.18` verified). For the Android starter, also install **JDK 17** and **Android SDK 35**.

```sh
git clone --branch main https://github.com/Pr3eve6ti2o/bawa.git
cd bawa
```

Start the one-prompt workflow from the repo root:

```sh
node scripts/build-wallet.mjs "Create a Web wallet"
```

That classifies the request, generates the project into `generated/<profile-id>`, verifies it and writes a JSON report — see [WALLET_BUILDER.md](WALLET_BUILDER.md) for the twelve steps it runs.

Replace the Web request with a multi-chain request for those targets. There is no one-prompt Android create: the Android starter is watch-only and cannot create a wallet on-device, so `build-wallet` rejects Android create requests at the planner (`create: NOT_SUPPORTED` in `registry/profiles.json`). Scaffold the Android starter explicitly with `node scripts/generate-project.mjs android-wallet` — see [Sample requests](docs/sample-requests.md). Or use the menu launcher:

```sh
python3 tools/bawa_cli.py
```

To run the example web wallet directly, follow [Create the example web wallet](docs/CREATE-EXAMPLE-WALLET.md): `cd apps/web && npm ci && npm run build && npm run preview`.

Then open `http://localhost:4173`. You should see the Welcome screen, with Create, Import, and watch-only options. If the Welcome screen does not appear, check the troubleshooting table in [the full manual](docs/README-FULL.md) before assuming the build is broken.

Check the generator from the repo root:

```sh
cd tools/hdwallet-gen && npm ci && npm test
```

**Verified expected result:** in a clean clone of this branch, exit `0`, `457` checks pass, `0` fail (last re-run 2026-12-03 at `9a8c5477`; no file in the suite has changed since, so the figure stands at `5937f5d4`). The output includes:

```text
All register-links checks passed
```

Bawa is an open-source reference for HD-wallet workflows and an AI Wallet Builder. Give it one plain request, "Create a Web wallet", and it produces a real project from resources that actually exist: real derivation, real balances and prices from public endpoints, no invented figures, no fake money.

The example wallet can send on EVM chains via the single Send tap — the first live mainnet send succeeded 2026-11-29; non-EVM chains cannot broadcast, and nothing auto-sends. It is written for two readers: a developer, or an AI agent, building a wallet from scratch, and anyone who wants to understand how a self-custodial wallet actually works. If you want a wallet to hold funds, this is not it — see [If you want a wallet to use](#if-you-want-a-wallet-to-use).

Unlike a generated wallet tutorial, every step resolves to something real — a file in this repo, an entry in the registry, or a public endpoint. Nothing in the guide is a placeholder. What it cannot do is stated as plainly as what it can: the [capability map](docs/CAPABILITY-MAP.md) (the live readiness record) and the [mainnet gap assessment](docs/archive/mainnet-gap-assessment.md) (2026-11-14 record, superseded in part 2026-11-29 — EVM broadcast is live) and [Security and honest limits](#security-and-honest-limits) list the gaps instead of hiding them.

**Ask yourself:**

1. Where do your wallet's keys live — on your machine, or on someone else's server?
2. Where does each balance come from — a real public endpoint, or a number something made up?
3. Could your wallet send funds without you meaning it to?

Bawa exists so you can answer all three from the code, not from a promise. Keys are generated and held locally in the browser. Balances and prices come from public read-only endpoints. Broadcast is EVM-only and only on your explicit Send tap, so the example wallet cannot send funds without you meaning it to.

- **Self-custodial by construction.** Keys are generated and held locally in the browser; your recovery phrase never leaves your machine. See [How Bawa works](docs/HOW-IT-WORKS.md).
- **Real data only.** Balances and prices come from public read-only endpoints. When a provider cannot be reached, a balance shows as unavailable — never as an invented figure. See [Chain support](#chain-support).
- **95 chains out of the box, 168 in the guide.** The example wallet ships with 95 chains (22 enabled by default) and 23 default tokens. The guide covers the full Trust Wallet Core registry of 168 chains. See [Chain support](#chain-support).
- **Built on Trust Wallet Core 4.9.3.** The wallet engine is Trust Wallet Core as WebAssembly, loaded by a React 19 + Vite + Tailwind web starter and a Kotlin + Compose + Material 3 Android starter. See [Configuration](#configuration).

> If Bawa helped you, please give it a star. ⭐ It costs nothing, it tells other builders this reference is worth their time, and it is the simplest way to support an open-source project maintained by one person. Thank you.

If you arrived looking for a wallet to hold funds, read [If you want a wallet to use](#if-you-want-a-wallet-to-use) first. Bawa is builder material, not a wallet product.

## The example web wallet

The web wallet in `apps/web` is a fully functional example wallet built using this guide. It runs entirely in the browser: create or import a wallet, add a watch-only wallet, and see real balances. It can send on EVM chains via the single Send tap (never auto-send); non-EVM chains cannot broadcast.

- Create, import (24/25 words) and watch-only wallets; multiple accounts from one phrase, bulk creation, inline rename and per-account delete on /wallets.
- 22 rows for the default token set (22 native assets + 22 default tokens, grouped by token across chains — the 23rd default token, Starknet ETH, never appears in rows: its chain has no verified balance, so it is offered only in the payment picker) with live prices and 24h change on every row. A funded wallet shows more rows for tokens it holds (32 distinct asset links on a funded watch-only wallet). Watch-only wallets show real balances on the dashboard and /assets too, and a row whose balance cannot be checked stays visible with its honest error instead of vanishing.
- Receive with a QR card, three QR modes (address, payment request, share link) and seven card templates, plus copy and share. The dashboard hero shows the wallet's primary address with a one-tap Copy button (flips to "Copied!" for 2 s).
- Add Token discovers tokens by name or ticker (verified multi-chain results) or by contract address, and can enable any of the 95 chains. Assets search is the narrower field — "Search your assets", held tokens only — and signposts Add token as the wider search. An added token can be removed again from its asset detail (two taps).
- Send is a single tap: review, then Send signs offline and broadcasts on EVM chains. Swap executes: LI.FI + Velora quotes, exact-amount approval, offline signing, broadcast and confirmation (STON.fi for TON). Buy is one honest panel on Receive: no provider (Ramp, MoonPay, Onramper, Banxa, Transak, Mercuryo, Coinbase) is set up yet, so the panel says so plainly with Back at the top and a Receive-instead route — no provider picker and no key or onboarding internals while unconfigured.
- Security holds auto-lock (off by default, with a duration; it binds a password vault only — with no password set the control is disabled with its explanation, because there is nothing to lock) and change password: the current password is verified by trial decrypt, the vault is re-encrypted, and the old password stops working. Activity is the wallet-switchable transaction history with counted progress ("Checked N of 30 chains…") and auto-retry on /track. History now covers 30 chains, the 9 Blockscout v2 chains joined in Phase 1 (2026-12-01), Aptos + Starknet joined with the payment-chain allowlist expansion (2026-12-04), and BSC + Base joined with the BSC/Base finish (2026-12-04), BSC via NodeReal, Base via Ankr Advanced API; opbnb, metis, fantom, mode and hemi are still balance-only and need a keyed source (see [docs/DECISIONS.md](docs/DECISIONS.md)). The 8 chains added 2026-12-09 (robinhood, arc, plasma, stable, pharos, sui, provenance, hyperliquid) have no verified history yet: the first five have verified balances, the last three are derive-only. (Corrected 2026-12-02, fix-audit-3 C-M15: was 27. Updated 2026-12-04: 26 → 28, Aptos + Starknet joined; 28 → 30, BSC + Base joined. Updated 2026-12-11: 8 new chains have no verified history.)

To run it, follow [docs/CREATE-EXAMPLE-WALLET.md](docs/CREATE-EXAMPLE-WALLET.md). To understand how it fits together, read [How Bawa works](docs/HOW-IT-WORKS.md) — two Mermaid diagrams (how it starts, what it can do), each box traced to a real file. The next section names what the builder has produced from requests like yours; the section after that names which chains the wallet supports and which operations each chain can actually do.

## What Bawa has produced

One prompt in, a real project out — the builder routes the request to a starter, and the starter is a complete project, not a sketch: the **Web starter** (`apps/web`, React 19 + Vite + Tailwind, MIT), the **Android starter** (`apps/android`, Kotlin + Compose + Material 3, Apache-2.0), and the **machine-readable registries** (`registry/` — capabilities, engines, profiles, and UI), so a builder (human or agent) works from data, not from prose.

## Chain support

The example wallet supports **95 chains**: btc, eth, trx, ton, sol, bsc, matic, arb, op, base, avax, ltc, doge, gnosis, celo, linea, mantle, scroll, opbnb, metis, aurora, fantom, zksync, cronos, kava, filecoin, zora, mode, fraxtal, berachain, sei, arbnova, worldchain, manta, unichain, ink, abstract, soneium, apechain, sonic, hyperevm, monad, ronin, immutable, fuse, velas, syscoin, theta, iotex, xlayer, boba, taiko, astar, telos, conflux, core, songbird, rootstock, pulsechain, xdc, chiliz, etc, flare, zetachain, hemi, bob, flowevm, cosmos, osmosis, xrp, stellar, polkadot, near, aptos, tezos, algorand, hedera, injective, celestia, dydx, seicosmos, axelar, noble, juno, cardano, kaspa, starknet, robinhood, arc, plasma, stable, pharos, sui, provenance, hyperliquid. Twenty-two are enabled by default (the curated set: btc, eth, trx, ton, sol, bsc, matic, arb, op, base, avax, ltc, doge, gnosis, celo, linea, mantle, scroll, opbnb, metis, aurora, fantom); the other 73 are reachable via Add Token. The list is `SUPPORTED_CHAINS` in `apps/web/src/wallet/chains.ts` and `chainSupport` in `registry/capabilities.json`. (Updated 2026-12-11: 87 → 95, the 8 chains added 2026-12-09.)

Do not confuse that number with the guide's number. The guide covers the full Trust Wallet Core registry of **168 chains** (168 entries re-counted at the 4.9.3 tag, 2026-12-02, fix-audit-2 Lane B). The example wallet supports 95 of them, 22 enabled by default. Add Token adds more tokens by name, ticker or contract address and can enable any of the 95 chains; a chain outside the 95 cannot be added from the wallet, it needs a change to the registry first.

Verification is per operation, not one number: 71 of the 95 chains have verified balance reads and 30 have verified history, while signing covers 69 chains (65 EVM plus BTC, TRX, TON, SOL) and broadcast is EVM-only. See the [docs index](docs/index.md) for the per-chain status. For the per-chain, per-operation status (derive, restore, receive, balance, history, fee-quote, signing, simulation), see the [capability map](docs/CAPABILITY-MAP.md) and the capability table in [WALLET_BUILDER.md](WALLET_BUILDER.md) — a chain is available for an operation only when that table says so.

## What's new — development timeline

The project's dated build record lives in the in-app "What's new" section (`/activity-timeline` in the live wallet; renamed from "Development activity" on 2026-12-11 so "Activity" means transactions only) and its written companion, [docs/DEVELOPMENT-TIMELINE.md](docs/DEVELOPMENT-TIMELINE.md). The timeline is generated at build time from git history: 35 active days from 5 October to 10 December 2026, 3,388 commits, 793,578 lines changed (+637,296 / −156,282) across 6,972 file changes. (Figures are the timeline data file's own counts — `apps/web/src/wallet/activity-timeline-data.ts`, generated 2026-12-10 from commit `decc8f3` — not a `git rev-list` count, which counts commits differently.) The latest day, 10 December 2026, covers 49 commits, Documentation (4), Interface polish (4), History (3) and Security (2) among them. The day before, 9 December 2026, covers 17 commits, Prices (5), Chain support (1), the D7 / H1 / 429 fixes (1) and Documentation (1) among them. (Updated 2026-12-11.)

## How it works

![Bawa architecture: purpose, HD core, vault, providers, outputs, send flow and storage](docs/diagrams/architecture.svg)

![One phrase, one account, 95 chains](docs/diagrams/explainer.svg)

How it fits together — the full box-by-box trace is in [How Bawa works](docs/HOW-IT-WORKS.md).

The guide (`docs/`, sixteen sections, plus the machine-readable `registry/`) tells a person, or an AI agent, how to build a complete wallet from resources that actually exist. The example web wallet (`apps/web/`) is the working proof of that guide. The builder (`scripts/build-wallet.mjs`, `tools/bawa_cli.py`) routes one plain request to the right starter and build steps.

[How Bawa works](docs/HOW-IT-WORKS.md) explains it in plain terms, with two Mermaid diagrams kept as text in the Markdown file, not images, so they stay in step with the code. The full step-by-step version is [Create the example web wallet](docs/CREATE-EXAMPLE-WALLET.md).

## Documentation

The single entry point for Bawa documentation is [docs/index.md](docs/index.md). Every document below has one home; if the fact you need is not in this table, start from that index — it lists the full guide set by quadrant (tutorials, how-to, reference, explanation).

| You need | Read |
| --- | --- |
| Docs index | [docs/index.md](docs/index.md) |
| Guide map | [docs/README.md](docs/README.md) |
| Free or Paid | [docs/FREE-PAID-GUIDE.md](docs/FREE-PAID-GUIDE.md) — Free and Paid paths side by side for every chain and service; the per-chain decision table for the 30 payable chains |
| Free infrastructure | [docs/FREE-INFRASTRUCTURE.md](docs/FREE-INFRASTRUCTURE.md) — 47 verified free providers (16 RPC, 13 price/market-data, 14 explorers/indexers, 4 other), each with its free limit read from the provider's own page 2026-12-07 |
| Wallet inventory | [docs/WALLET-INVENTORY.md](docs/WALLET-INVENTORY.md) — the counted state of the live web wallet: 25 routes, 23 screen components, 95 chains, 30 with verified history, every claim traced to its file |
| Wallet UI templates | [docs/WALLET-UI-TEMPLATES.md](docs/WALLET-UI-TEMPLATES.md) — ten new screen templates T9–T18 from 20 verified GitHub UI repositories, with licences and reuse warnings |
| Full manual | [docs/README-FULL.md](docs/README-FULL.md) — the previous 1,333-line README (89,170 bytes), substantially reworked from the e3b65fb8 root README — not a verbatim copy |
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

### Build-time environment variables (`VITE_*`)

All eleven are optional — the wallet runs without any of them, and a feature whose key is missing says so instead of inventing data (Buy rows report "Not set up yet"; history for a key-gated chain stays unavailable). Default for every variable: unset. The full key story, including the Relay proxy and the no-config-slot cases, is `docs/CREATE-THIS-SPEC.md` §20.

| Variable | Unlocks |
| --- | --- |
| `VITE_ANKR_API_KEY` | Base history via the Ankr Advanced API multichain endpoint (`apps/web/src/wallet/adapters/ankr.ts`) |
| `VITE_NODEREAL_API_KEY` | BNB Smart Chain history via NodeReal (`apps/web/src/wallet/adapters/nodereal.ts`) |
| `VITE_RELAY_PROXY_URL` | Relay swap quotes via your proxy — no key in the app (`apps/web/src/wallet/relay-quotes.ts`) |
| `VITE_COINGECKO_DEMO_KEY` | CoinGecko demo-tier price API key, sent as `x-cg-demo-api-key` (`apps/web/src/wallet/prices.ts`) |
| `VITE_RAMP_HOST_API_KEY` | Ramp buy provider (`apps/web/src/wallet/buy-providers.ts`) |
| `VITE_MOONPAY_API_KEY` | MoonPay buy provider — publishable key only, never the secret key (`apps/web/src/wallet/buy-providers.ts`) |
| `VITE_ONRAMPER_API_KEY` | Onramper buy provider (`apps/web/src/wallet/buy-providers.ts`) |
| `VITE_BANXA_PARTNER_REF` | Banxa buy provider — partner subdomain for the referral path (`apps/web/src/wallet/buy-providers.ts`) |
| `VITE_MERCURYO_WIDGET_ID` | Mercuryo buy provider — widget ID in the redirect URL (`apps/web/src/wallet/buy-providers.ts`) |
| `VITE_COINBASE_ONRAMP_APP_ID` | Coinbase Onramp buy provider — public project ID (`apps/web/src/wallet/onramp.ts`) |
| `VITE_WALLETCONNECT_PROJECT_ID` | Currently unused — WalletConnect was removed; named only as the restore path in tests and docs |

Where a value goes: put it in `apps/web/.env` — copy `apps/web/.env.example` and fill in the values you need — or export it in your shell, or set it as a CI secret at build time. These are build-time variables: Vite inlines them into the public bundle, so treat every value as public and never commit a real key (`.env` is gitignored).

Use the starters:

- [Web starter](WALLET_BUILDER.md): `apps/web` — React 19 + Vite + Tailwind; MIT.
- [Android starter](WALLET_BUILDER.md): `apps/android` — Kotlin + Compose + Material 3; Apache-2.0.

![Bawa Balanced UI direction for builder output](docs/ui-ux-assets/direction-04-bawa-balanced.png)

*Bawa Balanced UI direction for builder output — not a screenshot of the running starter.*

Design direction (owner decision, 2026-11-27): style B — polished financial style everywhere, illustration only for brand moments (the QR share-card templates, the Welcome illustration), with a tiny fraction of the paper/comic theme kept. The build live on GitHub Pages is always the latest published build of this branch. The design system ([docs/DESIGN-SYSTEM.md](docs/DESIGN-SYSTEM.md)) was rewritten to style B alongside it.

## Security and honest limits

Use Bawa as a reference for [HD-wallet workflows](docs/README-FULL.md) and as a [builder](WALLET_BUILDER.md) that turns one plain request into a real, buildable project. It is **not** a hosted wallet, custody service, or exchange. The full security policy, what is supported, what must never be published, and how to report, is [SECURITY.md](SECURITY.md).

- Mainnet send/broadcast is implemented for EVM chains only (single Send tap, never auto-send); the first live mainnet send succeeded 2026-11-29 (OP Mainnet, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250). Non-EVM chains cannot broadcast. The repository is mainnet-first in direction but testnet-safe in behaviour; read the [capability map](docs/CAPABILITY-MAP.md) and the [mainnet gap assessment](docs/archive/mainnet-gap-assessment.md) (2026-11-14 record, superseded in part 2026-11-29).
- The example wallet has sent one transaction on OP Mainnet (2026-11-29); it has no backup store for the vault, and recovery rehearsal has never been executed. If you want a ready-made wallet to hold funds, use a production wallet instead.

### Passphrase policy

Bawa uses BIP-39, 24 words, with an empty BIP-39 passphrase. Record the passphrase policy alongside the mnemonic: the same mnemonic with a different passphrase is a different wallet.

If a restored wallet looks empty, re-derive your recorded first address with the recorded path and recorded BIP-39 passphrase policy. If it matches, the restore used the recorded inputs — that alone does not prove funds exist. If the recorded first address itself shows no funds on the recorded network, do not conclude the funds were never sent to that address: the address may have received and subsequently spent funds. Never re-fund a guess. See the [full manual](docs/README-FULL.md) for the troubleshooting table.

Found a security issue? Report it privately through [GitHub's private vulnerability reporting](https://github.com/Pr3eve6ti2o/bawa/security/advisories/new), never in a public issue, and never include a mnemonic, private key or other recovery material, in an issue, a screenshot, or a support message. See the [vulnerability disclosure procedure](docs/SECURITY.md#vulnerability-disclosure-procedure).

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

Two repos the survey flagged, a wallet stealer and a bot that leaked credentials, are deliberately not credited here; both were studied defensively only. See [docs/SECURITY-RESEARCH.md](docs/SECURITY-RESEARCH.md).
