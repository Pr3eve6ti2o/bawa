/**
 * Token identity and the default token list (token discovery).
 *
 * A token is identified by network + contract, never by symbol alone
 * (docs/12). The 23 default tokens below are the token half of the
 * curated default list (22 natives + 22 of the 23 default tokens = 44 rows; the 23rd
 * token is Starknet ETH, whose chain has no verified balance — it
 * never appears in the asset rows, which filter by balance-verified
 * chains — it is here so the payment picker can offer it) — the
 * curated default view, not the wallet's chain count (see
 * DEFAULT_ENABLED_CHAINS below; the registry holds 95 chains); the
 * natives come from the chain registry (CHAINS). Contracts were verified twice:
 * in-repo (apps/web/README.md "Token logos") and live against
 * CoinGecko (2026-11-22 for the first 8, 2026-11-23 for the 13
 * item-18 primaries). Balances are never stored here — only the
 * identity and the CoinGecko id used to price the row.
 */
import { getAddress, hexToBytes, isAddress, sha256 } from 'viem';
import { BASE58_ALPHABET, decodeBase58 } from '../engine/address-codecs';
import { cleanDisplayText, hasUnsafeDisplayText, isRecord } from './guards';
import type { ChainId } from '../engine/boundary';
import { SUPPORTED_CHAINS } from './chains';
import { EVM_TX_CHAINS } from '../engine/watch-only-families';
import { contractIdentity, sameContract } from './identity';
import { normalizeSearchText } from './search';

export interface TokenRecord {
  chain: ChainId;
  /** Canonical case: checksummed for EVM, base58 for TRON. */
  contract: string;
  name: string;
  symbol: string;
  decimals: number;
  /** CoinGecko id, or null when the token is unknown to CoinGecko (its
   * price then shows "Price unavailable" — never a guessed price). */
  coingeckoId: string | null;
  /** Epoch ms the token was added (0 for the built-in defaults). */
  addedAtMs: number;
  /**
   * Which trusted list verified this token (token-verify Lane A,
   * 2026-11-24), or null when it is unverified. Set at add time by
   * resolveTokenListVerification / the CoinGecko contract lookup —
   * never by name/symbol alone, so a copycat contract with the same
   * name and symbol stays unverified. Older records (added before
   * this lane) have no field and are unverified unless a CoinGecko
   * id is set.
   */
  verifiedSource?: VerifiedSource | null;
  /**
   * Resolved icon URL for this token, or null when no source had one.
   * The row shows the link mark instead — never an invented icon.
   */
  iconUrl?: string | null;
  /** Which source the icon URL came from (see TokenIconSource). */
  iconSource?: TokenIconSource | null;
}

/**
 * The trusted lists that can verify a token (token-verify Lane A).
 * Membership is always checked by exact chain + contract — never by
 * name or symbol, which fakes copy.
 */
export type VerifiedSource =
  | 'curated'
  | 'coingecko'
  | 'jupiter-strict'
  | 'one-inch'
  | 'uniswap-default'
  | 'pancakeswap'
  | 'bitget';

/** Where a token's icon URL came from (token-verify Lane A). */
export type TokenIconSource = 'trustwallet' | 'coingecko' | 'token-list';

/** Human-readable name for a verification source (en-GB, user-visible). */
export function verifiedSourceLabel(source: VerifiedSource): string {
  switch (source) {
    case 'curated':
      return 'Curated list';
    case 'coingecko':
      return 'CoinGecko';
    case 'jupiter-strict':
      return 'Jupiter Strict';
    case 'one-inch':
      return '1inch';
    case 'uniswap-default':
      return 'Uniswap Default';
    case 'pancakeswap':
      return 'PancakeSwap';
    case 'bitget':
      return 'Bitget';
  }
}

/** Human-readable name for an icon source (en-GB, user-visible). */
export function iconSourceLabel(source: TokenIconSource): string {
  switch (source) {
    case 'trustwallet':
      return 'Trust Wallet Assets';
    case 'coingecko':
      return 'CoinGecko';
    case 'token-list':
      return 'Token list';
  }
}

/**
 * CoinGecko platform slug per token chain (token-verify Lane A,
 * 2026-11-24) — the single canonical map. The EVM rows were built by
 * joining CoinGecko's /asset_platforms (fetched live 2026-11-24, 476
 * platforms) on chain_identifier, the EVM chain id; the three
 * non-EVM rows are the platform ids themselves (solana, tron,
 * the-open-network). Every EVM chain the wallet supports has a
 * platform except Bob (60808), which CoinGecko does not list as a
 * platform at all — a Bob token can still be verified by 1inch /
 * Uniswap, just never by CoinGecko. This map also corrects the old
 * Metis slug: 'metis' does not exist in /asset_platforms (the
 * contract endpoint 404s/rate-limits on it); the real slug for chain
 * 1088 is 'metis-andromeda' — verified live 2026-11-24 against the
 * METIS contract (200 on metis-andromeda). The previous per-file
 * copies (Add Token, token-search, token-balances) all read from
 * here now, so the three can never drift apart again.
 */
