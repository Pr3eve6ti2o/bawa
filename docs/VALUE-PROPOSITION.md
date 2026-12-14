# Bawa — value proposition

**Version:** v1, 2026-11-23 (marketing-fix Lane 3); chain count updated 2026-11-26 (guide-update pass): 22 → 87 chains, 22 enabled by default, see the dated note at the end. Corrected 2026-11-27 (docs-currency Lane 4): swaps/buy wording, price fallbacks, "one address per chain" — see the dated note at the end. Corrected 2026-12-01 (docs-refresh Lane D): sending wording (EVM sending live since 2026-11-29) and history 27 chains — see the dated note at the end. Chain count updated 2026-12-11: 87 → 95 chains (8 added 2026-12-09), 22 enabled by default, history 30 chains. Rechecked 2026-12-14: 95 chains, 73 balance-verified, 34 history-verified, 33 payable; NFT holdings checked live on 38 chains (40 wired).
**Status:** wording for Lane 4 to take into the root README rewrite. Every
claim below was checked against the build on branch `panel-rebuild/marketing-fix`
at `4c4cad9` before it was written; the evidence pointer after each claim is
where to re-check it. Nothing here is invented, and nothing here claims a
feature that is still "coming soon".

## Who this document is for

This document is for a reader, Lane 4 of the marketing-fix programme, taking the wording into the root README rewrite, who needs the value proposition: the one line, why anyone would choose this wallet, what it does not do (said plainly), how it differs from the wallets people already know, the words to use and avoid, the proof points to cite (not adjectives), and what changed in the app for this. After reading it you will be able to state the proposition in one line, defend it with proof points, and say plainly what the wallet does not do.

**Version v1 — 2026-11-23 (marketing-fix Lane 3).** Chain count updated 2026-11-26 (guide-update pass): 22 → 87 chains, 22 enabled by default. Corrected 2026-11-27 (docs-currency Lane 4): swaps/buy wording, price fallbacks, "one address per chain". Corrected 2026-12-01 (docs-refresh Lane D): sending wording (EVM sending live since 2026-11-29) and history 27 chains. See the dated notes at the end. Status: wording for Lane 4 to take into the root README rewrite. Every claim below was checked against the build on branch `panel-rebuild/marketing-fix` at `4c4cad9` before it was written; the evidence pointer after each claim is where to re-check it. Nothing here is invented, and nothing here claims a feature that is still "coming soon".

**Scope.** The proposition only — the one line, the reasons, the plain limits, the differences, the wording, the proof points, and the app changes behind them. The dated notes at the end record every correction since v1.

## Terminology

- **Proof points:** the evidence pointers after each claim — cite these, not adjectives.
- **One address per chain:** one vault address per chain (plus the rotation and watch-only rules in the notes).
- **Words to use / words to avoid:** the wording rules in the section of that name — what the proposition may say and what it must not.


Next: the one line.
## The one line

In this section you will find the one line — and the subline for the README and the welcome screen.

> **Your keys, your coins — on 95 chains, in your browser.**

Subline, for the README and the welcome screen:

> Bawa is a self-custodial wallet that runs in your browser. One recovery
> phrase covers 95 chains, 22 enabled by default. Your keys are made on this device, encrypted
> with your vault password (optional — a passwordless vault derives its envelope key from the empty password), and never leave it. Sending is live on EVM chains only since 2026-11-29;
> nothing auto-sends and non-EVM chains still cannot broadcast — so nothing here can move your funds unless you send it.


Next: why anyone would choose this wallet.
## Why anyone would choose this wallet

In this section you will learn why anyone would choose this wallet.

Most wallets ask for trust first and explain later. Bawa is built the other
way round: the things a choosing user has to take on trust are the things
this wallet does not ask for.

1. **You hold the keys — really.** Your 24-word recovery phrase is made in
 this browser from 256 bits of secure entropy and encrypted with your
 vault password (optional — see the subline above). Your private keys stay in memory on this device while
 the wallet is open; they are never saved unencrypted, written to logs
 or sent online. There is no account holding your funds and nobody to
 freeze them. (Evidence: `apps/web/src/wallet/core.ts` — "Generate a
 24-word mnemonic from 256 bits of secure entropy"; Security screen
 copy in `apps/web/src/screens/security-settings.tsx`.)
