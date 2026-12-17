/**
 * Token verification by contract address (token-verify Lane A,
 * 2026-11-24) — the way the real swaps do it.
 *
 * A token is verified by MEMBERSHIP in a trusted list, checked by
 * exact chain + contract — never by name or symbol, which fakes copy.
 * Every leg is fail-closed: a fetch that fails, rate-limits or
 * returns an unexpected shape is skipped, never treated as verified.
 * Lists are fetched at most once per page load (module-level caches);
 * a list that changes is picked up on the next load, never from a
 * stale local copy.
 *
 * The model, per swap (researched first-hand 2026-11-24):
 *
 * - Jupiter Strict (Solana): the Strict list is the tokens tagged
 *   "wormhole", "original-registry" or "community" in Jupiter's All
 *   list (jup-ag/token-list, README-developers.md). The live Token
 *   List API (tokens.jup.ag) is DNS-unreachable from this egress and
 *   its successor (api.jup.ag/tokens/v2) needs an API key, so the
 *   implemented check is membership in the published community list,
 *   validated-tokens.csv, fetched live from the repo — BONK is in it,
 *   a copycat mint is not. The CSV was last updated 2025-04-21
 *   (Jupiter moved verification to VRFD), so it only ever ADDS
 *   verification for older community-validated tokens; a newer
 *   memecoin is verified by CoinGecko or 1inch instead. Jupiter's
 *   banned-tokens.csv is checked first: a banned mint is REFUSED,
 *   never verified.
 * - Uniswap Default (EVM): the token-lists specification
 *   (Uniswap/token-lists) — a JSON list validated against the schema,
 *   identity is chainId + address. The published list
 *   (tokens.uniswap.org, "Uniswap Labs Default" v23.0.0, 2,178
 *   tokens, 2026-11-19) is fetched live and searched by chainId +
 *   address. (The Uniswap web app itself now verifies via a backend
 *   safetyLevel, not the list — the list is the client-checkable
 *   half of that model, and the one this wallet can implement
 *   without a backend.)
 * - 1inch (EVM): the 1inch token list, served address-keyed per
 *   chain at tokens.1inch.io/v1.2/{chainId} — one small fetch per
 *   chain, no key. Only the chains 1inch actually serves are queried
 *   (verified live 2026-11-24: 1, 10, 56, 100, 137, 324, 42161,
 *   43114, 8453, 59144 answer 200; 250, 5000, 534352, 204, 1088,
 *   1313161554, 42220 answer 400). A chain outside that set is
 *   skipped, not fetched.
 * - PancakeSwap (BSC): the PancakeSwap-published lists at
 *   tokens.pancakeswap.finance. The Default list is 13 tokens last
 *   updated 2023-12-26 — too stale to be the source — so the
 *   Extended list (995 tokens) is used; all 13 Default tokens are
 *   in it.
 * - Bitget Agent API (EVM, Lane A usable, 2026-11-25): the Agent
 *   API at copenapi.bgwapi.io (bitget-wallet-skill, MIT, no key —
 *   BKHmacAuth is an unsalted SHA-256 of public request values,
 *   so the browser reproduces it with WebCrypto; no secret is
 *   ever involved). Two calls: batchGetBaseInfo (token info) must
 *   return this exact chain + contract with a real symbol and
 *   name — a fake contract returns a zeroed stub with neither —
 *   and the security audit must answer highRisk false (a high
 *   risk audit vetoes; the audit alone never verifies, since a
 *   fake also answers highRisk false while its audit is pending).
 *   Only the chains verified live 2026-11-25 are queried (eth,
 *   bnb, matic, arbitrum, base, avax). Solana is not usable:
 *   chain "sol" errors (errno 200200) and "solana" returns the
 *   zeroed stub for real and fake alike. LIMIT, verified live
 *   2026-11-25: the API's OPTIONS preflight demands
 *   X-SIGN/X-TIMESTAMP, which a browser preflight never carries,
 *   so from a browser this leg fails at the preflight and
 *   verifies nothing — it is wired fail-closed and will verify
 *   the moment the API allows browser calls. Bitget's icon host
 *   (cdn.jjdsn.site) is not an allowed image origin, so the leg
 *   never supplies a logoURI.
 * - CoinGecko: the contract endpoint for the exact platform +
 *   contract (see resolveTokenCoingeckoId in adapters/token-balances).
 *   It is checked by the Add Token dialog BEFORE these legs, because
 *   it also yields the price id and the token image in one call.
 *   A memecoin with a real CoinGecko listing (BONK, PEPE) is Verified
 *   by that leg alone.
 *
 * NOT verification sources, and why:
 * - Raydium: any token with a pool is listable — no curation gate —
 *   and the full list is 337 MB, unfetchable client-side; the V3
 *   mint endpoint does not filter to the queried mint. Raydium
 *   stays a price/existence source via DexScreener, never a tick.
 * - DexScreener: pair existence + liquidity only; its token profiles
 *   are paid. A pair proves someone made a pool, not that the token
 *   is the real one. Price/existence only, never a tick.
 *
 * Icons (same module, resolveTokenIcon): Trust Wallet Assets first
 * (the pinned commit, blockchains/<dir>/assets/<contract>/logo.png,
 * HEAD-checked), then the CoinGecko token image, then the verifying
 * list's logoURI — but only when its host is already an allowed
 * image origin (see ALLOWED_TOKEN_ICON_HOSTS). No source → null,
 * and the row shows the deliberate link mark, never an invented icon.
 *
 * Read-only throughout. No signing, no broadcast, no funds moved.
 */
