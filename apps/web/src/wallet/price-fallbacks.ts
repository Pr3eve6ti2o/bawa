/**
 * Native-price fallbacks after CoinGecko (Lane C, finish-the-product,
 * 2026-11-23). CoinGecko stays the first source: usePrices() fetches
 * its batched /simple/price call first, and only the chains whose
 * quote is NOT fresh reach this module (see applyPriceFallbacks).
 * A chain no source prices stays on its CoinGecko entry — expired,
 * error or unavailable — never a guessed price. The row label shows
 * the quote's real source (see asset-rows / asset-detail), never a
 * hardcoded provider.
 *
 * Fallback order per chain (live research, VM probes 2026-11-23):
 *
 * 1. CoinLore (https://api.coinlore.net/api/ticker/?id=...) — one
 *    batched call for every mapped chain. Keyless, no registration,
 *    CORS `access-control-allow-origin: *`, no rate-limit header
 *    observed across ~15 calls. Each mapped quote was cross-checked
 *    against CoinGecko live and agrees within 0.7% (BTC, ETH, BNB,
 *    SOL, TRX, DOGE, AVAX, CELO, METIS). It goes first because it is
 *    one call for many chains and its verified quotes track
 *    CoinGecko tightest; DexScreener's thin pairs wobble (CELO 8.5%,
 *    opBNB 1.4% off CoinGecko live).
 *    Lane B (2026-11-24) adds the three missing chains here:
 *    Mantle MNT id 121595 ($0.400541 live vs CoinGecko $0.400169,
 *    +0.09%); Gnosis xDAI via DAI id 32417 ($1.00) — xDAI is DAI
 *    locked 1:1 in the Gnosis bridge and redeemable for DAI, so the
 *    DAI quote is the xDAI price, the same shape as the ETH-native
 *    chains pricing as ETH; Fantom FTM via Sonic (S) id 148191
 *    ($0.028313 live) — Fantom Opera retired 2026-06-30 and FTM
 *    upgrades 1:1 to S, so S is FTM's redemption value (see the map
 *    note for the evidence and the divergence caveat).
 * 2. DexScreener (tokens/v1/<chain>/<wrapped>) — on-chain price of
 *    the wrapped native, one call per chain. Base-side pair wins
 *    (highest liquidity). Quote-side only: the implied price
 *    priceUsd / priceNative — NOT priceUsd itself, which is the
 *    base token's price (the trap documented in dex-prices.ts).
 *    The implied price is exact arithmetic, and it is validated
 *    live: WFTM implied $0.02973 matched Sonic (S) at $0.029725
 *    on CoinLore the same day (2026-11-23). Lane B (2026-11-24)
 *    adds Mantle WMNT as a base-side pair (Agni WMNT/USDT0,
 *    $0.4010, $2.69M liquidity — the second Mantle leg). Audit
 *    W-09 (2026-11-30): both DexScreener legs share the
 *    dexPairQualifies gate — $50,000 minimum liquidity, 1-hour
 *    minimum pair age — so a dust or fresh pool never prices a
 *    native; a gated-out chain stays "Price unavailable".
 * 3. TonAPI rates for TON, Coinbase Exchange ticker for LTC — two
 *    of the sixteen chains CoinLore cannot cover (see the map notes).
 * 4. DefiLlama (https://coins.llama.fi/prices/current/coingecko:<id>)
 *    — one batched call for the fourteen chains the first three
 *    legs cannot cover alone (Fraxtal, Velas, Telos, Songbird,
 *    Rootstock, PulseChain, XDC, Stable and Provenance — the nine no
 *    other leg covers — plus Monad, ZetaChain, Plasma and Pharos,
 *    whose only other leg is a Coinbase last-trade ticker that lagged
 *    the market ~10% on ZETA live 2026-12-08 while DefiLlama tracked
 *    CoinGecko within 0.25%, plus Polygon, whose only other leg is
 *    the DexScreener WPOL leg that produced zero responses in 4/15
 *    live loads on 2026-12-08; the merge prefers DefiLlama over
 *    Coinbase where both cover a chain, see applyPriceFallbacks). Keyless, CORS `*`, verified live
 *    2026-12-08 (every price within 1.2% of CoinGecko the same day,
 *    confidence 0.99+). A price whose confidence is below 0.9 is
 *    thin-liquidity, never a quote. Rootstock prices as bitcoin (RBTC
 *    is BTC locked 1:1), the same shape as the ETH-native chains
 *    pricing as ETH.
 *
 * REJECTED live (do not re-add without fresh evidence):
 * - Binance (api.binance.com): HTTP 451 "Service unavailable from
 *   a restricted location" from this egress — geo-blocked. Its US
 *   endpoint (api.binance.us) answers but quotes FTM at $0.4806
 *   against CoinGecko $0.0254, DexScreener-implied $0.02973 and
 *   Sonic $0.0297 — a frozen pre-delisting quote, ~16x too high.
 * - CoinPaprika: answers keyless and quotes the same frozen FTM
 *   $0.4803 — and its free tier is personal-use only; customer
 *   display needs Enterprise (already rejected in prices.ts).
 * - CoinCodex: its /get_coin/fantom endpoint returns a
 *   "not_trading_anymore" record, not a price.
 * - Kraken: no Access-Control-Allow-Origin header, so a browser
 *   fetch is CORS-blocked (and it has no FTM pair at all).
 * - CoinLore TON ($1.78 live vs CoinGecko/TonAPI $1.015) and
 *   CoinLore MATIC ($0.377 live vs CoinGecko POL $0.0788) are
 *   stale legacy quotes — both are excluded from the map below,
 *   not trusted. CoinLore also lists neither LTC nor FTM in its
 *   top-500 tickers, and no XDAI or MNT quote was found.
 * - Gnosis (xDAI) and Mantle (MNT) are fixed by Lane B
 *   (2026-11-24, see leg 1 and the map notes): CoinLore DAI for
 *   xDAI, CoinLore MNT plus DexScreener WMNT for Mantle.
 * - REJECTED live by Lane B (do not re-add without fresh evidence):
 *   DIA (api.diadata.org) Fantom WFTM $0.0382 — stale (Price ==
 *   PriceYesterday, $0.18 volume) against CoinGecko $0.0252; DIA
 *   Gnosis/Mantle 404. CryptoCompare min-api now requires an API
 *   key (401). ParaSwap /prices has no CORS header and no longer
 *   supports Fantom (250). Bybit and KuCoin geo-block this egress
 *   (403 / 400302). Bitstamp ftmusd returns BTC data, not FTM.
 *   Gemini FTMUSD matches CoinGecko ($0.0252) but has no CORS
 *   header and $32/day volume. CoinCap is DNS-unresolvable from
 *   this egress, so it cannot be verified live here. DexScreener
 *   returns [] for Gnosis WXDAI and GNO, and for Aurora pairs.
 *   Binance US / CoinPaprika FTM ($0.48 frozen), Kraken (no FTM
 *   pair, no CORS) and Coinbase MNT/XDAI/FTM (404) stay rejected.
 *
 * Coverage after this module: 95 of 95 chains have at least one
 * fallback. The fourteen chains in the DefiLlama map — Fraxtal,
 * Velas, Telos, Songbird, Rootstock, PulseChain, XDC, Stable and
 * Provenance (no other leg at all), plus Monad, ZetaChain, Plasma
 * and Pharos (Coinbase only) and Polygon (DexScreener WPOL only)
 * — are priced by DefiLlama (price-fix, 2026-12-08; token-feed
 * follow-up, 2026-12-08; fix-feeds, 2026-12-08; Lane E redo2,
 * 2026-12-09; Lane B fix-deep-audit, 2026-12-09; see the DefiLlama
 * leg below).
 * Fantom — the flagged "Price expired" case — is
 * covered twice: CoinLore Sonic (S) first, then the DexScreener
 * implied price. CoinGecko's `fantom` id was ~8h stale live
 * (last_updated_at 1795417691 vs now 1795446545), so its quote
 * expires and the fallback replaces it with a live price.
 * FTM divergence caveat (live 2026-11-24): CoinGecko FTM
 * $0.0252 vs Sonic (S) $0.0283 vs DexScreener-implied $0.0287 —
 * the Opera market is dead and its last-trade quotes wobble ~13%
 * against the 1:1 redemption value. The fallback shows the
 * redemption value with its real source label; it never invents
 * a price, and the gap is recorded, not hidden.
 *
 * No timestamp comes back from any fallback source, so
 * providerUpdatedAtMs is the fetch time: the quote is fresh for
 * the same 10-minute window as a CoinGecko quote and then expires
 * honestly.
 *
 * Module shape (intentional): this module imports values from
 * price-helpers.ts (PRICE_ASSET_IDS, buildFreshQuote, ...) and
 * dex-prices.ts (fetchJson, fetchTonJettonPrices), and prices.ts
 * imports applyPriceFallbacks from here. The old prices <->
 * price-fallbacks <-> dex-prices cycle was broken 2026-11-29
 * (Fix Lane C, L-3) by moving the shared leaf values into
 * price-helpers.ts: no module in this trio imports a value from
 * prices.ts any more (types only).
 */
import { divideToString, parseDecimalString } from './decimal';
import type { ChainId } from '../engine/boundary';
import { isRecord, ownValue } from './guards';
import { contractIdentity } from './identity';
import {
  DEXSCREENER_BASE_URL,
  fetchJson,
  fetchTonJettonPrices,
} from './dex-prices';
import {
  buildFreshQuote,
  dexPairQualifies,
  DEX_MIN_LIQUIDITY_USD,
  DEX_MIN_PAIR_AGE_MS,
  liquidityUsd,
  PRICE_ASSET_IDS,
  sameTokenAddress,
  validUsdPrice,
} from './price-helpers';
import type {
  PriceEntry,
  PriceHistoryPoint,
  PriceHistoryResult,
  PriceMap,
  PriceSource,
} from './prices';

