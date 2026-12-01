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

Real screenshots of the example web wallet running from this branch, taken with a fresh unfunded test wallet (zero balances, live prices). Desktop shots are 1280 px, mobile shots are 390 px. The Home shot shows the dashboard, the wallet homepage.

Every key screen of the wallet, desktop (1280 px) and mobile (390 px), shot 2026-12-01 from the live site serving the `41091d58` build (`index-BS8f8g4v.js`) — the build with the 12h programme + Phase 11 fixes. The live demo always serves the latest published build of this branch. The Receive shots here show Ethereum; the BNB QR card, with the real BNB header icon, is in `docs/preview/lane4-bnb-header/`. All shots use a fresh unfunded test wallet (zero balances, live prices); each Receive QR code encodes its own disposable wallet's address. No screen scrolls sideways at either width.

<!-- Showcase grids are plain 4-column markdown tables, four shots across, in the style of the Ivy Wallet README. Each cell is a small title above a fixed-width image: <sub><sub><strong>Name</strong></sub></sub><br><img ... width="80">. The width="80" caps the rendered size on desktop (plain markdown images render ~182 px wide there and the mobile grid alone is ~1,257 px tall); GitHub's max-width: 100% shrinks the same images to fit the ~54 px phone column, so the grids stay small at both widths and still open full-size on click. Titles MUST stay in nested <sub><sub>: GitHub strips <small> entirely (proven 2026-12-01 via the markdown render API), so <small> titles render full-size and the long words (Security, Activity) force the columns past a phone and clip the fourth column; <sub> survives sanitisation and shrinks the words enough to fit the columns wider than a phone and clip the fourth column. Do not drop the titles, do not use plain markdown images, do not use a fixed height. Desktop and mobile shots live in separate grids because they are different shapes. To extend a grid, add an image cell to a row (four per row) with a title and descriptive alt text. -->

### Desktop (1280 px)

| | | | |
| :---: | :---: | :---: | :---: |
| <sub><sub><strong>Home</strong></sub></sub><br><img src="docs/preview/home-desktop.png" alt="Home dashboard of the Bawa web wallet on desktop" width="80"> | <sub><sub><strong>Assets</strong></sub></sub><br><img src="docs/preview/assets-desktop.png" alt="Assets list of the Bawa web wallet on desktop" width="80"> | <sub><sub><strong>Receive</strong></sub></sub><br><img src="docs/preview/receive-desktop.png" alt="Receive QR card of the Bawa web wallet on desktop" width="80"> | <sub><sub><strong>Send</strong></sub></sub><br><img src="docs/preview/send-desktop.png" alt="Send flow of the Bawa web wallet on desktop" width="80"> |
| <sub><sub><strong>Swap</strong></sub></sub><br><img src="docs/preview/swap-desktop.png" alt="Swap screen of the Bawa web wallet on desktop" width="80"> | <sub><sub><strong>Add Token</strong></sub></sub><br><img src="docs/preview/add-token-desktop.png" alt="Add Token dialog of the Bawa web wallet on desktop" width="80"> | <sub><sub><strong>Wallets</strong></sub></sub><br><img src="docs/preview/wallets-desktop.png" alt="Wallet management of the Bawa web wallet on desktop" width="80"> | <sub><sub><strong>Security</strong></sub></sub><br><img src="docs/preview/security-desktop.png" alt="Security settings of the Bawa web wallet on desktop" width="80"> |
| <sub><sub><strong>Activity</strong></sub></sub><br><img src="docs/preview/activity-desktop.png" alt="Activity history of the Bawa web wallet on desktop" width="80"> | | | |

### Mobile (390 px)

| | | | |
| :---: | :---: | :---: | :---: |
| <sub><sub><strong>Home</strong></sub></sub><br><img src="docs/preview/home-mobile.png" alt="Home dashboard of the Bawa web wallet on mobile" width="80"> | <sub><sub><strong>Assets</strong></sub></sub><br><img src="docs/preview/assets-mobile.png" alt="Assets list of the Bawa web wallet on mobile" width="80"> | <sub><sub><strong>Receive</strong></sub></sub><br><img src="docs/preview/receive-mobile.png" alt="Receive QR card of the Bawa web wallet on mobile" width="80"> | <sub><sub><strong>Send</strong></sub></sub><br><img src="docs/preview/send-mobile.png" alt="Send flow of the Bawa web wallet on mobile" width="80"> |
| <sub><sub><strong>Swap</strong></sub></sub><br><img src="docs/preview/swap-mobile.png" alt="Swap screen of the Bawa web wallet on mobile" width="80"> | <sub><sub><strong>Add Token</strong></sub></sub><br><img src="docs/preview/add-token-mobile.png" alt="Add Token dialog of the Bawa web wallet on mobile" width="80"> | <sub><sub><strong>Wallets</strong></sub></sub><br><img src="docs/preview/wallets-mobile.png" alt="Wallet management of the Bawa web wallet on mobile" width="80"> | <sub><sub><strong>Security</strong></sub></sub><br><img src="docs/preview/security-mobile.png" alt="Security settings of the Bawa web wallet on mobile" width="80"> |
| <sub><sub><strong>Activity</strong></sub></sub><br><img src="docs/preview/activity-mobile.png" alt="Activity history of the Bawa web wallet on mobile" width="80"> | | | |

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
