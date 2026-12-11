/**
 * Add Token dialog (token discovery).
 *
 * One dialog, two modes:
 * - "Add token" (default): type a name, ticker, or contract address
 *   and the wallet detects the token itself — no chain picker (§5.3).
 *   A name/ticker resolves through the local registry then CoinGecko;
 *   a contract resolves through the local registry then DexScreener
 *   search, which says which chain(s) it trades on. TRON, Solana and
 *   TON addresses carry their chain in their shape. A token whose
 *   chain is turned off is not added silently — the dialog says which
 *   chain is off and points at Networks, where chains turn on and off.
 *   A token no source finds gets the same pointer, not a dead error.
 *   The add is two steps: the first Add press checks the token and
 *   shows a pre-add preview, the second press adds it.
 * - "Add chain": enable one of the 95 registry chains. No free-text
 *   chain field — a 96th chain is impossible by design. Lane E
 *   (2026-11-24): each row shows the chain's real logo (ChainLogo)
 *   — the 28 chains that used to have no logo now have one.
 *
 * Lane 1: the contract field also accepts a ticker or name ("sushi").
 * An address-shaped input keeps the strict format error; anything else
 * is resolved as a ticker/name (local registry first, then CoinGecko)
 * — one match is filled in and added, several matches are shown for
 * the user to pick, none shows the format error. Search results carry
 * the verified mark (Verified badge when the token is verified by the
 * isVerifiedToken rule, "Unverified" otherwise), and the add result
 * says which one it is — a token found by ticker search keeps its
 * CoinGecko listing id when the second lookup is rate-limited, so the
 * add does not lose its verified mark.
 *
 * Lane 4 (swap programme, 2026-11-29): the add is two steps now — the
 * first Add press checks the token and shows a pre-add preview (name,
 * icon, ticker, verification state, chain, full contract, live price,
 * and the real on-chain balance, in the shape of the asset row that
 * will appear), and only the second press — "Add <SYMBOL>" — adds it.
 * Nothing is added blind any more. A search that matches nothing gets
 * its own empty state (what was searched, why nothing matched, what
 * to try next) instead of a bare error line; a rate-limit stays a
 * distinct "Search failed" error, never "no token found".
 *
 * U1 (§5.2/§5.3, 2026-12-05): the chain picker is gone from Add Token
 * — detection resolves the chain (see detectTokenAddressKind in
 * wallet/tokens.ts and searchTokensByContractAddress in
 * wallet/token-search.ts). The preview shows the token, the chain
 * beside it as a chip, and the contract below it — short form with a
 * tap to expand and a Copy button for the full value, never a broken
 * wrap. The Verified mark is the green success badge (trust, not
 * clutter) with its source as adjacent text, in the Add Token flow
 * only. The Add Chain list reuses the shared picker's family
 * grouping (Cosmos is its own family since U1 — the nine Cosmos SDK
 * chains no longer sit in Other).
 *
 * Built on the existing dialog.tsx / Button / Input / Label primitives
 * and the 4-colour drawing-illustration style; the Add Chain
 * list reuses the shared picker's family grouping (P1 Lane S1).
 * The dialog content portals to document.body, as DialogContent does
 * for every dialog in this codebase.
 */