const COINLORE_BASE_URL = 'https://api.coinlore.net';
const COINBASE_BASE_URL = 'https://api.exchange.coinbase.com';

/**
 * Native asset -> CoinLore coin id. ETH-native chains (Arbitrum,
 * Optimism, Base, Linea, Scroll, Aurora) price as ETH — never as
 * their governance tokens (ARB, OP) — and opBNB prices as BNB.
 * Every mapped id was verified live 2026-11-23 (see the module
 * note for the two excluded stale quotes and the two absent coins),
 * except the three Lane B rows below, verified live 2026-11-24:
 * gnosis prices as DAI (id 32417, $1.00) — xDAI is DAI locked 1:1
 * in the Gnosis bridge, redeemable for DAI, so the DAI quote is
 * the xDAI price; mantle is MNT (id 121595, $0.400541 live vs
 * CoinGecko $0.400169, +0.09%); fantom prices as Sonic (S)
 * (id 148191, $0.028313 live) — Fantom Opera retired 2026-06-30,
 * FTM upgrades 1:1 to S with no end date announced for the
 * ERC-20 route, and no deep FTM market remains (OKX delisted the
 * FTM-USDT instrument, Coinbase has no FTM-USD product, Kraken
 * has no FTM pair), so S is FTM's redemption value. Caveat: the
 * dead Opera market's last-trade quotes sit ~13% below S
 * (CoinGecko FTM $0.0252 live 2026-11-24) — the fallback shows
 * the redemption value under its real CoinLore label.
 */
export const COINLORE_NATIVE_IDS: Partial<Record<ChainId, string>> = {
  btc: '90',
  eth: '80',
  arb: '80',
  op: '80',
  base: '80',
  linea: '80',
  scroll: '80',
  aurora: '80',
  bsc: '2710',
  opbnb: '2710',
  sol: '48543',
  trx: '2713',
  doge: '2',
  avax: '44883',
  celo: '44425',
  metis: '49563',
  gnosis: '32417',
  mantle: '121595',
  fantom: '148191',
  zksync: '80',
  cronos: '33819',
  kava: '64675',
  filecoin: '32607',
  zora: '80',
  mode: '80',
  berachain: '150197',
  sei: '100427',
  arbnova: '80',
  worldchain: '80',
  manta: '80',
  unichain: '80',
  ink: '80',
  abstract: '80',
  soneium: '80',
  apechain: '45930',
  sonic: '148191',
  hyperevm: '148109',
  ronin: '64703',
  immutable: '121593',
  fuse: '44502',
  syscoin: '41',
  theta: '33768',
  iotex: '32719',
  xlayer: '33531',
  boba: '80',
  taiko: '80',
  astar: '62661',
  conflux: '121599',
  core: '120829',
  chiliz: '34391',
  etc: '118',
  flare: '84965',
  hemi: '80',
  bob: '80',
  flowevm: '48589',
  cosmos: '33830',
  osmosis: '64669',
  xrp: '58',
  stellar: '89',
  polkadot: '45219',
  near: '48563',
  aptos: '111341',
  tezos: '3682',
  algorand: '34406',
  hedera: '48555',
  injective: '46183',
  celestia: '136105',
  dydx: '54377',
  seicosmos: '100427',
  axelar: '99333',
  noble: '33285',
  juno: '56297',
  cardano: '257',
  kaspa: '70485',
  starknet: '136109',
  robinhood: '80',
  arc: '33285',
  sui: '93845',
  hyperliquid: '148109',
};

/**
 * Wrapped native token per chain for the DexScreener leg. Each
 * contract was verified live 2026-11-23 via tokens/v1 returning a
 * pair for it (see the module note): bsc WBNB $572.32, matic
 * WPOL $0.07889 (the contract reports symbol WPOL since the
 * MATIC->POL migration; CoinGecko POL $0.07882), arb/op/base/
 * scroll WETH ~$1,775-1,781, avax WAVAX $7.025, sol WSOL $75.98,
 * celo CELO $0.05273 (thin, $71k liquidity — last resort only),
 *    opbnb WBNB quote-side implied $579.82, fantom WFTM quote-side
 *    implied $0.02973, mantle WMNT base-side $0.4010 (Agni
 *    WMNT/USDT0, $2.69M liquidity, live 2026-11-24).
 *
 * Six more verified live 2026-12-10 (Lane D2 R18, tokens/v1
 * base-side pairs): zksync WETH $1,461.54 (SyncSwap, $3.26M
 * liquidity), cronos WCRO $0.03564 (VVS Finance, $4.63M),
 * worldchain WETH $1,464.16 (Uniswap, $103k), unichain WETH
 * $1,460.59 (Uniswap, $779k), manta WETH $1,461.50 (QuickSwap,
 * $141k), pulsechain WPLS $0.000004150 (PulseX, $572k). The map
 * is now 19 chains.
 *
 * Linea and Aurora return [] from tokens/v1 for WETH (live;
 * Linea re-confirmed 2026-12-10), so they have no DexScreener
 * leg. TRX has no verified WTRX contract on file; Metis has no
 * verified wrapped contract (both candidates return [] live
 * 2026-12-10). Mode returns [] for WETH (live 2026-12-10).
 * Blast is not a wallet chain (no registry entry), so there is
 * nothing to add for it. Telos WTLOS appears only quote-side with $22,970
 * liquidity, below the $50,000 floor, so it has no leg until a
 * qualifying pair exists. Gnosis returns [] from tokens/v1 for
 * WXDAI and GNO (live 2026-11-24), so it has no DexScreener leg
 * — CoinLore (DAI) covers it instead.
 */
export const NATIVE_WRAPPED_TOKENS: Partial<
  Record<ChainId, { dexChain: string; contract: string }>
> = {
  eth: {
    dexChain: 'ethereum',
    contract: '0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2',
  },
  bsc: {
    dexChain: 'bsc',
    contract: '0xbb4CdB9CBd36B01bD1cBaEBF2De08d9173bc095c',
  },
  matic: {
    dexChain: 'polygon',
    contract: '0x0d500B1d8E8eF31E21C99d1Db9A6444d3ADf1270',
  },
  arb: {
    dexChain: 'arbitrum',
    contract: '0x82aF49447D8a07e3bd95BD0d56f35241523fBab1',
  },
  op: {
    dexChain: 'optimism',
    contract: '0x4200000000000000000000000000000000000006',
  },
  base: {
    dexChain: 'base',
    contract: '0x4200000000000000000000000000000000000006',
  },
  avax: {
    dexChain: 'avalanche',
    contract: '0xB31f66AA3C1e785363F0875A1B74E27b85FD66c7',
  },
  sol: {
    dexChain: 'solana',
    contract: 'So11111111111111111111111111111111111111112',
  },
  celo: {
    dexChain: 'celo',
    contract: '0x471EcE3750Da237f93B8E339c536989b8978a438',
  },
  scroll: {
    dexChain: 'scroll',
    contract: '0x5300000000000000000000000000000000000004',
  },
  opbnb: {
    dexChain: 'opbnb',
    contract: '0x4200000000000000000000000000000000000006',
  },
  mantle: {
    dexChain: 'mantle',
    contract: '0x78c1b0C915c4FAA5FffA6CAbf0219DA63d7f4cb8',
  },
  fantom: {
    dexChain: 'fantom',
    contract: '0x21be370d5312f44cB42ce377BC9b8a0cEF1A4C83',
  },
  zksync: {
    dexChain: 'zksync',
    contract: '0x5AEa5775959fBC2557Cc8789bC1bf90A239D9a91',
  },
  cronos: {
    dexChain: 'cronos',
    contract: '0x5C7F8A570d578ED84E63fdFA7b1eE72dEae1AE23',
  },
  worldchain: {
    dexChain: 'worldchain',
    contract: '0x4200000000000000000000000000000000000006',
  },
  unichain: {
    dexChain: 'unichain',
    contract: '0x4200000000000000000000000000000000000006',
  },
  manta: {
    dexChain: 'manta',
    contract: '0x0Dc808adcE2099A9F62AA87D9670745AbA741746',
  },
  pulsechain: {
    dexChain: 'pulsechain',
    contract: '0xA1077a294dDE1B09bB078844df61a5a8796F6eeB',
  },
};

/** Coinbase product id per chain (Lane 80-APP, 2026-11-24: the 44 expanded chains with a Coinbase product join LTC — TonAPI covers TON and DexScreener covers Polygon, the other chains CoinLore misses). */
const COINBASE_PRODUCT_IDS: Partial<Record<ChainId, string>> = {
  ltc: 'LTC-USD',
  zksync: 'ETH-USD',
  cronos: 'CRO-USD',
  kava: 'KAVA-USD',
  filecoin: 'FIL-USD',
  zora: 'ETH-USD',
  mode: 'ETH-USD',
  berachain: 'BERA-USD',
  sei: 'SEI-USD',
  arbnova: 'ETH-USD',
  worldchain: 'ETH-USD',
  manta: 'ETH-USD',
  unichain: 'ETH-USD',
  ink: 'ETH-USD',
  abstract: 'ETH-USD',
  soneium: 'ETH-USD',
  apechain: 'APE-USD',
  sonic: 'S-USD',
  hyperevm: 'HYPE-USD',
  monad: 'MON-USD',
  immutable: 'IMX-USD',
  iotex: 'IOTX-USD',
  boba: 'ETH-USD',
  taiko: 'ETH-USD',
  chiliz: 'CHZ-USD',
  etc: 'ETC-USD',
  flare: 'FLR-USD',
  zetachain: 'ZETA-USD',
  hemi: 'ETH-USD',
  bob: 'ETH-USD',
  flowevm: 'FLOW-USD',
  cosmos: 'ATOM-USD',
  osmosis: 'OSMO-USD',
  xrp: 'XRP-USD',
  stellar: 'XLM-USD',
  polkadot: 'DOT-USD',
  near: 'NEAR-USD',
  aptos: 'APT-USD',
  tezos: 'XTZ-USD',
  algorand: 'ALGO-USD',
  hedera: 'HBAR-USD',
  injective: 'INJ-USD',
  celestia: 'TIA-USD',
  seicosmos: 'SEI-USD',
  axelar: 'AXL-USD',
  cardano: 'ADA-USD',
  starknet: 'STRK-USD',
  robinhood: 'ETH-USD',
  plasma: 'XPL-USD',
  pharos: 'PROS-USD',
  sui: 'SUI-USD',
  hyperliquid: 'HYPE-USD',
};

