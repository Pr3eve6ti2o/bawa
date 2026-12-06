# VeloraDEX live quote — verified for the swap programme

> **Scope:** this page records a single verified fact set: a live VeloraDEX swap quote obtained on 2026-11-29, and the two lessons the swap programme needed from it. It is a dated record, not a live price feed — quotes move with the market, so the numbers below are a baseline to compare a fresh quote against, not a result to trust blindly.
>
> **Date:** 2026-11-29 ~21:55 IST. **By:** repo-survey follow-through Lane 2 (coordinator c7ef6cee), hands-on Muse on loud-stone, 0 Sol calls. **For:** the swap/refuel/token/Add Token programme (coordinator 2c4ee652) — its Lane 2 is the swap-execution lane. This lane checked for a swap-programme result first (no swap worktree, branch or live-quote result existed on loud-stone at the time) and verified the quote itself, so the swap programme can use this without re-verifying.
>
> **What you will be able to do after reading this page:** quote the VeloraDEX baseline figures for 0.1 ETH, know the one SDK shape mistake to avoid, and know why VeloraDEX matters as a second opinion on LI.FI.

## Contents

- [Source repository](#source-repository)
- [The quote (via the SDK itself, no API key)](#the-quote-via-the-sdk-itself-no-api-key)
- [Cross-check: direct REST probe](#cross-check-direct-rest-probe)
- [Two things the swap programme should know](#two-things-the-swap-programme-should-know)
- [What was NOT done](#what-was-not-done)

## Source repository

**Repo:** [VeloraDEX/sdk](https://github.com/VeloraDEX/sdk) — MIT (LICENSE read first-hand: "MIT License, Copyright (c) 2020 Velora"), 770★, last push 2026-11-10. SDK version used: **11.0.2** (`@velora-dex/sdk`, installed from npm into a scratch dir on loud-stone — NOT added to the Bawa repo).

VeloraDEX is a DEX aggregator: it finds a route for a swap across decentralised exchanges and returns a quote. The SDK is the client library that talks to Velora's API; no API key is needed for a quote, which is why this verification could run read-only with nothing provisioned.

## The quote (via the SDK itself, no API key)

Listing 1: The exact SDK call that produced the quote. `chainId: 1` is Ethereum mainnet. `srcToken` `0xeeee…` is the conventional placeholder address for native ETH; `destToken` is the USDC contract address. `amount` is in the token's smallest unit (wei for ETH: `100000000000000000` = 0.1 ETH). `SwapSide.SELL` means "sell exactly this much of the source token" — the amount out is what the quote answers.

```js
import { constructSimpleSDK, SwapSide } from '@velora-dex/sdk';
import axios from 'axios';
const sdk = constructSimpleSDK({ chainId: 1, axios });
const pr = await sdk.swap.getRate({
  srcToken: '0xeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee', // ETH
  destToken: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48', // USDC
  amount: '100000000000000000', // 0.1 ETH
  userAddress: '0x0000000000000000000000000000000000000000',
  side: SwapSide.SELL,
});
```

| Pair | Amount in | Amount out | Block | Route |
|---|---|---|---|---|
| ETH → USDC | 0.1 ETH | **165.553213 USDC** (destAmount `165553213`, 6 decimals) | 26522039 | Titan |
| ETH → POL | 0.1 ETH | **2,173.1227708814845 POL** (destAmount `2173122770881484745421`, 18 decimals) | 26522039 | Uniswap V3 |

How to read the table: **Amount out** is the headline figure, and the `destAmount` in brackets is the same number in the destination token's smallest unit — USDC has 6 decimals, so `165553213` means 165.553213 USDC; POL has 18 decimals, so the 22-digit integer means 2,173.12… POL. **Block** is the Ethereum block the quote was computed against (26522039); a quote is only meaningful at its block, because prices move block to block. **Route** names the liquidity source the aggregator chose: Titan for the USDC leg, Uniswap V3 for the POL leg.

The USD cross-checks: srcUSD 165.84 / destUSD 165.50 (USDC leg); srcUSD 165.69 / destUSD 165.52 (POL leg). The source and destination USD values differ by a few tens of cents — that gap is the aggregator's spread and fees on the route, and it is the number to watch when comparing quoters. POL contract: `0x455e53CBB86018Ac2B8092FdCd39d8444aFFC3F6`.

## Cross-check: direct REST probe

A direct REST probe of the same endpoint (`GET https://api.velora.xyz/prices/?srcToken=…&destToken=…&amount=100000000000000000&srcDecimals=18&destDecimals=6&side=SELL&network=1`) returned the same shape a minute earlier: 0.1 ETH → 165.655795 USDC at block 26522036, MultiPath split 56% Uniswap V4 direct + 44% via USDT.

The two probes agree within 0.1 USDC on the same pair a minute apart — the difference is market movement between blocks 26522036 and 26522039, not a disagreement between the SDK and the REST endpoint. The route differs between the two probes (Titan vs a MultiPath split) because the aggregator re-routes as liquidity shifts; a route is a snapshot, not a permanent property of the pair.

## Two things the swap programme should know

1. **The SDK returns the price route directly.** `sdk.swap.getRate(...)` resolves to the route object itself (`blockNumber`, `destAmount`, `bestRoute`, …) — there is no `priceRoute` wrapper. The first script written here assumed the wrapper (`r.priceRoute.blockNumber`) and threw `TypeError: Cannot read properties of undefined (reading 'blockNumber')`. The API base is `https://api.velora.xyz` (`API_URL` in the SDK's `src/constants.ts`). If your code reads `.priceRoute` off the result, it will throw exactly this error — read the fields off the result itself.
2. **VeloraDEX is a genuinely independent second opinion on LI.FI.** The same 0.1 ETH → POL pair that LI.FI quoted at 2,213.229636 POL (and later 2,221.84 POL) quotes at 2,173.12 POL on VeloraDEX — ~2% lower. The spread is the point of querying both: two aggregators routing the same pair through different liquidity will disagree, and the disagreement is information, not noise. If the swap programme re-verifies, treat the numbers above as the baseline to compare against, not a result to trust blindly — quotes move with the market.

## What was NOT done

VeloraDEX was **not** wired into the swap UI — that is the swap programme's job (its Lane 2). (Update 2026-12-01, Phase 4 Lane 4E: Velora IS wired now — `swap.tsx:21-22,36-37`, `wallet/velora-quotes.ts`, `@velora-dex/sdk` 11.0.2 pinned. The quote figures below are the dated 2026-11-29 record.) No provider key was invented (none is needed). No funds moved; the quote is read-only — a quote asks for a price and moves nothing, so this whole verification carried zero financial risk.

## Next step

For the swap UI that now consumes these quotes, see `apps/web/src/wallet/velora-quotes.ts` and the Swap screen. For the LI.FI figures this page compares against, see the swap programme's own records.
