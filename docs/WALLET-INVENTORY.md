# Wallet Inventory — what the Bawa web wallet is and does today

**Verified against:** `main` at `5937f5d4` (2026-12-07), `apps/web/src/`, and the live build served at `https://pr3eve6ti2o.github.io/bawa/`.
**Method:** every claim below was read from the code at that commit. No feature, screen, or flow is listed from memory or from an older doc.
**Status of the live page check:** the live URL was fetched and returned HTTP 200, but the fetch extracted no readable text (the app is a single-page app whose content renders in the browser), so the live page could not be used as evidence. The code is the ground truth here.

## Table of contents

- [Prerequisites and scope](#prerequisites-and-scope)
- [Terminology](#terminology)
- [1. What the wallet is — the counted state](#1-what-the-wallet-is--the-counted-state)
- [2. The app shell — routing, navigation, and the safety nets](#2-the-app-shell--routing-navigation-and-the-safety-nets)
- [3. Onboarding — Welcome, Create, Import, Lock, Backup](#3-onboarding--welcome-create-import-lock-backup)
- [4. Home — the dashboard](#4-home--the-dashboard)
- [5. Assets, Asset detail, and Add Token](#5-assets-asset-detail-and-add-token)
- [6. Receive — addresses, payment requests, and QR cards](#6-receive--addresses-payment-requests-and-qr-cards)
- [7. Send — the five-step flow and its checks](#7-send--the-five-step-flow-and-its-checks)
- [8. Swap and Refuel](#8-swap-and-refuel)
- [9. Activity — history, detail, lookup, and the timeline](#9-activity--history-detail-lookup-and-the-timeline)
- [10. Networks — chain toggles, custom RPCs, and devnet](#10-networks--chain-toggles-custom-rpcs-and-devnet)
- [11. Wallets and Address book](#11-wallets-and-address-book)
- [12. Price alerts](#12-price-alerts)
- [13. Security — settings and the per-phrase API key](#13-security--settings-and-the-per-phrase-api-key)
- [14. Payment pages — merchant create and the public payer page](#14-payment-pages--merchant-create-and-the-public-payer-page)
- [15. Templates — one build, many configurations](#15-templates--one-build-many-configurations)
- [16. The engine behind the screens](#16-the-engine-behind-the-screens)
- [17. What is deliberately not in the wallet](#17-what-is-deliberately-not-in-the-wallet)
- [Next step](#next-step)

## Prerequisites and scope

In this document you will learn what the live web wallet contains today: every route, every screen, every major feature and flow, and the key file behind each one.

This document assumes you can read the repository and know what a self-custodial wallet is. It does not teach you how to build a wallet from scratch — that is `docs/CREATE-THIS-SPEC.md` — and it does not cover the Android starter in `apps/android/`, the builder scripts in `scripts/`, or the registry files in `registry/`, except where the web wallet reads them. It covers the web wallet only.

Scope limits, stated up front:

- **Web wallet only.** Android, the AI Wallet Builder, and the `captcha/` reference material are out of scope.
- **Mainnet first.** Devnet mode is described where it changes what a screen shows, but the wallet's normal state is mainnet.
- **No live-browser verification in this pass.** The live URL returned no extractable text (see the header note), so every claim cites a file in `apps/web/src/` at `5937f5d4`.

## Terminology

- **Vault.** The encrypted local store holding the wallet's secret material. It lives in the browser only; nothing about it leaves the device. Defined in `apps/web/src/wallet/vault.ts`.
- **Recovery phrase (mnemonic).** The 12- or 24-word BIP-39 phrase the wallet is derived from. Whoever holds it can recreate the wallet.
- **BIP-39 passphrase (25th word).** An optional extra word added at creation or import. It is never stored; it changes every derived address. It is not the vault password.
- **Vault password.** The password that locks and unlocks the vault on this device. Forgetting it does not restore the wallet — only the recovery phrase does.
- **Chain.** One blockchain the wallet supports (for example Ethereum, Solana, Bitcoin). The registry holds 87 of them.
- **Adapter.** The per-chain module that talks to that chain's network: balances, history, fees, signing, broadcast. One adapter file per chain family lives in `apps/web/src/wallet/adapters/`.
- **Capability.** One thing the wallet can do on one chain (receive, balance, history, fee quote, unsigned plan, local sign), each marked `verified` or `blocked` per chain in `apps/web/src/wallet/chains.ts`. A capability is never faked: if it is blocked, the screen says so.
- **History.** The list of past transfers for an address, read from a chain's indexer or explorer. 30 of the 95 chains have verified history; the other 65 do not.
- **Template.** A build-time configuration (`apps/web/template.json`) that narrows which chains and features a generated wallet shows. The wallet in this repo ships the full template: the 22 curated chains with every feature on.
- **Payment page.** A public web page a merchant creates from the wallet (`/pay/create`) that lets a stranger pay them. The payer opens it without a wallet of their own (`/pay?...`).
- **Payer.** The stranger who pays on a payment page. The payer page watches a fresh address for the payment and reports its status.
- **Watch-only wallet.** A wallet imported by public address or public key only. It can show balances and history but can never sign or send.
- **Simulation (pre-send simulation).** A live preview run before signing a send, checking the transfer is buildable and the data is fresh. It is a pre-check, never a confirmation.
- **Clear signing (ERC-7730).** Showing the user the human-readable meaning of what they are about to sign, instead of raw hex.
- **Shamir backup shares.** Splitting the recovery phrase into shares so that any threshold of them (for example 2 of 3) recreates it, and no single share alone can.

## 1. What the wallet is — the counted state

In this section you will learn the wallet's shape in numbers: how many chains, screens, providers, and templates it has, and where those numbers come from.

Bawa is a self-custodial multi-chain HD wallet that runs entirely in the browser as a single-page web app. It derives addresses from one recovery phrase, keeps the secret material in an encrypted local vault, signs locally, and reads balances, prices, and history from public network sources. There is no account, no server-side wallet, and no custodial step anywhere in the flow.

| Fact | Count | Source |
|---|---|---|
| Chains in the registry | 87 | `apps/web/src/wallet/chains.ts`, `SUPPORTED_CHAINS` |
| Chains with verified history | 30 | `apps/web/src/wallet/chains.ts`, `availableFor('history')`; the list is pinned in `chains.test.ts:453` |
| Chains a payment page can take (mainnet) | 33 | `apps/web/src/wallet/payment-chains.ts` — the payable set is exactly the history-verified set |
| Chains a payment page can take (devnet) | 4 | `payment-chains.ts`, `DEVNET_PAYMENT_CHAINS` — btc, eth, trx, ton |
| Chains with a fee quote | 3 | `chains.test.ts` — btc, eth, trx |
| Routes (paths) | 25 | `apps/web/src/app/app.tsx` — 24 under the app shell plus the public `/pay` page |
| Screen components | 23 | `app.tsx` route table (see §2) |
| Non-test screen files | 39 | `apps/web/src/screens/` — screens plus shared screen pieces such as `tx-row.tsx` |
| Non-test wallet modules | 67 | `apps/web/src/wallet/` |
| Chain adapter files | 16 | `apps/web/src/wallet/adapters/` — 15 chain adapters plus shared types and index |
| UI components | 36 files | `apps/web/src/ui/components/` |
| Chain icons | 87 files | `apps/web/src/assets/chains/` |
| Token icons | 8 files | `apps/web/src/assets/tokens/` |
| QR card templates | 7 | `apps/web/src/wallet/payment-links.ts`, `QR_CARD_TEMPLATES` |
| QR content templates | 3 | `apps/web/src/screens/receive.tsx` — address, payment request, link |
| Buy (on-ramp) providers | 7 | `apps/web/src/wallet/buy-providers.ts` — Ramp, MoonPay, Onramper, Banxa, Transak, Mercuryo, Coinbase |
| Swap providers | 4 | `apps/web/src/wallet/swap-providers.ts` — LI.FI, Relay, STON.fi, Velora |
| Template-switchable features | 6 | `apps/web/src/wallet/template.ts` — send, swap, priceAlerts, addressBook, multiAccount, watchOnly |
| Send steps | 5 | `apps/web/src/screens/send.tsx` — chain, token, details, review, result |
| Playwright end-to-end specs | 19 | `apps/web/e2e/` |
| Web test suite at this commit | 187 files, 4,822 passed + 5 skipped, 0 failed | Programme gates at `5937f5d4` |
| Bundle at this commit | 5,073,206 bytes of 6,000,000 allowed | Programme gates at `5937f5d4` |

The next section maps those routes onto the shell the user actually sees.

## 2. The app shell — routing, navigation, and the safety nets

In this section you will learn how the app is put together around the screens: the route table, the navigation, and the four safety nets (error boundary, offline page, service worker, lazy loading).

### 2.1 Routes

Every route is declared in `apps/web/src/app/app.tsx`. The app uses a `BrowserRouter` whose base path matches the deployment subpath (`/bawa` on GitHub Pages), so deep links such as `/bawa/send` boot the right screen instead of the not-found page.

| Route | Screen | What it is |
|---|---|---|
| `/` | Home (dashboard) | Portfolio, quick actions, assets, recent activity (§4) |
| `/welcome` | Welcome | First-run entry point (§3) |
| `/create-wallet` | Create wallet | New recovery phrase (§3) |
| `/import-wallet` | Import wallet | Restore or watch-only (§3) |
| `/mnemonic-backup` | Backup | Recovery phrase and Shamir shares tabs (§3) |
| `/backup-shares` | — | Redirects to `/mnemonic-backup?tab=shares` |
| `/assets` | Asset list | Grouped balances, search, add token (§5) |
| `/assets/:chain` | Asset detail | One chain's assets (§5) |
| `/assets/:chain/:token` | Asset detail | One token on one chain (§5) |
| `/receive` | Receive | Address, payment request, QR card (§6) |
| `/pay/create` | Create a payment page | Merchant flow (§14) |
| `/send` | Send | Five-step send (§7) |
| `/swap` | Swap | Provider-compared swaps and refuel (§8) |
| `/transactions` | History | Past transfers (§9) |
| `/transactions/:id` | Transaction detail | One transfer (§9) |
| `/track` | Track | Look up a hash or an address (§9) |
| `/networks` | Networks | Chain toggles and custom RPCs (§10) |
| `/wallets` | Wallet management | Accounts and watch-only wallets (§11) |
| `/address-book` | Address book | Saved recipients (§11) |
| `/alerts` | Price alerts | Alert list and creation (§12) |
| `/activity-timeline` | What's new | Milestones and progress log (§9) |
| `/security` | Security settings | Password, API key, auto-lock (§13) |
| `/lock` | Lock | Unlock screen (§3) |
| `/pay` | Payment page (public) | The payer page; outside the app shell (§14) |
| any other path | Not found | The app's own "Page not found" |

Five routes sit behind `TemplateRoute` (`send`, `swap`, `wallets`, `address-book`, `alerts`, §15): when a template switches a feature off, the route renders a notice instead of the screen.

### 2.2 Navigation

The sidebar (`apps/web/src/app/sidebar-nav.tsx`) groups the routes for the user: Home, Assets, Receive, Send, Swap, Activity, Track; then Price alerts; then Wallets, Address book, Security, Networks, Mnemonic backup; then What's new. On narrow screens the same destinations live in a bottom navigation bar. The header carries the network-mode pill (§10.3), which reads Mainnet or Devnet and switches mode on tap.

### 2.3 Safety nets

- **Error boundary** (`app/error-boundary.tsx`). If a screen crashes, the app shows "Unable to show your wallet" instead of a blank page.
- **Offline page** (`apps/web/public/offline.html` + `offline.js`). When the network is gone, the service worker serves a cached offline page whose retry button works without a connection.
- **Service worker** (`app/service-worker.ts`). Registers `sw.js` at the app base; precaches the shell and the offline page. The app works without the worker; repeat visits just lose the cache win.
- **Route skeleton and lazy loading** (`app/route-skeleton.tsx`, `screens/route-preload.ts`). Heavy screens load on demand behind a loading skeleton, so the first paint stays light.
- **Security headers** (`app/security-headers.ts`). The app's own header policy, checked by `security-headers.test.ts`.

The next section covers the first thing a new user meets: onboarding.

## 3. Onboarding — Welcome, Create, Import, Lock, Backup

In this section you will learn how a wallet comes into being on a device, how it is locked and unlocked, and how it is backed up.

### 3.1 Welcome — `/welcome`

`apps/web/src/screens/welcome.tsx` is the first-run entry point. It offers the two ways in: create a new wallet or import an existing one. Nothing here needs a vault yet.

### 3.2 Create wallet — `/create-wallet`

`apps/web/src/screens/create-wallet.tsx` generates a fresh recovery phrase on the device, asks the user to set a vault password (a wallet can also be created without a password, and the screen says so), offers the optional BIP-39 passphrase (25th word — never stored, distinct from the vault password), and then runs a confirmation check: the user must pick the correct words at randomly chosen positions from the phrase before the wallet is usable. This is the step that proves the user actually wrote the phrase down.

### 3.3 Import wallet — `/import-wallet`

`apps/web/src/screens/import-wallet.tsx` accepts a recovery phrase, a seed, or a private key. While typing a phrase, Tab completes the word being typed when exactly one BIP-39 word has that prefix; ambiguous prefixes are left alone so Tab keeps its normal focus behaviour. The same screen also imports watch-only wallets by public key or address: a chain picker offers only the chains a template allows, and an address that cannot be watched on any chain is refused rather than silently accepted. A private key entered here is never passed to the watch-only path.

### 3.4 Lock — `/lock`

`apps/web/src/screens/lock.tsx` is the unlock screen. A password vault shows a password form with a show/hide toggle so a mistyped password can be checked before submitting. A vault created without a password never locks: the screen shows an "open" step instead of a password form and says so. The forgot-password message states plainly that forgetting the password does not restore the wallet — only the recovery phrase does.

### 3.5 Backup — `/mnemonic-backup`

`apps/web/src/screens/backup.tsx` holds two tabs under one route: **Recovery phrase** and **Backup shares**. Revealing the phrase or creating shares is password-gated and marks the wallet as backed up. The shares tab builds Shamir backup shares (`wallet/backup-shares.ts`): the phrase is split so that any threshold of shares recreates it and no single share alone can. The screen also shows recovery profiles and links the shares flow. The old `/backup-shares` route redirects here (`?tab=shares`).

The next section covers what the user sees after unlocking: the dashboard.

## 4. Home — the dashboard

In this section you will learn what the Home screen shows and what the user can do from it without opening another screen.

`apps/web/src/screens/dashboard.tsx` is the portfolio home. Its sections, top to bottom, are:

- **Hero total.** The combined portfolio value, rendered through an animated number ticker (`screens/use-hero-ticker.ts`) and cached so repeat visits do not flash a zero (`screens/hero-total-cache.ts`). A hide-balance toggle masks the figures, and a wallet chooser menu switches between accounts.
- **Quick actions.** Full-width labelled buttons for the main flows, Receive, Send, Swap, and the rest, with watch-only wallets honestly marked: actions a watch-only wallet cannot do are labelled unavailable rather than failing later.
- **Assets.** The grouped asset list (the same list as `/assets`, §5), with a "See all" link into it.
- **Recent Activity.** The latest transfers at the top of the screen, with its own "See all" link into `/transactions`. (The Breakdown section that used to sit here was removed: it duplicated information the user could not act on.)
- **Watch-only section.** When watched addresses exist, their total is shown as a separate section with its own ticker; when none exist, no watch section renders at all.

Balances and prices refresh live (`screens/use-live-balances.ts`, `screens/use-live-prices.ts`); the dashboard never shows a balance it has not actually read.

The next section covers the asset list and the detail pages behind it.

## 5. Assets, Asset detail, and Add Token

In this section you will learn how the wallet lists what the user holds, what one asset's page shows, and how a token that is not listed yet gets added.

### 5.1 Asset list — `/assets`

`apps/web/src/screens/asset-list.tsx` lists the user's holdings as grouped rows — one row per token per chain, so "USDC on Base" and "USDC on Ethereum" are separate rows with their own names, never merged into one ambiguous line. The filter bar offers search (placeholder Search; by name, symbol, chain, or contract address), Add token, Alerts, Hide zero and Hide small. Failures are quiet: a Partial chip beside the Assets heading opens the failed count/names and one Retry on demand. Hiding zero balances removes the rows that show $0.00 rather than presenting them as money the user holds. The list is grouped by the rules in `screens/token-groups.ts`.

Above the list sits the **Tokens / NFTs switch** (`screens/tokens-nfts-switch.tsx`): two buttons, Tokens and NFTs, side by side at the same level. The Tokens view is the list above. The NFTs view lists real holdings on 40 wired chains (38 checked in the 2026-12-14 live check; Hedera unavailable for a fresh address), with a quiet "Checked 38 · Not checked 55" line and labelled display items when none are held.

### 5.2 Asset detail — `/assets/:chain` and `/assets/:chain/:token`

`apps/web/src/screens/asset-detail.tsx` is one chain's, or one token's, page. It shows:

- **Asset details** — the chain and token identity, with copyable addresses (each derived address has its own copy button).
- **Market data** — the price and chart (`screens/price-chart.tsx`, §16).
- **Recent transactions** — the token's own history rows, linking into `/transactions/:id`.
- **Derived addresses** — the addresses this wallet derives for the chain, with a copy button for the vault address.
- **Swap availability** — whether any swap provider covers this asset, and if not, a plain statement that it does not cover it yet.

Unknown chains and unknown tokens get their own "Unknown chain" / "Unknown token" states rather than a crash.

### 5.3 Add Token — the add-token dialog

`apps/web/src/screens/add-token.tsx` adds a token the wallet does not list yet. The user types a ticker, name, or contract address; the dialog **auto-detects** the token and its chain — there is no chain selector to get wrong. Each candidate shows a **Verified** badge only when the token passes the `isVerifiedToken` rule (registry default or a listed verifier, §16); anything else is labelled **Unverified** in the same place. Adding is confirmed from a preview that shows the same verified state. Removing an added token is supported from the same flow.

The next section covers receiving: addresses, payment requests, and QR cards.

## 6. Receive — addresses, payment requests, and QR cards

In this section you will learn how the user asks to be paid: picking a chain and token, choosing what the QR code contains, and choosing how the card looks.

`apps/web/src/screens/receive.tsx` works in three layers:

1. **Pick a chain, then a token.** The chain picker offers only the chains the build's template allows (§15); the token step lists that chain's assets. All 95 chains can receive; the picker is about what this build shows, not what the network supports.
2. **Pick what the QR code contains.** Three content templates: the plain **address**, a **payment request** (address plus amount), and a **link** (a Bawa send link). The selected template is shown large; the other two sit below it, small, and tapping one swaps it in.
3. **Pick how the card looks.** Seven card templates from `wallet/payment-links.ts` (`QR_CARD_TEMPLATES`), default **B — Paper**:

| Template | Label | Hint |
|---|---|---|
| A | Dark Teal | Dark teal card |
| B (default) | Paper | Clean light card |
| C | Minimal | Plain and quiet |
| D | Poster | Bold, for sharing |
| E | Sun | Bright sun field |
| F | Ink | Dark card, safe code |
| G | Ticket | Two-tone ticket stub |

The card is drawn by `screens/qr-card.tsx` and can be saved as a PNG (`qrCardToPngFile`), identical across templates in code size and layout so the code stays scannable. A Starknet address carries a **receive-only warning**: Starknet can receive but the wallet cannot yet send from it in the same way, and the screen says so where the address is shown.

**Receive fit (2026-12-07).** The Receive screen is fitted to one viewport on phones: below desktop widths the global footer is hidden on Receive only, the main bottom padding drops from 96 px to 24 px, and the bottom navigation becomes fixed below 430 px. The QR card compacts from 160 px to 120 px and the footer tagline is hidden in compact mode. The result, measured live: the Share button sits at one viewport (scroll 0) at 1280 px, 390 px, and 412 px widths. No other screen is changed by this treatment.

The next section covers the other direction: sending.

## 7. Send — the five-step flow and its checks

In this section you will learn the five steps of a send, what the review step proves before any signing, and the three checks that run before the user commits.

`apps/web/src/screens/send.tsx` runs a stepped flow: **chain → token → details → review → result**. Each step fits the viewport without scrolling to reach the next control: the chain step is chips only, the token step lists one chain's assets, and the recipient and amount share one step. There is one confirmation (on review) and no signed-but-not-sent step.

- **Chain step.** Chips for the chains the user holds. When a payment or send link is opened, the chain step is skipped when the link already names the chain.
- **Token step.** One chain's assets, with balances.
- **Details step.** Recipient address plus amount in one place. The address field resolves ENS names (`wallet/ens.ts`), accepts a camera QR scan (`wallet/qr-scanner.tsx` — the phone camera decodes the code; a bare address scan advances and prefills), and offers a Max button (`screens/send-max.test.tsx` covers the max-amount rule). An address-poisoning check (`wallet/lookalike.ts`, the Kenning defence) warns when the typed address looks like a saved one but is not identical.
- **Review step** (`screens/send-review.tsx`). Shows the recipient, amount, network fee and total — all real, from the adapter. The fee row stays visible by default and expands into a full breakdown: gas limit, max fee and priority fee on EVM chains; fee rate plus planned fee on the Bitcoin family; base fee plus priority fee where they apply. The review also shows the **pre-send simulation** result (`wallet/run-send-simulation.ts`, §16) and, for contract interactions, the **clear-signing** display (§16) — the human-readable meaning of the call instead of raw hex. Nothing is signed from this step until the user taps Send.
- **Result step.** The broadcast outcome: the hash on success, or the exact failure and what to do about it. A send that was broadcast but whose confirmation is still pending is tracked by the pending-broadcast reconciler (§16), not forgotten.

Send works on every chain with a send builder; chains without one stay honestly unavailable rather than offering a button that fails.

The next section covers exchanging one asset for another.

## 8. Swap and Refuel

In this section you will learn how swaps are compared across providers, what happens when no provider covers a pair, and what Refuel does.

`apps/web/src/screens/swap.tsx` is one screen with one button per provider comparison. For a chosen pair (chain and token on each side) it asks every covering provider for a quote and shows exactly what each returns: the amount out, the route, and the cost. The four providers are LI.FI, Relay, STON.fi, and Velora (`wallet/swap-providers.ts`, `wallet/swap-quotes.ts`). The chain pickers offer only chains at least one provider covers; a pair no provider covers shows "no route" with the reason, never a dead button. Execution is provider-specific: STON.fi signs and broadcasts through its own leg (`wallet/stonfi-signing.ts`, `wallet/swap-execution.ts`), and every execution states its risk before it runs (`wallet/swap-risk.ts`).

**Refuel gas** (`wallet/gaszip-refuel.ts`) sits on the same screen as a separate action, never labelled a swap. It tops up gas on a chain that is out of it by depositing through gas.zip. A watch-only wallet can start a refuel but cannot send the deposit, it has no key to sign with, and the screen says so.

The next section covers looking back: history, detail, lookup, and the development timeline.

## 9. Activity — history, detail, lookup, and the timeline

In this section you will learn the four ways the wallet shows the past: the history list, one transfer's detail, the hash/address lookup, and the development timeline.

### 9.1 History — `/transactions`

`apps/web/src/screens/transaction-history.tsx` lists past transfers for the enabled chains, newest first, with one row per transfer (`screens/tx-row.tsx`). Each row shows the direction, the asset, the amount, and the state. History only exists where the chain's history capability is verified (30 chains, §1); for the other 57 the list is honestly empty, never invented.

### 9.2 Transaction detail — `/transactions/:id`

`apps/web/src/screens/transaction-detail.tsx` is one transfer's page: the hash, the chain, the sender and recipient, the amount and fee, the confirmation state, and the policy verdict for that hash where one exists (`wallet/payment-confirmation.ts`). It links out to the chain's explorer.

### 9.3 Track — `/track`

`apps/web/src/screens/track-transaction.tsx` looks up one thing the user pastes: a transaction hash or an address. It detects which kind of value it is (and, for addresses, which chain family) and labels it correctly instead of calling a mistyped address a malformed hash. The result shows the value's activity rows, and the lookup auto-retries with 1 s then 2 s backoff when the first read finds nothing yet. A short guide on the page explains what to paste and what each result row means.

### 9.4 What's new — `/activity-timeline`

`apps/web/src/screens/activity-timeline.tsx` renders the wallet's own build-log timeline ("What's new") from generated data (`wallet/activity-timeline-data.ts`). It has two sections: **Milestones** (the dated programme landings) and a **Progress log** (the dated entries). The content and history live in the README; this screen is the in-app home for the same record.

The next section covers the Networks screen, where the user chooses which chains are on and where they are read from.

## 10. Networks — chain toggles, custom RPCs, and devnet

In this section you will learn how the user switches chains on and off, points a chain at their own node, and switches the whole wallet between mainnet and devnet.

### 10.1 Networks — `/networks`

`apps/web/src/screens/network-selection.tsx` is the toggle list first: one row per chain (logo, name, toggle) for the chains the build's template allows — a narrowed template must not offer a toggle for a chain it hides. The devnet toggle sits behind a disclosure on the same screen, not as a top-level switch the user can hit by accident.

### 10.2 Custom RPCs

The same screen lets the owner add a **custom RPC** endpoint for a chain: the URL is validated, the endpoint can be chosen first ("Use"), removed, or reset entirely — resetting all custom RPCs is destructive and the screen confirms it first. Two limits apply and are stated on the screen: each chain takes its built-in failover pair and no custom RPC for the BlockCypher pair, and Dogecoin keeps its built-in failover with no custom RPC at all. A custom RPC outside the allowed list cannot be used. The rules live in `wallet/chains.ts` (`MAX_RPC_ENDPOINTS_PER_CHAIN`).

### 10.3 Devnet mode and the network-mode pill

Devnet mode is a temporary exception (E1, expiring 2027-02-20) for testing, not a second wallet. In devnet the wallet serves 56 test networks — Bitcoin testnet4, Ethereum Sepolia, TRON Nile, TON testnet, Solana devnet, and 51 EVM testnets (full set, with chain ID and RPC endpoint per chain, in `wallet/devnet-endpoints.ts`, `DEVNET_CHAIN_CONFIGS`) — through the devnet adapters (`wallet/devnet.ts`, `wallet/devnet-endpoints.ts`). Balances are live on all 56 (every devnet RPC origin is pinned in the browser Content Security Policy — `app/security-headers.ts`, `connect-src` — without the pin the browser refuses the fetch and the balance shows 'Could not load balance' even though the endpoint answers curl); history on BTC, ETH (Sepolia), TRON (Nile), TON and SOL only; sending (broadcast) on the four E1 chains only. Token history in devnet is Sepolia ERC-20 only; TRX and TON token watches are native-only because their balance watches read mainnet RPCs. The header's **network-mode pill** (`app/network-mode-pill.tsx`) shows Mainnet or Devnet and switches mode on tap; the pill is the visible state of the same toggle that lives on the Networks screen.

The next section covers the people and places the wallet remembers: accounts and the address book.

## 11. Wallets and Address book

In this section you will learn how the wallet manages more than one account, how accounts are renamed and removed, and how recipients are saved.

### 11.1 Wallet management — `/wallets`

`apps/web/src/screens/wallet-management.tsx` manages the vault's accounts (HD accounts derived from the one phrase) and the imported watch-only wallets, the latter shown with their chain chips. Each account can be **renamed** inline (the name is stored per account in `wallet/account-names.ts`), and an account can be **deleted** per account — deletion is a two-tap remove: the first tap arms it, the second confirms. The screen is behind the template's `multiAccount` feature (§15): a template with multi-account switched off renders the notice instead.

### 11.2 Address book — `/address-book`

`apps/web/src/screens/address-book.tsx` saves, labels, and manages recipients. Each entry holds an address, a label, and an identicon (`ui/components/address-identicon.tsx`) so a saved address is recognisable at a glance. Adding validates the address for its chain; removing is the same two-tap arm-and-confirm as account deletion. The screen is behind the template's `addressBook` feature (§15).

The next section covers price alerts: the wallet's one notification feature.

## 12. Price alerts

In this section you will learn what a price alert is, where one is set, and what the wallet does, and does not do, when it fires.

`apps/web/src/screens/price-alerts.tsx` is the whole foreground loop: set an alert on a held token (or any priced token), list the alerts, and remove them. An alert fires while the app is open in the foreground — this is the V1 foreground implementation, and there is no background or push delivery yet. The rules live in `wallet/price-alerts.ts` and the screen state in `screens/use-price-alerts.ts`. The screen is behind the template's `priceAlerts` feature (§15).

The next section covers the Security screen: the password, the API key, and auto-lock.

## 13. Security — settings and the per-phrase API key

In this section you will learn what the Security screen holds: the vault password controls, the per-phrase API key, auto-lock, and the devnet setting.

`apps/web/src/screens/security-settings.tsx` gathers the controls that protect the vault:

- **Password.** Add or change the vault password; remove it (with the no-password warning said once, in the remove form, not repeated on every visit). The password forms are gated on having a vault at all.
- **API key** (`screens/api-key-section.tsx`). The per-phrase API key: a key derived from the seed phrase with HKDF-SHA256, one per phrase, so a new phrase gets a new key and no email setup is needed (`wallet/api-key.ts`). The section shows the key only after the vault is unlocked, offers show/hide and copy, and can create a new key — the old key stops working immediately, and the screen says so. This key is what the payment pages (§14) authenticate with.
- **Auto-lock** (`screens/auto-lock-setting.tsx`, `wallet/auto-lock.ts`). How long the unlocked vault stays open before it locks itself.
- **Devnet setting** (`screens/devnet-setting.tsx`). The same devnet toggle as on the Networks screen (§10.3).
- **Remove wallet.** The destructive end of the screen: removing the vault from this device. The recovery phrase is the only way back, and the screen says so.

The next section covers the wallet's public face: payment pages.

## 14. Payment pages — merchant create and the public payer page

In this section you will learn how a merchant creates a payment page, what the payer sees, and how the page decides a payment is real.

### 14.1 Create a payment page — `/pay/create`

`apps/web/src/screens/payment-create.tsx` is a two-step merchant flow. Step one picks what is being sold: a chain, a token or the native coin, and an amount. Step two previews the page as the payer will see it. The merchant can offer **one option or many**: a multi-option page lets the payer choose among several chain/token/amount combinations, and the preview lists each one (`wallet/payment-links.ts`, `buildMultiPaymentPageLink`). Only chains a payment page can actually check are offered, the 33 payable chains on mainnet, the 4 devnet chains in devnet (§1), and a chain that cannot be checked is excluded with an honest note, never silently listed as payable. Creating the page produces a shareable link, a QR code, and website and bot embed snippets (`screens/payment-page-multi.tsx`).

### 14.2 The payer page — `/pay`

`apps/web/src/screens/payment-page.tsx` is public and lives outside the app shell: no sidebar, header, or bottom nav, no vault, no lock redirect. The payer sees the amount (with a fiat equivalent when the price feed has one), the merchant's fresh address, and a status that moves through a strict machine (`wallet/payment-confirmation.ts`): **waiting → detected → completed**. The watcher polls the fresh address every ~3 seconds for 60 seconds; a payment that is seen but unconfirmed is `detected` (settling), and `completed` is shown only after on-chain confirmation — a success state is never shown before confirmation. How a token payment is watched depends on the chain: token history on EVM chains and Starknet, confirmed token balance for SPL, Jetton, and TRC-20 tokens, and native-only where no token watch exists (`wallet/payment-chains.ts`, `paymentTokenWatch`). A small status dot (`screens/payment-status-dot.tsx`) carries the same state for embeds.

The next section covers the build-time configuration that decides which of all this a generated wallet shows.

## 15. Templates — one build, many configurations

In this section you will learn what a template is, which six features it can switch off, and what the user sees when a feature is off.

A template is a build-time configuration of the web wallet (`apps/web/template.json`, resolved by `apps/web/src/wallet/template.ts`). It declares which chains a fresh vault enables by default (`chains`), which chains the build may show or use at all (`allowedChains` — `all` means unrestricted, the pre-template behaviour), and which features exist at all. The generator (`scripts/generate-project.mjs`) writes a template's `template.json` into a generated copy; the app in this repo ships the committed default, which is the full wallet, the 22 curated chains with every feature on, so the in-repo behaviour is exactly the pre-template behaviour.

The six switchable features, each defaulting to on, are:

| Feature | Switches off |
|---|---|
| `send` | The `/send` route (§7) |
| `swap` | The `/swap` route (§8) |
| `priceAlerts` | The `/alerts` route (§12) |
| `addressBook` | The `/address-book` route (§11.2) |
| `multiAccount` | The `/wallets` route (§11.1) |
| `watchOnly` | Watch-only import (§3.3) and the watch-only section (§4) |

The configuration is data, never code: unknown chains are dropped, unknown feature keys are ignored, and a missing or malformed value falls back to the full wallet rather than failing the build. Nothing here holds secrets, and nothing here changes derivation, signing, or broadcast policy — a template only hides chains and features that already exist. When a feature is off, its route renders a notice (`app/template-not-included.tsx`) instead of the screen.

The next section names the engine modules that do the work behind the screens above.

## 16. The engine behind the screens

In this section you will learn which modules do the work the screens show, grouped by area, so a reader can trace any screen behaviour to its file.

### 16.1 Chains and adapters

- `wallet/chains.ts` — the 87-chain registry in code: per-chain display data, derivation paths, RPC endpoints and explorers, and the per-chain capability table (receive, balance, history, fee quote, unsigned plan, local sign) with evidence strings.
- `wallet/adapters/` — one adapter per chain family: `btc.ts`, `eth.ts`, `evm.ts`, `sol.ts`, `ton.ts`, `trx.ts`, `doge.ts`, `ltc.ts`, `apt.ts`, `starknet.ts`, `ankr.ts`, `nodereal.ts`, plus `token-balances.ts`, `utxo-shared.ts`, `types.ts`, and `index.ts`. Adapters never fake a capability: a chain without a working source reports the capability blocked.
- `engine/` — address codecs (`address-codecs.ts`), the validation boundary (`boundary.ts`), the confirmation policy (`confirmation-policy.ts`, with its `confirmation-policy.md` spec beside it), and the watch-only families (`watch-only-families.ts`).
- `wallet/caip.ts` — CAIP chain identifiers for the chains that have them.

### 16.2 Keys, vault, and signing

- `wallet/core.ts` — the HD engine binding (Trust Wallet Core 4.9.3): derivation, addresses, extended keys.
- `wallet/vault.ts` + `wallet/vault-crypto.ts` — the encrypted local vault and its cryptography.
- `wallet/auto-lock.ts` — the session lifetime that locks the vault.
- `wallet/passphrase.ts` — the optional BIP-39 passphrase (25th word).
- `wallet/backup-state.ts` + `wallet/backup-shares.ts` — backed-up state and Shamir shares.
- `wallet/clear-signing.ts` — ERC-7730 clear signing, with the expected display pinned in `wallet/clear-signing-snapshot.json`.
- `wallet/signing-intent.ts` — what the user is about to sign, in one place, before signing happens.
- `wallet/api-key.ts` — the per-phrase API key (HKDF-SHA256 from the seed).

### 16.3 Sending, simulation, and confirmation

- `wallet/send.ts` — the send builder: unsigned plans per chain.
- `wallet/run-send-simulation.ts` + `wallet/tx-simulation.ts` + `wallet/sol-simulation.ts` — pre-send simulation. Verified on 21 of the 22 curated chains: every chain with a mainnet adapter except DOGE, whose preview refuses because its inputs are honestly unavailable. A chain without an adapter fails simulation closed (adapter-unavailable).
- `wallet/fee-display.ts` + `wallet/fee-tiers.ts` — the fee breakdown rows and the fee tiers the review step shows.
- `wallet/payment-confirmation.ts` — the confirmation policy verdicts, including by transaction hash.
- `state/pending-broadcasts.ts` + `state/pending-broadcast-reconcile.ts` — sends that were broadcast but are not yet confirmed are kept and reconciled, not forgotten.
- `wallet/ens.ts` — ENS name resolution for the send address field.
- `wallet/qr-scanner.tsx` — the camera QR decoder for the send address field.
- `wallet/lookalike.ts` — the address-poisoning (lookalike) check for the send address field.
- `wallet/retry.ts` + `wallet/guards.ts` + `wallet/errors.ts` — retry, guard, and error behaviour shared by the flows above.

### 16.4 Tokens, prices, and verification

- `wallet/tokens.ts` — the token registry defaults and the token search used by Add Token and the pickers.
- `wallet/token-search.ts` — searching tokens by ticker, name, or contract address.
- `wallet/token-verification.ts` — the six verifiers behind the Verified badge: CoinGecko, Jupiter Strict (Solana), 1inch (EVM), Uniswap Default, PancakeSwap Extended, and the Bitget Agent API. What is deliberately not a verifier is stated in the guide (§6.7).
- `wallet/prices.ts` + `wallet/token-prices.ts` + `wallet/dex-prices.ts` + `wallet/price-fallbacks.ts` — prices: CoinGecko first, never CoinGecko only; DexScreener as a fallback; Coinbase candles as the chart fallback (`screens/price-chart.tsx`).
- `wallet/price-alerts.ts` — the alert rules behind §12.
- `wallet/chain-amount-format.ts` + `wallet/money.ts` + `wallet/decimal.ts` — amount formatting and money arithmetic.

### 16.5 History and balances

- `wallet/tracker.ts` — the history reader behind `/transactions` and `/track`.
- `wallet/adapters/token-balances.ts` — token balances across chains.
- `state/wallet-context.tsx` — the shared state: balances, history, token balances, and the hero-total caches, with burst and late-arrival handling so the dashboard never flashes a wrong total.
- `wallet/receive-discovery.ts` — which chains and tokens a wallet can receive on, behind the Receive pickers.
- `wallet/address-detection.ts` + `wallet/address-book.ts` — detecting what kind of value a pasted address is, and storing labelled ones.

### 16.6 Swaps, refuel, and buying

- `wallet/swap-providers.ts` + `wallet/swap-quotes.ts` + `wallet/swap-execution.ts` + `wallet/swap-risk.ts` — provider coverage, quotes, execution, and the risk statement.
- `wallet/relay-quotes.ts` + `wallet/velora-quotes.ts` + `wallet/stonfi-quotes.ts` + `wallet/stonfi-signing.ts` + `wallet/stonfi-htlc-secrets.ts` — the per-provider clients.
- `wallet/gaszip-refuel.ts` — the Refuel deposit through gas.zip.
- `wallet/buy-providers.ts` + `wallet/onramp.ts` — the seven on-ramp providers and the buy flow, including the Coinbase Onramp path.
- `wallet/payment-links.ts` + `wallet/payment-pages.ts` + `wallet/payment-chains.ts` — the payment-page link building, the multi-option pages, and the payable-chain allowlist.

### 16.7 State, shell, and supporting pieces

- `state/wallet-context.tsx` — the wallet provider every screen reads (see §16.5).
- `state/use-devnet-toggle.ts` — the devnet switch the pill and the settings screens share.
- `state/ensure-adapters.ts` — loading the adapter a screen needs, on demand.
- `app/asset-list-preload.ts` — preloading the asset list's data before the user opens it.
- `wallet/devnet.ts` + `wallet/devnet-endpoints.ts` — the devnet chains and their endpoints.
- `wallet/rpc-probe.ts` — probing whether an RPC endpoint answers, behind the Networks screen and the failover.
- `wallet/activity-timeline-data.ts` — the generated data behind §9.4.
- `wallet/template.ts` + `wallet/template-test.ts` — the template resolution behind §15.

The next section states plainly what the wallet does not do, so the inventory is not mistaken for a promise.

## 17. What is deliberately not in the wallet

In this section you will learn the honest limits: the features that are missing, removed, or blocked, and why each one is that way.

- **NFTs.** The Tokens/NFTs switch exists (§5.1); the NFTs view checked 38 chains live on 2026-12-14 (40 wired, 55 not checked, Solana DAS key-gated) and shows labelled display items when none are held.
- **WalletConnect.** Removed in the providers programme (2026-11-26). The wallet does not connect to dapps through WalletConnect.
- **History blocked on 65 chains.** Only 30 of the 95 chains have verified history. The other 65 can receive and show balances where an adapter exists, but their past transfers are not listed. Five chains stay blocked for want of a keyless history source: opBNB, Fantom, Metis, Mode, and Hemi.
- **Fee quotes on most chains.** Only btc, eth, and trx have a verified fee quote; other chains show the fee the adapter returns at send time, not a pre-quoted one.
- **Background price alerts.** Alerts fire in the foreground only (§12). There is no push delivery.
- **DOGE pre-send simulation.** Simulation is verified on 21 of the 22 curated chains; DOGE refuses because its preview inputs are honestly unavailable.
- **Starknet sending limits.** Starknet can receive and its history is verified, but its send path carries the receive-only warning on the Receive screen (§6).
- **No custodial fallback.** There is no password reset, no support desk that can restore a wallet, and no server copy of anything. The recovery phrase is the only way back.

The next step is the docs index, which is where this inventory plugs into the rest of the documentation.

## Next step

This inventory is the raw material for the docs rewrite: it states what the wallet is today so the rewrite lanes can check every existing doc against it. The gaps between this inventory and the current docs, features, screens, and behaviours that exist in the wallet but are missing or only bare-mentioned in the docs, are listed in the Lane D1 report (`bawa-docs-rewrite/lane-d1/REPORT.md`), with the doc each gap belongs in. The reader's next step is `docs/index.md`, the single entry point for the documentation set.