import { CHAINS } from './chains';
import type { ChainId } from '../engine/boundary';
import {
  isRecord,
  readBoundedBodyJson,
  readBoundedBodyText,
} from './guards';
import type { TokenIconSource, VerifiedSource } from './tokens';
import { contractIdentity } from './identity';

/**
 * Trust Wallet Assets commit pin — the SAME pin as
 * TRUST_WALLET_ASSETS_PIN in chains-expanded.ts (verified 2026-11-24,
 * commit e8f61783, "Mark FAKE Anthropic as FAKE (#38836)"). It is
 * spelled out here instead of imported: chains-expanded.ts is the
 * canonical 65-chain dataset, and importing it would pull that table
 * into the eager bundle for one string. The unit test asserts
 * the two pins stay equal.
 */
export const TRUST_WALLET_ASSETS_PIN = 'e8f61783ac6451fa8b7b1b4f72bf4a9607f6872e';

/** The EVM chain id for a chain, from its CAIP-2 networkId — or null. */
export function evmChainIdFor(chain: ChainId): number | null {
  const networkId = CHAINS[chain]?.networkId;
  if (typeof networkId !== 'string') return null;
  const match = /^eip155:(\d+)$/.exec(networkId);
  if (match === null) return null;
  const value = Number(match[1]);
  return Number.isSafeInteger(value) ? value : null;
}

/**
 * 1inch chain ids that answer 200 on tokens.1inch.io/v1.2/{chainId}
 * (verified live 2026-11-24). Anything else is skipped, not fetched.
 */
export const ONE_INCH_CHAIN_IDS: ReadonlySet<number> = new Set([
  1, 10, 56, 100, 137, 324, 42161, 43114, 8453, 59144,
]);

/**
 * Uniswap Default list chain ids (mainnet only; the list's testnets
 * 3, 4, 5, 42, 80001, 11155111 are excluded — Bawa is mainnet-only).
 * From the live list (tokens.uniswap.org, v23.0.0, 2,178 tokens,
 * verified 2026-12-02 — the same version the module header pins).
 * The Uniswap leg searches the fetched list by chainId, so this set
 * is a pin of the list's coverage at that version: re-pin it when
 * the list version moves. A chain Uniswap adds later stays
 * uncovered here until then — the swap-risk warning then does not
 * fire for it (fail-open on the advisory warning, never a block).
 */
export const UNISWAP_DEFAULT_CHAIN_IDS: ReadonlySet<number> = new Set([
  1, 10, 56, 130, 137, 143, 196, 324, 480, 1868, 4217, 4663, 5042,
  8453, 42161, 42220, 43114, 57073, 81457, 7777777, 501000101,
]);

/** Bitget Agent API base (bitget-wallet-skill, MIT, no key). */
const BITGET_AGENT_API_BASE = 'https://copenapi.bgwapi.io';

/**
 * Bawa chain → Bitget Agent API chain code (bitget-wallet-skill).
 * Only the chains verified live 2026-11-25 are mapped: a real
 * token's batchGetBaseInfo record (symbol + name present) was
 * returned for eth (USDC, PEPE), bnb (WBNB), matic (WMATIC),
 * arbitrum (USDC), base (USDC) and avax (WAVAX). Solana is
 * deliberately absent: chain "sol" errors (errno 200200) and
 * "solana" returns a zeroed stub for any contract, real or fake;
 * op returns a stub for real USDC too. An unmapped chain is
 * skipped, not fetched.
 */
export const BITGET_CHAIN_FOR_CHAIN: Partial<Record<ChainId, string>> = {
  eth: 'eth',
  bsc: 'bnb',
  matic: 'matic',
  arb: 'arbitrum',
  base: 'base',
  avax: 'avax',
};

/**
 * Whether any trusted token list can verify a token on this chain
 * (L-30): Jupiter Strict covers Solana; on EVM, 1inch (the chain
 * ids it serves), Uniswap Default (the chain ids in its list), and
 * Bitget (the chains it indexes). PancakeSwap Extended adds no
 * chain: it covers BSC only, and 56 is already in both the 1inch
 * and Uniswap sets. The other 43 EVM chains have no list leg that
 * could ever verify them — resolveTokenListVerification would always
 * answer false there, so judging a token "unverified" on one of
 * them is a false warning, not a signal. The swap-risk gate uses
 * this, not "is it an EVM chain".
 */
export function isCoveredByTrustedList(chain: ChainId): boolean {
  if (chain === 'sol') return true;
  const evmChainId = evmChainIdFor(chain);
  if (evmChainId === null) return false;
  if (ONE_INCH_CHAIN_IDS.has(evmChainId)) return true;
  if (UNISWAP_DEFAULT_CHAIN_IDS.has(evmChainId)) return true;
  return BITGET_CHAIN_FOR_CHAIN[chain] !== undefined;
}