export const COINGECKO_PLATFORM_FOR_CHAIN: Partial<Record<ChainId, string>> = {
  eth: 'ethereum',
  trx: 'tron',
  bsc: 'binance-smart-chain',
  matic: 'polygon-pos',
  arb: 'arbitrum-one',
  op: 'optimistic-ethereum',
  base: 'base',
  avax: 'avalanche',
  sol: 'solana',
  gnosis: 'xdai',
  celo: 'celo',
  linea: 'linea',
  mantle: 'mantle',
  scroll: 'scroll',
  opbnb: 'opbnb',
  metis: 'metis-andromeda',
  aurora: 'aurora',
  fantom: 'fantom',
  ton: 'the-open-network',
  zksync: 'zksync',
  cronos: 'cronos',
  kava: 'kava',
  filecoin: 'filecoin',
  zora: 'zora-network',
  mode: 'mode',
  fraxtal: 'fraxtal',
  berachain: 'berachain',
  sei: 'sei-v2',
  arbnova: 'arbitrum-nova',
  worldchain: 'world-chain',
  manta: 'manta-pacific',
  unichain: 'unichain',
  ink: 'ink',
  abstract: 'abstract',
  soneium: 'soneium',
  apechain: 'apechain',
  sonic: 'sonic',
  hyperevm: 'hyperevm',
  monad: 'monad',
  ronin: 'ronin',
  immutable: 'immutable',
  fuse: 'fuse',
  velas: 'velas',
  syscoin: 'syscoin',
  theta: 'theta',
  iotex: 'iotex',
  xlayer: 'x-layer',
  boba: 'boba',
  taiko: 'taiko',
  astar: 'astar',
  telos: 'telos',
  conflux: 'conflux',
  core: 'core',
  songbird: 'songbird',
  rootstock: 'rootstock',
  pulsechain: 'pulsechain',
  xdc: 'xdc-network',
  chiliz: 'chiliz',
  etc: 'ethereum-classic',
  flare: 'flare-network',
  zetachain: 'zetachain',
  hemi: 'hemi',
  flowevm: 'flow-evm',
  starknet: 'starknet',
};

