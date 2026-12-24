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

Bawa is an open-source reference for HD-wallet workflows and an AI Wallet Builder. Give it one plain request — "Create a Web wallet" — and it produces a real project from resources that actually exist: real derivation, real balances and prices from public endpoints, no invented figures, no fake money.

**[Try the example wallet live](https://pr3eve6ti2o.github.io/bawa)** — no install, no clone. It serves the latest published build of this branch.

> **Not audited. Do not hold real funds with this project.** Bawa is builder material, not a wallet product. Use a production wallet for real money; cold-test the starter with a disposable wallet you never fund. See [If you want a wallet to use](#if-you-want-a-wallet-to-use).

**Status in numbers:** 95 chains supported (22 enabled by default, 73 expanded reachable via Networks and Add Token) · 94 balance-verified · 34 history-verified, 33 payable (Arc history is testnet, never payable) · 69 offline-signing chains, EVM Send broadcast plus STON.fi TON swap broadcast · 56 devnet chains · 23 default tokens · registry export 95 chains / 191 RPC endpoints / 56 testnets / 23 tokens · pre-send simulation verified 17/22 · first live mainnet send 2026-11-29 (OP Mainnet, single Send tap, never auto-send).

New here? Read [What Bawa is](#what-bawa-is), then [Create your own](#create-your-own). Building with an AI agent? Start at [docs/BUILD-WITH-PROMPTS.md](docs/BUILD-WITH-PROMPTS.md) — the ordered prompt sequence that builds the web or Android wallet in a few prompts. For the code map read [ARCHITECTURE.md](ARCHITECTURE.md); for the build rules read [CONSTRAINTS.md](CONSTRAINTS.md).

<details>
<summary>Contents</summary>

- [What Bawa is](#what-bawa-is)
- [What it can do](#what-it-can-do)
- [Payment pages and your API key](#payment-pages-and-your-api-key)
- [Showcase](#showcase)
- [Chain support](#chain-support)
- [Create your own](#create-your-own)
- [How it works](#how-it-works)
- [Documentation](#documentation)
- [Configuration](#configuration)
- [Security and honest limits](#security-and-honest-limits)
- [If you want a wallet to use](#if-you-want-a-wallet-to-use)
- [Contributing](#contributing)
- [Licence](#licence)
- [Credits](#credits)

</details>

## What Bawa is

- **The guide** (`docs/`, plus the machine-readable `registry/`) tells a developer, or an AI agent, how to build a complete self-custodial multi-chain HD wallet from resources that actually exist. Start at [docs/BUILD-WITH-PROMPTS.md](docs/BUILD-WITH-PROMPTS.md) or [docs/index.md](docs/index.md) for the full map.
- **The example web wallet** (`apps/web`, React 19 + Vite + Tailwind, Trust Wallet Core 4.11.1 as WebAssembly) is the fully functional working proof, built using the guide. It runs entirely in the browser.
- **The Android starter** (`apps/android`, Kotlin + Compose + Material 3) is watch-only: it cannot create a wallet on-device. It imports BTC, ETH and TRX extended public keys only, shows the index-0 address of each account, cannot send, and saves imported xpubs unencrypted in app-private SharedPreferences. Its bundled registry copy is stale (87 chains) and has not been synced yet; the registry export in `registry/` is current (95 chains, 191 RPC endpoints, 56 testnets, 23 tokens).
- **The builder** (`scripts/build-wallet.mjs`, `tools/bawa_cli.py`) routes one plain request to the right starter and build steps. There is no one-prompt Android create; scaffold Android explicitly (see [Create your own](#create-your-own)).

Who it is for: a developer or AI agent building a wallet from scratch, and anyone who wants to understand how a self-custodial wallet actually works — where keys live, where each balance comes from, and whether it can send without you meaning it to. Keys are generated and held locally; balances and prices come from public read-only endpoints; broadcast happens only on your explicit Send tap.

Unlike a generated wallet tutorial, every step resolves to something real — a file in this repository, an entry in the registry, or a public endpoint. What it cannot do is stated as plainly as what it can: the [capability map](docs/CAPABILITY-MAP.md) and [Security and honest limits](#security-and-honest-limits) list the gaps instead of hiding them.

## What it can do

| Feature | Status |
| --- | --- |
| Create / import / watch-only wallets | Working. Import accepts 12, 15, 18, 21 or 24 words (25 with a BIP-39 passphrase as the extra word). Multiple accounts per phrase. Private-key import (EVM only, enabled 2026-12-13) seals one key under a password with warnings and acknowledgement; sending from an imported key is wired (native + ERC-20, EVM only, offline signing, full review; Sepolia-only in devnet mode; proven on Sepolia 2026-12-13). Watch-only is mainnet-only and can never sign |
| Balances, prices, history | Real public endpoints. 94 chains balance-verified, 34 history-verified (33 payable; Arc is testnet history only). Honest loading: never a false $0.00 — in-flight shows "Loading…", funded-but-unpriced shows "No price", partial totals carry a Partial badge, a rate-limited provider cools down instead of being retried into more failures, the price chart holds its last good series and labels it stale rather than erroring, and a zero total with a failed balance reads $0.00 with a Partial total chip (no '+' suffix), never a settled-looking total |
| Receive | Network-first picker, one plain high-contrast QR card (address or payment-request payload) with a decode-checked animated QR option, copy and share; amount, QR type, share link and address rotation under Advanced |
| Send | Offline signing on 69 chains (65 EVM + BTC, TRX, TON, SOL); Send broadcast EVM-only, single tap, never auto-send; the non-EVM Send adapters do not broadcast (STON.fi swap orders do broadcast to TON mainnet when the unverified paths are enabled — see Swap). Pre-send simulation verified on 17 of 22 curated chains |
| Swap | One compact page that fits one screen: From, To, recipient and a visual route, with one primary button and no explanatory filler. LI.FI and Velora (same-chain EVM, router pinned in the library) quotes with exact-amount approval, offline signing, broadcast and confirmation. gas.zip refuel and STON.fi (TON) name their counterparty in the provider response and cannot be pinned, and TON devnet signing is unverified, so those paths are off by default at the library level and only run in a build that sets `VITE_ENABLE_UNVERIFIED_PATHS=1`. Relay quotes run behind your own proxy and are not live execution. A funded swap is still on the unchecked list |
| Buy | Tile and nav entry hidden while no provider is configured; the `/buy` route (old `/receive?buy=1` links redirect there) opens one honest panel: no provider (Ramp, MoonPay, Onramper, Banxa, Transak, Mercuryo, Coinbase) is configured yet, and the panel says so instead of showing a dead picker |
| Payment pages + API key | Working — see the next section. 33 payable chains, a fresh address per page, and the payer page needs no wallet |
| Devnet | 56 devnet chains for testing; payment pages in devnet are limited to 4 chains and labelled as test pages |
| NFTs | Real holdings on 40 wired chains (39 checked in the 2026-12-15 live check; the count drops when a source does not answer): 15 EVM via the existing Ankr key, 19 more EVM chains keyless via public Blockscout instances, TON keyless via TonAPI, and Tezos, Hedera, XRP Ledger, Aptos and NEAR keyless via TzKT, the Hedera mirror node, XRPL, the Aptos indexer and FastNear plus NEAR RPC. Hedera is wired but unavailable for a fresh wallet address (the mirror node rejects the fresh 0.0 alias form), so of the 95 chains, 39 were checked in that live check, Hedera is wired but unavailable for a fresh address, and the remaining 55 — Solana included, DAS key-gated — are not checked ("Checked 39 · Not checked 55", with Hedera named unavailable rather than counted either way); the panel names the not-checked chains only when opened. Solana stays unchecked: no keyless DAS route works from a browser and no DAS key is in the build, so the panel says so in one short line. When none are found, real NFTs from a public watch address show as display items through the same components — every card labelled “You do not hold this NFT”, removable per item or as a whole, watch address changeable, never counted as holdings, no floor prices; owned NFTs replace display items. Tapping any NFT opens a marketplace-style detail dialog beside the grid — artwork left and details right on desktop, a sheet on mobile — with traits, collection, owner, chain, contract and token id (truncated, with copy), an honest empty activity state when no history exists, and Previous/Next browsing; display items get no explorer or marketplace link and no invented floor or last-sale figures |
| Price alerts, address book, custom networks, token search | In the wallet; see the capability map for per-operation status |
| Interface | Shared primitives (one h1 per screen, segmented controls, empty/error states), one hero status chip with fiat-weighted day change, four home actions, search and hide-small-balances, mobile More sheet, green on-switches, 44 px targets and 14 px meaning text, modal focus traps with focus return, per-route titles, Portfolio details in the balance-card corner, one combined alphabetical chain list everywhere — Networks (search, shown count, bulk on/off) and every chain picker (Send, Receive, Swap, Track, Import, Address book, Price alerts, Transactions filter, Add chain, RPC manager), with no family tabs or family sections anywhere, clickable text that looks clickable (underline, chevron or button shape, never plain text that secretly acts), broken token and NFT images resolved to a designed placeholder tile instead of a broken-image icon, and a guard test that fails if literal unicode escapes ever render as text again. Activity is `/transactions`; `/activity`, `/whats-new` and `/settings` redirect to Activity, What's new and Security |
| Price-feed streaming | Wired into the price rows, CEX streaming default-on (`VITE_PRICE_FEED_STREAM` unset = `cex`, explicit `off` disables): it streams Binance/Bybit/OKX WebSocket ticks into the native price state behind the existing REST polling, which stays the settled truth. Keyless GeckoTerminal and Jupiter legs run within their providers' terms and rate limits, the price chart falls back to DefiLlama history, and Raydium v4 / Uniswap v3 pool legs stay opt-in behind an approved pool and the public-RPC permission switch; no memecoin leg is configured — see [docs/PRICE-FEED.md](docs/PRICE-FEED.md) |
| Optional features | The guide lists 5 required-build + 35 optional features, each with its cost and needs (`docs/CREATE-THIS-SPEC.md` §33.3). Nothing optional is a build order |

Per-chain, per-operation truth (derive, receive, balance, history, fee quote, signing, simulation) is in [docs/CAPABILITY-MAP.md](docs/CAPABILITY-MAP.md). A chain supports an operation only when that table says so.

## Payment pages and your API key

Bawa can generate a payment page for any of your systems — a website, a bot, a chat, an invoice — without a server and without custody. Funds go directly to your wallet; Bawa never holds them. The integration surface is a shareable link, a QR code, a website-button snippet, and bot/chat share text.

### Your API key

Each recovery phrase has one API key, shown on the Security page and in the payment-page wizard. All accounts on one phrase share the key; a new phrase gets a different key. No email or account is needed.

- Format: `bwk_` followed by 43 characters (47 in total). It is derived one-way from the phrase (HKDF-SHA256 over the BIP-39 seed) and is never stored — restoring the same phrase derives the same key, and the key cannot be reversed into the phrase. The only stored record is a generation counter and a creation date.
- Display: masked by default (prefix + dots + last 4), with an eye reveal and copy that auto-clears the clipboard after 60 seconds. Visible only while the vault is unlocked.
- No expiry: the key has no expiration validity. It stays valid until you regenerate it.
- Regenerate to revoke: regenerating creates a new key and the old one stops verifying immediately. It cannot be restored.
- Honest limit: there is no Bawa server, so the key does not gate anything server-side today. It identifies your phrase for your records and for a future server API. Payment-page creation does not depend on it, the key is never inside a payment link, and regenerating the key does not revoke links you have already shared, and anyone with a payment-page link can open it.

### Creating a payment request

Open **Create payment page** (`/pay/create`) in the unlocked wallet:

1. **Your key** — confirm the masked key this page belongs to.
2. **Chains & tokens** — choose "All payable tokens" or a chosen set, set one price (amount + pricing token) and a label (up to 80 characters). Optional merchant options: a reference/order id, your merchant name, an https return URL the payer is sent back to after a confirmed payment, a support contact shown when a payment is partial, expired or overpaid, and an underpayment tolerance (exact only, or count paid within 0.5%, 1% or 2% — for exchange fees that shave amounts). Payment pages and the API key do not expire; there is no expiry setting.
3. **Embed & share** — copy the link, show the QR code, paste the website-button snippet, or send the link from your bot or chat. The same step shows the invoice generated from the same data (number, item, reference, amount due, network, address, status) — copy it as text or print it.

### Auto-generate from a purchase

Your system can link to the wizard with the purchase in the URL and the amount, label and reference fill themselves — no retyping:

- `/pay/create?amount=25&label=Order%2042&ref=ORD-42`
- `/pay/create?item=Sample%20mug&price=0.01&qty=2&ref=ORD-42` (amount and label auto-detected from item, price and quantity)
- `/pay/create?items=Mug:0.01:2;Card:0.005&ref=ORD-42` (line items summed exactly)

Add `name=`, `redirect=`, `support=` or `tol=` (tolerance in basis points) for the merchant options, `chain=`/`token=` to pre-pick the pricing token, and `auto=1` to generate the invoice and payment page immediately once the wallet is unlocked. The wizard also has a one-click demo purchase that runs the same path end to end. Everything in the link is visible and editable by whoever holds it, so verify the amount and address on-chain before fulfilling an order. The payment link is not signed: anyone who has it can change the address, amount, token or return URL before passing it on.

Each page gets a fresh address per chain, derived from your xpub, so any payment to it belongs to that invoice. Fresh payment and receive addresses can repeat after delete/import or on a second device, because the rotation counter is local-only — verify the address has not been used before relying on it. The link is self-contained — chain, fresh address, amount, token, label, id — and carries no seed, no xpub and no API key. Your last 20 pages are kept in the browser so you can find a shared link again.

Payment pages work on the **33 payable chains** — the chains the payer page can actually check. Other chains can receive, but a page that cannot be checked would leave the payer staring at an error, so they are named as unavailable instead of listed. Token payments are watched by token history on EVM chains and Starknet, by confirmed balance for SPL / Jetton / TRC-20 tokens (a weaker proof than a confirmed transaction — the guide says never to call it confirmation). Balance-detected token payments (SPL, Jetton and TRC-20) are never marked complete: detection from a balance is not confirmation, so the payer page shows "Detected — verify on-chain" (never Paid, and no return redirect) and you verify those on-chain yourself before fulfilling. Native-only on BTC, LTC, DOGE, Aptos, Sui and Provenance. In devnet, pages are limited to BTC, Ethereum Sepolia, TRON Nile and TON testnet, and are labelled test pages — never share one as a real payment.

Note for whoever republishes the live site: BNB Smart Chain and Base payment history need build-time keys (`VITE_NODEREAL_API_KEY`, `VITE_ANKR_API_KEY` — see [Configuration](#configuration)). A republish built without them breaks those payer checks, so republish builds set `BAWA_REQUIRE_PAYER_KEYS=1`: the build's payer-key guard then fails instead of shipping keyless (keyless development and CI builds only warn).

### What the payer sees

The payer opens the link (`/pay`) with no wallet, no vault and no account. They see your merchant name and reference when set, the amount, the chains and tokens they can pay with (converted live from your one price, grouped by network with search), the exact amount to send with its own copy button, a QR code, the address to copy, an open-in-wallet button where the network has a payment-request standard, and the invoice for the same purchase (copyable and printable). They pay from any wallet they already have. After a partial payment the QR and amount ask for the remainder only. After a confirmed payment, a return URL sends them back to your site with `bawa_id`, `bawa_ref`, `bawa_tx` and `bawa_status` appended — navigation only, not proof: anyone can craft those parameters, so verify the transaction on-chain.

The page then watches the fresh address and reports honestly:

- **Pending** — nothing received yet. **Partial** — underpaid, with the remaining amount to send. **Settling** — payment detected, not yet confirmed. **Completed** — confirmed on-chain, with transaction hash and explorer link. **Overpaid** and **Expired** are reported as themselves. A payment that lands after a legacy link's expiry still counts and is named as paid after expiry; a payment counted through your tolerance is named as such. Confirmation counts are pinned by policy and cannot be lowered by a merchant setting.
- Success is never shown before on-chain confirmation, including for overpayment. Bitcoin needs 6 confirmations; Ethereum and EVM chains need finalised inclusion plus 12 confirmations — except Fuse and Ethereum Classic, whose networks offer no finalised-block source, so they need canonical inclusion plus 12 confirmations (Fuse) or 100 confirmations (Ethereum Classic) under a confirmations-only rule the payer page names while settling and after completion; TRON needs a solidified block. Only the transfers that make up your payment must confirm — a later unrelated transfer to the same address cannot block completion, and earlier partial payments must confirm. New pages never expire; links issued before 2026-12-13 keep their expiry, and a payment that lands after that expiry still counts.

### How your system knows it was paid

Plainly: **there are no webhooks and no server API.** Nothing calls your system back, because there is no Bawa server to call from. There are no scopes and no rate limits to configure either — none exist.

What exists is polling, in the payer's browser: the page checks every 3 seconds (10 seconds on Starknet) for a 60-second budget, then pauses and offers "Check again". The first check of each run is a deep scan (up to 250 transfers) so a payment to a busy address is still found; "Last checked" only moves when a check succeeds, and while auto-check runs the payer page shows no Checking or Last checked line at all; that line returns only when polling pauses or a check fails, and "Check again" stays available throughout. To reconcile in your own system, watch the fresh address on-chain yourself, or check the payment page and your wallet history — the fresh-address-per-invoice design makes that check unambiguous.

## Showcase

Screenshots of the example web wallet (desktop 1280 px, mobile 390 px; 412 px captures and the Welcome, Create, NFTs, Networks, Buy and More surfaces are in docs/preview/), taken from the live site with a fresh unfunded test wallet on 2026-12-12; no recovery-phrase screen is shown. The live demo always serves the latest published build, which may be newer than these shots. Click any shot to open it full-size.

<!-- Keep the raw HTML tables with one tbody per row: Markdown tables
     gain a blank header strip and striped rows on GitHub. -->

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

Home is the portfolio dashboard with one-tap Copy on the address. Assets lists every token with live price and 24h change. Receive is the flat QR card (pick any chain, then any token). Send is a single tap — review, then Send signs offline and broadcasts on EVM chains. Swap executes: quotes, approval, signing, broadcast and confirmation. Add Token adds by name, ticker or contract address, verified against the contract. Wallets renames accounts and deletes per-account. Security holds grouped Locking, Password, Backup, API key and Danger zone sections (delete needs typing DELETE). Activity is the wallet-switchable transaction history; the dated build record is the in-app "What's new" section.

## Chain support

95 chains are supported; 22 curated chains are enabled by default (btc, eth, trx, ton, sol, bsc, matic, arb, op, base, avax, ltc, doge, gnosis, celo, linea, mantle, scroll, opbnb, metis, aurora, fantom) and the other 73 expanded chains are reachable via Networks and Add Token, by name, ticker or contract address verified against the contract. The full list is `SUPPORTED_CHAINS` in `apps/web/src/wallet/chains.ts` and `chainSupport` in `registry/capabilities.json`.

Verification is per operation, not one number: 94 balance-verified, 34 history-verified, 33 payable, 69 offline-signing, EVM Send broadcast plus STON.fi TON swap broadcast, 56 devnet chains. The 69 counts chains whose native send the web wallet signs offline (65 EVM-transaction chains plus BTC, TRX, TON and SOL); the registry capability record verifies local-sign for the four adapter chains (BTC, ETH, TRX, TON) only, so the two numbers measure different evidence and neither replaces the other. The registry export is 95 chains, 191 RPC endpoints, 56 testnets and 23 tokens (`registry/`). The guide's derivation data comes from the upstream Trust Wallet Core registry; Bawa supports 95 of its chains. The web wallet pins wallet-core 4.11.1 (WASM); the Android AAR is 4.8.4. A chain outside the 95 cannot be added from the wallet — it needs a registry change first.

## Create your own

Building with an AI agent? Follow [docs/BUILD-WITH-PROMPTS.md](docs/BUILD-WITH-PROMPTS.md) — the ordered prompt sequence for the web or Android wallet. Building by hand, run the example wallet (Node 22):

```sh
git clone --branch main https://github.com/Pr3eve6ti2o/bawa.git
cd bawa/apps/web
npm ci
npm run build
npm run preview
```

Then open <http://localhost:4173>. No account, no API key and no funds are needed — everything runs locally. You should see the Welcome screen, with Create, Import and watch-only options. Sending works on EVM chains via the single Send tap (never auto-send); the non-EVM Send adapters do not broadcast. Swap execution also broadcasts signed STON.fi orders to TON mainnet.

Or start the one-prompt builder from the repository root — it classifies the request, generates the project into `generated/<profile-id>`, verifies it and writes a JSON report (see [WALLET_BUILDER.md](WALLET_BUILDER.md)):

```sh
node scripts/build-wallet.mjs "Create a Web wallet"
```

Replace the Web request with a multi-chain request for those targets. There is no one-prompt Android create: the Android starter is watch-only and cannot create a wallet on-device, so the builder rejects Android create requests. Scaffold it explicitly with `node scripts/generate-project.mjs android-wallet` — see [Sample requests](docs/sample-requests.md). Or use the menu launcher: `python3 tools/bawa_cli.py`.

Prerequisites: Node **22** (`22.23.4` verified) and Python **3.13** (`3.13.18` verified); for the Android starter also **JDK 17** and **Android SDK 35**. Check the generator from the repository root with `cd tools/hdwallet-gen && npm ci && npm test`.

Known hosting limit: on GitHub Pages, deep links return HTTP 404, but the app still boots via the `404.html` fallback and renders the correct screen. Link unfurlers, crawlers and uptime monitors see the page as missing; hosting that rewrites all paths to `index.html` with a 200 fixes the status.

## How it works

![Bawa architecture: purpose, HD core, vault, providers, outputs, send flow and storage](docs/diagrams/architecture.svg)

![One phrase, one account, 95 chains](docs/diagrams/explainer.svg)

The guide (`docs/` plus the machine-readable `registry/`) tells a person, or an AI agent, how to build a complete wallet from resources that actually exist. The example web wallet (`apps/web/`) is the working proof of that guide. The builder (`scripts/build-wallet.mjs`, `tools/bawa_cli.py`) routes one plain request to the right starter and build steps. [How Bawa works](docs/HOW-IT-WORKS.md) explains it in plain terms, with two Mermaid diagrams kept as text in the Markdown file so they stay in step with the code; the full step-by-step version is [Create the example web wallet](docs/CREATE-EXAMPLE-WALLET.md).

Design direction: polished financial style everywhere, anchored in proven wallet patterns. Receive is one plain QR card with no gradient or hand-drawn frame, and Welcome is one headline with equal Create and Import actions. The design system is [docs/DESIGN-SYSTEM.md](docs/DESIGN-SYSTEM.md).

## Documentation

The single entry point is [docs/index.md](docs/index.md). Every document below has one home; if the fact you need is not in this table, start from that index.

| You need | Read |
| --- | --- |
| Docs index | [docs/index.md](docs/index.md) |
| Build with prompts | [docs/BUILD-WITH-PROMPTS.md](docs/BUILD-WITH-PROMPTS.md) — the ordered prompt sequence for building the web or Android wallet in a few prompts |
| Guide map | docs/README.md |
| Payment pages + API key | [Payment pages and your API key](#payment-pages-and-your-api-key) above, and `docs/CREATE-THIS-SPEC.md` §32 for the full specification |
| Optional features | `docs/CREATE-THIS-SPEC.md` §33.3 — 5 required-build + 35 optional features, each with cost and needs |
| Free or Paid | [docs/FREE-PAID-GUIDE.md](docs/FREE-PAID-GUIDE.md) — Free and Paid paths side by side for every chain and service; the per-chain decision table for the 33 payable chains |
| Free infrastructure | [docs/FREE-INFRASTRUCTURE.md](docs/FREE-INFRASTRUCTURE.md) — verified free providers with their free limits read from each provider's own page |
| Wallet inventory | [docs/WALLET-INVENTORY.md](docs/WALLET-INVENTORY.md) — the counted state of the live web wallet, every claim traced to its file |
| Wallet UI templates | [docs/WALLET-UI-TEMPLATES.md](docs/WALLET-UI-TEMPLATES.md) — screen templates T9–T18 from verified GitHub UI repositories, with licences and reuse warnings |
| Full manual | [docs/README-FULL.md](docs/README-FULL.md) — the previous long-form README, preserved as the full manual |
| How it works | [docs/HOW-IT-WORKS.md](docs/HOW-IT-WORKS.md) |
| Create the example wallet | [docs/CREATE-EXAMPLE-WALLET.md](docs/CREATE-EXAMPLE-WALLET.md) |
| Builder routing | [WALLET_BUILDER.md](WALLET_BUILDER.md) |
| Repository instructions | [AGENTS.md](AGENTS.md) |
| Capability map | [docs/CAPABILITY-MAP.md](docs/CAPABILITY-MAP.md) |
| Wallet lifecycle | [docs/wallet-lifecycle.md](docs/wallet-lifecycle.md) |
| Security | [SECURITY.md](SECURITY.md) |
| Incident log | [docs/INCIDENTS.md](docs/INCIDENTS.md) — disclosure practice, current record, design-against classes |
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
| Wallet engine | `@trustwallet/wallet-core` web `4.11.1`, tools `4.11.1`, Android AAR `4.8.4` — both bumped to 4.11.1 on 2026-12-16 after qualification (DECISIONS §182); each tree pins its own version and integrity |
| Web starter libraries | `@scure/bip39` `2.4.0`; test oracles `bip39` `3.1.2` (bitcoinjs/bip39), `decimal.js` `10.6.0`, `mnemonic-words` `2.0.0`; Python `mnemonic==0.21` (trezor/python-mnemonic). See ADR-0005. |

### Build-time environment variables (`VITE_*`)

All are optional — the wallet runs without any of them, and a feature whose key is missing says so instead of inventing data. Default for every variable: unset. The full key story, including the Relay proxy and the no-config-slot cases, is `docs/CREATE-THIS-SPEC.md` §20.

| Variable | Unlocks |
| --- | --- |
| `VITE_ANKR_API_KEY` | Base history via the Ankr Advanced API multichain endpoint (`apps/web/src/wallet/adapters/ankr.ts`) and NFT holdings on 15 EVM chains (`apps/web/src/wallet/nfts/`) |
| `VITE_NODEREAL_API_KEY` | BNB Smart Chain history via NodeReal (`apps/web/src/wallet/adapters/nodereal.ts`) |
| `VITE_RELAY_PROXY_URL` | Relay swap quotes via your proxy — no key in the app (`apps/web/src/wallet/relay-quotes.ts`) |
| `VITE_COINGECKO_DEMO_KEY` | CoinGecko demo-tier price API key, sent as `x-cg-demo-api-key` (`apps/web/src/wallet/prices.ts`) |
| `VITE_RAMP_HOST_API_KEY` | Ramp buy provider (`apps/web/src/wallet/buy-providers.ts`) |
| `VITE_MOONPAY_API_KEY` | MoonPay buy provider — publishable `pk_` key only; anything else (including a secret key) reads as not-configured and is never echoed (`apps/web/src/wallet/buy-providers.ts`) |
| `VITE_ONRAMPER_API_KEY` | Onramper buy provider (`apps/web/src/wallet/buy-providers.ts`) |
| `VITE_BANXA_PARTNER_REF` | Banxa buy provider — partner subdomain for the referral path (`apps/web/src/wallet/buy-providers.ts`) |
| `VITE_MERCURYO_WIDGET_ID` | Mercuryo buy provider — widget ID in the redirect URL (`apps/web/src/wallet/buy-providers.ts`) |
| `VITE_COINBASE_ONRAMP_APP_ID` | Coinbase Onramp buy provider — public project ID (`apps/web/src/wallet/onramp.ts`) |
| `VITE_PRICE_FEED_STREAM` | Price-feed streaming mode: unset/empty = `cex` (default-on), `off`, `cex+pools`; a typo means `off` (`apps/web/src/wallet/price-feed-types.ts`) |
| `VITE_PRICE_FEED_PUBLIC_RPC` | `1` permits public Solana/EVM WebSocket endpoints for pool legs; default off |
| `VITE_SOLANA_RPC_WS_URL` | Your Solana RPC WebSocket URL for the Raydium v4 leg |
| `VITE_EVM_RPC_WS_URL` | Your EVM RPC WebSocket URL for the Uniswap v3 leg |
| `VITE_BAWA_D2_HISTORY` | D2 history shell master flag: exactly `1` = on, default off; the module is not imported by the app (`apps/web/src/wallet/adapters/d2-history.ts`) |
| `VITE_ETHERSCAN_API_KEY` | Etherscan V2 key for the D2 history shell; paid tier / licence per chain |
| `VITE_SUI_GRAPHQL_ENDPOINT` | Keyed Sui GraphQL endpoint for the D2 shell, superseded by the live `sui.ts` adapter |
| `VITE_D2_HISTORY_PROXY` | CORS proxy base for the D2 history shell |
| `VITE_BAWA_SOLANA_NFT` | Solana NFT DAS master flag: exactly `1` = on, default off; the shipped build sets neither flag nor key |
| `VITE_HELIUS_API_KEY` | DAS API key (Helius or equivalent) for Solana NFTs, only with `VITE_BAWA_SOLANA_NFT=1` |
| `VITE_SOLANA_DAS_ENDPOINT` | Optional DAS endpoint override, https only |
| `VITE_BAWA_PRIVATE_KEY_IMPORT` | Kill switch for private-key import: exactly `0` disables it; enabled by default |

Where a value goes: put it in `apps/web/.env` (copy `apps/web/.env.example`), export it in your shell, or set it as a CI secret at build time. These are build-time variables: Vite inlines them into the public bundle, so treat every value as public and never commit a real key (`.env` is gitignored). Activation is exact: a provider turns on only when its variable above is set at build time in `apps/web/.env`, the shell, or CI secrets — there is no runtime setting. Transak additionally needs a signing backend and can never activate by key alone; MoonPay/Onramper/Mercuryo address pre-fill likewise needs a signing backend, so those rows open without a pre-filled address and say so. Warning: a live-site republish built with zero `VITE_*` keys breaks BNB Smart Chain and Base payment-history checks — set `BAWA_REQUIRE_PAYER_KEYS=1` for republish builds so the payer-key guard fails the build instead. The guard also reports Buy/Relay and price-feed configuration presence by name only (warn-only).

Use the starters: the [Web starter](WALLET_BUILDER.md) (`apps/web`, React 19 + Vite + Tailwind, MIT) and the [Android starter](WALLET_BUILDER.md) (`apps/android`, Kotlin + Compose + Material 3, Apache-2.0).

## Security and honest limits

Bawa is **not** a hosted wallet, custody service or exchange. The full security policy is [SECURITY.md](SECURITY.md).

- **Vault:** the phrase is encrypted with AES-GCM-256 under a key derived with PBKDF2 (600,000 iterations). The password is optional — without one the envelope key comes from the empty password and is effectively unprotected, and the UI says so. The vault key lives in memory only, so reloading the page re-locks by design. Auto-lock is an optional switch inside the Password section in Security, off by default, with a 5-minute idle default (Immediately, 1 minute, 15 minutes, 1 hour and 1 day are the other choices); it does nothing without a password.
- **Passphrase policy:** BIP-39, 24 words, empty BIP-39 passphrase. The same phrase with a different passphrase is a different wallet — record the recorded BIP-39 passphrase policy with the phrase. If a restored wallet looks empty, re-derive your recorded first address with the recorded path and policy; do not conclude the funds were never sent to that address, and never re-fund a guess. See the [full manual](docs/README-FULL.md) for the troubleshooting table.
- **Watch-only** data (xpubs, addresses, labels) is public and stored as such; it can never sign, and it is mainnet-only.
- **Backup shares:** backup shares check the stored vault only. They cannot restore a wallet on a new device. Write down the recovery phrase.
- **Send:** mainnet Send broadcast is EVM-only, on the single Send tap, never auto-send. Swap execution also broadcasts signed STON.fi orders to TON mainnet; the BTC, TRX, TON and SOL Send adapters do not broadcast. The first live mainnet send succeeded 2026-11-29 (OP Mainnet, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250).
- **Limits:** funded swap/Send/Buy still need funds or provider keys to verify. History covers 34 chains; 33 are payable. Arc history joined 2026-12-13 via explorer.testnet.arc.io Blockscout v2 (CORS-open, probed live) but Arc is a testnet, so it is never payable (DECISIONS §126). Velas history and Provenance (native HASH via the Polkachu public LCD, CORS-open) joined the payable set the same day (DECISIONS §127); Velas RPCs still fail, so Velas balances read the explorer API and Velas sends cannot prepare yet. Five remain blocked: Robinhood needs a paid Etherscan tier, Plasma and Stable need a free Etherscan key plus licence, Pharos exposes no keyless endpoint, and Hyperliquid's exchange ledger is not chain history (DECISIONS §121/§127). Sui joined the payable set in enable-all Batch 2 via its keyless GraphQL endpoint. NFT lookup is wired on 40 chains; of the 95 chains, 39 were checked in the 2026-12-15 live check, Hedera is wired but unavailable for a fresh address, and the remaining 55 — Solana included, DAS key-gated — are named not checked ("Checked 39 · Not checked 55", Hedera counted neither way). There is no backup store for the vault, and recovery rehearsal has never been executed.

Found a security issue? Report it privately through [GitHub's private vulnerability reporting](https://github.com/Pr3eve6ti2o/bawa/security/advisories/new), never in a public issue, and never include a mnemonic, private key or other recovery material in an issue, a screenshot or a support message. No private email contact is published. See the [vulnerability disclosure procedure](docs/SECURITY.md#vulnerability-disclosure-procedure).

## If you want a wallet to use

Bawa is builder material: a reference and a starter kit, not a wallet product. If you arrived looking for a wallet to hold funds:

1. **Do not use this repository as your wallet.** The web starter is a reference implementation.
2. **Use a production wallet** (for example Trust Wallet, whose engine this repository's starter is built on) for real funds.
3. **If you want to try the starter**, cold-test it with a disposable wallet: create a fresh wallet in `apps/web`, write the phrase down on paper, lock and unlock it, import it watch-only, and delete the vault afterwards. Never fund it, and never import a phrase that holds real funds. The lifecycle is documented in [docs/wallet-lifecycle.md](docs/wallet-lifecycle.md).

> If Bawa helped you, please give it a star. It costs nothing, it tells other builders this reference is worth their time, and it is the simplest way to support an open-source project maintained by one person. Thank you.

## Contributing

Follow [CONTRIBUTING.md](CONTRIBUTING.md) when you contribute. Report bugs through [GitHub Issues](https://github.com/Pr3eve6ti2o/bawa/issues) using the bug report template there. **First step:** open an issue before starting substantial work, so the approach can be agreed first. If you build something with Bawa, open an issue and it will be listed here.

Thanks to everyone who has contributed to Bawa.

<a href="https://github.com/Pr3eve6ti2o/bawa/graphs/contributors">
 <img src="https://contrib.rocks/image?repo=Pr3eve6ti2o/bawa" alt="Bawa contributors" />
</a>

## Licence

MIT — see [LICENSE](LICENSE). The repository owner, **Pr3eve6ti2o**, maintains Bawa. `captcha/` holds third-party code under GPL-3.0 and AGPL-3.0 (see `captcha/licenses/`), which the MIT licence does not cover; the folder stays in the repository. Other third-party material is listed in [THIRD-PARTY-NOTICES](THIRD-PARTY-NOTICES) and [docs/CREDITS.md](docs/CREDITS.md).

## Credits

Bawa stands on open-source work — the full list, with licences, is in [docs/CREDITS.md](docs/CREDITS.md). The engine is [Trust Wallet Core](https://github.com/trustwallet/wallet-core); the EVM registry is validated against [ethereum-lists/chains](https://github.com/ethereum-lists/chains); swaps run on [Velora](https://github.com/VeloraDEX/sdk) and LI.FI; address-poisoning rules come from [Kenning](https://github.com/getkenning/kenning).

Motion tokens adapted from Material Design 3 by Google (<https://m3.material.io>), available under the Apache License 2.0 and CC BY 4.0. Bawa uses the standard motion scheme (spatial/effects tokens) reimplemented as its own CSS custom properties; no Material code, imagery or branding is included. Changes: values adapted to Bawa's surfaces; expressive scheme not used. Full notices are in [THIRD-PARTY-NOTICES](THIRD-PARTY-NOTICES).

Two repositories the survey flagged, a wallet stealer and a bot that leaked credentials, are deliberately not credited here; both were studied defensively only.