/**
 * Trust Wallet Assets blockchains/<dir> for token icons
 * (blockchains/<dir>/assets/<contract>/logo.png). Verified against
 * the live blockchains/ listing 2026-11-24: only these chains have
 * an Assets directory at all — the other EVM chains (zora, mode,
 * fraxtal, berachain, worldchain, unichain, ink, abstract, soneium,
 * apechain, velas, taiko, astar, telos, core, songbird, pulsechain,
 * chiliz, flare, hemi, bob, flowevm, immutable, fuse, arbnova,
 * xlayer) have none, and their tokens fall through to the CoinGecko
 * image. Directory corrections where the Bawa key differs from the
 * Trust Wallet directory: kava → kavaevm, sei → seievm, iotex →
 * iotexevm, conflux → cfxevm, etc → classic, zetachain → zetaevm.
 * The xlayer directory (okxchain) is deliberately absent: it is the
 * old OKC chain, not X Layer.
 */
const TRUST_WALLET_ASSET_DIR_FOR_CHAIN: Partial<Record<ChainId, string>> = {
  eth: 'ethereum',
  bsc: 'smartchain',
  matic: 'polygon',
  arb: 'arbitrum',
  op: 'optimism',
  base: 'base',
  avax: 'avalanchec',
  gnosis: 'xdai',
  celo: 'celo',
  linea: 'linea',
  mantle: 'mantle',
  scroll: 'scroll',
  opbnb: 'opbnb',
  metis: 'metis',
  aurora: 'aurora',
  fantom: 'fantom',
  zksync: 'zksync',
  cronos: 'cronos',
  kava: 'kavaevm',
  filecoin: 'filecoin',
  sei: 'seievm',
  manta: 'manta',
  sonic: 'sonic',
  hyperevm: 'hyperevm',
  monad: 'monad',
  ronin: 'ronin',
  syscoin: 'syscoin',
  theta: 'theta',
  iotex: 'iotexevm',
  boba: 'boba',
  rootstock: 'rootstock',
  xdc: 'xdc',
  etc: 'classic',
  zetachain: 'zetaevm',
  sol: 'solana',
  ton: 'ton',
  trx: 'tron',
};

/**
 * Image origins a token icon may come from. A verifying list's
 * logoURI is used only when its host is in this set — a logoURI on
 * any other host (e.g. Jupiter's arweave.net logo) is skipped, so
 * the CSP img-src list stays tight and no icon ever loads from an
 * unvetted host.
 */
export const ALLOWED_TOKEN_ICON_HOSTS: ReadonlySet<string> = new Set([
  'raw.githubusercontent.com',
  'assets.coingecko.com',
  'coin-images.coingecko.com',
  'tokens.1inch.io',
  'tokens.pancakeswap.finance',
]);

/** Trust Wallet Assets logo URL for a token at the pinned commit. */
export function trustWalletIconUrl(chain: ChainId, contract: string): string | null {
  const dir = TRUST_WALLET_ASSET_DIR_FOR_CHAIN[chain];
  if (dir === undefined) return null;
  return `https://raw.githubusercontent.com/trustwallet/assets/${TRUST_WALLET_ASSETS_PIN}/blockchains/${dir}/assets/${encodeURIComponent(contract)}/logo.png`;
}

interface ListVerificationResult {
  /** True when a trusted list holds this exact chain + contract. */
  verified: boolean;
  /** Which list verified it, or null. */
  source: VerifiedSource | null;
  /** The verifying list's logoURI, when it has one (icon fallback). */
  logoUri: string | null;
}

interface TokenIconResult {
  iconUrl: string | null;
  iconSource: TokenIconSource | null;
}

type FetchFn = typeof fetch;

/** 10 s timeout, same as prices.ts fetchJsonWithTimeout. */
const TOKEN_VERIFICATION_TIMEOUT_MS = 10_000;

/**
 * Fetch and read the body under deadlines that always settle:
 * the AbortSignal cancels a real fetch, and the race rejects
 * even if the transport ignores the signal (a hung list lookup
 * must never hang Add Token — Lane B L2). Iteration 36: the
 * deadline used to stop at headers, so a stalled body never
 * settled and the session cache held that list's promise for
 * the page load. Headers keep the 10 s budget; the body gets
 * its own window after headers, because token lists run to
 * megabytes on slow links and a single 10 s total would fail
 * legitimate downloads closed.
 */
const TOKEN_LIST_BODY_TIMEOUT_MS = 20_000;

async function fetchWithTimeout<T>(
  url: string,
  fetchFn: FetchFn,
  init: RequestInit,
  read: (response: Response) => Promise<T>,
): Promise<T> {
  const controller = new AbortController();
  let timer: ReturnType<typeof setTimeout> | undefined;
  const deadline = (ms: number): Promise<never> =>
    new Promise<never>((_resolve, reject) => {
      timer = setTimeout(() => {
        controller.abort();
        reject(new Error('Token list request timed out.'));
      }, ms);
    });
  try {
    const response = await Promise.race([
      fetchFn(url, { ...init, signal: controller.signal }),
      deadline(TOKEN_VERIFICATION_TIMEOUT_MS),
    ]);
    clearTimeout(timer);
    return await Promise.race([
      read(response),
      deadline(TOKEN_LIST_BODY_TIMEOUT_MS),
    ]);
  } finally {
    clearTimeout(timer);
  }
}