/**
 * The price sources the wallet tries, in order, for one chain
 * (Lane F, FIX-ALL, 2026-11-24). CoinGecko is always first; CoinLore
 * second where it has the chain (79 chains); DexScreener third where a
 * wrapped contract is verified (19 chains); TonAPI for TON, Coinbase
 * where it has the chain (52 chains), and DexScreener for Polygon —
 * the chains CoinLore cannot cover; DefiLlama for the fourteen chains
 * in its map (Fraxtal, Velas, Telos, Songbird,
 * Rootstock, PulseChain, XDC — price-fix, 2026-12-08 — plus Monad
 * and ZetaChain, token-feed follow-up, 2026-12-08 — plus Polygon,
 * fix-feeds, 2026-12-08 — plus Plasma, Stable and Provenance, Lane E
 * redo2, 2026-12-09 — plus Pharos, Lane B fix-deep-audit, 2026-12-09).
 * The merge prefers DefiLlama over Coinbase where both cover a chain
 * (Monad, ZetaChain, Plasma and Pharos — the chains with both legs),
 * because DefiLlama tracked CoinGecko within 0.25% live
 * 2026-12-08 while the Coinbase ZETA-USD last-trade ticker lagged
 * ~10% during that day's move; see applyPriceFallbacks. For Polygon
 * the DexScreener WPOL leg still merges first and DefiLlama only
 * fills a load the WPOL leg left unpriced. 95 of 95
 * chains have a verified second source (FIX-ALL Lane B added
 * CoinLore for Gnosis, Mantle and Fantom; Lane 80-APP, 2026-11-24,
 * added the expanded chains). (Telos and PulseChain have DexScreener
 * chain slugs for token lookups, but no verified wrapped-native
 * contract, so no native-price leg.) The Networks screen's Prices
 * card states the same order in words; keep the two in step when
 * the maps change.
 */
export function priceFallbackSourcesFor(chain: ChainId): PriceSource[] {
  const sources: PriceSource[] = ['CoinGecko'];
  if (COINLORE_NATIVE_IDS[chain] !== undefined) sources.push('CoinLore');
  if (NATIVE_WRAPPED_TOKENS[chain] !== undefined) {
    sources.push('DexScreener');
  }
  if (chain === 'ton') sources.push('TonAPI');
  if (chain === 'sol') sources.push('Jupiter');
  if (COINBASE_PRODUCT_IDS[chain] !== undefined) sources.push('Coinbase');
  if (DEFILLAMA_NATIVE_IDS[chain] !== undefined) sources.push('DefiLlama');
  if (
    GECKOTERMINAL_NETWORK_IDS[chain] !== undefined &&
    NATIVE_WRAPPED_TOKENS[chain] !== undefined
  ) {
    sources.push('GeckoTerminal');
  }
  return sources;
}

export function parseCoinLoreResponse(
  payload: unknown,
  chains: readonly ChainId[],
  nowMs: number,
): Partial<Record<ChainId, PriceEntry>> {
  const entries: Partial<Record<ChainId, PriceEntry>> = {};
  if (!Array.isArray(payload)) {
    for (const chain of chains) {
      entries[chain] = { status: 'error', reason: 'provider' };
    }
    return entries;
  }

  const byId = new Map<string, Record<string, unknown>>();
  for (const value of payload as unknown[]) {
    if (!isRecord(value)) continue;
    const id = ownValue(value, 'id');
    if (typeof id === 'string') byId.set(id, value);
  }

  for (const chain of chains) {
    const id = COINLORE_NATIVE_IDS[chain];
    if (id === undefined) {
      entries[chain] = { status: 'unavailable', reason: 'missing' };
      continue;
    }
    const coin = byId.get(id);
    if (coin === undefined) {
      entries[chain] = { status: 'unavailable', reason: 'missing' };
      continue;
    }
    const raw = ownValue(coin, 'price_usd');
    if (raw === undefined) {
      entries[chain] = { status: 'unavailable', reason: 'missing' };
      continue;
    }
    const price = validUsdPrice(raw);
    if (price === null) {
      entries[chain] = { status: 'unavailable', reason: 'invalid-price' };
      continue;
    }
    entries[chain] = buildFreshQuote(chain, PRICE_ASSET_IDS[chain], id, price, 'CoinLore', nowMs);
  }
  return entries;
}

/**
 * DexScreener native price: the wrapped token's pair. Base-side
 * wins (priceUsd IS the wrapped token's price). Quote-side only:
 * the implied price priceUsd / priceNative — the base token's USD
 * price divided by its price in wrapped-token units. That is exact
 * division, not the trap of reading priceUsd as the queried
 * token's price (see the module note for the live WFTM proof).
 * No pair involving the token at all stays "unavailable".
 * Liquidity floor + pair-age gate (audit W-09, 2026-11-30): the
 * same dexPairQualifies gate as the token leg in dex-prices.ts —
 * at least $50,000 liquidity and, when pairCreatedAt is present,
 * at least 1 hour old. A token whose only pairs fail the gate is
 * { status: 'unavailable', reason: 'thin-liquidity' }.
 */
export function parseDexScreenerNativeResponse(
  payload: unknown,
  chain: ChainId,
  contract: string,
  nowMs: number,
  options: { minLiquidityUsd?: number; minPairAgeMs?: number } = {},
): PriceEntry {
  if (!Array.isArray(payload)) {
    return { status: 'error', reason: 'provider' };
  }
  const wrapped = NATIVE_WRAPPED_TOKENS[chain];
  if (wrapped === undefined || !sameTokenAddress(wrapped.contract, contract)) {
    return { status: 'unavailable', reason: 'missing' };
  }

  const minLiquidityUsd = options.minLiquidityUsd ?? DEX_MIN_LIQUIDITY_USD;
  const minPairAgeMs = options.minPairAgeMs ?? DEX_MIN_PAIR_AGE_MS;
  let bestBase: { price: string; liquidity: number } | null = null;
  let bestQuote: { price: string; liquidity: number } | null = null;
  let sawThinPair = false;
  for (const value of payload as unknown[]) {
    if (!isRecord(value)) continue;
    if (ownValue(value, 'chainId') !== wrapped.dexChain) continue;
    const liquidity = liquidityUsd(value);
    const baseToken = ownValue(value, 'baseToken');
    if (isRecord(baseToken)) {
      const baseAddress = ownValue(baseToken, 'address');
      if (
        typeof baseAddress === 'string' &&
        sameTokenAddress(baseAddress, contract)
      ) {
        if (!dexPairQualifies(value, nowMs, minLiquidityUsd, minPairAgeMs)) {
          sawThinPair = true;
          continue;
        }
        const price = validUsdPrice(ownValue(value, 'priceUsd'));
        if (price !== null && (bestBase === null || liquidity > bestBase.liquidity)) {
          bestBase = { price, liquidity };
        }
        continue;
      }
    }
    const quoteToken = ownValue(value, 'quoteToken');
    if (!isRecord(quoteToken)) continue;
    const quoteAddress = ownValue(quoteToken, 'address');
    if (typeof quoteAddress !== 'string') continue;
    if (!sameTokenAddress(quoteAddress, contract)) continue;
    if (!dexPairQualifies(value, nowMs, minLiquidityUsd, minPairAgeMs)) {
      sawThinPair = true;
      continue;
    }
    const basePrice = ownValue(value, 'priceUsd');
    const priceNative = ownValue(value, 'priceNative');
    if (
      (typeof basePrice !== 'number' && typeof basePrice !== 'string') ||
      (typeof priceNative !== 'number' && typeof priceNative !== 'string')
    ) {
      continue;
    }
    let implied: string | null = null;
    try {
      // Exact BigInt division at Decimal's default 20 significant
      // digits; null when the ratio is not a finite positive number.
      implied = divideToString(
        parseDecimalString(String(basePrice)),
        parseDecimalString(String(priceNative)),
      );
    } catch {
      implied = null;
    }
    if (implied === null) continue;
    if (bestQuote === null || liquidity > bestQuote.liquidity) {
      bestQuote = { price: implied, liquidity };
    }
  }

  if (bestBase !== null) {
    return buildFreshQuote(chain, PRICE_ASSET_IDS[chain], contract, bestBase.price, 'DexScreener', nowMs);
  }
  if (bestQuote !== null) {
    return buildFreshQuote(chain, PRICE_ASSET_IDS[chain], contract, bestQuote.price, 'DexScreener', nowMs);
  }
  if (sawThinPair) {
    return { status: 'unavailable', reason: 'thin-liquidity' };
  }
  // A quote-side pair existed but its numbers were unusable (e.g.
  // priceNative 0): an invalid price, not a missing pair.
  const sawQuoteSide = (payload as unknown[]).some((value) => {
    if (!isRecord(value)) return false;
    if (ownValue(value, 'chainId') !== wrapped.dexChain) return false;
    const quoteToken = ownValue(value, 'quoteToken');
    if (!isRecord(quoteToken)) return false;
    const quoteAddress = ownValue(quoteToken, 'address');
    return typeof quoteAddress === 'string' && sameTokenAddress(quoteAddress, contract);
  });
  return {
    status: 'unavailable',
    reason: sawQuoteSide ? 'invalid-price' : 'missing',
  };
}