export const DEFAULT_TOKENS: TokenRecord[] = [
  {
    chain: 'eth',
    contract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
    name: 'USD Coin',
    symbol: 'USDC',
    decimals: 6,
    coingeckoId: 'usd-coin',
    addedAtMs: 0,
  },
  {
    chain: 'eth',
    contract: '0xdAC17F958D2ee523a2206206994597C13D831ec7',
    name: 'Tether USD',
    symbol: 'USDT',
    decimals: 6,
    coingeckoId: 'tether',
    addedAtMs: 0,
  },
  {
    chain: 'eth',
    contract: '0x6B175474E89094C44Da98b954EedeAC495271d0F',
    name: 'Dai Stablecoin',
    symbol: 'DAI',
    decimals: 18,
    coingeckoId: 'dai',
    addedAtMs: 0,
  },
  {
    chain: 'eth',
    contract: '0x514910771AF9Ca656af840dff83E8264EcF986CA',
    name: 'ChainLink Token',
    symbol: 'LINK',
    decimals: 18,
    coingeckoId: 'chainlink',
    addedAtMs: 0,
  },
  {
    chain: 'eth',
    contract: '0x1f9840a85d5aF5bf1D1762F925BDADdC4201F984',
    name: 'Uniswap',
    symbol: 'UNI',
    decimals: 18,
    coingeckoId: 'uniswap',
    addedAtMs: 0,
  },
  {
    chain: 'eth',
    contract: '0x2260FAC5E5542a773Aa44fBCfeDf7C193bc2C599',
    name: 'Wrapped BTC',
    symbol: 'WBTC',
    decimals: 8,
    coingeckoId: 'wrapped-bitcoin',
    addedAtMs: 0,
  },
  {
    chain: 'trx',
    contract: 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t',
    name: 'Tether USD',
    symbol: 'USDT',
    decimals: 6,
    coingeckoId: 'tether',
    addedAtMs: 0,
  },
  {
    // Token #21 (token gaps): Base USDC — contract, decimals and
    // CoinGecko id verified live 2026-11-22 against the CoinGecko Base
    // contract endpoint (id usd-coin, decimals 6) and the Base explorer.
    chain: 'base',
    contract: '0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913',
    name: 'USD Coin',
    symbol: 'USDC',
    decimals: 6,
    coingeckoId: 'usd-coin',
    addedAtMs: 0,
  },
  // Fourteen more primaries (UI/UX fixes, item 18): primary tokens on
  // more chains. Every contract, name, symbol and decimals below was
  // verified live 2026-11-23 — on-chain via eth_call on the chain's
  // pinned RPC (Solana RPC + TonAPI for SPL/Jetton) and against the
  // CoinGecko contract endpoint for the exact platform + contract.
  // The CoinGecko id is the contract-specific one: bridged variants
  // have their own ids (e.g. Optimism USDT is 'bridged-usdt', BSC
  // USDT is 'binance-bridged-usdt-bnb-smart-chain'), not 'tether'.
  // On-chain quirks are recorded honestly: Arbitrum USDT0 reports
  // symbol 'USD₮0'; Avalanche USDT reports name 'TetherToken' and
  // symbol 'USDt'; BSC USDT has 18 decimals.
  {
    chain: 'sol',
    contract: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
    name: 'USD Coin',
    symbol: 'USDC',
    decimals: 6,
    coingeckoId: 'usd-coin',
    addedAtMs: 0,
  },
  {
    // Solana USDT (polish lane F1, Swap S15, 2026-11-29): Solana swaps
    // offered SOL and USDC only, while Ethereum offered 8 tokens.
    // Contract verified live first-hand on loud-stone 2026-11-29, by
    // contract address, never by symbol: LI.FI's live /v1/tokens for
    // its Solana chain lists USDT at this address with 6 decimals,
    // and the Solana RPC getAccountInfo for the mint returns an
    // initialised SPL mint with decimals 6 (supply 3839903000254324
    // base units). CoinGecko id verified live 2026-12-02 against the
    // CoinGecko Solana contract endpoint for this mint (id 'tether',
    // decimals 6; the earlier 429s were a shared-egress rate limit,
    // since cleared). The id names the coin; the contract is the
    // per-chain key.
    chain: 'sol',
    contract: 'Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB',
    name: 'Tether USD',
    symbol: 'USDT',
    decimals: 6,
    coingeckoId: 'tether',
    addedAtMs: 0,
  },
  {
    chain: 'ton',
    contract: 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
    name: 'Tether USD',
    symbol: 'USD₮',
    decimals: 6,
    coingeckoId: 'tether',
    addedAtMs: 0,
  },
  {
    chain: 'eth',
    contract: '0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2',
    name: 'Wrapped Ether',
    symbol: 'WETH',
    decimals: 18,
    coingeckoId: 'weth',
    addedAtMs: 0,
  },
  {
    chain: 'matic',
    contract: '0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359',
    name: 'USD Coin',
    symbol: 'USDC',
    decimals: 6,
    coingeckoId: 'usd-coin',
    addedAtMs: 0,
  },
  {
    chain: 'matic',
    contract: '0xc2132D05D31c914a87C6611C10748AEb04B58e8F',
    name: 'USDT0',
    symbol: 'USDT0',
    decimals: 6,
    coingeckoId: 'usdt0',
    addedAtMs: 0,
  },
  {
    chain: 'arb',
    contract: '0xaf88d065e77c8cC2239327C5EDb3A432268e5831',
    name: 'USD Coin',
    symbol: 'USDC',
    decimals: 6,
    coingeckoId: 'usd-coin',
    addedAtMs: 0,
  },
  {
    chain: 'arb',
    contract: '0xFd086bC7CD5C481DCC9C85ebE478A1C0b69FCbb9',
    name: 'USD₮0',
    symbol: 'USD₮0',
    decimals: 6,
    coingeckoId: 'usdt0',
    addedAtMs: 0,
  },
  {
    chain: 'op',
    contract: '0x0b2C639c533813f4Aa9D7837CAf62653d097Ff85',
    name: 'USD Coin',
    symbol: 'USDC',
    decimals: 6,
    coingeckoId: 'usd-coin',
    addedAtMs: 0,
  },
  {
    chain: 'op',
    contract: '0x94b008aA00579c1307B0EF2c499aD98a8ce58e58',
    name: 'Tether USD',
    symbol: 'USDT',
    decimals: 6,
    coingeckoId: 'bridged-usdt',
    addedAtMs: 0,
  },
  {
    chain: 'base',
    contract: '0xfde4C96c8593536E31F229EA8f37b2ADa2699bb2',
    name: 'Tether USD',
    symbol: 'USDT',
    decimals: 6,
    coingeckoId: 'l2-standard-bridged-usdt-base',
    addedAtMs: 0,
  },
  {
    chain: 'avax',
    contract: '0xB97EF9Ef8734C71904D8002F8b6Bc66Dd9c48a6E',
    name: 'USD Coin',
    symbol: 'USDC',
    decimals: 6,
    coingeckoId: 'usd-coin',
    addedAtMs: 0,
  },
  {
    chain: 'avax',
    contract: '0x9702230A8Ea53601f5cD2dc00fDBc13d4dF4A8c7',
    name: 'TetherToken',
    symbol: 'USDt',
    decimals: 6,
    coingeckoId: 'tether',
    addedAtMs: 0,
  },
  {
    chain: 'bsc',
    contract: '0x55d398326f99059fF775485246999027B3197955',
    name: 'Tether USD',
    symbol: 'USDT',
    decimals: 18,
    coingeckoId: 'binance-bridged-usdt-bnb-smart-chain',
    addedAtMs: 0,
  },
  {
    // Token #23 (payment-chain allowlist expansion, 2026-12-04):
    // Starknet ETH — the ETH token contract on Starknet (Starknet
    // docs chain-info; starknet-addresses mainnet.json). Contract,
    // decimals and CoinGecko id verified live 2026-12-04: the
    // Starkscan keyless JSON-RPC starknet_getEvents on this contract
    // returns real Transfer events for a funded address (probe
    // record probe-starknet.md), and the CoinGecko id is 'ethereum'
    // (the coin, not a bridged variant). STRK itself needs no entry:
    // it is the native coin, offered by the payment picker's native
    // option and watched via the STRK contract in getHistory.
    chain: 'starknet',
    contract: '0x049d36570d4e46f48e99674bd3fcc84644ddd6b96f7c741b1562b82f9e004dc7',
    name: 'Ether',
    symbol: 'ETH',
    decimals: 18,
    coingeckoId: 'ethereum',
    addedAtMs: 0,
  },
];

/**
 * Identity key: chain + contractIdentity (iteration 54). The old
 * key lowercased every contract, arguing only the TRON
 * base58check case — but a Solana mint has no checksum and a TON
 * Jetton master is case-sensitive base64url, so two distinct
 * tokens differing only by letter case collided and one was
 * dropped on read (verified live). Hex contracts still fold;
 * TON raw/friendly forms canonicalise; the rest stay exact.
 */
export function tokenKey(chain: ChainId, contract: string): string {
  return `${chain}:${contractIdentity(chain, contract)}`;
}

export function tokenKeyOf(record: TokenRecord): string {
  return tokenKey(record.chain, record.contract);
}

/** True when the record is one of the 23 verified default tokens. */
export function isDefaultToken(record: TokenRecord): boolean {
  const key = tokenKeyOf(record);
  return DEFAULT_TOKENS.some((candidate) => tokenKeyOf(candidate) === key);
}