/** Fetch JSON, or null on any failure (fail-closed, never throws). */
async function fetchJson(url: string, fetchFn: FetchFn): Promise<unknown> {
  try {
    return await fetchWithTimeout(
      url,
      fetchFn,
      { headers: { Accept: 'application/json' } },
      async (response) => {
        if (!response.ok) return null;
        // Iter50: cap the body before parsing, aligned with
        // the iter48 post-parse limits (a 50k-entry 1inch map
        // is the largest legitimate list). Oversized throws
        // into the catch below and reads as an unfetched
        // list, fail-closed, never truncated.
        return await readBoundedBodyJson(response, 16_000_000);
      },
    );
  } catch {
    return null;
  }
}

/** Fetch text, or null on any failure (fail-closed, never throws). */
async function fetchText(url: string, fetchFn: FetchFn): Promise<string | null> {
  try {
    return await fetchWithTimeout(
      url,
      fetchFn,
      { headers: { Accept: 'text/csv' } },
      async (response) => {
        if (!response.ok) return null;
        // Iter50: the CSV lists reject over 5M chars after
        // the read (iter48); cap the read itself at the same
        // size so the whole body never lands in memory. A
        // truncated banned list could omit a banned mint, so
        // oversized fails closed whole, as unfetched does.
        return await readBoundedBodyText(response, 5_000_000);
      },
    );
  } catch {
    return null;
  }
}

// --- Session caches (one fetch per list per page load) ------------------
// Each cache holds the in-flight promise, so concurrent adds share
// one request. resetTokenVerificationCaches clears them; it exists
// for the unit tests (fresh fixtures per test), not for the app.

let jupiterValidatedCache: Promise<Map<string, string | null>> | null = null;
let jupiterBannedCache: Promise<Set<string> | null> | null = null;
let oneInchCache = new Map<number, Promise<Map<string, string | null>>>();
let uniswapCache: Promise<unknown> | null = null;
let pancakeswapCache: Promise<unknown> | null = null;
let bitgetCache = new Map<string, Promise<boolean>>();

/** Test-only: clear the session list caches. */
export function resetTokenVerificationCaches(): void {
  jupiterValidatedCache = null;
  jupiterBannedCache = null;
  oneInchCache = new Map();
  uniswapCache = null;
  pancakeswapCache = null;
  bitgetCache = new Map();
}

const JUPITER_VALIDATED_CSV_URL =
  'https://raw.githubusercontent.com/jup-ag/token-list/main/validated-tokens.csv';
const JUPITER_BANNED_CSV_URL =
  'https://raw.githubusercontent.com/jup-ag/token-list/main/banned-tokens.csv';

/**
 * Jupiter Strict, community list: mint → logoURI (or null when the
 * row has none). The CSV is Name,Symbol,Mint,Decimals,LogoURI,
 * Community Validated. The parse does not trust column positions —
 * a token name can contain a comma — it finds the mint-shaped field
 * (32–44 base58 chars) and the http(s) field on each line instead.
 */
async function jupiterValidatedTokens(fetchFn: FetchFn): Promise<Map<string, string | null>> {
  if (jupiterValidatedCache === null) {
    jupiterValidatedCache = (async () => {
      const text = await fetchText(JUPITER_VALIDATED_CSV_URL, fetchFn);
      const byMint = new Map<string, string | null>();
      // Iter48: reject an oversized list whole (never
      // truncate a security list) and bound retained fields.
      if (text !== null && text.length > 5_000_000) {
        jupiterValidatedCache = null;
        return byMint;
      }
      if (text === null) {
        // A failed fetch is not cached (Lane B L2): the next add
        // re-fetches instead of trusting an empty list for the session.
        jupiterValidatedCache = null;
        return byMint;
      }
      const lines = text.split('\n');
      if (lines.length > 50_000) {
        jupiterValidatedCache = null;
        return new Map();
      }
      for (const line of lines) {
        if (line.length > 4_096) continue;
        const cells = line.split(',').slice(0, 16);
        const mint = cells.find((cell) => /^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(cell.trim()));
        if (mint === undefined) continue;
        const logoUri = cells.find(
          (cell) => cell.length <= 2_048 && /^https?:\/\//.test(cell.trim()),
        );
        byMint.set(
          mint.trim(),
          logoUri !== undefined && logoUri.trim() !== '' ? logoUri.trim() : null,
        );
      }
      return byMint;
    })();
  }
  return jupiterValidatedCache;
}

/** Jupiter banned mints: the CSV is Mint,Reasons — the first field.
 * Null when the list could not be fetched at all (fail-closed: the
 * caller refuses the token rather than adding it unchecked). */