/** Coinbase Exchange ticker: {"price": "42.956", ...} — one product per chain. */
export function parseCoinbaseResponse(
  payload: unknown,
  chain: ChainId,
  nowMs: number,
): PriceEntry {
  const productId = COINBASE_PRODUCT_IDS[chain];
  if (productId === undefined) {
    return { status: 'unavailable', reason: 'missing' };
  }
  if (!isRecord(payload)) {
    return { status: 'error', reason: 'provider' };
  }
  const raw = ownValue(payload, 'price');
  if (raw === undefined) {
    return { status: 'unavailable', reason: 'missing' };
  }
  const price = validUsdPrice(raw);
  if (price === null) {
    return { status: 'unavailable', reason: 'invalid-price' };
  }
  return buildFreshQuote(chain, PRICE_ASSET_IDS[chain], productId, price, 'Coinbase', nowMs);
}

type FetchFn = typeof fetch;

export async function fetchCoinLorePrices(
  fetchFn: FetchFn,
  chains: readonly ChainId[],
  nowMs?: number,
): Promise<Partial<Record<ChainId, PriceEntry>>> {
  const resolvedNowMs = nowMs ?? Date.now();
  const ids: string[] = [];
  for (const chain of chains) {
    const id = COINLORE_NATIVE_IDS[chain];
    if (id !== undefined && !ids.includes(id)) ids.push(id);
  }
  if (ids.length === 0) {
    const entries: Partial<Record<ChainId, PriceEntry>> = {};
    for (const chain of chains) {
      entries[chain] = { status: 'unavailable', reason: 'missing' };
    }
    return entries;
  }
  const result = await fetchJson(
    fetchFn,
    `${COINLORE_BASE_URL}/api/ticker/?id=${ids.join(',')}`,
  );
  if (result.status === 'error') {
    const entries: Partial<Record<ChainId, PriceEntry>> = {};
    for (const chain of chains) {
      entries[chain] = { ...result.entries };
    }
    return entries;
  }
  return parseCoinLoreResponse(result.payload, chains, resolvedNowMs);
}

export const DEFILLAMA_BASE_URL = 'https://coins.llama.fi';

/**
 * Native asset -> CoinGecko id for the DefiLlama leg. The seven
 * chains no other fallback covers (price-fix, 2026-12-08): no
 * CoinLore id, no Coinbase product, no verified DexScreener leg.
 * Each price was verified live 2026-12-08 from
 * coins.llama.fi/prices/current/coingecko:<id> against CoinGecko
 * the same day — frax-ether $1,440.03 vs CoinGecko $1,442.91
 * (-0.20%), velas $0.00003408 vs $0.0000341 (-0.06%), telos
 * $0.011796 vs $0.011747 (+0.41%), songbird $0.00067844 vs
 * $0.00067049 (+1.19%), rootstock prices as bitcoin $47,683.13 vs
 * $47,660 (+0.05%), pulsechain $0.00000469 vs $0.00000469 (+0.04%),
 * XDC $0.025789 vs $0.025790 (-0.01%). Confidence 0.99+ on every
 * coin. Rootstock prices as bitcoin because RBTC is BTC locked 1:1
 * in the Rootstock bridge — the same shape as the ETH-native chains
 * pricing as ETH and opBNB pricing as BNB.
 *
 * Token-feed follow-up, 2026-12-08: Monad and ZetaChain join the
 * map. Their only other leg was the Coinbase last-trade ticker,
 * which lagged the market live that day — ZETA-USD $0.069331
 * against CoinGecko $0.077089 (-10.06%) at ~14:56 UTC, then
 * $0.065998 against $0.064055 (+3.03%) — while DefiLlama tracked
 * CoinGecko within 0.25% at both snapshots (MON $0.00765259 vs
 * $0.00763352, +0.25%; ZETA $0.06405488 vs $0.064055, 0.00%, both
 * confidence 0.99+ at 15:08 UTC). The merge prefers DefiLlama over
 * Coinbase for these two chains; Coinbase still fills them when
 * DefiLlama is down (see applyPriceFallbacks).
 *
 * Fix-feeds (Lane A, 2026-12-08): Polygon joins the map. Its only
 * other leg was the DexScreener WPOL leg, which produced zero
 * responses in 4/15 live loads on 2026-12-08 while the same egress
 * 429'd Coinbase 24–34 times per load — the POL row read
 * "No price" in those 4 loads and priced in the other 11, then
 * 3/3 in a follow-up run: a transient egress window on a
 * single-leg chain, not the code. DefiLlama answers
 * coingecko:polygon-ecosystem-token live (POL $0.060105489,
 * confidence 0.999, vs CoinGecko $0.060073, +0.05%, same minute
 * 2026-12-08). The merge keeps the DexScreener WPOL quote when it
 * answers and DefiLlama only fills a load the WPOL leg left
 * unpriced (see applyPriceFallbacks).
 *
 * Lane B (fix-deep-audit, 2026-12-09): Pharos joins the map. Its
 * CoinGecko id was the dead 'pharos' (last quote 2024-02-16), so
 * DefiLlama had no coingecko:pharos entry; with the id corrected
 * to 'pharos-network', DefiLlama answers coingecko:pharos-network
 * live (PROS $0.608502, confidence 0.999, probed 2026-12-09).
 */
export const DEFILLAMA_NATIVE_IDS: Partial<Record<ChainId, string>> = {
  fraxtal: 'frax-ether',
  velas: 'velas',
  telos: 'telos',
  songbird: 'songbird',
  rootstock: 'bitcoin',
  pulsechain: 'pulsechain',
  xdc: 'xdce-crowd-sale',
  monad: 'monad',
  zetachain: 'zetachain',
  matic: 'polygon-ecosystem-token',
  plasma: 'plasma',
  stable: 'usdt0',
  provenance: 'hash-2',
  // Lane B (fix-deep-audit, 2026-12-09): Pharos joins the map now
  // that its CoinGecko id is corrected to 'pharos-network' (D1) -
  // DefiLlama covers coingecko:pharos-network live ($0.608502,
  // confidence 0.999, probed 2026-12-09); the dead id 'pharos'
  // was absent from /prices/current, which is why Pharos had no
  // DefiLlama leg before. Third leg after Coinbase, like Plasma.
  pharos: 'pharos-network',
};

/** Minimum DefiLlama confidence for a price to be trusted. */
export const DEFILLAMA_MIN_CONFIDENCE = 0.9;

/**
 * Parse a DefiLlama /prices/current payload into per-chain entries.
 * Shape: { coins: { 'coingecko:<id>': { price, timestamp, confidence, symbol } } }.
 * A coin the payload does not carry is unavailable (missing); a
 * non-positive or non-finite price is invalid-price; a price whose
 * confidence is present and below DEFILLAMA_MIN_CONFIDENCE is
 * thin-liquidity — the price exists but DefiLlama does not trust
 * it, so it must never set the price a row or the total shows.
 * DefiLlama sends a per-coin last-update timestamp that can lag on
 * thin coins (pulsechain's lagged ~100 minutes live while its price
 * matched CoinGecko exactly), so — like every other fallback in
 * this module — the quote is stamped at fetch time and expires on
 * the same 10-minute rule.
 */
export function parseDefiLlamaResponse(
  payload: unknown,
  chains: readonly ChainId[],
  nowMs: number,
): Partial<Record<ChainId, PriceEntry>> {
  const entries: Partial<Record<ChainId, PriceEntry>> = {};
  const coins = isRecord(payload) ? ownValue(payload, 'coins') : undefined;
  if (!isRecord(coins)) {
    for (const chain of chains) {
      entries[chain] = { status: 'error', reason: 'provider' };
    }
    return entries;
  }
  for (const chain of chains) {
    const id = DEFILLAMA_NATIVE_IDS[chain];
    if (id === undefined) {
      entries[chain] = { status: 'unavailable', reason: 'missing' };
      continue;
    }
    const coin = ownValue(coins, `coingecko:${id}`);
    if (!isRecord(coin)) {
      entries[chain] = { status: 'unavailable', reason: 'missing' };
      continue;
    }
    const price = validUsdPrice(ownValue(coin, 'price'));
    if (price === null) {
      entries[chain] = { status: 'unavailable', reason: 'invalid-price' };
      continue;
    }
    const confidence = ownValue(coin, 'confidence');
    if (
      typeof confidence === 'number' &&
      Number.isFinite(confidence) &&
      confidence < DEFILLAMA_MIN_CONFIDENCE
    ) {
      entries[chain] = { status: 'unavailable', reason: 'thin-liquidity' };
      continue;
    }
    entries[chain] = buildFreshQuote(
      chain,
      PRICE_ASSET_IDS[chain],
      id,
      price,
      'DefiLlama',
      nowMs,
    );
  }
  return entries;
}

/**
 * DefiLlama prices for the fourteen chains in the map below — the
 * nine no other fallback covers alone, plus Monad, ZetaChain, Plasma
 * and Pharos (Coinbase too — the merge prefers DefiLlama), plus
 * Polygon (fix-feeds, 2026-12-08). One batched call for every
 * requested chain — the same shape as the CoinLore leg. Keyless, CORS `access-control-allow-origin: *`
 * (verified live 2026-12-08), and the origin is pinned in CSP
 * connect-src. A failed fetch maps through the shared fetchJson
 * shape, so a 429 is `rate-limited` for its chains and the caller
 * keeps the honest CoinGecko state for them.
 */