/**
 * Verified-tick rule (token gaps, item 2; Lane 1; token-verify Lane A)
 * — the definition of "verified", written down so every surface can
 * share it:
 *
 * A token is VERIFIED only when it is one of the curated in-repo
 * defaults (verified twice: in-repo + live CoinGecko), when its
 * contract resolved to a real CoinGecko listing at add time
 * (coingeckoId set by the contract endpoint for that exact chain +
 * contract), or when a trusted list verified it at add time
 * (verifiedSource set — Jupiter Strict, 1inch, Uniswap Default,
 * PancakeSwap or Bitget; see wallet/token-verification.ts). Anything else is
 * UNVERIFIED and shows "Unverified" — never a tick: a user-added
 * token by raw contract with no listing gets no tick, a copycat
 * contract with the same name/symbol as a listed token gets no tick,
 * and a token whose listing lookup failed is unverified until the
 * lookup succeeds, not verified on trust.
 * Pattern: Uniswap token-lists (membership in a curated list is the
 * verification; identity is chainId + address) and Trust Wallet
 * assets (a reviewed listing with logo + info.json is the
 * verification).
 */
export function isVerifiedToken(record: TokenRecord): boolean {
  return (
    isDefaultToken(record) ||
    record.coingeckoId !== null ||
    (record.verifiedSource !== undefined && record.verifiedSource !== null)
  );
}

/**
 * Which source verified this record, for display ("✓ Verified ·
 * CoinGecko"). A default with no recorded source is 'curated'; a
 * record with a CoinGecko id but no recorded source (added before
 * Lane A) is 'coingecko'. Null when unverified.
 */
export function verificationSourceOf(record: TokenRecord): VerifiedSource | null {
  if (record.verifiedSource !== undefined && record.verifiedSource !== null) {
    return record.verifiedSource;
  }
  if (isDefaultToken(record)) return 'curated';
  if (record.coingeckoId !== null) return 'coingecko';
  return null;
}

/**
 * Short contract display: first 6 characters + ellipsis + last 4
 * (e.g. 0xA0b8…eB48, TR7NHq…Lj6t). Values already that short are
 * returned unchanged.
 */
export function shortContract(contract: string): string {
  if (contract.length <= 12) return contract;
  return `${contract.slice(0, 6)}…${contract.slice(-4)}`;
}

/**
 * Resolve tokens by ticker or name against the in-repo registry
 * (defaults + user-added). Exact symbol matches come first, then exact
 * name, then partial symbol/name — all case-insensitive. A query that
 * resolves to nothing returns an empty list: the caller must say so
 * honestly and never invent a token. (Remote ticker/name resolution
 * lives in token-search.ts, which queries CoinGecko; this function is
 * the local half.)
 */
export function resolveTokenByTickerOrName(
  query: string,
  tokens: readonly TokenRecord[],
): TokenRecord[] {
  // Iter55: normalised search text, so USDT finds a USD₮ symbol
  // and an accented name matches without the exact composed form.
  const needle = normalizeSearchText(query);
  if (needle === '') return [];
  const exactSymbol: TokenRecord[] = [];
  const exactName: TokenRecord[] = [];
  const partial: TokenRecord[] = [];
  for (const token of tokens) {
    const symbol = normalizeSearchText(token.symbol);
    const name = normalizeSearchText(token.name);
    if (symbol === needle) exactSymbol.push(token);
    else if (name === needle) exactName.push(token);
    else if (symbol.includes(needle) || name.includes(needle)) partial.push(token);
  }
  return [...exactSymbol, ...exactName, ...partial];
}

/**
 * Resolve tokens by contract address against the in-repo registry
 * (defaults + user-added), across every chain — the local half of
 * Add Token's chain detection (§5.3: no chain picker). A contract
 * that exists on several chains returns one record per chain, so
 * the caller can offer the pick. Case-insensitive: EVM contracts
 * compare checksummed-or-lowercase, and a TRON case-variant fails
 * its checksum (see tokenKey), so lowercasing is safe for the
 * lookup while the record keeps its canonical case.
 */
export function resolveTokensByContract(
  contract: string,
  tokens: readonly TokenRecord[],
): TokenRecord[] {
  const needle = contract.trim();
  if (needle === '') return [];
  // One record per chain: the same token can appear twice in the
  // list (a default and a user-added copy of it) — a duplicate is
  // not a second chain, and the dialog must not offer it as one.
  const seen = new Set<ChainId>();
  return tokens.filter((token) => {
    if (!sameContract(token.chain, token.contract, needle)) return false;
    if (seen.has(token.chain)) return false;
    seen.add(token.chain);
    return true;
  });
}

/**
 * Which token-address family a pasted value looks like — the
 * chain-agnostic shape test for Add Token (§5.3: the dialog no
 * longer asks for the chain, so the shape has to say which chain
 * family it is). Order matters: each shape is claimed only when
 * the value cannot be another family's address.
 * - 'evm': 0x-prefixed (any length — a short one is a mistyped EVM
 *   address and gets the EVM format error) or a bare 32+ hex
 *   string (a 32+ hex string can never be a Solana mint: 40 base58
 *   chars decode to at most ~29 bytes, a mint is 32).
 * - 'trx': a T-prefixed 34-char address with a valid TRON
 *   checksum, or a T-prefixed 20+ char mistyped attempt (the TRON
 *   validator gives the specific error). A T-prefixed 34-char
 *   string that fails the TRON checksum but decodes to 32 bytes is
 *   a Solana mint starting with T, not a TRON address — and so is
 *   any T-prefixed base58 string of mint length (32–44 chars) that
 *   decodes to 32 bytes.
 * - 'ton': the 0: raw form, or the 48-char EQ/UQ friendly form.
 * - 'sol': base58, 32–44 chars, decoding to exactly 32 bytes — or
 *   a base58 string of that length that decodes to anything else,
 *   which is a mistyped mint and gets the Solana format error.
 * - 'native-coin': a bc1 address, or a 25-byte base58 address
 *   starting with 1/3/L/D — Bitcoin, Litecoin and Dogecoin have no
 *   tokens to add.
 * - 'malformed-address': long enough to be an address attempt but
 *   no known family's shape.
 * - 'name-or-ticker': anything else — resolve it by name or ticker.
 */