async function jupiterBannedTokens(fetchFn: FetchFn): Promise<Set<string> | null> {
  if (jupiterBannedCache === null) {
    jupiterBannedCache = (async () => {
      const text = await fetchText(JUPITER_BANNED_CSV_URL, fetchFn);
      const banned = new Set<string>();
      // Iter48: an oversized banned list fails closed whole;
      // truncating it could omit a banned mint.
      if (text !== null && text.length > 5_000_000) {
        jupiterBannedCache = null;
        return null;
      }
      if (text === null) {
        // Unfetched, not empty — and the failure is not cached
        // (Lane B L2): the next add re-fetches the list.
        jupiterBannedCache = null;
        return null;
      }
      const lines = text.split('\n');
      if (lines.length > 50_000) {
        jupiterBannedCache = null;
        return null;
      }
      for (const line of lines) {
        const mint = line.split(',')[0]?.trim();
        if (
          mint !== undefined &&
          /^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(mint)
        ) banned.add(mint);
      }
      return banned;
    })();
  }
  return jupiterBannedCache;
}

/**
 * The banned check with its failure mode kept: 'banned' when the mint
 * is on Jupiter's list, 'not-banned' when the list loaded and does
 * not hold it, 'unknown' when the list could not be fetched at all.
 * The caller still refuses on 'unknown' (fail closed, Lane B L2) but
 * must say the list could not be checked rather than that the token
 * is banned (1A-F17).
 */
export type BannedTokenCheck = 'banned' | 'not-banned' | 'unknown';

export async function checkBannedToken(input: {
  chain: ChainId;
  contract: string;
  fetchFn?: FetchFn;
}): Promise<BannedTokenCheck> {
  if (input.chain !== 'sol') return 'not-banned';
  // An explicitly passed fetchFn (even a non-function one) wins over
  // the global — `??` would treat null as "not passed" and fall
  // through to a global fetch that may exist.
  const fetchFn =
    input.fetchFn !== undefined ? input.fetchFn : globalThis.fetch;
  // 1A-F26: no fetch to check with IS the list-unreachable case —
  // fail closed like a failed fetch, not open like a clean list.
  if (typeof fetchFn !== 'function') return 'unknown';
  const banned = await jupiterBannedTokens(fetchFn);
  if (banned === null) return 'unknown';
  return banned.has(input.contract) ? 'banned' : 'not-banned';
}

/**
 * True when this Solana mint is on Jupiter's banned list. A banned
 * token is refused by the Add Token dialog, never verified. Non-
 * Solana chains are never banned (the list is mints only). Fail
 * closed (Lane B L2): when the banned list could not be fetched,
 * the token is refused rather than added unchecked — use
 * checkBannedToken when the message must say the list could not be
 * checked (1A-F17).
 */
export async function isBannedToken(input: {
  chain: ChainId;
  contract: string;
  fetchFn?: FetchFn;
}): Promise<boolean> {
  return (await checkBannedToken(input)) !== 'not-banned';
}

/** 1inch token map for one EVM chain id (address-keyed, lowercase).
 * Iter48: only the bounded logo shape is retained for the
 * session, never the whole provider payload. */
async function oneInchTokens(
  evmChainId: number,
  fetchFn: FetchFn,
): Promise<Map<string, string | null>> {
  const cached = oneInchCache.get(evmChainId);
  if (cached !== undefined) return cached;
  const pending = (async () => {
    const payload = await fetchJson(
      `https://tokens.1inch.io/v1.2/${evmChainId}`,
      fetchFn,
    );
    if (!isRecord(payload) || Object.keys(payload).length > 50_000) {
      // A failed or oversized fetch is not cached (Lane B L2).
      oneInchCache.delete(evmChainId);
      return new Map<string, string | null>();
    }
    const byAddress = new Map<string, string | null>();
    for (const [address, entry] of Object.entries(payload)) {
      if (address.length > 256 || !isRecord(entry)) continue;
      const logoUri = entry['logoURI'];
      byAddress.set(
        address.toLowerCase(),
        typeof logoUri === 'string' &&
          logoUri !== '' &&
          logoUri.length <= 2_048
          ? logoUri
          : null,
      );
    }
    return byAddress;
  })();
  oneInchCache.set(evmChainId, pending);
  return pending;
}

/** The Uniswap Labs Default list (token-lists JSON, 2,178 tokens; v23.0.0, verified live 2026-12-01). */
async function uniswapDefaultList(fetchFn: FetchFn): Promise<unknown> {
  if (uniswapCache === null) {
    uniswapCache = fetchJson('https://tokens.uniswap.org', fetchFn).then(
      (payload) => {
        // A failed fetch is not cached (Lane B L2).
        if (payload === null) uniswapCache = null;
        return payload;
      },
    );
  }
  return uniswapCache;
}

/** The PancakeSwap Extended list (token-lists JSON, 995 tokens). */
async function pancakeswapExtendedList(fetchFn: FetchFn): Promise<unknown> {
  if (pancakeswapCache === null) {
    pancakeswapCache = fetchJson(
      'https://tokens.pancakeswap.finance/pancakeswap-extended.json',
      fetchFn,
    ).then((payload) => {
      // A failed fetch is not cached (Lane B L2).
      if (payload === null) pancakeswapCache = null;
      return payload;
    });
  }
  return pancakeswapCache;
}