export async function fetchDefiLlamaPrices(
  fetchFn: FetchFn,
  chains: readonly ChainId[],
  nowMs?: number,
): Promise<Partial<Record<ChainId, PriceEntry>>> {
  const resolvedNowMs = nowMs ?? Date.now();
  const keys: string[] = [];
  for (const chain of chains) {
    const id = DEFILLAMA_NATIVE_IDS[chain];
    if (id !== undefined && !keys.includes(`coingecko:${id}`)) {
      keys.push(`coingecko:${id}`);
    }
  }
  if (keys.length === 0) {
    const entries: Partial<Record<ChainId, PriceEntry>> = {};
    for (const chain of chains) {
      entries[chain] = { status: 'unavailable', reason: 'missing' };
    }
    return entries;
  }
  const result = await fetchJson(
    fetchFn,
    `${DEFILLAMA_BASE_URL}/prices/current/${keys.join(',')}`,
  );
  if (result.status === 'error') {
    const entries: Partial<Record<ChainId, PriceEntry>> = {};
    for (const chain of chains) {
      entries[chain] = { ...result.entries };
    }
    return entries;
  }
  return parseDefiLlamaResponse(result.payload, chains, resolvedNowMs);
}

export async function fetchDexScreenerNativePrices(
  fetchFn: FetchFn,
  chains: readonly ChainId[],
  nowMs?: number,
): Promise<Partial<Record<ChainId, PriceEntry>>> {
  const resolvedNowMs = nowMs ?? Date.now();
  const merged: Partial<Record<ChainId, PriceEntry>> = {};
  await Promise.all(
    chains.map(async (chain) => {
      const wrapped = NATIVE_WRAPPED_TOKENS[chain];
      if (wrapped === undefined) {
        merged[chain] = { status: 'unavailable', reason: 'missing' };
        return;
      }
      const result = await fetchJson(
        fetchFn,
        `${DEXSCREENER_BASE_URL}/tokens/v1/${wrapped.dexChain}/${wrapped.contract}`,
      );
      merged[chain] =
        result.status === 'error'
          ? { ...result.entries }
          : parseDexScreenerNativeResponse(
              result.payload,
              chain,
              wrapped.contract,
              resolvedNowMs,
            );
    }),
  );
  return merged;
}

/**
 * One fetch of a Coinbase product ticker, shared by the chains that map
 * to it (see fetchCoinbasePrices: ~15 chains share ETH-USD).
 */
async function fetchCoinbaseProductTicker(fetchFn: FetchFn, productId: string) {
  return fetchJson(
    fetchFn,
    `${COINBASE_BASE_URL}/products/${productId}/ticker`,
  );
}

/**
 * Coinbase Exchange ticker for one chain's product (Lane B V4: the
 * LTC-only fetch generalised — every chain in COINBASE_PRODUCT_IDS
 * gets its own product ticker, parsed by the already-generic
 * parseCoinbaseResponse). A chain with no product is unavailable
 * without a fetch.
 */
export async function fetchCoinbasePrice(
  fetchFn: FetchFn,
  chain: ChainId,
  nowMs?: number,
): Promise<PriceEntry> {
  const resolvedNowMs = nowMs ?? Date.now();
  const productId = COINBASE_PRODUCT_IDS[chain];
  if (productId === undefined) {
    return { status: 'unavailable', reason: 'missing' };
  }
  const result = await fetchCoinbaseProductTicker(fetchFn, productId);
  if (result.status === 'error') {
    return { ...result.entries };
  }
  return parseCoinbaseResponse(result.payload, chain, resolvedNowMs);
}

/**
 * One Coinbase ticker per distinct product, concurrently — same shape
 * as the DexScreener leg (a map back, so the caller takes fresh
 * entries), but deduped by product: ~15 chains share ETH-USD, so the
 * old per-chain fan-out fired the hottest ticker 15x per price fetch
 * (the cross-check leg already dedupes this way; the price leg did
 * not). Chains sharing a product share the quote, each parsed for its
 * own chain. A failed ticker yields the error entry for all its chains.
 */
export async function fetchCoinbasePrices(
  fetchFn: FetchFn,
  chains: readonly ChainId[],
  nowMs?: number,
): Promise<Partial<Record<ChainId, PriceEntry>>> {
  const resolvedNowMs = nowMs ?? Date.now();
  const merged: Partial<Record<ChainId, PriceEntry>> = {};
  const byProduct = new Map<string, ChainId[]>();
  for (const chain of chains) {
    const productId = COINBASE_PRODUCT_IDS[chain];
    if (productId === undefined) {
      merged[chain] = { status: 'unavailable', reason: 'missing' };
      continue;
    }
    const group = byProduct.get(productId);
    if (group !== undefined) group.push(chain);
    else byProduct.set(productId, [chain]);
  }
  await Promise.all(
    [...byProduct.entries()].map(async ([productId, productChains]) => {
      const result = await fetchCoinbaseProductTicker(fetchFn, productId);
      for (const chain of productChains) {
        merged[chain] =
          result.status === 'error'
            ? { ...result.entries }
            : parseCoinbaseResponse(result.payload, chain, resolvedNowMs);
      }
    }),
  );
  return merged;
}

/**
 * Deep Audit 2 (U-PRICE): ChainId -> Coinbase Exchange USD product
 * for the CoinLore cross-check. The products are exactly the
 * COINBASE_CHART_PRODUCTS entries (verified live 2026-11-28),
 * re-keyed by chain because PRICE_IDS (the CoinGecko-id map) lives
 * in prices.ts and this module must not import values from it (the
 * prices <-> price-fallbacks cycle stays broken). Only chains with
 * a CoinLore id are listed — the check only runs on CoinLore
 * quotes. Chains with no live product here (TRX, CELO, Gnosis,
 * Fantom, Ronin, …) keep their CoinLore quote unchecked.
 */
const COINBASE_CROSSCHECK_PRODUCTS: Partial<Record<ChainId, string>> = {
  btc: 'BTC-USD',
  eth: 'ETH-USD',
  arb: 'ETH-USD',
  op: 'ETH-USD',
  base: 'ETH-USD',
  linea: 'ETH-USD',
  scroll: 'ETH-USD',
  aurora: 'ETH-USD',
  zksync: 'ETH-USD',
  zora: 'ETH-USD',
  mode: 'ETH-USD',
  arbnova: 'ETH-USD',
  worldchain: 'ETH-USD',
  manta: 'ETH-USD',
  unichain: 'ETH-USD',
  ink: 'ETH-USD',
  abstract: 'ETH-USD',
  soneium: 'ETH-USD',
  boba: 'ETH-USD',
  taiko: 'ETH-USD',
  hemi: 'ETH-USD',
  bob: 'ETH-USD',
  bsc: 'BNB-USD',
  opbnb: 'BNB-USD',
  sol: 'SOL-USD',
  avax: 'AVAX-USD',
  doge: 'DOGE-USD',
  cronos: 'CRO-USD',
  kava: 'KAVA-USD',
  filecoin: 'FIL-USD',
  berachain: 'BERA-USD',
  sei: 'SEI-USD',
  seicosmos: 'SEI-USD',
  apechain: 'APE-USD',
  sonic: 'S-USD',
  hyperevm: 'HYPE-USD',
  immutable: 'IMX-USD',
  chiliz: 'CHZ-USD',
  etc: 'ETC-USD',
  flare: 'FLR-USD',
  flowevm: 'FLOW-USD',
  cosmos: 'ATOM-USD',
  osmosis: 'OSMO-USD',
  xrp: 'XRP-USD',
  stellar: 'XLM-USD',
  polkadot: 'DOT-USD',
  near: 'NEAR-USD',
  aptos: 'APT-USD',
  tezos: 'XTZ-USD',
  algorand: 'ALGO-USD',
  hedera: 'HBAR-USD',
  injective: 'INJ-USD',
  celestia: 'TIA-USD',
  axelar: 'AXL-USD',
  cardano: 'ADA-USD',
  starknet: 'STRK-USD',
  metis: 'METIS-USD',
  mantle: 'MANTLE-USD',
};

/**
 * Deep Audit 2 (U-PRICE): the CoinLore cross-check tickers. One
 * fetch per distinct product; chains sharing a product share the
 * quote. A failed or unparseable ticker yields an unavailable entry
 * for its chains, never a throw — the caller keeps CoinLore then.
 */
export async function fetchCoinbaseCrosscheckTickers(
  fetchFn: FetchFn,
  chains: readonly ChainId[],
  nowMs?: number,
): Promise<Partial<Record<ChainId, PriceEntry>>> {
  const resolvedNowMs = nowMs ?? Date.now();
  const merged: Partial<Record<ChainId, PriceEntry>> = {};
  const byProduct = new Map<string, ChainId[]>();
  for (const chain of chains) {
    const product = COINBASE_CROSSCHECK_PRODUCTS[chain];
    if (product === undefined) {
      merged[chain] = { status: 'unavailable', reason: 'missing' };
      continue;
    }
    const list = byProduct.get(product) ?? [];
    list.push(chain);
    byProduct.set(product, list);
  }
  await Promise.all(
    [...byProduct.entries()].map(async ([product, productChains]) => {
      const result = await fetchJson(
        fetchFn,
        `${COINBASE_BASE_URL}/products/${product}/ticker`,
      );
      if (result.status === 'error') {
        for (const chain of productChains) merged[chain] = { ...result.entries };
        return;
      }
      const payload = result.payload;
      const price = isRecord(payload) ? validUsdPrice(ownValue(payload, 'price')) : null;
      for (const chain of productChains) {
        merged[chain] =
          price === null
            ? { status: 'unavailable', reason: 'invalid-price' }
            : buildFreshQuote(chain, PRICE_ASSET_IDS[chain], product, price, 'Coinbase', resolvedNowMs);
      }
    }),
  );
  return merged;
}