import { Fragment, useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react';
import type { ChainId } from '../engine/boundary';
import { availableFor, chainConfig, filterChains } from '../wallet/chains';
import { filterAllowedChains } from '../wallet/template';
import { ChainLogo } from './token-logo';
import {
  groupChainsByFamily,
  readLastUsedChain,
  recordLastUsedChain,
} from './chain-search-select';
import { Badge } from '../ui/components/badge';
import { CopyButton } from '../ui/components/copy-button';
import { BawaIcon } from '../ui/components/icons';
import {
  humanReasonMessage,
  useWallet,
} from '../state/wallet-context';
import {
  DEFAULT_TOKENS,
  COINGECKO_PLATFORM_FOR_CHAIN,
  detectTokenAddressKind,
  isDefaultToken,
  isDuplicateToken,
  isVerifiedToken,
  resolveTokenByTickerOrName,
  resolveTokensByContract,
  shortContract,
  tokenKey,
  validateEvmContractAddress,
  validateSolMintAddress,
  validateTonJettonAddress,
  validateTronContractAddress,
  verificationSourceOf,
  verifiedSourceLabel,
  type AddressValidation,
  type TokenAddressKind,
  type TokenRecord,
  type VerifiedSource,
} from '../wallet/tokens';
import { formatListAmountWithSymbol } from '../wallet/chain-amount-format';
import { isZeroOrBurnAddress } from '../wallet/address-detection';
import { formatChangePct, formatUnitPriceUsd, type PriceEntry } from '../wallet/prices';
import {
  fetchTokenPrices,
  fiatValueForTokenBalance,
  tokenPriceRequests,
} from '../wallet/token-prices';
import type { BalanceState } from '../wallet/balance-state';
import {
  checkBannedToken,
  resolveTokenIcon,
  resolveTokenListVerification,
} from '../wallet/token-verification';
import {
  searchTokensByContractAddress,
  searchTokensByNameOrTicker,
  type TokenSearchCandidate,
} from '../wallet/token-search';
// NOTE: token-balances is dynamically imported at submit time (see
// handleSubmitToken), never statically: it pulls viem's readContract /
// ABI machinery, which must stay out of the eager bundle — the
// wallet-context already loads it lazily for balance refreshes, and a
// static import here would hoist the same machinery into the shared
// chunks and blow the bundle budget (measured +73 KB, 2026-11-22).
import { Button } from '../ui/components/button';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from '../ui/components/dialog';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import { TokenLogo } from './token-logo';

/**
 * The owner's address for a token chain: the vault address first, then
 * the watch-only derived address. Both shapes are handled (a plain
 * string in vaultAddresses, a { address } record in addresses).
 */
function ownerAddressFor(
  wallet: ReturnType<typeof useWallet>,
  chain: ChainId,
): string | undefined {
  const fromVault = wallet.vaultAddresses?.[chain]?.[0];
  if (typeof fromVault === 'string' && fromVault !== '') return fromVault;
  const first: unknown = wallet.addresses?.[chain]?.[0];
  if (typeof first === 'string' && first !== '') return first;
  if (first !== null && typeof first === 'object' && 'address' in first) {
    const address = (first as { address: unknown }).address;
    if (typeof address === 'string' && address !== '') return address;
  }
  return undefined;
}

/** Format + checksum validation for a detected address kind (§5.3:
    the chain comes from the shape now, not a picker — the kind is
    what detectTokenAddressKind returned, so 'evm'/'trx'/'sol'/'ton'
    are the only kinds that reach here). */
function validateContractForKind(
  kind: 'evm' | 'trx' | 'sol' | 'ton',
  raw: string,
): AddressValidation {
  if (kind === 'trx') return validateTronContractAddress(raw);
  if (kind === 'sol') return validateSolMintAddress(raw);
  if (kind === 'ton') return validateTonJettonAddress(raw);
  return validateEvmContractAddress(raw);
}

/** Format + checksum validation for a known chain — the preview
    builder's check, where the chain was already detected. */
function validateContractFor(chain: ChainId, raw: string): AddressValidation {
  if (chain === 'trx') return validateTronContractAddress(raw);
  if (chain === 'sol') return validateSolMintAddress(raw);
  if (chain === 'ton') return validateTonJettonAddress(raw);
  return validateEvmContractAddress(raw);
}

/**
 * Deep Audit 3 (D-N1): the Add Token search's client-side time box.
 * The per-fetch 10 s timeouts inside wallet/token-search do not bound
 * the whole search — response.json() is uncovered, and the search +
 * up to 3 detail fetches stack to ~40 s when every leg is slow. Lane
 * D saw 11 searches spin past 120 s with no error at all. 45 s: a
 * healthy search lands in ~10 s (Lane D: 9 Sushi candidates in 10 s)
 * and the slowest legitimate sequence (1 search + 3 detail fetches
 * at their 10 s caps) is ~40 s, so 45 s lets a slow-but-alive feed
 * finish while cutting the unbounded spin to well under the 120 s
 * users currently wait. When it fires, onSearch surfaces the D-F7
 * "Search is unavailable right now…" message plus a Retry button.
 */
export const ADD_TOKEN_SEARCH_TIMEOUT_MS = 45_000;

// Deep-testing fixes (B-06): a 0x 40-hex value in the contract field
// makes Search resolve that contract instead of re-running the stale
// name/ticker query.
const CONTRACT_ADDRESS_RE = /^0x[0-9a-fA-F]{40}$/;

/** One ticker/name resolution: local registry first, then CoinGecko. */
type QueryResolution =
  | { kind: 'found'; candidates: TokenSearchCandidate[] }
  | { kind: 'not-found' }
  | { kind: 'error'; reason: string };

/**
 * Lane 4: the pre-add preview — a snapshot of exactly what adding
 * this token will produce, shown BEFORE the user confirms. The record
 * is the one that will be persisted; the balance is the real on-chain
 * balance for the owner's address on this chain (0 for a wallet that
 * holds none of it yet); the price is the live per-unit price when a
 * feed has one, and the row text is what the Assets list will show.
 * Display strings are computed once at build time, so the preview
 * can never drift from the checks that produced it.
 */
interface TokenPreview {
  record: TokenRecord;
  balanceBaseUnits: string;
  /** "0 SUSHI" / "2.5 USDC" — the amount as the asset row shows it. */
  amountText: string;
  /** "$0.00" / "$2.50" when the balance has a fiat value, else null. */
  balanceWorth: string | null;
  /** "$0.00" / "$2.50" / "Price unavailable" / "Price expired". */
  fiatText: string;
  /** "$0.1435" when a live price exists, else null. */
  priceText: string | null;
  /** "24h +0.35%" when the feed sent a movement, else null. */
  changeText: string | null;
}

export function AddTokenDialog({
  open,
  onOpenChange,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const wallet = useWallet();
  const [mode, setMode] = useState<'token' | 'chain'>('token');
  // U1 (§5.3): no chain state any more — the dialog never asks for
  // the chain. It is detected from the input on submit (shape for
  // TRON/Solana/TON, registry + DexScreener for an EVM contract,
  // registry + CoinGecko for a name/ticker) and carried on the
  // picked candidate / preview record after that.
  const [contract, setContract] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [status, setStatus] = useState<ReactNode | null>(null);
  const [checking, setChecking] = useState(false);
  // Token gaps, item 2: find a token by ticker or name. The local
  // registry is tried first; only then CoinGecko. A query that
  // resolves nowhere says so honestly — a token is never invented.
  const [searchQuery, setSearchQuery] = useState('');
  const [searchCandidates, setSearchCandidates] = useState<
    TokenSearchCandidate[] | null
  >(null);
  // Lane 5: the Add-chain list is 95 rows with no way to find one.
  // Same filter helper as the watch-only chain picker.
  const [chainQuery, setChainQuery] = useState('');
  const [searching, setSearching] = useState(false);
  const [searchError, setSearchError] = useState<string | null>(null);
  // Deep Audit 3 (D-N1): the search generation + its timeout timer.
  // The generation is bumped on every new search, every query edit
  // and every dialog close, so a stale search — or its timeout —
  // can never touch the UI after the user has moved on. The timer
  // is cleared whenever its search settles or is retired, so no
  // timeout fires for a search that is no longer running.
  const searchSeqRef = useRef(0);
  const searchTimeoutRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const cancelPendingSearch = (): void => {
    searchSeqRef.current += 1;
    if (searchTimeoutRef.current !== null) {
      clearTimeout(searchTimeoutRef.current);
      searchTimeoutRef.current = null;
    }
  };
  // Lane 4: a search that matched nothing — the query it was for, so
  // the empty state can say what was searched and what to try next.
  // Distinct from searchError: a rate-limit is a failure, not a
  // no-match, and must never read as "no token found".
  const [searchNoMatch, setSearchNoMatch] = useState<string | null>(null);
  // Lane 4: the pre-add preview for the chain + contract currently in
  // the form, or null. Any edit to the chain or contract discards it —
  // a preview must never confirm a token the form no longer names.
  const [preview, setPreview] = useState<TokenPreview | null>(null);
  // Lane 1: the search candidate the user picked (via Use, or the
  // single match auto-resolved from the contract field). Its
  // CoinGecko id is carried into the add when the second lookup is
  // rate-limited, so a search-found token keeps its verified mark —
  // but only when the chain + contract being added still match it.
  const [pickedCandidate, setPickedCandidate] =
    useState<TokenSearchCandidate | null>(null);
  // U1 (§5.2): the preview's contract address is short until tapped
  // — expanded shows the full value. Reset whenever the preview
  // changes, so a new token never inherits the old one's expansion.
  const [contractExpanded, setContractExpanded] = useState(false);
  useEffect(() => {
    setContractExpanded(false);
  }, [preview]);
  const inputRef = useRef<HTMLInputElement>(null);

  // Fresh state every time the dialog opens.
  useEffect(() => {
    if (!open) return;
    // Deep Audit 3 (D-N1): a search from the previous open is
    // retired — its timeout must never fire into the fresh dialog.
    cancelPendingSearch();
    setMode('token');
    setContract('');
    setError(null);
    setStatus(null);
    setChecking(false);
    setSearchQuery('');
    setSearchCandidates(null);
    setSearchError(null);
    setSearchNoMatch(null);
    setSearching(false);
    setPreview(null);
    setPickedCandidate(null);
    setChainQuery('');
    // Closing (or unmounting) retires the in-flight search too.
    return () => {
      cancelPendingSearch();
    };
  }, [open ]);

  // The addable chains are the registry chains with derivation —
  // availableFor('derive') is the full 95 in production. The
  // screen layer only depends on the two chains-module names the
  // screen tests mock (availableFor, chainConfig); importing
  // SUPPORTED_CHAINS here broke those tests at module load even
  // though the dialog never opens there.
  // Phase 8: only chains this build's template allows can gain a token.
  // The picker itself filters again.
  const addableChains = filterAllowedChains(availableFor('derive'));
  const enabledChains = wallet.enabledChains ?? [...addableChains];
  // Lane 4: the previewed token's verification, for the preview card
  // — the same rule the asset row uses, so the card and the row can
  // never disagree about the tick.
  const previewSource = preview === null ? null : verificationSourceOf(preview.record);
  const previewVerified =
    preview !== null && isVerifiedToken(preview.record) && previewSource !== null;
  const filteredAddChains = filterChains(addableChains, chainQuery).filter(
    (chainId) => !enabledChains.includes(chainId),
  );
  // P1 (Lane S1): the Add Chain list reuses the shared picker's
  // family grouping, with the last-used chain first.
  const lastUsedAddChain = readLastUsedChain(addableChains);
  const addChainGroups = groupChainsByFamily(
    filteredAddChains,
    lastUsedAddChain !== null && filteredAddChains.includes(lastUsedAddChain)
      ? [lastUsedAddChain]
      : [],
  );

  const switchMode = (next: 'token' | 'chain') => {
    setMode(next);
    setError(null);
    setStatus(null);
    setPreview(null);
    setSearchNoMatch(null);
  };

  const onAddChain = (chainId: ChainId) => {
    wallet.setChainEnabled(chainId, true);
    recordLastUsedChain(chainId);
    setStatus(`${chainConfig(chainId).displayName} added`);
  };

  // Lane 1: one ticker/name resolution shared by the Search button
  // and the contract field's ticker fallback (see onSubmit). Local
  // registry first (no network): defaults + user-added. Only then
  // CoinGecko. A query that resolves nowhere says so honestly — a
  // token is never invented.
  const resolveQuery = async (query: string): Promise<QueryResolution> => {
    const local = resolveTokenByTickerOrName(query, [
      ...DEFAULT_TOKENS,
      ...(wallet.customTokens ?? []),
    ]);
    if (local.length > 0) {
      return {
        kind: 'found',
        candidates: local.map((record) => ({
          chain: record.chain,
          contract: record.contract,
          name: record.name,
          symbol: record.symbol,
          decimals: record.decimals,
          coingeckoId: record.coingeckoId ?? '',
          // Lane 1: the local candidate's verified state, by the
          // isVerifiedToken rule — a registry default is verified,
          // an unlisted user-added token is not.
          verified: isVerifiedToken(record),
        })),
      };
    }
    const remote = await searchTokensByNameOrTicker(query, globalThis.fetch);
    if (remote.status === 'found') return { kind: 'found', candidates: remote.candidates };
    if (remote.status === 'not-found') return { kind: 'not-found' };
    return { kind: 'error', reason: remote.reason };
  };

  // U1 (§5.3): one contract-address resolution shared by the submit
  // path — the local registry first (no network), then DexScreener
  // search, which says which chain(s) the contract trades on. A
  // contract that resolves nowhere says so honestly — a token is
  // never invented, and no chain is ever guessed.
  const resolveContract = async (
    normalized: string,
  ): Promise<QueryResolution> => {
    const local = resolveTokensByContract(normalized, [
      ...DEFAULT_TOKENS,
      ...(wallet.customTokens ?? []),
    ]);
    if (local.length > 0) {
      return {
        kind: 'found',
        candidates: local.map((record) => ({
          chain: record.chain,
          contract: record.contract,
          name: record.name,
          symbol: record.symbol,
          decimals: record.decimals,
          coingeckoId: record.coingeckoId ?? '',
          // Lane 1: the local candidate's verified state, by the
          // isVerifiedToken rule — a registry default is verified,
          // an unlisted user-added token is not.
          verified: isVerifiedToken(record),
        })),
      };
    }
    const remote = await searchTokensByContractAddress(
      normalized,
      globalThis.fetch,
    );
    if (remote.status === 'found') {
      return { kind: 'found', candidates: remote.candidates };
    }
    if (remote.status === 'not-found') return { kind: 'not-found' };
    return { kind: 'error', reason: remote.reason };
  };

  // Batch 8 (E2E split) product fix: an EVM contract with no
  // DexScreener pair (ANTS on BSC, aGnoGHO on Gnosis — both real,
  // both pair-less) could not be added at all after the chain
  // picker was removed: detection resolved nowhere and the dialog
  // refused a real token. The fallback probes the enabled EVM
  // chains on-chain (eth_getCode + metadata + balance via
  // verifyEvmToken, the same verification the preview runs) and
  // offers the chain(s) where the contract actually is a token.
  // No chain is guessed: a chain only counts when verification
  // succeeds there, and several successes become the pick list.
  const probeContractOnEnabledChains = async (
    normalized: string,
  ): Promise<QueryResolution> => {
    const { verifyEvmToken } = await import(
      '../wallet/adapters/token-balances'
    );
    const evmChains = enabledChains.filter(
      (chainId) => chainConfig(chainId).evmChainId !== null,
    );
    const results = await Promise.all(
      evmChains.map(async (chainId) => {
        const ownerAddress = ownerAddressFor(wallet, chainId);
        if (ownerAddress === undefined) return null;
        if (isAlreadyAdded(chainId, normalized)) return null;
        const verification = await verifyEvmToken({
          chain: chainId,
          contract: normalized,
          ownerAddress,
        }).catch(() => null);
        if (verification === null || !verification.ok) return null;
        return {
          chain: chainId,
          contract: normalized,
          name: verification.metadata.name,
          symbol: verification.metadata.symbol,
          decimals: verification.metadata.decimals,
          coingeckoId: '',
          verified: false,
        };
      }),
    );
    const candidates = results.filter(
      (candidate): candidate is NonNullable<typeof candidate> =>
        candidate !== null,
    );
    return candidates.length > 0
      ? { kind: 'found', candidates }
      : { kind: 'not-found' };
  };

  // U1 (§5.3): a token that is already in the wallet answers
  // "Already added" even when its chain is off — the duplicate
  // check runs before the turned-off guidance, so a re-add is never
  // misread as a chain problem.
  const isAlreadyAdded = (chainId: ChainId, contractValue: string): boolean =>
    isDuplicateToken(
      [...DEFAULT_TOKENS, ...(wallet.customTokens ?? [])],
      chainId,
      contractValue,
    );

  // U1 (§5.3): a token whose chain is turned off is not previewed
  // or added silently — its rows would stay hidden until the chain
  // is enabled, so the user would add a token and see nothing. The
  // guidance names the chain and the Networks section where chains
  // turn on and off, so the user knows where to enable it and retry.
  // It is a status, not an error: the token is real, its chain is off.
  const chainOffGuidance = (chainId: ChainId, tokenLabel: string): string =>
    `${tokenLabel} is on ${chainConfig(chainId).displayName}, which is turned off. Turn on ${chainConfig(chainId).displayName} in Networks, then add the token.`;

  // Deep Audit 2 (D-F7): a failed search used to read "Search failed:
  // Please try again later." for every cause — the user could not
  // tell a rate limit from a broken search. Name the cause and the
  // retry; anything else falls back to the shared human message.
  function searchFailureMessage(reason: string | undefined): string {
    const normalized = (reason ?? '').toLowerCase();
    if (
      normalized.includes('429') ||
      normalized.includes('rate-limit') ||
      normalized.includes('rate limit') ||
      normalized.includes('ratelimited')
    ) {
      return 'Search was rate-limited — try again in a minute.';
    }
    if (
      normalized.includes('network') ||
      normalized.includes('timeout') ||
      // Deep Audit 4 (D-N2): the inner 10 s abort rejects with
      // 'timed out', not 'timeout' — without this the stall path fell
      // through to the generic message instead of the D-F7 one.
      normalized.includes('timed out') ||
      normalized.includes('failed to fetch')
    ) {
      return 'Search is unavailable right now — check your connection and try again shortly.';
    }
    if (normalized.includes('token details could not be loaded')) {
      // Deep Audit 5 (D-N5): the detail-fetch failure reason is
      // already a user-facing sentence with the by-contract
      // alternative (built in token-search.ts) — show it as-is
      // instead of the generic "Search failed" fallback, which hid
      // the alternative and misattributed a detail failure as a
      // search failure. The rate-limited and timed-out variants are
      // caught by the branches above; only this one fell through.
      return (
        reason ??
        'CoinGecko token details could not be loaded — try again, or add the token by contract address.'
      );
    }
    return `Search failed: ${humanReasonMessage(reason, 'general')}`;
  }

  // Deep Audit 4 (F3, D-F18 gap (b)): the D-N1 45 s race as a shared
  // helper for the submit resolutions below. resolveQuery /
  // resolveContract bound each fetch at 10 s, but response.json() is
  // unbounded and stacked detail fetches stretch past 40 s — a submit
  // that hangs leaves the form locked on "Checking…" with no error
  // and no retry. Racing the resolution against
  // ADD_TOKEN_SEARCH_TIMEOUT_MS resolves a timeout as an 'error' with
  // reason 'timeout', which searchFailureMessage maps to the D-F7
  // message, and the existing finally unlocks the form. onSearch
  // keeps its own ref-managed race: a search is re-runnable and its
  // timer must be retired on a new search, a query edit or a dialog
  // close — a submit is a single gesture, so it needs no generation
  // cancellation. The timer is cleared when the race settles, so a
  // fast resolution leaves no dangling timeout behind.
  const withSearchTimeout = (
    promise: Promise<QueryResolution>,
  ): Promise<QueryResolution> => {
    let timer: ReturnType<typeof setTimeout>;
    const timeout = new Promise<QueryResolution>((resolve) => {
      timer = setTimeout(
        () => resolve({ kind: 'error', reason: 'timeout' }),
        ADD_TOKEN_SEARCH_TIMEOUT_MS,
      );
    });
    return Promise.race([promise, timeout]).finally(() =>
      clearTimeout(timer),
    );
  };

  const onSearch = async () => {
    // Deep-testing fixes (B-06): the Search button re-ran the stale
    // name/ticker query even when the contract field held an address
    // — a dead contract left the old results on screen with no
    // feedback. A 0x 40-hex contract in the field makes Search resolve
    // that contract instead (same timeout machinery); the name/ticker
    // path is unchanged when the field is empty or not an address.
    const contractValue = contract.trim();
    const isContractSearch = CONTRACT_ADDRESS_RE.test(contractValue);
    const query = isContractSearch ? contractValue : searchQuery.trim();
    if (query === '') {
      setSearchError('Type a ticker or name to search for.');
      setSearchCandidates(null);
      setSearchNoMatch(null);
      return;
    }
    // Deep Audit 3 (D-N1): retire any in-flight search and its
    // timeout before starting — a stale settle must never overwrite
    // the new search's state.
    cancelPendingSearch();
    const seq = searchSeqRef.current;
    setSearching(true);
    setSearchError(null);
    setSearchNoMatch(null);
    setSearchCandidates(null);
    setPickedCandidate(null);
    setPreview(null);
    // Deep Audit 3 (D-N1): time-box the whole search. The feed can
    // stall past every inner timeout (Lane D: 11 searches spun past
    // 120 s with no error), so the dialog races the resolution
    // against its own timer. A timeout resolves as an 'error' with
    // reason 'timeout', which searchFailureMessage maps to the D-F7
    // "Search is unavailable right now…" message below.
    const timeoutResult: QueryResolution = { kind: 'error', reason: 'timeout' };
    const timeout = new Promise<QueryResolution>((resolve) => {
      searchTimeoutRef.current = setTimeout(() => {
        searchTimeoutRef.current = null;
        resolve(timeoutResult);
      }, ADD_TOKEN_SEARCH_TIMEOUT_MS);
    });
    try {
      const resolved = await Promise.race([
        isContractSearch ? resolveContract(contractValue) : resolveQuery(query),
        timeout,
      ]);
      // A newer search, a query edit, or a dialog close retired
      // this one — the new owner of the UI applies its own state,
      // so this settle touches nothing.
      if (seq !== searchSeqRef.current) return;
      if (resolved.kind === 'found') {
        setSearchCandidates(resolved.candidates);
      } else if (resolved.kind === 'not-found') {
        // Lane 4: a genuine no-match — the query is kept so the
        // empty state below can name it. A rate-limit lands in
        // searchError instead (see the else branch), never here.
        setSearchNoMatch(query);
      } else {
        setSearchError(
          searchFailureMessage(resolved.reason),
        );
      }
    } finally {
      if (seq === searchSeqRef.current) {
        if (searchTimeoutRef.current !== null) {
          clearTimeout(searchTimeoutRef.current);
          searchTimeoutRef.current = null;
        }
        setSearching(false);
      }
    }
  };

  const onPickCandidate = (candidate: TokenSearchCandidate) => {
    // U1 (§5.3): a token on a turned-off chain is not filled in for
    // a silent add — its rows would stay hidden. Say which chain is
    // off and where to turn it on instead. A token that is already
    // added still fills the form, so the contract can be checked
    // (the add then answers "Already added").
    if (
      !enabledChains.includes(candidate.chain) &&
      !isAlreadyAdded(candidate.chain, candidate.contract)
    ) {
      setStatus(
        chainOffGuidance(
          candidate.chain,
          `${candidate.name} (${candidate.symbol})`,
        ),
      );
      return;
    }
    setContract(candidate.contract);
    setSearchCandidates(null);
    setSearchError(null);
    setSearchNoMatch(null);
    // A new contract means a new preview: the old one names a
    // different token and must never survive the pick.
    setPreview(null);
    setPickedCandidate(candidate);
    setStatus(
      `${candidate.name} (${candidate.symbol}) on ${chainConfig(candidate.chain).displayName}. Check the contract below, then Add.`,
    );
    setError(null);
  };

  /**
   * Lane 4: verify a contract on-chain and build the pre-add preview
   * for it — the record that WOULD be added, its real on-chain
   * balance, and its live price. Nothing is persisted here: the
   * preview is shown first, and only the confirm step (confirmAdd)
   * adds it. Returns null (with the specific error set) when the
   * token cannot be added at all.
   * `picked` is the search candidate the contract came from, if any:
   * its CoinGecko id is kept when the second lookup is rate-limited
   * (null), so a search-found token does not lose its verified mark —
   * but only when it names this exact chain + contract.
   */
  const buildPreview = async (
    chainId: ChainId,
    contractRaw: string,
    picked: TokenSearchCandidate | null,
  ): Promise<TokenPreview | null> => {
    // 1. Format + checksum (no network on bad input).
    const format = validateContractFor(chainId, contractRaw);
    if (!format.ok) {
      setError(format.error);
      inputRef.current?.focus();
      return null;
    }
    const normalized = format.normalized;
    // Deep Audit 2 (D-F9): the zero/burn address is not a token on
    // any chain — reject it here instead of offering it as addable
    // "Ether (ETH)" candidates. (buildPreview guards the same
    // value again, so a picked candidate can never preview it.)
    if (
      isZeroOrBurnAddress('eth', normalized) ||
      isZeroOrBurnAddress('trx', normalized) ||
      isZeroOrBurnAddress('ton', normalized)
    ) {
      setError('That is the zero address, not a token contract.');
      setSearchCandidates(null);
      setPickedCandidate(null);
      setPreview(null);
      inputRef.current?.focus();
      return null;
    }
    // 2. Duplicate — checked against the defaults AND the user-added
    // list, the same rule the persistence boundary enforces, and
    // before any network call. A default token (USDC) is "Already
    // added" here too, not after a wasted verification round.
    if (
      isDuplicateToken(
        [...DEFAULT_TOKENS, ...(wallet.customTokens ?? [])],
        chainId,
        normalized,
      )
    ) {
      setError('Already added');
      inputRef.current?.focus();
      return null;
    }
    // 3. An owner address is needed to read the balance.
    const ownerAddress = ownerAddressFor(wallet, chainId);
    if (ownerAddress === undefined) {
      setError('No address is available for this chain yet.');
      inputRef.current?.focus();
      return null;
    }
    // 4. On-chain verification: contract, metadata, balance sanity.
    // token-balances is imported lazily here (see the import note at
    // the top of this file) — verification only runs on submit.
    setChecking(true);
    try {
      const {
        verifyEvmToken,
        verifyTronToken,
        verifySplToken,
        verifyJettonToken,
        resolveTokenCoingeckoId,
      } = await import('../wallet/adapters/token-balances');
      const verification =
        chainId === 'trx'
          ? await verifyTronToken({ contract: normalized, ownerAddress })
          : chainId === 'sol'
            ? await verifySplToken({ contract: normalized, ownerAddress })
            : chainId === 'ton'
              ? await verifyJettonToken({
                  contract: normalized,
                  ownerAddress,
                })
              : await verifyEvmToken({
                  chain: chainId,
                  contract: normalized,
                  ownerAddress,
                });
      if (!verification.ok) {
        setError(verification.error);
        inputRef.current?.focus();
        return null;
      }
      // 5. Trusted-list verification (token-verify Lane A): the
      // CoinGecko contract lookup first (it also yields the price id
      // and the token image), then the swap lists — Jupiter Strict,
      // 1inch, Uniswap Default, PancakeSwap, Bitget — only when CoinGecko
      // did not verify, so the common path stays one request. A
      // banned mint (Jupiter's banned list, Solana) is refused
      // outright, never added. A token no list holds is still added
      // — it is just Unverified, and its price shows "Price
      // unavailable" unless the DexScreener / TonAPI fallback has
      // it (see token-prices / dex-prices).
      const platform = COINGECKO_PLATFORM_FOR_CHAIN[chainId];
      const coingecko =
        platform === undefined
          ? null
          : await resolveTokenCoingeckoId({ platform, contract: normalized });
      // 1A-F17: a list that could not be fetched still refuses the
      // add (fail closed), but the message says the list could not
      // be checked rather than that the token is banned.
      const banned = await checkBannedToken({
        chain: chainId,
        contract: normalized,
      });
      if (banned === 'banned') {
        setError(
          "This token is on Jupiter's banned-token list — it can't be added.",
        );
        inputRef.current?.focus();
        return null;
      }
      if (banned === 'unknown') {
        setError(
          "Jupiter's banned-token list could not be checked — the token can't be added until the list loads. Check your connection and try again.",
        );
        inputRef.current?.focus();
        return null;
      }
      // Deep Audit 2 (D-F18): no race against a timeout here any more.
      // The list verification used to run under a 10 s Promise.race,
      // and its legs ran sequentially with a 10 s fetch each — so on a
      // cold cache the race cut the resolution off before the later
      // legs were reached, and the same token previewed Unverified on
      // the first run and Verified once the lists were cached. The
      // verdict depended on latency, not on the lists' answers. The
      // legs now run concurrently with a fixed priority merge (see
      // resolveTokenListVerification), so the resolution settles in
      // ~one leg's time and each fetch still self-bounds at 10 s; the
      // race's cut — timeout reads as "no list holds it" — is gone,
      // and a slow-but-answering list is waited for. Swap's risk
      // check already awaits the same resolver with no bound.
      const lists =
        coingecko !== null
          ? null
          : await resolveTokenListVerification({
              chain: chainId,
              contract: normalized,
            });
      // Lane 1: a token found by ticker search is CoinGecko-confirmed
      // — keep its listing id when this lookup is rate-limited (null),
      // so the add does not lose its verified mark.
      const pickedId =
        picked !== null &&
        picked.chain === chainId &&
        picked.contract.toLowerCase() === normalized.toLowerCase() &&
        picked.coingeckoId !== ''
          ? picked.coingeckoId
          : null;
      const coingeckoId = coingecko?.id ?? pickedId;
      const verifiedSource: VerifiedSource | null =
        coingecko !== null || pickedId !== null
          ? 'coingecko'
          : (lists?.source ?? null);
      const icon = await resolveTokenIcon({
        chain: chainId,
        contract: normalized,
        coingeckoImage:
          coingecko?.image ?? picked?.iconUrl ?? null,
        listLogoUri: lists?.logoUri ?? null,
      });
      const record: TokenRecord = {
        chain: chainId,
        contract: normalized,
        name: verification.metadata.name,
        symbol: verification.metadata.symbol,
        decimals: verification.metadata.decimals,
        coingeckoId,
        addedAtMs: Date.now(),
        verifiedSource,
        iconUrl: icon.iconUrl,
        iconSource: icon.iconSource,
      };
      // Lane 4: the live price for the preview — the same feed the
      // asset row reads (CoinGecko for a listed token, DexScreener /
      // TonAPI otherwise). token-prices is already in the eager bundle
      // (asset-rows, dashboard), so this is a plain static import —
      // unlike token-balances above, nothing here pulls viem's
      // machinery into a new chunk. A price that cannot be fetched
      // never blocks the preview — it renders as "Price unavailable",
      // never a guessed price. The fiat value uses the row's own
      // helper, so the preview's figures can never disagree with the
      // row that follows.
      let price: PriceEntry | undefined;
      let fiatText: string;
      let balanceWorth: string | null;
      try {
        const entries = await fetchTokenPrices(
          globalThis.fetch,
          tokenPriceRequests([record]),
          Date.now(),
          [record],
        );
        price = entries[tokenKey(record.chain, record.contract)];
        const balanceState: BalanceState = {
          status: verification.balanceBaseUnits === '0' ? 'zero' : 'available',
          value: verification.balanceBaseUnits,
        };
        const fiat = fiatValueForTokenBalance(
          balanceState,
          record.decimals,
          price,
          Date.now(),
        );
        if (fiat.kind === 'fiat') {
          fiatText = fiat.text;
          balanceWorth = fiat.text;
        } else if (fiat.kind === 'zero') {
          fiatText = '$0.00';
          balanceWorth = '$0.00';
        } else if (fiat.kind === 'expired') {
          fiatText = 'Price expired';
          balanceWorth = null;
        } else {
          fiatText = 'Price unavailable';
          balanceWorth = null;
        }
      } catch {
        price = undefined;
        fiatText =
          verification.balanceBaseUnits === '0' ? '$0.00' : 'Price unavailable';
        balanceWorth =
          verification.balanceBaseUnits === '0' ? '$0.00' : null;
      }
      return {
        record,
        balanceBaseUnits: verification.balanceBaseUnits,
        ...previewDisplay(record, verification.balanceBaseUnits, price, fiatText, balanceWorth),
      };
    } finally {
      setChecking(false);
    }
  };

  /**
   * Lane 4: the preview's display strings, from the record, the real
   * on-chain balance, the price entry and the fiat text computed at
   * build time — the same figures the asset row will show, computed
   * with the row's own formatters.
   */
  const previewDisplay = (
    record: TokenRecord,
    balanceBaseUnits: string,
    price: PriceEntry | undefined,
    fiatText: string,
    balanceWorth: string | null,
  ): Omit<TokenPreview, 'record' | 'balanceBaseUnits'> => {
    const amountText = formatListAmountWithSymbol(
      balanceBaseUnits,
      record.decimals,
      record.symbol,
    );
    let priceText: string | null = null;
    let changeText: string | null = null;
    if (price !== undefined && (price.status === 'fresh' || price.status === 'expired')) {
      try {
        priceText = formatUnitPriceUsd(price.quote.usdPrice);
      } catch {
        priceText = null;
      }
      const pct = price.quote.change24hPct;
      if (typeof pct === 'number' && Number.isFinite(pct)) {
        const stale =
          price.status === 'expired' || price.quote.change24hStale === true;
        changeText = `24h ${formatChangePct(pct)}${stale ? ' · stale' : ''}`;
      }
    }
    return { amountText, balanceWorth, fiatText, priceText, changeText };
  };

  /**
   * Lane 4: the confirm step — persists the previewed record. Only
   * ever called with the preview the user is looking at, for the
   * chain + contract the form still names.
   */
  const confirmAdd = (shown: TokenPreview): void => {
    const added = wallet.addCustomToken(shown.record);
    if (!added.ok) {
      setError(added.error);
      inputRef.current?.focus();
      setPreview(null);
      return;
    }
    setPreview(null);
    setPickedCandidate(null);
    // Lane 1: the add result says whether the token is verified —
    // and, when it is, which list verified it. S4-03: the badge is
    // the plain word "Verified" (as on every surface); the source
    // follows it as adjacent text.
    const source = verificationSourceOf(shown.record);
    setStatus(
      isVerifiedToken(shown.record) && source !== null ? (
        <>
          Token added —{' '}
          <Badge
            size="sm"
            variant="success"
            icon={<BawaIcon name="check" aria-hidden="true" />}
          >
            Verified
          </Badge>
          {` by ${verifiedSourceLabel(source)}`}
        </>
      ) : (
        'Token added — Unverified'
      ),
    );
  };

  const onSubmit = async (event: FormEvent) => {
    event.preventDefault();
    setError(null);
    setStatus(null);
    // TEMPORARY devnet mode (UI/UX fixes, item 2): token verification
    // reads mainnet contracts on mainnet RPCs. Adding a token in
    // devnet mode would verify — and persist — a mainnet token while
    // the wallet is on test networks, so the submit is off here; the
    // button is disabled too, this is the programmatic backstop.
    if (wallet.devnetEnabled) {
      setError('Adding tokens is off in devnet test mode.');
      return;
    }
    const raw = contract.trim();
    // Lane 4: the confirm step — a preview for exactly this contract
    // is showing, so this press adds the token the user has just
    // seen. Anything else (an edited contract) discards the preview
    // on change, so this branch can only fire for the previewed
    // token. Contract equality suffices: the preview's own record
    // carries its chain, and the form no longer has a chain to drift.
    if (
      preview !== null &&
      preview.record.contract.toLowerCase() === raw.toLowerCase()
    ) {
      confirmAdd(preview);
      return;
    }
    if (raw === '') {
      setError('Type a token name, ticker, or contract address.');
      // Deep Audit 2 (D-F10): the candidates from the previous search
      // used to stay visible under the empty-input error, describing
      // a query that no longer exists.
      setSearchCandidates(null);
      setPickedCandidate(null);
      setPreview(null);
      inputRef.current?.focus();
      return;
    }
    // U1 (§5.3): the chain is detected from the input — never asked.
    // The shape says which family an address is; a name or ticker
    // resolves through the registry + CoinGecko.
    const kind: TokenAddressKind = detectTokenAddressKind(raw);
    if (kind === 'native-coin') {
      setError(
        'Bitcoin, Litecoin and Dogecoin are native coins — they have no tokens to add.',
      );
      inputRef.current?.focus();
      return;
    }
    if (kind === 'malformed-address') {
      setError(
        'That does not look like a token name, ticker, or contract address — check it and try again.',
      );
      inputRef.current?.focus();
      return;
    }
    if (kind === 'name-or-ticker') {
      // Lane 1: the field also accepts a ticker/symbol ("sushi") —
      // one match is filled in and previewed, several are shown for
      // the user to pick, none says so honestly (Lane 4: a name that
      // resolves nowhere is not a mistyped address).
      setChecking(true);
      try {
        const resolved = await withSearchTimeout(resolveQuery(raw));
        if (resolved.kind === 'error') {
          setError(
            searchFailureMessage(resolved.reason),
          );
          inputRef.current?.focus();
          return;
        }
        if (resolved.kind === 'not-found' || resolved.candidates.length === 0) {
          setError(
            `No token found for "${raw}" — check the spelling, or paste a contract address. If the token is on a chain that is turned off, turn it on in Networks and try again.`,
          );
          inputRef.current?.focus();
          return;
        }
        if (resolved.candidates.length === 1) {
          const [only] = resolved.candidates;
          if (only === undefined) {
            setError(
              `No token found for "${raw}" — check the spelling, or paste a contract address.`,
            );
            inputRef.current?.focus();
            return;
          }
          setPickedCandidate(only);
          setContract(only.contract);
          // U1 (§5.3): a match on a turned-off chain is guidance,
          // not a preview — the token would be added and never seen.
          // A token that is already added still previews, so the
          // add answers "Already added" instead.
          if (
            !isAlreadyAdded(only.chain, only.contract) &&
            !enabledChains.includes(only.chain)
          ) {
            setStatus(
              chainOffGuidance(only.chain, `${only.name} (${only.symbol})`),
            );
            return;
          }
          const shown = await buildPreview(only.chain, only.contract, only);
          if (shown !== null) setPreview(shown);
          return;
        }
        setSearchCandidates(resolved.candidates);
        setPickedCandidate(null);
        setStatus(
          `"${raw}" matches ${resolved.candidates.length} tokens — pick one, then Add.`,
        );
        inputRef.current?.focus();
        return;
      } finally {
        setChecking(false);
      }
    }
    // Address kinds from here: 'evm' | 'trx' | 'sol' | 'ton'. An
    // address-shaped input keeps the strict format error for its
    // own family.
    const format = validateContractForKind(kind, raw);
    if (!format.ok) {
      setError(format.error);
      inputRef.current?.focus();
      return;
    }
    const normalized = format.normalized;
    // Deep Audit 2 (D-F9): the zero/burn address is not a token on
    // any chain — reject it at the contract step, before any
    // detection round-trip offers it as addable "Ether (ETH)".
    if (
      isZeroOrBurnAddress('eth', normalized) ||
      isZeroOrBurnAddress('trx', normalized) ||
      isZeroOrBurnAddress('ton', normalized)
    ) {
      setError('That is the zero address, not a token contract.');
      setSearchCandidates(null);
      setPickedCandidate(null);
      setPreview(null);
      inputRef.current?.focus();
      return;
    }
    // The picked candidate still applies when the user pressed Use
    // and then Add without editing the contract. Lane 4: this press
    // only builds the preview — the token is added by the confirm
    // press that follows it.
    const picked =
      pickedCandidate !== null &&
      pickedCandidate.contract.toLowerCase() === normalized.toLowerCase()
        ? pickedCandidate
        : null;
    if (kind === 'evm') {
      // EVM has 65 chains: the contract has to say which one(s).
      // A picked candidate already names its chain — no detection
      // round-trip for it.
      if (picked !== null) {
        if (
          !isAlreadyAdded(picked.chain, normalized) &&
          !enabledChains.includes(picked.chain)
        ) {
          setStatus(
            chainOffGuidance(
              picked.chain,
              `${picked.name} (${picked.symbol})`,
            ),
          );
          return;
        }
        const shown = await buildPreview(picked.chain, normalized, picked);
        if (shown !== null) setPreview(shown);
        return;
      }
      setChecking(true);
      try {
        let resolved = await withSearchTimeout(resolveContract(normalized));
        if (resolved.kind === 'not-found') {
          // No pair anywhere: probe the enabled EVM chains on-chain
          // before refusing (see probeContractOnEnabledChains).
          resolved = await withSearchTimeout(
            probeContractOnEnabledChains(normalized),
          );
        }
        if (resolved.kind === 'error') {
          setError(
            searchFailureMessage(resolved.reason),
          );
          inputRef.current?.focus();
          return;
        }
        if (resolved.kind === 'not-found' || resolved.candidates.length === 0) {
          setError(
            `No token found for "${raw}" — no token at this contract on any supported chain. Check the address, or search by name or ticker. If the token is on a chain that is turned off, turn it on in Networks and try again.`,
          );
          inputRef.current?.focus();
          return;
        }
        if (resolved.candidates.length === 1) {
          const [only] = resolved.candidates;
          if (only === undefined) {
            setError(
              `No token found for "${raw}" — no token at this contract on any supported chain.`,
            );
            inputRef.current?.focus();
            return;
          }
          if (
            !isAlreadyAdded(only.chain, normalized) &&
            !enabledChains.includes(only.chain)
          ) {
            setPickedCandidate(only);
            setStatus(
              chainOffGuidance(only.chain, `${only.name} (${only.symbol})`),
            );
            return;
          }
          setPickedCandidate(only);
          const shown = await buildPreview(only.chain, normalized, only);
          if (shown !== null) setPreview(shown);
          return;
        }
        setSearchCandidates(resolved.candidates);
        setPickedCandidate(null);
        setStatus(
          `"${raw}" is on ${resolved.candidates.length} chains — pick one, then Add.`,
        );
        inputRef.current?.focus();
        return;
      } finally {
        setChecking(false);
      }
    }
    // TRON / Solana / TON: the chain is the address shape itself.
    const chainId: ChainId = kind;
    if (
      !isAlreadyAdded(chainId, normalized) &&
      !enabledChains.includes(chainId)
    ) {
      // The token's name is unknown until verification reads it, so
      // the guidance names the chain, not the token.
      setStatus(
        `This token is on ${chainConfig(chainId).displayName}, which is turned off. Turn on ${chainConfig(chainId).displayName} in Networks, then add the token.`,
      );
      return;
    }
    const chainPicked =
      picked !== null && picked.chain === chainId ? picked : null;
    const shown = await buildPreview(chainId, normalized, chainPicked);
    if (shown !== null) setPreview(shown);
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Add token</DialogTitle>
          <DialogDescription>
            Add a token by name, ticker or contract address — the wallet
            finds its chain — or add a chain.
          </DialogDescription>
        </DialogHeader>

        <div className="flex gap-2" role="group" aria-label="Add mode">
          <Button
            type="button"
            variant={mode === 'token' ? 'primary' : 'secondary'}
            onClick={() => switchMode('token')}
          >
            Add token
          </Button>
          <Button
            type="button"
            variant={mode === 'chain' ? 'primary' : 'secondary'}
            onClick={() => switchMode('chain')}
          >
            Add chain
          </Button>
        </div>

        {mode === 'chain' ? (
          <div className="flex flex-col gap-2">
            <Label htmlFor="add-chain-search">Find a chain</Label>
            <Input
              id="add-chain-search"
              value={chainQuery}
              onChange={(event) => setChainQuery(event.target.value)}
              placeholder="e.g. Arbitrum"
              autoComplete="off"
              autoCorrect="off"
              autoCapitalize="off"
              spellCheck={false}
              inputMode="text"
            />
          <ul className="flex max-h-[50vh] flex-col gap-2 overflow-y-auto">
            {addChainGroups.map((group) => (
              <Fragment key={group.heading}>
                <li
                  aria-hidden="true"
                  className="px-3 pb-1 pt-3 text-xs font-bold text-ink/70"
                >
                  {group.heading}
                </li>
                {group.chains.map((chainId) => {
                  const config = chainConfig(chainId);
                  return (
                    <li
                      key={chainId}
                      className="flex items-center justify-between gap-3 rounded-flat-lg border border-ink bg-paper px-3 py-2"
                    >
                      <ChainLogo chain={chainId} size={40} />
                      <span className="min-w-0 flex-1">
                        <span className="block truncate text-base font-medium text-ink">
                          {config.displayName}
                        </span>
                        <span className="block text-xs text-ink/70">{config.symbol}</span>
                      </span>
                      {/* C-17: the groups are built from
                          filteredAddChains, which already excludes
                          enabled chains — there is no Enabled branch
                          to render here, every row gets an Add button. */}
                      <Button
                        type="button"
                        size="sm"
                        variant="secondary"
                        onClick={() => onAddChain(chainId)}
                      >
                        Add
                      </Button>
                    </li>
                  );
                })}
              </Fragment>
            ))}
            {filteredAddChains.length === 0 && (
              <li className="px-3 py-2 text-base text-ink">
                {chainQuery.trim() === ''
                  ? 'All chains are already enabled.'
                  : `No chains match “${chainQuery.trim()}”.`}
              </li>
            )}
          </ul>
          </div>
        ) : (
          <form onSubmit={onSubmit} className="flex flex-col gap-4">
            {wallet.devnetEnabled && (
              <p className="text-base font-medium text-ink">
                Adding tokens is off in devnet.
              </p>
            )}
            <div className="flex flex-col gap-2">
              <Label htmlFor="add-token-search">Find by name or ticker</Label>
              {/* Lane 5: the Search button used to sit beside the input
                  at every width, squeezing the input until its
                  placeholder clipped at 390 px. Stacked on phones,
                  side by side from sm up. */}
              <div className="flex flex-col gap-2 sm:flex-row">
                <Input
                  id="add-token-search"
                  value={searchQuery}
                  onChange={(event) => {
                    setSearchQuery(event.target.value);
                    // A new query retires the old query's empty state.
                    setSearchNoMatch(null);
                    // Deep Audit 3 (D-N1): editing the query retires
                    // the in-flight search — it was for the old
                    // query, and its timeout must never fire an
                    // error for a query the user has already left
                    // behind. The spinner stops with it; Search
                    // re-runs the search for the new query.
                    if (searching) {
                      cancelPendingSearch();
                      setSearching(false);
                    }
                  }}
                  onKeyDown={(event) => {
                    // Deep Audit 5 (E-N8): Enter in the search box
                    // used to submit the add-token form — which
                    // errors "Type a token name, ticker, or contract
                    // address." even when a name was typed — instead
                    // of searching. Enter now runs the search, like
                    // the Search button. (Typing alone never searched:
                    // the search runs on the button or Enter only.)
                    if (event.key === 'Enter') {
                      event.preventDefault();
                      void onSearch();
                    }
                  }}
                  placeholder="e.g. USDC"
                  autoComplete="off"
                  autoCorrect="off"
                  autoCapitalize="off"
                  spellCheck={false}
                  inputMode="text"
                />
                <Button type="button" variant="secondary" onClick={onSearch} disabled={searching}>
                  {searching ? 'Searching…' : 'Search'}
                </Button>
              </div>
              <p className="text-xs text-ink/70">
                Search finds chain + contract. Not found? Add by contract below.
              </p>
              {searchError !== null && (
                <div className="flex flex-col items-start gap-2">
                  <p role="alert" className="text-base font-medium text-destructive">
                    {searchError}
                  </p>
                  {/* Deep Audit 3 (D-N1): a failed search offers a
                      retry — it re-runs onSearch for the current
                      query. No retry for the empty-query prompt:
                      there is nothing to retry. */}
                  {searchQuery.trim() !== '' && (
                    <Button type="button" variant="secondary" onClick={onSearch} disabled={searching}>
                      Retry search
                    </Button>
                  )}
                </div>
              )}
              {/* Lane 4: the no-match empty state — what was searched,
                  why nothing matched, what to try next. It is a
                  status, not an error: the search worked, it just
                  found nothing. A rate-limit is searchError above,
                  never this block. */}
              {searchNoMatch !== null && (
                <div
                  role="status"
                  className="flex flex-col gap-1 rounded-flat-lg border border-ink bg-paper px-3 py-2"
                >
                  <p className="text-base font-medium text-ink">
                    {CONTRACT_ADDRESS_RE.test(searchNoMatch)
                      ? 'No token found at this contract address.'
                      : `No token found for “${searchNoMatch}”.`}
                  </p>
                  {CONTRACT_ADDRESS_RE.test(searchNoMatch) ? (
                    <>
                      <p className="text-sm text-ink/70">
                        We checked the local registry and DexScreener — no
                        token trades at this address on any supported chain.
                      </p>
                      <p className="text-sm text-ink/70">
                        Check the address is right and that it is a token
                        contract on a supported chain.
                      </p>
                    </>
                  ) : (
                    <>
                      <p className="text-sm text-ink/70">
                        We searched your added tokens and CoinGecko — no token
                        with that name or ticker on any supported chain.
                      </p>
                      <p className="text-sm text-ink/70">
                        Try checking the spelling, searching by ticker, or
                        adding the token by contract address below.
                      </p>
                      <p className="text-sm text-ink/70">
                        If the token lives on a chain that is turned off,
                        turn the chain on in Networks and try again.
                      </p>
                    </>
                  )}
                </div>
              )}
              {searchCandidates !== null && searchCandidates.length > 0 && (
                <ul className="flex max-h-[40vh] flex-col gap-2 overflow-y-auto">
                  {searchCandidates.map((candidate) => (
                    <li key={`${candidate.chain}:${candidate.contract}`}>
                      <button
                        type="button"
                        onClick={() => onPickCandidate(candidate)}
                        className="flex w-full items-center justify-between gap-3 rounded-flat-lg border border-ink bg-paper px-3 py-2 text-left"
                      >
                        {/* Lane A: the candidate's icon — its CoinGecko
                            image when search found one, the bundled
                            symbol logo only for a curated default, the
                            link mark otherwise (never an invented
                            icon for a token that merely shares a
                            symbol with a known one). */}
                        <TokenLogo
                          symbol={candidate.symbol}
                          size={32}
                          iconUrl={candidate.iconUrl ?? null}
                          allowSymbolLogo={isDefaultToken({
                            chain: candidate.chain,
                            contract: candidate.contract,
                            name: candidate.name,
                            symbol: candidate.symbol,
                            // U1 (§5.3): a DexScreener contract match
                            // carries no decimals (null until the
                            // on-chain preview reads them). The check
                            // only compares chain + contract, so the
                            // fallback never affects the result.
                            decimals: candidate.decimals ?? 0,
                            coingeckoId: candidate.coingeckoId,
                            addedAtMs: 0,
                          })}
                        />
                        <span className="min-w-0 flex-1">
                          {/* Deep Audit 2 (D-F4): the name used to
                              truncate to "USD…" with the symbol lost,
                              and the short contract wrapped mid-value.
                              The symbol is a shrink-0 sibling now, so
                              it never ellipsises away; the contract
                              rides in its own nowrap span. */}
                          <span className="flex items-baseline gap-1 text-base font-medium text-ink">
                            <span className="min-w-0 truncate">{candidate.name}</span>
                            <span className="shrink-0"> ({candidate.symbol})</span>
                          </span>
                          <span className="block text-xs text-ink/70">
                            {chainConfig(candidate.chain).displayName} ·{' '}
                            <span className="whitespace-nowrap">{shortContract(candidate.contract)}</span>
                          </span>
                        </span>
                        {/* Lane A (mobile overflow, 2026-11-28): the
                            verified mark used to sit INSIDE the
                            truncating name line — once the dialog
                            stopped overflowing, a long name pushed the
                            badge past the clip point and the mark
                            vanished on phones. It is a flex item of
                            the row now, so it stays visible while only
                            the name ellipsises. Lane 1: a
                            CoinGecko-confirmed match is verified, a
                            registry token without a listing is not. */}
                        {candidate.verified ? (
                          <Badge size="sm" variant="success" className="shrink-0 whitespace-nowrap" icon={<BawaIcon name="check" aria-hidden="true" />}>Verified</Badge>
                        ) : (
                          // Deep Audit 2 (D-F14): the list used to say
                          // "Unverified" for a token the preview then
                          // verifies (PEPE via DexScreener carries no
                          // verified flag) — verification has not run
                          // yet at list time, so say so.
                          <span className="shrink-0 text-sm font-normal">Not checked yet</span>
                        )}
                        {/* Lane 4: a candidate that is already in the
                            wallet (a default, or one added earlier)
                            says so on the row — picking it and
                            pressing Add would only answer "Already
                            added". Use still fills the form, so the
                            contract can be checked. */}
                        {isDuplicateToken(
                          [...DEFAULT_TOKENS, ...(wallet.customTokens ?? [])],
                          candidate.chain,
                          candidate.contract,
                        ) ? (
                          <span className="shrink-0 text-sm font-medium text-ink/70" aria-label="Already added">Added</span>
                        ) : null}
                        {/* Deep Audit 4 (D-N4): the whole row is already
                            the button, so "Use" adds no action — and at
                            390px it crowded the name down to "Su…".
                            Hidden below sm; the name gets the space. */}
                        <span className="hidden shrink-0 text-sm font-medium text-ink/70 sm:inline">Use</span>
                      </button>
                    </li>
                  ))}
                </ul>
              )}
            </div>

            {/* U1 (§5.3): no chain picker here any more — the wallet
                detects the chain from the input on submit (shape for
                TRON/Solana/TON, registry + DexScreener for an EVM
                contract, registry + CoinGecko for a name/ticker). */}

            <div className="flex flex-col gap-2">
              <Label htmlFor="add-token-contract">
                Token name, ticker, or contract address
              </Label>
              <Input
                id="add-token-contract"
                ref={inputRef}
                value={contract}
                onChange={(event) => {
                  setContract(event.target.value);
                  // An edited contract retires the preview: it names
                  // the old contract, and must never confirm the new one.
                  setPreview(null);
                }}
                placeholder="e.g. USDC, or 0x…"
                autoComplete="off"
                autoCorrect="off"
                autoCapitalize="off"
                spellCheck={false}
                inputMode="text"
              />
              <p className="text-xs text-ink/70">
                The wallet finds the chain itself — no need to pick one.
              </p>
            </div>

            {/* Lane 4: the pre-add preview — everything about the
                token, in the shape of the asset row that adding it
                will produce, shown BEFORE the user confirms. The
                balance is the real on-chain balance for this wallet
                (0 until it holds the token); the price is live when a
                feed has one, "Price unavailable" when none does. An
                unverified token says so plainly, with the copycat
                warning — a token that merely shares a name and symbol
                with a listed one never gets the real logo or a tick. */}
            {preview !== null && (
              <div
                role="region"
                aria-label="Token preview"
                className="flex flex-col gap-2 rounded-flat-lg border border-ink bg-paper px-3 py-2"
              >
                <p className="text-base font-medium text-ink">
                  Check before you add — this is how it will look in your Assets list.
                </p>
                <div className="flex items-center justify-between gap-3">
                  <TokenLogo
                    symbol={preview.record.symbol}
                    size={40}
                    iconUrl={preview.record.iconUrl ?? null}
                    allowSymbolLogo={isDefaultToken(preview.record)}
                  />
                  <span className="min-w-0 flex-1">
                    {/* U1 (§5.2): token first, the chain beside it as
                        a chip — not buried in a middle line, and the
                        symbol and contract are not repeated here. */}
                    <span className="flex flex-wrap items-center gap-2">
                      <span className="min-w-0 truncate text-base font-medium text-ink">
                        {preview.record.name} ({preview.record.symbol})
                      </span>
                      <Badge
                        size="sm"
                        variant="secondary"
                        className="shrink-0"
                      >
                        {chainConfig(preview.record.chain).displayName}
                      </Badge>
                    </span>
                    {previewVerified && previewSource !== null ? (
                      <span className="mt-1 flex flex-wrap items-center gap-1.5">
                        <Badge
                          size="sm"
                          variant="success"
                          icon={<BawaIcon name="check" aria-hidden="true" />}
                        >
                          Verified
                        </Badge>
                        <span className="text-xs text-ink/70">
                          {` by ${verifiedSourceLabel(previewSource)}`}
                        </span>
                      </span>
                    ) : (
                      <span className="mt-1 block text-sm font-normal">
                        Unverified
                      </span>
                    )}
                  </span>
                  <span className="shrink-0 text-right">
                    <span className="block text-base font-bold text-ink">
                      {preview.amountText}
                    </span>
                    <span className="block text-xs text-ink/70">{preview.fiatText}</span>
                    <span className="block text-base font-bold text-ink">
                      {preview.priceText ?? 'Price unavailable'}
                    </span>
                    {preview.changeText !== null && (
                      <span className="block text-xs text-ink/70">{preview.changeText}</span>
                    )}
                  </span>
                </div>
                {/* U1 (§5.2): the contract below the token — short
                    until tapped, copyable in full, never a broken
                    wrap. The full value stays in the DOM (screen
                    readers) while the visible line is one truncated
                    row; tapping shows the full address, Copy copies
                    it. */}
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() =>
                      setContractExpanded((current) => !current)
                    }
                    aria-expanded={contractExpanded}
                    className={
                      contractExpanded
                        ? 'min-w-0 flex-1 break-all text-left font-mono text-xs text-ink/70'
                        : 'min-w-0 flex-1 truncate text-left font-mono text-xs text-ink/70'
                    }
                  >
                    {contractExpanded
                      ? preview.record.contract
                      : shortContract(preview.record.contract)}
                    <span className="sr-only">
                      {contractExpanded
                        ? ' — show short address'
                        : ' — show full address'}
                    </span>
                  </button>
                  {!contractExpanded ? (
                    <span className="sr-only">
                      {preview.record.contract}
                    </span>
                  ) : null}
                  <CopyButton
                    value={preview.record.contract}
                    label="Copy contract address"
                    copyLabel="Copy"
                    className="shrink-0"
                  />
                </div>
                <p className="text-sm text-ink/70">
                  Your balance: {preview.amountText}
                  {preview.balanceWorth !== null ? ` (${preview.balanceWorth})` : ''}.
                  {preview.balanceBaseUnits === '0'
                    ? ' The row will show 0 until this wallet holds the token.'
                    : ''}
                </p>
                {!previewVerified ? (
                  <p role="note" className="text-sm font-medium text-ink">
                    Not verified by any trusted list — this contract was
                    not found on CoinGecko or the token lists. Check the
                    address carefully before adding: a copycat can share
                    the name and symbol.
                  </p>
                ) : null}
                <div>
                  <Button
                    type="button"
                    variant="secondary"
                    size="sm"
                    onClick={() => {
                      setPreview(null);
                      setPickedCandidate(null);
                      document
                        .querySelector<HTMLInputElement>('#add-token-search')
                        ?.focus();
                    }}
                  >
                    Choose a different token
                  </Button>
                </div>
              </div>
            )}

            {error !== null && (
              <p role="alert" className="text-base font-medium text-destructive">
                {error}
              </p>
            )}

            <Button type="submit" size="md" disabled={checking || wallet.devnetEnabled}>
              {checking
                ? 'Checking…'
                : preview !== null
                  ? `Add ${preview.record.symbol}`
                  : 'Add'}
            </Button>
          </form>
        )}

        {status !== null && (
          <p role="status" className="text-base font-medium text-ink">
            {status}
          </p>
        )}
      </DialogContent>
    </Dialog>
  );
}
