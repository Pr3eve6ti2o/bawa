# Wallet UI templates

Screenshots for these templates live on the `templates` branch
(71 PNGs, reference-only third-party captures); image links below
point there so `main` stays lean. See the templates README on
that branch for the contents and verdict.

A reference an AI builder can build wallet UI from. It extends the eight
screen templates in `~/workspace/bawa-wallet-ui-templates/web-templates.md`
(1,238 lines, referred to below as the **web templates file**) with nineteen new
templates, a catalogue of twenty verified GitHub repositories, the shared
design tokens the Dec 4 deep research observed, and the ranked patterns
17–26 from that research mapped onto the templates they feed.

**What you will learn from this page.** Which screen or pattern to build,
which verified repository it comes from, which components it uses, how it
is laid out, how it behaves, what to copy unchanged, and what to adapt to
Bawa. **Prerequisites.** You can read TypeScript and React, and you have
the Bawa repository checked out. You do not need a design background: every
template names its sources, so you can open the source repository and copy
its structure. **Scope.** Web wallet UI first; mobile and desktop
references are included only where they teach a web pattern. This page
documents repositories only — it does not install anything, and it does not
change Bawa code. The integration lane links this page into the existing
docs; this page itself edits nothing else.

## Contents

- [Terminology](#terminology)
- [1. How to use this reference](#1-how-to-use-this-reference)
- [2. The eight existing screens](#2-the-eight-existing-screens)
- [3. New templates](#3-new-templates)
- [T9. Staking / Earn](#t9-staking--earn)
- [T10. NFTs](#t10-nfts)
- [T11. Buy / Sell (on-ramp and off-ramp)](#t11-buy--sell-on-ramp-and-off-ramp)
- [T12. Networks and wallets management](#t12-networks-and-wallets-management)
- [T13. Address book](#t13-address-book)
- [T14. Price alerts](#t14-price-alerts)
- [T15. Lock / Unlock](#t15-lock--unlock)
- [T16. Connect wallet and dApp signing](#t16-connect-wallet-and-dapp-signing)
- [T17. Account panel (Wallet Island)](#t17-account-panel-wallet-island)
- [T18. Multisig / shared wallet](#t18-multisig--shared-wallet)
- [T19. Guided tour and practice mode](#t19-guided-tour-and-practice-mode)
- [T20. Fee abstraction and token approvals](#t20-fee-abstraction-and-token-approvals)
- [T21. Human-readable addresses and identity](#t21-human-readable-addresses-and-identity)
- [T22. Intent-based onboarding and first use](#t22-intent-based-onboarding-and-first-use)
- [T23. Home, Browse and Discover, and token detail](#t23-home-browse-and-discover-and-token-detail)
- [T24. Dark mode and theme switching](#t24-dark-mode-and-theme-switching)
- [T25. Help, support and in-app guidance](#t25-help-support-and-in-app-guidance)
- [T26. Human-readable activity](#t26-human-readable-activity)
- [T27. Recovery, backup and passkeys](#t27-recovery-backup-and-passkeys)
- [4. Repo catalogue](#4-repo-catalogue)
- [5. Shared design tokens and rules](#5-shared-design-tokens-and-rules)
- [6. Ranked patterns 17–26, mapped to templates](#6-ranked-patterns-1726-mapped-to-templates)
- [7. Licence and reuse warnings](#7-licence-and-reuse-warnings)
- [8. What to do next](#8-what-to-do-next)

## Terminology

- **Template.** A named screen or pattern in this page (T1–T27), with
 sources, components, layout, interaction notes, copy/adapt guidance,
 and failure modes. Every template uses the same skeleton, so you can
 compare any two templates section by section.
- **Component library.** A package of reusable UI pieces (buttons,
 modals, cards) you install and import, rather than a whole wallet.
- **Design system.** A component library plus its design tokens
 (colours, type scale, spacing) and usage rules.
- **Reference implementation.** A complete working wallet whose source
 you read and learn from; you copy its patterns, not its code, unless
 its licence allows reuse.
- **dApp.** A decentralised application — a website that asks a wallet
 to connect and to sign actions.
- **On-ramp / off-ramp.** Buying crypto with fiat money (on-ramp) and
 selling crypto back to fiat money (off-ramp).
- **Spend cap.** The maximum amount a dApp is allowed to move on your
 behalf in one approval. A cap set to exactly this action's amount is
 safe; an unlimited cap is not.
- **Multisig.** A wallet that needs signatures from several owners
 (M-of-N) before an action executes.
- **Copy vs adapt.** "Copy" means reuse the pattern as observed.
 "Adapt" means change it for Bawa's stack, chains, or house style.
- **Verified.** The repository page was opened and read on 2026-12-06;
 its link worked, its README was read, and its licence, stars, and
 stack were recorded. Only verified repositories appear in §4.

The next section explains how to use this reference without duplicating
the eight screens that already exist.

## 1. How to use this reference

1. Find the screen you are building in §2 (already templated) or §3
 (new templates). Read its skeleton top to bottom.
2. Open the source repositories it names. Read their components, not
 just their READMEs: the component folders named in each template are
 the working evidence.
3. Follow "What to copy" for structure and interaction, and "What to
 adapt" for Bawa's chains, tokens, and styling. Do not copy a
 repository's branding, copy, or licence-incompatible code.
4. Check §7 before reusing any code: five of the twenty repositories
 carry licences that restrict reuse, and one is archived and
 deprecated.
5. Apply §5 (design tokens) to every template you build, so screens
 built from different sources still look like one wallet.

**Numbered examples.** Code in this page is numbered Example 1–5 and
referred to by number elsewhere. Each example is complete and runnable
as shown, copied from the source repository's README.

**Example 1 — Scaffold a RainbowKit app.**

```bash
npm init @rainbow-me/rainbowkit@latest
```

**Example 2 — Scaffold a wagmi app.**

```bash
npm create wagmi@latest
```

**Example 3 — Install the LI.FI swap widget.**

```bash
npm install @lifi/widget @lifi/wallet-management
```

**Example 4 — Add a shadcn/ui component to your project.**

```bash
npx shadcn@latest add button dialog sheet tabs
```

**Example 5 — Scaffold a Scaffold-ETH 2 app.**

```bash
npx create-eth@latest
```

The next section summarises the eight screens the web templates file
already covers, so this page extends them instead of repeating them.

## 2. The eight existing screens

The web templates file covers eight screens (T1–T8) in full, each
verified against Bawa main. This page does not repeat them. It lists
them here so a builder knows what already exists and where each new
template in §3 connects.

| Template | Screen | What it already covers | New template it connects to |
| --- | --- | --- | --- |
| T1 | Home / Portfolio | Fiat total first, one row per token across networks, 24h change as quiet text, quick-actions row, hide-assets toggle, empty $0 wallet with guided first action | T9 (Earn tab), T10 (NFTs tab), T14 (alerts) |
| T2 | Token detail | Chart first, pinned tabs Holdings / History / About, fixed bottom action bar (Send, Receive, Swap, Buy, Sell), P&L and average cost | T11 (Buy / Sell actions), T17 (account panel) |
| T3 | Send | Four failure modes, address chip, blocking network-mismatch error, fee before confirm, hold-to-confirm ~600ms, full recipient address on confirm | T13 (address book), T16 (signing) |
| T4 | Receive / QR | QR centred, address in monospace with copy, network label prominent, multi-path receive, QR-card colours (owner-flagged) | T12 (network label), T17 (QR in account panel) |
| T5 | Swap | Two stacked amount cards with flip arrow, searchable token selector bottom sheet, quotes before confirm, route line for cross-chain | T11 (buy as swap variant), T16 (approvals) |
| T6 | Activity | Four states (pending, confirmed, failed, replaced), human-readable rows, gas history view, CSV export | T17 (activity tab), T18 (pending multisig actions) |
| T7 | Settings | Security checklist leads, privacy as explained toggles, token approvals surfaced, auto-lock timer | T15 (lock), T14 (alert settings) |
| T8 | Onboarding | Write-down → verify-by-tapping-words → stored-safely, recovery named consistently, passkey-first with seed as fallback, guided first action | T15 (unlock after onboarding) |

**What changed since the web templates file.** The Dec 4 deep research
added ten ranked patterns (17–26, see §6) and this lane verified twenty
repositories (§4). The gaps the web templates file named — Staking/Earn
and NFTs had the thinnest coverage — are now templates T9 and T10. The
next section gives the ten new templates, each in the same skeleton.

### Screenshots: the eight existing screens (T1-T8)

The eight screens above live in full in the web templates file; the shots below
illustrate them here. Numbering follows this doc, not the curation lanes: the
lanes called Send T2 and Token detail T5, this doc calls Token detail T2 and
Send T3. The gallery note at the end of section 3 records the full translation.

#### T1. Home / Portfolio

![DeBank portfolio desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/debank-portfolio-desktop.png)

*DeBank profile with live total, per-chain breakdown and token table. Source: DeBank profile page, desktop capture.*

![MetaMask Portfolio desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-portfolio-desktop.png)

*MetaMask Portfolio dashboard with all-accounts total and human-readable account names. Source: MetaMask Portfolio, desktop capture.*

![Trezor dashboard concept desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trezor-dashboard-concept-desktop.png)

*Dribbble concept of a Trezor dashboard with Send and Receive buttons, donut portfolio and transactions chart. Source: Dribbble concept, not a live product shot.*

![Exodus portfolio dark desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/exodus-portfolio-dark-desktop.png)

*Exodus dark portfolio donut with top action icons in a marketing hero. Source: Exodus desktop site, desktop capture.*

![DeBank whale tracking desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/debank-whale-tracking-desktop.png)

*DeBank home with address search and whale portfolio cards. Source: DeBank home, desktop capture.*

![Rabby store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rabby-store-strip-1920.png)

*Rabby Play listing strip with combined balances, Send Swap Bridge Receive grid, Aave lending and a Gas Account frame. Source: Rabby Google Play listing.*

![Trust Wallet store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-store-strip-1920.png)

*Trust Wallet Play listing strip with home total, cross-chain swap, Buy, staking and an address-poisoning warning frame. Source: Trust Wallet Google Play listing.*

![Trust Wallet home](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-home-1920.png)

*Trust Wallet home phone frame with total, one-tap Send Receive Swap Buy row and token list. Source: Trust Wallet homepage.*

![MetaMask store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-store-strip-1920.png)

*MetaMask Play listing strip with home total, perps, Earn and trade-with-friends frames. Source: MetaMask Google Play listing.*

![Coinbase Wallet store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/coinbase-store-strip-1920.png)

*Coinbase Wallet Play listing strip with multi-chain home, limit orders, earning and swap keypad frames. Source: Coinbase Wallet Google Play listing.*

![Rainbow store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rainbow-store-strip-1920.png)

*Rainbow Play listing strip with home total, action grid, NFT display and a dApp connect frame. Source: Rainbow Google Play listing.*

![Uniswap Wallet store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/uniswap-store-strip-1920.png)

*Uniswap Wallet Play listing strip with swap-first hero, home total and Buy frame. Source: Uniswap Wallet Google Play listing.*

![1inch store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/1inch-store-strip-1920.png)

*1inch Play listing strip with home total, cross-chain swap, DeFi positions and a scam-protection frame. Source: 1inch Google Play listing.*

![Exodus store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/exodus-store-strip-1920.png)

*Exodus Play listing strip with portfolio donut, BTC chart, tokenised stocks and a Send keypad. Source: Exodus Google Play listing.*

![OKX store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/okx-store-strip-1920.png)

*OKX Play listing strip with allocation-donut portfolio, Buy and Sell and Get Rewarded frames. Source: OKX Google Play listing.*

![Bitget store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/bitget-store-strip-1920.png)

*Bitget Play listing strip with light-theme home, everyday finance, Earn and send-by-stablecoin frames. Source: Bitget Google Play listing.*

![Ledger Live store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/ledger-store-strip-1920.png)

*Ledger Live Play listing strip with Buy, Swap, Earn and a price-alerts mention. Source: Ledger Live Google Play listing.*

![Keplr store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/keplr-store-strip-1920.png)

*Keplr Play listing strip with biometric-access card, stake-and-claim rewards and a governance-vote frame. Source: Keplr Google Play listing.*

![Phantom dark home](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/phantom-home-dark.png)

*Phantom dark home with large fiat total, delta pill, Cash row, token rows and Perps cards. Source: Mobbin wallet-balance gallery.*

![Wallet balance grid](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/mobbin-wallet-balance-grid.png)

*Six real balance screens in one grid, showing balance hierarchy and action grids. Source: Mobbin wallet-balance gallery.*

![Buy USDC by bank transfer](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/pixlpin-buy-usdc-bank-transfer.png)

*Buy USDC by bank transfer with estimated amount, best rate and account details. Source: Pixlpin buy-USDC flow.*

![NFT wallet grid](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/dribbble-nft-wallet-grid.png)

*Eight NFT wallet shots with an NFT tab, collectible detail cards and wallet home tabs. Source: Dribbble search grid.*

![Crypto wallet app grid](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/dribbble-crypto-wallet-app-grid.png)

*Eight wallet shots in one grid: send confirm, address book, onboarding, QR receive and token list. Source: Dribbble search grid.*

![Rainbow empty home](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rainbow-home-empty.png)

*Rainbow 0.00 home with Buy, Swap, Send and Copy actions. Source: Uiland restoring-a-wallet flow; a video thumbnail of the home screen, not a restore step.*

![Phantom home portfolio](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/phantom-home-portfolio.png)

*Dark Phantom home with fiat total, delta pill, Receive Send Swap Buy row and token rows. Source: Mobbin Phantom iOS screen.*

![Trust Wallet home portfolio](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-home-portfolio.png)

*Light Trust Wallet home with fiat total, Send Swap Fund Sell actions and Crypto and NFTs tabs. Source: Mobbin Trust Wallet iOS screen.*

![Coinbase home portfolio](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/coinbase-home-portfolio.png)

*Coinbase home with balance sparkline, Buy Sell Send Receive Convert row and Earn banner. Source: Mobbin Coinbase iOS screen.*

![Swap portfolio NFTs concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/robertlicau-swap-portfolio-nfts.png)

*Three-phone concept with Swap Tokens, portfolio chart and NFTs grid. Source: concept design, not a live product shot.*

![Send and receive hero](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/floow-send-receive-hero.png)

*Blog hero with three phones: token-list home, send form and a large centred QR receive screen. Source: Floow wallet design blog hero.*

![Send home](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/mahadi-send-home.png)

*Three screens: home with Buy Receive Send Swap and Quick transfer contacts, plus two Send screens. Source: Dribbble wallet design.*

![MetaMask home send swap password concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-home-send-swap-password.png)

*Five phone screens in one hero: home, Send-to, create-password, Swap and Amount-to-Buy. Source: Behance MetaMask redesign concept, not a live wallet screenshot.*

![MetaMask home onboarding concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-home-onboarding.png)

*Home screen with balance, truncated address, action row and Tokens and NFTs tabs, plus a welcome illustration phone. Source: Behance MetaMask redesign concept, not a live wallet screenshot.*

![Portfolio PoS tokens concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/cryptowallet-portfolio-pos-tokens.png)

*Wallets view with total balance, per-chain cards and a Top PoS Tokens list. Source: crypto wallet case study concept, not a live wallet screenshot.*

![Uniswap home swap token search concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/uniswap-home-swap-token-search.png)

*Three phones: home with token rows, Swap with keypad and Review, and token search list. Source: Uniswap mobile wallet dev concept, not a live wallet screenshot.*

#### T2. Token detail

![DeBank portfolio desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/debank-portfolio-desktop.png)

*DeBank profile with live total, per-chain breakdown and token table. Source: DeBank profile page, desktop capture.*

![Zerion markets desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/zerion-markets-desktop.png)

*Zerion Trending view with network pills and a full asset table. Source: Zerion web app, desktop capture.*

![Coinbase Wallet store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/coinbase-store-strip-1920.png)

*Coinbase Wallet Play listing strip with multi-chain home, limit orders, earning and swap keypad frames. Source: Coinbase Wallet Google Play listing.*

![Phantom store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/phantom-store-strip-1920.png)

*Phantom Play listing strip with Discover and trending tokens, Buy keypad, positions chart and token-chat frames. Source: Phantom Google Play listing.*

![Exodus store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/exodus-store-strip-1920.png)

*Exodus Play listing strip with portfolio donut, BTC chart, tokenised stocks and a Send keypad. Source: Exodus Google Play listing.*

![OKX store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/okx-store-strip-1920.png)

*OKX Play listing strip with allocation-donut portfolio, Buy and Sell and Get Rewarded frames. Source: OKX Google Play listing.*

![Rainbow token detail ETH](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rainbow-token-detail-eth.png)

*Rainbow Ethereum detail with price, change, chart, market stats and Buy call to action. Source: Uiland viewing-token-details flow; small phone frame.*

![Trust token detail annotated](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-token-detail-annotated.png)

*Annotated Trust coin-detail teardown with warning banner, chart, pinned tabs and fixed action bar. Source: UXSnaps teardown. Pattern 6. (Pattern 6).*

![Trust token price convert](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-token-price-convert.png)

*Trust Wallet web token page with price, change, chart ranges, Convert panel and Buy call to action. Source: Trust Wallet web token page.*

![Uniswap home swap token search concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/uniswap-home-swap-token-search.png)

*Three phones: home with token rows, Swap with keypad and Review, and token search list. Source: Uniswap mobile wallet dev concept, not a live wallet screenshot.*

#### T3. Send

![Trezor dashboard concept desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trezor-dashboard-concept-desktop.png)

*Dribbble concept of a Trezor dashboard with Send and Receive buttons, donut portfolio and transactions chart. Source: Dribbble concept, not a live product shot.*

![Rabby store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rabby-store-strip-1920.png)

*Rabby Play listing strip with combined balances, Send Swap Bridge Receive grid, Aave lending and a Gas Account frame. Source: Rabby Google Play listing.*

![Trust Wallet home](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-home-1920.png)

*Trust Wallet home phone frame with total, one-tap Send Receive Swap Buy row and token list. Source: Trust Wallet homepage.*

![1inch store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/1inch-store-strip-1920.png)

*1inch Play listing strip with home total, cross-chain swap, DeFi positions and a scam-protection frame. Source: 1inch Google Play listing.*

![Exodus store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/exodus-store-strip-1920.png)

*Exodus Play listing strip with portfolio donut, BTC chart, tokenised stocks and a Send keypad. Source: Exodus Google Play listing.*

![Bitget store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/bitget-store-strip-1920.png)

*Bitget Play listing strip with light-theme home, everyday finance, Earn and send-by-stablecoin frames. Source: Bitget Google Play listing.*

![Send asset with allowance](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/pixlpin-send-asset-allowance.png)

*Send-asset flow with ETH amount, current allowance with Increase limit, fee and named recipient. Source: Pixlpin send-asset flow.*

![Crypto wallet app grid](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/dribbble-crypto-wallet-app-grid.png)

*Eight wallet shots in one grid: send confirm, address book, onboarding, QR receive and token list. Source: Dribbble search grid.*

![Rabby send simulation](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rabby-send-simulation.png)

*Tenderly docs page for the Rabby transaction-preview integration. Source: Tenderly docs; the simulation UI sits below the fold, only a video thumbnail shows in this capture. Pattern 17. (Pattern 17).*

![MetaMask send error state](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-send-error-state.png)

*MetaMask Send Tokens screen with an insufficient-funds error. Source: GitHub issue embedding the old MetaMask send screen. Pattern 26. (Pattern 26).*

![Send and receive hero](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/floow-send-receive-hero.png)

*Blog hero with three phones: token-list home, send form and a large centred QR receive screen. Source: Floow wallet design blog hero.*

![Send home](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/mahadi-send-home.png)

*Three screens: home with Buy Receive Send Swap and Quick transfer contacts, plus two Send screens. Source: Dribbble wallet design.*

![MetaMask home send swap password concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-home-send-swap-password.png)

*Five phone screens in one hero: home, Send-to, create-password, Swap and Amount-to-Buy. Source: Behance MetaMask redesign concept, not a live wallet screenshot.*

#### T4. Receive / QR

![Trezor dashboard concept desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trezor-dashboard-concept-desktop.png)

*Dribbble concept of a Trezor dashboard with Send and Receive buttons, donut portfolio and transactions chart. Source: Dribbble concept, not a live product shot.*

![Coinbase Bitcoin receive QR](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/coinbase-receive-bitcoin-qr.png)

*Coinbase Bitcoin receive with large QR, Segwit and Legacy tabs and copy and share controls. Source: Mobbin receive gallery.*

![Crypto wallet app grid](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/dribbble-crypto-wallet-app-grid.png)

*Eight wallet shots in one grid: send confirm, address book, onboarding, QR receive and token list. Source: Dribbble search grid.*

![Send and receive hero](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/floow-send-receive-hero.png)

*Blog hero with three phones: token-list home, send form and a large centred QR receive screen. Source: Floow wallet design blog hero.*

#### T5. Swap

![Uniswap swap desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/uniswap-swap-desktop.png)

*Uniswap swap card with stacked Sell and Buy cards and flip arrow. Source: Uniswap web app, desktop capture.*

![Rabby store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rabby-store-strip-1920.png)

*Rabby Play listing strip with combined balances, Send Swap Bridge Receive grid, Aave lending and a Gas Account frame. Source: Rabby Google Play listing.*

![Trust Wallet store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-store-strip-1920.png)

*Trust Wallet Play listing strip with home total, cross-chain swap, Buy, staking and an address-poisoning warning frame. Source: Trust Wallet Google Play listing.*

![Trust Wallet home](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-home-1920.png)

*Trust Wallet home phone frame with total, one-tap Send Receive Swap Buy row and token list. Source: Trust Wallet homepage.*

![MetaMask store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-store-strip-1920.png)

*MetaMask Play listing strip with home total, perps, Earn and trade-with-friends frames. Source: MetaMask Google Play listing.*

![Coinbase Wallet store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/coinbase-store-strip-1920.png)

*Coinbase Wallet Play listing strip with multi-chain home, limit orders, earning and swap keypad frames. Source: Coinbase Wallet Google Play listing.*

![Rainbow store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rainbow-store-strip-1920.png)

*Rainbow Play listing strip with home total, action grid, NFT display and a dApp connect frame. Source: Rainbow Google Play listing.*

![Uniswap Wallet store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/uniswap-store-strip-1920.png)

*Uniswap Wallet Play listing strip with swap-first hero, home total and Buy frame. Source: Uniswap Wallet Google Play listing.*

![1inch store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/1inch-store-strip-1920.png)

*1inch Play listing strip with home total, cross-chain swap, DeFi positions and a scam-protection frame. Source: 1inch Google Play listing.*

![Ledger Live store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/ledger-store-strip-1920.png)

*Ledger Live Play listing strip with Buy, Swap, Earn and a price-alerts mention. Source: Ledger Live Google Play listing.*

![Swap coin grid](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/dribbble-swap-coin-grid.png)

*Eight swap shots with two-card amount layouts, token selectors and slippage lines. Source: Dribbble search grid; one tile partly covered by a cookie banner.*

![Swap portfolio NFTs concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/robertlicau-swap-portfolio-nfts.png)

*Three-phone concept with Swap Tokens, portfolio chart and NFTs grid. Source: concept design, not a live product shot.*

![Swap component dark](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/dribbble-swap-component-dark.png)

*Dark swap card with Swap and Cross-chain swap tabs, You Sell and You Buy cards and rate line. Source: Dribbble swap component design.*

![Swap interface light mode](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/swap-interface-light-mode.png)

*Clean light-mode swap card with From and To amounts, balances, MAX and gas fee row. Source: Dribbble swap interface design.*

![Uniswap swap screen annotated](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/uniswap-swap-screen-annotated.png)

*Uniswap help page with the real swap screen annotated field by field. Source: Uniswap help page.*

![MetaMask home send swap password concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-home-send-swap-password.png)

*Five phone screens in one hero: home, Send-to, create-password, Swap and Amount-to-Buy. Source: Behance MetaMask redesign concept, not a live wallet screenshot.*

![Uniswap home swap token search concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/uniswap-home-swap-token-search.png)

*Three phones: home with token rows, Swap with keypad and Review, and token search list. Source: Uniswap mobile wallet dev concept, not a live wallet screenshot.*

#### T6. Activity

![DeBank portfolio desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/debank-portfolio-desktop.png)

*DeBank profile with live total, per-chain breakdown and token table. Source: DeBank profile page, desktop capture.*

![Solflare entry desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/solflare-onboarding-desktop.png)

*Solflare entry screen with Get started and Import existing wallet beside a transactions list. Source: Solflare landing view, desktop capture.*

![Trezor dashboard concept desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trezor-dashboard-concept-desktop.png)

*Dribbble concept of a Trezor dashboard with Send and Receive buttons, donut portfolio and transactions chart. Source: Dribbble concept, not a live product shot.*

![Wallet balance grid](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/mobbin-wallet-balance-grid.png)

*Six real balance screens in one grid, showing balance hierarchy and action grids. Source: Mobbin wallet-balance gallery.*

![Coinbase transactions empty](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/coinbase-transactions-empty.png)

*Coinbase Transactions empty state with bottom nav. Source: Uiland transaction-history flow; small phone frame.*

![Transaction history](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/transaction-history.png)

*Clean Transaction History with search, filter and export icons and date-grouped rows. Source: Dribbble transaction history design. Pattern 19. (Pattern 19).*

#### T7. Settings

![Rainbow settings and theme](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rainbow-settings-theme.png)

*Uiland Rainbow flows index; the fourth phone is a real Rainbow Settings screen. Source: Uiland Rainbow swap flow page.*

#### T8. Onboarding

![Solflare entry desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/solflare-onboarding-desktop.png)

*Solflare entry screen with Get started and Import existing wallet beside a transactions list. Source: Solflare landing view, desktop capture.*

![Solflare welcome and recovery desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/solflare-welcome-recovery-desktop.png)

*Solflare docs page with the real welcome screen and wallet connection choices. Source: Solflare docs, desktop capture.*

![Trust Wallet create or import](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-create-or-import.png)

*Trust Wallet entry choice between creating a new wallet and importing one. Source: Mobbin wallet-options gallery.*

![Coinbase Wallet welcome](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/coinbase-welcome-get-started.png)

*Coinbase Wallet welcome screen with Create new wallet call to action. Source: Mobbin wallet-balance gallery; filed as a balance screen, the content is the welcome screen.*

![Family wallet creation](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/family-wallet-creation.png)

*Family wallet creation with Create a New Wallet and Add an Existing Wallet. Source: Mobbin wallet-creation gallery.*

![Seed phrase onboarding](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/seed-phrase-onboarding-kairos.png)

*Kairos seed-phrase onboarding with splash and Secure Seed Phrase screen. Source: Dribbble onboarding flow design.*

![OKX create wallet backup](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/okx-create-wallet-backup.png)

*OKX create-wallet screen with empty wallet, backup prompt and Google Drive versus manual backup. Source: Pageflows OKX capture.*

![MetaMask home send swap password concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-home-send-swap-password.png)

*Five phone screens in one hero: home, Send-to, create-password, Swap and Amount-to-Buy. Source: Behance MetaMask redesign concept, not a live wallet screenshot.*

![MetaMask home onboarding concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-home-onboarding.png)

*Home screen with balance, truncated address, action row and Tokens and NFTs tabs, plus a welcome illustration phone. Source: Behance MetaMask redesign concept, not a live wallet screenshot.*

![Register login verify concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/wallet-register-login-verify.png)

*Full register flow: Welcome Back login, Create Account with password rules and 6-digit verification. Source: Behance crypto wallet case study concept, not a live wallet screenshot.*

![MetaMask onboarding create or import concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-onboarding-create-import.png)

*First-use choice between creating a new wallet and importing one. Source: MetaMask redesign concept, not a live wallet screenshot.*

## 3. New templates

Every template below uses the same skeleton: what it is; source repos;
components; layout; interaction notes; what to copy; what to adapt;
failure modes. Read the skeleton the same way for each template.

### T9. Staking / Earn

**What it is.** A screen where the user puts tokens to work and earns
rewards, with the expected reward shown before any commitment. Earn is
a first-class tab, not a settings item. This template fills the
thinnest gap the web templates file named: staking had only 12 screens
in the deep research, and no template.

**Source repos.**

- Trust Wallet staking pages (via the deep research, §1.8): the
 earning estimator leads, risks sit beside rewards.
- Ledger Live, <https://github.com/LedgerHQ/ledger-live>, the Earn
 section frames staking as "Earn" with a named provider (for example
 Figment validator for NEAR), competitive-rewards copy, trusted
 provider badges, and ownership copy.
- Unstoppable Wallet Android —
 <https://github.com/horizontalsystems/unstoppable-wallet-android> —
 on-chain swaps and analytics sit beside holdings; its per-chain
 `walletkit-chain-*` modules show how to keep staking logic per
 chain.
- Cake Wallet, <https://github.com/cake-tech/cake_wallet>, built-in
 exchange and send templates for recurring payments; its
 per-chain `cw_*` Dart packages show the same per-chain split in a
 Flutter codebase.

**Components.**

- Earning estimator (hero element): amount input → estimated rewards,
 shown before any "how to stake" steps.
- Supported-tokens list with per-token reward rate.
- Step-by-step staking flow (what is staking → supported tokens →
 steps → risks and rewards → monitoring rewards).
- Rewards monitoring view (earned so far, next payout).
- Provider choice card with trusted-provider badge.

**Layout.** Estimator at the top, full width, as the hero element.
Supported tokens below it as rows (icon, name, reward rate, minimum).
Risks and rewards on the same page, side by side or stacked, never
rewards alone. Earn is a top-level tab on mobile and a top-level
section on desktop, reachable from T1 without going through Settings.

**Interaction notes.**

- The estimator updates live as the user types an amount; it never
 requires a wallet connection to try.
- Provider choice is explicit: the user picks a validator or provider
 before confirming, and the provider name stays visible on the
 monitoring view.
- Unstaking shows the waiting period before the user confirms, not
 after.

**What to copy.** Estimator-first ordering; risks beside rewards;
Earn as a first-class tab; provider named on every screen that shows
rewards.

**What to adapt.** Reward rates and lock-up periods are per chain and
per provider — Bawa must fetch them live, never hard-code them. The
Ledger "trusted provider" badge is Ledger's branding; Bawa needs its
own provider vetting note.

**Failure modes.**

- Estimator shown without the risks beside it: the user commits
 without seeing lock-up or slashing risk.
- Reward rate shown as a fixed number when it varies: show it as an
 estimate with "up to" or a range, and state the source.
- Earn buried in Settings: users never find it; the deep research
 found it as a tab on Trust, Solflare, and Phantom for this reason.

#### Screenshots

![DeFi markets dark desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/defi-markets-dark-desktop.png)

*Dribbble DeFi dashboard concept with dark Markets view and an asset table with supply and borrow APY. Source: Dribbble concept, not a live product shot.*

![Rabby store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rabby-store-strip-1920.png)

*Rabby Play listing strip with combined balances, Send Swap Bridge Receive grid, Aave lending and a Gas Account frame. Source: Rabby Google Play listing.*

![Trust Wallet store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-store-strip-1920.png)

*Trust Wallet Play listing strip with home total, cross-chain swap, Buy, staking and an address-poisoning warning frame. Source: Trust Wallet Google Play listing.*

![MetaMask store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-store-strip-1920.png)

*MetaMask Play listing strip with home total, perps, Earn and trade-with-friends frames. Source: MetaMask Google Play listing.*

![Coinbase Wallet store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/coinbase-store-strip-1920.png)

*Coinbase Wallet Play listing strip with multi-chain home, limit orders, earning and swap keypad frames. Source: Coinbase Wallet Google Play listing.*

![1inch store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/1inch-store-strip-1920.png)

*1inch Play listing strip with home total, cross-chain swap, DeFi positions and a scam-protection frame. Source: 1inch Google Play listing.*

![OKX store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/okx-store-strip-1920.png)

*OKX Play listing strip with allocation-donut portfolio, Buy and Sell and Get Rewarded frames. Source: OKX Google Play listing.*

![Bitget store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/bitget-store-strip-1920.png)

*Bitget Play listing strip with light-theme home, everyday finance, Earn and send-by-stablecoin frames. Source: Bitget Google Play listing.*

![Ledger Live store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/ledger-store-strip-1920.png)

*Ledger Live Play listing strip with Buy, Swap, Earn and a price-alerts mention. Source: Ledger Live Google Play listing.*

![Keplr store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/keplr-store-strip-1920.png)

*Keplr Play listing strip with biometric-access card, stake-and-claim rewards and a governance-vote frame. Source: Keplr Google Play listing.*

![Staking grid](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/dribbble-staking-grid.png)

*Seven staking dashboards with APY, Stake Now and a Jito stake screen. Source: Dribbble search grid; one tile partly covered by a cookie banner.*

![Rainbow stake](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rainbow-stake.png)

*Rainbow Stake with staked total, Buy, lifetime earnings and fee cashback. Source: Uiland stake flow; small phone frame.*

![Coinbase home portfolio](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/coinbase-home-portfolio.png)

*Coinbase home with balance sparkline, Buy Sell Send Receive Convert row and Earn banner. Source: Mobbin Coinbase iOS screen.*

![Trust staking and earn](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-staking-earn.png)

*Four Trust Wallet phones: home, Earn hub with APRs, providers list and Stake ETH with estimates. Source: Trust Wallet staking page. Pattern 20. (Pattern 20).*

![Portfolio PoS tokens concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/cryptowallet-portfolio-pos-tokens.png)

*Wallets view with total balance, per-chain cards and a Top PoS Tokens list. Source: crypto wallet case study concept, not a live wallet screenshot.*

### T10. NFTs

**What it is.** A screen for viewing, hiding, and managing the NFTs a
wallet holds, across chains, with spam filtering. This template fills
the second thinnest gap the web templates file named: NFTs had only 8
screens in the deep research, the thinnest real coverage of any screen.

**Source repos.**

- OnchainKit, <https://github.com/coinbase/onchainkit>, reference
 only, archived and deprecated (see §7): its `NFTCard` component and
 NFT section show the card anatomy (image, name, collection, chain).
- Unstoppable Wallet Android —
 <https://github.com/horizontalsystems/unstoppable-wallet-android> —
 non-custodial NFT storage with institutional-grade analytics for NFT
 markets.
- MetaMask extension — <https://github.com/MetaMask/metamask-extension>
 — reference only for structure (custom licence, see §7): the NFT tab
 supports manual import by contract address and token ID, displays
 ERC-721/1155, and filters spam.
- Phantom NFT management (via the deep research, §1.9): multi-chain
 collections, hide/show visibility controls, organising across
 chains, integrated marketplaces, custody and security notes.

**Components.**

- NFT grid (image, name, collection, chain badge).
- Hide/show visibility control per NFT and per collection.
- Collection grouping across chains.
- Manual import form (contract address + token ID).
- Spam filter toggle with a "hidden" section the user can review.

**Layout.** Grid of cards, two columns on phones, more on desktop.
A "Hidden" section at the bottom, collapsed by default. Collection
headers group items; chain badges sit on each card so a user never
mistakes which chain an NFT lives on.

**Interaction notes.**

- Hide/show is a first-class action on each card, not a settings
 option: spam airdrops arrive constantly, and hiding them is the
 daily action.
- Tapping a card opens a detail view with the full image, traits,
 collection, chain, and a link to the marketplace listing.
- Manual import validates the contract address format before
 accepting it, and shows an error state if the token ID does not
 exist.

**What to copy.** Hide/show controls on the card; spam filter with a
reviewable hidden section; manual import by contract address and
token ID; chain badge on every card.

**What to adapt.** Bawa's NFT sources are per chain; the grid must
handle slow image loads with a skeleton per card, and broken images
with a placeholder, never a blank hole. Marketplace links must open
the marketplace for the NFT's own chain.

**Failure modes.**

- No hide/show: spam airdrops fill the grid and the user cannot
 remove them.
- No chain badge: the user tries to send or sell an NFT on the wrong
 chain.
- Images loaded without placeholders: the grid jumps as images
 arrive, and broken images leave empty cards.

#### Screenshots

![Rainbow store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rainbow-store-strip-1920.png)

*Rainbow Play listing strip with home total, action grid, NFT display and a dApp connect frame. Source: Rainbow Google Play listing.*

![NFT wallet grid](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/dribbble-nft-wallet-grid.png)

*Eight NFT wallet shots with an NFT tab, collectible detail cards and wallet home tabs. Source: Dribbble search grid.*

![Phantom Browse and Discover](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/phantom-browse-discover.png)

*Phantom Explore with Apps, Tokens, Collections and Quests tabs and a trending DeFi list. Source: Uiland browse-discover flow.*

![Trust Wallet home portfolio](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-home-portfolio.png)

*Light Trust Wallet home with fiat total, Send Swap Fund Sell actions and Crypto and NFTs tabs. Source: Mobbin Trust Wallet iOS screen.*

![Swap portfolio NFTs concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/robertlicau-swap-portfolio-nfts.png)

*Three-phone concept with Swap Tokens, portfolio chart and NFTs grid. Source: concept design, not a live product shot.*

![MetaMask home onboarding concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-home-onboarding.png)

*Home screen with balance, truncated address, action row and Tokens and NFTs tabs, plus a welcome illustration phone. Source: Behance MetaMask redesign concept, not a live wallet screenshot.*

### T11. Buy / Sell (on-ramp and off-ramp)

**What it is.** A screen for buying crypto with fiat money and selling
crypto back to fiat money, inside the wallet. It reuses the swap
anatomy (T5) with a fiat leg, and it is the highlighted action on the
home screen: the deep research found Buy placed near thumb reach on
Coinbase Wallet's home screen.

**Source repos.**

- Reown AppKit, <https://github.com/reown-com/appkit>, on-ramp is a
 named feature, alongside swaps and smart accounts; its SDKs cover
 React, Next, Vue, Svelte, React Native, Flutter, Android, and iOS.
 Licence warning: Community Licence with commercial thresholds
 (see §7).
- LI.FI Widget, <https://github.com/lifinance/widget>, the widget
 covers swaps and bridging; its `compact` / `wide` / `drawer`
 variants show how to fit a buy flow into a small panel, and its
 wallet-management UI shows the connected-account state a buy flow
 needs.
- Cake Wallet, <https://github.com/cake-tech/cake_wallet>, buy with
 credit/debit/bank and sell by bank transfer are built in; the
 receive screen can create donation links and invoices, a pattern
 for labelled payment requests.
- Uniswap interface, <https://github.com/uniswap/interface>, the
 swap anatomy (two stacked amount cards, flip arrow, token selector
 button with logo, symbol, and chevron) is the layout to reuse for
 the crypto leg of a buy or sell.

**Components.**

- Fiat amount input with currency selector.
- Crypto amount output with token selector (searchable bottom sheet,
 per-token balances — see pattern 21 in §6).
- Payment-method selector (card, bank).
- Provider quote card with fee, rate, and arrival time.
- Buy / Sell toggle that swaps the direction without resetting the
 amount.

**Layout.** Same two-card anatomy as T5: fiat card on top, crypto card
below, flip arrow between them. Rate line and fee line under the
cards. Big confirm CTA at the bottom. Provider choice appears before
confirm, never after.

**Interaction notes.**

- The quote (rate, fee, arrival time) appears before confirm; a fee
 that appears only on the final screen reads as a trap.
- Minimum and maximum amounts are shown next to the input, and the
 input rejects amounts outside them with a plain message, not a
 silent clamp.
- After a buy, the user lands back on T1 with the new balance visible
 and a pending state until the funds arrive.

**What to copy.** Two-card anatomy from T5; quote before confirm;
Buy as the highlighted home action near thumb reach; provider named
before confirm.

**What to adapt.** On-ramp providers are regional and change often;
Bawa must list only providers available in the user's country, and
must not hard-code a single provider. KYC steps belong to the
provider's flow, not Bawa's screens.

**Failure modes.**

- Fee shown only at confirm: users abandon the flow and lose trust.
- Single hard-coded provider: the flow breaks for users in regions
 that provider does not serve.
- No pending state after buy: the user sees no balance change and
 assumes the money is lost.

#### Screenshots

![Uniswap swap desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/uniswap-swap-desktop.png)

*Uniswap swap card with stacked Sell and Buy cards and flip arrow. Source: Uniswap web app, desktop capture.*

![Solflare entry desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/solflare-onboarding-desktop.png)

*Solflare entry screen with Get started and Import existing wallet beside a transactions list. Source: Solflare landing view, desktop capture.*

![Trust Wallet store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-store-strip-1920.png)

*Trust Wallet Play listing strip with home total, cross-chain swap, Buy, staking and an address-poisoning warning frame. Source: Trust Wallet Google Play listing.*

![Trust Wallet home](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-home-1920.png)

*Trust Wallet home phone frame with total, one-tap Send Receive Swap Buy row and token list. Source: Trust Wallet homepage.*

![MetaMask store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-store-strip-1920.png)

*MetaMask Play listing strip with home total, perps, Earn and trade-with-friends frames. Source: MetaMask Google Play listing.*

![Coinbase Wallet store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/coinbase-store-strip-1920.png)

*Coinbase Wallet Play listing strip with multi-chain home, limit orders, earning and swap keypad frames. Source: Coinbase Wallet Google Play listing.*

![Uniswap Wallet store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/uniswap-store-strip-1920.png)

*Uniswap Wallet Play listing strip with swap-first hero, home total and Buy frame. Source: Uniswap Wallet Google Play listing.*

![Phantom store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/phantom-store-strip-1920.png)

*Phantom Play listing strip with Discover and trending tokens, Buy keypad, positions chart and token-chat frames. Source: Phantom Google Play listing.*

![OKX store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/okx-store-strip-1920.png)

*OKX Play listing strip with allocation-donut portfolio, Buy and Sell and Get Rewarded frames. Source: OKX Google Play listing.*

![Bitget store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/bitget-store-strip-1920.png)

*Bitget Play listing strip with light-theme home, everyday finance, Earn and send-by-stablecoin frames. Source: Bitget Google Play listing.*

![Ledger Live store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/ledger-store-strip-1920.png)

*Ledger Live Play listing strip with Buy, Swap, Earn and a price-alerts mention. Source: Ledger Live Google Play listing.*

![Buy USDC by bank transfer](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/pixlpin-buy-usdc-bank-transfer.png)

*Buy USDC by bank transfer with estimated amount, best rate and account details. Source: Pixlpin buy-USDC flow.*

![Coinbase home portfolio](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/coinbase-home-portfolio.png)

*Coinbase home with balance sparkline, Buy Sell Send Receive Convert row and Earn banner. Source: Mobbin Coinbase iOS screen.*

![Trust token price convert](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-token-price-convert.png)

*Trust Wallet web token page with price, change, chart ranges, Convert panel and Buy call to action. Source: Trust Wallet web token page.*

![MetaMask home send swap password concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-home-send-swap-password.png)

*Five phone screens in one hero: home, Send-to, create-password, Swap and Amount-to-Buy. Source: Behance MetaMask redesign concept, not a live wallet screenshot.*

### T12. Networks and wallets management

**What it is.** A screen for switching networks, adding a custom
network, and managing multiple wallets (accounts) in one place. It is
the screen the network-mismatch error (T3) points to, and the screen
the connect flow (T16) depends on.

**Source repos.**

- Wyllet, <https://github.com/wyllet/wyllet>, the Networks tab is
 an inline chain grid with a live gas price per chain and a
 wrong-network state; chains are defined in code with
 `popularChains`, `customChain()`, and `chainOrder` for the tab
 order. Young repo (2 stars, 21 commits) — copy the pattern, not the
 dependency, until it matures.
- RainbowKit, <https://github.com/rainbow-me/rainbowkit>, the chain
 modal and account modal are the reference for network switching UI;
 themes cover light, dark, and midnight.
- Unstoppable Wallet Android —
 <https://github.com/horizontalsystems/unstoppable-wallet-android> —
 per-chain `walletkit-chain-*` modules (Bitcoin, EVM, Monero, NEAR,
 Solana, Stellar, THORChain, TON, Tron, XRP, Zano, Zcash) show how
 to isolate chain logic so adding a chain touches one module.
- MetaMask extension — <https://github.com/MetaMask/metamask-extension>
 — reference only for structure: the network selector and account
 switcher are the most-copied pattern in wallet UI, and its
 `app/ui/shared` split shows how to share UI between views.

**Components.**

- Network grid (chain icon, name, live gas price, current-network
 marker).
- Wrong-network banner with a one-tap switch action.
- Add-custom-network form (chain ID, name, RPC URL, explorer URL,
 native currency).
- Wallet (account) list with switcher, add-wallet, and rename actions.
- Per-network enable/disable toggles for chains the user does not use.

**Layout.** Networks as a grid, not a long list: icon and name per
cell, gas price under the name, current network marked. Wallets as a
list above or beside the grid, with the active wallet marked. The
add-custom-network form is a separate screen reached from the grid,
never inline in it.

**Interaction notes.**

- Switching network updates the balance, token list, and activity
 immediately; a stale network label after a switch is a top user
 error.
- The wrong-network state blocks the action that needs the network
 (send, swap, sign) and offers the switch inline — it never leaves
 the user to find Settings alone.
- Adding a custom network validates the chain ID and RPC URL before
 saving, and shows the new network in the grid at once.

**What to copy.** Chain grid with live gas per chain; wrong-network
banner with inline switch; per-chain module split; custom-network
form fields (chain ID, RPC URL, explorer URL, native currency).

**What to adapt.** Bawa supports 30 chains; the grid needs search or
grouping (by the chains the user holds, then the rest) so it does not
become a 30-row scroll. Gas prices must come from Bawa's own
providers, not Wyllet's or RainbowKit's defaults.

**Failure modes.**

- Network switch that does not refresh balances: the user acts on
 stale numbers.
- Wrong-network error as a vanishing toast: the user retries the same
 failing action repeatedly.
- Custom network saved without validation: a bad RPC URL breaks the
 whole wallet until the user finds and deletes it.

#### Screenshots

![MetaMask Portfolio desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-portfolio-desktop.png)

*MetaMask Portfolio dashboard with all-accounts total and human-readable account names. Source: MetaMask Portfolio, desktop capture.*

![Zerion markets desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/zerion-markets-desktop.png)

*Zerion Trending view with network pills and a full asset table. Source: Zerion web app, desktop capture.*

![Rabby store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rabby-store-strip-1920.png)

*Rabby Play listing strip with combined balances, Send Swap Bridge Receive grid, Aave lending and a Gas Account frame. Source: Rabby Google Play listing.*

![Keplr store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/keplr-store-strip-1920.png)

*Keplr Play listing strip with biometric-access card, stake-and-claim rewards and a governance-vote frame. Source: Keplr Google Play listing.*

![Phantom import accounts](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/phantom-import-accounts.png)

*Phantom Import Accounts listing Solana, Ethereum, Polygon and Bitcoin addresses found. Source: Uiland transfer-send-money flow; the Uiland label was wrong, the content is account import.*

![Phantom import accounts dark](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/phantom-import-accounts-dark.png)

*Dark-theme Import Accounts with two accounts and per-chain activity ages. Source: Uiland dark-mode flow; shows no theme switch, use as dark-theme evidence only.*

![OKX create wallet backup](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/okx-create-wallet-backup.png)

*OKX create-wallet screen with empty wallet, backup prompt and Google Drive versus manual backup. Source: Pageflows OKX capture.*

### T13. Address book

**What it is.** A screen for saving, naming, and reusing recipient
addresses, so sending (T3) never starts from a pasted hex string.
It is a small screen with an outsized trust effect: a named contact
is far harder to mis-send to than a raw address.

**Source repos.**

- Cake Wallet, <https://github.com/cake-tech/cake_wallet>,
 address book is a named app-wide feature, alongside send templates
 for recurring payments and OpenAlias / Unstoppable Domains / FIO
 handle resolution.
- BlueWallet, <https://github.com/BlueWallet/BlueWallet>, its
 `loc/vocabulary.md` glossary shows how to keep address-related
 wording consistent across locales; its Lightning and on-chain send
 flows are the reference for address entry.
- Unstoppable Wallet Android —
 <https://github.com/horizontalsystems/unstoppable-wallet-android> —
 Tor/VPN and Duress Mode sit in the same privacy area as contact
 handling; its designkit module shows shared components reused
 across screens.

**Components.**

- Contact list (name, address in first-6 + last-6 monospace, chain
 badge, avatar or monogram).
- Add-contact form (name, address, chain; paste-detected chip
 confirming the network, as in T3).
- Contact detail with send, edit, and delete actions.
- Send templates for recurring payments (amount + recipient saved
 together).
- Handle resolution (OpenAlias, Unstoppable Domains, FIO) where the
 chain supports it.

**Layout.** List of contacts, alphabetical, with search at the top.
Tapping a contact opens its detail; the Send action on the detail
pre-fills T3 with that contact. The add form is a bottom sheet on
phones and a dialog on desktop.

**Interaction notes.**

- Saving a contact asks for a name first, then the address: a contact
 without a name is barely better than a raw address.
- The paste-detected chip ("Ethereum address detected") appears
 before the user saves, so a wrong-network address is caught at
 entry, not at send time.
- Deleting a contact asks for confirmation and says the address is
 only removed from the book, not from past activity.

**What to copy.** Name-first add flow; first-6 + last-6 address
display; paste-detected network chip; send templates for recurring
payments.

**What to adapt.** Bawa is multi-chain: every contact needs a chain
badge, and the same address string on two chains is two different
contacts unless the user explicitly links them. Handle resolution is
per chain — only offer the resolvers that chain supports.

**Failure modes.**

- Contact saved without a chain: the user sends on the wrong network
 from a trusted name.
- No confirmation on delete: a slip removes a contact the user
 relied on.
- Address book that cannot be searched: it is useless past a dozen
 contacts.

#### Screenshots

![Crypto wallet app grid](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/dribbble-crypto-wallet-app-grid.png)

*Eight wallet shots in one grid: send confirm, address book, onboarding, QR receive and token list. Source: Dribbble search grid.*

![Send home](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/mahadi-send-home.png)

*Three screens: home with Buy Receive Send Swap and Quick transfer contacts, plus two Send screens. Source: Dribbble wallet design.*

### T14. Price alerts

**What it is.** A screen for setting alerts when a token's price
crosses a level the user chooses, and for managing those alerts. It
is the 24th point of Bawa's wallet standard (price alerts as the named
addition to the 23-point standard), and it connects to T2 (token
detail), where an alert is most naturally created.

**Source repos.**

- Unstoppable Wallet Android —
 <https://github.com/horizontalsystems/unstoppable-wallet-android> —
 institutional-grade analytics for cryptocurrency markets, including
 price alerts and market data, in a Kotlin multi-chain wallet.
- Ledger Live, <https://github.com/LedgerHQ/ledger-live>, its
 150+ npm packages include market-data packages; the desktop and
 mobile apps show how alerts and portfolio data share one data layer.
- Trezor Suite, <https://github.com/trezor/trezor-suite>, the
 Suite web and desktop apps show portfolio analytics in a
 control-room layout; its `@trezor/connect` package shows how
 device-adjacent features stay separate from market features.

**Components.**

- Alert creator (token, above/below, price level, one-time or
 recurring).
- Alert list (token, condition, current price, status, enable/disable,
 delete).
- Price chart with the alert level drawn as a line (reuses T2's chart).
- Notification permission prompt, shown only when the user creates
 their first alert.

**Layout.** Alert list first, creator as a button that opens a bottom
sheet (phones) or dialog (desktop). Each alert row shows the token
icon, the condition in plain words ("Alert me when ETH goes above
$4,000"), the current price, and a toggle. The chart with the alert
line lives on T2, not here: this screen manages alerts, T2 shows them.

**Interaction notes.**

- Creating an alert from T2 pre-fills the token and the current price;
 the user only picks above/below and a level.
- The alert fires once and marks itself triggered; a recurring alert
 says so explicitly, so the user is not surprised by repeat
 notifications.
- Disabling an alert keeps it in the list (greyed out) rather than
 deleting it, so the user can re-enable it without retyping the level.

**What to copy.** Plain-words condition on each row; current price
shown beside the target; triggered alerts marked, not deleted;
notification permission asked at first alert, not at install.

**What to adapt.** Alert delivery depends on Bawa's notification
channel; the screen must state plainly whether alerts work when the
app is closed, and must not promise delivery it cannot guarantee.
Price sources must match T1/T2 exactly, or the alert fires at a price
the user never saw.

**Failure modes.**

- Alert fires at a price the token detail never showed: the user
 distrusts both screens. Keep one price source.
- Notification permission asked at install: users refuse it before
 they know what alerts are.
- Triggered alerts deleted silently: the user cannot tell whether an
 alert fired or was lost.

#### Screenshots

![Ledger Live store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/ledger-store-strip-1920.png)

*Ledger Live Play listing strip with Buy, Swap, Earn and a price-alerts mention. Source: Ledger Live Google Play listing.*

### T15. Lock / Unlock

**What it is.** The screen that locks the wallet after inactivity and
unlocks it with a password (and biometrics where the platform
supports it). It is the gate every other template sits behind, and
its failure mode is the worst in the wallet: a lock screen that
confuses the user can lock them out of their funds.

**Source repos.**

- MetaMask extension — <https://github.com/MetaMask/metamask-extension>
 — reference only for structure: the unlock screen, auto-lock timer
 in Settings, and the "Choose a strong password / Back up your SRP /
 Set up auto-lock" checklist are the most-copied lock patterns in
 wallet UI.
- Trezor Suite, <https://github.com/trezor/trezor-suite>, the
 Suite's device pairing and unlock flows show how a lock screen
 behaves when a hardware device is involved; its emulator mode lets
 a builder test without a device.
- BlueWallet, <https://github.com/BlueWallet/BlueWallet>, plausible
 deniability (a decoy password opening a decoy wallet) is a named
 feature; its encryption and storage settings show lock options
 beyond a single password.

**Components.**

- Password field with show/hide toggle.
- Biometric unlock button (fingerprint / face) where supported.
- Auto-lock timer setting (in T7, surfaced here as a link).
- "Forgot password" path that names the recovery route (secret
 recovery phrase) in plain words, consistently with T8.
- Failed-attempts state with a plain message and a waiting period,
 never a bare error.

**Layout.** Centred card, one field, one primary button. Nothing else
competes: no balance, no token list, no navigation. The wallet name
and a lock icon at the top; the recovery link at the bottom, quiet
but findable.

**Interaction notes.**

- The password field is focused on open, so the user types at once.
- A wrong password says so plainly and keeps the typed password
 visible if the user chose show, so they can spot a typo.
- Biometric unlock is offered, never forced; if biometrics fail,
 the password field is already there.
- Auto-lock timing is set in T7 and honoured here without exception:
 a wallet that claims a 5-minute lock but stays open for an hour
 has broken its own promise.

**What to copy.** One field, one button, nothing competing; recovery
route named in plain words; auto-lock as a Settings checklist item
that this screen honours.

**What to adapt.** Bawa's unlock must match Bawa's key storage: if
the wallet is seed-phrase based, the recovery link must say so and
must not pretend a password reset exists. Biometrics are platform
specific — desktop web cannot offer what a phone can.

**Failure modes.**

- Recovery link hidden or worded differently from T8: the user who
 forgot a password cannot find the way back.
- Lock screen showing balances or token names: it leaks information
 before authentication.
- Auto-lock not honoured: the security promise in Settings is false.

#### Screenshots

![Keplr store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/keplr-store-strip-1920.png)

*Keplr Play listing strip with biometric-access card, stake-and-claim rewards and a governance-vote frame. Source: Keplr Google Play listing.*

![Trust Wallet create passcode](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-passcode-create.png)

*Trust Wallet create-passcode screen with six dots and a number pad. Source: Mobbin passcode gallery.*

![MetaMask home send swap password concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-home-send-swap-password.png)

*Five phone screens in one hero: home, Send-to, create-password, Swap and Amount-to-Buy. Source: Behance MetaMask redesign concept, not a live wallet screenshot.*

![Register login verify concept](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/wallet-register-login-verify.png)

*Full register flow: Welcome Back login, Create Account with password rules and 6-digit verification. Source: Behance crypto wallet case study concept, not a live wallet screenshot.*

### T16. Connect wallet and dApp signing

**What it is.** The flow where a website (dApp) asks the wallet to
connect, and then asks it to sign actions. This is pattern 25 from
the deep research: connect is a task, not a brand moment, and signing
must be readable without hex. It is the template Bawa needs for any
dApp interaction, and the one where the worst user losses happen
(unlimited approvals, wrong-network signatures).

**Source repos.**

- RainbowKit, <https://github.com/rainbow-me/rainbowkit>,
 `ConnectButton`, account modal, chain modal, and themes; the
 scaffold in Example 1 is the fastest way to see the whole flow
 working.
- ConnectKit, <https://github.com/family/connectkit>,
 `ConnectKitButton` and `ConnectKitProvider` on wagmi + viem, with
 predesigned themes or full customisation, and a Sign-In With
 Ethereum (SIWE) example.
- wagmi, <https://github.com/wevm/wagmi>, the reactive primitives
 under both libraries above: 40+ hooks for accounts, wallets,
 contracts, transactions, signing, and ENS, plus `@wagmi/cli`
 codegen from ABIs. See Example 2.
- Solana ConnectorKit — <https://github.com/solana-foundation/connectorkit>
 — `@solana/connector` is the Solana equivalent: headless core plus
 React hooks, built on the Wallet Standard, with WalletConnect QR
 and deep link, and a devtools debugger package.
- Wyllet, <https://github.com/wyllet/wyllet>, SIWE built into the
 connect flow with a plug-in adapter, `<ConnectGate>` to gate UI on
 connected + supported network + signed in, and keyboard-first
 connect (⌘K). Young repo — copy the pattern, not the dependency.

**Components.**

- Connect button (disconnected state: call to action; connected
 state: identity, network badge, balance, live status dot).
- Wallet chooser (installed wallets first, then WalletConnect QR for
 mobile wallets).
- Network check: the chain named in words, CTA disabled until it
 matches (pattern 25).
- Signing request card: one-line plain summary, split into three
 categories — confirming it is you (no money moves), sending
 something, giving permission.
- Spend-cap field, defaulted to exactly this action's amount, never
 unlimited.
- Disconnect and connection-management list (in T7).

**Layout.** Connect is a modal or drawer, not a full page: the user
is mid-task on the dApp and must return to it. The signing card is a
separate modal with the summary at the top, the details below, and
Approve / Reject at the bottom, both always visible without scrolling.

**Interaction notes.**

- The connect modal says why the dApp wants a connection and what
 the signature does, before asking.
- The network is checked before the signature, not after: a
 wrong-network signature is the highest-frequency failure after a
 closed modal.
- The signing summary is one line in plain words; hex data is
 available behind a "details" disclosure, never the default view.
- The spend cap defaults to this action's amount. The user can raise
 it, but the field must show the consequence in plain words ("Let
 this app move any amount of your USDC, now and later, until you
 turn it off").

**What to copy.** Connect as a modal with a reason; network before
signature with the CTA disabled until it matches; three-category
signing summary; spend cap defaulted to this action's amount.

**What to adapt.** Bawa is itself a wallet, not a dApp: this template
applies when Bawa connects to dApps as a wallet, and when Bawa's own
pages ask for signatures. The wallet chooser lists wallets Bawa
supports connecting to; the signing card must use Bawa's own chains
and token names.

**Failure modes.**

- Unlimited spend cap as the default: one approval can drain a token.
- Hex data as the default signing view: users approve what they
 cannot read.
- Network checked after signing: the signature lands on the wrong
 chain and the action fails or, worse, succeeds somewhere unexpected.
- Connect modal with no reason: users connect to malicious sites
 because the wallet never asked why.

#### Screenshots

![Zerion markets desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/zerion-markets-desktop.png)

*Zerion Trending view with network pills and a full asset table. Source: Zerion web app, desktop capture.*

![Solflare welcome and recovery desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/solflare-welcome-recovery-desktop.png)

*Solflare docs page with the real welcome screen and wallet connection choices. Source: Solflare docs, desktop capture.*

![Safe sign-in desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/safe-signin-workspace-desktop.png)

*Safe Pro sign-in to a workspace with Connect wallet and Google and email options. Source: Safe web app, desktop capture.*

![Rainbow store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rainbow-store-strip-1920.png)

*Rainbow Play listing strip with home total, action grid, NFT display and a dApp connect frame. Source: Rainbow Google Play listing.*

![MetaMask Know Your Transaction](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-know-your-transaction.png)

*MetaMask Snap store page for a signing-time security Snap — not a signing screen itself. Its preview cards show the plain-language token and wallet summaries and phishing warning that a T16 signing screen should surface. Source: MetaMask Snap store page. Pattern 25. (Pattern 25).*

### T17. Account panel (Wallet Island)

**What it is.** The compact panel that appears when the user opens
their connected account: identity, balance, tokens, activity, and
networks in one place, without leaving the page they are on. Two
verified libraries build exactly this, and they agree on the shape.

**Source repos.**

- OnchainKit, <https://github.com/coinbase/onchainkit>, reference
 only, archived and deprecated (see §7): `WalletIsland` is a
 draggable panel with QR, buy, swap, and portfolio; `Wallet`,
 `Identity` (Avatar / Name / Address / Badge), and
 `TokenSearch` / `TokenChip` / `TokenRow` are the pieces it is built
 from.
- Wyllet, <https://github.com/wyllet/wyllet>, the Wallet Island is
 one morphing button: a call to action when disconnected, then
 identity, network badge, balance, and a live status dot when
 connected. The panel opens as a drawer (default), popover, or
 modal, and as a draggable bottom sheet on phones. Account tabs are
 tokens, activity, and networks. Young repo — copy the pattern, not
 the dependency.

**Components.**

- Island button (morphing: CTA → identity + network badge + balance + status dot).
- Account tabs: Tokens, Activity, Networks.
- Token list (TokenRow: icon, name, balance, fiat value).
- Activity timeline (live pending → confirmed entries, connects,
 network switches, sign-ins).
- Network grid with live gas price (reuses T12).
- Receive QR for the user's own address.
- Toasts for async results (themed, promise-aware).

**Layout.** One button in the page header. The panel opens beside it
(drawer on desktop, bottom sheet on phones) and never navigates away
from the page. Tabs across the top of the panel; the Tokens tab is
the default.

**Interaction notes.**

- The island button always shows the live state: connected or not,
 which network, whether anything is pending.
- The activity tab updates live: a pending entry appears at once and
 changes to confirmed without a reload.
- The panel closes on connect by default, or goes straight to the
 account panel if configured otherwise — pick one and keep it.

**What to copy.** Morphing island button; three tabs (tokens,
activity, networks); live activity timeline; drawer on desktop,
bottom sheet on phones; QR receive inside the panel.

**What to adapt.** Bawa's panel must show Bawa's chains and tokens,
not the library's defaults. The draggable island position is a
nice-to-have; a fixed header position is fine for a first version.

**Failure modes.**

- Panel that navigates away from the page: the user loses their place
 in the dApp.
- Activity tab that needs a reload to update: pending actions look
 stuck.
- Island button showing a stale balance after a switch: the user
 trusts a number that is no longer true.

#### Screenshots

![Phantom home portfolio](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/phantom-home-portfolio.png)

*Dark Phantom home with fiat total, delta pill, Receive Send Swap Buy row and token rows. Source: Mobbin Phantom iOS screen.*

### T18. Multisig / shared wallet

**What it is.** A wallet owned by several people, where an action
needs signatures from a threshold of owners (M-of-N) before it
executes. The flow is propose → confirm → execute, and the UI must
make the pending state visible to every owner, not just the proposer.

**Source repos.**

- Safe{Wallet} monorepo — <https://github.com/safe-global/safe-wallet-monorepo>
 — the reference implementation: `apps/web` (Next.js) and
 `apps/mobile` (Expo / React Native) share `packages/store`
 (Redux); Storybook documents the components and Playwright covers
 the flows end to end. AGENTS.md and CLAUDE.md make it AI-ready.
 GPL-3.0 (see §7).
- Bitcoin Design Guide — <https://bitcoin.design> (repo
 <https://github.com/BitcoinDesign/Guide>) — its Shared wallet
 section is the design reference for shared ownership: who can do
 what, and what happens when an owner is unavailable.
- Trezor Suite, <https://github.com/trezor/trezor-suite>, the
 Suite's multi-account and shared-device flows show how ownership
 and signing are separated in the UI.

**Components.**

- Owners list (address, name, threshold indicator: "2 of 3 owners
 must sign").
- Pending actions queue (proposed action, proposer, confirmations
 so far, execute button enabled only at threshold).
- Propose-action form (reuses T3's send form, with a "propose, do
 not execute" note).
- Confirmation card per action (what it does, in plain words, with
 the full recipient address visible — as in T3).
- Executed / rejected history with per-action signer list.

**Layout.** Pending queue at the top — it is the screen's job. Owners
list beside or below it, with the threshold stated in words ("2 of 3
owners must sign") on every screen that shows an action. History
below the queue, with the signer list on each entry.

**Interaction notes.**

- Proposing an action never executes it: the proposer sees "Waiting
 for 1 more signature" at once.
- Each owner confirms from their own device; the queue updates live
 for all owners.
- Execute is disabled until the threshold is met, and the button says
 how many signatures are still needed.
- Rejecting an action needs a reason field (short, optional) so other
 owners know why.

**What to copy.** Propose → confirm → execute as three visible
states; threshold stated in words on every action screen; pending
queue at the top; signer list on every history entry.

**What to adapt.** Bawa's multisig support is per chain and per
protocol; the template must not assume Safe's contracts. Thresholds,
owners, and the queue are data Bawa fetches per wallet, never
hard-coded. If Bawa does not yet support multisig, build the queue
UI against the Safe reference and wire it when the protocol work
lands.

**Failure modes.**

- Propose button that executes at once: the threshold is bypassed
 and the multisig is a single-signature wallet in practice.
- Pending queue visible only to the proposer: other owners never
 know an action is waiting.
- Threshold shown only in Settings: owners approve actions without
 knowing how many signatures are needed.

#### Screenshots

![Safe sign-in desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/safe-signin-workspace-desktop.png)

*Safe Pro sign-in to a workspace with Connect wallet and Google and email options. Source: Safe web app, desktop capture.*

![Family wallet creation](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/family-wallet-creation.png)

*Family wallet creation with Create a New Wallet and Add an Existing Wallet. Source: Mobbin wallet-creation gallery.*

### T19. Guided tour and practice mode

**What it is.** A first-run experience that teaches by doing: short
guided steps over the real interface, a celebration when a first
action lands, and a safe mode where the user can practise with no
real funds at stake. It replaces a wall of explainer text with a tour
the user can finish in under a minute.

**Source repos.**

- Phantom onboarding overhaul, Sreya, 2025:
 <https://medium.com/@tatinenisreya/fixing-first-impression-a-ux-overhaul-of-phantoms-onboarding-7e7747421aee>
 intent-based onboarding, guided prompts ("Ready to grow your
 portfolio?", "Tap Explore to see trending tokens"), only Buy, Swap,
 Send and Receive on the home screen.
- GhostPay simulation wallet, Alex Huang, 2019:
 <https://blog.prototypr.io/gamify-the-unfamiliar-a-ux-case-study-of-cryptocurrency-ef7953eb7adb>
 a simulation wallet identical to the trading flow but with no
 real funds, clearly marked as a simulation, with its own history
 view so users can watch their simulated progress.
- MetaMask for grandma, Meri Sargsyan, 2025:
 <https://medium.com/uxcentury/why-i-redesigned-metamask-for-my-grandma-and-what-it-taught-me-about-cryptos-ux-problem-2bdad306ebfc>
 interactive walkthroughs that explain concepts as the user goes,
 plus a practice mode with testnet funds.
- DeFi app for your parents, Izzul Syazwan, 2022:
 <https://uxdesign.cc/how-to-design-a-defi-app-for-your-mom-a3ba0758154e>
 leveled tutorials: Level 1 teaches setup and basic transactions
 with a reward, Level 2 teaches KYC, staking and NFTs.
- Bitcoin Design Guide, first use:
 <https://bitcoin.design/guide/daily-spending-wallet/first-use/>:
 flexible first-use flow: guide users towards the happy path, let
 them skip parts that are not relevant, and remind them later about
 skipped parts that matter.
- Stargate walkthrough mode, via DeFi Design Tips Vol. 7, Jon Crabb,
 2022:
 <https://medium.com/@JonCrabb/defi-design-tips-vol-7-a432968ee3d1>
 a simple mode with a stepper showing all stages, a progress
 animation, and feedback in seconds until the transfer completes.

**Components.**

- Guided tour overlay (one tip at a time, tied to the real control
 it describes).
- Celebration moment (Phantom Confetti screen, seen on Uiland: a
 confetti state after a first action completes).
- Practice mode toggle (testnet funds or simulated balances, badged
 on every screen while active).
- Leveled tutorial list (Level 1 setup and basic send, Level 2
 staking and NFTs, each with a checkmark when done).
- Progress bar across onboarding steps (added in the Web3
 onboarding interface case study after testing showed users wanted
 a sense of accomplishment).

**Layout.** Tour steps appear over the real home screen, never on a
separate carousel of screenshots. Practice mode shows a banner at
the top of every screen while active, so the user never mistakes
simulated funds for real ones. The tutorial list lives on the home
screen as a dismissible card, not in Settings.

**Interaction notes.**

- Every tour step has a Skip link; skipped security steps return as
 a home-screen reminder once funds arrive (Bitcoin Design Guide,
 first use).
- Practice mode mirrors the real trade flow exactly, including the
 history view, so habits transfer (GhostPay).
- Completing a level earns a visible checkmark and a short
 celebration; the next level unlocks at once.

**What to copy.** Tour over real UI; practice mode that mirrors real
flows; leveled tutorials; progress bar on onboarding; celebration on
the first completed action.

**What to adapt.** Phantom's confetti is a brand moment; Bawa needs
its own restrained celebration that fits a financial product.
Testnet practice needs a clear funding source and a way back to real
funds that cannot be confused with the practice balance.

**Failure modes.**

- Tour as a video the user must watch before doing anything: users
 skip it and learn nothing (MetaMask grandma case study).
- Practice mode without a persistent badge: the user believes
 simulated balances are real.
- Tutorial buried in Settings: new users never find it.

### T20. Fee abstraction and token approvals

**What it is.** The screens that answer two questions before the user
confirms anything: what will this cost, and what permission am I
granting. Fees are shown in real money terms, and approvals name the
spender, the token, and the limit, with a way to take the permission
back.

**Source repos.**

- FlowPay self-custody wallet case study, Maciej Krawczyk, 2026:
 <https://www.behance.net/gallery/258418495/FlowPay-Self-Custody-Crypto-Wallet-UIUX-Case-Study>
 send USDT on TRON without owning TRX for network fees: a
 four-screen send flow, zero TRX needed, one signature; trust and
 security patterns against "free gas" scams and address poisoning.
- MetaMask security versus convenience, Kai-Ting Lin, 2022:
 <https://medium.com/design-bootcamp/cunning-cat-naive-fox-security-or-convenience-a-metamask-ux-case-study-8291dc3be5a1>
 unlimited ERC20 allowances hidden behind "Edit Permission", with
 the default "Proposed Approval Limit"; the fix shows the allowance
 choice up front with pros and cons and a warning, adds a revoke
 link, and a periodic review reminder.
- Human-readable activity, Mostafa Esmaeili, 2026:
 <https://medium.muz.li/lost-in-transactions-designing-a-human-readable-activity-for-crypto-wallet-63e6d9826fc6>
 approvals translated into plain words ("Approved Uniswap to
 spend your USDT"), with the approval limit and a revoke link in the
 detail view; comprehension of approvals rose from under 1 in 10 to
 nearly 4 in 5 in testing.
- DeFi Design Tips Vol. 2, Jon Crabb, 2022:
 <https://medium.com/@JonCrabb/defi-design-tips-vol-2-da637b152478>
 show both token approvals at once instead of one at a time;
 show errors in a modal with human-readable instructions ("try
 raising slippage"), not a disappearing snackbar.
- A Checklist for DeFi Design, Jon Crabb, 2023:
 <https://medium.com/@JonCrabb/a-checklist-for-defi-ux-best-practice-ce62f5775770>
 combine "give permission" and "make transaction" into one button
 press; show USD equivalent everywhere; warn users to keep enough
 native tokens for gas when they press Max; explain fees in real
 terms ("the 0.5% deposit fee will take 5 days to earn back").
- Seedless self-custodial wallet with passkey, Mostafa Esmaeili,
 2026:
 <https://medium.muz.li/how-we-built-a-seedless-self-custodial-crypto-wallet-using-passkey-371cf03e4c6f>
 a paymaster sponsors the first transactions, then gas is taken
 from the stablecoin balance, so a new user can send without ever
 holding ETH for gas.
- DeFi Design Tips Vol. 1, Jon Crabb, 2022:
 <https://medium.com/@JonCrabb/defi-design-tips-volume-one-6507512f9c98>
 Balancer shows how much native token will be left after a swap
 and whether it covers gas, as a traffic-light progress bar.

**Components.**

- Fee line in fiat on every review screen (network fee, service
 fee, total), with a plain-words note when a fee is unusual.
- Gas-reserve indicator (traffic-light bar showing native-token
 balance left after this action versus gas needs).
- Approval card (spender name, token, limit: exact amount or
 unlimited, with the risk of unlimited stated in words).
- Revoke link on every approval detail view, plus a periodic review
 reminder.
- Combined approve-and-act button (one press starts the chain;
 each step shows feedback: authorise, confirm, in progress,
 success or fail).
- Error modal (what went wrong, what to try next, retry button),
 never a snackbar alone.

**Layout.** Fee and approval details sit on the review screen the
user confirms from, not on a separate page reached after confirming.
The approval card is above the confirm button, so the user reads it
before committing. The gas-reserve bar sits beside the amount input,
so the user sees the problem before typing an amount that strands
them.

**Interaction notes.**

- When the user picks Max, the wallet checks the gas reserve first
 and warns before confirming, rather than letting the swap strand
 the wallet with no native token left.
- Multiple approvals show as parallel buttons that disappear as
 each one completes, instead of a single button that changes label
 mid-flow.
- A failed action states plainly that the gas fee was still
 charged, so the user is not confused by a balance change with no
 visible result.

**What to copy.** Fees in fiat on the review screen; approval card
with spender, token and limit; revoke link on the detail view;
combined approve-and-act button; error modals with a next step;
gas-reserve check on Max.

**What to adapt.** FlowPay's zero-TRX send depends on a relayer or
paymaster Bawa must run or pay for; the pattern is sound, the
funding model is a product decision. Unlimited approvals are a
per-chain, per-token setting; Bawa must read the real allowance
on-chain, never assume it.

**Failure modes.**

- Allowance hidden behind "Edit Permission" with a pre-filled
 unlimited default: users grant unlimited spend without knowing
 (the UniCat rug pull in the MetaMask case study).
- Error shown only as a snackbar that vanishes: the user does not
 know the action failed or why.
- Fee shown only in the native token with no fiat value: the user
 cannot judge whether the fee is reasonable.

#### Screenshots

![Rabby store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rabby-store-strip-1920.png)

*Rabby Play listing strip with combined balances, Send Swap Bridge Receive grid, Aave lending and a Gas Account frame. Source: Rabby Google Play listing.*

![Send asset with allowance](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/pixlpin-send-asset-allowance.png)

*Send-asset flow with ETH amount, current allowance with Increase limit, fee and named recipient. Source: Pixlpin send-asset flow.*

![MetaMask Know Your Transaction](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-know-your-transaction.png)

*MetaMask Snap store page for a transaction-security Snap — not an approval screen itself. Its preview cards show the plain-language token and wallet summaries that a T20 approval screen should surface before the user approves a spend. Source: MetaMask Snap store page. Pattern 25. (Pattern 25).*

### T21. Human-readable addresses and identity

**What it is.** The screens that let users pay people, not strings:
named contacts, human-readable addresses, and identity shown in the
connected state, so an address is never the only thing the user sees.

**Source repos.**

- Symba wallet, Ojo Oyewole, 2025:
 <https://medium.com/@SmutBlac/building-symba-a-smarter-simpler-crypto-wallet-my-ux-design-journey-c7f9f8ba5539>
 `sb.eth` human-readable usernames, email, social and mobile
 signup with the recovery phrase optional, one-tap swap.
- Bitcoin Design Guide, human-readable addresses:
 <https://bitcoin.design/guide/how-it-works/human-readable-addresses/>
 BIP-353 `username@domain.com` and Lightning Addresses; the
 address is for verbal sharing only, while copy, paste, links and
 QR codes must use the cryptographic format; setup flow with
 username availability check, success screen with a privacy warning,
 and settings to change the linked payment information.
- DeFi Design Tips Vol. 11, Jon Crabb, 2022:
 <https://medium.com/@JonCrabb/defi-design-tips-vol-11-d04bf6d21df9>
 show ENS and Unstoppable Domains names in the connected note;
 projects that pick up the name in the wallet feel personal, like
 logging in to a web2 site.
- Rainbow's moat, Collab+Currency, 2021:
 <https://medium.com/collab-currency/designing-rainbows-moat-d29f05ddcf8>
 no lock-in: import a wallet into Rainbow, on-ramp under 30
 seconds via Apple Pay, NFTs and social flexing as identity.
- Future of wallets in Web3, Ruchit Shah, 2022:
 <https://uxplanet.org/the-future-of-wallets-in-web3-c5f36f8561f>
 trusted contacts added by Polygon ID and verified, then used for
 UPI-level simple payments by QR scan or tap.
- Human-readable activity, Mostafa Esmaeili, 2026:
 <https://medium.muz.li/lost-in-transactions-designing-a-human-readable-activity-for-crypto-wallet-63e6d9826fc6>
 four-tier address resolution; replacing an address with a
 contact name cut recognition time from 8.3 seconds to under 0.5
 seconds in testing.

**Components.**

- Contact list with names, avatars, and human-readable addresses
 (T13's address book is the data source; this template is the
 display layer).
- Username setup flow (availability check, success screen, privacy
 warning, settings to change linked payment information).
- Connected note showing the ENS or Unstoppable Domains name, not
 just the hex address.
- Trusted contacts section (verified contacts, quick pay by QR or
 tap).
- Address input that accepts many formats (contact name, ENS,
 Lightning Address, hex address, clipboard paste) and tells the
 user what it understood.

**Layout.** The contact name is the primary label everywhere: send
form, history rows, approval cards. The hex address is secondary
text, shown in full on the detail view, truncated in lists. The
connected note sits at the top of the account panel (T17) with the
name large and the address small beneath it.

**Interaction notes.**

- Typing a contact name autocompletes the address; typing a
 human-readable address resolves it and shows the resolved payment
 information before the user confirms.
- When a contact's payment information changes or becomes invalid,
 the wallet says so at the moment the user starts a payment to
 that contact, not after the payment fails.
- Copy and share actions use the underlying cryptographic payment
 information, never the human-readable string, so the payment stays
 secure and private.

**What to copy.** Name-first display everywhere; username setup with
availability check and privacy warning; ENS name in the connected
note; multi-format address input with feedback; change warnings at
payment time.

**What to adapt.** BIP-353 needs a domain the user owns or a
provider they trust; a managed address adds an intermediary that
can track requests or serve different payment information, so the
setup must say who hosts the address. ENS and Unstoppable Domains
are per-chain naming systems; Bawa must resolve them live and show
a clear state when resolution fails.

**Failure modes.**

- Address shown as the only identifier in history: users cannot
 tell who they paid (the core finding of the human-readable
 activity case study).
- Human-readable address shared electronically as if it were a
 payment address: the format is for speaking, not for copying.
- Contact payment information changed with no warning: the user
 pays a stale address.

#### Screenshots

![DeBank portfolio desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/debank-portfolio-desktop.png)

*DeBank profile with live total, per-chain breakdown and token table. Source: DeBank profile page, desktop capture.*

![MetaMask Portfolio desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-portfolio-desktop.png)

*MetaMask Portfolio dashboard with all-accounts total and human-readable account names. Source: MetaMask Portfolio, desktop capture.*

![DeBank whale tracking desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/debank-whale-tracking-desktop.png)

*DeBank home with address search and whale portfolio cards. Source: DeBank home, desktop capture.*

![Uniswap Wallet store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/uniswap-store-strip-1920.png)

*Uniswap Wallet Play listing strip with swap-first hero, home total and Buy frame. Source: Uniswap Wallet Google Play listing.*

![1inch store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/1inch-store-strip-1920.png)

*1inch Play listing strip with home total, cross-chain swap, DeFi positions and a scam-protection frame. Source: 1inch Google Play listing.*

![Crypto wallet app grid](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/dribbble-crypto-wallet-app-grid.png)

*Eight wallet shots in one grid: send confirm, address book, onboarding, QR receive and token list. Source: Dribbble search grid.*

![Send home](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/mahadi-send-home.png)

*Three screens: home with Buy Receive Send Swap and Quick transfer contacts, plus two Send screens. Source: Dribbble wallet design.*

### T22. Intent-based onboarding and first use

**What it is.** The flow from first launch to first funded wallet,
shaped by what the user wants to do rather than by the wallet's
feature list. Copy is plain, steps are few, and anything the user
skips comes back as a reminder at the right moment.

**Source repos.**

- Phantom onboarding overhaul, Sreya, 2025:
 <https://medium.com/@tatinenisreya/fixing-first-impression-a-ux-overhaul-of-phantoms-onboarding-7e7747421aee>
 onboarding used technical language and fairytale-style visuals
 with security steps given no context; the fix is intent-based
 onboarding, a clean home with Add Funds and balance up front, and
 guided prompts.
- MetaMask redesign, Victoria Bona-Egun, 2022:
 <https://medium.com/@veetoriaaa/metamask-wallet-app-ux-ui-redesign-case-study-ef3cfc836711>
 onboarding hard to understand, too much repetitive text, no
 skip; password screen with no error-prevention guide; the fix is a
 password checklist that ticks as each rule is met, concise info,
 and a bottom nav with four screens.
- Non-custodial onboarding, Larry, 2025:
 <https://medium.com/@abassdamilare15/a-case-study-on-the-onboarding-process-of-a-non-custodial-wallet-crypto-wallet-1fad9f75ed3a>
 competitive analysis of MetaMask (seed phrase appears after
 setup, little passcode guidance), Rainbow (back up later, risk of
 skipping), and Phantom (start at once, defer backup, Face ID
 heavy, no clear password recovery); the fix is plain-language
 explanations, progressive disclosure, and a reason given for each
 step before the user takes it.
- Bitcoin Design Guide, first use:
 <https://bitcoin.design/guide/daily-spending-wallet/first-use/>:
 discovery and installation set expectations before download;
 wallet creation highlights the primary action; a responsibility
 screen states plainly that the team cannot recover funds; cloud
 backup offered beside manual backup; security setup with PIN plus
 Face ID; first deposit options for users with and without bitcoin;
 incoming payments shown as soon as detected, with fees explained.
- Coinbase UX redesign, Jasper, 2024:
 <https://jpux.medium.com/case-study-coinbase-ux-redesign-9fa4038f5d52>
 five pages grouped by mental models (Dashboard, Assets, Trade,
 Transactions, Discover); Dashboard non-scrollable with top five
 assets, top performers, and a watchlist toggle; adaptable
 bottom-nav icons; Trade button bigger and centred.
- Web3 onboarding interface, Musa Imran Haaj, 2024:
 <https://medium.com/@haajmuskid/ux-case-study-web3-onboarding-interface-design-ebe742834001>
 splash screen with a welcoming low-key tone; home with balance
 and Buy, Send, Receive prominent; asset insights showing trending
 tokens professionals buy; optional Coinbase connection as a
 familiar starting point; progress bar added after testing.
- DEPTH framework, Parul Gupta, 2023:
 <https://parulgupta-40907.medium.com/depth-framework-early-framework-to-improve-ux-in-web3-0-90edae9fa8a5>
 Deep understanding, Enable education, Plain language, Trust,
 Reduce hurdles: onboarding and product tours, blockchain literacy
 on the go, a knowledge base, plain-language value propositions,
 transparency about what happens next, constant feedback, and
 simpler flows.
- Designing wallet experiences, Meri Sargsyan, 2025:
 <https://medium.com/uxcentury/designing-wallet-experiences-reducing-friction-in-web3-onboarding-0fa52bedea79>
 progressive onboarding (Phantom delays advanced settings until
 after basic transactions), visual cues and tooltips, seed phrase
 backup with step-by-step visuals and less threatening language,
 clear transaction previews and warnings before signature requests.

**Components.**

- Intent question up front ("What do you want to do first?") that
 shapes the steps that follow.
- Splash screen with a welcoming tone and one clear action.
- Password checklist that ticks as each rule is met.
- Responsibility screen (who can recover funds: the user, not the
 team), shown once, in plain words.
- Backup choice screen (cloud backup beside manual backup, with
 the trade-off stated).
- First-deposit screen with two paths: users who already hold
 bitcoin and users who do not.
- Home screen with balance and Buy, Send, Receive prominent, plus
 an Add Funds prompt.

**Layout.** One idea per screen, one primary action per screen, with
a visible progress indicator and a Skip link. The home screen after
onboarding shows balance first, then the four primary actions, then
the asset list. Advanced settings stay out of the first run entirely.

**Interaction notes.**

- Each step states why it matters before asking the user to act;
 the seed phrase step explains its purpose before showing any words.
- Skipped steps return as home-screen reminders once they matter
 (for example backup once funds arrive).
- The first incoming payment triggers a notification at once, with
 any fees explained on the receipt screen.

**What to copy.** Intent question first; one idea per screen;
password checklist; responsibility stated plainly; backup choice
with trade-off; first-deposit paths for both kinds of user; balance
and four actions on the home screen.

**What to adapt.** The intent question must map to real Bawa flows;
a choice that leads nowhere is worse than no choice. Cloud backup
is a per-chain decision with real security trade-offs; Bawa must
state them honestly for each chain it supports.

**Failure modes.**

- Seed phrase shown with no context before the user understands
 its purpose: the highest-anxiety, highest-dropout point in
 onboarding (seedless passkey case study).
- No skip on a long onboarding: users abandon before reaching the
 dashboard.
- Responsibility hidden: users assume support can recover funds,
 then lose them (Bitcoin Design Guide, first use).

#### Screenshots

![Solflare entry desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/solflare-onboarding-desktop.png)

*Solflare entry screen with Get started and Import existing wallet beside a transactions list. Source: Solflare landing view, desktop capture.*

![Solflare welcome and recovery desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/solflare-welcome-recovery-desktop.png)

*Solflare docs page with the real welcome screen and wallet connection choices. Source: Solflare docs, desktop capture.*

![Trust Wallet create or import](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-create-or-import.png)

*Trust Wallet entry choice between creating a new wallet and importing one. Source: Mobbin wallet-options gallery.*

![Phantom import accounts](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/phantom-import-accounts.png)

*Phantom Import Accounts listing Solana, Ethereum, Polygon and Bitcoin addresses found. Source: Uiland transfer-send-money flow; the Uiland label was wrong, the content is account import.*

![Rainbow empty home](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rainbow-home-empty.png)

*Rainbow 0.00 home with Buy, Swap, Send and Copy actions. Source: Uiland restoring-a-wallet flow; a video thumbnail of the home screen, not a restore step.*

![Coinbase Wallet welcome](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/coinbase-welcome-get-started.png)

*Coinbase Wallet welcome screen with Create new wallet call to action. Source: Mobbin wallet-balance gallery; filed as a balance screen, the content is the welcome screen.*

![OKX create wallet backup](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/okx-create-wallet-backup.png)

*OKX create-wallet screen with empty wallet, backup prompt and Google Drive versus manual backup. Source: Pageflows OKX capture.*

### T23. Home, Browse and Discover, and token detail

**What it is.** The home screen and the two screens reached from it
most often: a Browse and Discover feed of tokens and apps, and the
detail page for one token. The home answers "how much do I have and
what changed"; the detail page answers "what is this token doing and
what can I do with it".

**Source repos.**

- Coinbase Wallet screens on Uiland (349 screens, 10 flows):
 <https://uiland.design/screens/phantom/screens/4babd313-047e-4cda-a27a-12494be0a2bb/screen-type/browse-discover>
 is the Phantom equivalent entry point; Coinbase Wallet's own
 Browse and Discover screens show five cards, five icons, tabs, a
 button, a hamburger menu and a bottom nav, with a blue accent
 (#03a3d8) on one screen and a light theme (white #fefefe) on the
 Home screen with eight icons, four cards, three dropdowns and a
 button.
- Crypto wallet concept, Vivek Karthikeyan, 2018:
 <https://medium.muz.li/designing-a-crypto-wallet-app-concept-72478d216ec6>
 home shows the main balance at the top and individual coin
 portfolios as a vertical list of compact cards; the coin detail
 page uses card flips to move between coins, with navigation
 indicators showing where the user is in the portfolio; the trade
 screen keeps buy and sell on one screen with tabs, and collapses
 the card when the keyboard appears so the balance stays visible.
- Coinbase UX audit, John Carter, 2021:
 <https://uxdesign.cc/coinbase-a-ux-audit-a78ef131f92f>
 the portfolio tab listed assets the user did not own at $0.00;
 the Prices tab listed coins that were not tradable on the platform;
 no unrealised gain or loss was shown anywhere, so the user kept a
 spreadsheet to work it out.
- KoinStreet social trading case study, Alice Pan, 2019:
 <https://uxplanet.org/koinstreet-case-study-designing-a-social-platform-for-cryptocurrency-74f8d855b2d7>
 keep social and financial features separate; show only one
 price, not several market value icons; give each crypto page its
 own wallet section; keep the app simple, since the old app was
 reported to have too many features.
- Vivid crypto detail screen on Mobbin: a cryptocurrency detail
 page with buy, swap, and transactions options, in a Button and
 Carousel flow tagged Wallet and Balance.
- OKX total value homepage on Mobbin: estimated total value shown
 with crypto prices and a Jumpstart promotion.

**Components.**

- Home hero: total balance in fiat, daily change in percent and in
 money, with a privacy toggle to hide the balance.
- Primary actions row: Buy, Send, Receive, Swap, always visible.
- Asset list rows: icon, name, balance, fiat value, daily change in
 red or green; only assets the user owns.
- Browse and Discover feed: cards for trending tokens and apps,
 with tabs to filter, and a search field that keeps the filter tabs
 visible.
- Token detail: large balance, price chart with a remembered time
 period, buy and sell tabs on the same screen, recent activity for
 that token, navigation to the next token (card flip or swipe with
 indicators).

**Layout.** Balance hero at the top, actions row beneath it, asset
list below that, Browse and Discover as a tab or a section further
down the home screen. The token detail page repeats the same
structure at token scale: balance, chart, actions, activity. Cards
are compact so the main balance and at least three assets fit on one
screen without scrolling.

**Interaction notes.**

- Tapping a token opens its detail page; swiping or tapping an
 indicator moves to the next token without going back to the list.
- The chart remembers the time period the user last picked.
- Buying or selling from the detail page keeps the balance visible;
 when the keyboard appears the card collapses instead of pushing
 the balance off screen.
- Search keeps filter tabs visible; hiding them to make room for
 the search field confuses users (heuristic analysis of dYdX).

**What to copy.** Balance hero with daily change; only owned assets
in the portfolio list; one price per token; card-flip or swipe
navigation between token detail pages; buy and sell tabs on one
screen; chart time period remembered.

**What to adapt.** The Browse and Discover feed content is per
market and per chain; Bawa must source it live and label sponsored
content as sponsored. The daily change figure needs a clear
definition (24 hours, in fiat) or users will read it as profit.

**Failure modes.**

- Portfolio list showing assets at $0.00 the user does not own:
 users ask why the wallet shows coins they never bought (Coinbase
 audit).
- Prices tab listing untradable assets: users try to buy and fail.
- No gain or loss figure: users keep a spreadsheet outside the app
 to answer the most basic question about their money.

#### Screenshots

![MetaMask Portfolio desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-portfolio-desktop.png)

*MetaMask Portfolio dashboard with all-accounts total and human-readable account names. Source: MetaMask Portfolio, desktop capture.*

![Zerion markets desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/zerion-markets-desktop.png)

*Zerion Trending view with network pills and a full asset table. Source: Zerion web app, desktop capture.*

![DeBank whale tracking desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/debank-whale-tracking-desktop.png)

*DeBank home with address search and whale portfolio cards. Source: DeBank home, desktop capture.*

![DeFi markets dark desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/defi-markets-dark-desktop.png)

*Dribbble DeFi dashboard concept with dark Markets view and an asset table with supply and borrow APY. Source: Dribbble concept, not a live product shot.*

![MetaMask store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/metamask-store-strip-1920.png)

*MetaMask Play listing strip with home total, perps, Earn and trade-with-friends frames. Source: MetaMask Google Play listing.*

![Rainbow store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/rainbow-store-strip-1920.png)

*Rainbow Play listing strip with home total, action grid, NFT display and a dApp connect frame. Source: Rainbow Google Play listing.*

![Phantom store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/phantom-store-strip-1920.png)

*Phantom Play listing strip with Discover and trending tokens, Buy keypad, positions chart and token-chat frames. Source: Phantom Google Play listing.*

![Exodus store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/exodus-store-strip-1920.png)

*Exodus Play listing strip with portfolio donut, BTC chart, tokenised stocks and a Send keypad. Source: Exodus Google Play listing.*

![Phantom Browse and Discover](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/phantom-browse-discover.png)

*Phantom Explore with Apps, Tokens, Collections and Quests tabs and a trending DeFi list. Source: Uiland browse-discover flow.*

![Phantom home portfolio](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/phantom-home-portfolio.png)

*Dark Phantom home with fiat total, delta pill, Receive Send Swap Buy row and token rows. Source: Mobbin Phantom iOS screen.*

### T24. Dark mode and theme switching

**What it is.** A theme switch that changes the whole wallet at
once, with a dark theme designed as a first-class surface rather
than an inverted light theme, and a switch the user can find without
going through Settings.

**Source repos.**

- Mobbin dark mode screens: Binance iOS ("Switching to Dark Mode"
 flow), Coinbase iOS ("Switching to Dark Mode"), Glow iOS
 ("Switching to Dark Mode"): three separate wallets, each with a
 dedicated flow for the switch itself, not just a toggle buried in
 a list.
- Uiland screen-type counts: dark mode is a named screen type in
 the recovered inventories: Phantom 8 dark-mode screens, Coinbase
 Wallet 12, with matching palettes recorded per screen (Phantom
 dark screens around #202020; Coinbase Wallet dark screens around
 #0a0b0d and #0b0c0e).
- Krypton DEX wallet, Atasie Esther, 2022:
 <https://tassyomah.medium.com/ux-case-study-for-a-decentralized-exchange-mobile-wallet-krypton-d1d88be0ddf6>
 users asked for both light and dark themes; the design uses calm
 green with elegant black.
- Impact crypto platform branding, Eftakher Alam, 2018:
 <https://medium.muz.li/impact-a-crypto-platform-ui-ux-branding-case-study-3c7d33ab0eca>
 dark blue chosen as the primary colour because blue signals
 trust, loyalty and confidence; rounded logo corners chosen to read
 as friendly and soft rather than sharp.
- MetaMask redesign, Victoria Bona-Egun, 2022:
 <https://medium.com/@veetoriaaa/metamask-wallet-app-ux-ui-redesign-case-study-ef3cfc836711>
 dark mode listed among the missing features the redesign adds,
 alongside better hierarchy and a bottom nav.

**Components.**

- Theme switch (light, dark, system) reachable from the account
 panel as well as Settings.
- Dark palette with its own surface colours, not an inversion:
 background near #0a0b0d or #202020, cards one step lighter, text
 at full contrast, accent colours checked against the dark
 background.
- Theme preview (a small mock of the home screen in each theme)
 on the switch screen, so the user sees the result before
 committing.

**Layout.** The switch screen shows the three options with a live
preview of each. The choice applies at once across the whole wallet,
including modals and the lock screen, with no screen left in the
old theme.

**Interaction notes.**

- The switch applies immediately with no reload and no confirmation
 dialog.
- The system option follows the operating system setting and
 updates when the system changes.
- Chart colours, status colours and error colours are checked
 separately in each theme; red for errors and green for received
 amounts must read clearly on both backgrounds.

**What to copy.** Dedicated switch flow with previews; dark palette
designed, not inverted; switch reachable from the account panel;
system option that follows the OS.

**What to adapt.** Bawa's accent colours must be checked for
contrast on both themes; an accent that reads well on light can
fail on dark. Brand moments (for example the Confetti celebration
in T19) need a dark variant too.

**Failure modes.**

- Dark mode as an inverted light theme: washed-out surfaces, grey
 text on grey cards, charts that lose their meaning.
- Toggle buried in Settings with no preview: users cannot find it
 or cannot tell what it will do.
- Mixed themes: a modal or lock screen left in the old theme breaks
 trust in the whole switch.

#### Screenshots

![Exodus portfolio dark desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/exodus-portfolio-dark-desktop.png)

*Exodus dark portfolio donut with top action icons in a marketing hero. Source: Exodus desktop site, desktop capture.*

![DeFi markets dark desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/defi-markets-dark-desktop.png)

*Dribbble DeFi dashboard concept with dark Markets view and an asset table with supply and borrow APY. Source: Dribbble concept, not a live product shot.*

![Phantom dark home](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/phantom-home-dark.png)

*Phantom dark home with large fiat total, delta pill, Cash row, token rows and Perps cards. Source: Mobbin wallet-balance gallery.*

![Phantom import accounts dark](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/phantom-import-accounts-dark.png)

*Dark-theme Import Accounts with two accounts and per-chain activity ages. Source: Uiland dark-mode flow; shows no theme switch, use as dark-theme evidence only.*

![Swap interface light mode](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/swap-interface-light-mode.png)

*Clean light-mode swap card with From and To amounts, balances, MAX and gas fee row. Source: Dribbble swap interface design.*

### T25. Help, support and in-app guidance

**What it is.** The help that lives inside the wallet: a help centre
reachable from where the problem happens, tooltips that explain a
term at the moment it appears, and error and empty states that tell
the user what to do next instead of what went wrong in technical
terms.

**Source repos.**

- Exodus help and support flow and Rainbow help-and-support flow on
 Uiland: named flows in the recovered inventories (Exodus 20 flows,
 Rainbow 27 flows), with Help and Support as a screen type in the
 Exodus inventory (8 screens).
- MetaMask for grandma, Meri Sargsyan, 2025:
 <https://medium.com/uxcentury/why-i-redesigned-metamask-for-my-grandma-and-what-it-taught-me-about-cryptos-ux-problem-2bdad306ebfc>
 a help button that actually helps: built-in chat with real
 humans, not just FAQs.
- Krypton DEX wallet, Atasie Esther, 2022:
 <https://tassyomah.medium.com/ux-case-study-for-a-decentralized-exchange-mobile-wallet-krypton-d1d88be0ddf6>
 tooltips at every step of the flow; a "How does this work" modal
 for importing a wallet; five blockchain UX principles, including
 communication and exposure.
- DeFi Design Tips Vol. 12, Jon Crabb, 2022:
 <https://medium.com/@JonCrabb/defi-design-tips-vol-12-8600f4374714>
 contextual help and insights: Idle Finance explains its yield
 strategy with an animation in the middle of the page, because most
 dApps have almost no explanatory text and users land with no idea
 what they are meant to do.
- DeFi Design Tips Vol. 11, Jon Crabb, 2022:
 <https://medium.com/@JonCrabb/defi-design-tips-vol-11-d04bf6d21df9>
 embedded video tutorials on hover (TransferTo), one step beyond
 a standard tooltip.
- Error and empty states, Tobiloba Odu, 2024:
 <https://medium.com/design-bootcamp/error-empty-states-the-unsung-heroes-of-ux-design-dcb99d99cc2b>
 empty states as a first-run opportunity with a clear message and
 a call to action (Dropbox Paper, Vimeo); error states with clear
 messaging and a path to resolution; loading states with
 informative messages (Slack) instead of a bare spinner.
- BimaPe wallet redesign, Jeevanshu Narang, 2021:
 <https://uxplanet.org/bimape-wallet-redesign-ui-ux-case-study-17c8e9203d>
 information buttons changed from pop-ups to hover tooltips to
 save clicks and time; illustrations used as signifiers and visual
 anchors so users can skim.
- BuyCoins unsolicited case study, Uchenna Uduma, 2021:
 <https://medium.com/design-bootcamp/buycoins-an-unsolicited-ux-case-study-1528df96bc02>
 the negative example: too much text where modals or help
 bubbles would do, an error message with no distinguishing Close
 action, no back button anywhere, a notification bubble with no
 bell icon.

**Components.**

- Help entry point on every complex screen (a "?" that opens help
 for that screen, not the help home page).
- Tooltip (one or two lines, plain words) on any term a new user
 will not know: gas, slippage, allowance, slashing.
- "How does this work" modal for multi-step flows (import, bridge,
 stake).
- Empty state with a message and a call to action (first asset
 list, first activity list, first NFT list).
- Error state with what happened, what it means for the user's
 funds, and what to try next.
- Loading state with an informative message, not a bare spinner.

**Layout.** Help opens as a sheet over the current screen, so the
user does not lose their place. Tooltips appear beside the term
they explain. Empty states sit where the content will appear, with
the call to action in the same spot as the first item will be.

**Interaction notes.**

- Help content is written for the screen it opens from; generic
 help home pages are a last resort, not the first stop.
- Tooltips dismiss with one tap anywhere and never block the
 primary action.
- Error states always name the next step (retry, change a setting,
 contact support) and always state whether funds moved.

**What to copy.** Contextual help entry points; tooltips on jargon;
"How does this work" modals; empty states with a call to action;
error states with funds status and a next step; informative loading
messages.

**What to adapt.** Real-human chat is a staffing decision, not a UI
decision; if Bawa cannot staff it, the help button must say what
hours it is answered and what happens outside them, rather than
pretending to be live. Video tutorials need captions and a text
alternative.

**Failure modes.**

- Help as a link to an external FAQ that opens in a browser: the
 user loses their place in the flow.
- Cryptic error text ("Error 404", "reverted", "out of gas") with
 no next step: users cannot act and lose trust.
- Bare spinner on a slow action: users assume the wallet is broken
 and close it mid-action.

#### Screenshots

![Trust Wallet store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-store-strip-1920.png)

*Trust Wallet Play listing strip with home total, cross-chain swap, Buy, staking and an address-poisoning warning frame. Source: Trust Wallet Google Play listing.*

![1inch store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/1inch-store-strip-1920.png)

*1inch Play listing strip with home total, cross-chain swap, DeFi positions and a scam-protection frame. Source: 1inch Google Play listing.*

### T26. Human-readable activity

**What it is.** The activity list as a readable record of what the
user did with their money: each row answers what happened, who was
involved, how much it was in real money, and whether it worked. Raw
addresses, hex data and block numbers are detail-view material, not
list material.

**Source repos.**

- Bitcoin Design Guide, activity:
 <https://bitcoin.design/guide/daily-spending-wallet/activity/>:
 a minimal list avoids technical details; annotated lists show
 descriptions, tags and contacts; received amounts in green with a
 plus sign (red stays reserved for errors, and the sign helps
 colour-blind users); fallback icons show direction and status;
 micropayments grouped automatically so the list stays readable;
 search, filter and export; spending-category views built from
 tags; status display with clear error messages and a remedy;
 recipient shown as a person or business where possible, with
 generated icons as a fallback.
- Human-readable activity, Mostafa Esmaeili, 2026:
 <https://medium.muz.li/lost-in-transactions-designing-a-human-readable-activity-for-crypto-wallet-63e6d9826fc6>
 intent classification across 17 transaction types, with status
 checked first (a failed transaction always overrides the label);
 address resolution in four tiers; sentence templates per type;
 failed transactions explained in plain words including the fact
 that the gas fee was charged; approvals translated with limit and
 revoke link; when confidence is low the honest label is "Contract
 interaction", never a guessed intent.
- GhostPay simulation wallet, Alex Huang, 2019:
 <https://blog.prototypr.io/gamify-the-unfamiliar-a-ux-case-study-of-cryptocurrency-ef7953eb7adb>
 user feedback moved the transaction history to a direct link
 from the wallet management page, instead of a layer behind the
 information page.
- A Checklist for DeFi Design, Jon Crabb, 2023:
 <https://medium.com/@JonCrabb/a-checklist-for-defi-ux-best-practice-ce62f5775770>
 show Active Positions or My Vaults in a clear and obvious way;
 filter positions by size, chain, interest and risk; deposited
 amounts in a different colour for scanning; earnings in USD as
 well as token values; weekly and monthly earnings visible.
- Heuristic competitive analysis, Stephanie O. Chan, 2024:
 <https://medium.com/design-bootcamp/ux-competitive-analysis-for-crypto-in-terms-of-heuristic-usability-3d2e638d643b>
 Bake DeFi: an OTP failure offered an alternative way at once
 (fail-safe design); dYdX: a warning icon beside the wallet address
 with a message and a call to action when the connected wallet had
 an issue; Nexo: market highlights above the fold with just enough
 information to engage.

**Components.**

- Activity row: intent sentence ("Sent 0.05 BTC to Sara"), fiat
 amount, status icon, time in plain words ("Tuesday, 4:20 pm").
- Contact name resolution (names from T13 and T21, never a bare
 address as the row label).
- Status treatment: completed rows need no badge; failed rows get
 a plain-words explanation and the gas fee note; pending rows show
 live status.
- Micropayment grouping (repeated small payments collapsed into
 one expandable row).
- Search, filter (by type, chain, contact, status) and export.
- Tag and note affordance on each row, offered at send and receive
 time when the context is fresh.
- Detail view: full data, approval limit and revoke link where
 relevant, raw data behind a "technical details" disclosure.

**Layout.** One row per event, newest first, with the intent
sentence as the primary text and the fiat amount right-aligned.
Filters sit above the list and stay visible while scrolling.
Grouped micropayments expand in place. The detail view opens as a
sheet, not a new page, so the user returns to the same scroll
position.

**Interaction notes.**

- Tapping a row opens the detail view; tapping the contact name
 opens the contact.
- Labelling is offered at the moment of sending or receiving, when
 the user still remembers what the payment was for.
- Search works on names, tags and notes, not only on addresses.
- Export produces a file the user can hand to an accountant, with
 fiat values included.

**What to copy.** Intent sentence as the row label; name resolution;
failed rows explained in plain words with the gas fee note; honest
"Contract interaction" fallback; micropayment grouping; search,
filter and export; labelling at the moment of the action.

**What to adapt.** Intent classification is per chain and per
protocol; Bawa must classify only what it can decode with
confidence and fall back honestly elsewhere. The 17-type list from
the case study is a starting point, not a fixed set: Bawa's chains
decide its own types.

**Failure modes.**

- Raw explorer data as the list: addresses, hashes and block
 numbers the user cannot read (the core finding of both sources).
- Failed transactions hidden: the user cannot reconcile a balance
 change they cannot see.
- Guessed intent labels: a wrong label destroys trust faster than
 an honest "Contract interaction".
- Labelling offered only long after the fact: users no longer
 remember what a payment was for.

#### Screenshots

![Trust Wallet store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/trust-store-strip-1920.png)

*Trust Wallet Play listing strip with home total, cross-chain swap, Buy, staking and an address-poisoning warning frame. Source: Trust Wallet Google Play listing.*

![Phantom store strip](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/phantom-store-strip-1920.png)

*Phantom Play listing strip with Discover and trending tokens, Buy keypad, positions chart and token-chat frames. Source: Phantom Google Play listing.*

![Coinbase transactions empty](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/coinbase-transactions-empty.png)

*Coinbase Transactions empty state with bottom nav. Source: Uiland transaction-history flow; small phone frame.*

![Transaction history](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/transaction-history.png)

*Clean Transaction History with search, filter and export icons and date-grouped rows. Source: Dribbble transaction history design. Pattern 19. (Pattern 19).*

### T27. Recovery, backup and passkeys

**What it is.** The screens that protect the user from losing access:
backup at setup, recovery when a device is lost, and sign-in that
does not depend on the user memorising twelve random words. The
tone is calm and prepared, not alarming.

**Source repos.**

- Seedless self-custodial wallet with passkey, Mostafa Esmaeili,
 2026:
 <https://medium.muz.li/how-we-built-a-seedless-self-custodial-crypto-wallet-using-passkey-371cf03e4c6f>
 the 12-word seed phrase is the single highest-anxiety,
 highest-dropout point in onboarding; passkeys (FIDO2/WebAuthn)
 keep the private key in the device Secure Enclave, never
 exportable, and origin-bound so phishing cannot reuse them;
 account abstraction (ERC-4337) makes the wallet a smart contract
 with several valid signers; recovery uses "introduce accounts"
 (email, phone, or a secondary passkey) that can authorise a new
 passkey without holding funds; onboarding completes in under 60
 seconds.
- Krypton DEX wallet, Atasie Esther, 2022:
 <https://tassyomah.medium.com/ux-case-study-for-a-decentralized-exchange-mobile-wallet-krypton-d1d88be0ddf6>
 45% of users had lost wallet access because of backup issues;
 55% preferred a cloud backup option; the design adds extra backup
 options and a "How does this work" modal for import.
- Bitcoin Design Guide, first use and backup:
 <https://bitcoin.design/guide/daily-spending-wallet/first-use/>:
 cloud backup offered beside manual backup for small amounts;
 frequent backups matter for lightning wallets because channel
 states change; security reminders appear on the home screen once
 funds arrive if backup is not set up; a discrete reminder when
 the risk is low, a full screen when it is high.
- Security, trust and usability, roobinium, 2026:
 <https://medium.com/@roobinium/ux-design-for-crypto-wallets-security-trust-and-usability-c58592e1a150>
 recovery UX is where most wallets fail; explain recovery
 options early, not after something goes wrong; use calm language,
 clear steps and reassurance without false promises; onboarding
 sets the security tone by stating what the wallet does, what it
 does not do, and what the user is responsible for.
- Web3 UX: wallets, Basak Ugur Onem, 2024:
 <https://medium.com/@basakonem/web3-ux-2-wallets-d060eb5cdc71>
 seed phrase management: state its importance plainly, include
 a confirmation step where the user re-enters the phrase; backup
 steps for software, hardware and paper wallets; authentication by
 password, PIN or biometrics instead of entering the private key
 each time.

**Components.**

- Backup choice screen (automatic cloud backup, manual phrase
 backup, or both) with the trade-off of each stated in plain words.
- Recovery phrase display (twelve words, numbered, with a
 write-it-down prompt and a verification step where the user
 re-enters the words in order).
- Passkey setup screen (one tap, Face ID or fingerprint, with a
 plain-words explanation of what a passkey is and where it lives).
- Recovery contacts screen (introduce accounts: email, phone, or
 secondary passkey, each verified at setup).
- Home-screen backup reminder (discrete banner when the risk is
 low, full prompt when a large deposit lands without backup).
- Recovery flow (step-by-step, calm language, clear statement of
 what will happen at each step and how long it takes).

**Layout.** Backup is part of onboarding, not a Settings item found
later. The reminder lives on the home screen until backup is done,
then disappears for good. Recovery opens as its own flow with a
progress indicator, and every step states what happens next.

**Interaction notes.**

- The phrase is shown once, with a warning that screenshots and
 notes apps are unsafe storage; verification asks the user to
 re-enter the words, which catches copying mistakes.
- Passkey setup explains in one line that the key never leaves the
 device and cannot be phished, then gets out of the way.
- Recovery states its safety window up front (actions logged,
 reversible within the window) so the user is not afraid to start
 it.
- A large deposit without backup triggers the full reminder; a
 small balance triggers only the discrete banner.

**What to copy.** Backup choice with trade-offs stated; phrase
verification by re-entry; passkey setup in one tap with a one-line
explanation; recovery explained early in calm language; reminders
that scale with the amount at risk.

**What to adapt.** Passkeys and account abstraction are
per-chain capabilities; Bawa must show the passkey path only on
chains that support it and keep the phrase path where they do not.
Cloud backup is a custody decision as much as a UX one; the screen
must say who holds the encrypted backup and how it is protected.

**Failure modes.**

- Backup offered only in Settings after onboarding: users skip it
 and lose access (45% in the Krypton study).
- Phrase shown with no verification step: copying mistakes surface
 only at recovery time, when it is too late.
- Recovery explained only after loss: the user is already stressed
 and cannot follow complex steps.
- Passkey presented as magic with no explanation: users do not
 trust what they do not understand, and abandon setup.

#### Screenshots

![Solflare welcome and recovery desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/solflare-welcome-recovery-desktop.png)

*Solflare docs page with the real welcome screen and wallet connection choices. Source: Solflare docs, desktop capture.*

![Seed phrase onboarding](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/seed-phrase-onboarding-kairos.png)

*Kairos seed-phrase onboarding with splash and Secure Seed Phrase screen. Source: Dribbble onboarding flow design.*

![OKX create wallet backup](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/okx-create-wallet-backup.png)

*OKX create-wallet screen with empty wallet, backup prompt and Google Drive versus manual backup. Source: Pageflows OKX capture.*

### Recovered gallery evidence (2026-12-07)

The deep research left 97 gallery URLs unscraped when its crawl pool
ran out. A direct-read pass on 2026-12-07 recovered 69 of them at
least in part. The evidence below is folded into T19 to T27 above;
this note records the inventories so a builder can open the galleries
and check a screen directly.

**Uiland (49 of 49 read; screenshots sit behind a sign-in wall, so
the recovery is metadata: page titles, flow names, screen-type
counts, UI element counts, and colour palettes).** Flow inventories:
Exodus 326 screens in 20 flows, Rainbow 349 screens in 27 flows,
Coinbase Wallet 247 screens in 10 flows, Phantom 349 screens in 2
flows. Screen-type counts per app were recovered in full; the largest
counts are Phantom Transfer send money 62, Confirmation 20, Add
create 18; Exodus Transfer send money 34, Charts 31, Pricing 31;
Coinbase Wallet Settings preferences 31, Empty state 25, Browse
discover 24. Single screens were read title by title (27 screens);
page titles are the reliable label, since the research file's own
labels are wrong in places (for example the screen labelled
"loading" is actually Upload and Download, and the one labelled
"dark-mode" is actually Bookmarks and Collections). Notable
single screens: Phantom Add and Create, Confetti, Upload and
Download, Bookmarks and Collections, Transfer and Send Money,
Guided Tour and Tutorial; Exodus Guided Tour and Tutorial in the
Adding funds flow, Pricing in the Buying a crypto asset flow,
Loading in Onboarding, Charts in the Sending a crypto token flow;
Coinbase Wallet Loading, Browse and Discover, Welcome and Get
Started, Settings and Preferences, Empty State, Home, Share, Dark
Mode in Onboarding, Shop and Storefront, Splash. Entry point:
<https://uiland.design/screens/phantom/screens/4babd313-047e-4cda-a27a-12494be0a2bb/screen-type/transfer-send-money>

**Behance (9 of 9 read).** The FlowPay self-custody wallet case
study is the richest single recovery: send USDT on TRON without
owning TRX, four-screen send flow, one signature, and trust patterns
against "free gas" scams and address poisoning:
<https://www.behance.net/gallery/258418495/FlowPay-Self-Custody-Crypto-Wallet-UIUX-Case-Study>
The other eight are search listings with more than 10,000 results
each; the most appreciated projects are Vare Wallet (2,220
appreciations, 32,995 views), Casper Cards (1,779), Aether (940),
Crypto wallet and Mobile app (785), Unio (512), TrustBit (427),
Web3 Crypto Wallet Mobile App UI/UX Design Case Study (371), and
Crypto Trading App and Fintech Wallet App Case Study (369). Also
noted: STON.fi DEX redesign, Lumio (the online half of a cold
wallet), Yollet, PULZ, NeutronX, Konuect and Spendly (multi-currency
wallets), Frentix, and a Crypto Wallet landing page and mobile app
(858 appreciations).

**Dribbble (2 of 30 read; 11 returned an empty body with HTTP 202,
17 further shots were not attempted after that failure mode was
established on 11 attempts).** The two recovered searches are stale
cached crawls: `web3-wallet` (crawled 2025-02-25, 24 shots including
Casper Cards token page, landing and animation, Crypto Wallet Mobile
App UI Screens by Andrii Boichuk, Dao1 dashboard, Crypto Dashboard
DEX Swap) and tag `crypto-wallet-app` (crawled 2025-04-27, 24 shots
including Nixtio, Ronas IT, QClay, Arafat Mahfuz Trust Wallet,
Rainbow and Revolut screens, blockfy AI investing home, withdraw,
transaction and roboadvisor screens). Entry points:
<https://dribbble.com/search/web3-wallet> and
<https://dribbble.com/tags/crypto-wallet-app>

**Mobbin (9 of 9 read; app, screen type, one-line description and
flow tag each).** Family iOS Action Option screen; Binance iOS Dark
Mode; Crypto.com iOS Logging In:
<https://mobbin.com/explore/screens/843c27e0-39f9-473f-b625-61fbc7a4fd7f>
Solflare iOS Wallet Updated Balance (after a purchase); Coinbase
Wallet iOS Logging In; Coinbase iOS Dark Mode; Vivid iOS Crypto
detail (buy, swap, and transactions options); OKX iOS Total Value
Homepage (estimated total value with crypto prices and a Jumpstart
promotion); Glow iOS Dark Mode. Family wallet creation:
<https://mobbin.com/explore/screens/1977c843-1b18-4452-bae7-24b1e2fcf2b2>
Coinbase Wallet receive:
<https://mobbin.com/explore/screens/67ea184a-82aa-4783-85d5-0ba7144d44ce>

**Still unrecovered.** 17 Dribbble shot pages (IDs 27763859,
26956152, 26353521, 27359818, 27578947, 27458825, 27895694, 27804211,
27722011, 27902298, 27869110, 25659322, 27586724, 26163251, 27048791,
26480962, 27259816) were not attempted after 11 Dribbble reads
returned an empty body with HTTP 202; 11 Dribbble reads failed that
way (7 shots and 4 searches). Two Medium items could not be read:
the crypto platform accessibility article on UX Planet (page removed,
HTTP 404) and the Web3 UX Handbook Reddit thread (reddit.com is
blocked by the fetch policy). The bitcoin.design guide pages, all 14
attempted, were read in full and are cited in T19 to T27.

The next section catalogues all twenty verified repositories in one
table, with licences, stacks, and what each one is good for.

### Screenshot gallery

Seventy-one screenshots from the deep wallet UI research of 2026-12-04 sit on
the `templates` branch under docs/wallet-ui-templates/screenshots/ and are
linked from the template sections
above: 195 links in total, since one shot is linked under every template it
illustrates. Counts per template: T1 34, T2 10, T3 13, T4 4, T5 17, T6 6, T7 1, T8 11, T9 15, T10 6, T11 15, T12 7, T13 2, T14 1, T15 4, T16 5, T17 1, T18 2, T19 0, T20 3, T21 7, T22 7, T23 10, T24 5, T25 2, T26 4, T27 3.

What the shots are: live wallet screens, Play listing strips, Mobbin and Uiland
gallery flows, and design concepts, curated from 1,034 research captures. What
they are not: the six UX-lane shots are redesign concepts and portfolio pieces
(Behance and Dribbble), not live wallet screenshots, and each of their captions
says so. The Rabby simulation shot is a docs page whose simulation UI sits below
the fold, so only a video thumbnail shows in the capture. The Dribbble search
grids have a cookie banner on one tile. The two Phantom import-accounts shots
are a light and dark pair of the same flow. The Rainbow home-empty shot is a
video thumbnail of the home screen, not a restore step.

Numbering note: the curation lanes numbered the eight existing screens Send T2,
Receive T3, Swap T4, Token detail T5, Settings T6, Onboarding T7, Activity T8.
This doc numbers them Token detail T2, Send T3, Receive T4, Swap T5, Activity T6,
Settings T7, Onboarding T8. The links below follow this doc's numbering, so a
send shot sits under T3 here. T1 and T9 to T27 are the same in both.

Two gaps stay open. T19 Guided tour and practice mode has no screenshot: no
usable tour shot was found in any lane. The Zerion loading skeleton below
illustrates Pattern 18 only and is linked under no template:

![Zerion loading skeleton desktop](https://github.com/Pr3eve6ti2o/bawa/blob/templates/docs/wallet-ui-templates/screenshots/zerion-loading-skeleton-desktop.png)

*Zerion portfolio captured mid-load, with skeleton bars matching the final layout. Source: Zerion web app, desktop capture. (Pattern 18.)*

## 4. Repo catalogue

Every repository below was verified on 2026-12-06: its page was opened,
its README read, and its licence, stars, and stack recorded. Stars are
as of that date and will have moved since; they are a rough popularity
signal, not a quality verdict. "Use for" names the template(s) each
repository feeds.

| Repository | Licence | Stars | Stack | Use for |
| --- | --- | --- | --- | --- |
| [RainbowKit](https://github.com/rainbow-me/rainbowkit) | MIT | 2,836 | React, wagmi, viem | T12, T16 — ConnectButton, account modal, chain modal, themes |
| [OnchainKit](https://github.com/coinbase/onchainkit) | MIT — ARCHIVED, DEPRECATED, reference only | 1,043 | React 19, Node 20+ | T10, T17 — Wallet, Swap, NFT card, Identity, WalletIsland |
| [Trezor Suite](https://github.com/trezor/trezor-suite) | NOASSERTION (T-RSL source-available, not open source) | 1,101 | TypeScript, Yarn, Nx; web + Electron + React Native | T14, T15, T18 — Suite web/desktop, @trezor/connect v10 |
| [Ledger Live](https://github.com/LedgerHQ/ledger-live) | MIT (most projects) | 637 | TypeScript, pnpm, Nx; Electron + React Native | T9, T14 — Earn section, 150+ packages, Lumen design system |
| [Uniswap interface](https://github.com/uniswap/interface) | GPL-3.0 | 5,543 | TypeScript, Bun; apps + shared packages | T5, T11 — swap anatomy, shared UI packages |
| [Scaffold-ETH 2](https://github.com/scaffold-eth/scaffold-eth-2) | MIT | 2,069 | Next.js, RainbowKit, wagmi, viem, Foundry/Hardhat | T16 — AI-ready scaffold, burner wallet, custom hooks |
| [LI.FI Widget](https://github.com/lifinance/widget) | Apache-2.0 | 210 | TypeScript, React/Next/Vue/Svelte; provider packages | T5, T11 — swap/bridge widget, compact/wide/drawer variants |
| [wagmi](https://github.com/wevm/wagmi) | MIT | 6,772 | TypeScript, viem, TanStack Query | T16 — 40+ React hooks, connectors, CLI codegen |
| [BlueWallet](https://github.com/BlueWallet/BlueWallet) | MIT | 3,371 | React Native, Electrum | T3, T13, T15 — Bitcoin + Lightning screens, coin control |
| [Safe{Wallet}](https://github.com/safe-global/safe-wallet-monorepo) | GPL-3.0 | 603 | Next.js, Expo/RN, Redux, Yarn 4 | T18 — multisig propose/confirm/execute |
| [Bitcoin Design Guide](https://github.com/BitcoinDesign/Guide) | NOASSERTION (guide content CC BY 4.0) | 491 | Jekyll site, no app code | T18 — Daily spending / Savings / Shared wallet design guide |
| [web3uikit](https://github.com/web3ui/web3uikit) | MIT | 1,777 | React 18, TypeScript, styled-components | T2, T10 — core components (Button, Card, CryptoCards, Table, Modal) |
| [ConnectKit](https://github.com/family/connectkit) | BSD-2-Clause | 1,075 | React, wagmi, viem | T16 — ConnectKitButton, themes, SIWE example |
| [Reown AppKit](https://github.com/reown-com/appkit) | NOASSERTION (Community Licence, commercial thresholds) | 5,459 | TypeScript, all major frameworks | T11, T16 — swaps, on-ramp, smart accounts, email/social login |
| [Unstoppable Wallet Android](https://github.com/horizontalsystems/unstoppable-wallet-android) | MIT | 1,278 | Kotlin, Gradle | T9, T10, T12, T14 — multi-chain wallet, per-chain modules |
| [Cake Wallet](https://github.com/cake-tech/cake_wallet) | MIT | 2,058 | Flutter, Dart | T9, T11, T13 — buy/sell, address book, send templates |
| [Solana ConnectorKit](https://github.com/solana-foundation/connectorkit) | MIT | 70 | TypeScript, Wallet Standard | T16 — Solana connect, headless + React, devtools |
| [MetaMask extension](https://github.com/MetaMask/metamask-extension) | NOASSERTION (custom licence) | 13,303 | TypeScript, Yarn, Webpack | T12, T15, T16 — unlock, network switch, signing (structure only) |
| [shadcn/ui](https://github.com/shadcn-ui/ui) | MIT | 130,081 | React, Tailwind v4, Radix / Base UI | All — copy-paste components for every template |
| [Wyllet](https://github.com/wyllet/wyllet) | MIT — young repo (2 stars, 21 commits) | 2 | React, wagmi v3, viem | T12, T16, T17 — Wallet Island, Networks tab, SIWE, ConnectGate |

**Checked and excluded.** These were opened or searched and deliberately
left out; do not add them without re-verifying.

| Repository | Reason excluded |
| --- | --- |
| [chainapsis/keplr-wallet](https://github.com/chainapsis/keplr-wallet) | Repo page returns HTTP 404; the wallet repository is gone (confirmed 2026-12-06, and reported gone since 2026-09-16). Other Keplr code (chain registry, blocklist) is public but is not the wallet. |
| 1claw wallet-react | Drop-in React wallet UI, but requires a 1Claw account on a Pro plan or higher — commercial, not open. |
| BitOpenCode V3 Telegram Mini App template | React + TON Connect, but TON-only and Telegram Mini App only — marginal for the Bawa web wallet. |
| vite-react-dapp-template | Vite + React + ethers v6 + Mantine, but a generic dApp template, not wallet-specific. |
| gelato-wallet-ui | React 19 smart-wallet UI library (WalletCard, ActivityLog, GasEstimationModal), but no repository URL was established — unverifiable. |

**How to pick.** Building a connect flow: start with RainbowKit or
ConnectKit on wagmi (T16). Building a swap or buy flow: start with the
LI.FI widget or the Uniswap swap anatomy (T5, T11). Building the base
components for every screen: start with shadcn/ui (all templates).
Learning from a complete wallet: read Safe{Wallet} for multisig (T18),
Unstoppable or Cake Wallet for multi-chain structure (T12), and
BlueWallet for Bitcoin-specific screens (T3, T13, T15). The next section
gives the shared tokens that keep screens built from different sources
looking like one wallet.

## 5. Shared design tokens and rules

These tokens come from the Dec 4 deep research (§3) and the web
templates file. Apply them to every template in §2 and §3, whichever
repository it came from.

| Token / rule | Value | Source |
| --- | --- | --- |
| Fiat total | 32–40px, tabular numerals (digits do not jitter on price ticks) | Deep research §1.1, §3 |
| Token rows | 16px type on an 8pt spacing grid | Deep research §1.1, §3 |
| 24h change | Quiet 13px coloured text, not pills; filled badges reserved for the portfolio total only | Deep research §1.1 |
| Contrast | Body text minimum 4.5:1 in both themes | Deep research §3 |
| Gain / loss | Never colour alone: an arrow or sign next to every delta (~8% of men have red-green deficiency) | Deep research §3 |
| Themes | Dark mode by default is now a selling point; both themes must pass 4.5:1 | Deep research §3 |
| Section headers | Tappable chevrons ("Tokens >", "Perps >") | Deep research §3 |
| Brand colours observed | Phantom lavender `#9C8EDF…#A296E1`; Coinbase Wallet near-black `#0A0B0D…`; Bitget cyan `#00F0FF` on navy `#001F29` | Deep research §3 |
| Long names / big numbers | A balance such as 1,284,903.552 tokens must truncate or scale without breaking the row; minimum font scale plus tooltip on press | Deep research §1.1 |
| Locale | Decimal commas and right-to-left text change every amount field's width; test with both | Deep research §1.1 |

**Rules that apply to every screen.**

- Every list row needs its failure states drawn: token rows have six
 states (default, loading, stale price, hidden balance, zero balance,
 unsupported network); activity rows have four (pending, confirmed,
 failed, replaced). Most kits draw only the happy path; Bawa draws all
 of them (pattern 18, §6).
- Loading is part of the design: a skeleton matching the final text
 width (no layout shift) plus a stale-price marker when prices are
 late.
- Errors teach: a distinct message per error type, plus a retry that
 does not reset the form (pattern 26, §6).

The next section maps the ten ranked patterns from the deep research
onto the templates they feed, so no pattern is left without a home.

## 6. Ranked patterns 17–26, mapped to templates

The first research round produced patterns 1–16; the Dec 4 deep research
confirmed all of them and added patterns 17–26. Each pattern below names
the template that implements it. Patterns 1–16 already live in the web
templates file (T1–T8); they are not repeated here.

| Pattern | What it says | Template |
| --- | --- | --- |
| 17 | Transaction preview / simulation before signing (Rabby). Show what the action will do before the user signs. The strongest send-screen differentiator found. Bawa's pre-send simulation (G-02) is the matching proposal. | T3, T16 |
| 18 | Every list row needs its failure states drawn. Token rows: 6 states. Activity rows: 4 states. Empty states with a clear next action. | All (§5) |
| 19 | Activity screen: 4 activity states + gas history view + CSV export on the screen. Internal transfers must appear (MetaMask's real user confusion is that they do not). | T6, T17 |
| 20 | Staking: earning estimator as the hero element; risks beside rewards; Earn as a first-class tab. | T9 |
| 21 | Swap: searchable bottom-sheet token selector with per-token balances; bookmarks/collections inside the swap flow (Rainbow). Token selection is where swap flows lose users. | T5, T11 |
| 22 | Settings: security checklist leads; privacy as explained toggles; token approvals surfaced. Settings reads as a safety checklist, not a dumping ground. | T7, T15 |
| 23 | Activation: "one number, one action" home; guided first action for the empty $0 wallet. A fresh wallet must never sit at $0.00 with nothing to do. | T1, T8 |
| 24 | Onboarding copy rules: name the job before the term; state the consequence plainly ("Anyone who has these words can take your funds"); tell users *where* ("write them on paper"); fees in local currency first; signing split into three plain categories. | T8, T16 |
| 25 | Connect / signing: connect is a task (why + what the signature does); network before signature (CTA disabled until it matches); signing without hex terror (spend cap = this action's amount, never unlimited). | T16 |
| 26 | Errors that teach: distinct message per error type + a retry that doesn't reset the form. Applies to send, swap, connect, and onboarding alike. | All (§5) |

The next section lists the licence and reuse warnings that decide
whether a repository's code may be copied at all.

## 7. Licence and reuse warnings

Read this section before copying code from any repository in §4.
"Open on GitHub" does not mean "free to reuse".

- **OnchainKit is archived and deprecated.** Its README says it is
 deprecated and no longer maintained, and directs new projects to
 wagmi and viem. Use it as a reference for component shapes (T10,
 T17) only. Do not build on it.
- **Reown AppKit is under a Community Licence, not an open-source
 licence.** Non-commercial use is permitted; commercial use is
 subject to RPC and monthly-active-user thresholds, mandatory
 connection to Reown's proprietary infrastructure, redistribution
 and attribution obligations, and binding arbitration. Read
 `LICENSE.md` in the repository before any use.
- **MetaMask extension, Trezor Suite, and the Bitcoin Design Guide
 report NOASSERTION on GitHub.** MetaMask's licence is custom —
 read its `LICENSE` file before any commercial use. Trezor Suite is
 under the T-RSL source-available licence, not a standard
 open-source licence. The Guide's content is CC BY 4.0, but the
 repository itself reports NOASSERTION — check its `LICENSE*` files.
- **Safe{Wallet} and Uniswap interface are GPL-3.0.** Code copied
 from them into Bawa carries copyleft obligations. Copy their
 patterns and structure; do not copy their code without a licence
 check.
- **web3uikit's web3 package depends on Moralis.** Moralis servers
 are deprecated and the package needs a self-hosted server. The
 `@web3uikit/core` and `@web3uikit/icons` packages are unaffected,
 but the `@web3uikit/web3` package (ConnectButton, NFT) is legacy.
- **Wyllet and Solana ConnectorKit are young.** Wyllet has 2 stars
 and 21 commits (created 2026-10-07); ConnectorKit has 70 stars and
 128 commits (created 2025-09-17). Both are MIT and well documented,
 but copy their patterns before depending on them.
- **Keplr's wallet repository is gone.** It returns HTTP 404. Do not
 link to it or build from it.

The final section says what happens next with this page.

## 8. What to do next

- **Integration lane:** link this page from the docs index and from
 the screens it extends (T1–T8 in the web templates file). This page
 edits no existing file; linking is the integration lane's job.
- **Builder picking up a template:** open the source repositories
 named in that template, read the component folders it names, build
 per the skeleton, and check the result against §5 and the template's
 failure modes.
- **Builder picking up a pattern:** use the mapping in §6 to find the
 template that implements it, then build the template.
- **What this page does not cover.** Mobile-native and desktop-native patterns beyond the references named in §3.

Recovery pass 2026-12-07: of the 97 truly unscraped gallery URLs (the deep
 report said 98, but one was already scraped), 69 were recovered at
 least in part and are folded into T19 to T27 and the recovered
 gallery evidence note at the end of §3; 11 Dribbble reads failed
 with an empty body (HTTP 202) and 17 further Dribbble shots were
 not attempted after that failure mode was established. Of the 57
 blocked Medium items, 55 were recovered and are cited in T19 to
 T27; the crypto platform accessibility article was removed (HTTP
 404) and the Web3 UX Handbook Reddit thread could not be fetched
 (reddit.com blocked by the fetch policy). All 14 bitcoin.design
 guide pages attempted were read in full and are cited in T19 to
 T27.

- **Verification note.** All twenty repositories in §4 were verified
 by opening their GitHub pages and reading their READMEs on
 2026-12-06. No repository, template, or link in this page was
 invented. If a link fails later, the repository may have moved or
 been removed — re-verify before use, as Keplr shows.