/**
 * Chart fallback: CoinGecko id -> Coinbase Exchange USD product for
 * the candles endpoint (chart reliability fix, 2026-11-28).
 * Each product below was verified live the same day from the
 * /products list plus a candles probe: the newest daily candle was
 * under a day old. Only ids whose candles are current are mapped —
 * a listed product with dead candles is worse than none, because it
 * burns a call and still draws nothing.
 *
 * Excluded live (do not re-add without a fresh candles probe):
 * - usd-coin (USDC-USD candles answer NotFound) and tron (TRX-USD
 *   NotFound) — the endpoint has no candles for the pair at all.
 * - wrapped-bitcoin (WBTC-USD newest candle 2024-12-19), dai
 *   (DAI-USD newest ~2026-05-03), ronin (RONIN-USD 243 days old),
 *   iotex (IOTX-USD 66 days old) — listed but no current candles.
 * - weth (no WETH-USD product), fantom (no FTM-USD), celo (no
 *   CELO-USD), xdai (no XDAI-USD) — no product to map to.
 * ETH-native chains share the `ethereum` id, so one entry covers
 * them all; the same holds for the other shared ids.
 */
const COINBASE_CHART_PRODUCTS: Record<string, string> = {
  bitcoin: 'BTC-USD',
  ethereum: 'ETH-USD',
  solana: 'SOL-USD',
  binancecoin: 'BNB-USD',
  'polygon-ecosystem-token': 'POL-USD',
  'avalanche-2': 'AVAX-USD',
  litecoin: 'LTC-USD',
  dogecoin: 'DOGE-USD',
  'the-open-network': 'TON-USD',
  'crypto-com-chain': 'CRO-USD',
  kava: 'KAVA-USD',
  filecoin: 'FIL-USD',
  'berachain-bera': 'BERA-USD',
  'sei-network': 'SEI-USD',
  apecoin: 'APE-USD',
  'sonic-3': 'S-USD',
  hyperliquid: 'HYPE-USD',
  monad: 'MON-USD',
  'immutable-x': 'IMX-USD',
  chiliz: 'CHZ-USD',
  'ethereum-classic': 'ETC-USD',
  'flare-networks': 'FLR-USD',
  zetachain: 'ZETA-USD',
  flow: 'FLOW-USD',
  cosmos: 'ATOM-USD',
  osmosis: 'OSMO-USD',
  ripple: 'XRP-USD',
  stellar: 'XLM-USD',
  polkadot: 'DOT-USD',
  near: 'NEAR-USD',
  aptos: 'APT-USD',
  tezos: 'XTZ-USD',
  algorand: 'ALGO-USD',
  'hedera-hashgraph': 'HBAR-USD',
  'injective-protocol': 'INJ-USD',
  celestia: 'TIA-USD',
  axelar: 'AXL-USD',
  cardano: 'ADA-USD',
  mantle: 'MANTLE-USD',
  'metis-token': 'METIS-USD',
  starknet: 'STRK-USD',
  tether: 'USDT-USD',
  chainlink: 'LINK-USD',
  uniswap: 'UNI-USD',
};

/**
 * Parse a Coinbase Exchange /candles payload into chart points. The
 * endpoint returns newest-first `[time, low, high, open, close,
 * volume]` arrays with time in epoch SECONDS; the chart plots the
 * candle CLOSE, one point per candle inside the window, oldest
 * first. Only finite [time, close] pairs with a positive close
 * survive; fewer than two points in the window is not a chart —
 * `unavailable`, never a line through one point or a flat line
 * invented from a single price. A non-array payload (the endpoint
 * answers `{"message":"NotFound"}` for pairs without candles) is
 * `unavailable` too.
 */
export function parseCoinbaseCandles(
  payload: unknown,
  nowMs: number,
  days = 7,
): PriceHistoryResult {
  // Iter42: bound the raw array (see parsePriceHistory).
  if (!Array.isArray(payload) || payload.length > 10_000) {
    return { status: 'unavailable' };
  }
  const windowStartMs = nowMs - days * 86_400_000;
  const points: PriceHistoryPoint[] = [];
  for (const candle of payload) {
    if (!Array.isArray(candle) || candle.length < 5) continue;
    const timeSeconds = candle[0];
    const close = candle[4];
    if (
      typeof timeSeconds !== 'number' ||
      !Number.isFinite(timeSeconds) ||
      typeof close !== 'number' ||
      !Number.isFinite(close) ||
      close <= 0
    ) {
      continue;
    }
    const timeMs = timeSeconds * 1000;
    if (timeMs < windowStartMs || timeMs > nowMs) continue;
    points.push({ timeMs, price: close });
  }
  points.sort((a, b) => a.timeMs - b.timeMs);
  if (points.length < 2) return { status: 'unavailable' };
  return { status: 'ok', source: 'Coinbase', points };
}

/**
 * S2 (UI/UX next-phase, Lane 2A): the Coinbase candles granularity
 * follows the window, so the fallback line is no longer a handful
 * of daily closes — hourly closes for a week, six-hourly for a
 * month, daily beyond that. Verified live 2026-12-02: the endpoint
 * answers ~350 candles newest-first at every granularity (hourly
 * newest 13:00 UTC, six-hourly newest 12:00 UTC, both current),
 * so each band below is the finest grain whose candle count still
 * covers the whole window (7D hourly is 168 candles, 30D
 * six-hourly is 120). One call either way — the same budget, real
 * sampling, never invented points.
 */
export function coinbaseCandlesGranularity(days: number): number {
  if (days <= 7) return 3600;
  if (days <= 30) return 21600;
  return 86400;
}

/**
 * Chart history from Coinbase Exchange candles, for a CoinGecko id
 * with a mapped product. Keyless, CORS
 * `access-control-allow-origin: *`, and the origin is already in
 * CSP connect-src (the ticker leg uses it). An unmapped id is
 * `unavailable` without a fetch — there is no product to ask for.
 * A failed fetch maps through the shared fetchJson shape: a 429 is
 * `rate-limited`, other failures keep their reason, so the caller
 * can report the primary source's failure honestly.
 */
export async function fetchCoinbaseChartHistory(
  fetchFn: FetchFn,
  coingeckoId: string,
  days = 7,
  nowMs?: number,
): Promise<PriceHistoryResult> {
  const product = COINBASE_CHART_PRODUCTS[coingeckoId];
  if (product === undefined) return { status: 'unavailable' };
  const resolvedNowMs = nowMs ?? Date.now();
  const result = await fetchJson(
    fetchFn,
    `${COINBASE_BASE_URL}/products/${product}/candles?granularity=${coinbaseCandlesGranularity(days)}`,
  );
  if (result.status === 'error') {
    return { status: 'error', reason: result.entries.reason };
  }
  return parseCoinbaseCandles(result.payload, resolvedNowMs, days);
}

/**
 * Second chart fallback: DefiLlama coins chart for the stablecoin
 * ids Coinbase has no candles for (usd-coin, tether — USDC-USD and
 * USDT-USD both 404). This leg replaces the Bitstamp OHLC leg
 * (S4-02, 2026-12-04) on 2026-12-14: a live-origin browser probe
 * on 2026-12-14 found the Bitstamp fetch failing from the wallet
 * origin (server-side it answered a 403 bot-wall with no CORS
 * header that day), so the leg was dead where it matters.
 * DefiLlama is already a wired price leg and its origin is already
 * pinned in CSP connect-src, so the replacement adds no origin.
 * Verified live 2026-12-14 from hard-stone with the wallet Origin:
 * GET coins.llama.fi/chart/coingecko:usd-coin?span=288&period=5m
 * answers 200, CORS reflects the origin, 287 five-minute points
 * around $0.9999; tether span/period 288/5m, 168/1h, 120/6h and
 * 365/1d answer 287/168/120/365 points around $0.9993-$1.0001.
 * The map stays allowlist-only, never derived from a symbol, so a
 * wrong series can never slip in. A series that stops answering
 * degrades to `unavailable` through the shared fetch shape, never
 * to a guessed price.
 */
const DEFILLAMA_CHART_IDS: Record<string, string> = {
  'usd-coin': 'coingecko:usd-coin',
  tether: 'coingecko:tether',
};

/**
 * Parse a DefiLlama /chart payload into chart points. The endpoint
 * returns `{ coins: { 'coingecko:<id>': { symbol, confidence,
 * prices: [{ timestamp, price }] } } }` with timestamp in epoch
 * SECONDS; the chart plots one point per sample inside the window,
 * oldest first. Only finite [time, price] pairs with a positive
 * price survive; fewer than two points in the window is not a
 * chart — `unavailable`, never a line through one point or a flat
 * line invented from a single price. A non-object payload, a
 * missing coin entry or a non-array prices field is `unavailable`
 * too.
 */
export function parseDefiLlamaChart(
  payload: unknown,
  coingeckoId: string,
  nowMs: number,
  days = 7,
): PriceHistoryResult {
  if (!isRecord(payload)) return { status: 'unavailable' };
  const coins = ownValue(payload, 'coins');
  if (!isRecord(coins)) return { status: 'unavailable' };
  const coin = ownValue(coins, `coingecko:${coingeckoId}`);
  if (!isRecord(coin)) return { status: 'unavailable' };
  const prices = ownValue(coin, 'prices');
  // Iter42: bound the raw array (see parsePriceHistory).
  if (!Array.isArray(prices) || prices.length > 10_000) {
    return { status: 'unavailable' };
  }
  const windowStartMs = nowMs - days * 86_400_000;
  const points: PriceHistoryPoint[] = [];
  for (const sample of prices) {
    if (!isRecord(sample)) continue;
    // Iter42: Number() coerced true to a price of 1 and
    // hex/padded strings to figures; the sibling chart
    // parsers require typeof number, and so does this one.
    const timeSeconds = ownValue(sample, 'timestamp');
    const price = ownValue(sample, 'price');
    if (
      typeof timeSeconds !== 'number' ||
      !Number.isFinite(timeSeconds) ||
      typeof price !== 'number' ||
      !Number.isFinite(price) ||
      price <= 0
    ) {
      continue;
    }
    const timeMs = timeSeconds * 1000;
    if (timeMs < windowStartMs || timeMs > nowMs) continue;
    points.push({ timeMs, price });
  }
  points.sort((a, b) => a.timeMs - b.timeMs);
  if (points.length < 2) return { status: 'unavailable' };
  return { status: 'ok', source: 'DefiLlama', points };
}

