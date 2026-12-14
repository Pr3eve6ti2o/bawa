import { describe, expect, it } from 'vitest';
import { SUPPORTED_CHAINS } from './chains';
import { priceFallbackSourcesFor } from './price-fallbacks';

describe('priceFallbackSourcesFor (Lane F, FIX-ALL)', () => {
  it('tries CoinGecko first, then CoinLore, then DexScreener where verified', () => {
    // GeckoTerminal last (owner decision 2026-12-15, throttled leg).
    expect(priceFallbackSourcesFor('eth')).toEqual([
      'CoinGecko',
      'CoinLore',
      'DexScreener',
      'GeckoTerminal',
    ]);
    expect(priceFallbackSourcesFor('btc')).toEqual(['CoinGecko', 'CoinLore']);
    expect(priceFallbackSourcesFor('fantom')).toEqual([
      'CoinGecko',
      'CoinLore',
      'DexScreener',
      'GeckoTerminal',
    ]);
  });

  it('gives TON TonAPI and Litecoin Coinbase as their second source', () => {
    expect(priceFallbackSourcesFor('ton')).toEqual(['CoinGecko', 'TonAPI']);
    expect(priceFallbackSourcesFor('ltc')).toEqual(['CoinGecko', 'Coinbase']);
  });

  it('gives Gnosis and Mantle CoinLore as their second source (Lane B)', () => {
    expect(priceFallbackSourcesFor('gnosis')).toEqual(['CoinGecko', 'CoinLore']);
    expect(priceFallbackSourcesFor('mantle')).toEqual(['CoinGecko', 'CoinLore', 'DexScreener', 'GeckoTerminal']);
  });

  it('every chain has a verified second source — the ten DefiLlama chains included', () => {
    // Lane 80-APP (2026-11-24): 77 of 84 chains had a verified
    // native-price fallback; Lane B (2026-11-25) adds Cardano, Kaspa
    // and Starknet, so 80 of 87 did. Price-fix (2026-12-08): the
    // seven below are priced by DefiLlama's public prices API
    // (coins.llama.fi), verified live with confidence 0.99+ for all
    // seven — so 87 of 87 have a second source. Token-feed
    // follow-up (2026-12-08): Monad and ZetaChain join the DefiLlama
    // map (their only other leg is Coinbase, whose ZETA ticker lagged
    // ~10% live) — they carry three sources, not two. Telos has a
    // DexScreener chain slug for token lookups but no verified
    // wrapped-native contract (quote-side only, below the $50k
    // floor), so no native DexScreener leg. PulseChain left this
    // set in R18 (2026-12-10): its verified WPLS contract gives it
    // a DexScreener leg. The set is pinned exactly: a new chain with
    // no second source must be named here deliberately, never silently.
    const DEFILLAMA_COVERED = new Set([
      'fraxtal',
      'velas',
      'telos',
      'songbird',
      'rootstock',
      'xdc',
    ]);
    const defillama: string[] = [];
    for (const chain of SUPPORTED_CHAINS) {
      const sources = priceFallbackSourcesFor(chain);
      expect(sources[0]).toBe('CoinGecko');
      expect(sources.length).toBeGreaterThanOrEqual(2);
      if (DEFILLAMA_COVERED.has(chain)) {
        expect(sources).toEqual(['CoinGecko', 'DefiLlama']);
        defillama.push(chain);
      }
    }
    expect(defillama.sort()).toEqual([...DEFILLAMA_COVERED].sort());
    // Monad and ZetaChain: DefiLlama joins their Coinbase leg, so
    // the merge prefers the DefiLlama quote (see price-fallbacks.ts).
    expect(priceFallbackSourcesFor('monad')).toEqual([
      'CoinGecko',
      'Coinbase',
      'DefiLlama',
    ]);
    expect(priceFallbackSourcesFor('zetachain')).toEqual([
      'CoinGecko',
      'Coinbase',
      'DefiLlama',
    ]);
    // Fix-feeds (Lane A, 2026-12-08): Polygon joins the DefiLlama
    // map on top of its DexScreener WPOL leg.
    expect(priceFallbackSourcesFor('matic')).toEqual([
      'CoinGecko',
      'DexScreener',
      'DefiLlama',
      'GeckoTerminal',
    ]);
    // R18 (2026-12-10): PulseChain joins the DefiLlama map on top
    // of its DexScreener WPLS leg.
    expect(priceFallbackSourcesFor('pulsechain')).toEqual([
      'CoinGecko',
      'DexScreener',
      'DefiLlama',
    ]);
  });
});
