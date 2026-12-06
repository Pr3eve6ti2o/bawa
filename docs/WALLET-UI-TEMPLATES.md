# Wallet UI templates

A reference an AI builder can build wallet UI from. It extends the eight
screen templates in `~/workspace/bawa-wallet-ui-templates/web-templates.md`
(1,238 lines, referred to below as the **web templates file**) with ten new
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
- [4. Repo catalogue](#4-repo-catalogue)
- [5. Shared design tokens and rules](#5-shared-design-tokens-and-rules)
- [6. Ranked patterns 17–26, mapped to templates](#6-ranked-patterns-1726-mapped-to-templates)
- [7. Licence and reuse warnings](#7-licence-and-reuse-warnings)
- [8. What to do next](#8-what-to-do-next)

## Terminology

- **Template.** A named screen or pattern in this page (T1–T18), with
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
- Ledger Live — <https://github.com/LedgerHQ/ledger-live> — the Earn
  section frames staking as "Earn" with a named provider (for example
  Figment validator for NEAR), competitive-rewards copy, trusted
  provider badges, and ownership copy.
- Unstoppable Wallet Android —
  <https://github.com/horizontalsystems/unstoppable-wallet-android> —
  on-chain swaps and analytics sit beside holdings; its per-chain
  `walletkit-chain-*` modules show how to keep staking logic per
  chain.
- Cake Wallet — <https://github.com/cake-tech/cake_wallet> — built-in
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

### T10. NFTs

**What it is.** A screen for viewing, hiding, and managing the NFTs a
wallet holds, across chains, with spam filtering. This template fills
the second thinnest gap the web templates file named: NFTs had only 8
screens in the deep research, the thinnest real coverage of any screen.

**Source repos.**

- OnchainKit — <https://github.com/coinbase/onchainkit> — reference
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

### T11. Buy / Sell (on-ramp and off-ramp)

**What it is.** A screen for buying crypto with fiat money and selling
crypto back to fiat money, inside the wallet. It reuses the swap
anatomy (T5) with a fiat leg, and it is the highlighted action on the
home screen: the deep research found Buy placed near thumb reach on
Coinbase Wallet's home screen.

**Source repos.**

- Reown AppKit — <https://github.com/reown-com/appkit> — on-ramp is a
  named feature, alongside swaps and smart accounts; its SDKs cover
  React, Next, Vue, Svelte, React Native, Flutter, Android, and iOS.
  Licence warning: Community Licence with commercial thresholds
  (see §7).
- LI.FI Widget — <https://github.com/lifinance/widget> — the widget
  covers swaps and bridging; its `compact` / `wide` / `drawer`
  variants show how to fit a buy flow into a small panel, and its
  wallet-management UI shows the connected-account state a buy flow
  needs.
- Cake Wallet — <https://github.com/cake-tech/cake_wallet> — buy with
  credit/debit/bank and sell by bank transfer are built in; the
  receive screen can create donation links and invoices, a pattern
  for labelled payment requests.
- Uniswap interface — <https://github.com/uniswap/interface> — the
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

### T12. Networks and wallets management

**What it is.** A screen for switching networks, adding a custom
network, and managing multiple wallets (accounts) in one place. It is
the screen the network-mismatch error (T3) points to, and the screen
the connect flow (T16) depends on.

**Source repos.**

- Wyllet — <https://github.com/wyllet/wyllet> — the Networks tab is
  an inline chain grid with a live gas price per chain and a
  wrong-network state; chains are defined in code with
  `popularChains`, `customChain()`, and `chainOrder` for the tab
  order. Young repo (2 stars, 21 commits) — copy the pattern, not the
  dependency, until it matures.
- RainbowKit — <https://github.com/rainbow-me/rainbowkit> — the chain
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

### T13. Address book

**What it is.** A screen for saving, naming, and reusing recipient
addresses, so sending (T3) never starts from a pasted hex string.
It is a small screen with an outsized trust effect: a named contact
is far harder to mis-send to than a raw address.

**Source repos.**

- Cake Wallet — <https://github.com/cake-tech/cake_wallet> —
  address book is a named app-wide feature, alongside send templates
  for recurring payments and OpenAlias / Unstoppable Domains / FIO
  handle resolution.
- BlueWallet — <https://github.com/BlueWallet/BlueWallet> — its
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
- Ledger Live — <https://github.com/LedgerHQ/ledger-live> — its
  150+ npm packages include market-data packages; the desktop and
  mobile apps show how alerts and portfolio data share one data layer.
- Trezor Suite — <https://github.com/trezor/trezor-suite> — the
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
- Trezor Suite — <https://github.com/trezor/trezor-suite> — the
  Suite's device pairing and unlock flows show how a lock screen
  behaves when a hardware device is involved; its emulator mode lets
  a builder test without a device.
- BlueWallet — <https://github.com/BlueWallet/BlueWallet> — plausible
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

### T16. Connect wallet and dApp signing

**What it is.** The flow where a website (dApp) asks the wallet to
connect, and then asks it to sign actions. This is pattern 25 from
the deep research: connect is a task, not a brand moment, and signing
must be readable without hex. It is the template Bawa needs for any
dApp interaction, and the one where the worst user losses happen
(unlimited approvals, wrong-network signatures).

**Source repos.**

- RainbowKit — <https://github.com/rainbow-me/rainbowkit> —
  `ConnectButton`, account modal, chain modal, and themes; the
  scaffold in Example 1 is the fastest way to see the whole flow
  working.
- ConnectKit — <https://github.com/family/connectkit> —
  `ConnectKitButton` and `ConnectKitProvider` on wagmi + viem, with
  predesigned themes or full customisation, and a Sign-In With
  Ethereum (SIWE) example.
- wagmi — <https://github.com/wevm/wagmi> — the reactive primitives
  under both libraries above: 40+ hooks for accounts, wallets,
  contracts, transactions, signing, and ENS, plus `@wagmi/cli`
  codegen from ABIs. See Example 2.
- Solana ConnectorKit — <https://github.com/solana-foundation/connectorkit>
  — `@solana/connector` is the Solana equivalent: headless core plus
  React hooks, built on the Wallet Standard, with WalletConnect QR
  and deep link, and a devtools debugger package.
- Wyllet — <https://github.com/wyllet/wyllet> — SIWE built into the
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

### T17. Account panel (Wallet Island)

**What it is.** The compact panel that appears when the user opens
their connected account: identity, balance, tokens, activity, and
networks in one place, without leaving the page they are on. Two
verified libraries build exactly this, and they agree on the shape.

**Source repos.**

- OnchainKit — <https://github.com/coinbase/onchainkit> — reference
  only, archived and deprecated (see §7): `WalletIsland` is a
  draggable panel with QR, buy, swap, and portfolio; `Wallet`,
  `Identity` (Avatar / Name / Address / Badge), and
  `TokenSearch` / `TokenChip` / `TokenRow` are the pieces it is built
  from.
- Wyllet — <https://github.com/wyllet/wyllet> — the Wallet Island is
  one morphing button: a call to action when disconnected, then
  identity, network badge, balance, and a live status dot when
  connected. The panel opens as a drawer (default), popover, or
  modal, and as a draggable bottom sheet on phones. Account tabs are
  tokens, activity, and networks. Young repo — copy the pattern, not
  the dependency.

**Components.**

- Island button (morphing: CTA → identity + network badge + balance
  + status dot).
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
- Trezor Suite — <https://github.com/trezor/trezor-suite> — the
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

The next section catalogues all twenty verified repositories in one
table, with licences, stacks, and what each one is good for.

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
- **What this page does not cover.** Mobile-native and desktop-native
  patterns beyond the references named in §3; the 98 unscraped
  gallery URLs and the blocked Medium case studies from the deep
  research (§6 of that report) remain unrecovered — a follow-up pass
  with a live browser could recover some of their text. The
  bitcoin.design guide pages returned empty markdown to the scraper;
  this lane verified the repository exists, but the guide's page
  content was not re-read here.
- **Verification note.** All twenty repositories in §4 were verified
  by opening their GitHub pages and reading their READMEs on
  2026-12-06. No repository, template, or link in this page was
  invented. If a link fails later, the repository may have moved or
  been removed — re-verify before use, as Keplr shows.