/**
 * One token entry from a token-lists JSON blob: { chainId, address,
 * logoURI } when the entry names this exact chain + contract, else
 * null. Identity is chainId + address, lowercased — never name or
 * symbol.
 */
function findInTokenList(
  payload: unknown,
  evmChainId: number,
  contract: string,
): { logoUri: string | null } | null {
  if (!isRecord(payload) || !Array.isArray(payload['tokens'])) return null;
  // Iter48: reject an oversized list whole rather than
  // walking it on every check; real lists are ~2,178/995.
  if (payload['tokens'].length > 20_000 || contract.length > 256) return null;
  const wanted = contract.toLowerCase();
  for (const entry of payload['tokens']) {
    if (!isRecord(entry)) continue;
    if (entry['chainId'] !== evmChainId) continue;
    const address = entry['address'];
    if (
      typeof address !== 'string' ||
      address.length > 256 ||
      address.toLowerCase() !== wanted
    ) continue;
    const logoUri = entry['logoURI'];
    return {
      logoUri:
        typeof logoUri === 'string' &&
        logoUri !== '' &&
        logoUri.length <= 2_048
          ? logoUri
          : null,
    };
  }
  return null;
}

/** Hex-encode bytes (BKHmacAuth X-SIGN). */
function hexEncode(bytes: Uint8Array): string {
  let out = '';
  for (const byte of bytes) out += byte.toString(16).padStart(2, '0');
  return out;
}

/**
 * One signed Bitget Agent API POST (bitget-wallet-skill
 * bitget-wallet-agent-api.py _request): BKHmacAuth is an unsalted
 * SHA-256 of method + path + body + timestamp — no secret, so the
 * browser reproduces it with WebCrypto. Returns the parsed JSON,
 * or null on any failure (fail-closed, never throws). In the
 * browser this POST is preflighted (custom headers), and the
 * API's OPTIONS handler demands X-SIGN/X-TIMESTAMP, which a
 * preflight never carries — so from a browser the call fails at
 * the preflight and the leg verifies nothing (see the module
 * header). The leg is wired anyway, fail-closed, so it verifies
 * the moment the API allows browser calls.
 */
async function bitgetSignedPost(
  path: string,
  body: Record<string, unknown>,
  fetchFn: FetchFn,
): Promise<unknown> {
  const subtle = (globalThis as { crypto?: Crypto }).crypto?.subtle;
  if (subtle === undefined) return null;
  const bodyStr = JSON.stringify(body);
  const ts = String(Date.now());
  let sign: string;
  try {
    const digest = await subtle.digest(
      'SHA-256',
      new TextEncoder().encode(`POST${path}${bodyStr}${ts}`),
    );
    sign = `0x${hexEncode(new Uint8Array(digest))}`;
  } catch {
    return null;
  }
  try {
    const response = await fetchFn(`${BITGET_AGENT_API_BASE}${path}`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        channel: 'toc_agent',
        brand: 'toc_agent',
        clientversion: '10.0.0',
        language: 'en',
        token: 'toc_agent',
        'X-SIGN': sign,
        'X-TIMESTAMP': ts,
      },
      body: bodyStr,
      // Lane 3B: this POST had no timeout — a hung Bitget leg hung
      // Add Token verification with it. 10 s, like the other
      // verification fetches in this file.
      signal: AbortSignal.timeout(TOKEN_VERIFICATION_TIMEOUT_MS),
    });
    if (!response.ok) return null;
    // Iter50: one token's info/audit reply is small.
    return await readBoundedBodyJson(response, 1_000_000);
  } catch {
    return null;
  }
}

/** Exact chain + contract match (EVM addresses case-insensitive). */
function bitgetEntryMatches(
  entry: unknown,
  bitgetChain: string,
  contract: string,
): entry is Record<string, unknown> {
  if (!isRecord(entry)) return false;
  const entryChain = entry['chain'];
  const entryContract = entry['contract'];
  return (
    typeof entryChain === 'string' &&
    entryChain.length <= 64 &&
    entryChain.toLowerCase() === bitgetChain.toLowerCase() &&
    typeof entryContract === 'string' &&
    entryContract.length <= 256 &&
    contract.length <= 256 &&
    entryContract.toLowerCase() === contract.toLowerCase()
  );
}

/**
 * Bitget token-info match: batchGetBaseInfo returns an entry for
 * ANY contract — a fake returns a zeroed stub (no symbol/name,
 * price 0, holders 0; verified live 2026-11-25) — so the match
 * requires the exact chain + contract AND a non-empty symbol and
 * name. A stub is never a verification.
 */
