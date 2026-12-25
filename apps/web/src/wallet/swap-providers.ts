// Provider-aware swap comparison — Lane C (providers programme, Phase 2, 2026-11-26).
//
// One swaps button, one screen: per pair, each covering provider's
// expected output + fee + time, with the cheapest/best pre-selected.
// Pairs no provider covers are shown as unavailable with the reason
// — never with an invented quote.
//
// Coverage is computed from the four provider clients, never from a
// second hand-written list: LI.FI via lifiChainIdFor (EVM chains +
// Solana, the existing tree authority), Relay via relayChainIdFor /
// relayCurrencyAddress (live /chains, verified 2026-11-26, re-checked
// 2026-12-02 — 58 chains, LTC/DOGE absent, XRP present), STON.fi via
// stonfiCoversPair (stablecoins only, TON corridor), Velora via
// veloraChainIdFor (same-chain EVM only, 7 pinned-router chains — see
// wallet/velora-quotes.ts). A chain is offered in the pickers when
// at least one provider covers it; the rest are listed as
// uncovered with the reason.
//
// Route selection prefers Relay / STON.fi where they cover the pair
// and are cheaper, and falls back to Velora / LI.FI otherwise.
// "Cheaper" is the highest expected output for the same pair (same
// destination token, so base units compare exactly); ties break
// toward Relay, then STON.fi, then Velora, then LI.FI. Only LIVE
// quotes compete — honest not-set-up / not-covered states never win.
//
// LI.FI chain count (open verification #12, now closed): live
// `GET https://li.quest/v1/chains` returns 64 chains, all EVM type
// in that response (including 3 Sepolia testnets); Solana is not in
// that list — its LI.FI support is the separate chain id already in
// the tree (1151111081099710). And there is NO `@lifi/sdk` in this
// tree at all — no 4.x version to pin: Bawa quotes LI.FI over raw
// REST (li.quest), not the SDK. Nothing to pin, nothing invented.
import { SUPPORTED_CHAINS } from './chains';
import type { ChainId } from '../engine/boundary';
import { lifiChainIdFor } from './swap-quotes';
import type { SwapTokenChoice } from './swap-quotes';
import {
  RELAY_PROXY_URL_ENV,
  relayChainIdFor,
  relayCurrencyAddress,
  relayProxyBaseUrl,
} from './relay-quotes';
import { STONFI_ASSETS, stonfiCoversPair } from './stonfi-quotes';
import { veloraChainIdFor } from './velora-quotes';
import {
  unverifiedPathDisabledReason,
  unverifiedPathsEnabled,
} from './unverified-paths';

export type SwapProviderId = 'lifi' | 'relay' | 'stonfi' | 'velora';

export const PROVIDER_INFO: Record<
  SwapProviderId,
  { name: string; feeNote: string }
> = {
  lifi: { name: 'LI.FI', feeNote: '0.25% service fee + venue fees' },
  relay: {
    name: 'Relay',
    // S8: the flat fee is glued to its "+" with a non-breaking space,
    // so "$0.02" can never orphan onto its own line at 390/412.
    feeNote: '0.00% bridge, 0.01–0.15% swaps +\u00A0$0.02',
  },
  stonfi: { name: 'STON.fi', feeNote: '0.3% pool fee (DEX default)' },
  velora: { name: 'Velora', feeNote: 'Fees reflected in the quoted output' },
};

/** Preference order for route selection (cheapest wins first). */
const PROVIDER_PREFERENCE: readonly SwapProviderId[] = [
  'relay',
  'stonfi',
  'velora',
  'lifi',
];

/**
 * Chains at least one provider covers, in Bawa display order. These
 * are the chains the Swap pickers offer. (LI.FI covers every EVM
 * chain + Solana; Relay adds BTC, TRX, TON and XRP; STON.fi adds
 * nothing new to the chain set — its value is the TON corridor;
 * Velora adds nothing new either — its 7 chains are all LI.FI
 * chains — its value is the no-key second opinion on LI.FI's route.)
 */
export const COMPARE_CHAINS: readonly ChainId[] = SUPPORTED_CHAINS.filter(
  (chain) =>
    lifiChainIdFor(chain) !== null ||
    relayChainIdFor(chain) !== null ||
    STONFI_ASSETS[chain] !== undefined,
);

/** Chains no provider covers — shown as unavailable, with a reason. */
export const UNCOVERED_CHAINS: readonly ChainId[] = SUPPORTED_CHAINS.filter(
  (chain) => !COMPARE_CHAINS.includes(chain),
);


type ProviderPairStatus =
  | { provider: SwapProviderId; status: 'covered' }
  | { provider: SwapProviderId; status: 'not-covered'; reason: string };