export type TokenAddressKind =
  | 'evm'
  | 'trx'
  | 'ton'
  | 'sol'
  | 'native-coin'
  | 'malformed-address'
  | 'name-or-ticker';

export function detectTokenAddressKind(raw: string): TokenAddressKind {
  const value = raw.trim();
  if (value === '') return 'name-or-ticker';
  // EVM: 0x-prefixed, or a bare 32+ hex string.
  if (value.startsWith('0x') || /^[0-9a-fA-F]{32,}$/.test(value)) return 'evm';
  // TON raw form: 0: + 64 hex chars — ':' is in no other alphabet.
  if (value.startsWith('0:')) return 'ton';
  // TON friendly form: exactly 48 chars starting EQ/UQ. A Solana
  // mint is at most 44 chars, so length alone separates them.
  if (
    (value.startsWith('EQ') || value.startsWith('UQ')) &&
    value.length === 48
  ) {
    return 'ton';
  }
  // Bitcoin bech32.
  if (value.startsWith('bc1')) return 'native-coin';
  // TRON: T-prefixed. Exactly 34 chars with a valid checksum is
  // TRON; a 34-char string that fails the checksum but decodes to
  // 32 bytes is a Solana mint starting with T. A T-prefixed base58
  // string of mint length (32–44) that decodes to 32 bytes is a
  // Solana mint starting with T, not a TRON address; anything else
  // T-prefixed and 20+ chars is a mistyped TRON attempt.
  if (value.startsWith('T')) {
    if (value.length === 34) {
      if (isValidTronAddress(value)) return 'trx';
      const decoded = decodeBase58(value);
      if (decoded !== null && decoded.length === 32) return 'sol';
      return 'trx';
    }
    if (
      value.length >= 32 &&
      value.length <= 44 &&
      [...value].every((ch) => BASE58_ALPHABET.includes(ch))
    ) {
      const decoded = decodeBase58(value);
      if (decoded !== null && decoded.length === 32) return 'sol';
    }
    if (value.length >= 20) return 'trx';
    return 'name-or-ticker';
  }
  // Solana: base58, 32–44 chars. A 32-byte decode is a mint; a
  // 25-byte decode starting with 1/3/L/D is a native-coin address;
  // anything else of that shape is a mistyped mint.
  if (
    value.length >= 32 &&
    value.length <= 44 &&
    [...value].every((ch) => BASE58_ALPHABET.includes(ch))
  ) {
    const decoded = decodeBase58(value);
    if (decoded !== null && decoded.length === 32) return 'sol';
    if (
      decoded !== null &&
      decoded.length === 25 &&
      (value.startsWith('1') ||
        value.startsWith('3') ||
        value.startsWith('L') ||
        value.startsWith('D'))
    ) {
      return 'native-coin';
    }
    return 'sol';
  }
  // A long string that is none of the above: the old TON rule — a
  // 40+ char attempt is most likely a mistyped Jetton master.
  if (value.length >= 40) return 'ton';
  if (value.length >= 32) return 'malformed-address';
  // A 26–35 char native-coin address (too short for a mint).
  if (
    value.length >= 26 &&
    (value.startsWith('1') ||
      value.startsWith('3') ||
      value.startsWith('L') ||
      value.startsWith('D'))
  ) {
    return 'native-coin';
  }
  return 'name-or-ticker';
}

/**
 * URL slug for a token's detail route (/assets/:chain/:slug). Defaults
 * are identified by symbol (stable, readable); user-added tokens by
 * contract (unique). The detail screen resolves by slug + chain, so a
 * contract identity in the URL still finds the record (iteration
 * 54: a user-added Solana/TON slug keeps its case, so two tokens
 * differing only by case get different routes).
 */
export function tokenSlug(record: TokenRecord): string {
  return isDefaultToken(record)
    ? record.symbol.toLowerCase()
    : contractIdentity(record.chain, record.contract);
}

/** Chains that can hold an ERC-20 token by contract address — the sixty-five EVM-transaction chains (Lane 80-APP: the 44 new adapter chains join the 16 existing; Lane E redo2, 2026-12-09: +5; Filecoin's f1 address cannot hold an ERC-20). */
export const EVM_TOKEN_CHAINS: readonly ChainId[] = EVM_TX_CHAINS;

type TokenStandard =
  | { standard: 'erc20' }
  | { standard: 'trc20' }
  | { standard: 'spl' }
  | { standard: 'jetton' }
  | { standard: null; reason: string };

/**
 * What kind of token a chain can hold. Solana SPL tokens verify through
 * the Solana RPC (mint account + Metaplex metadata + token accounts) and
 * TON Jettons through TonAPI (UI/UX fixes, item 13). BTC/LTC/DOGE have
 * no token standard at all.
 */
export function tokenStandardFor(chain: ChainId): TokenStandard {
  if (EVM_TOKEN_CHAINS.includes(chain)) return { standard: 'erc20' };
  if (chain === 'trx') return { standard: 'trc20' };
  if (chain === 'ton') return { standard: 'jetton' };
  if (chain === 'sol') return { standard: 'spl' };
  return { standard: null, reason: 'Native coin only' };
}

export type AddressValidation =
  | { ok: true; normalized: string }
  | { ok: false; error: string };

/**
 * EVM contract format + checksum (viem getAddress). A lowercase or
 * uppercase address is accepted and checksummed; a mixed-case address
 * with a bad checksum is rejected.
 */
