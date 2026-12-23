# Bawa

[![CI build status for main](https://github.com/Pr3eve6ti2o/bawa/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Pr3eve6ti2o/bawa/actions/workflows/ci.yml?query=branch%3Amain) [![MIT licence](https://img.shields.io/github/license/Pr3eve6ti2o/bawa)](LICENSE) [![Live demo](https://img.shields.io/badge/demo-live-brightgreen)](https://pr3eve6ti2o.github.io/bawa/)

**One plain request in, a real, buildable wallet project out.**

![Home dashboard of the Bawa example web wallet on desktop](docs/preview/home-desktop.png)

Bawa is an open-source, self-custodial, multi-chain HD wallet reference and AI Wallet Builder. Give it one plain request — "Create a Web wallet" — and it produces a real project from resources that actually exist: real derivation, real balances and prices from public endpoints, no invented figures, no fake money.

**[Try the example wallet live](https://pr3eve6ti2o.github.io/bawa/)** — no install, no clone.

> Bawa is builder material, not a wallet product. Do not use this repository to hold funds. Use a production wallet for real money; cold-test the starter with a disposable wallet you never fund. See [If you want a wallet to use](#if-you-want-a-wallet-to-use).

## What Bawa is

- **The guide** ([docs/](docs/index.md), plus the machine-readable [registry/](registry/capabilities.json)) tells a developer, or an AI agent, how to build a complete self-custodial multi-chain HD wallet from resources that actually exist. Start at [docs/BUILD-WITH-PROMPTS.md](docs/BUILD-WITH-PROMPTS.md).
- **The example web wallet** (`apps/web`, React 19 + Vite + Tailwind, Trust Wallet Core 4.11.1 as WebAssembly) is the working proof, built using the guide; its limits are listed under [Security and limits](#security-and-limits). It runs entirely in the browser.
- **The Android starter** (`apps/android`, Kotlin + Compose + Material 3) is watch-only: it cannot create a wallet on-device. Its bundled registry copy is stale (87 chains) and has not been synced yet; the registry export in `registry/` is current.
- **The builder** (`scripts/build-wallet.mjs`, `tools/bawa_cli.py`) routes one plain request to the right starter and build steps. There is no one-prompt Android create; scaffold Android explicitly (see [Build it](#build-it)).

Who it is for: a developer or AI agent building a wallet from scratch, and anyone who wants to understand how a self-custodial wallet actually works — where keys live, where each balance comes from, and whether it can send without you meaning it to. Keys are generated and held locally; balances and prices come from public read-only endpoints; broadcast happens only on your explicit Send tap. Gaps are listed in the [capability map](docs/CAPABILITY-MAP.md) and [Security and limits](#security-and-limits).

## Try it

Open the **[live example wallet](https://pr3eve6ti2o.github.io/bawa/)**. No account, no API key and no funds are needed. You should see the Welcome screen, with Create, Import and watch-only options.

## Build it

Building with an AI agent? Follow [docs/BUILD-WITH-PROMPTS.md](docs/BUILD-WITH-PROMPTS.md) — the ordered prompt sequence for the web or Android wallet. Building by hand, run the example wallet (Node 22):

```sh
git clone --branch main https://github.com/Pr3eve6ti2o/bawa.git
cd bawa/apps/web
npm ci
npm run build
npm run preview
```

Then open <http://localhost:4173>. Sending works on EVM chains via the single Send tap (never auto-send); non-EVM chains cannot broadcast.

Or start the one-prompt builder from the repository root — it classifies the request, generates the project into `generated/<profile-id>`, verifies it and writes a JSON report (see [WALLET_BUILDER.md](WALLET_BUILDER.md)):

```sh
node scripts/build-wallet.mjs "Create a Web wallet"
```

For a multi-chain project, replace the request, for example "Create a multi-chain wallet". The builder rejects Android create requests; scaffold the watch-only Android starter explicitly with `node scripts/generate-project.mjs android-wallet` — see [Sample requests](docs/sample-requests.md). Or use the menu launcher: `python3 tools/bawa_cli.py`.

Prerequisites: Node **22** (`22.23.4` verified) and Python **3.13** (`3.13.18` verified); for the Android starter also **JDK 17** and **Android SDK 35**. Check the generator from the repository root with `cd tools/hdwallet-gen && npm ci && npm test`.

Known hosting limit: on GitHub Pages, deep links return HTTP 404, but the app still boots via the `404.html` fallback and renders the correct screen. Hosting that rewrites all paths to `index.html` with a 200 fixes the status for link unfurlers, crawlers and uptime monitors.

## What it can do

| Feature | Status |
| --- | --- |
| Create / import / watch-only | Working — 12–24-word import (25 with a BIP-39 passphrase), multiple accounts per phrase, EVM private-key import with sending wired; watch-only is mainnet-only and can never sign |
| Balances, prices, history | Real public endpoints; loading states never show a false $0.00 — in-flight is "Loading…", funded-but-unpriced is "No price"; Home shows the loaded total without a Partial chip, and Assets names failed balances behind a Partial chip |
| Receive | Network-first picker, one plain high-contrast QR card, copy and share; amount, QR type, share link and address rotation under Advanced |
| Send | Offline signing on 69 chains; broadcast EVM-only, single tap, never auto-send; pre-send simulation verified on 17 of 22 curated chains |
| Swap | One page — From, To, recipient, route, one primary button; LI.FI, Velora and STON.fi quotes, exact-amount approval, offline signing; Relay quotes need a secret key behind your own proxy; a funded swap is still unchecked |
| Buy | Hidden until a provider is configured; the `/buy` route says plainly that no provider (Ramp, MoonPay, Onramper, Banxa, Transak, Mercuryo, Coinbase) is configured yet |
| Payment pages + API key | Working — 33 payable chains, a fresh address per page, and the payer needs no wallet; see [Payment pages](#payment-pages-and-your-api-key) |
| Devnet | 56 devnet chains for testing; devnet payment pages are limited to 4 chains and labelled as test pages |
| NFTs | Real holdings on 40 wired chains (39 checked in the 2026-12-15 live check, 55 named not checked); Solana needs a DAS key that is not in the build; display items are labelled "You do not hold this NFT" |
| Price streaming | Default-on CEX streaming (Binance/Bybit/OKX) behind REST polling, with keyless GeckoTerminal and Jupiter legs and a DefiLlama chart fallback — see [docs/PRICE-FEED.md](docs/PRICE-FEED.md) |
| Price alerts, address book, custom networks, token search | In the wallet; per-operation status is in the [capability map](docs/CAPABILITY-MAP.md) |
| Optional features | The guide lists 5 required-build + 35 optional features, each with its cost and needs ([spec §33.3](docs/CREATE-THIS-SPEC.md)); nothing optional is a build order |

Per-chain, per-operation truth (derive, receive, balance, history, fee quote, signing, simulation) is in [docs/CAPABILITY-MAP.md](docs/CAPABILITY-MAP.md) and [registry/capabilities.json](registry/capabilities.json). A chain supports an operation only when that record says so.

## Chain support

Counted from the registry on 2026-12-23 (`registry/chains.json` generated 2026-12-17; `registry/capabilities.json` updated 2026-12-16):

| Measure | Count |
| --- | ---: |
| Chains supported | 95 (22 enabled by default, 73 expanded via Networks and Add Token) |
| Balance-verified | 94 (Cardano is the one exception) |
| History-verified | 34 |
| Payable | 33 (the 34 history-verified minus Arc, whose history is testnet) |
| Offline signing in the web wallet | 69 (65 EVM-transaction chains + BTC, TRX, TON, SOL); broadcast is EVM-only |
| Registry local-sign verified | 4 (BTC, ETH, TRX, TON) — a different evidence record from the 69 above; neither replaces the other |
| Devnet chains | 56 |
| Registry export | 95 chains / 191 RPC endpoints / 56 testnets / 23 tokens |
| Capability table | 220/220 runtime cells |

Count scope: the table above is the web registry scope. The Android starter bundles an older registry copy (generated 2026-12-03): 87 chains / 174 RPC endpoints / 4 testnets / 22 default tokens. Where current docs cite 87 chains, 174 RPC endpoints, 4 testnets or 22 default tokens, that Android bundle scope is meant, not the web wallet. Dated records (DECISIONS, CHANGELOG, ADRs) keep the counts of their date — for example the November 2026 web registry had 87 chains / 169 RPC endpoints / 21 default tokens — and are not current counts.

The full chain list is `SUPPORTED_CHAINS` in `apps/web/src/wallet/chains.ts` and `chainSupport` in `registry/capabilities.json`. The web wallet pins wallet-core 4.11.1 (WASM); the Android AAR is 4.8.4. A chain outside the 95 cannot be added from the wallet — it needs a registry change first.

## Payment pages and your API key

Bawa can generate a payment page for any of your systems — a website, a bot, a chat, an invoice — without a server and without custody. Funds go directly to your wallet; Bawa never holds them. That wallet is this starter, so the warning above applies: do not collect real money with it. You share a link, a QR code, a website-button snippet, or bot/chat share text. The full specification is [spec §32](docs/CREATE-THIS-SPEC.md).

- **Your API key:** one per recovery phrase, format `bwk_` + 43 characters, derived one-way from the phrase (HKDF-SHA256 over the BIP-39 seed) and never stored. No email or account is needed, it has no expiry, and regenerating replaces it in the wallet; with no server, there is nothing to revoke against.
- **Its limit:** there is no Bawa server, so the key gates nothing server-side today. It identifies your phrase for your records and a future server API; it is never inside a payment link, and regenerating it does not revoke links already shared.
- **Creating a page:** open **Create payment page** (`/pay/create`) in the unlocked wallet, choose chains/tokens and one price, then copy the link, QR, button snippet or invoice. Your system can also auto-generate from a purchase link, for example `/pay/create?amount=25&label=Order%2042&ref=ORD-42&auto=1`.
- **Fresh address per page:** each page gets a never-before-shown address per chain, derived from your xpub. The link is self-contained and carries no seed, no xpub and no API key. New pages never expire.
- **Payable chains only:** pages work on the 33 payable chains — the chains the payer page can actually check. Other chains can receive, but are named unavailable for payment pages instead of listed. BSC and Base payment checks need their free history keys in the build.
- **What the payer sees:** amount, payable chains/tokens converted live from your one price, exact amount and QR to send, address to copy, and the invoice. After a partial payment the QR asks for the remainder only. Success is never shown before on-chain confirmation.
- **How you know it was paid:** there are no webhooks and no server API. The payer page polls in the browser; to reconcile in your own system, watch the fresh address on-chain yourself — the fresh-address-per-invoice design makes that check unambiguous. A return URL is navigation only, not proof of payment.

## Free or Paid

Bawa is free (MIT) and needs no paid provider plan. Balances, most history, prices, LI.FI, Velora and STON.fi quotes, and NFTs on 25 chains need no key; BSC and Base history and 15-chain EVM NFTs need free keys. Free services are rate-limited. Network gas, swap fees and any paid hosting are separate.

| Route | Cost |
| --- | --- |
| Balances, most history, prices, LI.FI/Velora/STON.fi swap quotes, NFTs on 25 chains | Free, keyless |
| BSC history (NodeReal) and Base history + 15-chain EVM NFTs (Ankr) | Free key required; without it the wallet says "not set up yet" |
| Buy providers, Relay swap quotes, Solana NFTs | Not working as shipped — Buy needs provider onboarding, Relay a secret key behind your proxy, Solana NFTs a free DAS key and a flag; none provided |
| Audits, bug bounty, self-hosted server/webhooks | External money or your hosting (static hosting can be free); audits and bounty unpriced, server and webhooks decision-gated, not built |

The per-chain, per-service decision table is [docs/FREE-PAID-GUIDE.md](docs/FREE-PAID-GUIDE.md); verified free providers and their limits are in [docs/FREE-INFRASTRUCTURE.md](docs/FREE-INFRASTRUCTURE.md). Provider figures are dated snapshots — re-check the provider's own page before budgeting or paying.

## Showcase

Screenshots of the example web wallet (desktop 1280 px, mobile 390 px), taken from the live site with a fresh unfunded test wallet on 2026-12-12; no recovery-phrase screen is shown. The live demo may be newer than these shots. More surfaces and 412 px captures are in [docs/preview/](docs/preview/README.md). Click any shot to open it full-size.

<!-- Keep the raw HTML tables with one tbody per row: Markdown tables
     gain a blank header strip and striped rows on GitHub. -->

<table>
<tbody><tr><td><sub><sub><strong>Home</strong></sub></sub><br><a href="docs/preview/home-desktop.png"><img src="docs/preview/home-desktop-thumb.png" alt="Home dashboard of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Assets</strong></sub></sub><br><a href="docs/preview/assets-desktop.png"><img src="docs/preview/assets-desktop-thumb.png" alt="Assets list of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Receive</strong></sub></sub><br><a href="docs/preview/receive-desktop.png"><img src="docs/preview/receive-desktop-thumb.png" alt="Receive QR card of the Bawa web wallet on desktop" width="270"></a></td></tr></tbody>
<tbody><tr><td><sub><sub><strong>Send</strong></sub></sub><br><a href="docs/preview/send-desktop.png"><img src="docs/preview/send-desktop-thumb.png" alt="Send flow of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Swap</strong></sub></sub><br><a href="docs/preview/swap-desktop.png"><img src="docs/preview/swap-desktop-thumb.png" alt="Swap screen of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Add Token</strong></sub></sub><br><a href="docs/preview/add-token-desktop.png"><img src="docs/preview/add-token-desktop-thumb.png" alt="Add Token dialog of the Bawa web wallet on desktop" width="270"></a></td></tr></tbody>
<tbody><tr><td><sub><sub><strong>Wallets</strong></sub></sub><br><a href="docs/preview/wallets-desktop.png"><img src="docs/preview/wallets-desktop-thumb.png" alt="Wallet management of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Security</strong></sub></sub><br><a href="docs/preview/security-desktop.png"><img src="docs/preview/security-desktop-thumb.png" alt="Security settings of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Activity</strong></sub></sub><br><a href="docs/preview/activity-desktop.png"><img src="docs/preview/activity-desktop-thumb.png" alt="Activity history of the Bawa web wallet on desktop" width="270"></a></td></tr></tbody>
</table>

<table align="center">
<tbody><tr><td><sub><sub><strong>Home</strong></sub></sub><br><a href="docs/preview/home-mobile.png"><img src="docs/preview/home-mobile-thumb.png" alt="Home dashboard of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Assets</strong></sub></sub><br><a href="docs/preview/assets-mobile.png"><img src="docs/preview/assets-mobile-thumb.png" alt="Assets list of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Receive</strong></sub></sub><br><a href="docs/preview/receive-mobile.png"><img src="docs/preview/receive-mobile-thumb.png" alt="Receive QR card of the Bawa web wallet on mobile" width="150"></a></td></tr></tbody>
<tbody><tr><td><sub><sub><strong>Send</strong></sub></sub><br><a href="docs/preview/send-mobile.png"><img src="docs/preview/send-mobile-thumb.png" alt="Send flow of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Swap</strong></sub></sub><br><a href="docs/preview/swap-mobile.png"><img src="docs/preview/swap-mobile-thumb.png" alt="Swap screen of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Add Token</strong></sub></sub><br><a href="docs/preview/add-token-mobile.png"><img src="docs/preview/add-token-mobile-thumb.png" alt="Add Token dialog of the Bawa web wallet on mobile" width="150"></a></td></tr></tbody>
<tbody><tr><td><sub><sub><strong>Wallets</strong></sub></sub><br><a href="docs/preview/wallets-mobile.png"><img src="docs/preview/wallets-mobile-thumb.png" alt="Wallet management of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Security</strong></sub></sub><br><a href="docs/preview/security-mobile.png"><img src="docs/preview/security-mobile-thumb.png" alt="Security settings of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Activity</strong></sub></sub><br><a href="docs/preview/activity-mobile.png"><img src="docs/preview/activity-mobile-thumb.png" alt="Activity history of the Bawa web wallet on mobile" width="150"></a></td></tr></tbody>
</table>

## How it works

![Bawa architecture: purpose, HD core, vault, providers, outputs, send flow and storage](docs/diagrams/architecture.svg)

![One phrase, one account, 95 chains](docs/diagrams/explainer.svg)

[How Bawa works](docs/HOW-IT-WORKS.md) explains it in plain terms; [Create the example web wallet](docs/CREATE-EXAMPLE-WALLET.md) is the step-by-step version; the code map is [ARCHITECTURE.md](ARCHITECTURE.md) and the build rules are [CONSTRAINTS.md](CONSTRAINTS.md).

## Documentation

Start at the [documentation index](docs/index.md) — it links every document in `docs/`.

| You need | Read |
| --- | --- |
| Build with prompts | [docs/BUILD-WITH-PROMPTS.md](docs/BUILD-WITH-PROMPTS.md) |
| Full specification | [docs/CREATE-THIS-SPEC.md](docs/CREATE-THIS-SPEC.md) |
| Free or Paid | [docs/FREE-PAID-GUIDE.md](docs/FREE-PAID-GUIDE.md) and [docs/FREE-INFRASTRUCTURE.md](docs/FREE-INFRASTRUCTURE.md) |
| Capability map | [docs/CAPABILITY-MAP.md](docs/CAPABILITY-MAP.md) |
| Guide map (Docs 01–16) | [docs/README.md](docs/README.md) |
| Full manual | [docs/README-FULL.md](docs/README-FULL.md) |
| Security | [SECURITY.md](SECURITY.md) and [docs/SECURITY.md](docs/SECURITY.md) |
| Credits and licences | [docs/CREDITS.md](docs/CREDITS.md) |

## Configuration

The fifteen build-time `VITE_*` variables listed in `apps/web/.env.example` are optional (the code also reads gated flags and keys not listed there; leave those unset unless ordered) — the wallet runs without any of them, and a feature whose key is missing says so instead of inventing data. The list, with defaults, is [apps/web/.env.example](apps/web/.env.example); the full key story is [spec §20](docs/CREATE-THIS-SPEC.md). Gated-shell variable names in the spec are not shipped configuration.

Two warnings matter:

- Vite inlines `VITE_*` values into the public bundle, so treat every value as public and never commit a real key.
- A live-site republish built without `VITE_NODEREAL_API_KEY` and `VITE_ANKR_API_KEY` breaks BNB Smart Chain and Base payment-history checks. Republish builds set `BAWA_REQUIRE_PAYER_KEYS=1` so the payer-key guard fails the build instead of shipping keyless.

## Security and limits

Bawa is **not** a hosted wallet, custody service or exchange. The full security policy is [SECURITY.md](SECURITY.md).

- **Vault:** the phrase is encrypted with AES-GCM-256 under a key derived with PBKDF2 (600,000 iterations). The password is optional — without one the envelope is effectively unprotected, and the UI says so. The vault key lives in memory only, so reloading re-locks by design. Auto-lock is an optional switch in Security, off by default.
- **Passphrase policy:** new wallets use 24 BIP-39 words and, by default, an empty BIP-39 passphrase; an optional passphrase can be set at creation. The same phrase with a different passphrase is a different wallet — record the policy with the phrase. See the [full manual](docs/README-FULL.md) for troubleshooting.
- **Watch-only** data (xpubs, addresses, labels) is public and stored as such; it can never sign, and it is mainnet-only.
- **Send:** mainnet broadcast is EVM-only, on the single Send tap, never auto-send. The first live mainnet send succeeded 2026-11-29 (OP Mainnet). Non-EVM chains cannot broadcast.
- **Limits:** funded swap and Buy are unverified, as is funded Send beyond the one OP Mainnet transaction above. History is verified on 34 chains (61 have none) and 33 are payable. Two blocked sets are named separately in the guides: five chains with no history slot (opBNB, Metis, Fantom, Mode, Hemi) and five gated-off chains awaiting keys or a route (Robinhood, Plasma, Stable, Pharos, Hyperliquid). NFT lookup is wired on 40 chains; the other 55 are named not checked. There is no backup store for the vault, and recovery rehearsal has never been executed.

Found a security issue? Report it privately through [GitHub's private vulnerability reporting](https://github.com/Pr3eve6ti2o/bawa/security/advisories/new), never in a public issue, and never include a mnemonic, private key or other recovery material in an issue, screenshot or support message.

## If you want a wallet to use

1. **Do not use this repository as your wallet.** The web starter is a reference implementation.
2. **Use a production wallet** (for example Trust Wallet, whose engine this repository's starter is built on) for real funds.
3. **To try the starter**, cold-test it with a disposable wallet: create a fresh wallet, write the phrase down on paper, lock and unlock it, import it watch-only, and delete the vault afterwards. Never fund it. The lifecycle is in [docs/wallet-lifecycle.md](docs/wallet-lifecycle.md).

## Contributing

Follow [CONTRIBUTING.md](CONTRIBUTING.md). Report bugs through [GitHub Issues](https://github.com/Pr3eve6ti2o/bawa/issues). Open an issue before starting substantial work, so the approach can be agreed first.

## Licence

MIT — see [LICENSE](LICENSE). Third-party notices are in [THIRD-PARTY-NOTICES](THIRD-PARTY-NOTICES); other credits, with licences, are in [docs/CREDITS.md](docs/CREDITS.md), which does not yet list the engine. The engine is [Trust Wallet Core](https://github.com/trustwallet/wallet-core).