async function bitgetTokenInfoMatches(
  bitgetChain: string,
  contract: string,
  fetchFn: FetchFn,
): Promise<boolean> {
  const payload = await bitgetSignedPost(
    '/market/v3/coin/batchGetBaseInfo',
    { list: [{ chain: bitgetChain, contract }] },
    fetchFn,
  );
  if (!isRecord(payload) || payload['status'] !== 0) return false;
  const data = payload['data'];
  if (!isRecord(data) || !Array.isArray(data['list'])) return false;
  if (data['list'].length > 1_000) return false;
  for (const entry of data['list']) {
    if (!bitgetEntryMatches(entry, bitgetChain, contract)) continue;
    const symbol = entry['symbol'];
    const name = entry['name'];
    return (
      typeof symbol === 'string' &&
      symbol !== '' &&
      symbol.length <= 64 &&
      typeof name === 'string' &&
      name !== '' &&
      name.length <= 256
    );
  }
  return false;
}

/**
 * Bitget security veto: the audit alone never verifies — a fake
 * contract also answers highRisk false (audit pending, support 0;
 * verified live 2026-11-25) — but a highRisk audit vetoes the
 * token-info match. Any failure fails closed.
 */
async function bitgetSecurityClean(
  bitgetChain: string,
  contract: string,
  fetchFn: FetchFn,
): Promise<boolean> {
  const payload = await bitgetSignedPost(
    '/market/v3/coin/security/audits',
    { list: [{ chain: bitgetChain, contract }], source: 'bg' },
    fetchFn,
  );
  if (!isRecord(payload) || payload['status'] !== 0) return false;
  const data = payload['data'];
  if (!Array.isArray(data) || data.length > 1_000) return false;
  for (const entry of data) {
    if (!bitgetEntryMatches(entry, bitgetChain, contract)) continue;
    return entry['highRisk'] === false;
  }
  return false;
}

/**
 * The Bitget leg: token-info identity (exact chain + contract,
 * real symbol/name) AND a clean security audit (no high risk).
 * EVM chains in BITGET_CHAIN_FOR_CHAIN only; anything else is
 * skipped, not fetched. One check per chain + contract per load.
 */
async function bitgetTokenVerified(
  chain: ChainId,
  contract: string,
  fetchFn: FetchFn,
): Promise<boolean> {
  const bitgetChain = BITGET_CHAIN_FOR_CHAIN[chain];
  if (bitgetChain === undefined) return false;
  const key = `${chain}:${contractIdentity(chain, contract)}`;
  const cached = bitgetCache.get(key);
  if (cached !== undefined) return cached;
  const pending = (async () => {
    const info = await bitgetTokenInfoMatches(bitgetChain, contract, fetchFn);
    if (!info) return false;
    return bitgetSecurityClean(bitgetChain, contract, fetchFn);
  })();
  // The in-flight check is cached for dedup, but a false result is
  // evicted once known: a transient failure (or a token unverified
  // at this moment) must not stay cached for the page load.
  bitgetCache.set(key, pending);
  const result = await pending;
  if (!result) bitgetCache.delete(key);
  return result;
}

/**
 * The trusted-list legs, in order: Jupiter Strict (Solana), 1inch
 * (EVM chains 1inch serves), Uniswap Default (any EVM chain),
 * PancakeSwap Extended (BSC), then Bitget (EVM chains it indexes,
 * token-info + clean security audit). CoinGecko is NOT checked here — the
 * Add Token dialog checks it first, because it also yields the price
 * id and image. A leg that fails is skipped, never verified.
 *
 * Deep Audit 2 (D-F18): the shared-list legs run CONCURRENTLY and the
 * winner is picked by the fixed priority above — never by which fetch
 * answers first. They used to run sequentially, so on a cold cache the
 * lookups stacked (one 10 s fetch each) and the Add Token preview's
 * 10 s race cut the resolution off before the later legs were even
 * reached: a token on Uniswap, PancakeSwap or Bitget previewed
 * Unverified on the first run and Verified once the lists were cached.
 * The verdict depended on latency and cache warmth, not on the lists'
 * answers. Now every leg starts at once and the resolution settles in
 * ~one leg's time; the priority order is the same as the old sequential
 * order, so the verdict for a token on several lists is unchanged.
 * Bitget stays last-resort and sequential (it is a per-token signed
 * check, not a shared list, so it only runs when no shared list
 * verified — it is never fetched for a token an earlier leg verified).
 * Each fetch still self-bounds at 10 s (fetchWithTimeout / the Bitget
 * POST timeout); a leg that times out is skipped, never verified.
 * Residual, stated honestly: a leg whose fetch exceeds its 10 s
 * timeout, and a CoinGecko 429 on the dialog's own contract lookup,
 * can still change the preview between runs — those are the feeds'
 * answers that run, not the resolution order, and no reordering
 * recovers an answer a rate-limited feed did not give.
 */