2. **One phrase, 95 chains.** Bitcoin, Ethereum, Solana, TRON, TON, BNB
 Smart Chain, Polygon, Arbitrum, Optimism, Base, Avalanche, Litecoin,
 Dogecoin, Gnosis, Celo, Linea, Mantle, Scroll, opBNB, Metis, Aurora
 and Fantom, the 22 curated chains, enabled by default, plus 73
 more, one wallet, one account per chain, one recovery phrase.
 (Evidence: `SUPPORTED_CHAINS` in `apps/web/src/wallet/chains.ts`,
 95 entries; the full 95-chain set is specified in
 `docs/CREATE-THIS-SPEC.md` §2.)
3. **A fresh address for every payment.** The Receive card always shows
 your next unused address, and you can make a new receiving address at
 any time. (Evidence: HD rotation, `apps/web/src/screens/receive.tsx`
 — "the QR card shows the receiving address for this account, derived
 from the next unused index".)
4. **Real numbers only.** Balances come from public blockchains and prices
 in US dollars from CoinGecko, with CoinLore, Coinbase, DexScreener and
 TonAPI as fallbacks — the wallet does not depend on CoinGecko alone.
 A zero balance shows as zero; a value the wallet could not check says
 so instead of showing a made-up number.
 (Evidence: `apps/web/src/wallet/prices.ts` — CoinGecko public API,
 fallbacks in `apps/web/src/wallet/price-fallbacks.ts`;
 "Powered by CoinGecko" on the dashboard.)
5. **Watch any wallet without risking it.** Paste an address or an
 extended public key (xpub) and follow a wallet's balances and history
 watch-only — one address fans out to every chain it belongs to. A
 watch-only account can never sign or spend — no private key is stored
 here. (Evidence: Import screen copy in
 `apps/web/src/screens/import-wallet.tsx`.)
6. **Safe by default.** Sending funds on mainnet is live for EVM chains, separately authorised by the owner (2026-11-29): the single Send tap signs offline and broadcasts in one tap, nothing auto-sends, so a bug, a bad
 link or a stolen session cannot move your money on its own. Non-EVM chains still cannot broadcast. (Evidence:
 `apps/web/src/wallet/send.ts` — `broadcastSigned`; first live send 2026-11-29, OP Mainnet, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`.)
7. **Nothing to install, nothing to sign up for.** It runs in the browser.
 No account, no sign-up, no subscription, no analytics in the app.
8. **Open source, MIT licensed.** Read the code or build it yourself.
 (Evidence: `LICENSE` — MIT, "Bawa HD Wallet contributors".)
9. **Built from the guide, in the open.** This wallet is the wallet the
 Bawa guide builds — the same repository holds the guide
 (`docs/01-fundamentals` `docs/16-security-decision-guide`) and the
 working wallet, so every claim about how it works can be checked
 against the instructions that built it.


Next: what it does not do.
## What it does not do — said plainly

In this section you will learn what it does not do — said plainly.

A wallet that hides its limits is not trustworthy. Bawa today:

- **Can send funds on mainnet — on EVM chains only.** The Send flow signs offline and broadcasts on a single Send tap (first live send 2026-11-29, OP Mainnet); nothing auto-sends. Non-EVM chains still cannot broadcast — for them the Send flow prepares and signs offline only.
- **No staking, no buying crypto, no dApp browser — as
 finished features.** The Swap screen now executes swaps (§74): live quotes (LI.FI, Velora, STON.fi, Relay) with exact-amount approval, offline signing, broadcast → submitted → confirmed with an explorer link. The Receive screen has a Buy picker whose
 providers all say "Not set up yet" — no provider keys are configured,
 and nothing here executes a purchase. If you need those finished, use a wallet that has
 them — Bawa does not pretend to.
- **No recovery if you lose your phrase.** Lose the 24 words and the
 device, and the funds are gone. No support team can restore them —
 that is the other side of nobody holding your keys.
- **Prices and history depend on public services.** Balances come from
 public RPCs and prices from CoinGecko; when those services rate-limit
 a request, some values are temporarily unavailable instead of guessed.
 A fresh wallet still shows its real (zero) balances.


Next: how this differs.
## How this differs from the wallets people already know

In this section you will learn how this differs from the wallets people already know.

The presentation was checked against how MetaMask, Trust Wallet and
BlueWallet present themselves (their public homepages and store listings,
November 2026). The pattern they share: the headline states who holds the
keys, the chain count is proof, and the limits are stated honestly
("Your keys, your bitcoin" — BlueWallet; "The crypto wallet you control"
, Trust Wallet; keys stored locally, never on company servers,
MetaMask). Bawa follows the same pattern and differs in one place that
matters: **it is safe by default in a way the others are not** — sending is live on EVM chains only, and nothing ever auto-sends. That is the honest answer to "why choose this wallet over
those": you choose it when you want a wallet that can receive, watch and
track balances across 66 chains (history on 26) while sending stays in your hands, live on EVM chains only since 2026-11-29, nothing auto-sends, and you can read the code that makes that true.


Next: the words to use and avoid.
## Words to use / words to avoid

In this section you will find the words to use and the words to avoid.

Use: self-custodial, your keys, one recovery phrase, 95 chains (22 enabled by default), real
balances, real prices, watch-only, safe by default, sending live on EVM only (nothing auto-sends),
open source, no account.

Avoid: "designed in our studio", "handmade", "small-batch", "limited
runs" (maker claims — Wulu standing rule, same honesty bar); "bank-grade",
"military-grade", "unhackable", "guaranteed safe" (unprovable); "free
money", "earn", "rewards" (there is no earning feature); "supports
every chain" (it supports 95 — name the curated 22).


Next: the proof points.
## Proof points (for Lane 4 — cite these, not adjectives)

In this section you will find the proof points for Lane 4 — cite these, not adjectives.

| Claim | Evidence in this repo |
|---|---|
| 95 chains (22 enabled by default) | `SUPPORTED_CHAINS`, `apps/web/src/wallet/chains.ts` |
| 24-word BIP-39 phrase, 256-bit entropy | `apps/web/src/wallet/core.ts` |
| BIP-32 HD derivation | `@scure/bip32` via `apps/web/src/wallet/core.ts` |
| Prices in USD from CoinGecko | `apps/web/src/wallet/prices.ts` |
| Broadcast implemented for EVM only on mainnet (first live send 2026-11-29, OP Mainnet, block 160,185,250); other chains disabled | `apps/web/src/wallet/send.ts` |
| MIT licence | `LICENSE` |
| Add a chain or a token by contract address | `apps/web/src/screens/add-token.tsx` |
| Track any transaction by hash | `/track` route, `apps/web/src/app/app.tsx` |
| 7 QR templates on Receive (A–G, default B) | `apps/web/src/screens/receive.tsx`; `apps/web/src/wallet/payment-links.ts` (`QR_CARD_TEMPLATES`) |


Next: what changed in the app.
## What changed in the app for this (Lane 3, 2026-11-23)

In this section you will find what changed in the app for this (Lane 3, 2026-11-23).

- Welcome screen leads with the wallet, not the guide; the guide
 sentence stays, demoted to one line. The capability list now says
 what *this* wallet does (receive on 22 chains, fresh addresses, real
 balances and prices, watch-only, add tokens) instead of advertising
 Android-wallet and smart-contract creation, which this app does not do.
- Welcome carries both ways in: a Create a wallet card next to Import
 (reversing Lane C item 9, which had removed it — a fresh user choosing
 a wallet must be able to start from the first screen).
- Create screen: the Multichain wallet and HD wallet cards were the same
 wallet and the same setup, so they are one card now — "Create a
 wallet", stating the 22-chain scope the old cards understated as four
 chains. The cryptic "Creating a wallet here does not replace your
 dashboard." line is gone.
- Dashboard hero tagline is now factual ("The total value of your coins,
 in US dollars.") instead of the joke ("Your coins, drawn to scale.
 Almost.").
- Send step 1 no longer says "Only networks with a wallet here can
 send." — it says sending is switched off and the flow signs offline
 only, matching the banner above it.
- Nothing in the Partial/Retry logic (Lane 1) or the QR templates
 (Lane 7) was touched.


Next: the 2026-11-26 note.
## Note — 2026-11-26 (guide-update pass)

In this section you will find the note from 2026-11-26 (guide-update pass).

Chain count corrected 22 → 87 throughout (22 curated chains enabled
by default, plus 65 expansion chains). The two "What changed in the app
for this (Lane 3, 2026-11-23)" bullets that say "22 chains" are Lane 3's
record of what the app did then and are left as written; the live
wording above is the 87-chain wording.


Next: the 2026-11-27 note.
## Note — 2026-11-27 (docs-currency Lane 4)

In this section you will find the note from 2026-11-27 (docs-currency Lane 4).

- "One address per chain" (point 2) corrected to "one account per
 chain": Receive rotates to a fresh address for every payment, so one
 account has many addresses.
- Point 4 now names the price fallbacks (CoinLore, Coinbase,
 DexScreener, TonAPI) — the wallet does not depend on CoinGecko alone.
- The "No swaps … no buying crypto" limit now says plainly that the
 Swap screen is quotes-only and the Buy picker is not set up yet.
- The "What changed in the app for this (Lane 3, 2026-11-23)" bullets
 are Lane 3's record of what the app did then and are left as written
 — except that the `/create` hub they describe was deleted in P0
 (2026-11-27, `33f1ff1`): there is one "Create wallet" button, going
 straight to `/create-wallet`, and no `/create` route.


Next: the 2026-11-28 note.
## Note — 2026-11-28 (docs-currency Lane B)

In this section you will find the note from 2026-11-28 (docs-currency Lane B).

- The QR proof point now names all seven templates (A–G, default B);
 the Starknet QR cards carry the receive-only warning in every
 template and in the PNG (`77e4473`).


Next: the 2026-12-01 note.
## Note — 2026-12-01 (docs-refresh Lane D)

In this section you will find the note from 2026-12-01 (docs-refresh Lane D).

- Sending is live on EVM chains only since 2026-11-29 (first live mainnet send, OP Mainnet, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250); the 'sending stays switched off' wording above is the 2026-11-23 state. Nothing auto-sends; non-EVM chains still cannot broadcast.
- History now covers 26 chains (was 17); the dashboard is 44 rows (22 natives + 22 default tokens).
- Swap executes end to end since §74 (2026-11-30); the 2026-11-27 note's 'quotes-only' is superseded. Buy providers still say 'Not set up yet' — provider keys are owner-gated.


Next: the 2026-12-04 note.
## Note — 2026-12-04 (docs-refresh-2)

In this section you will find the note from 2026-12-04 (docs-refresh-2).

- History now covers 30 chains (was 28): BSC + Base joined 2026-12-04 (BSC via NodeReal MegaNode, Base via the Ankr Advanced API multichain — both keyed services provided by the owner, probed live); the blocked set is now five (opBNB, Metis, Fantom, Mode, Hemi); the registry still records 26 until regenerated (lags the app by 4).


Next: the 2026-12-05 note.
## Note — 2026-12-05 (docs-refresh-3)

In this section you will find the note from 2026-12-05 (docs-refresh-3).

- The registry is regenerated (history IMPLEMENTED_AND_VERIFIED for 30 chains, 23 tokens) — the app/registry lag noted in the 2026-12-04 note above is closed (`node scripts/validate-registry.mjs` PASS). The 2026-12-04 note is the dated record and is left unchanged.
- The live site now serves main `1f8bcb64` (`index-CePS6jUg.js`, gh-pages `b3956e10`, republished 2026-12-05); gates at main `1f8bcb64`: vitest 184 files, 4,722 passed + 5 skipped, 0 failed; bundle 5,022,560 / 6,000,000 live.