/** Per-provider coverage for one exact pair (chain + token each side). */
export function providersForPair(
  fromChain: ChainId,
  fromToken: SwapTokenChoice,
  toChain: ChainId,
  toToken: SwapTokenChoice,
): ProviderPairStatus[] {
  // P2.4: STON.fi is an unverified path (provider-chosen message
  // target, no pin) and is off by default at the library level;
  // coverage wording mirrors the gate so the screen shows the
  // honest reason before any quote is built. LI.FI router pinning
  // is P2.5, not this gate; Velora is pinned and Relay quote-only.
  // Relay gating truth (partial-b, 2026-12-25): Relay coverage of
  // a pair is not availability. Without a configured proxy
  // (VITE_RELAY_PROXY_URL) holding the secret Relay API key
  // server-side, no Relay quote can be fetched, so the pair status
  // says not-covered and names the absent input instead of
  // claiming coverage that always ends in not-configured.
  const unverifiedOn = unverifiedPathsEnabled();
  const relayConfigured = relayProxyBaseUrl() !== null;
  const lifi: ProviderPairStatus =
    lifiChainIdFor(fromChain) !== null && lifiChainIdFor(toChain) !== null
      ? { provider: 'lifi', status: 'covered' }
      : {
          provider: 'lifi',
          status: 'not-covered',
          reason: 'LI.FI does not cover one of these networks.',
        };
  const relayCoversPair =
    relayChainIdFor(fromChain) !== null &&
    relayChainIdFor(toChain) !== null &&
    relayCurrencyAddress(fromChain, fromToken) !== null &&
    relayCurrencyAddress(toChain, toToken) !== null;
  const relay: ProviderPairStatus = !relayCoversPair
    ? {
        provider: 'relay',
        status: 'not-covered',
        reason: 'Relay does not cover this pair.',
      }
    : !relayConfigured
      ? {
          provider: 'relay',
          status: 'not-covered',
          reason:
            `Relay is not set up in this build: no proxy is ` +
            `configured (${RELAY_PROXY_URL_ENV} is unset), and the ` +
            `secret Relay API key must be held by that proxy ` +
            `server-side — it is never in the app.`,
        }
      : { provider: 'relay', status: 'covered' };
  const stonfiCoverage = stonfiCoversPair(fromChain, fromToken, toChain, toToken);
  const stonfi: ProviderPairStatus = !unverifiedOn
    ? {
        provider: 'stonfi',
        status: 'not-covered',
        reason: unverifiedPathDisabledReason('STON.fi swaps'),
      }
    : stonfiCoverage.covered
      ? { provider: 'stonfi', status: 'covered' }
      : {
          provider: 'stonfi',
          status: 'not-covered',
          reason: stonfiCoverage.reason,
        };
  // Velora swaps stay on one network (its API prices one chain's
  // DEXs); a cross-chain pair is not a Velora pair at all.
  const velora: ProviderPairStatus =
    fromChain === toChain &&
    veloraChainIdFor(fromChain) !== null &&
    veloraChainIdFor(toChain) !== null
      ? { provider: 'velora', status: 'covered' }
      : {
          provider: 'velora',
          status: 'not-covered',
          reason:
            fromChain !== toChain
              ? 'Velora swaps stay on one network.'
              : 'Velora does not cover one of these networks.',
        };
  return [lifi, relay, stonfi, velora];
}

/** One live provider quote competing for a pair. */
export interface ComparableQuote {
  provider: SwapProviderId;
  /** Expected output, destination token base units (same pair = comparable). */
  toAmountBaseUnits: string;
  /** Expected output in USD, when the provider reports it. */
  toAmountUsd: string | null;
}

/**
 * Pick the best live quote for a pair: highest expected output wins;
 * ties break toward Relay, then STON.fi, then Velora, then LI.FI. Returns null
 * when no provider returned a live quote. Honest states never win.
 */
export function selectBestRoute(
  quotes: readonly ComparableQuote[],
): SwapProviderId | null {
  let best: ComparableQuote | null = null;
  for (const quote of quotes) {
    if (best === null) {
      best = quote;
      continue;
    }
    const amount = safeBigInt(quote.toAmountBaseUnits);
    const bestAmount = safeBigInt(best.toAmountBaseUnits);
    if (amount > bestAmount) {
      best = quote;
      continue;
    }
    if (amount === bestAmount) {
      const rank = PROVIDER_PREFERENCE.indexOf(quote.provider);
      const bestRank = PROVIDER_PREFERENCE.indexOf(best.provider);
      if (rank !== -1 && bestRank !== -1 && rank < bestRank) {
        best = quote;
      }
    }
  }
  return best === null ? null : best.provider;
}

function safeBigInt(value: string): bigint {
  try {
    return BigInt(value);
  } catch {
    return 0n;
  }
}