export function validateEvmContractAddress(address: string): AddressValidation {
  if (!/^0x[0-9a-fA-F]{40}$/.test(address)) {
    return {
      ok: false,
      error: 'Enter a 40-character contract address starting with 0x',
    };
  }
  // isAddress is the checksum validator: getAddress silently
  // re-checksums a mixed-case address instead of rejecting it, so it
  // cannot be used to detect a bad checksum. A lowercase or uppercase
  // address passes isAddress and is checksummed below; a mixed-case
  // address with a wrong checksum fails here.
  if (!isAddress(address)) {
    return {
      ok: false,
      error: 'The address checksum looks wrong — check the address and try again',
    };
  }
  try {
    return { ok: true, normalized: getAddress(address) };
  } catch {
    return {
      ok: false,
      error: 'The address checksum looks wrong — check the address and try again',
    };
  }
}

/**
 * TRON base58 address → 21-byte hex (0x41 version + 20-byte hash), or
 * null when the shape or the double-SHA-256 checksum is wrong. The
 * 4-byte checksum is verified but not part of the address: this matches
 * the repo convention (adapters/trx.ts: "21 address bytes") and the
 * hex form TronGrid expects with visible:false. Verified against the
 * USDT contract: TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t →
 * 41a614f803b6fd780986a42c78ec9c7f77e6ded13c.
 */
export function tronAddressToHex(address: string): string | null {
  const decoded = decodeBase58(address);
  if (decoded === null || decoded.length !== 25) return null;
  if (decoded[0] !== 0x41) return null;
  const payload = decoded.subarray(0, 21);
  const checksum = hexToBytes(sha256(hexToBytes(sha256(payload))));
  const expected = checksum.subarray(0, 4);
  const actual = decoded.subarray(21);
  for (let i = 0; i < 4; i += 1) {
    if (expected[i] !== actual[i]) return null;
  }
  return [...payload].map((b) => b.toString(16).padStart(2, '0')).join('');
}

export function isValidTronAddress(address: string): boolean {
  return tronAddressToHex(address) !== null;
}

/** TRON Base58Check: 34 chars, starts with T, valid double-SHA-256 checksum. */
export function validateTronContractAddress(address: string): AddressValidation {
  if (
    address.length !== 34 ||
    !address.startsWith('T') ||
    ![...address].every((ch) => BASE58_ALPHABET.includes(ch)) ||
    !isValidTronAddress(address)
  ) {
    return {
      ok: false,
      error: 'Enter a valid TRON contract address starting with T',
    };
  }
  return { ok: true, normalized: address };
}

/**
 * Solana mint address: base58, decoding to exactly 32 bytes. No
 * checksum exists for a mint (base58 only), so a well-formed address
 * that is not a mint is caught by the on-chain check, not here.
 */
export function validateSolMintAddress(address: string): AddressValidation {
  const decoded = decodeBase58(address);
  if (decoded === null || decoded.length !== 32) {
    return {
      ok: false,
      error: 'Enter a valid Solana mint address',
    };
  }
  return { ok: true, normalized: address };
}

/** Base64url → bytes (atob is standard base64 only). Returns null on bad input. */
/**
 * atob output -> bytes. Shared by decodeBase64Url here and decodeBase64
 * in adapters/token-balances.ts.
 */