/**
 * The DefiLlama chart period follows the window, the same ladder
 * the retired Bitstamp step used — five-minute samples for a day
 * (matching CoinGecko's 288 five-minute 24H points), hourly for a
 * week, six-hourly for a month, daily beyond.
 */
export function defiLlamaChartPeriod(days: number): string {
  if (days <= 1) return '5m';
  if (days <= 7) return '1h';
  if (days <= 30) return '6h';
  return '1d';
}

/** How many DefiLlama samples the period above needs per window. */
export function defiLlamaChartSpan(days: number): number {
  if (days <= 1) return 288;
  if (days <= 7) return 168;
  if (days <= 30) return 120;
  return 365;
}

/**
 * Chart history from the DefiLlama coins chart, for a CoinGecko id
 * with a mapped series. Keyless; CORS reflects the wallet origin
 * (verified live 2026-12-14, see the map note). An unmapped id is
 * `unavailable` without a fetch — there is no series to ask for. A
 * failed fetch maps through the shared fetchJson shape: a 429 is
 * `rate-limited`, other failures keep their reason, so the caller
 * can report the primary source's failure honestly.
 */
export async function fetchDefiLlamaChartHistory(
  fetchFn: FetchFn,
  coingeckoId: string,
  days = 7,
  nowMs?: number,
): Promise<PriceHistoryResult> {
  const series = DEFILLAMA_CHART_IDS[coingeckoId];
  if (series === undefined) return { status: 'unavailable' };
  const resolvedNowMs = nowMs ?? Date.now();
  const result = await fetchJson(
    fetchFn,
    `${DEFILLAMA_BASE_URL}/chart/${series}?span=${defiLlamaChartSpan(days)}&period=${defiLlamaChartPeriod(days)}`,
  );
  if (result.status === 'error') {
    return { status: 'error', reason: result.entries.reason };
  }
  return parseDefiLlamaChart(result.payload, coingeckoId, resolvedNowMs, days);
}

/**
 * Fill the gaps in a CoinGecko price map from the fallbacks, in
 * the order the live research justifies: CoinLore batch first,
 * then — in parallel, since they touch disjoint chain sets —
 * the Coinbase cross-check of the CoinLore quotes, DexScreener per
 * wrapped native, TonAPI for TON, Coinbase for every chain with a
 * Coinbase product, and DefiLlama for the fourteen chains in its map
 * (the nine no other leg covers alone, plus Polygon, Monad,
 * ZetaChain, Plasma and Pharos). The merge applies DefiLlama BEFORE
 * Coinbase (token-feed follow-up, 2026-12-08): the chains with both
 * DefiLlama and Coinbase legs are Monad, ZetaChain, Plasma and
 * Pharos, and DefiLlama
 * tracked CoinGecko within 0.25% live 2026-12-08 while the Coinbase ZETA-USD
 * last-trade ticker lagged ~10% during that day's move — so a
 * fresh DefiLlama quote wins the row and a fresh Coinbase quote
 * only fills a chain DefiLlama did not price. Polygon's DexScreener
 * WPOL leg merges before DefiLlama, so a WPOL quote still wins when
 * it answers and DefiLlama only fills a load it left unpriced. A chain whose
 * CoinGecko quote is already fresh is never re-fetched. A chain no
 * fallback prices keeps its original CoinGecko entry — the honest
 * expired/error/unavailable state, never an invented price. One
 * provider's failure never blocks the others: each leg is caught
 * and the merge continues with the chains it did price.
 */
/**
 * Deep Audit 2 (U-PRICE): CoinLore carries no timestamp, so a stale
 * provider value arrives stamped fresh — live, native ETH sat ~19%
 * above the Coinbase chart while WETH priced live two rows below
 * it. A Coinbase quote wins over a CoinLore quote when the two
 * disagree by more than this: the live exchange ticker beats a
 * timestamp-less aggregator. Pure, so the rule is unit-testable.
 */

/**
 * GeckoTerminal + Jupiter legs (owner decision 2026-12-15: "Add both
 * gecko terminal and Jupiter for price sources, accept whatever
 * terms"). Both keyless, browser-direct, CORS verified live
 * 2026-12-15 with the wallet origin; no server key ships in the
 * bundle. Attribution: quotes self-label GeckoTerminal / Jupiter in
 * the Price sources provenance line ("Powered by ..."), which is
 * where CoinGecko attribution already lives.
 *
 * GeckoTerminal keyless limit is ~5 calls/min per IP, dynamic, and
 * CoinGecko says keyless is not for scheduled polling — so this leg
 * is last-resort only: it runs after every other leg, only for
 * chains still unpriced, at most GECKOTERMINAL_MAX_CHAINS_PER_RUN
 * chains, and at most one call per GECKOTERMINAL_MIN_INTERVAL_MS
 * across runs. Native coins price via their wrapped contract
 * (NATIVE_WRAPPED_TOKENS) on the mapped GeckoTerminal network.
 * Jupiter Price v3 is Solana-only: SOL via the wrapped-SOL mint,
 * keyless 0.5 req/s, throttled to one call per
 * JUPITER_MIN_INTERVAL_MS. Missing token = absent from the payload
 * on both APIs: that is unavailable, never a guessed price.
 */
export const GECKOTERMINAL_BASE_URL = 'https://api.geckoterminal.com/api/v2';
export const JUPITER_PRICE_BASE_URL = 'https://api.jup.ag/price/v3';
export const GECKOTERMINAL_MIN_INTERVAL_MS = 15_000;
export const GECKOTERMINAL_MAX_CHAINS_PER_RUN = 4;
export const JUPITER_MIN_INTERVAL_MS = 2_000;
export const JUPITER_SOL_MINT =
  'So11111111111111111111111111111111111111112';

/** Bawa chain -> GeckoTerminal network id (verified live 2026-12-15
 *  for eth/bsc/polygon_pos/solana; the rest are GeckoTerminal's
 *  documented ids for the same networks). Unmapped chains skip. */
export const GECKOTERMINAL_NETWORK_IDS: Partial<Record<ChainId, string>> = {
  eth: 'eth',
  bsc: 'bsc',
  matic: 'polygon_pos',
  arb: 'arbitrum',
  op: 'optimism',
  base: 'base',
  avax: 'avax',
  sol: 'solana',
  celo: 'celo',
  scroll: 'scroll',
  mantle: 'mantle',
  fantom: 'fantom',
  cronos: 'cronos',
};

let lastGeckoTerminalCallAtMs = 0;
let lastJupiterCallAtMs = 0;

export function resetGeckoJupiterThrottleForTests(): void {
  lastGeckoTerminalCallAtMs = 0;
  lastJupiterCallAtMs = 0;
}

/** Parse a GeckoTerminal simple token_price payload for one chain.
 *  Shape: { data: { attributes: { token_prices: { <lowercase
 *  address>: "<usd string>" } } } }. Absent address = missing. */
export function parseGeckoTerminalResponse(
  payload: unknown,
  chain: ChainId,
  contract: string,
  nowMs: number,
): PriceEntry {
  const data = isRecord(payload) ? ownValue(payload, 'data') : undefined;
  const attributes = isRecord(data) ? ownValue(data, 'attributes') : undefined;
  const prices = isRecord(attributes)
    ? ownValue(attributes, 'token_prices')
    : undefined;
  if (!isRecord(prices)) return { status: 'error', reason: 'provider' };
  // Iteration 54: exact key first; the identity key only folds
  // hex contracts, so a case-variant mint never prices this one.
  const raw =
    ownValue(prices, contract) ??
    ownValue(prices, contractIdentity(chain, contract));
  if (raw === undefined) return { status: 'unavailable', reason: 'missing' };
  const price = validUsdPrice(raw);
  if (price === null) return { status: 'unavailable', reason: 'invalid-price' };
  return buildFreshQuote(
    chain,
    PRICE_ASSET_IDS[chain],
    contract,
    price,
    'GeckoTerminal',
    nowMs,
  );
}

export async function fetchGeckoTerminalPrices(
  fetchFn: FetchFn,
  chains: readonly ChainId[],
  nowMs?: number,
): Promise<Partial<Record<ChainId, PriceEntry>>> {
  const resolvedNowMs = nowMs ?? Date.now();
  const entries: Partial<Record<ChainId, PriceEntry>> = {};
  const mapped = chains.filter(
    (chain) =>
      GECKOTERMINAL_NETWORK_IDS[chain] !== undefined &&
      NATIVE_WRAPPED_TOKENS[chain] !== undefined,
  );
  for (const chain of chains) {
    if (!mapped.includes(chain)) {
      entries[chain] = { status: 'unavailable', reason: 'missing' };
    }
  }
  for (const chain of mapped.slice(0, GECKOTERMINAL_MAX_CHAINS_PER_RUN)) {
    if (resolvedNowMs - lastGeckoTerminalCallAtMs < GECKOTERMINAL_MIN_INTERVAL_MS) {
      entries[chain] = { status: 'error', reason: 'rate-limited' };
      continue;
    }
    lastGeckoTerminalCallAtMs = resolvedNowMs;
    const network = GECKOTERMINAL_NETWORK_IDS[chain] as string;
    const contract = (NATIVE_WRAPPED_TOKENS[chain] as { contract: string })
      .contract;
    const result = await fetchJson(
      fetchFn,
      `${GECKOTERMINAL_BASE_URL}/simple/networks/${network}/token_price/${contract}`,
    );
    entries[chain] =
      result.status === 'error'
        ? { ...result.entries }
        : parseGeckoTerminalResponse(
            result.payload,
            chain,
            contract,
            resolvedNowMs,
          );
  }
  return entries;
}