export async function resolveTokenListVerification(input: {
  chain: ChainId;
  contract: string;
  fetchFn?: FetchFn;
}): Promise<ListVerificationResult> {
  const fetchFn = input.fetchFn ?? globalThis.fetch;
  if (typeof fetchFn !== 'function') {
    return { verified: false, source: null, logoUri: null };
  }
  const { chain, contract } = input;
  const unverified: ListVerificationResult = {
    verified: false,
    source: null,
    logoUri: null,
  };
  // One leg's verdict, or null when the leg does not verify this
  // token. A leg never throws: the list loaders fail closed, so a
  // failed fetch is a skip, not a verification.
  const legs: Array<Promise<ListVerificationResult | null>> = [];
  // Jupiter Strict — Solana only.
  if (chain === 'sol') {
    legs.push(
      jupiterValidatedTokens(fetchFn).then((validated) => {
        const logoUri = validated.get(contract);
        return logoUri === undefined
          ? null
          : { verified: true, source: 'jupiter-strict' as const, logoUri };
      }),
    );
  }
  // 1inch + Uniswap + PancakeSwap — EVM chains only, in priority order.
  const evmChainId = evmChainIdFor(chain);
  if (evmChainId !== null) {
    if (ONE_INCH_CHAIN_IDS.has(evmChainId)) {
      legs.push(
        oneInchTokens(evmChainId, fetchFn).then((tokens) => {
          if (contract.length > 256) return null;
          const logoUri = tokens.get(contract.toLowerCase());
          if (logoUri === undefined) return null;
          return {
            verified: true,
            source: 'one-inch' as const,
            logoUri,
          };
        }),
      );
    }
    legs.push(
      uniswapDefaultList(fetchFn).then((uniswap) => {
        const match = findInTokenList(uniswap, evmChainId, contract);
        return match === null
          ? null
          : {
              verified: true,
              source: 'uniswap-default' as const,
              logoUri: match.logoUri,
            };
      }),
    );
    if (chain === 'bsc') {
      legs.push(
        pancakeswapExtendedList(fetchFn).then((pancakeswap) => {
          const match = findInTokenList(pancakeswap, 56, contract);
          return match === null
            ? null
            : {
                verified: true,
                source: 'pancakeswap' as const,
                logoUri: match.logoUri,
              };
        }),
      );
    }
  }
  // Promise.all keeps the legs' order, so the first non-null result
  // is the highest-priority leg that verified — regardless of which
  // fetch answered first.
  const results = await Promise.all(legs);
  for (const result of results) {
    if (result !== null) return result;
  }
  if (evmChainId === null) return unverified;
  // Bitget — EVM chains it indexes, last: token-info identity plus
  // a clean security audit. It never supplies a logoURI: Bitget's
  // icon host (cdn.jjdsn.site) is not an allowed image origin, so
  // the row falls back to the Trust Wallet / CoinGecko icon.
  if (await bitgetTokenVerified(chain, contract, fetchFn)) {
    return { verified: true, source: 'bitget', logoUri: null };
  }
  return unverified;
}

/**
 * Resolve a token's icon, in order: Trust Wallet Assets (HEAD-checked
 * at the pinned commit), the CoinGecko token image, then the
 * verifying list's logoURI — only when its host is allowed (see
 * ALLOWED_TOKEN_ICON_HOSTS). No source → null, and the row shows the
 * deliberate link mark.
 */
export async function resolveTokenIcon(input: {
  chain: ChainId;
  contract: string;
  /** CoinGecko image.small, when the contract endpoint returned one. */
  coingeckoImage?: string | null;
  /** The verifying list's logoURI, when the token was list-verified. */
  listLogoUri?: string | null;
  fetchFn?: FetchFn;
}): Promise<TokenIconResult> {
  const fetchFn = input.fetchFn ?? globalThis.fetch;
  const url = trustWalletIconUrl(input.chain, input.contract);
  if (url !== null && typeof fetchFn === 'function') {
    try {
      // Lane 3B: the HEAD check had no timeout — a hung icon host
      // hung the icon resolution with it. 10 s, like the other
      // verification fetches in this file.
      const response = await fetchFn(url, {
        method: 'HEAD',
        signal: AbortSignal.timeout(TOKEN_VERIFICATION_TIMEOUT_MS),
      });
      if (response.ok) return { iconUrl: url, iconSource: 'trustwallet' };
    } catch {
      // A failed HEAD falls through to the next source.
    }
  }
  // Batch A (16h loop): the CoinGecko image was accepted unchecked —
  // an image on a host outside the CSP img-src pins could never
  // load and shadowed the list logo below. Same allowlist rule as
  // the list logoURI.
  if (
    typeof input.coingeckoImage === 'string' &&
    input.coingeckoImage !== '' &&
    input.coingeckoImage.length <= 2_048
  ) {
    try {
      const host = new URL(input.coingeckoImage).hostname;
      if (ALLOWED_TOKEN_ICON_HOSTS.has(host)) {
        return { iconUrl: input.coingeckoImage, iconSource: 'coingecko' };
      }
    } catch {
      // A malformed image URL is skipped, never used.
    }
  }
  if (
    typeof input.listLogoUri === 'string' &&
    input.listLogoUri !== '' &&
    input.listLogoUri.length <= 2_048
  ) {
    try {
      const host = new URL(input.listLogoUri).hostname;
      if (ALLOWED_TOKEN_ICON_HOSTS.has(host)) {
        return { iconUrl: input.listLogoUri, iconSource: 'token-list' };
      }
    } catch {
      // A malformed logoURI is skipped, never used.
    }
  }
  return { iconUrl: null, iconSource: null };
}