export function base64ToBytes(binary: string): Uint8Array {
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

function decodeBase64Url(value: string): Uint8Array | null {
  const base64 = value.replace(/-/g, '+').replace(/_/g, '/');
  const padded = base64 + '='.repeat((4 - (base64.length % 4)) % 4);
  try {
    return base64ToBytes(atob(padded));
  } catch {
    return null;
  }
}

/**
 * TON Jetton master address: the raw form (`0:` + 64 hex chars) or the
 * user-friendly form (48 base64url chars decoding to 36 bytes: flags
 * 0x11 bounceable / 0x51 non-bounceable, workchain 0x00 / 0xff, 32-byte
 * hash, 2-byte CRC). The CRC is not re-checked here — the on-chain
 * TonAPI lookup is the real check, and a CRC typo fails there.
 */
export function validateTonJettonAddress(address: string): AddressValidation {
  if (/^0:[0-9a-fA-F]{64}$/.test(address)) {
    return { ok: true, normalized: address };
  }
  if (address.length !== 48) {
    return {
      ok: false,
      error: 'Enter a valid TON Jetton master address',
    };
  }
  const decoded = decodeBase64Url(address);
  if (
    decoded === null ||
    decoded.length !== 36 ||
    (decoded[0] !== 0x11 && decoded[0] !== 0x51) ||
    (decoded[1] !== 0x00 && decoded[1] !== 0xff)
  ) {
    return {
      ok: false,
      error: 'Enter a valid TON Jetton master address',
    };
  }
  return { ok: true, normalized: address };
}

/**
 * On-chain metadata rules (Lane 1 §7.3): name non-empty, symbol 1–11
 * printable chars, decimals an integer 0–36. Returns the specific
 * problem, or null when the metadata is valid.
 */
export function validateTokenMetadata(
  name: string,
  symbol: string,
  decimals: number,
): string | null {
  // Iter52: a name of only bidi/control characters is empty,
  // and a symbol carrying them can reorder beside a balance.
  if (typeof name !== 'string' || cleanDisplayText(name, 120) === '') {
    return 'Could not read this token — its name is empty';
  }
  if (
    typeof symbol !== 'string' ||
    symbol.length < 1 ||
    symbol.length > 11 ||
    // Printable only: no control characters and no whitespace. Real
    // symbols are not ASCII-only — TON USDT is 'USD₮' on TonAPI — so
    // non-ASCII printable characters are accepted.
    hasUnsafeDisplayText(symbol) ||
    /\s/.test(symbol)
  ) {
    return 'Could not read this token — its symbol is invalid';
  }
  if (!Number.isSafeInteger(decimals) || decimals < 0 || decimals > 36) {
    return 'Could not read this token — its decimals value is invalid';
  }
  return null;
}

/** Same network + contract (case-normalised) already in the list. */
export function isDuplicateToken(
  list: readonly TokenRecord[],
  chain: ChainId,
  contract: string,
): boolean {
  const key = tokenKey(chain, contract);
  return list.some((record) => tokenKeyOf(record) === key);
}

export function addCustomTokenToList(
  list: readonly TokenRecord[],
  record: TokenRecord,
): { list: TokenRecord[] } | { error: 'Already added' } {
  if (isDuplicateToken(list, record.chain, record.contract)) {
    return { error: 'Already added' };
  }
  return { list: [...list, record] };
}

/**
 * Remove a user-added token from the custom list (Lane C §6b fix):
 * a token added by contract — verified or fake/unverified alike —
 * must be removable without wiping the wallet. Matches by the same
 * chain + case-normalised contract key as duplicate detection, so a
 * pasted address removes the record regardless of its casing.
 * Default tokens are never in this list, so they can never be removed
 * this way.
 */
export function removeCustomTokenFromList(
  list: readonly TokenRecord[],
  chain: ChainId,
  contract: string,
): { list: TokenRecord[] } | { error: 'Not found' } {
  const key = tokenKey(chain, contract);
  if (!list.some((record) => tokenKeyOf(record) === key)) {
    return { error: 'Not found' };
  }
  return { list: list.filter((record) => tokenKeyOf(record) !== key) };
}

// --- Persistence (localStorage, versioned keys, public data only) ---
// Follows the existing precedent (bawa-watch-only-xpubs,
// bawa-vault-addresses:v1): versioned JSON, best-effort writes, never
// secrets. The 23 default tokens are NOT stored here — they live in code
// so a fresh wallet always loads the 44; this key holds user-added
// tokens only.

export const ENABLED_CHAINS_KEY = 'bawa:enabled-chains:v1';
export const CUSTOM_TOKENS_KEY = 'bawa:custom-tokens:v1';

export interface TokenStore {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
}

function defaultStore(): TokenStore | null {
  try {
    if (typeof globalThis.localStorage === 'undefined') return null;
    return globalThis.localStorage;
  } catch {
    return null;
  }
}


/**
 * The curated default view (Lane 80-APP, 2026-11-24): the 22 chains the
 * wallet shipped with, in registry order. The registry now holds 95
 * chains, but the default view stays curated — the 73 new chains are
 * reachable via Add Token / chain management, never dumped into the
 * default dashboard (which stays 44 rows: 22 natives + 22 of the 23 default
 * tokens). A stored enabled-chains list still wins over this default.
 */
export const DEFAULT_ENABLED_CHAINS: readonly ChainId[] = [
  'btc', 'eth', 'trx', 'ton', 'sol', 'bsc', 'matic', 'arb', 'op', 'base',
  'avax', 'ltc', 'doge', 'gnosis', 'celo', 'linea', 'mantle', 'scroll',
  'opbnb', 'metis', 'aurora', 'fantom',
];

/**
 * Read the enabled-chains list. A stored list always wins. When nothing
 * valid is stored, `fallbackChains` is used (default: the 22 curated
 * chains). Phase 8: the caller that owns the template — the wallet
 * provider — passes the template default here, so this data-layer
 * module never imports the template config (which reads template.json
 * — a static JSON import the Android-registry generator's transpile
 * closure cannot load). Any other caller gets the curated default.
 */
export function readEnabledChains(
  store?: TokenStore,
  fallbackChains: readonly ChainId[] = DEFAULT_ENABLED_CHAINS,
): ChainId[] {
  const storage = store ?? defaultStore();
  const fallback = [...fallbackChains];
  try {
    const raw = storage?.getItem(ENABLED_CHAINS_KEY);
    if (raw === null || raw === undefined || raw.length > 65_536) {
      return fallback;
    }
    const parsed: unknown = JSON.parse(raw);
    if (!isRecord(parsed) || parsed.version !== 1 || !Array.isArray(parsed.chains)) {
      return fallback;
    }
    // Iter46: the stored array was walked whole (300,000
    // crafted entries on boot and every cross-tab sync) with
    // an includes scan per entry. Bound the walk; a real list
    // holds at most the 95 registry chains.
    const stored = new Set<string>();
    for (const chain of (parsed.chains as unknown[]).slice(0, 1_000)) {
      if (
        typeof chain === 'string' &&
        (SUPPORTED_CHAINS as readonly string[]).includes(chain)
      ) {
        stored.add(chain);
      }
    }
    const chains = [...stored] as ChainId[];
    // Preserve registry order; an empty stored list means "none enabled"
    // only when it was explicitly stored that way — but an empty list
    // can never be produced by the UI (the last chain cannot be
    // disabled), so treat it as corrupt and fall back to the curated default.
    if (chains.length === 0) return fallback;
    return SUPPORTED_CHAINS.filter((chain) => stored.has(chain));
  } catch {
    return fallback;
  }
}

export function writeEnabledChains(chains: readonly ChainId[], store?: TokenStore): boolean {
  const storage = store ?? defaultStore();
  try {
    if (storage === null) return false;
    storage.setItem(
      ENABLED_CHAINS_KEY,
      JSON.stringify({ version: 1, chains: [...chains] }),
    );
    return true;
  } catch {
    // Iter16: report the failure (see writeAddressBook).
    return false;
  }
}

/** The known verification sources, for record validation. */
const VERIFIED_SOURCES: readonly VerifiedSource[] = [
  'curated',
  'coingecko',
  'jupiter-strict',
  'one-inch',
  'uniswap-default',
  'pancakeswap',
  'bitget',
];

/** The known icon sources, for record validation. */
const TOKEN_ICON_SOURCES: readonly TokenIconSource[] = [
  'trustwallet',
  'coingecko',
  'token-list',
];

function isValidTokenRecord(value: unknown): value is TokenRecord {
  if (!isRecord(value)) return false;
  if (typeof value.chain !== 'string' || !(SUPPORTED_CHAINS as readonly string[]).includes(value.chain)) {
    return false;
  }
  // Iter45: bound stored token fields to real sizes (the add
  // flow only ever writes short values); an unbounded name or
  // icon URL rendered whole in every token list.
  if (typeof value.contract !== 'string' || value.contract === '' || value.contract.length > 256) return false;
  if (typeof value.name !== 'string' || value.name === '' || value.name.length > 120) return false;
  if (typeof value.symbol !== 'string' || value.symbol === '' || value.symbol.length > 32) return false;
  const decimals = value.decimals;
  if (typeof decimals !== 'number' || !Number.isSafeInteger(decimals) || decimals < 0 || decimals > 36) {
    return false;
  }
  if (
    value.coingeckoId !== null &&
    (typeof value.coingeckoId !== 'string' ||
      value.coingeckoId === '' ||
      value.coingeckoId.length > 128)
  ) {
    return false;
  }
  // 0 is the built-in defaults' stamp; a stored custom token
  // was added at a real time, never in the far future.
  if (
    typeof value.addedAtMs !== 'number' ||
    !Number.isFinite(value.addedAtMs) ||
    value.addedAtMs < 0 ||
    value.addedAtMs > Date.now() + 24 * 60 * 60 * 1000
  ) {
    return false;
  }
  // Lane A: the new optional fields, validated when present — a
  // record with a bogus source or a non-HTTPS icon URL is corrupt
  // and is dropped on read, like any other invalid record.
  if (
    value.verifiedSource !== undefined &&
    value.verifiedSource !== null &&
    !VERIFIED_SOURCES.includes(value.verifiedSource as VerifiedSource)
  ) {
    return false;
  }
  if (
    value.iconUrl !== undefined &&
    value.iconUrl !== null &&
    (typeof value.iconUrl !== 'string' ||
      value.iconUrl.length > 2048 ||
      !value.iconUrl.startsWith('https://'))
  ) {
    return false;
  }
  if (
    value.iconSource !== undefined &&
    value.iconSource !== null &&
    !TOKEN_ICON_SOURCES.includes(value.iconSource as TokenIconSource)
  ) {
    return false;
  }
  return true;
}

export function readCustomTokens(store?: TokenStore): TokenRecord[] {
  const storage = store ?? defaultStore();
  try {
    const raw = storage?.getItem(CUSTOM_TOKENS_KEY);
    if (raw === null || raw === undefined || raw.length > 2_000_000) {
      return [];
    }
    const parsed: unknown = JSON.parse(raw);
    if (!isRecord(parsed) || parsed.version !== 1 || !Array.isArray(parsed.tokens)) {
      return [];
    }
    // Iter45: bound the walk, dedupe by chain:contract
    // first-wins and cap the read — the stored list was
    // returned whole however long it was.
    const seen = new Set<string>();
    const tokens: TokenRecord[] = [];
    for (const value of (parsed.tokens as unknown[]).slice(0, 10_000)) {
      if (!isValidTokenRecord(value)) continue;
      const key = tokenKey(value.chain, value.contract);
      if (seen.has(key)) continue;
      seen.add(key);
      // Iter52: stored name/symbol render beside balances;
      // clean formatting controls, drop what cleans to empty.
      const name = cleanDisplayText(value.name, 120);
      const symbol = cleanDisplayText(value.symbol, 32).replace(/\s+/g, '');
      if (name === '' || symbol === '' || /\s/.test(symbol)) continue;
      tokens.push({ ...value, name, symbol });
      if (tokens.length >= 1000) break;
    }
    return tokens;
  } catch {
    return [];
  }
}

export function writeCustomTokens(tokens: readonly TokenRecord[], store?: TokenStore): boolean {
  const storage = store ?? defaultStore();
  try {
    if (storage === null) return false;
    storage.setItem(
      CUSTOM_TOKENS_KEY,
      JSON.stringify({ version: 1, tokens: [...tokens] }),
    );
    return true;
  } catch {
    // Iter16: report the failure (see writeAddressBook).
    return false;
  }
}

/**
 * Sort keys for balance-aware asset ordering (Send / Receive pickers) —
 * how the top wallets order a token list: non-zero balances first,
 * highest fiat value first, then zero balances in registry order. Nothing
 * is hidden when nothing has a balance. Callers pass precomputed keys:
 * Send/Receive load no price feed, so fiatMinorUnits is null there and
 * the order is hasBalance, then registry order.
 */
interface BalanceSortKey {
  hasBalance: boolean;
  fiatMinorUnits: number | null;
}

export function orderAssetsByBalance<T extends BalanceSortKey>(
  assets: readonly T[],
): T[] {
  return [...assets]
    .map((asset, index) => ({ asset, index }))
    .sort((a, b) => {
      if (a.asset.hasBalance !== b.asset.hasBalance) {
        return a.asset.hasBalance ? -1 : 1;
      }
      const aFiat = a.asset.fiatMinorUnits;
      const bFiat = b.asset.fiatMinorUnits;
      if (aFiat !== null && bFiat !== null && aFiat !== bFiat) {
        return bFiat - aFiat;
      }
      if (aFiat !== null && bFiat === null) return -1;
      if (aFiat === null && bFiat !== null) return 1;
      return a.index - b.index;
    })
    .map(({ asset }) => asset);
}
