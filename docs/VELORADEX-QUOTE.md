# VeloraDEX live quote — verified for the swap programme

**Date:** 2026-11-29 ~21:55 IST. **By:** repo-survey follow-through Lane 2 (coordinator c7ef6cee), hands-on Muse on loud-stone, 0 Sol calls. **For:** the swap/refuel/token/Add Token programme (coordinator 2c4ee652) — its Lane 2 is the swap-execution lane. This lane checked for a swap-programme result first (no swap worktree, branch or live-quote result existed on loud-stone at the time) and verified the quote itself, so the swap programme can use this without re-verifying.

**Repo:** [VeloraDEX/sdk](https://github.com/VeloraDEX/sdk) — MIT (LICENSE read first-hand: "MIT License, Copyright (c) 2020 Velora"), 770★, last push 2026-11-10. SDK version used: **11.0.2** (`@velora-dex/sdk`, installed from npm into a scratch dir on loud-stone — NOT added to the Bawa repo).

## The quote (via the SDK itself, no API key)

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

srcUSD 165.84 / destUSD 165.50 (USDC leg); srcUSD 165.69 / destUSD 165.52 (POL leg). POL contract: `0x455e53CBB86018Ac2B8092FdCd39d8444aFFC3F6`.

A direct REST probe of the same endpoint (`GET https://api.velora.xyz/prices/?srcToken=…&destToken=…&amount=100000000000000000&srcDecimals=18&destDecimals=6&side=SELL&network=1`) returned the same shape a minute earlier: 0.1 ETH → 165.655795 USDC at block 26522036, MultiPath split 56% Uniswap V4 direct + 44% via USDT.

## Two things the swap programme should know

1. **The SDK returns the price route directly.** `sdk.swap.getRate(...)` resolves to the route object itself (`blockNumber`, `destAmount`, `bestRoute`, …) — there is no `priceRoute` wrapper. The first script written here assumed the wrapper (`r.priceRoute.blockNumber`) and threw `TypeError: Cannot read properties of undefined (reading 'blockNumber')`. The API base is `https://api.velora.xyz` (`API_URL` in the SDK's `src/constants.ts`).
2. **VeloraDEX is a genuinely independent second opinion on LI.FI.** The same 0.1 ETH → POL pair that LI.FI quoted at 2,213.229636 POL (and later 2,221.84 POL) quotes at 2,173.12 POL on VeloraDEX — ~2% lower. The spread is the point of querying both. If the swap programme re-verifies, treat the numbers above as the baseline to compare against, not a result to trust blindly — quotes move with the market.

## What was NOT done

VeloraDEX was **not** wired into the swap UI — that is the swap programme's job (its Lane 2). (Update 2026-12-01, Phase 4 Lane 4E: Velora IS wired now — `swap.tsx:21-22,36-37`, `wallet/velora-quotes.ts`, `@velora-dex/sdk` 11.0.2 pinned. The quote figures below are the dated 2026-11-29 record.) No provider key was invented (none is needed). No funds moved; the quote is read-only.