/** Parse a Jupiter Price v3 payload for SOL. Shape:
 *  { <mint>: { usdPrice, priceChange24h, liquidity, ... } }.
 *  Absent mint = missing (unreliable/untraded tokens are omitted). */
export function parseJupiterResponse(
  payload: unknown,
  nowMs: number,
): PriceEntry {
  const entry = isRecord(payload)
    ? ownValue(payload, JUPITER_SOL_MINT)
    : undefined;
  if (!isRecord(entry)) return { status: 'unavailable', reason: 'missing' };
  const price = validUsdPrice(ownValue(entry, 'usdPrice'));
  if (price === null) return { status: 'unavailable', reason: 'invalid-price' };
  const quote = buildFreshQuote(
    'sol',
    PRICE_ASSET_IDS['sol'],
    JUPITER_SOL_MINT,
    price,
    'Jupiter',
    nowMs,
  );
  const change = ownValue(entry, 'priceChange24h');
  if (quote.status === 'fresh' && typeof change === 'number' && Number.isFinite(change)) {
    quote.quote.change24hPct = change;
  }
  return quote;
}

export async function fetchJupiterSolPrice(
  fetchFn: FetchFn,
  nowMs?: number,
): Promise<PriceEntry> {
  const resolvedNowMs = nowMs ?? Date.now();
  if (resolvedNowMs - lastJupiterCallAtMs < JUPITER_MIN_INTERVAL_MS) {
    return { status: 'error', reason: 'rate-limited' };
  }
  lastJupiterCallAtMs = resolvedNowMs;
  const result = await fetchJson(
    fetchFn,
    `${JUPITER_PRICE_BASE_URL}?ids=${JUPITER_SOL_MINT}`,
  );
  return result.status === 'error'
    ? { ...result.entries }
    : parseJupiterResponse(result.payload, resolvedNowMs);
}

export const PRICE_CROSSCHECK_DIVERGENCE = 0.05;

export function coinbaseDivergesFromCoinLore(
  coinloreUsd: string,
  coinbaseUsd: string,
): boolean {
  const coinlore = Number(coinloreUsd);
  const coinbase = Number(coinbaseUsd);
  if (!Number.isFinite(coinlore) || !Number.isFinite(coinbase) || coinbase <= 0) {
    return false;
  }
  return Math.abs(coinlore - coinbase) / coinbase > PRICE_CROSSCHECK_DIVERGENCE;
}

/**
 * Cross-check throttle (blockers+reverify Batch 2, 2026-12-13):
 * the Coinbase cross-check of CoinLore quotes fired ~25 ticker
 * calls on every 60 s price poll — the main driver of the
 * Coinbase 429 storm (x78 in 8 min live). A CoinLore quote is
 * fresh for 10 minutes, so checking it more often than that
 * buys nothing: the cross-check now runs at most once per
 * 10 minutes per page, and the per-host cooldown in
 * price-helpers.ts stops it entirely while Coinbase is limiting.
 */
const CROSSCHECK_MIN_INTERVAL_MS = 600_000;
let lastCrosscheckAtMs = 0;

/** Test-only: re-arm the cross-check throttle. */
export function resetCrosscheckThrottleForTests(): void {
  lastCrosscheckAtMs = 0;
}

export async function applyPriceFallbacks(
  fetchFn: FetchFn,
  cgEntries: PriceMap,
  nowMs?: number,
): Promise<PriceMap> {
  const resolvedNowMs = nowMs ?? Date.now();
  const merged: PriceMap = { ...cgEntries };
  const isFresh = (chain: ChainId): boolean =>
    merged[chain]?.status === 'fresh';
  const needing = (Object.keys(merged) as ChainId[]).filter(
    (chain) => !isFresh(chain),
  );
  if (needing.length === 0) return merged;

  const takeFresh = (
    chain: ChainId,
    entry: PriceEntry | undefined,
  ): void => {
    if (entry?.status === 'fresh' && !isFresh(chain)) merged[chain] = entry;
  };
  const stillNeeding = (): ChainId[] =>
    (Object.keys(merged) as ChainId[]).filter((chain) => !isFresh(chain));

  // Legs run cheapest-first and each leg only asks for chains the
  // earlier legs left unpriced (blockers+reverify Batch 2,
  // 2026-12-13). The old shape fired every leg in parallel for
  // every not-fresh chain: ~25 Coinbase cross-check tickers plus
  // ~30 Coinbase fallback tickers plus 19 DexScreener calls per
  // 60 s poll, most of them for chains CoinLore had already
  // priced — Coinbase 429 x78 in 8 minutes live. Now: CoinLore
  // (1 batched call), DexScreener (per still-missing chain —
  // usually only Polygon/PulseChain survive CoinLore),
  // DefiLlama (1 batched call), TonAPI (TON), Coinbase (per
  // still-missing product — usually a handful), and the
  // cross-check last, throttled above. Merge preference is
  // unchanged: DexScreener still wins Polygon, DefiLlama still
  // wins over Coinbase where both cover a chain, because each
  // runs before the leg it beats and takeFresh never
  // overwrites. One leg failing never blocks the
  // others: each catches its own errors.
  const coinLoreChains = needing.filter(
    (chain) => COINLORE_NATIVE_IDS[chain] !== undefined,
  );
  try {
    if (coinLoreChains.length > 0) {
      const entries = await fetchCoinLorePrices(
        fetchFn,
        coinLoreChains,
        resolvedNowMs,
      );
      for (const chain of coinLoreChains) takeFresh(chain, entries[chain]);
    }
  } catch {
    // CoinLore down: the later legs still run.
  }

  const dexChains = stillNeeding().filter(
    (chain) => NATIVE_WRAPPED_TOKENS[chain] !== undefined,
  );
  try {
    if (dexChains.length > 0) {
      const entries = await fetchDexScreenerNativePrices(
        fetchFn,
        dexChains,
        resolvedNowMs,
      );
      for (const chain of dexChains) takeFresh(chain, entries[chain]);
    }
  } catch {
    // DexScreener down: the later legs still run.
  }

  const defiLlamaChains = stillNeeding().filter(
    (chain) => DEFILLAMA_NATIVE_IDS[chain] !== undefined,
  );
  try {
    if (defiLlamaChains.length > 0) {
      const entries = await fetchDefiLlamaPrices(
        fetchFn,
        defiLlamaChains,
        resolvedNowMs,
      );
      for (const chain of defiLlamaChains) takeFresh(chain, entries[chain]);
    }
  } catch {
    // DefiLlama down: the later legs still run.
  }

  try {
    if (!isFresh('ton')) {
      const entries = await fetchTonJettonPrices(
        fetchFn,
        [{ key: 'ton', contract: 'TON' }],
        resolvedNowMs,
      );
      takeFresh('ton', entries['ton']);
    }
  } catch {
    // TonAPI down: keep the CoinGecko entry for TON.
  }

  const coinbaseChains = stillNeeding().filter(
    (chain) => COINBASE_PRODUCT_IDS[chain] !== undefined,
  );
  try {
    if (coinbaseChains.length > 0) {
      const entries = await fetchCoinbasePrices(
        fetchFn,
        coinbaseChains,
        resolvedNowMs,
      );
      for (const chain of coinbaseChains) takeFresh(chain, entries[chain]);
    }
  } catch {
    // Coinbase down: keep the entries the earlier legs won.
  }

  try {
    if (!isFresh('sol')) {
      takeFresh('sol', await fetchJupiterSolPrice(fetchFn, resolvedNowMs));
    }
  } catch {
    // Jupiter down: keep the entries the earlier legs won.
  }

  const geckoChains = stillNeeding().filter(
    (chain) =>
      GECKOTERMINAL_NETWORK_IDS[chain] !== undefined &&
      NATIVE_WRAPPED_TOKENS[chain] !== undefined,
  );
  try {
    if (geckoChains.length > 0) {
      const entries = await fetchGeckoTerminalPrices(
        fetchFn,
        geckoChains,
        resolvedNowMs,
      );
      for (const chain of geckoChains) takeFresh(chain, entries[chain]);
    }
  } catch {
    // GeckoTerminal down: keep the entries the earlier legs won.
  }

  // Deep Audit 2 (U-PRICE) cross-check, throttled: replaces a
  // CoinLore quote only when the live Coinbase ticker disagrees
  // by more than 5% (see coinbaseDivergesFromCoinLore); a failed
  // or skipped check keeps the CoinLore quote.
  const checkChains = coinLoreChains.filter(
    (chain) =>
      merged[chain]?.status === 'fresh' &&
      merged[chain].quote.source === 'CoinLore' &&
      COINBASE_CROSSCHECK_PRODUCTS[chain] !== undefined,
  );
  if (
    checkChains.length > 0 &&
    resolvedNowMs - lastCrosscheckAtMs >= CROSSCHECK_MIN_INTERVAL_MS
  ) {
    lastCrosscheckAtMs = resolvedNowMs;
    try {
      const tickers = await fetchCoinbaseCrosscheckTickers(
        fetchFn,
        checkChains,
        resolvedNowMs,
      );
      for (const chain of checkChains) {
        const coinbase = tickers[chain];
        const current = merged[chain];
        if (
          coinbase?.status === 'fresh' &&
          current?.status === 'fresh' &&
          coinbaseDivergesFromCoinLore(
            current.quote.usdPrice,
            coinbase.quote.usdPrice,
          )
        ) {
          merged[chain] = coinbase;
        }
      }
    } catch {
      // Coinbase down: keep the CoinLore quotes.
    }
  }

  return merged;
}
