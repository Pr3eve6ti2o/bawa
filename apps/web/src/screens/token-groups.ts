// token-groups.ts — one token name on Home/Assets (§5.8, U2a).
//
// A token that exists on several chains (USDT on Ethereum, Polygon,
// Arbitrum, …) shows ONCE in the asset list, not once per chain. The
// per-chain breakdown lives in the grouped detail view
// (/assets/token/:symbol), where All + the chain names sit side by
// side. These helpers are pure so both the list (asset-rows.tsx) and
// the grouped detail (asset-detail.tsx) share one rule — a second
// copy of the canonicalisation would drift, and a drifted rule shows
// the same token twice on one screen and once on the other.

import {
  formatListAmountWithSymbol,
  tryBigInt,
} from '../wallet/chain-amount-format';

/**
 * The canonical symbol for grouping: the symbol a token is known by
 * across chains. CoinGecko lists the same stablecoin under several
 * ids (tether, usdt0, bridged-usdt, …) and the chains report several
 * tickers for it — USDT, USDT0, USD₮0, USDt, USD₮ are all Tether's
 * dollar token — so the grouping key is the symbol, normalised:
 * uppercased, ₮ folded to T, a bridged '.e' suffix dropped
 * (USDC.e → USDC), and the USDT0 deployment folded to USDT. Two
 * records that canonicalise to the same symbol are one row; the
 * detail view still shows each chain's own contract, so nothing
 * about a holding is lost by the fold. WETH stays WETH (a different
 * asset from ETH), and a genuinely different token that happens to
 * share a ticker folds too — the detail view is where its chain and
 * contract tell it apart.
 */
export function canonicalTokenSymbol(symbol: string): string {
  const upper = symbol.toUpperCase().replace(/₮/g, 'T');
  const stripped = upper.endsWith('.E') ? upper.slice(0, -2) : upper;
  if (stripped === 'USDT0') return 'USDT';
  return stripped;
}

/** One holding's amount for a sum: base units + the decimals they are in. */
export type SummedAmountPart = {
  baseUnits: string;
  decimals: number;
};

/**
 * The summed amount of one token across chains, formatted the same
 * way a single row's amount is (formatListAmountWithSymbol: at most
 * 6 decimals). The parts may have different decimals (BSC USDT is
 * 18, the rest are 6), so the sum runs in BigInt at the largest
 * decimals among the parts — exact, never a float sum — and the
 * formatter caps the display. An unparseable part counts as zero
 * rather than taking the total down.
 */
export function formatSummedAmount(
  parts: readonly SummedAmountPart[],
  symbol: string,
): string {
  const displayDecimals = parts.reduce(
    (max, part) => Math.max(max, part.decimals),
    0,
  );
  let total = 0n;
  for (const part of parts) {
    const units = tryBigInt(part.baseUnits);
    if (units === null) continue;
    total += units * 10n ** BigInt(displayDecimals - part.decimals);
  }
  return formatListAmountWithSymbol(total.toString(), displayDecimals, symbol);
}

/**
 * Token-sort programme: compare two holdings' amounts exactly, for
 * the click-to-sort (highest amount first). The parts may have
 * different decimals (BSC USDT is 18, the rest are 6), so the
 * comparison runs in BigInt at the largest decimals among the parts
 * — exact, never a float comparison — and an unparseable part counts
 * as zero. Returns -1 / 0 / 1, like a sort comparator. Two holdings
 * of different tokens are compared by raw count, not by money: the
 * sort answers "which pile is biggest", and the fiat-value order
 * stays the default — a raw count across tokens is not a valuation.
 */
export function compareSummedAmounts(
  aParts: readonly SummedAmountPart[],
  bParts: readonly SummedAmountPart[],
): number {
  const scale = Math.max(
    0,
    ...aParts.map((part) => part.decimals),
    ...bParts.map((part) => part.decimals),
  );
  const total = (parts: readonly SummedAmountPart[]): bigint => {
    let sum = 0n;
    for (const part of parts) {
      const units = tryBigInt(part.baseUnits);
      if (units === null) continue;
      sum += units * 10n ** BigInt(scale - part.decimals);
    }
    return sum;
  };
  const a = total(aParts);
  const b = total(bParts);
  return a < b ? -1 : a > b ? 1 : 0;
}
