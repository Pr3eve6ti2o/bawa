// wallet-context.tsx — the web wallet's React state (WalletProvider).
//
// The single context behind every screen: vault open/lock state,
// derived and watch-only addresses, live balances and history per
// chain (history pages of HISTORY_PAGE_SIZE = 25, up to
// HISTORY_MAX_LIMIT), price alerts, address book and account names
// (LABEL_MAX_LENGTH = 40). Screens read it via useWallet; it owns
// the refresh, retry and failure state the dashboard renders — it
// never holds a key (keys live in memory only while the vault is open).

import {
  createContext, useCallback, useContext, useEffect, useMemo, useRef, useState,
  type ReactNode,
} from 'react';
import { isRecord } from '../wallet/guards';
import type { ChainId, DerivedAddress, UiState, WatchOnlyWallet } from '@bawa/contracts';
import { availableFor, canRotateReceiveAddress, CHAINS, SUPPORTED_CHAINS } from '../wallet/chains';
import { EVM_TX_CHAINS, isEvmTxChain, watchOnlyFamilyChains } from '../engine/watch-only-families';
import { reconcilePendingBroadcastsNow } from './pending-broadcast-reconcile';
import type { AdapterBalance, AdapterResult, AdapterTx, ChainAdapter } from '../wallet/adapters/types';
import { messageOf } from '../wallet/adapters/types';
import {
  ANKR_KEY_REJECTED_REASON,
  ANKR_NOT_CONFIGURED_REASON,
} from '../wallet/adapters/ankr';
import {
  NODEREAL_KEY_REJECTED_REASON,
  NODEREAL_NOT_CONFIGURED_REASON,
} from '../wallet/adapters/nodereal';
import {
  CUSTOM_TOKENS_KEY,
  DEFAULT_ENABLED_CHAINS,
  ENABLED_CHAINS_KEY,
  DEFAULT_TOKENS,
  addCustomTokenToList,
  removeCustomTokenFromList,
  isDuplicateToken,
  readCustomTokens,
  readEnabledChains,
  tokenKeyOf,
  writeCustomTokens,
  writeEnabledChains,
  type TokenRecord,
} from '../wallet/tokens';
import { filterAllowedChains, templateDefaultChains } from '../wallet/template';
import * as vault from '../wallet/vault';
import {
  AUTO_LOCK_ENABLED_KEY,
  AUTO_LOCK_MINUTES_KEY,
  AUTO_LOCK_OPTIONS,
  autoLockDurationMs,
  readAutoLockEnabled,
  readAutoLockMinutes,
  writeAutoLockEnabled,
  writeAutoLockMinutes,
} from '../wallet/auto-lock';
import {
  DEVNET_ENABLED_KEY,
  readDevnetEnabled,
  writeDevnetEnabled,
} from '../wallet/devnet';
import { isPassphraseUsed } from '../wallet/passphrase';
import {
  broadcastManualLock,
  isLockSignalKey,
  readLockSignalTimestamp,
} from '../wallet/lock-signal';
import { requestStoragePersistenceOnce } from '../wallet/storage-persistence';
import type { BalanceState } from '../wallet/balance-state';
// W-03 (receive discovery): the rotated / scanned receive addresses
// (index 1 and up) whose balances and history are aggregated with the
// main address, and the gap-limit scan that finds them.
import {
  RECEIVE_DISCOVERY_GAP_LIMIT,
  RECEIVE_DISCOVERY_HISTORY_PROBE_LIMIT,
  clearDiscoveredReceive,
  probeCandidateAddress,
  maxDiscoveredIndex,
  mergeHistories,
  ownerReceiveAddresses,
  readDiscoveredReceive,
  scanReceiveIndices,
  sumBaseUnits,
  withDiscoveredAddress,
  writeDiscoveredReceive,
  type DiscoveredReceiveAddress,
  type DiscoveredReceiveState,
  type ReceiveScanResult,
} from '../wallet/receive-discovery';

export type { BalanceState } from '../wallet/balance-state';

let vaultCorePromise: Promise<typeof import('../wallet/core')> | undefined;

function loadVaultCore(): Promise<typeof import('../wallet/core')> {
  if (!vaultCorePromise) {
    vaultCorePromise = import('../wallet/core').catch((error: unknown) => {
      vaultCorePromise = undefined;
      throw error;
    });
  }
  return vaultCorePromise;
}


// Adapter lazy-loading lives in ./ensure-adapters (single shared
// cache); re-exported here so the send screen keeps importing
// it from the wallet context.
import { ensureAdapters, ensureDevnetAdapters } from './ensure-adapters';
export { ensureAdapters, ensureDevnetAdapters };


// Token gaps, item 6 + item 8: the boot hydration effect used to
// iterate a stale four-chain list here, so a watch-only wallet stored
// for any other chain (e.g. SOL) was persisted but dropped on every
// reload — the Wallets screen showed "No wallets imported" and the
// Assets row stayed "Balance unavailable" until the wallet was
// re-added. Hydration now covers all 95 registry chains
// (ALL_CHAIN_IDS), like the initial-state checks above it.
// Maximum wallet-label length enforced at the storage boundary (T43
// r2b Fix (b)). The shortest 12-word English BIP-39 mnemonic is 47
// characters, an xprv is 111, and a 32-byte data key in hex is 64, so
// no complete secret of those forms fits in 40 characters, while
// ordinary labels ("Savings") are unaffected. This is a bound, not a
// guarantee: a shorter complete secret (e.g. a 23-character Chinese
// BIP-39 mnemonic, a 40-character Z85 key) or a secret fragment still
// fits — see REPORT.md. The label input also carries maxLength={40}.
// localStorage contains public watch-only data only (xpubs and labels), never secrets.
const STORAGE_KEY = 'bawa-watch-only-xpubs';
export const LABEL_MAX_LENGTH = 40;
type PerChain<T> = Record<ChainId, T>;
// Kept as a literal list, not SUPPORTED_CHAINS: the screen tests mock
// '../wallet/chains' with only {availableFor, chainConfig}, so importing
// SUPPORTED_CHAINS here breaks those suites at load time. Must stay in
// step with SUPPORTED_CHAINS (chains.test.ts pins that list).
const ALL_CHAIN_IDS = [
  'btc', 'eth', 'trx', 'ton', 'sol', 'bsc', 'matic', 'arb', 'op', 'base', 'avax', 'ltc', 'doge', 'gnosis', 'celo', 'linea', 'mantle', 'scroll', 'opbnb', 'metis', 'aurora', 'fantom', 'zksync', 'cronos', 'kava', 'filecoin', 'zora', 'mode', 'fraxtal', 'berachain', 'sei', 'arbnova', 'worldchain', 'manta', 'unichain', 'ink', 'abstract', 'soneium', 'apechain', 'sonic', 'hyperevm', 'monad', 'ronin', 'immutable', 'fuse', 'velas', 'syscoin', 'theta', 'iotex', 'xlayer', 'boba', 'taiko', 'astar', 'telos', 'conflux', 'core', 'songbird', 'rootstock', 'pulsechain', 'xdc', 'chiliz', 'etc', 'flare', 'zetachain', 'hemi', 'bob', 'flowevm', 'cosmos', 'osmosis', 'xrp', 'stellar', 'polkadot', 'near', 'aptos', 'tezos', 'algorand', 'hedera', 'injective', 'celestia', 'dydx', 'seicosmos', 'axelar', 'noble', 'juno', 'cardano', 'kaspa', 'starknet', 'robinhood', 'arc', 'plasma', 'stable', 'pharos', 'sui', 'provenance', 'hyperliquid',
] as const;

// Built from ALL_CHAIN_IDS (not SUPPORTED_CHAINS — see the note above):
// every chain gets a fresh value from make().
const perChain = <T,>(make: () => T): PerChain<T> =>
  Object.fromEntries(ALL_CHAIN_IDS.map((chain) => [chain, make()])) as PerChain<T>;

// 'locked' is the boot state of a password vault: it needs the password to
// open. A vault with no password never locks — it opens at boot with no
// prompt (see openVaultIfPasswordless) — so 'locked' is unreachable for it.
export type VaultState = 'no-vault' | 'locked' | 'unlocked';

// Lane G, Phase 3 — boot rehydration (Safe's persistStore + useHydrateStore
// pattern, Rabby's pending-guard pattern). Only PUBLIC derived addresses are
// persisted: an address is public data, exactly like the watch-only xpubs
// already stored under STORAGE_KEY. Keys, mnemonics, seeds and passphrases
// are never written here. The stored record is versioned (vercel-react-best-practices
// client-localstorage-schema: version and minimise localStorage data) and is
// only trusted when it matches the stored vault-account selection.
const VAULT_ADDRESSES_KEY = 'bawa-vault-addresses:v1';
// TEMPORARY devnet mode: devnet addresses persist under a separate key
// and never overwrite the mainnet record.
const VAULT_ADDRESSES_KEY_DEVNET = 'bawa-vault-addresses-devnet:v1';
// Last-good balances cache (the usePrices() pattern, prices.ts): public
// balance values with the address they belong to, so a boot never shows
// another account's balance. Entries older than this are ignored.
const BALANCE_CACHE_KEY = 'bawa:balances-cache:v1';
const BALANCE_CACHE_MAX_AGE_MS = 10 * 60 * 1000;
// Last-good history cache (Lane 3C, §72 performance recovery): the same
// shape as the balances cache, so history renders from cache first and
// a repeat boot fires no history calls for covered chains. Same 10-minute
// TTL — history goes stale at the same rate as the balances it is shown
// beside. History's own limiter (below) caps it at 2 concurrent calls,
// so it never takes one of the 4 balance slots.
const HISTORY_CACHE_KEY = 'bawa:history-cache:v1';
const HISTORY_CACHE_MAX_AGE_MS = 10 * 60 * 1000;
// M-26 (fix-audit-2 Lane C): a chain whose history fetch fails is not
// re-fetched by the automatic refreshes (boot, 45 s poll, screen
// open) for 5 minutes — without this, every poll re-fired every
// failing indexer (Base x24 in a 35 s window: 3 fetchWithRetry
// attempts x the v1-to-v2 fallback x repeated passes). A failed chain
// keeps its error state; a manual Retry (force: true) always
// re-fetches at once.
const HISTORY_FAILURE_COOLDOWN_MS = 5 * 60 * 1000;
// Last-good token-balances cache (Lane W, §75 still-open (4)): the same
// shape as the balances cache, keyed by tokenKey (`${chain}:${contract}`),
// so token rows render from cache first and a repeat boot shows the last
// token balances (labelled stale) instead of loading skeletons. Same
// 10-minute TTL — a token balance goes stale at the same rate as the
// native balance it is shown beside. Rows are keyed by the fetch
// address (the vault's, else the watched main address when there is no
// vault — A-F13, mirroring the native cache); never seeded in devnet
// mode (token reads are mainnet reads — see refreshTokenBalances).
// Iteration 54: token identity keys changed (case-exact Solana/TON),
// so the v1 cache is abandoned rather than misread.
const TOKEN_BALANCE_CACHE_KEY = 'bawa:token-balances-cache:v2';
const TOKEN_BALANCE_CACHE_MAX_AGE_MS = 10 * 60 * 1000;

/**
 * Audit W-15: the history page size. The first page is 25
 * transactions per chain (the old fixed window); "Load more" on the
 * Activity screen widens the window by one page at a time, up to
 * HISTORY_MAX_LIMIT (four pages). Every consumer of context history
 * — the Activity screen, the dashboard's Recent Activity, the asset
 * detail — reads the same store, so a widened window is visible
 * everywhere; that is the store's existing convention (Recent
 * Activity already renders the whole store with no cap).
 */
export const HISTORY_PAGE_SIZE = 25;
/** Audit W-15: the widest history window, in transactions per chain. */
export const HISTORY_MAX_LIMIT = HISTORY_PAGE_SIZE * 4;

// BalanceState / BalanceStatus live in ../wallet/balance-state (see above).

type HistoryStatus = 'loading' | 'loaded' | 'empty' | 'unavailable' | 'error';
export interface HistoryState {
  status: HistoryStatus;
  txs: AdapterTx[];
  reason?: string;
  /** True while a refetch is in flight and txs are the last good ones. */
  refreshing?: boolean;
  /** True when txs are the last good ones kept after a failed refetch. */
  stale?: boolean;
  /** Epoch ms when the last good txs were fetched. */
  fetchedAtMs?: number;
}

// First paint is a pending state, never an error (Safe's useAsync /
// useTotalBalances rule: error only after the first attempt settles).
// Balances/history start at 'loading' when a fetch is about to run (see
// initialWalletState, which starts them unavailable when no fetch can run
// at all); a mount refresh resolves every chain out of it (no-adapter /
// no-address when no fetch can run).
const initialBalances = (): PerChain<BalanceState> =>
  perChain<BalanceState>(() => ({ status: 'loading' }));

const initialHistory = (): PerChain<HistoryState> =>
  perChain<HistoryState>(() => ({ status: 'loading', txs: [] }));

// No-fetch initial state: balances/history start unavailable with no
// address in memory (no fetch can run at all — see initialWalletState).
const clearedBalances = (): PerChain<BalanceState> =>
  perChain<BalanceState>(() => ({ status: 'unavailable', reason: 'no-address' }));

const clearedHistory = (): PerChain<HistoryState> =>
  perChain<HistoryState>(() => ({ status: 'unavailable', reason: 'no-address', txs: [] }));

interface WalletState {
  xpubs: PerChain<WatchOnlyWallet | null>;
  addresses: PerChain<DerivedAddress[]>;
  uiState: PerChain<UiState>;
  errors: PerChain<string | null>;
  // Vault-backed accounts. vaultAddresses are public derived addresses
  // (the selected vaultAccount, default account 0, index 0), safe in state.
  // The mnemonic never enters state. SOL and TON addresses now vary
  // with account/index (Lane A); account 0 index 0 is unchanged.
  vaultState: VaultState;
  /**
   * True when the vault was created with a password, false when the user
   * chose no password (and false with no vault). Screens read this to
   * decide whether a lock, a password prompt, or auto-lock can apply at
   * all: with no password there is nothing to lock and no prompt to show.
   */
  vaultHasPassword: boolean;
  vaultAccount: { account: number; index: number };
  // Lane C, items 6/7/17: the accounts created from this vault's phrase
  // (indices; 0 is "Account 1"). One phrase holds many accounts.
  vaultAccounts: number[];
  // Lane E, item 4a: custom display names for those accounts, keyed by
  // index. Absent means the default ("Account 1", …). Public labels
  // only — a rename never touches the phrase, the keys, or any other
  // account.
  vaultAccountNames: Record<number, string>;
  // Lane C, item 6: true when the vault uses a BIP-39 passphrase the
  // session does not know — account switches cannot re-derive then.
  vaultPassphraseNeeded: boolean;
  // Lane C, item 8: per-chain HD receive index (the next unused address
  // index) and the current HD receive address per chain (vault-derived;
  // null when the vault is locked or the passphrase is unknown).
  receiveIndices: ReceiveIndices;
  receiveAddresses: PerChain<string | null>;
  // W-03 (receive discovery): the owned receive addresses at index 1
  // and up for each chain — every address the wallet rotated to, plus
  // any the gap-limit scan found. Public addresses only. Balances,
  // history and token balances are aggregated over index 0 plus these,
  // and Send can spend from any of them (see `addressIndex` in
  // wallet/send.ts). Cleared on lock, like vaultAddresses; restored
  // from persistence on an unlocked boot.
  discoveredReceiveAddresses: PerChain<DiscoveredReceiveAddress[]>;
  vaultAddresses: PerChain<string[]>;
  vaultProfileIds: string[] | null;
  balances: PerChain<BalanceState>;
  // Watch-only balances, separate from the vault's (watch-only display
  // programme, 2026-11-28): refreshBalances is vault-first per chain,
  // so while a vault exists a watched address's balances never enter
  // `balances`. These hold them — one per chain, populated only when a
  // vault address exists AND a watched address exists that differs
  // from it. With no vault, `balances` already IS the watched value
  // and these stay unpopulated, so a watched holding is never counted
  // twice. Same BalanceState shape (last-good/stale) as `balances`.
  watchBalances: PerChain<BalanceState>;
  history: PerChain<HistoryState>;
  // Token discovery: balances keyed by tokenKey (`${chain}:${contract}`),
  // the chains the user has enabled (default: all 22), and the
  // user-added token records (defaults live in wallet/tokens.ts, not
  // here). Public data only; the vault is untouched.
  tokenBalances: Record<string, BalanceState>;
  // Same vault/watched split as watchBalances, for tokens: a watched
  // address's token balances while a vault exists. With no vault,
  // `tokenBalances` already IS the watched value.
  watchTokenBalances: Record<string, BalanceState>;
  // Deep Audit 3 (B-N3): true once the first token-balance pass has
  // completed (any outcome — a pass that errored still produced a row
  // for every token it attempted). A token with no entry before the
  // first pass means its fetch never started (loading); after it, the
  // pass produced a row for every token it attempted, so a
  // still-missing entry is a zero balance, not a failure. Cleared on
  // lock with tokenBalances, so an unlock never shows stale zeros
  // before the new pass runs.
  tokenBalancesSettled: boolean;
  // Epoch ms when the last balance/token refresh run settled. Screens
  // show it as "Balances updated HH:MM" — the freshness signal for the
  // hero total. Null until the first refresh settles.
  balancesUpdatedAtMs: number | null;
  enabledChains: ChainId[];
  customTokens: TokenRecord[];
  // True until boot hydration finishes (watch-only xpubs validated and
  // vault addresses rehydrated). Screens render a loading state, not an
  // error, while this is true (Rabby's pending-guard pattern).
  hydrating: boolean;
}

/** Skip the background balance/history refresh after a vault
 * derivation. Import flow only: import is a local operation and
 * must issue no network requests, so a screen that shows no
 * balances cannot log a console error for a third-party host's
 * DNS failure. The viewing screens fetch on mount instead
 * (useLiveBalances). Every other caller keeps the default. */
export type VaultRefreshOptions = {
  skipBackgroundRefresh?: boolean;
};

/**
 * Lane 3C: `force: true` re-fetches every chain even when its history
 * cache entry is still fresh. The default (no force) is what boot and
 * the background poll use; an explicit user ask (Retry, detail
 * lookups) forces.
 *
 * Lane B (history lag, 2026-12-08): `chains` scopes a refresh to the
 * listed chains — a balance-change trigger re-fetches exactly the
 * chains whose balance moved, never the whole registry. Chains
 * outside the list are left entirely untouched (no request, no state
 * change). Omit it for a full pass, as before.
 */
export type RefreshHistoryOptions = {
  force?: boolean;
  chains?: ChainId[];
};

/**
 * Phase 7 (7B-3, mount-fetch freshness guard): `force: true` runs a
 * full balance/token pass even when the last pass for the same
 * addresses finished recently. The default (no force) is what the
 * mount ticks and the 45 s poll use; an explicit user ask (Refresh
 * buttons, Retry buttons, a confirmed swap) forces. See
 * BALANCE_REFRESH_FRESHNESS_MS.
 */
export type RefreshBalancesOptions = {
  force?: boolean;
  // Iteration 54: an explicit endpoint change (Networks RPC
  // switch/add/remove) must ask the new endpoint even while the
  // rate-limit brake is active — the brake was earned by the old
  // provider's 429s, and claiming "Refreshed" without asking the
  // new host is the exact failure the forced refresh exists to
  // prevent. Ordinary forced refreshes stay braked.
  bypassRateLimitBrake?: boolean;
};

export interface WalletContextValue extends WalletState {
  selectedChain: ChainId;
  addXpub(chain: ChainId, xpub: string, label: string): Promise<boolean>;
  /**
   * Lane B (Finish the Product): add a plain public address watch-only.
   * The address fans out to every chain in its family (all sixty-five
   * 0x EVM chains for a 0x address — Lane 80-APP; the chain itself for
   * SOL/TRX/BTC/LTC/DOGE/TON and for the non-0x expanded chains).
   * Chains that already have a watch-only entry are skipped, never
   * overwritten — an existing extended-key entry keeps deriving its five
   * addresses. Returns which chains were added and which were skipped.
   */
  addWatchOnlyAddress(
    chain: ChainId,
    address: string,
    label: string,
  ): Promise<{ added: ChainId[]; skipped: ChainId[]; persisted: boolean }>;
  removeXpub(chain: ChainId): void;
  refreshChain(chain: ChainId): Promise<void>;
  setSelectedChain(chain: ChainId): void;
  // Iter21: 'manual' (the Lock now button) broadcasts to other
  // tabs; 'auto' (idle/hide timer) and 'remote' (heard from
  // another tab) stay in this tab.
  lockVault(source?: 'manual' | 'auto' | 'remote'): void;
  unlockVault(password: string, passphrase?: string): Promise<void>;
  autoLockEnabled: boolean;
  autoLockMinutes: number;
  setAutoLockMinutes(minutes: number): void;
  setAutoLockEnabled(enabled: boolean): Promise<void>;
  /** TEMPORARY devnet mode: test networks, valueless tokens. */
  devnetEnabled: boolean;
  setDevnetEnabled(enabled: boolean): Promise<void>;
  setVaultAccount(
    account: number,
    index: number,
    options?: VaultRefreshOptions,
  ): Promise<void>;
  /** Switch to another account from the same phrase, keeping the address index. */
  selectVaultAccount(account: number, options?: VaultRefreshOptions): Promise<void>;
  /** Create `count` new accounts from the vault phrase; returns their indices. */
  createVaultAccounts(count: number): Promise<number[]>;
  /**
   * Lane E, item 4a: give one account a custom display name. An empty
   * name, or the default name, clears the custom name (the account
   * shows its default again). Throws when the account is not on record
   * or the name is over the length limit. A rename never touches the
   * phrase, the keys, or any other account.
   */
  renameVaultAccount(account: number, name: string): void;
  /**
   * Lane E, item 4a: remove one account from this wallet (its index
   * leaves the accounts list and its custom name goes with it). The
   * other accounts and the vault are untouched — the phrase could
   * re-derive the removed account, but this wallet no longer lists it.
   * When the deleted account was Current, Current moves to the first
   * remaining account. Refuses the last account: `{ ok: false, reason:
   * 'last-account' }` — a vault always keeps at least one account, and
   * removing the only one is what Delete vault (Security settings) is
   * for. Returns the account that is Current afterwards.
   */
  deleteVaultAccount(
    account: number,
  ): Promise<
    | { ok: true; current: number }
    | { ok: false; reason: 'last-account' }
  >;
  /** (Re-)derive the HD receive addresses for the current account. */
  refreshReceiveAddresses(): Promise<void>;
  /**
   * Advance one chain's receive index and derive its fresh address.
   * The candidate is probed on-chain first (H3): an already-used
   * index is skipped, a probe error fails closed. With
   * requireVerifiableProbe (payment issuance) a chain whose use
   * cannot be checked at all also fails closed; plain Receive
   * rotation issues then, with that residual named in the code.
   */
  nextReceiveAddress(
    chain: ChainId,
    options?: { requireVerifiableProbe?: boolean },
  ): Promise<void>;
  /**
   * S6 (payment pages): advance one chain's receive index and return
   * the fresh address for a new payment page — null when derivation
   * fails (locked vault, derivation error). The address is recorded
   * as discovered at once, like nextReceiveAddress.
   */
  createFreshReceiveAddress(chain: ChainId): Promise<string | null>;
  /**
   * L-02 (UI/UX REDO 2 residuals): advance several chains' receive
   * indices and return each chain's fresh address — one derivation
   * refresh for the whole batch instead of one per chain. The
   * per-chain createFreshReceiveAddress loop made all-mode payment
   * creation (26 chains) run 26 full refreshes — one
   * deriveAddressesAt per distinct index value per refresh, each
   * deriving every chain — plus one balance/history refresh per
   * chain, and all-mode creation never reached the ready state in
   * live preview. This is the same derivation work as a
   * single-chain creation. Null per chain when derivation fails
   * (locked vault, derivation error). Every returned address is
   * recorded as discovered, like createFreshReceiveAddress.
   */
  createFreshReceiveAddresses(
    chains: ChainId[],
  ): Promise<Partial<Record<ChainId, string | null>>>;
  /** Reset HD receive rotation to index 0 (new or deleted vault). */
  resetReceiveRotation(): void;
  /**
   * W-03 (receive discovery): scan one chain's receive indices past
   * the highest known one, up to the BIP-44 gap limit of 20 consecutive
   * unused addresses, and record every used address found. Used means
   * a non-zero balance or any history. Runs only while the vault is
   * unlocked (derivation needs the phrase); throws otherwise. Found
   * addresses join `discoveredReceiveAddresses` and the next balance /
   * history refresh aggregates them. Returns what was found and
   * whether the scan stopped on the gap limit or on a probe error.
   */
  discoverReceiveAddresses(chain: ChainId): Promise<ReceiveScanResult>;
  /**
   * W-03: the HD receive index of an owned address on a chain — 0 for
   * the main address, the discovered index for a rotated / scanned
   * address, null when the address is not one of this wallet's
   * receiving addresses. The Send screen derives the signing index
   * from the selected from-address through this, never from a
   * separate piece of state.
   */
  receiveIndexForAddress(chain: ChainId, address: string): number | null;
  /**
   * Lane C (bot use case): export the current account's extended public
   * key for one chain, so the owner can derive many receiving addresses
   * in their bot. Returns null when the vault is locked; throws for
   * TON/SOL, which have no extended public key (fully hardened paths).
   * The key is public data — it can never sign — but it reveals
   * addresses, balances and history, so the screen shows it only on
   * demand and never stores it.
   */
  exportAccountExtendedPublicKey(chain: ChainId): Promise<string | null>;
  refreshVaultAccounts(
    selection?: {
      account: number;
      index: number;
    },
    options?: VaultRefreshOptions,
  ): Promise<void>;
  refreshBalances(options?: RefreshBalancesOptions): Promise<void>;
  refreshHistory(options?: RefreshHistoryOptions): Promise<void>;
  /**
   * Audit W-15: the current history window, in transactions per
   * chain. Starts at HISTORY_PAGE_SIZE; loadMoreHistory widens it
   * by one page. Boot and the background poll re-fetch at this
   * width, so an expanded window is not shrunk back by a poll.
   */
  historyLimit: number;
  /** Audit W-15: widen the history window by one page and re-fetch. */
  loadMoreHistory(): Promise<void>;
  // Token balances refresh on demand (AssetRows calls it on mount and on
  // Retry; the Add Token dialog calls it after adding). It is NOT wired
  // into the provider boot effect: the provider tests derive real vault
  // addresses, and a boot-wired token refresh would fire live RPC calls
  // from unit tests. Native balances stay boot-wired; token balances are
  // asset-screen state, like prices (usePrices/useTokenPrices).
  refreshTokenBalances(options?: RefreshBalancesOptions): Promise<void>;
  /** Iter23: false when the change could not be saved (storage
   * full or blocked) — it applies for this session only and the
   * caller must say so, like address book and alerts already do. */
  setChainEnabled(chain: ChainId, enabled: boolean): boolean;
  addCustomToken(record: TokenRecord): { ok: true } | { ok: false; error: string };
  /**
   * Remove a user-added token (Lane C §6b fix): drops the record from
   * the custom list and persists the removal, then refreshes token
   * balances so the row disappears from the dashboard and /assets.
   * Default tokens are never in the custom list, so this can only
   * remove a token the user added — verified or unverified alike.
   */
  removeCustomToken(chain: ChainId, contract: string): { ok: true } | { ok: false; error: string };
}

const WalletContext = createContext<WalletContextValue | undefined>(undefined);

function readStored(): Record<string, unknown> {
  try {
    const stored = window.localStorage.getItem(STORAGE_KEY) ?? '{}';
    if (stored.length > 262_144) return {};
    const value: unknown = JSON.parse(stored);
    return isRecord(value) ? value : {};
  } catch {
    return {};
  }
}

// messageOf comes from ../wallet/adapters/types (repo-study's single
// shared error-message helper); the local duplicate is removed.
function computeVaultState(): VaultState {
  if (!vault.hasVault()) return 'no-vault';
  if (vault.isLocked()) return 'locked';
  return 'unlocked';
}

function computeBootVaultState(): VaultState {
  if (!vault.hasVault()) return 'no-vault';
  // Already open in this session (e.g. a provider remount after the
  // vault was created or unlocked): the closure holds the mnemonic, so
  // the first paint is unlocked and the persisted addresses rehydrate.
  if (!vault.isLocked()) return 'unlocked';
  // A vault with no password opens at boot with no prompt (its key is
  // derived from the empty password — see vault.openVaultIfPasswordless);
  // a password vault boots locked. The mount effect opens the
  // passwordless vault into the closure; the first paint already
  // rehydrates its addresses. (A real reload always starts with an
  // empty closure, so a password vault can never boot unlocked.)
  if (!vault.vaultHasPassword()) return 'unlocked';
  return 'locked';
}

// Lane C, item 6: the vault uses a BIP-39 passphrase the session does
// not know — derivation with '' would produce (and persist) the wrong
// addresses, so account switches must ask for it instead of deriving.
function computePassphraseNeeded(vaultState: VaultState): boolean {
  return (
    vaultState === 'unlocked' &&
    isPassphraseUsed() &&
    vault.getSessionPassphrase() === ''
  );
}

// Lane C, items 6/7/17: the accounts on record for this vault's phrase.
// A vault from before accounts existed has none stored: it holds
// Account 1. No vault means no accounts.
function syncedVaultAccounts(): number[] {
  if (!vault.hasVault()) return [];
  const stored = vault.readVaultAccounts();
  if (stored.length > 0) return stored;
  vault.writeVaultAccounts([0]);
  return [0];
}

// Lane E, item 4a: the custom display names on record for this vault's
// phrase. No vault means no names; a vault with none stored uses the
// defaults. Names for accounts no longer on record are dropped here so
// a deleted account's name never resurfaces.
function syncedVaultAccountNames(): Record<number, string> {
  if (!vault.hasVault()) return {};
  const stored = vault.readVaultAccountNames();
  const accounts = vault.readVaultAccounts();
  const names: Record<number, string> = {};
  for (const account of accounts) {
    const name = stored[account];
    if (name !== undefined) names[account] = name;
  }
  return names;
}

// --- Lane G: central reason → human sentence map (Safe's cgw-errors.ts
// rule: "the status is never shown to the user"). No screen may render a
// raw reason: call this instead. Unknown provider reasons fall back to a
// generic sentence, never to the raw string. Kept in state and logs only.
export function humanReasonMessage(
  reason?: string,
  kind: 'balance' | 'history' | 'price' | 'track' | 'general' = 'balance',
): string {
  if (!reason) return '';

  const normalized = reason.toLowerCase();

  if (normalized.includes('no-adapter')) {
    switch (kind) {
      case 'history':
        return 'Transaction history is not connected for this chain yet.';
      case 'price':
        return 'Prices are not connected for this chain yet.';
      case 'track':
        return 'Tracking is not connected for this chain yet.';
      case 'general':
        return 'This feature is not connected yet.';
      default:
        return 'This chain is not connected yet.';
    }
  }

  if (normalized.includes('no-address')) {
    return 'No address is available for this chain yet.';
  }

  switch (normalized) {
    case 'unsupported':
    case 'unsupported-version':
    case 'version-not-allowed':
      return 'This is not supported for this chain yet.';
    case 'unavailable-chain-data':
      return 'Data for this chain is unavailable right now.';
    case 'stub':
      return 'This feature is not available yet.';
    case 'invalid-length':
    case 'invalid-checksum':
    case 'invalid-character':
    case 'invalid-base58':
    case 'invalid-point':
      return 'The address for this chain looks invalid.';
    case 'secret-like':
    case 'private-key':
      return 'That looks like a secret. Please check what you entered.';
  }

  if (normalized.includes('invalid') && normalized.includes('address')) {
    return 'The address for this chain looks invalid.';
  }

  if (kind === 'price') {
    switch (normalized) {
      case 'rate-limited':
        return 'Price feed rate-limited — try again shortly.';
      case 'network':
        return 'Could not reach the price feed — check your connection and retry.';
      case 'timeout':
        return 'Price feed timed out — retry.';
      case 'provider':
        return 'Price feed error — retry.';
    }
  }

  if (kind === 'track' && normalized === 'not-included') {
    return 'This transaction is not included in a block yet.';
  }

  if (isTransientReason(reason)) {
    return 'The network is busy or unreachable. Please try again in a moment.';
  }

  // The broadcast-availability sentence is the wallet's own template
  // (send.ts: the chain display name is the only variable part, from
  // the app's chain config) — it passes through unchanged. The prefix
  // match is closed: no provider text can enter this template.
  if (normalized.startsWith('broadcast is not available for ')) {
    return reason;
  }

  // A known refusal class, translated rather than quoted (L-43): the
  // provider's 'insufficient funds for gas * price + value' wording
  // never reaches the screen, but the user still learns it is a funds
  // problem, not a network one.
  if (normalized.includes('insufficient funds')) {
    return 'Not enough funds to cover the amount plus the network fee.';
  }

  // App-written sentences the map passes through unchanged (L-43):
  // these are the wallet's own words, written here for the user — not
  // provider text. Exact match only: anything else with spaces in it
  // is an unknown provider reason and falls back to the generic
  // sentence below, per the header above. There used to be a blanket
  // "any reason with a space is shown as-is" branch here; it let raw
  // provider wording ('account not found', TonCenter/Viem error text)
  // reach the screen, contradicting the header and the lock screen's
  // own comment that an unmapped message falls back to generic.
  if (normalized === 'could not derive an address for this index.') {
    return 'Could not derive an address for this index.';
  }

  // The vault's own wrong-password sentence (errors.ts catalogue,
  // code 1001) — the lock screen shows it verbatim; it is the
  // wallet's own words, not provider text.
  if (normalized === 'incorrect password.') {
    return 'Incorrect password.';
  }

  // Iter20: a damaged stored vault used to fall through to the
  // generic "Please try again later.", which reads as a transient
  // fault and invites repeated password attempts. Name the damage
  // and the real recovery path instead.
  if (
    normalized === 'vault is corrupted.' ||
    normalized === 'vault backup is corrupted.'
  ) {
    return 'This wallet’s stored data is damaged and cannot be unlocked. Restore it with your recovery phrase.';
  }

  // Tracker sentences the detail/track screens render verbatim
  // (L-43 follow-up): these are written in tracker.ts for the user —
  // not provider text. Exact match only.
  if (normalized === 'solana transactions cannot be looked up in the wallet yet. check the transaction on solscan.') {
    return 'Solana transactions cannot be looked up in the wallet yet. Check the transaction on Solscan.';
  }
  if (normalized === 'ton lookups need the account address: toncenter identifies a transaction by account, lt and hash, so paste the account address as well as the hash.') {
    return 'TON lookups need the account address: TonCenter identifies a transaction by account, lt and hash, so paste the account address as well as the hash.';
  }
  if (normalized === 'history is not available for this chain yet.' || normalized === 'no history adapter is available for this chain.') {
    return 'History is not available for this chain yet.';
  }
  // Payer-history key reasons (Lane D F1): the Ankr/NodeReal
  // not-configured and key-rejected sentences are the app's own
  // words — pass them through verbatim instead of the generic
  // fallback, so the payer page names the real failure (a missing
  // or rejected history key) rather than "Please try again later."
  if (normalized === ANKR_NOT_CONFIGURED_REASON.toLowerCase()) {
    return ANKR_NOT_CONFIGURED_REASON;
  }
  if (normalized === NODEREAL_NOT_CONFIGURED_REASON.toLowerCase()) {
    return NODEREAL_NOT_CONFIGURED_REASON;
  }
  if (normalized === ANKR_KEY_REJECTED_REASON.toLowerCase()) {
    return ANKR_KEY_REJECTED_REASON;
  }
  if (normalized === NODEREAL_KEY_REJECTED_REASON.toLowerCase()) {
    return NODEREAL_KEY_REJECTED_REASON;
  }
  // Short human label for an indexer outage — the track screen's
  // activity tests use it for the non-transient failure path.
  // Exact match only; no provider wording can enter through it.
  if (normalized === 'history service unavailable' || normalized === 'indexer unavailable') {
    return 'History service unavailable';
  }

  return 'Please try again later.';
}

// Transient failures are the only ones worth retrying (the usePrices()
// retry set, plus HTTP 5xx): 429 / rate-limit, 5xx, timeouts and network
// errors. Anything else (bad address, malformed response, a provider's
// permanent refusal) fails immediately with no retry.
export function isTransientReason(reason: string | undefined): boolean {
  if (reason === undefined || reason === '') return false;
  const lower = reason.toLowerCase();
  return lower.includes('429')
    || lower.includes('rate limit')
    || lower.includes('rate-limit')
    || lower.includes('ratelimited')
    || /http 5\d\d/.test(lower)
    || lower.includes('timed out')
    || lower.includes('timeout')
    || lower.includes('network error')
    || lower.includes('failed to fetch');
}

function parseRetryAfterMs(reason: string): number | null {
  const match = /retry-after[:\s]+(\d+)/i.exec(reason);
  if (match === null || match[1] === undefined) return null;
  // Iter42: bound before Number() — an unbounded digit
  // capture was parsed whole; anything that long is past
  // the cap anyway.
  if (match[1].length > 10) return 30_000;
  const seconds = Number(match[1]);
  if (!Number.isFinite(seconds) || seconds < 0) return null;
  return Math.min(30_000, seconds * 1000);
}

// A-F13 (Deep Audit 2 follow-up): the reason is a provider rate limit
// specifically (429 / rate-limit wording), as opposed to any transient
// failure. Only a rate limit trips the balance brake below — a 5xx or
// a timeout retries on its own chain without pausing the other chains.
export function isRateLimitReason(reason: string | undefined): boolean {
  if (reason === undefined || reason === '') return false;
  const lower = reason.toLowerCase();
  return lower.includes('429')
    || lower.includes('rate limit')
    || lower.includes('rate-limit')
    || lower.includes('ratelimited');
}

const sleep = (ms: number): Promise<void> =>
  new Promise((resolve) => {
    setTimeout(resolve, ms);
  });

// Bounded retries for read-only fetches (the usePrices() shape: 3 attempts,
// 1s then 2s delays, Retry-After honoured and capped at 30s). GET retries
// are inherently safe; a failed fetch never overwrites last-good data here
// — the caller decides that from the returned result.
// A-F13 (Deep Audit 2 follow-up): the retry delay is jittered
// (0.75x–1.25x). Without it every chain that 429s in the same burst
// retries on the same 1 s / 2 s grid, so the retry wave re-forms the
// burst that tripped the limit. A Retry-After from the provider is
// honoured exactly (no jitter): the provider named its own window.
async function fetchWithRetry<T>(
  fetchOnce: () => Promise<AdapterResult<T>>,
): Promise<AdapterResult<T>> {
  let last: AdapterResult<T> | undefined;
  for (let attempt = 0; attempt < 3; attempt += 1) {
    const result = await fetchOnce();
    if (result.status === 'ok') return result;
    last = result;
    if (attempt === 2 || !isTransientReason(result.reason)) break;
    const retryAfterMs = parseRetryAfterMs(result.reason);
    const delayMs = retryAfterMs ?? Math.round(1000 * (attempt + 1) * (0.75 + Math.random() * 0.5));
    if (delayMs > 0) await sleep(delayMs);
  }
  // last is always set: the loop returns early only on 'ok', and breaks
  // after storing a non-ok result.
  return last as AdapterResult<T>;
}

/**
 * Lane 3A (extended by Lane V, 2026-11-30, to every refresh pass —
 * see FIRST_PASS_BALANCE_TIMEOUT_MS): race one fetch (in practice
 * the bounded retry) against the short timeout. Returns the result,
 * or null when the timeout wins — the caller resolves the chain as
 * an error then, and the fetch's late result is delivered through
 * onLate when it lands, so a slow chain still appears without ever
 * holding up the others. A throw before the timeout propagates (the
 * refresh's rejection contract: the caller rethrows after the other
 * chains land); a throw after the timeout is swallowed — the timeout
 * already settled the chain. The no-op catch on the derived promise
 * is load bearing: once the race has settled via the timeout, a late
 * rejection would otherwise surface as an unhandled rejection.
 */
async function fetchFirstPass<R>(
  fetchOnce: () => Promise<R>,
  onLate: (result: R) => void,
): Promise<R | null> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  const fetchPromise = fetchOnce();
  const resultPromise = fetchPromise.then((result) => result as R | null);
  void resultPromise.catch(() => {});
  const timeoutPromise = new Promise<null>((resolve) => {
    timer = setTimeout(() => resolve(null), FIRST_PASS_BALANCE_TIMEOUT_MS);
  });
  const outcome = await Promise.race([resultPromise, timeoutPromise]);
  if (outcome !== null) {
    if (timer !== undefined) clearTimeout(timer);
    return outcome;
  }
  void fetchPromise.then(
    (late) => onLate(late),
    () => {},
  );
  return null;
}

/**
 * Bounded-concurrency runner for the three refreshers (balances,
 * history, token balances). One shared instance per provider caps ALL
 * refresh network calls together — not per refresher.
 *
 * Why: unlocking a wallet used to fire the whole 44-row dashboard at
 * once — 22 native balance reads + 21 token balance reads + 7 history
 * reads + 2 CoinGecko batches, ~50 requests in the first second, most
 * of them JSON-RPC against the same free-tier hosts (14 EVM chains on
 * *.publicnode.com, each balance read a getChainId + getBalance pair).
 * The free tiers 429, fetchWithRetry retries each 3x, and the hero
 * reads "$0.00 (Partial)" on a wallet whose every balance is zero.
 * Four concurrent network calls, with retries inside the slot, keeps
 * the burst inside the free tier while the rows still settle in a few
 * seconds. Pure promise queueing — no timers — so fake-timer tests are
 * unaffected. The cap is deliberately small; raise it only with a live
 * 429 measurement behind the change.
 */
interface RefreshLimiter {
  run<T>(task: () => Promise<T>): Promise<T>;
}

export function createRefreshLimiter(limit: number): RefreshLimiter {
  let active = 0;
  const queue: Array<() => void> = [];
  const release = (): void => {
    active -= 1;
    const next = queue.shift();
    if (next !== undefined) next();
  };
  return {
    run<T>(task: () => Promise<T>): Promise<T> {
      return new Promise<T>((resolve, reject) => {
        const start = (): void => {
          active += 1;
          // 1C-F07: a task that throws synchronously used to propagate
          // out of start() before .then attached, so release() never
          // ran and the slot leaked permanently. All current call
          // sites pass async functions, but the limiter must not
          // depend on that — a sync throw releases and rejects.
          let result: Promise<T>;
          try {
            result = task();
          } catch (error) {
            release();
            reject(error);
            return;
          }
          result.then(
            (value) => {
              release();
              resolve(value);
            },
            (error) => {
              release();
              reject(error);
            },
          );
        };
        if (active < limit) start();
        else queue.push(start);
      });
    },
  };
}

export const REFRESH_CONCURRENCY_LIMIT = 4;

// A-F13 (Deep Audit 2 follow-up): the balance fan-out. A fresh load
// fires one native balance read per fetchable chain (~65 EVM chains
// at 2 RPC calls each on a cold page load: eth_chainId verification
// + eth_getBalance) plus one token read per token chain, and a repeat
// load re-fired all of it — the providers 429 on the repeat. The
// pass-level 15 s freshness guard cannot help across loads (the
// in-memory stamp is gone), and the 4-slot limiter caps concurrency,
// not the total: the burst is ~77 balance requests in a few seconds,
// and fetchWithRetry triples it when the providers 429. Four
// mechanisms, all in this file unless noted:
//
// 1. Fresh-cache skip (BALANCE_FRESH_SKIP_MS): a chain/token whose
//    persisted last-good cache row is this fresh, for the same main
//    address and mode, and whose aggregate covers exactly that one
//    address, resolves from the cache with no network call — the
//    same skip history already has (HISTORY_CACHE_MAX_AGE_MS), which
//    balances lacked. A repeat load inside the window fires ~0
//    balance requests; the 45 s poll still refreshes once rows age
//    past it, so balances never go staler than ~2 min + one poll
//    tick in normal use. `force: true` (Refresh / Retry buttons)
//    always re-fetches. A row only counts as fresh when it was
//    written after the last pass that had any failure (see
//    balanceFailedPassAt / tokenFailedPassAt): a failed pass
//    re-runs whole, like the freshness guard already requires — a
//    per-chain rule would let the failed chain's siblings skip and
//    the pass would only half re-run.
// 2. Two waves (BALANCE_WAVE_2_DELAY_MS): enabled chains fetch
//    first; the remaining chains start when the first wave settles
//    or after this delay, whichever is first. The cold-load total is
//    unchanged — the burst is spread, so the peak requests-per-second
//    falls ~3x — and the hero/rows still stream in as waves land.
// 3. Rate-limit brake (BALANCE_RATE_LIMIT_*): BALANCE_RATE_LIMIT_HITS
//    rate-limited outcomes inside BALANCE_RATE_LIMIT_WINDOW_MS pause
//    ALL new balance/token fetches for BALANCE_RATE_LIMIT_BRAKE_MS;
//    braked chains resolve as 'rate-limited' (last-good goes stale)
//    with no network call, and the next poll retries after the brake
//    lifts. One chain's 429s no longer buy retries for every chain.
// 4. Persisted EVM chain-id verification (wallet/adapters/evm.ts):
//    the eth_chainId check is remembered per endpoint for 24 h, so a
//    load after the first pays one RPC call per EVM chain instead of
//    two. See the note there for the safety trade-off.
export const BALANCE_FRESH_SKIP_MS = 120_000;
export const BALANCE_WAVE_2_DELAY_MS = 2_000;
export const BALANCE_RATE_LIMIT_HITS = 3;
export const BALANCE_RATE_LIMIT_WINDOW_MS = 60_000;
export const BALANCE_RATE_LIMIT_BRAKE_MS = 30_000;

// The synthetic reason a braked fetch resolves with (no network call
// made). isRateLimitReason matches it, so the brake composes with the
// retry and staleness rules as a rate limit would.
export const BALANCE_RATE_LIMITED_REASON = 'rate-limited';

// Lane 3A (perf): trailing window that coalesces per-chain balance
// landings into one state update. refreshBalances used to merge every
// fetched result in a single update after Promise.allSettled, so a
// fast chain's balance was held until the slowest chain settled —
// time-to-first-balance was time-to-slowest-chain. Now each landing
// schedules a flush in this window, so chains that land together
// share one update (the Lane PERF batching win, 44 updates -> 2, kept
// in spirit) without the all-settle wait. The final all-settled merge
// is the backstop: anything the window never flushed still lands.
export const BALANCE_STREAM_MERGE_WINDOW_MS = 75;

// Phase 7 (7B-3, mount-fetch freshness guard): a balance or token
// pass that finished for the same addresses within this window is
// fresh — a mount tick or poll tick inside it skips the pass instead
// of re-firing ~500 requests. The window covers the navigation burst
// (Home -> Assets -> Receive -> Send -> Swap mounts within seconds of
// each other after one pass) and is far shorter than the 45 s poll,
// so the poll still runs. A pass that ended with any chain in
// 'error' is never treated as fresh — its retry is not delayed —
// and any address / enabled-chain / token-list change (a different
// fingerprint) re-runs immediately, so a wallet added after boot
// still shows its balances on the next mount (token gaps item 6).
export const BALANCE_REFRESH_FRESHNESS_MS = 15_000;

// Lane 3A (perf), extended by Lane V (still-open programme,
// 2026-11-30): every refreshBalances pass races the bounded retry
// against this timeout per chain — the race used to apply only to
// the first pass per provider lifetime, but the vault-create flow
// spends that pass, so the unlock refresh and every poll took the
// unraced path and a hung chain held its slot for the whole retry
// budget. A chain whose retries run past the timeout (or whose fetch
// hangs) resolves now — error/timeout, or stale when it holds a
// last-good value — instead of holding the hero and the rows, and
// the 45 s background poll (use-live-balances) retries it. The retry
// keeps running in the background and its late result still lands
// through the stream when it arrives, so a 429 is still retried
// (Lane G) — just not holding the slot. The timeout is the EVM hole
// Rank 2 names (viem http() has no timeout): a hung RPC stops
// holding its limiter slot after this long on any pass. 5 s: the
// slowest single healthy request Lane 1 observed was ~3 s, so a
// healthy chain still lands before the timeout on any pass.
export const FIRST_PASS_BALANCE_TIMEOUT_MS = 5000;

// Lane 3C: history's own limiter — 2 slots, not 4. History is
// background work that renders from cache first, and its indexers 429
// the hardest; it never takes one of the 4 balance slots.
export const HISTORY_CONCURRENCY_LIMIT = 2;

// --- Lane G: persisted public vault addresses (see VAULT_ADDRESSES_KEY) ---
const isStoredAddress = (value: unknown): value is string =>
  typeof value === 'string' && value.length > 0 && value.length <= 128 && !/\s/.test(value);

// Iter43: cached amounts were trusted by type only — any
// non-empty string reached the amount formatter, which
// throws on a non-digit value, so one corrupted stored row
// crashed rendering on every load. A cached amount is a
// bounded digit string, as every adapter amount now is.
const isCachedAmount = (value: unknown): value is string =>
  typeof value === 'string' && value.length <= 1_000 && /^\d+$/.test(value);

// Iter43: a far-future fetchedAtMs read as fresh for ever
// and suppressed refresh. It is written by this device, so
// beyond a minute of clock skew it is corruption, not data.
const isPlausibleFetchedAtMs = (value: unknown): value is number =>
  typeof value === 'number' &&
  Number.isFinite(value) &&
  value > 0 &&
  value <= Date.now() + 60_000;

interface PersistedVaultAddresses {
  account: number;
  index: number;
  addresses: PerChain<string[]>;
}

function readPersistedVaultAddresses(
  key: string = VAULT_ADDRESSES_KEY,
): PersistedVaultAddresses | null {
  try {
    if (typeof window === 'undefined') return null;
    const raw = window.localStorage.getItem(key);
    if (raw === null || raw.length > 524_288) return null;
    const parsed: unknown = JSON.parse(raw);
    if (!isRecord(parsed) || parsed.version !== 1) return null;
    const account = parsed.account;
    const index = parsed.index;
    // Iter46: align with the iteration 44 vault account cap.
    if (typeof account !== 'number' || !Number.isSafeInteger(account) || account < 0 || account > 100_000) return null;
    if (typeof index !== 'number' || !Number.isSafeInteger(index) || index < 0 || index >= 0x80000000) return null;
    if (!isRecord(parsed.addresses)) return null;
    const addresses = perChain<string[]>(() => []);
    for (const chain of ALL_CHAIN_IDS) {
      const entry: unknown = parsed.addresses[chain];
      if (entry === undefined) continue;
      if (!Array.isArray(entry) || entry.length > 8) return null;
      const list: string[] = [];
      for (const item of entry as unknown[]) {
        if (!isStoredAddress(item)) return null;
        list.push(item);
      }
      addresses[chain] = list;
    }
    return { account, index, addresses };
  } catch {
    return null;
  }
}

function persistVaultAddresses(
  account: number,
  index: number,
  addresses: PerChain<string[]>,
  key: string = VAULT_ADDRESSES_KEY,
): void {
  try {
    if (typeof window === 'undefined') return;
    window.localStorage.setItem(
      key,
      JSON.stringify({ version: 1, account, index, addresses }),
    );
  } catch {
    // Persistence is best-effort; the in-memory addresses still work.
  }
}

// --- Lane C, item 8: HD receive rotation ----------------------------------
// Which address index the Receive screen shows per chain. Rotating gives
// a fresh address (and QR) for the next payment, derived from the next
// unused index; the account address (index 0) never moves. The indices
// belong to the current vault's phrase: they reset when a vault is
// created or deleted (see resetReceiveRotation, called by the screens
// that create or delete a vault), and on account switch.
type ReceiveIndices = Partial<Record<ChainId, number>>;

export const RECEIVE_INDEX_KEY = 'bawa-receive-index:v1';

export function readReceiveIndices(): ReceiveIndices {
  try {
    if (typeof window === 'undefined') return {};
    const raw = window.localStorage.getItem(RECEIVE_INDEX_KEY);
    if (raw === null || raw.length > 65_536) return {};
    const parsed: unknown = JSON.parse(raw);
    if (!isRecord(parsed) || parsed.version !== 1) return {};
    const out: ReceiveIndices = {};
    for (const chain of ALL_CHAIN_IDS) {
      const value: unknown = parsed[chain];
      if (
        typeof value === 'number' &&
        Number.isSafeInteger(value) &&
        value >= 0 &&
        // Iter45: align with the iteration 44 vault
        // account-index cap — a crafted index near 2^53
        // drove derivation paths and labels.
        value <= 100_000
      ) {
        out[chain] = value;
      }
    }
    return out;
  } catch {
    return {};
  }
}

export function writeReceiveIndices(indices: ReceiveIndices): boolean {
  try {
    if (typeof window === 'undefined') return false;
    window.localStorage.setItem(
      RECEIVE_INDEX_KEY,
      JSON.stringify({ version: 1, ...indices }),
    );
    return true;
  } catch {
    // Deep programme: a failed counter write must fail issuance
    // closed — issuing anyway reuses the index after reload.
    return false;
  }
}

/** Next unused index: one past max(stored, discovered floor).
 * Refuses at the 100,000 cap instead of wrapping to 1 on reload. */
export function nextReceiveIndex(
  chain: ChainId,
  current: ReceiveIndices,
  discoveredFloor = 0,
): number {
  const stored = current[chain];
  const next = Math.max(typeof stored === 'number' ? stored : 0, discoveredFloor) + 1;
  if (next > 100_000) {
    throw new RangeError('Receive address index limit reached for this chain.');
  }
  return next;
}

export function resetReceiveIndices(): void {
  try {
    if (typeof window === 'undefined') return;
    window.localStorage.removeItem(RECEIVE_INDEX_KEY);
  } catch {
    // Best-effort; the in-memory indices are reset by the caller.
  }
}

// --- Lane G: last-good balances cache (see BALANCE_CACHE_KEY) ---
// Balances-cache cross-mode leak (follow-ups, 2026-12-04): the cache is
// one shared key for both modes, and the ETH/TRX/TON testnet address is
// the same address as mainnet — so a mainnet row used to rehydrate into
// devnet state. Each row records the mode it was fetched in; only rows
// for the current mode are ever reused (same approach as the history
// cache, L-07).
type BalanceCacheMode = 'mainnet' | 'devnet';

interface CachedBalance {
  address: string;
  status: 'available' | 'zero';
  value: string;
  fetchedAtMs: number;
  mode: BalanceCacheMode;
  // The host that answered this balance (Lane F). Persisted so a
  // cache-resolved row keeps its "Last balance from <host>" line —
  // without it, the fresh-cache skip silently dropped the source
  // and the Networks RPC manager lost the line (Batch 8 E2E split,
  // mocked mode: refreshes land inside the skip window).
  source?: string;
}

function readCachedBalances(): Partial<Record<ChainId, CachedBalance>> {
  try {
    if (typeof window === 'undefined') return {};
    const raw = window.localStorage.getItem(BALANCE_CACHE_KEY);
    if (raw === null || raw.length > 262_144) return {};
    const parsed: unknown = JSON.parse(raw);
    if (!isRecord(parsed) || parsed.version !== 1 || !isRecord(parsed.balances)) return {};
    const out: Partial<Record<ChainId, CachedBalance>> = {};
    for (const chain of ALL_CHAIN_IDS) {
      const entry: unknown = parsed.balances[chain];
      if (!isRecord(entry)) continue;
      if (!isStoredAddress(entry.address)) continue;
      if (entry.status !== 'available' && entry.status !== 'zero') continue;
      if (!isCachedAmount(entry.value)) continue;
      if (!isPlausibleFetchedAtMs(entry.fetchedAtMs)) continue;
      out[chain] = {
        address: entry.address,
        status: entry.status,
        value: entry.value,
        fetchedAtMs: entry.fetchedAtMs,
        // Rows written before the mode tag carry no `mode`; they
        // default to mainnet. A devnet-written row misread as mainnet
        // is bounded by the 10-minute TTL and labelled stale until
        // the next fetch replaces it.
        mode: entry.mode === 'devnet' ? 'devnet' : 'mainnet',
        source:
          typeof entry.source === 'string' && entry.source !== ''
            ? entry.source.slice(0, 128)
            : undefined,
      };
    }
    return out;
  } catch {
    return {};
  }
}

function saveCachedBalances(entries: Partial<Record<ChainId, CachedBalance>>): void {
  try {
    if (typeof window === 'undefined') return;
    // Iter22: no vault, no wallet cache (see delete leftovers).
    if (!vault.hasVault()) return;
    window.localStorage.setItem(
      BALANCE_CACHE_KEY,
      JSON.stringify({ version: 1, balances: entries }),
    );
  } catch {
    // Cache writes are best-effort.
  }
}

// --- Lane 3C: last-good history cache (see HISTORY_CACHE_KEY) ---
// L-07 (devnet, 2026-12-04): the cache is one shared key for both
// modes, and the ETH/TRX/TON testnet address is the same address as
// mainnet — so a mainnet row used to rehydrate into devnet state and
// Activity showed its mainnet timestamp ("Showing saved activity from
// 4 Dec, 02:20.") in the devnet empty state. Each row records the mode
// it was fetched in; only rows for the current mode are ever reused.
type HistoryCacheMode = 'mainnet' | 'devnet';

interface CachedHistory {
  address: string;
  status: 'loaded' | 'empty';
  txs: AdapterTx[];
  fetchedAtMs: number;
  mode: HistoryCacheMode;
  // W-03 (receive discovery): the owned addresses the stored rows
  // were fetched for (main address first, then discovered receive
  // addresses in index order). A cached row is only reusable for the
  // same owned set — after a rotation grows the set, the old row (fewer
  // addresses) must not satisfy a refresh, or the payment to the new
  // address would stay hidden until the 10-minute TTL expired.
  addresses: string[];
}

// Same owned set, in the same order (main first, then discovered by
// index — the order ownerAddressesFor produces).
function sameAddressList(a: readonly string[], b: readonly string[]): boolean {
  return a.length === b.length && a.every((address, index) => address === b[index]);
}

// Field-by-field validation of one cached tx: a malformed tx is dropped
// individually, never voiding the chain (same rule as the balance cache's
// per-entry validation). timestamp is null when unknown (adapters/types).
function normalizeCachedHistoryTx(value: unknown): AdapterTx | null {
  if (!isRecord(value)) return null;
  if (typeof value.hash !== 'string' || value.hash === '' || value.hash.length > 256) return null;
  if (
    typeof value.chain !== 'string' ||
    !(ALL_CHAIN_IDS as readonly string[]).includes(value.chain)
  ) return null;
  if (!isCachedAmount(value.amountBaseUnits)) return null;
  if (value.direction !== 'in' && value.direction !== 'out' && value.direction !== 'self') return null;
  if (
    value.timestamp !== null &&
    (typeof value.timestamp !== 'number' ||
      !Number.isFinite(value.timestamp) ||
      value.timestamp <= 0 ||
      value.timestamp > Date.now() + 86_400_000)
  ) return null;
  if (value.status !== 'confirmed' && value.status !== 'pending' && value.status !== 'failed') return null;
  return {
    hash: value.hash,
    chain: value.chain as ChainId,
    networkId:
      typeof value.networkId === 'string' && value.networkId.length <= 128
        ? value.networkId
        : '',
    direction: value.direction,
    amountBaseUnits: value.amountBaseUnits,
    counterparty:
      (typeof value.counterparty === 'string' && value.counterparty.length <= 256) ||
      value.counterparty === null
        ? value.counterparty
        : null,
    timestamp: value.timestamp,
    status: value.status,
    explorerUrl:
      (typeof value.explorerUrl === 'string' && value.explorerUrl.length <= 2_048) ||
      value.explorerUrl === null
        ? value.explorerUrl
        : null,
    // Iter43: decimals outside integer 0-255 make the amount
    // formatter throw in TxRow; an unbounded symbol bloats
    // the row. Either drops the token info, never the row.
    ...(isRecord(value.token) &&
    typeof value.token.symbol === 'string' &&
    value.token.symbol !== '' &&
    value.token.symbol.length <= 64 &&
    typeof value.token.decimals === 'number' &&
    Number.isSafeInteger(value.token.decimals) &&
    value.token.decimals >= 0 &&
    value.token.decimals <= 255
      ? { token: { symbol: value.token.symbol, decimals: value.token.decimals } }
      : {}),
  };
}

function readCachedHistory(): Partial<Record<ChainId, CachedHistory>> {
  try {
    if (typeof window === 'undefined') return {};
    const raw = window.localStorage.getItem(HISTORY_CACHE_KEY);
    // Largest legitimate record: 95 chains x 100 stored txs.
    if (raw === null || raw.length > 8_000_000) return {};
    const parsed: unknown = JSON.parse(raw);
    if (!isRecord(parsed) || parsed.version !== 1 || !isRecord(parsed.history)) return {};
    const out: Partial<Record<ChainId, CachedHistory>> = {};
    for (const chain of ALL_CHAIN_IDS) {
      const entry: unknown = parsed.history[chain];
      if (!isRecord(entry)) continue;
      if (!isStoredAddress(entry.address)) continue;
      if (entry.status !== 'loaded' && entry.status !== 'empty') continue;
      if (!Array.isArray(entry.txs)) continue;
      if (!isPlausibleFetchedAtMs(entry.fetchedAtMs)) continue;
      const txs: AdapterTx[] = [];
      // Iter43: bound before normalising — stored rows are
      // capped at HISTORY_MAX_LIMIT, so a longer array is
      // corruption and must not be walked whole on load.
      for (const tx of (entry.txs as unknown[]).slice(0, HISTORY_MAX_LIMIT)) {
        const normalized = normalizeCachedHistoryTx(tx);
        if (normalized !== null) txs.push(normalized);
      }
      // Stored txs are capped at 100 per chain (HISTORY_MAX_LIMIT);
      // an 'empty' row holds no txs by construction.
      // W-03: entries written before discovery carry no `addresses`
      // list — they were fetched for the main address alone, so that
      // is the set they cover.
      const storedAddresses: unknown = entry.addresses;
      const addresses = Array.isArray(storedAddresses)
        ? storedAddresses.slice(0, 32).filter(
            (candidate): candidate is string =>
              typeof candidate === 'string' && isStoredAddress(candidate),
          )
        : [];
      out[chain] = {
        address: entry.address,
        status: entry.status,
        txs:
          entry.status === 'empty' ? [] : txs.slice(0, HISTORY_MAX_LIMIT),
        fetchedAtMs: entry.fetchedAtMs,
        addresses: addresses.length > 0 ? addresses : [entry.address],
        // Rows written before the mode tag carry no `mode`; they
        // default to mainnet. A devnet-written row misread as mainnet
        // is bounded by the 10-minute TTL and labelled stale until
        // the next fetch replaces it.
        mode: entry.mode === 'devnet' ? 'devnet' : 'mainnet',
      };
    }
    return out;
  } catch {
    return {};
  }
}

function saveCachedHistory(entries: Partial<Record<ChainId, CachedHistory>>): void {
  try {
    if (typeof window === 'undefined') return;
    // Iter22: no vault, no wallet cache (see delete leftovers).
    if (!vault.hasVault()) return;
    window.localStorage.setItem(
      HISTORY_CACHE_KEY,
      JSON.stringify({ version: 1, history: entries }),
    );
  } catch {
    // Cache writes are best-effort.
  }
}

// --- Lane W: last-good token-balances cache (see TOKEN_BALANCE_CACHE_KEY) ---
interface CachedTokenBalance {
  address: string;
  status: 'available' | 'zero';
  value: string;
  fetchedAtMs: number;
}

function readCachedTokenBalances(): Partial<Record<string, CachedTokenBalance>> {
  try {
    if (typeof window === 'undefined') return {};
    const raw = window.localStorage.getItem(TOKEN_BALANCE_CACHE_KEY);
    if (raw === null || raw.length > 1_000_000) return {};
    const parsed: unknown = JSON.parse(raw);
    if (!isRecord(parsed) || parsed.version !== 1 || !isRecord(parsed.tokenBalances)) return {};
    const out: Partial<Record<string, CachedTokenBalance>> = {};
    // Iter43: bound the key walk like the history rows.
    for (const key of Object.keys(parsed.tokenBalances).slice(0, 1_000)) {
      if (key.length > 512) continue;
      const entry: unknown = parsed.tokenBalances[key];
      if (!isRecord(entry)) continue;
      // The key is `${chain}:${contract}` (tokenKey, lowercased
      // contract): the chain part must be a registry chain and the
      // contract part non-empty, or the entry cannot belong to any
      // token this build knows. The contract is taken as everything
      // after the first ':' — a TON jetton address in raw form
      // ("0:<hash>") carries its own colon.
      const chain = key.split(':')[0] ?? '';
      const contract = key.slice(chain.length + 1);
      if (chain === '' || contract === '') continue;
      if (!(ALL_CHAIN_IDS as readonly string[]).includes(chain)) continue;
      if (!isStoredAddress(entry.address)) continue;
      if (entry.status !== 'available' && entry.status !== 'zero') continue;
      if (!isCachedAmount(entry.value)) continue;
      if (!isPlausibleFetchedAtMs(entry.fetchedAtMs)) continue;
      out[key] = {
        address: entry.address,
        status: entry.status,
        value: entry.value,
        fetchedAtMs: entry.fetchedAtMs,
      };
    }
    return out;
  } catch {
    return {};
  }
}

function saveCachedTokenBalances(entries: Partial<Record<string, CachedTokenBalance>>): void {
  try {
    if (typeof window === 'undefined') return;
    // Iter22: no vault, no wallet cache (see delete leftovers).
    if (!vault.hasVault()) return;
    window.localStorage.setItem(
      TOKEN_BALANCE_CACHE_KEY,
      JSON.stringify({ version: 1, tokenBalances: entries }),
    );
  } catch {
    // Cache writes are best-effort.
  }
}

// Boot state: rehydrated public vault addresses (if any) plus last-good
// cached balances for those same addresses, labelled stale. Anything
// without a fresh-enough cached value starts at 'loading' — but only when
// a fetch is actually about to run (Safe's rule: the error/empty state
// must never be a placeholder before the first attempt, and equally a
// loading state must never stand in when no fetch can run at all). With
// no persisted addresses and no stored xpubs, nothing can ever load, so
// balances/history start at unavailable/no-address immediately — the
// no-vault first paint keeps showing 'Balance unavailable', not a
// skeleton that never resolves.
function initialWalletState(): WalletState {
  // A locked boot never rehydrates persisted addresses into state.
  // TEMPORARY devnet mode: a reload while devnet is on boots into
  // devnet, reading the devnet record — never the mainnet one.
  const persisted =
    computeBootVaultState() === 'unlocked'
      ? readPersistedVaultAddresses(
          readDevnetEnabled() ? VAULT_ADDRESSES_KEY_DEVNET : VAULT_ADDRESSES_KEY,
        )
      : null;
  const bootVaultState = computeBootVaultState();
  const stored = readStored();
  const hasPersistedAddress =
    persisted !== null
    && ALL_CHAIN_IDS.some((chain) => persisted.addresses[chain].length > 0);
  const hasStoredXpub = ALL_CHAIN_IDS.some((chain) => {
    const entry: unknown = stored[chain];
    return isRecord(entry) && typeof entry.xpub === 'string' && entry.xpub.trim() !== '';
  });
  const mayFetch = hasPersistedAddress || hasStoredXpub;
  const cached = readCachedBalances();
  const now = Date.now();
  const balances = mayFetch ? initialBalances() : clearedBalances();
  // Lane 3C: same last-good rehydration for history — a fresh,
  // address-matching row renders at once as stale, so Activity's first
  // content is instant and the boot refresh only fetches what the cache
  // does not cover.
  const history = mayFetch ? initialHistory() : clearedHistory();
  const cachedHistory = readCachedHistory();
  if (persisted !== null) {
    // W-03: the boot owned set per chain (main + discovered receive
    // addresses), so cached history is only restored for the set it
    // was fetched for — a rotation that outran the last fetch must not
    // hide behind a fresh cache row for fewer addresses. Same
    // mainnet-only rule as the state below: a devnet boot does not read
    // the persisted mainnet record.
    const bootDiscovered = !readDevnetEnabled()
      ? readDiscoveredReceive(persisted.account, persisted.index)
      : {};
    // Balances-cache cross-mode leak (follow-ups): only rows fetched
    // in the boot mode rehydrate — a mainnet row must never render
    // inside test mode (and vice versa). Same rule as history (L-07).
    const bootMode: HistoryCacheMode = readDevnetEnabled()
      ? 'devnet'
      : 'mainnet';
    for (const chain of ALL_CHAIN_IDS) {
      const address = persisted.addresses[chain][0];
      const entry = cached[chain];
      if (address === undefined || entry === undefined) continue;
      if (entry.address !== address) continue;
      if (entry.mode !== bootMode) continue;
      if (now - entry.fetchedAtMs > BALANCE_CACHE_MAX_AGE_MS) continue;
      balances[chain] = {
        status: entry.status,
        value: entry.value,
        stale: true,
        fetchedAtMs: entry.fetchedAtMs,
        source: entry.source,
      };
    }
    // L-07: only rows fetched in the boot mode rehydrate — a
    // mainnet row must never render inside test mode (and vice versa).
    for (const chain of ALL_CHAIN_IDS) {
      const address = persisted.addresses[chain][0];
      const entry = cachedHistory[chain];
      if (address === undefined || entry === undefined) continue;
      if (entry.address !== address) continue;
      if (entry.mode !== bootMode) continue;
      if (now - entry.fetchedAtMs > HISTORY_CACHE_MAX_AGE_MS) continue;
      const bootOwned = [
        address,
        ...(bootDiscovered[chain] ?? []).map((discovered) => discovered.address),
      ];
      if (!sameAddressList(entry.addresses, bootOwned)) continue;
      history[chain] = {
        status: entry.status,
        txs: entry.txs,
        stale: true,
        fetchedAtMs: entry.fetchedAtMs,
      };
    }
  }
  // Lane W: same last-good rehydration for token balances — a fresh,
  // address-matching entry renders at once as stale, so the token rows
  // are instant on a repeat open and the screen-driven refresh only
  // replaces them. Never in devnet mode: token reads are mainnet reads,
  // so a cached mainnet value must never render inside test mode (the
  // refresh itself resolves devnet-no-tokens — see refreshTokenBalances).
  const tokenBalances: Record<string, BalanceState> = {};
  if (persisted !== null && !readDevnetEnabled()) {
    const cachedTokens = readCachedTokenBalances();
    const bootTokens = [...DEFAULT_TOKENS, ...readCustomTokens()];
    for (const token of bootTokens) {
      const address = persisted.addresses[token.chain][0];
      if (address === undefined) continue;
      const key = tokenKeyOf(token);
      const entry = cachedTokens[key];
      if (entry === undefined) continue;
      if (entry.address !== address) continue;
      if (now - entry.fetchedAtMs > TOKEN_BALANCE_CACHE_MAX_AGE_MS) continue;
      tokenBalances[key] = {
        status: entry.status,
        value: entry.value,
        stale: true,
        fetchedAtMs: entry.fetchedAtMs,
      };
    }
  }
  return {
    xpubs: perChain<WatchOnlyWallet | null>(() => null),
    addresses: perChain<DerivedAddress[]>(() => []),
    uiState: perChain<UiState>(() => 'empty'),
    errors: perChain<string | null>(() => null),
    vaultState: computeBootVaultState(),
    vaultHasPassword: vault.vaultHasPassword(),
    vaultAccount: persisted === null
      ? { account: 0, index: 0 }
      : { account: persisted.account, index: persisted.index },
    vaultAccounts: syncedVaultAccounts(),
    vaultAccountNames: syncedVaultAccountNames(),
    vaultPassphraseNeeded: computePassphraseNeeded(bootVaultState),
    receiveIndices: readReceiveIndices(),
    receiveAddresses: perChain<string | null>(() => null),
    // W-03: discovered addresses are rehydrated with the vault
    // addresses on an unlocked boot (persisted is null when locked, so
    // a locked boot starts with none — like vaultAddresses above).
    // The record is mainnet-only: a devnet boot does not read it (a
    // devnet BTC/TON address differs from its mainnet form); the
    // rotated addresses are re-derived in memory on unlock instead.
    discoveredReceiveAddresses: (() => {
      const out = perChain<DiscoveredReceiveAddress[]>(() => []);
      if (persisted !== null && !readDevnetEnabled()) {
        const stored = readDiscoveredReceive(persisted.account, persisted.index);
        for (const chain of ALL_CHAIN_IDS) {
          if (stored[chain] !== undefined) out[chain] = stored[chain] as DiscoveredReceiveAddress[];
        }
      }
      return out;
    })(),
    vaultAddresses: persisted === null
      ? perChain<string[]>(() => [])
      : persisted.addresses,
    vaultProfileIds: null,
    balances,
    watchBalances: clearedBalances(),
    history,
    tokenBalances,
    watchTokenBalances: {},
    tokenBalancesSettled: false,
    balancesUpdatedAtMs: null,
    // Phase 8: the fresh-vault chain default comes from this build's
    // template (e.g. Ethereum only for the minimal starter); a stored
    // list still wins over it (see readEnabledChains). Null means the
    // template did not narrow anything, so the curated default stands.
    // Either way the result is clamped to the template allowlist, so
    // a vault imported from a wider build cannot widen this one; a
    // stored list that contributes no allowed chain falls back to this
    // template's default, never to an empty wallet.
    enabledChains: (() => {
      const read = readEnabledChains(
        undefined,
        templateDefaultChains() ?? DEFAULT_ENABLED_CHAINS,
      );
      const clamped = filterAllowedChains(read, { emptyMeansUnchanged: false });
      // DEFAULT_ENABLED_CHAINS is readonly; the state field is mutable.
      return clamped.length > 0
        ? clamped
        : [...(templateDefaultChains() ?? DEFAULT_ENABLED_CHAINS)];
    })(),
    customTokens: readCustomTokens(),
    hydrating: true,
  };
}

/**
 * Balance state from a fetched base-units value: exactly '0' is a
 * zero balance, anything else is available. Shared by refreshBalances
 * and refreshTokenBalances.
 */
function balanceStateFromValue(valueBaseUnits: string, fetchedAtMs: number): BalanceState {
  return valueBaseUnits === '0'
    ? { status: 'zero', value: '0', fetchedAtMs }
    : { status: 'available', value: valueBaseUnits, fetchedAtMs };
}

export function WalletProvider({ children }: { children: ReactNode }) {
  // No state or refs may hold a mnemonic, seed, private key, private extended key,
  // vault key or data key. Only validated public watch-only wallets enter state.
  // vaultAddresses are public addresses derived from the vault; they are safe here.
  const [state, setState] = useState<WalletState>(() => initialWalletState());
  // Deep Audit 2 follow-up (B-F3): a fresh wallet's headline address is
  // Ethereum. The 'btc' default defeated the B-F3 Ethereum rule in Send
  // (Send prefers the context selection when the wallet has that chain,
  // so the Ethereum branch never fired for a fresh vault). Ethereum
  // leads until the user looks at another chain.
  const [selectedChain, setSelectedChain] = useState<ChainId>('eth');
  const [hydrated, setHydrated] = useState(false);

  const [autoLockEnabled, setAutoLockEnabledState] = useState<boolean>(() => readAutoLockEnabled());
  const [autoLockMinutes, setAutoLockMinutesState] = useState<number>(() => readAutoLockMinutes());
  // TEMPORARY devnet mode (mirrors autoLockEnabled). The ref lets the
  // refresh callbacks see the new mode synchronously, before React
  // re-renders with the new state value.
  const [devnetEnabled, setDevnetEnabledState] = useState<boolean>(() => readDevnetEnabled());
  const devnetEnabledRef = useRef(devnetEnabled);
  const current = useRef(state);
  const additions = useRef(perChain(() => 0));
  const changed = useRef(perChain(() => false));
  const derivations = useRef(perChain(() => 0));
  const vaultDerivations = useRef(0);
  // Lane D (FIX-ALL): receive-address derivations have their own
  // generation. They used to share vaultDerivations with
  // refreshVaultAccounts, so when both ran concurrently the first
  // finisher's result was discarded as stale by the second one's
  // increment. lockVault bumps both (a lock invalidates either kind).
  const receiveDerivations = useRef(0);
  const balanceRequests = useRef(perChain(() => 0));
  const historyRequests = useRef(perChain(() => 0));
  // M-26: epoch ms of the last failed history fetch per chain (0 =
  // no failure on record). Automatic refreshes skip a failed chain
  // until HISTORY_FAILURE_COOLDOWN_MS passes; a success clears it.
  const historyFailedAtMs = useRef(perChain(() => 0));
  // Per-token request generations (same stale-write guard as the
  // per-chain counters above, keyed by tokenKey).
  const tokenBalanceRequests = useRef<Record<string, number>>({});
  // Phase 7 (7B-3, mount-fetch freshness guard): the last completed
  // balance / token pass, and the pass currently in flight, per
  // refresher. A non-forced refresh joins the in-flight pass when
  // the addresses are unchanged, and skips entirely when the last
  // pass for the same fingerprint finished within
  // BALANCE_REFRESH_FRESHNESS_MS with no chain in 'error'. The
  // fingerprint is the full input set of a pass (see
  // balanceFingerprint / tokenBalanceFingerprint below); a change
  // to it re-runs the pass, so an import, a chain re-enable or an
  // added token is never swallowed by the guard.
  const balancePassInFlight = useRef<{
    promise: Promise<void>;
    fingerprint: string;
  } | null>(null);
  const balancePassLast = useRef<{
    atMs: number;
    fingerprint: string;
    hadFailure: boolean;
  } | null>(null);
  const tokenPassInFlight = useRef<{
    promise: Promise<void>;
    fingerprint: string;
  } | null>(null);
  const tokenPassLast = useRef<{
    atMs: number;
    fingerprint: string;
    hadFailure: boolean;
  } | null>(null);
  // Lane D (devnet residuals): the in-flight history pass, mirroring
  // balancePassInFlight / tokenPassInFlight above. History had none:
  // two concurrent refreshHistory calls (a detail mount's forced pass
  // landing while the previous screen's was still running, or two
  // mounts in quick succession) each fired a full pass, so one
  // 429ing indexer was hit 3x per pass — 6 identical Sepolia txlist
  // requests in ~5 s on a single Scroll-detail mount, measured live.
  // The `force` flag is kept so a forced caller never joins a
  // background pass that skips fresh-cached chains.
  const historyPassInFlight = useRef<{
    promise: Promise<void>;
    fingerprint: string;
    force: boolean;
    // Lane B (history lag): the scope of the in-flight pass, if any.
    // The dedup below only joins a pass that covers the caller scope.
    chains: ChainId[] | undefined;
  } | null>(null);
  // A-F13 (Deep Audit 2 follow-up): the rate-limit brake, shared by
  // the native and token balance passes (not history — history has
  // its own M-26 failure cooldown). `hits` counts rate-limited
  // outcomes inside the current window; at BALANCE_RATE_LIMIT_HITS
  // the brake opens until `brakeUntilMs`, and every balance/token
  // fetch started inside it resolves as 'rate-limited' with no
  // network call. Plain refs (not state): the brake is read on the
  // fetch path, never rendered.
  const balanceRateLimitRef = useRef({
    hits: 0,
    windowStartMs: 0,
    brakeUntilMs: 0,
  });
  // A-F13: record one rate-limited outcome (call with the raw adapter
  // result's reason, only when isRateLimitReason says so). A chain
  // whose retries all 429 produces one outcome, not three — the
  // caller stores the final result — so the threshold counts chains,
  // not attempts.
  const noteBalanceRateLimit = useCallback((): void => {
    const now = Date.now();
    const brake = balanceRateLimitRef.current;
    if (now - brake.windowStartMs > BALANCE_RATE_LIMIT_WINDOW_MS) {
      brake.hits = 1;
      brake.windowStartMs = now;
    } else {
      brake.hits += 1;
    }
    if (brake.hits >= BALANCE_RATE_LIMIT_HITS) {
      brake.brakeUntilMs = now + BALANCE_RATE_LIMIT_BRAKE_MS;
    }
  }, []);
  // A-F13: whether a balance/token fetch started now must short-circuit.
  const balanceBrakeActive = useCallback((): boolean =>
    Date.now() < balanceRateLimitRef.current.brakeUntilMs,
  []);
  // A-F13: timestamp of the last balance / token pass that had any
  // failure. A fresh-cache skip only engages for a row written
  // AFTER it — otherwise a failed pass would leave the next pass
  // serving the pre-failure rows and the failure would never
  // re-fetch. Pass-level, like the freshness guard: a failed pass
  // re-runs whole (the streaming test's "a failed pass re-runs"),
  // so one chain's failure re-verifies its siblings once too. A
  // later clean pass re-writes the rows with newer timestamps and
  // the skip engages again. Plain refs (not state): the skip is
  // read on the fetch path, never rendered.
  const balanceFailedPassAt = useRef(0);
  const tokenFailedPassAt = useRef(0);
  // Shared refresh limiter (see createRefreshLimiter): one instance
  // caps balances + token balances together at 4 concurrent network
  // calls, so the refreshers can never re-form the burst. History has
  // its own 2-slot limiter (Lane 3C) and never takes a balance slot.
  const refreshLimiter = useRef(createRefreshLimiter(REFRESH_CONCURRENCY_LIMIT));
  const historyLimiter = useRef(createRefreshLimiter(HISTORY_CONCURRENCY_LIMIT));
  // Audit W-15: the history window (transactions per chain). The ref
  // is what refreshHistory reads, so a widened window survives the
  // background poll; the state mirrors it for the Activity screen's
  // "Load more" visibility (a full page means there may be more).
  const historyLimitRef = useRef(HISTORY_PAGE_SIZE);
  const [historyLimit, setHistoryLimit] = useState(HISTORY_PAGE_SIZE);
  const lifetime = useRef(0);

  // Refs serialise commands and prevent stale asynchronous results being applied.
  const update = useCallback((change: (previous: WalletState) => WalletState) => {
    const next = change(current.current);
    current.current = next;
    setState(next);
  }, []);

  const setChain = useCallback((
    chain: ChainId, uiState: UiState, addresses: DerivedAddress[] = [], error: string | null = null,
  ) => {
    update(previous => ({
      ...previous,
      addresses: { ...previous.addresses, [chain]: addresses },
      uiState: { ...previous.uiState, [chain]: uiState },
      errors: { ...previous.errors, [chain]: error },
    }));
  }, [update]);

  const refreshChain = useCallback(async (chain: ChainId) => {
    const request = ++derivations.current[chain];
    const wallet = current.current.xpubs[chain];
    if (!wallet) {
      setChain(chain, 'empty');
      return;
    }
    // Balance-loading fix (2026-12-08): re-derivation keeps the
    // chain's previous addresses while it runs. The old clear raced
    // the balance pass — the asset-detail mount effect fires
    // refreshChain and refreshBalances together, and the pass read
    // the cleared list and resolved the chain to
    // 'unavailable'/'no-address' with no fetch, so every detail page
    // showed "Balance unavailable" for ~45 s (until the poll tick),
    // on funded chains too. Re-derivation of the same xpub yields
    // the same addresses, so keeping them is the last-good rule, not
    // stale data. A failed derivation still clears below (setChain
    // 'error', []), and a removed wallet still empties above
    // (setChain 'empty').
    setChain(chain, 'loading', current.current.addresses[chain] ?? []);
    try {
      const { deriveAddresses } = await import('../engine/boundary');
      const addresses = await deriveAddresses(chain, wallet.xpub, wallet.derivedCount);
      if (request !== derivations.current[chain]) return;
      setChain(chain, 'ready', addresses.map((address, index) => ({ chain, index, address })));
    } catch (error: unknown) {
      if (request === derivations.current[chain]) {
        setChain(chain, 'error', [], messageOf(error));
      }
    }
  }, [setChain]);

  const putWallet = useCallback((chain: ChainId, wallet: WatchOnlyWallet | null) => {
    update(previous => ({ ...previous, xpubs: { ...previous.xpubs, [chain]: wallet } }));
    return refreshChain(chain);
  }, [refreshChain, update]);


  // Balances and history come from the Phase 2 adapters, gated on the
  // capability registry: a chain is readable only when its balance/history
  // capability is verified (availableFor). A failed fetch is reported as
  // unavailable/error, never as zero. Lane G, Phase 3 (Safe's
  // [data|undefined, error|undefined, loading] triple + RTK Query's
  // currentData rule): a refetch keeps the last good value visible
  // (refreshing) instead of replacing it with loading, and a failed
  // refetch keeps it labelled stale — an error state appears only when no
  // data exists at all. Transient failures retry boundedly (see
  // fetchWithRetry); the last good value is cached for the next boot.
  /**
   * Shared adapter-resolution prologue for the refresh callbacks:
   * load the mainnet or devnet adapters for the current mode and a
   * resolver that picks the right one per chain at call time.
   */
  const loadAdapters = useCallback(async () => {
    const adapters = devnetEnabledRef.current
      ? await ensureDevnetAdapters()
      : await ensureAdapters();
    const resolveAdapter = (chain: ChainId) =>
      devnetEnabledRef.current
        ? adapters.getDevnetAdapter(chain)
        : adapters.getAdapter(chain);
    return { adapters, resolveAdapter };
  }, []);

  // H3: candidate probes share the refresh limiters — a batched
  // payment creation probing 26 chains must not re-form the
  // request burst the limiters exist to prevent.
  const probeCandidate = useCallback(
    async (
      adapter: ReturnType<
        Awaited<ReturnType<typeof loadAdapters>>['resolveAdapter']
      >,
      address: string,
    ) =>
      probeCandidateAddress(
        adapter === null || adapter === undefined
          ? adapter
          : {
              getBalance: (candidate: string) =>
                refreshLimiter.current.run(() => adapter.getBalance(candidate)),
              getHistory: (candidate: string, limit: number) =>
                historyLimiter.current.run(() =>
                  adapter.getHistory(candidate, limit),
                ),
            },
        address,
      ),
    [loadAdapters],
  );

  // W-03 (receive discovery): every owned address a read must cover —
  // the main address (index 0) plus each discovered receive address
  // (index 1 and up). With a vault, the main address is the vault's;
  // without one, the watched address is the only owner address and the
  // discovered list is empty, so the reads below behave exactly as
  // before. The watched address beside a vault is never added here:
  // it has its own watchBalances / watchTokenBalances path.
  const ownerAddressesFor = useCallback((chain: ChainId): Array<{ index: number; address: string }> => {
    const main =
      current.current.vaultAddresses[chain][0] ??
      current.current.addresses[chain][0]?.address;
    return ownerReceiveAddresses(
      main,
      current.current.discoveredReceiveAddresses[chain],
    );
  }, []);

  // W-03: the HD receive index of an owned address on a chain — 0 for
  // the main address, the discovered index for a rotated / scanned
  // address, null when the address is not one of this wallet's
  // receiving addresses.
  const receiveIndexForAddress = useCallback((chain: ChainId, address: string): number | null => {
    const main = current.current.vaultAddresses[chain][0];
    if (main !== undefined && main !== '' && main === address) return 0;
    const found = (current.current.discoveredReceiveAddresses[chain] ?? [])
      .find((entry) => entry.address === address);
    return found === undefined ? null : found.index;
  }, []);

  // Phase 7 (7B-3, mount-fetch freshness guard): the fingerprint is
  // the full input set of a balance pass — every address a pass reads
  // (vault + watched + discovered receive) and the devnet flag that
  // selects the adapter set. The token pass adds the enabled-chain
  // set and the token list (a token is only read when its chain is
  // enabled). The maps are built in registry order, so the string is
  // stable for unchanged inputs. A pass is fresh only for the exact
  // fingerprint it ran with.
  const balanceFingerprint = useCallback((): string => JSON.stringify({
    v: current.current.vaultAddresses,
    a: current.current.addresses,
    d: current.current.discoveredReceiveAddresses,
    n: devnetEnabledRef.current,
  }), []);

  const tokenBalanceFingerprint = useCallback((): string => JSON.stringify({
    v: current.current.vaultAddresses,
    a: current.current.addresses,
    d: current.current.discoveredReceiveAddresses,
    n: devnetEnabledRef.current,
    e: current.current.enabledChains,
    t: [...DEFAULT_TOKENS, ...current.current.customTokens].map((token) => tokenKeyOf(token)),
  }), []);

  // Lane D (devnet residuals): the history pass's input set — the
  // same address set + devnet flag as the balance fingerprint, plus
  // the history window (loadMoreHistory widens it, so a widened pass
  // must not join a narrow one in flight).
  const historyFingerprint = useCallback((): string => JSON.stringify({
    v: current.current.vaultAddresses,
    a: current.current.addresses,
    d: current.current.discoveredReceiveAddresses,
    n: devnetEnabledRef.current,
    l: historyLimitRef.current,
  }), []);

  // Phase 7 (7B-3): the unguarded pass. The guarded entry point is
  // refreshBalances below; internal callers (boot, import, unlock,
  // chain enable) all go through it, and the fingerprint they ran
  // with is stamped on completion (see the two stamp sites).
  // A-F13: `force` bypasses the fresh-cache skip below (Refresh /
  // Retry buttons, a confirmed swap) — a forced pass re-fetches
  // every fetchable chain even when its cache row is minutes fresh.
  const runRefreshBalances = useCallback(async (fingerprint: string, force = false, bypassRateLimitBrake = false) => {
    // Lane PERF: do not load the adapters chunk when no chain can fetch.
    // loadAdapters() pulls in the ~294 KB adapters chunk (viem + all
    // adapters); the old code called it before any per-chain check, so
    // a refresh with no fetchable chain - no verified adapter plus an
    // address - downloaded the chunk only to resolve every chain to
    // 'unavailable' with zero network calls. The check below mirrors
    // the per-chain gate exactly (verified capability + a real address),
    // so the early return resolves every chain the same way the full
    // path would have, without the chunk.
    const addressFor = (chain: ChainId): string | undefined =>
      current.current.vaultAddresses[chain][0] ??
      current.current.addresses[chain][0]?.address;
    const canFetch = ALL_CHAIN_IDS.some(
      (chain) => availableFor('balance').includes(chain) && Boolean(addressFor(chain)),
    );
    if (!canFetch) {
      const startMerge: Partial<Record<ChainId, BalanceState>> = {};
      for (const chain of ALL_CHAIN_IDS) {
        startMerge[chain] = !availableFor('balance').includes(chain)
          ? { status: 'unavailable', reason: 'no-adapter' }
          : { status: 'unavailable', reason: 'no-address' };
      }
      const watchStartMerge: Partial<Record<ChainId, BalanceState>> = {};
      for (const chain of ALL_CHAIN_IDS) {
        watchStartMerge[chain] = { status: 'unavailable', reason: 'no-address' };
      }
      update(previous => ({
        ...previous,
        balances: { ...previous.balances, ...startMerge },
        watchBalances: { ...previous.watchBalances, ...watchStartMerge },
      }));
      // Phase 7 (7B-3): a no-fetch pass still completes — stamp it
      // (no chain can fail when nothing was fetched), so a mount tick
      // seconds later does not repeat the same empty resolution.
      balancePassLast.current = { atMs: Date.now(), fingerprint, hadFailure: false };
      return;
    }
    const { resolveAdapter } = await loadAdapters();
    // A-F13: the persisted last-good cache, read once per pass. A
    // chain whose row is fresh for the same main address and mode
    // resolves from it with no network call (see the per-chain skip
    // in the map below) — this is what a repeat load was missing:
    // boot rehydrates the rows into state, but the pass re-fetched
    // every chain anyway.
    const cachedBalances = readCachedBalances();
    const currentMode: HistoryCacheMode = devnetEnabledRef.current
      ? 'devnet'
      : 'mainnet';
    // A-F13: the second wave's gate. Enabled chains fetch at once
    // (wave 1); the rest wait until wave 1 settles or
    // BALANCE_WAVE_2_DELAY_MS passes, whichever is first — the
    // release below resolves the gate. The gate is awaited inside
    // each wave-2 task before it takes a limiter slot, so no wave-2
    // fetch starts early. When wave 1 is empty the gate resolves at
    // once (see the release below).
    let resolveWave2: () => void = () => {};
    const wave2Gate = new Promise<void>((resolve) => {
      resolveWave2 = resolve;
    });
    const wave1Tasks: Array<Promise<void>> = [];
    // Every chain in the registry resolves out of the initial 'loading'
    // state here — not just the four balance chains — so no chain is left
    // showing a first-load skeleton forever. Chains without a verified
    // balance adapter resolve to unavailable/no-adapter below.
    //
    // Lane PERF + Lane 3A: batch the state writes. The old code called
    // update() once per chain at start (loading/refreshing) and once per
    // chain as each fetch landed - up to ~44 provider updates per
    // refresh, each re-rendering every consumer (all 44 dashboard rows).
    // Lane PERF collapsed that to two updates (start states + one merge
    // after allSettled), but the single merge held a fast chain's
    // balance until the slowest chain settled. Lane 3A keeps the
    // batching in spirit - landings coalesce into one update per
    // trailing window (BALANCE_STREAM_MERGE_WINDOW_MS) instead of one
    // per chain - without the all-settle wait. The per-chain request
    // counters still guard every write: a result merges only if its
    // chain's counter has not moved on since the fetch started.
    const requests: Partial<Record<ChainId, number>> = {};
    const startMerge: Partial<Record<ChainId, BalanceState>> = {};
    const results: Partial<Record<ChainId, BalanceState>> = {};
    // Phase 7 (7B-3): whether any chain's fetch ended in an adapter
    // 'error' this pass. Read from the raw adapter result in
    // storeResult below, not from the stored state: a chain with a
    // last-good value stores stale-available on failure, so the
    // stored state alone cannot tell a failed pass from a clean one.
    // A failed pass is never fresh (the next mount tick re-runs it).
    let hadFailure = false;
    // Lane E (G9): whether at least one balance actually landed
    // fresh this pass (an adapter 'ok', vault or watch side), and
    // the newest fresh-cache row a skip resolved from. The
    // "Balances updated HH:MM" stamp advances only on a fresh
    // landing — a pass where every fetch failed keeps the last
    // real update time instead of claiming an update. A pass that
    // only skipped fresh cache rows stamps their fetch time, never
    // now, so the stamp never overclaims their age.
    let landedFresh = false;
    let skippedFreshAtMs: number | null = null;
    // Watch-only display programme (2026-11-28): the second fetch per
    // chain — a watched address's own balance, read alongside the
    // vault's through the same limiter + bounded retry. Only when a
    // vault address exists AND a watched address exists that differs
    // from it; with no vault, `balances` already IS the watched value.
    const watchStartMerge: Partial<Record<ChainId, BalanceState>> = {};
    const watchResults: Partial<Record<ChainId, BalanceState>> = {};
    // Lane 3A: stream results per chain as they land (see
    // BALANCE_STREAM_MERGE_WINDOW_MS). `results` / `watchResults`
    // accumulate per-chain outcomes; `merged` tracks which chains a
    // flush already carried to state, so each flush merges only new
    // landings. The final all-settled merge below reuses the same
    // collector as a backstop, so a result is never lost when the
    // trailing window does not fire (timers paused, tab hidden).
    const merged: Partial<Record<ChainId, boolean>> = {};
    const mergedWatch: Partial<Record<ChainId, boolean>> = {};
    let streamTimer: ReturnType<typeof setTimeout> | undefined;
    const collectFresh = (
      source: Partial<Record<ChainId, BalanceState>>,
      seen: Partial<Record<ChainId, boolean>>,
      out: Partial<Record<ChainId, BalanceState>>,
    ): void => {
      for (const chain of ALL_CHAIN_IDS) {
        if (balanceRequests.current[chain] !== requests[chain]) continue;
        if (seen[chain] === true) continue;
        const result = source[chain];
        if (result === undefined) continue;
        seen[chain] = true;
        out[chain] = result;
      }
    };
    const flushStream = (): void => {
      streamTimer = undefined;
      const freshResults: Partial<Record<ChainId, BalanceState>> = {};
      const freshWatchResults: Partial<Record<ChainId, BalanceState>> = {};
      collectFresh(results, merged, freshResults);
      collectFresh(watchResults, mergedWatch, freshWatchResults);
      if (
        Object.keys(freshResults).length === 0 &&
        Object.keys(freshWatchResults).length === 0
      ) {
        return;
      }
      // Lane E (G9): a streaming flush advances the stamp only
      // when it carries a balance that landed fresh — a flush of
      // failures (error/unavailable, or last-good marked stale)
      // keeps the previous stamp. A partial-discovery aggregate
      // did land its primary balance, so it counts.
      const flushLandedFresh = [
        ...Object.values(freshResults),
        ...Object.values(freshWatchResults),
      ].some(
        (value) =>
          value !== undefined &&
          (value.status === 'available' || value.status === 'zero') &&
          (value.stale !== true || value.reason === 'partial-discovery'),
      );
      update(previous => ({
        ...previous,
        balances: { ...previous.balances, ...freshResults },
        watchBalances: { ...previous.watchBalances, ...freshWatchResults },
        balancesUpdatedAtMs: flushLandedFresh
          ? Date.now()
          : previous.balancesUpdatedAtMs,
      }));
    };
    const scheduleStreamFlush = (): void => {
      if (streamTimer !== undefined) return;
      streamTimer = setTimeout(flushStream, BALANCE_STREAM_MERGE_WINDOW_MS);
    };
    // One result, shared by the vault and watch tasks and by the
    // first-pass and retry paths: the last-good / stale rules and the
    // vault-only balance cache are identical; only the result map
    // differs. Every stored result schedules a streaming flush.
    const storeResult = (
      result: AdapterResult<AdapterBalance>,
      previous: BalanceState,
      request: number,
      chain: ChainId,
      into: Partial<Record<ChainId, BalanceState>>,
      seen: Partial<Record<ChainId, boolean>>,
      cache: boolean,
      address: string,
    ): void => {
      // A newer refresh owns this chain now; its result must not
      // overwrite the newer run's state (the fetchers check this too
      // before calling, but the late-delivery path re-enters here).
      if (request !== balanceRequests.current[chain]) return;
      // Phase 7 (7B-3): the raw adapter outcome, before the
      // last-good mapping below turns a failure into stale-available.
      if (result.status === 'error') hadFailure = true;
      // A-F13: a rate-limited outcome counts toward the brake — the
      // brake is what stops the next chains re-firing into a
      // provider that is already 429ing. A late (post-timeout)
      // result counts too: the provider is still limiting us. The
      // synthetic braked result below does NOT count: it is the
      // brake's own output, not a new provider signal — counting it
      // would let the brake re-trip itself forever.
      if (
        result.status === 'error'
        && result.reason !== BALANCE_RATE_LIMITED_REASON
        && isRateLimitReason(result.reason)
      ) {
        noteBalanceRateLimit();
      }
      const hasLastGood = previous.status === 'available' || previous.status === 'zero';
      if (result.status === 'ok') {
        landedFresh = true;
        const fetchedAtMs = Date.now();
        // Lane F (FIX-ALL): keep the answering host on the state, so
        // the Networks screen can show which RPC served this balance
        // (result.source is the adapter's answering endpoint — the
        // failover loop reports its own hostname, never the primary).
        const next = {
          ...balanceStateFromValue(result.data.valueBaseUnits, fetchedAtMs),
          source: result.source,
        };
        into[chain] = next;
        if (cache) {
          try {
            const cached = readCachedBalances();
            cached[chain] = {
              address,
              status: next.status === 'zero' ? 'zero' : 'available',
              value: next.value ?? '0',
              fetchedAtMs,
              // Balances-cache cross-mode leak (follow-ups): tag the
              // row with the mode it was fetched in, so a later boot
              // in the other mode ignores it (same as history, L-07).
              mode: devnetEnabledRef.current ? 'devnet' : 'mainnet',
              source: next.source,
            };
            saveCachedBalances(cached);
          } catch {
            // Cache writes are best-effort.
          }
        }
      } else if (hasLastGood) {
        into[chain] = { ...previous, refreshing: false, stale: true, reason: result.reason };
      } else if (result.status === 'unavailable') {
        into[chain] = { status: 'unavailable', reason: result.reason };
      } else {
        into[chain] = { status: 'error', reason: result.reason };
      }
      // A late result (first-pass timeout) overwrites an outcome the
      // stream already flushed, so the merge flag clears — otherwise
      // the collector above would skip the overwrite.
      delete seen[chain];
      scheduleStreamFlush();
    };
    // One fetch, shared by the vault and watch tasks: the last-good /
    // stale rules and the bounded retry are identical; only the result
    // map (and the vault-only balance cache) differ. Lane 3A: the
    // bounded retry runs raced against a short timeout
    // (fetchFirstPass) — a chain that keeps failing, or whose retries
    // run past the timeout, resolves now (error/timeout, or stale
    // when a last-good value exists) instead of holding the hero and
    // the rows, and the 45 s poll retries it. A late result still
    // lands through the stream when it arrives.
    // Lane V (still-open programme, 2026-11-30): the race used to
    // apply only to the first pass in this provider lifetime — but
    // the vault-create flow spends that pass, so the unlock refresh
    // and every poll took the unraced path, where one hung chain
    // holds its slot for the whole bounded retry (~30 s+). Measured
    // in headless Chromium with every external request hanging: the
    // unraced drain settled 0 of 44 rows in 220 s. The race now
    // applies to every pass: on a healthy network no fetch runs past
    // ~3 s so the race never fires (no behaviour change there), and
    // on a dead network each slot frees at the timeout instead of
    // the retry budget. The retry itself still runs to completion in
    // the background (its late result overwrites the timeout), so a
    // 429 is still retried (Lane G) — just not holding the slot.
    const fetchInto = async (
      adapter: ChainAdapter,
      address: string,
      previous: BalanceState,
      request: number,
      chain: ChainId,
      into: Partial<Record<ChainId, BalanceState>>,
      cache: boolean,
    ): Promise<void> => {
      const seen = into === results ? merged : mergedWatch;
      // A-F13: the brake short-circuits before the limiter slot —
      // a braked fetch resolves as 'rate-limited' (last-good goes
      // stale via storeResult) with no network call, so a provider
      // that is already 429ing is not re-fired by every queued chain.
      if (!bypassRateLimitBrake && balanceBrakeActive()) {
        storeResult(
          { status: 'error', reason: BALANCE_RATE_LIMITED_REASON },
          previous,
          request,
          chain,
          into,
          seen,
          cache,
          address,
        );
        return;
      }
      const result = await refreshLimiter.current.run(() =>
        fetchFirstPass(
          () => fetchWithRetry(() => adapter.getBalance(address)),
          (late) => {
            if (request !== balanceRequests.current[chain]) return;
            storeResult(late, previous, request, chain, into, seen, cache, address);
          },
        ),
      );
      if (request !== balanceRequests.current[chain]) return;
      if (result === null) {
        // Timed out: resolve the chain now as an error (or stale,
        // when it holds a last-good value) so the hero and the rows
        // stop waiting on it. The late result overwrites this when
        // it lands.
        storeResult(
          { status: 'error', reason: 'timeout' },
          previous,
          request,
          chain,
          into,
          seen,
          cache,
          address,
        );
        return;
      }
      storeResult(result, previous, request, chain, into, seen, cache, address);
    };
    // W-03 (receive discovery): the vault side of a chain's balance
    // is the SUM over every owned address (main + discovered), not the
    // main address alone. The first-pass race, the bounded retry, the
    // limiter slot and the last-good / stale rules are fetchInto's
    // exactly, applied to the aggregate: the main address's result is
    // the primary — when it fails, the stored state is exactly what a
    // single-address fetch would have stored. A discovered address
    // that fails to read does not hide the main balance: its value is
    // left out of the sum and the stored state is marked stale with
    // reason 'partial-discovery', so the next poll retries it and the
    // UI never presents a partial sum as complete. The balance cache
    // stores the aggregate under the main address (as before, one
    // entry per chain), so a boot rehydrates the total, labelled stale.
    const fetchAggregatedInto = async (
      adapter: ChainAdapter,
      ownerAddresses: Array<{ index: number; address: string }>,
      previous: BalanceState,
      request: number,
      chain: ChainId,
      into: Partial<Record<ChainId, BalanceState>>,
      cache: boolean,
      cacheAddress: string,
    ): Promise<void> => {
      const seen = into === results ? merged : mergedWatch;
      // Set by fetchAll for the result it returns; the first-pass late
      // callback and the race winner share the one fetchAll call, so
      // one flag covers both stores.
      let aggregatePartial = false;
      const fetchAll = async (): Promise<AdapterResult<AdapterBalance>> => {
        // 1C-F05: each address fetch takes its own limiter slot —
        // the old bare Promise.all burst one RPC per owned address
        // (~21 at the gap limit) out of a single slot, past the
        // limiter's stated cap of 4. The aggregate itself holds no
        // slot while it waits, so no slot is ever held while waiting
        // for another slot.
        const settled = await Promise.all(
          ownerAddresses.map((entry) =>
            refreshLimiter.current.run(() =>
              fetchWithRetry(() => adapter.getBalance(entry.address)),
            ),
          ),
        );
        const primary = settled[0];
        if (primary === undefined || primary.status !== 'ok') {
          aggregatePartial = false;
          return primary ?? { status: 'error', reason: 'no-result' };
        }
        const values = [primary.data.valueBaseUnits];
        aggregatePartial = false;
        for (const extra of settled.slice(1)) {
          if (extra.status === 'ok') values.push(extra.data.valueBaseUnits);
          else aggregatePartial = true;
        }
        const summed = sumBaseUnits(values);
        if (summed === null) {
          aggregatePartial = false;
          return { status: 'error', reason: 'invalid-balance' };
        }
        return {
          status: 'ok',
          data: { ...primary.data, valueBaseUnits: summed },
          source: primary.source,
          fetchedAt: primary.fetchedAt,
        };
      };
      const storeAggregate = (result: AdapterResult<AdapterBalance>): void => {
        storeResult(result, previous, request, chain, into, seen, cache, cacheAddress);
        if (!aggregatePartial) return;
        if (request !== balanceRequests.current[chain]) return;
        const stored = into[chain];
        if (
          stored !== undefined &&
          (stored.status === 'available' || stored.status === 'zero')
        ) {
          into[chain] = { ...stored, stale: true, reason: 'partial-discovery' };
          delete seen[chain];
          scheduleStreamFlush();
        }
      };
      // Lane V (still-open programme, 2026-11-30): the race applies to
      // every pass, not only the first — the vault-create flow spends
      // the first pass, so the unlock refresh and every poll would
      // otherwise take the unraced path, where one hung chain holds
      // its slot for the whole bounded retry (~30 s+). The aggregate
      // fetch races exactly like fetchInto's single-address fetch.
      // (1C-F05: the race wraps fetchAll directly now — the limiter
      // slots live inside it, per address, not around it.)
      // A-F13: the brake short-circuits before any limiter slot is
      // taken (same rule as fetchInto above).
      if (!bypassRateLimitBrake && balanceBrakeActive()) {
        if (request !== balanceRequests.current[chain]) return;
        storeAggregate({ status: 'error', reason: BALANCE_RATE_LIMITED_REASON });
        return;
      }
      const result = await fetchFirstPass(fetchAll, (late) => {
        if (request !== balanceRequests.current[chain]) return;
        storeAggregate(late);
      });
      if (request !== balanceRequests.current[chain]) return;
      if (result === null) {
        storeAggregate({ status: 'error', reason: 'timeout' });
        return;
      }
      storeAggregate(result);
    };
    const pending: Array<Promise<void> | null> = ALL_CHAIN_IDS.map((chain) => {
      const request = ++balanceRequests.current[chain];
      requests[chain] = request;
      if (!availableFor('balance').includes(chain)) {
        startMerge[chain] = { status: 'unavailable', reason: 'no-adapter' };
        watchStartMerge[chain] = { status: 'unavailable', reason: 'no-adapter' };
        return null;
      }
      const adapter = resolveAdapter(chain);
      if (!adapter) {
        startMerge[chain] = { status: 'unavailable', reason: 'no-adapter' };
        watchStartMerge[chain] = { status: 'unavailable', reason: 'no-adapter' };
        return null;
      }
      const address =
        current.current.vaultAddresses[chain][0] ??
        current.current.addresses[chain][0]?.address;
      if (!address) {
        startMerge[chain] = { status: 'unavailable', reason: 'no-address' };
        watchStartMerge[chain] = { status: 'unavailable', reason: 'no-address' };
        return null;
      }
      const previous = current.current.balances[chain];
      const hasLastGood = previous.status === 'available' || previous.status === 'zero';
      if (hasLastGood) {
        startMerge[chain] = { ...previous, refreshing: true, stale: false };
      } else if (previous.status !== 'loading') {
        startMerge[chain] = { status: 'loading' };
      }
      // A-F13: fresh-cache skip (vault side). A persisted row that
      // is fresh for this same main address and mode, and whose
      // aggregate covers exactly this one owned address, resolves
      // from the cache with no network call — the repeat-load fix.
      // Multi-address aggregates are never skipped: the row does
      // not record which owned set it covered, so a rotation since
      // the fetch would hide the new address's balance behind the
      // old total. `force` bypasses (see the signature). A row
      // written before the last failed pass is never skipped: the
      // failed pass re-runs whole (see balanceFailedPassAt).
      const cachedEntry = cachedBalances[chain];
      const skipVault =
        !force
        && cachedEntry !== undefined
        && cachedEntry.address === address
        && cachedEntry.mode === currentMode
        && Date.now() - cachedEntry.fetchedAtMs <= BALANCE_FRESH_SKIP_MS
        && cachedEntry.fetchedAtMs > balanceFailedPassAt.current
        && ownerAddressesFor(chain).length === 1;
      if (skipVault && cachedEntry !== undefined) {
        skippedFreshAtMs = Math.max(skippedFreshAtMs ?? 0, cachedEntry.fetchedAtMs);
        // Resolve from the cache. The row is fresh by the skip's own
        // window (at most BALANCE_FRESH_SKIP_MS old), so it lands as
        // a fresh value, not a stale one — a skipped row must not
        // keep the "stale" label the boot rehydration gave it, or a
        // reload would never clear stale (the Lane G remount test).
        // When the in-state row is the same row (boot rehydration)
        // or fresher, keep it exactly as it is — only a missing or
        // older in-state row is replaced by the cached row. Either
        // way the "refreshing" marker from the block above is
        // dropped: no fetch is coming for this chain.
        const inStateFresh =
          (previous.status === 'available' || previous.status === 'zero')
          && (previous.fetchedAtMs ?? 0) >= cachedEntry.fetchedAtMs;
        if (!inStateFresh) {
          startMerge[chain] = {
            status: cachedEntry.status,
            value: cachedEntry.value,
            stale: false,
            fetchedAtMs: cachedEntry.fetchedAtMs,
            source: cachedEntry.source,
          };
        } else {
          startMerge[chain] = { ...previous, refreshing: false, stale: false };
        }
      }
      // A-F13: wave 1 is the enabled chains; the rest wait on the
      // gate (see the release below). A skipped vault side still
      // runs its watch fetch below, so the wave applies to the task,
      // not to the vault fetch alone.
      const isWave1 = current.current.enabledChains.includes(chain);
      // Watch-only display programme: the watched address for this
      // chain, when it is a second address beside the vault's. The
      // no-adapter / no-address guards above already resolved the
      // watch side for chains that cannot fetch at all.
      const vaultAddress = current.current.vaultAddresses[chain][0];
      const watchedAddress = current.current.addresses[chain][0]?.address;
      const watchTarget =
        typeof vaultAddress === 'string' && vaultAddress !== '' &&
        typeof watchedAddress === 'string' && watchedAddress !== '' &&
        watchedAddress !== vaultAddress
          ? watchedAddress
          : undefined;
      const watchPrevious = current.current.watchBalances[chain];
      if (watchTarget === undefined) {
        watchStartMerge[chain] = { status: 'unavailable', reason: 'no-address' };
      } else if (watchPrevious.status === 'available' || watchPrevious.status === 'zero') {
        watchStartMerge[chain] = { ...watchPrevious, refreshing: true, stale: false };
      } else if (watchPrevious.status !== 'loading') {
        watchStartMerge[chain] = { status: 'loading' };
      }
      // A-F13: a chain whose vault side skipped and which has no
      // watch target has nothing to fetch at all.
      if (skipVault && watchTarget === undefined) {
        return null;
      }
      const task = (async () => {
        // A-F13: wave 2 waits on the gate (wave 1 settled, or the
        // delay elapsed) before it takes any limiter slot, so the
        // cold-load burst peaks at the enabled chains instead of all
        // ~95 at once. The vault fetch and the watched-address fetch
        // run together through the shared limiter, so a watched
        // balance lands with the vault's instead of a refresh behind.
        // W-03: the vault fetch sums every owned address (main +
        // discovered); the watch fetch stays a single address.
        if (!isWave1) await wave2Gate;
        // 1C-F06: each side catches its own throw and stores it as a
        // failed result (reason 'fetch-failed') before re-throwing —
        // a throwing fetch used to skip storeResult entirely, leaving
        // the chain in its start state (loading, or refreshing with
        // last-good data) and the pass stamped clean, so the mount
        // guard suppressed the next retry. storeResult sets
        // hadFailure on the error, so the pass is never fresh; the
        // re-throw preserves the rejection contract below.
        const storeThrow = (
          into: Partial<Record<ChainId, BalanceState>>,
          seen: Partial<Record<ChainId, boolean>>,
          prev: BalanceState,
          cache: boolean,
          address: string,
        ): void => {
          storeResult(
            { status: 'error', reason: 'fetch-failed' },
            prev,
            request,
            chain,
            into,
            seen,
            cache,
            address,
          );
        };
        await Promise.all([
          skipVault
            ? Promise.resolve()
            : fetchAggregatedInto(adapter, ownerAddressesFor(chain), previous, request, chain, results, true, address).catch((error: unknown) => {
                storeThrow(results, merged, previous, true, address);
                throw error;
              }),
          watchTarget === undefined
            ? Promise.resolve()
            : fetchInto(adapter, watchTarget, watchPrevious, request, chain, watchResults, false).catch((error: unknown) => {
                storeThrow(watchResults, mergedWatch, watchPrevious, false, watchTarget);
                throw error;
              }),
        ]);
      })();
      if (isWave1) wave1Tasks.push(task);
      return task;
    });
    // A-F13: release wave 2 when wave 1 settles or the delay
    // elapses, whichever is first. When wave 1 is empty there is
    // nothing to wait for. Fire-and-forget: the final allSettled
    // below still awaits every task, including the gated ones.
    if (wave1Tasks.length === 0) {
      resolveWave2();
    } else {
      void Promise.race([
        Promise.allSettled(wave1Tasks),
        sleep(BALANCE_WAVE_2_DELAY_MS),
      ]).then(() => resolveWave2());
    }
    // Immediate resolutions + start states land in one update, before
    // any fetch completes - a chain with no adapter/address resolves at
    // once, exactly as before, instead of waiting behind the slowest
    // fetch.
    if (Object.keys(startMerge).length > 0 || Object.keys(watchStartMerge).length > 0) {
      update(previous => ({
        ...previous,
        balances: { ...previous.balances, ...startMerge },
        watchBalances: { ...previous.watchBalances, ...watchStartMerge },
      }));
    }
    const settled = await Promise.allSettled(
      pending.filter((task): task is Promise<void> => task !== null),
    );
    // The run settled: merge anything the streaming flushes have not
    // carried yet (results that landed after the last flush, or while
    // timers were paused) — the same collector, so a chain already
    // flushed is never merged twice. A newer refresh owns chains
    // whose request counter has moved on since their fetch started.
    // Any trailing flush still pending has nothing left to do.
    if (streamTimer !== undefined) {
      clearTimeout(streamTimer);
      streamTimer = undefined;
    }
    const freshResults: Partial<Record<ChainId, BalanceState>> = {};
    const freshWatchResults: Partial<Record<ChainId, BalanceState>> = {};
    collectFresh(results, merged, freshResults);
    collectFresh(watchResults, mergedWatch, freshWatchResults);
    // The run settled: record when, so screens can show "Balances
    // updated HH:MM" — the freshness signal for the hero total.
    // Lane E (G9): the stamp advances only when a balance landed
    // fresh this pass; a fully failed pass keeps the previous
    // stamp, and a skip-only pass stamps the cached rows' fetch
    // time (never now) when that is newer than the held stamp.
    update(previous => ({
      ...previous,
      balances: { ...previous.balances, ...freshResults },
      watchBalances: { ...previous.watchBalances, ...freshWatchResults },
      balancesUpdatedAtMs: landedFresh
        ? Date.now()
        : skippedFreshAtMs !== null &&
            (previous.balancesUpdatedAtMs === null ||
              skippedFreshAtMs > previous.balancesUpdatedAtMs)
          ? skippedFreshAtMs
          : previous.balancesUpdatedAtMs,
    }));
    // Phase 7 (7B-3): stamp the completed pass before the rejection
    // re-throw below — the results have landed either way. A pass
    // with any chain in 'error' is never fresh: the next mount tick
    // re-runs it (the bounded auto-retry), instead of waiting out the
    // freshness window. hadFailure is the raw adapter outcome (see
    // storeResult), so a failed chain with a last-good value — stored
    // stale-available — still counts.
    balancePassLast.current = {
      atMs: Date.now(),
      fingerprint,
      hadFailure,
    };
    // A-F13: a failed pass re-runs whole — stamp it so the
    // fresh-cache skip will not serve its rows on the next pass
    // (see balanceFailedPassAt).
    if (hadFailure) balanceFailedPassAt.current = Date.now();
    // Preserve the old rejection contract: a chain whose fetch threw
    // rejects the refresh (callers catch it), but only after the other
    // chains' results have landed.
    for (const entry of settled) {
      if (entry.status === 'rejected') throw entry.reason;
    }
  }, [update, loadAdapters, ownerAddressesFor, noteBalanceRateLimit, balanceBrakeActive]);

  // Phase 7 (7B-3, mount-fetch freshness guard): the guarded entry
  // point every caller uses. A non-forced refresh joins the pass
  // already in flight for the same addresses (two screens mounting
  // within one pass share it instead of starting a second), and
  // skips entirely when the last pass for the same fingerprint
  // finished within BALANCE_REFRESH_FRESHNESS_MS with no chain in
  // 'error'. `force: true` always runs (Refresh buttons, Retry
  // buttons, a confirmed swap) and never consults the guard. The
  // in-flight join returns the running pass's promise, so a caller
  // awaiting it still awaits its own data landing.
  const refreshBalances = useCallback(async (options?: RefreshBalancesOptions) => {
    const force = options?.force === true;
    const fingerprint = balanceFingerprint();
    if (!force) {
      const inFlight = balancePassInFlight.current;
      if (inFlight !== null && inFlight.fingerprint === fingerprint) {
        return inFlight.promise;
      }
      const last = balancePassLast.current;
      if (
        last !== null &&
        last.fingerprint === fingerprint &&
        !last.hadFailure &&
        Date.now() - last.atMs < BALANCE_REFRESH_FRESHNESS_MS
      ) {
        return;
      }
    }
    const run = runRefreshBalances(fingerprint, force, options?.bypassRateLimitBrake === true);
    balancePassInFlight.current = { promise: run, fingerprint };
    try {
      await run;
    } finally {
      if (balancePassInFlight.current?.promise === run) {
        balancePassInFlight.current = null;
      }
    }
  }, [balanceFingerprint, runRefreshBalances]);

  // Lane D (devnet residuals): the unguarded pass. The guarded entry
  // point is refreshHistory below — the same split as
  // runRefreshBalances / refreshBalances. Internal callers all go
  // through the guard; concurrent calls for the same inputs join the
  // in-flight pass instead of firing a second one.
  const runRefreshHistory = useCallback(async (force = false, scopedChains?: ChainId[]) => {
    // Lane 3C: without `force`, a chain whose cache entry is still
    // fresh for the current address is resolved from the cache — no
    // fetch, never marked refreshing. `force: true` re-fetches every
    // chain. Default (no force) is what boot and the background poll
    // use; an explicit user ask forces.
    // Lane B (history lag): a scoped pass (see RefreshHistoryOptions)
    // re-fetches only the listed chains. The scope arrives as the
    // second parameter.
    // Lane PERF: same no-fetch early return as refreshBalances - do not
    // load the adapters chunk when no chain has a verified history
    // capability plus a real address.
    const addressFor = (chain: ChainId): string | undefined =>
      current.current.vaultAddresses[chain][0] ??
      current.current.addresses[chain][0]?.address;
    const canFetch = ALL_CHAIN_IDS.some(
      (chain) => availableFor('history').includes(chain) && Boolean(addressFor(chain)),
    );
    if (!canFetch) {
      const startMerge: Partial<Record<ChainId, HistoryState>> = {};
      for (const chain of ALL_CHAIN_IDS) {
        startMerge[chain] = !availableFor('history').includes(chain)
          ? { status: 'unavailable', reason: 'no-adapter', txs: [] }
          : { status: 'unavailable', reason: 'no-address', txs: [] };
      }
      update(previous => ({
        ...previous,
        history: { ...previous.history, ...startMerge },
      }));
      return;
    }
    const { resolveAdapter } = await loadAdapters();
    // Lane 3C: the last-good cache, read once per refresh. The skip
    // rule below and the per-chain writes both work off this snapshot.
    const cached = readCachedHistory();
    // See refreshBalances: every chain resolves out of 'loading' here.
    // Lane PERF: same batching as refreshBalances for the start states
    // (one update). Fetched results stream: each chain merges the
    // moment it settles (F4, I-16; F5, D8 — both lanes implemented
    // the same streaming independently; H1, H8 — same again on the
    // §62 base) instead of waiting for the slowest
    // chain — the all-settled merge below is only a safety net.
    const requests: Partial<Record<ChainId, number>> = {};
    const startMerge: Partial<Record<ChainId, HistoryState>> = {};
    const results: Partial<Record<ChainId, HistoryState>> = {};
    const pending: Array<Promise<void> | null> = ALL_CHAIN_IDS.map((chain) => {
      // Lane B (history lag): a scoped pass touches only its chains.
      // Checked before the request counter below: bumping it for an
      // untouched chain would orphan an in-flight full pass's result
      // for that chain.
      if (scopedChains !== undefined && !scopedChains.includes(chain)) {
        return null;
      }
      const request = ++historyRequests.current[chain];
      requests[chain] = request;
      if (!availableFor('history').includes(chain)) {
        startMerge[chain] = { status: 'unavailable', reason: 'no-adapter', txs: [] };
        return null;
      }
      const adapter = resolveAdapter(chain);
      if (!adapter) {
        startMerge[chain] = { status: 'unavailable', reason: 'no-adapter', txs: [] };
        return null;
      }
      const address =
        current.current.vaultAddresses[chain][0] ??
        current.current.addresses[chain][0]?.address;
      if (!address) {
        startMerge[chain] = { status: 'unavailable', reason: 'no-address', txs: [] };
        return null;
      }
      const previous = current.current.history[chain];
      const hasLastGood = previous.status === 'loaded' || previous.status === 'empty';
      // Lane 3C: without force, a fresh cache entry for this address
      // resolves the chain with no fetch — this is what kills the
      // repeat-boot indexer storm. A chain whose entry is expired, for
      // another address, or absent falls through to the fetch below.
      const cachedEntry = cached[chain];
      // W-03: the cache row is reusable only for the owned set it was
      // fetched for. A rotation (or scan) grows the set, so a fresh row
      // for fewer addresses must fall through to the fetch below — the
      // merged rows for the new address would otherwise stay hidden
      // until the TTL expired.
      const ownedAddresses = ownerAddressesFor(chain).map((entry) => entry.address);
      // L-07: a cache row only satisfies a refresh in the mode it
      // was fetched in — a fresh mainnet row must not stand in for a
      // devnet fetch (its rows would render as saved mainnet activity).
      const currentMode: HistoryCacheMode = devnetEnabledRef.current
        ? 'devnet'
        : 'mainnet';
      if (
        !force &&
        cachedEntry !== undefined &&
        cachedEntry.mode === currentMode &&
        cachedEntry.address === address &&
        sameAddressList(cachedEntry.addresses, ownedAddresses) &&
        Date.now() - cachedEntry.fetchedAtMs <= HISTORY_CACHE_MAX_AGE_MS
      ) {
        // a9da2cb4: a plain refresh that skips a fresh-cached chain
        // must not re-mark a just-fetched row stale — keep a
        // same-or-fresher in-state row as it is; only a missing or
        // older row is restored from the cache, labelled stale.
        const inStateFresh =
          (previous.status === 'loaded' || previous.status === 'empty') &&
          (previous.fetchedAtMs ?? 0) >= cachedEntry.fetchedAtMs;
        if (!inStateFresh) {
          startMerge[chain] = {
            status: cachedEntry.status,
            txs: cachedEntry.txs,
            stale: true,
            fetchedAtMs: cachedEntry.fetchedAtMs,
          };
        }
        return null;
      }
      // M-26: a failed chain stays failed until the cooldown passes
      // (or a forced refresh) — the automatic passes must not re-fire
      // a failing indexer every 45 s. The error state already on
      // screen is left untouched.
      if (
        !force &&
        historyFailedAtMs.current[chain] !== 0 &&
        Date.now() - historyFailedAtMs.current[chain] <
          HISTORY_FAILURE_COOLDOWN_MS
      ) {
        return null;
      }
      if (hasLastGood) {
        startMerge[chain] = { ...previous, refreshing: true, stale: false };
      } else if (previous.status !== 'loading') {
        startMerge[chain] = { status: 'loading', txs: [] };
      }
      return (async () => {
        // W-03 (receive discovery): history is the MERGE over every
        // owned address (main + discovered), deduped by hash and newest
        // first — a payment to a rotated address now appears in
        // Activity. Each address fetch takes its own limiter slot
        // (1C-F05); the main address's result is the primary — when
        // it fails, the stored state is exactly what a single-address
        // fetch would have stored. A discovered address that fails to
        // read leaves its rows out and marks the stored state stale
        // with reason 'partial-discovery', so the next poll retries it.
        // 1C-F05: each address fetch takes its own history-limiter
        // slot — the old shape ran the whole chain's addresses out
        // of one of the 2 slots with a bare Promise.all, bursting
        // ~21 indexer reads past the cap. The merge itself holds no
        // slot. The owned set is still captured once, so the fetch
        // and the cache row below cover the same addresses even if a
        // rotation lands mid-fetch.
        const owned = ownerAddressesFor(chain);
        const settled = await Promise.all(
          owned.map((entry) =>
            historyLimiter.current.run(() =>
              fetchWithRetry(() =>
                adapter.getHistory(entry.address, historyLimitRef.current),
              ),
            ),
          ),
        );
        const primary = settled[0];
        const lists: AdapterTx[][] = [];
        let partial = false;
        if (primary !== undefined && primary.status === 'ok') {
          lists.push(primary.data);
          for (const extra of settled.slice(1)) {
            if (extra.status === 'ok') lists.push(extra.data);
            else partial = true;
          }
        }
        const outcome =
          primary === undefined || primary.status !== 'ok'
            ? {
                kind: 'primary' as const,
                result: primary ?? {
                  status: 'error' as const,
                  reason: 'no-result',
                },
              }
            : {
                kind: 'merged' as const,
                txs: mergeHistories(lists, historyLimitRef.current),
                partial,
                addresses: owned.map((entry) => entry.address),
              };        if (request !== historyRequests.current[chain]) return;
        // F4 (I-16) + F5 (D8): stream — merge this chain the moment it
        // settles, instead of holding every result for the slowest chain.
        let next: HistoryState;
        if (outcome.kind === 'merged') {
          const fetchedAtMs = Date.now();
          const cachedStatus = outcome.txs.length === 0 ? 'empty' as const : 'loaded' as const;
          next =
            cachedStatus === 'empty'
              ? { status: 'empty', txs: [], fetchedAtMs }
              : { status: 'loaded', txs: outcome.txs, fetchedAtMs };
          if (outcome.partial) {
            next = { ...next, stale: true, reason: 'partial-discovery' };
          }
          // Lane 3C: write the fetched row to the last-good cache as
          // it lands (same read-modify-write shape as the balances
          // cache), so the next boot or poll renders it at once. The
          // cache stores the merged rows under the main address.
          // W-03: the row records the owned set it covers (captured at
          // fetch time), so a later refresh can tell whether the set
          // has grown since.
          try {
            const entries = readCachedHistory();
            entries[chain] = {
              address,
              status: cachedStatus,
              txs: outcome.txs.slice(0, historyLimitRef.current),
              fetchedAtMs,
              addresses: outcome.addresses,
              // L-07: tag the row with the mode it was fetched in, so
              // a later boot/refresh in the other mode ignores it.
              mode: devnetEnabledRef.current ? 'devnet' : 'mainnet',
            };
            saveCachedHistory(entries);
          } catch {
            // Cache writes are best-effort.
          }
        } else if (hasLastGood) {
          next = { ...previous, refreshing: false, stale: true, reason: outcome.result.reason };
        } else if (outcome.result.status === 'unavailable') {
          next = { status: 'unavailable', reason: outcome.result.reason, txs: [] };
        } else {
          next = { status: 'error', reason: outcome.result.reason, txs: [] };
        }
        // M-26: remember a failed fetch so the automatic passes skip
        // this chain until the cooldown passes; a success clears it.
        if (outcome.kind === 'merged') {
          historyFailedAtMs.current[chain] = 0;
        } else if (outcome.result.status === 'error') {
          historyFailedAtMs.current[chain] = Date.now();
        }
        results[chain] = next;
        // F5 (polish, D8): the old shape held every chain's result until
        // Promise.allSettled settled them all, so a fast chain's
        // history sat behind the slowest chain's fetch and the detail
        // screen showed a bare "Loading transactions…" for 12 s+.
        // The request-counter guard above still drops a stale
        // refresh's results, and the batched update below stays as
        // the safety net for any result the stream missed.
        // H1 (S1 H8, polish-hero, base 4dfcce4): the same per-chain
        // streaming, implemented independently on the §62 base where
        // refreshHistory still merged once after Promise.allSettled —
        // on the combined tip the F4/F5 streaming above already does
        // this, so H1's change converges here with no behaviour
        // delta; the H8 verification (a real row while "Checked 17
        // of 18 chains…" showed) stands on the combined build too.
        update((previousState) => ({
          ...previousState,
          history: { ...previousState.history, [chain]: next },
        }));
      })().catch((error: unknown) => {
        // 1C-F06: a throwing fetch used to skip the store above
        // entirely, leaving the chain in its start state (loading,
        // or refreshing with last-good data). A throw is a failed
        // result: store it as an error with the house reason, and
        // start the M-26 cooldown the error branch above starts —
        // the next automatic pass must not re-fire a failing
        // indexer. A stale pass stores nothing. The re-throw
        // preserves the rejection contract below.
        if (request !== historyRequests.current[chain]) throw error;
        const thrown: HistoryState = hasLastGood
          ? { ...previous, refreshing: false, stale: true, reason: 'fetch-failed' }
          : { status: 'error', reason: 'fetch-failed', txs: [] };
        historyFailedAtMs.current[chain] = Date.now();
        results[chain] = thrown;
        update((previousState) => ({
          ...previousState,
          history: { ...previousState.history, [chain]: thrown },
        }));
        throw error;
      });
    });
    if (Object.keys(startMerge).length > 0) {
      update(previous => ({
        ...previous,
        history: { ...previous.history, ...startMerge },
      }));
    }
    const settled = await Promise.allSettled(
      pending.filter((task): task is Promise<void> => task !== null),
    );
    const freshResults: Partial<Record<ChainId, HistoryState>> = {};
    for (const chain of ALL_CHAIN_IDS) {
      const result = results[chain];
      if (result !== undefined && historyRequests.current[chain] === requests[chain]) {
        freshResults[chain] = result;
      }
    }
    if (Object.keys(freshResults).length > 0) {
      update(previous => ({
        ...previous,
        history: { ...previous.history, ...freshResults },
      }));
    }
    // 1C-F01/1C-F02: the boot/pass consumer for pending broadcasts.
    // Every history pass reconciles the recorded broadcasts against
    // their chains (policy-gated; see pending-broadcast-reconcile.ts)
    // and removes the settled ones — the boot effect below chains
    // through refreshHistory, so boot is covered by this same call.
    // Fire-and-forget: a failed pass leaves the entries pending for
    // the next pass, and the reconcile never throws. It runs even
    // when this pass itself threw below — the observations are
    // independent of local history.
    void reconcilePendingBroadcastsNow(devnetEnabledRef.current).catch(
      () => {},
    );
    for (const entry of settled) {
      if (entry.status === 'rejected') throw entry.reason;
    }
  }, [update, loadAdapters, ownerAddressesFor]);

  // Lane D (devnet residuals): the guarded entry point — concurrent
  // calls for the same inputs join the in-flight pass (see
  // refreshBalances for the same shape). A forced caller joins only
  // a forced in-flight pass: a background pass skips fresh-cached
  // chains, so joining it would silently skip the forced re-fetch.
  // A background caller may join a forced pass — it fetches a
  // superset. The join returns the running pass's promise, so a
  // caller awaiting it still awaits its own data landing.
  const refreshHistory = useCallback(async (options?: RefreshHistoryOptions) => {
    const force = options?.force === true;
    const scopedChains = options?.chains;
    const fingerprint = historyFingerprint();
    const inFlight = historyPassInFlight.current;
    // A call joins an in-flight pass only when that pass covers the
    // call scope: an unscoped pass covers everything; a scoped pass
    // covers only its chains. Joining a narrower pass would silently
    // drop the chains the caller asked for.
    const inFlightCovers =
      inFlight !== null &&
      (inFlight.chains === undefined ||
        (scopedChains !== undefined &&
          scopedChains.every((chain) => inFlight.chains?.includes(chain) === true)));
    if (
      inFlight !== null
      && inFlight.fingerprint === fingerprint
      && (!force || inFlight.force)
      && inFlightCovers
    ) {
      return inFlight.promise;
    }
    const run = runRefreshHistory(force, scopedChains);
    historyPassInFlight.current = { promise: run, fingerprint, force, chains: scopedChains };
    try {
      await run;
    } finally {
      if (historyPassInFlight.current?.promise === run) {
        historyPassInFlight.current = null;
      }
    }
  }, [historyFingerprint, runRefreshHistory]);

  // Audit W-15: widen the history window by one page and re-fetch.
  // The ref is bumped before the fetch so refreshHistory reads the
  // new width; a forced refresh skips the last-good cache (which
  // holds the old, narrower window). The widened width is the
  // provider's from here on, so boot and the background poll keep
  // fetching at it instead of shrinking the list back to 25. The
  // window caps at HISTORY_MAX_LIMIT — beyond four pages the
  // explorer is the right tool, not a heavier re-fetch.
  const loadMoreHistory = useCallback(async () => {
    if (historyLimitRef.current >= HISTORY_MAX_LIMIT) return;
    const next = Math.min(
      historyLimitRef.current + HISTORY_PAGE_SIZE,
      HISTORY_MAX_LIMIT,
    );
    historyLimitRef.current = next;
    setHistoryLimit(next);
    await refreshHistory({ force: true });
  }, [refreshHistory]);

  // Token balances (token discovery): the 23 default tokens plus the
  // user-added ones, each read with its real on-chain balance via
  // fetchTokenBalance (ERC-20 eth_call / TRC-20 triggerconstant-
  // contract). Same last-good/stale shape as refreshBalances, same
  // bounded retry, same "never zero on failure" rule. A disabled
  // chain's tokens resolve unavailable/disabled and are hidden by the
  // asset rows. The token-balance module is dynamically imported so the
  // viem chunk stays out of first paint, like the adapters above.
  // Phase 7 (7B-3): the unguarded token pass; the guarded entry
  // point is refreshTokenBalances below. Same stamping rule as the
  // native pass (see runRefreshBalances).
  // A-F13: `force` bypasses the fresh-cache skip below, like the
  // native pass (see runRefreshBalances).
  const runRefreshTokenBalances = useCallback(async (fingerprint: string, force = false, bypassRateLimitBrake = false) => {
    // TEMPORARY devnet mode (UI/UX fixes, item 2): token balances are
    // mainnet reads — ERC-20 eth_call / TRC-20 triggerconstant-contract
    // against mainnet RPCs and mainnet contracts. In devnet mode the
    // EVM addresses are the mainnet addresses (same m/44'/60' path),
    // so reading them would display the user's real mainnet token
    // balances inside test mode: mainnet leakage. Devnet has no token
    // contracts configured, so every token resolves unavailable with a
    // devnet reason and no network call is made. The request counters
    // are bumped first so an in-flight mainnet refresh cannot land
    // after this and overwrite the devnet state.
    if (devnetEnabledRef.current) {
      // Lane PERF: one update for all devnet tokens, not one per token.
      const devnetTokens = [...DEFAULT_TOKENS, ...current.current.customTokens];
      const devnetUnavailable: Record<string, BalanceState> = {};
      for (const token of devnetTokens) {
        const key = tokenKeyOf(token);
        tokenBalanceRequests.current[key] =
          (tokenBalanceRequests.current[key] ?? 0) + 1;
        devnetUnavailable[key] = { status: 'unavailable', reason: 'devnet-no-tokens' };
      }
      update((previous) => ({
        ...previous,
        tokenBalances: { ...previous.tokenBalances, ...devnetUnavailable },
        watchTokenBalances: { ...previous.watchTokenBalances, ...devnetUnavailable },
        tokenBalancesSettled: true,
      }));
      // Phase 7 (7B-3): the devnet resolution is a completed pass
      // with no fetch and no failure — stamp it like the no-fetch
      // native early return.
      tokenPassLast.current = { atMs: Date.now(), fingerprint, hadFailure: false };
      return;
    }
    const { fetchTokenBalance, fetchTokenBalances } = await import('../wallet/adapters/token-balances');
    const tokens = [...DEFAULT_TOKENS, ...current.current.customTokens];
    // A-F13: the persisted last-good token cache, read once per
    // pass — the token half of the native fresh-cache skip (see
    // runRefreshBalances). Devnet never reaches here (the early
    // return above), so no mode check is needed on these rows.
    const cachedTokens = readCachedTokenBalances();
    // Lane 3B (Rank 5 — Multicall3): EVM chains with two or more
    // tokens that can actually fetch (enabled chain + an address)
    // read all their balances in ONE tryAggregate call per chain
    // instead of one eth_call (+ eth_chainId) per token. A
    // single-token chain keeps the per-token path: a batch of one
    // would cost an extra eth_getCode probe for nothing. Non-EVM
    // chains keep their own read paths.
    const batchedKeys = new Set<string>();
    {
      const byChain = new Map<ChainId, string[]>();
      for (const token of tokens) {
        if (!current.current.enabledChains.includes(token.chain)) continue;
        if (CHAINS[token.chain].evmChainId === null) continue;
        const address =
          current.current.vaultAddresses[token.chain][0] ??
          current.current.addresses[token.chain][0]?.address;
        if (!address) continue;
        const list = byChain.get(token.chain) ?? [];
        list.push(tokenKeyOf(token));
        byChain.set(token.chain, list);
      }
      for (const list of byChain.values()) {
        if (list.length >= 2) {
          for (const key of list) batchedKeys.add(key);
        }
      }
    }
    // Lane 3B: one plan entry per batched token, filled in by the
    // dispatch loop below; the per-chain batch tasks are built from
    // these after the loop, so every token's request counter is
    // already bumped and the merge guard still applies per token.
    type TokenGroupEntry = {
      token: (typeof tokens)[number];
      key: string;
      request: number;
      previous: BalanceState | undefined;
      watchPrevious: BalanceState | undefined;
      address: string;
      // W-03: every owned address the batch sums over (main +
      // discovered). `address` above stays the main address (the
      // can-fetch gate and the cache key use it).
      ownerAddresses: string[];
      watchTarget: string | undefined;
    };
    const groupPlan = new Map<ChainId, TokenGroupEntry[]>();
    // Lane PERF: same batching as refreshBalances - one update for the
    // start states + immediate resolutions, one for all fetched results.
    const requests: Record<string, number> = {};
    const startMerge: Record<string, BalanceState> = {};
    const results: Record<string, BalanceState> = {};
    // Phase 7 (7B-3): whether any token's fetch ended in an adapter
    // 'error' this pass — raw adapter outcome (see mergeResult), not
    // the stored state, for the same last-good reason as the native
    // pass. A failed pass is never fresh.
    let hadFailure = false;
    // Lane E (G9): the token half of the native stamp rule — the
    // shared "Balances updated" stamp advances from this pass only
    // when a token balance landed fresh, or stamps a skipped fresh
    // cache row's fetch time when that is newer.
    let landedFresh = false;
    let skippedFreshAtMs: number | null = null;
    // Watch-only display programme (2026-11-28): the watched
    // address's token balances, same rule as the natives — only when a
    // vault address exists AND a watched address exists that differs.
    const watchStartMerge: Record<string, BalanceState> = {};
    const watchResults: Record<string, BalanceState> = {};
    // S8-02a: a token batch that lands after the 5 s first-pass race
    // used to be merged into `results` and then dropped — the final
    // update below had already run, so the rows stayed "Balance
    // unavailable" until a manual Retry (the live Send step-2
    // symptom: every ERC-20 row unavailable for 70+ s while the RPC
    // had answered). The native balances have the same race but land
    // late results through their stream; the token pass had no
    // stream. Flush late landings to state here, under the same
    // request-counter guard as the final merge, so a slow batch
    // still lands instead of leaving an error behind.
    const flushLateTokenResults = (
      keys: string[],
      into: Record<string, BalanceState>,
    ): void => {
      const partial: Record<string, BalanceState> = {};
      let any = false;
      for (const key of keys) {
        if (tokenBalanceRequests.current[key] !== requests[key]) continue;
        const value = into[key];
        if (value === undefined) continue;
        partial[key] = value;
        any = true;
      }
      if (!any) return;
      // Lane E (G9): a late landing that is a fresh balance
      // advances the stamp; a late failure keeps it.
      const lateLandedFresh = Object.values(partial).some(
        (value) =>
          (value.status === 'available' || value.status === 'zero') &&
          (value.stale !== true || value.reason === 'partial-discovery'),
      );
      if (into === results) {
        update((previous) => ({
          ...previous,
          tokenBalances: { ...previous.tokenBalances, ...partial },
          balancesUpdatedAtMs: lateLandedFresh
            ? Date.now()
            : previous.balancesUpdatedAtMs,
        }));
      } else {
        update((previous) => ({
          ...previous,
          watchTokenBalances: { ...previous.watchTokenBalances, ...partial },
          balancesUpdatedAtMs: lateLandedFresh
            ? Date.now()
            : previous.balancesUpdatedAtMs,
        }));
      }
    };
    // W-03 (receive discovery): a token balance is the SUM over every
    // owned address (main + discovered), like the native balance. The
    // first address is the primary — when it fails, the stored state
    // is exactly what a single-address fetch would have stored. A
    // discovered address that fails to read leaves its tokens out and
    // marks the stored state stale with reason 'partial-discovery'.
    const fetchTokenInto = async (
      token: (typeof tokens)[number],
      ownerAddresses: string[],
      previous: BalanceState | undefined,
      request: number,
      key: string,
      into: Record<string, BalanceState>,
    ): Promise<void> => {
      const hasLastGood =
        previous !== undefined &&
        (previous.status === 'available' || previous.status === 'zero');
      // W-03 (receive discovery): a token balance is the SUM over every
      // owned address (main + discovered), like the native balance.
      // The whole aggregate runs under Lane V's 5 s first-pass race
      // (see fetchInto / fetchAggregatedInto): a hung read used to hold
      // its limiter slot for the whole bounded retry, stalling the
      // whole pass behind it. The timeout resolves the token as an
      // error now; a late aggregate overwrites it when it lands.
      // Set by fetchAll for the aggregate it returns; the first-pass
      // late callback and the race winner share the one fetchAll call,
      // so one flag covers both stores.
      let aggregatePartial = false;
      const fetchAll = async (): Promise<AdapterResult<AdapterBalance>> => {
        // 1C-F05: each address fetch takes its own limiter slot —
        // the old bare Promise.all burst one token read per owned
        // address out of a single slot, past the limiter's stated
        // cap of 4. The aggregate itself holds no slot while it
        // waits, so no slot is ever held while waiting for another.
        const settled = await Promise.all(
          ownerAddresses.map((ownerAddress) =>
            refreshLimiter.current.run(() =>
              fetchWithRetry(() =>
                fetchTokenBalance({
                  chain: token.chain,
                  contract: token.contract,
                  ownerAddress,
                  decimals: token.decimals,
                }),
              ),
            ),
          ),
        );
        const primary = settled[0];
        if (primary === undefined || primary.status !== 'ok') {
          aggregatePartial = false;
          return primary ?? { status: 'error', reason: 'no-result' };
        }
        const values = [primary.data.valueBaseUnits];
        aggregatePartial = false;
        for (const extra of settled.slice(1)) {
          if (extra.status === 'ok') values.push(extra.data.valueBaseUnits);
          else aggregatePartial = true;
        }
        const summed = sumBaseUnits(values);
        if (summed === null) {
          aggregatePartial = false;
          return { status: 'error', reason: 'invalid-balance' };
        }
        return {
          status: 'ok',
          data: { ...primary.data, valueBaseUnits: summed },
          source: primary.source,
          fetchedAt: primary.fetchedAt,
        };
      };
      const mergeResult = (result: AdapterResult<AdapterBalance>): void => {
        if (request !== tokenBalanceRequests.current[key]) return;
        // Phase 7 (7B-3): the raw adapter outcome, before the
        // last-good mapping below turns a failure into stale-available.
        if (result.status === 'error') hadFailure = true;
        // A-F13: a rate-limited outcome counts toward the brake
        // (same rule as the native storeResult — the synthetic
        // braked result does not count).
        if (
          result.status === 'error'
          && result.reason !== BALANCE_RATE_LIMITED_REASON
          && isRateLimitReason(result.reason)
        ) {
          noteBalanceRateLimit();
        }
        if (result.status === 'ok') {
          landedFresh = true;
          into[key] = balanceStateFromValue(result.data.valueBaseUnits, Date.now());
        } else if (hasLastGood && previous !== undefined) {
          into[key] = { ...previous, refreshing: false, stale: true, reason: result.reason };
        } else if (result.status === 'unavailable') {
          into[key] = { status: 'unavailable', reason: result.reason };
        } else {
          into[key] = { status: 'error', reason: result.reason };
        }
        if (!aggregatePartial) return;
        const stored = into[key];
        if (
          stored !== undefined &&
          (stored.status === 'available' || stored.status === 'zero')
        ) {
          into[key] = { ...stored, stale: true, reason: 'partial-discovery' };
        }
      };
      // (1C-F05: the race wraps fetchAll directly now — the limiter
      // slots live inside it, per address, not around it.)
      // A-F13: the brake short-circuits before any limiter slot is
      // taken (same rule as the native fetchInto).
      if (!bypassRateLimitBrake && balanceBrakeActive()) {
        mergeResult({ status: 'error', reason: BALANCE_RATE_LIMITED_REASON });
        return;
      }
      let result: AdapterResult<AdapterBalance> | null;
      try {
        result = await fetchFirstPass(fetchAll, (late) => {
          mergeResult(late);
          flushLateTokenResults([key], into);
        });
      } catch (error) {
        // 1C-F06: a throwing fetch used to skip mergeResult
        // entirely, leaving the token in its start state (loading,
        // or refreshing with last-good data) and the pass stamped
        // clean. A throw is a failed result: merge it as an error
        // with the house reason (hadFailure counts it), then
        // re-throw to preserve the rejection contract below.
        mergeResult({ status: 'error', reason: 'fetch-failed' });
        throw error;
      }
      if (result === null) {
        mergeResult({ status: 'error', reason: 'timeout' });
        return;
      }
      mergeResult(result);
    };
    // Lane 3B: one Multicall3 batch for a chain's tokens. The
    // merge rules are fetchTokenInto's exactly (last-good goes stale,
    // never zero on failure), applied per token from the batch's
    // aligned results. The batch itself retries inside the JSON-RPC
    // client (withRetry); it is deliberately NOT wrapped in
    // fetchWithRetry — a failed batch falls back to per-token reads
    // inside fetchTokenBalances, and the 45 s poll re-runs the
    // refresh. Each address batch takes its own limiter slot (1C-F05).
    const fetchTokenGroupInto = async (
      chain: ChainId,
      group: TokenGroupEntry[],
    ): Promise<void> => {
      const mergeOne = (
        entry: TokenGroupEntry,
        result: AdapterResult<AdapterBalance>,
        into: Record<string, BalanceState>,
        previous: BalanceState | undefined,
      ): void => {
        if (entry.request !== tokenBalanceRequests.current[entry.key]) return;
        // Phase 7 (7B-3): the raw adapter outcome, before the
        // last-good mapping below turns a failure into stale-available.
        if (result.status === 'error') hadFailure = true;
        // A-F13: a rate-limited outcome counts toward the brake
        // (same rule as mergeResult above — one batch 429 counts
        // once per token it carries, which is enough to trip the
        // brake; the synthetic braked result does not count).
        if (
          result.status === 'error'
          && result.reason !== BALANCE_RATE_LIMITED_REASON
          && isRateLimitReason(result.reason)
        ) {
          noteBalanceRateLimit();
        }
        const hasLastGood =
          previous !== undefined &&
          (previous.status === 'available' || previous.status === 'zero');
        if (result.status === 'ok') {
          landedFresh = true;
          into[entry.key] = balanceStateFromValue(result.data.valueBaseUnits, Date.now());
        } else if (hasLastGood && previous !== undefined) {
          into[entry.key] = { ...previous, refreshing: false, stale: true, reason: result.reason };
        } else if (result.status === 'unavailable') {
          into[entry.key] = { status: 'unavailable', reason: result.reason };
        } else {
          into[entry.key] = { status: 'error', reason: result.reason };
        }
      };
      // W-03 (receive discovery): the batch runs once per owned
      // address (main + discovered) and the per-token results are
      // summed, exactly like fetchTokenInto above. The first address
      // is the primary — when its result fails for a token, mergeOne
      // stores exactly what a single-address batch would have stored.
      // A discovered address whose batch result fails for a token
      // leaves that token out of the sum and marks the stored state
      // stale with reason 'partial-discovery'.
      const runBatch = async (
        ownerAddresses: string[],
        into: Record<string, BalanceState>,
        previousOf: (entry: TokenGroupEntry) => BalanceState | undefined,
      ): Promise<void> => {
        // W-03 (receive discovery): the batch runs once per owned
        // address (main + discovered) and the per-token results are
        // summed, exactly like fetchTokenInto above. The first address
        // is the primary — when its result fails for a token, mergeOne
        // stores exactly what a single-address batch would have stored.
        // A discovered address whose batch result fails for a token
        // leaves that token out of the sum and marks the stored state
        // stale with reason 'partial-discovery'.
        // Lane V (still-open programme, 2026-11-30): the whole
        // multi-address batch runs under the same 5 s first-pass race
        // as the native balances — a hung batch used to hold its
        // limiter slot for the whole JSON-RPC retry budget, stalling
        // the whole pass behind it. The timeout resolves the group's
        // tokens as errors now; a late batch overwrites them when it
        // lands — flushLateTokenResults applies it to state even
        // after the final merge (S8-02a: the final merge alone used
        // to drop it, leaving "Balance unavailable" until Retry).
        const mergeBatches = (
          batches: Array<AdapterResult<AdapterBalance>[]>,
        ): void => {
          group.forEach((entry, index) => {
            const perAddress: Array<AdapterResult<AdapterBalance> | undefined> =
              batches.map((batch) => batch[index]);
            const primary = perAddress[0];
            if (primary === undefined) return;
            if (primary.status !== 'ok') {
              mergeOne(entry, primary, into, previousOf(entry));
              return;
            }
            const values = [primary.data.valueBaseUnits];
            let partial = false;
            for (const extra of perAddress.slice(1)) {
              if (extra === undefined) {
                partial = true;
              } else if (extra.status === 'ok') {
                values.push(extra.data.valueBaseUnits);
              } else {
                partial = true;
              }
            }
            const summed = sumBaseUnits(values);
            if (summed === null) {
              mergeOne(
                entry,
                { status: 'error', reason: 'invalid-balance' },
                into,
                previousOf(entry),
              );
              return;
            }
            mergeOne(
              entry,
              {
                status: 'ok',
                data: { ...primary.data, valueBaseUnits: summed },
                source: primary.source,
                fetchedAt: primary.fetchedAt,
              },
              into,
              previousOf(entry),
            );
            if (partial) {
              const stored = into[entry.key];
              if (
                stored !== undefined &&
                (stored.status === 'available' || stored.status === 'zero')
              ) {
                into[entry.key] = { ...stored, stale: true, reason: 'partial-discovery' };
              }
            }
          });
        };
        const fetchAll = async (): Promise<Array<AdapterResult<AdapterBalance>[]>> => {
          // 1C-F05: each address batch takes its own limiter slot —
          // the old bare Promise.all ran one Multicall3 batch per
          // owned address out of a single slot, past the limiter's
          // stated cap of 4. The batch assembly holds no slot while
          // it waits.
          return Promise.all(
            ownerAddresses.map((ownerAddress) =>
              refreshLimiter.current.run(() =>
                fetchTokenBalances({
                  chain,
                  tokens: group.map((entry) => ({
                    contract: entry.token.contract,
                    decimals: entry.token.decimals,
                  })),
                  ownerAddress,
                }),
              ),
            ),
          );
        };
        // (1C-F05: the race wraps fetchAll directly now — the limiter
        // slots live inside it, per address, not around it.)
        // A-F13: the brake short-circuits before any limiter slot is
        // taken (same rule as fetchTokenInto above): every token in
        // the group resolves as 'rate-limited' with no network call.
        if (!bypassRateLimitBrake && balanceBrakeActive()) {
          group.forEach((entry) => {
            mergeOne(entry, { status: 'error', reason: BALANCE_RATE_LIMITED_REASON }, into, previousOf(entry));
          });
          return;
        }
        let batches: Array<AdapterResult<AdapterBalance>[]> | null;
        try {
          batches = await fetchFirstPass(fetchAll, (late) => {
            mergeBatches(late);
            flushLateTokenResults(
              group.map((entry) => entry.key),
              into,
            );
          });
        } catch (error) {
          // 1C-F06: a throwing batch used to skip the merge entirely,
          // leaving the group's tokens in their start state and the
          // pass stamped clean. A throw is a failed result: merge
          // each entry as an error with the house reason (hadFailure
          // counts it, via mergeOne), then re-throw to preserve the
          // rejection contract below.
          group.forEach((entry) => {
            mergeOne(entry, { status: 'error', reason: 'fetch-failed' }, into, previousOf(entry));
          });
          throw error;
        }
        if (batches === null) {
          group.forEach((entry) => {
            mergeOne(entry, { status: 'error', reason: 'timeout' }, into, previousOf(entry));
          });
          return;
        }
        mergeBatches(batches);
      };
      // Every entry in a group shares one vault address list and one
      // watch target (both are per-chain); the first entry carries them.
      const first = group[0];
      if (first === undefined) return;
      await Promise.all([
        runBatch(first.ownerAddresses, results, (entry) => entry.previous),
        first.watchTarget === undefined
          ? Promise.resolve()
          : runBatch([first.watchTarget], watchResults, (entry) => entry.watchPrevious),
      ]);
    };
    const pending: Array<Promise<void> | null> = tokens.map((token) => {
      const key = tokenKeyOf(token);
      const request = (tokenBalanceRequests.current[key] ?? 0) + 1;
      tokenBalanceRequests.current[key] = request;
      requests[key] = request;
      if (!current.current.enabledChains.includes(token.chain)) {
        startMerge[key] = { status: 'unavailable', reason: 'disabled' };
        watchStartMerge[key] = { status: 'unavailable', reason: 'disabled' };
        return null;
      }
      const address =
        current.current.vaultAddresses[token.chain][0] ??
        current.current.addresses[token.chain][0]?.address;
      if (!address) {
        startMerge[key] = { status: 'unavailable', reason: 'no-address' };
        watchStartMerge[key] = { status: 'unavailable', reason: 'no-address' };
        return null;
      }
      const previous = current.current.tokenBalances[key];
      const hasLastGood =
        previous !== undefined &&
        (previous.status === 'available' || previous.status === 'zero');
      if (hasLastGood) {
        startMerge[key] = { ...previous, refreshing: true, stale: false };
      } else if (previous === undefined || previous.status !== 'loading') {
        startMerge[key] = { status: 'loading' };
      }
      // A-F13: fresh-cache skip (vault side) — the token half of
      // the native skip (see runRefreshBalances). The row must be
      // fresh for this same main address and cover exactly one
      // owned address; `force` bypasses. No mode check: token rows
      // are mainnet-only by construction (the devnet early return
      // above means this code never runs in devnet, and the write
      // below only writes mainnet rows). A row written before the
      // last failed pass is never skipped: the failed pass re-runs
      // whole (see tokenFailedPassAt).
      const cachedToken = cachedTokens[key];
      const skipVault =
        !force
        && cachedToken !== undefined
        && cachedToken.address === address
        && Date.now() - cachedToken.fetchedAtMs <= BALANCE_FRESH_SKIP_MS
        && cachedToken.fetchedAtMs > tokenFailedPassAt.current
        && ownerAddressesFor(token.chain).length === 1;
      if (skipVault && cachedToken !== undefined) {
        skippedFreshAtMs = Math.max(skippedFreshAtMs ?? 0, cachedToken.fetchedAtMs);
        // Same rule as the native skip: replace a missing or older
        // in-state row with the cached row, keep a same-or-fresher
        // row exactly as it is, and drop the "refreshing" marker
        // either way — no fetch is coming for this token's vault
        // side. The row is fresh by the skip's own window, so it
        // lands fresh, not stale (see the native skip).
        if (
          previous !== undefined
          && (previous.status === 'available' || previous.status === 'zero')
          && (previous.fetchedAtMs ?? 0) >= cachedToken.fetchedAtMs
        ) {
          startMerge[key] = { ...previous, refreshing: false, stale: false };
        } else {
          startMerge[key] = {
            status: cachedToken.status,
            value: cachedToken.value,
            stale: false,
            fetchedAtMs: cachedToken.fetchedAtMs,
          };
        }
      }
      // Watch-only display programme: the watched address's token
      // balance for this token, when it is a second address beside
      // the vault's.
      const vaultAddress = current.current.vaultAddresses[token.chain][0];
      const watchedAddress = current.current.addresses[token.chain][0]?.address;
      const watchTarget =
        typeof vaultAddress === 'string' && vaultAddress !== '' &&
        typeof watchedAddress === 'string' && watchedAddress !== '' &&
        watchedAddress !== vaultAddress
          ? watchedAddress
          : undefined;
      const watchPrevious = current.current.watchTokenBalances[key];
      if (watchTarget === undefined) {
        watchStartMerge[key] = { status: 'unavailable', reason: 'no-address' };
      } else if (
        watchPrevious !== undefined &&
        (watchPrevious.status === 'available' || watchPrevious.status === 'zero')
      ) {
        watchStartMerge[key] = { ...watchPrevious, refreshing: true, stale: false };
      } else if (watchPrevious === undefined || watchPrevious.status !== 'loading') {
        watchStartMerge[key] = { status: 'loading' };
      }
      if (skipVault) {
        // A-F13: the vault side resolves from the cache (startMerge
        // above); only the watch side still fetches. A batched token
        // stays out of its chain's group plan: the group would
        // re-fetch the vault side for the whole chain.
        if (watchTarget === undefined) return null;
        return (async () => {
          await fetchTokenInto(token, [watchTarget], watchPrevious, request, key, watchResults);
        })();
      }
      if (batchedKeys.has(key)) {
        // Shared task: the first token of the chain is planned here,
        // the batch task itself is built after the loop from the
        // whole chain's plan (see below).
        const entry: TokenGroupEntry = {
          token,
          key,
          request,
          previous,
          watchPrevious,
          address,
          // W-03: the batch sums over every owned address.
          ownerAddresses: ownerAddressesFor(token.chain).map((entry) => entry.address),
          watchTarget,
        };
        const list = groupPlan.get(token.chain) ?? [];
        list.push(entry);
        groupPlan.set(token.chain, list);
        return null;
      }
      return (async () => {
        await Promise.all([
          // W-03: the per-token read sums over every owned address;
          // the watch read stays a single address.
          fetchTokenInto(token, ownerAddressesFor(token.chain).map((entry) => entry.address), previous, request, key, results),
          watchTarget === undefined
            ? Promise.resolve()
            : fetchTokenInto(token, [watchTarget], watchPrevious, request, key, watchResults),
        ]);
      })();
    });
    // Lane 3B: one Multicall3 batch per EVM chain for the batched tokens.
    for (const [chain, group] of groupPlan) {
      pending.push(fetchTokenGroupInto(chain, group));
    }
    if (Object.keys(startMerge).length > 0 || Object.keys(watchStartMerge).length > 0) {
      update(previous => ({
        ...previous,
        tokenBalances: { ...previous.tokenBalances, ...startMerge },
        watchTokenBalances: { ...previous.watchTokenBalances, ...watchStartMerge },
      }));
    }
    const settled = await Promise.allSettled(
      pending.filter((task): task is Promise<void> => task !== null),
    );
    const freshResults: Record<string, BalanceState> = {};
    const freshWatchResults: Record<string, BalanceState> = {};
    for (const key of Object.keys(results)) {
      const result = results[key];
      if (result !== undefined && tokenBalanceRequests.current[key] === requests[key]) {
        freshResults[key] = result;
      }
    }
    for (const key of Object.keys(watchResults)) {
      const result = watchResults[key];
      if (result !== undefined && tokenBalanceRequests.current[key] === requests[key]) {
        freshWatchResults[key] = result;
      }
    }
    // Lane W: persist the vault side's fresh token balances for the
    // next boot (same last-good rule as the native balance cache —
    // the fetch address: the vault's, else the watched main address
    // when there is no vault, exactly like the native cache; never
    // in devnet mode: the devnet early return above means this code
    // only runs on mainnet). One read-modify-write per refresh, not
    // one per token. A failed token keeps its previous cached value:
    // only ok results are written, and only when the fetch used the
    // main address. A-F13: the write used to require a vault address,
    // so a watch-only wallet never persisted token rows and its
    // fresh-cache skip above could never engage.
    try {
      const cachedTokensWrite = readCachedTokenBalances();
      const tokenByKey = new Map(tokens.map((token) => [tokenKeyOf(token), token]));
      let wrote = false;
      for (const key of Object.keys(freshResults)) {
        const result = freshResults[key];
        const token = tokenByKey.get(key);
        if (result === undefined || token === undefined) continue;
        if (result.status !== 'available' && result.status !== 'zero') continue;
        const fetchAddress =
          current.current.vaultAddresses[token.chain][0] ??
          current.current.addresses[token.chain][0]?.address;
        if (fetchAddress === undefined || result.value === undefined) continue;
        cachedTokensWrite[key] = {
          address: fetchAddress,
          status: result.status,
          value: result.value,
          fetchedAtMs: result.fetchedAtMs ?? Date.now(),
        };
        wrote = true;
      }
      if (wrote) saveCachedTokenBalances(cachedTokensWrite);
    } catch {
      // Cache writes are best-effort.
    }
    // The run settled: record when, so screens can show "Balances
    // updated HH:MM" — the freshness signal for the hero total.
    // Lane E (G9): same stamp rule as the native pass — advance
    // only on a fresh token landing, stamp a skipped fresh row's
    // fetch time when newer, otherwise keep the previous stamp.
    update(previous => ({
      ...previous,
      tokenBalances: { ...previous.tokenBalances, ...freshResults },
      watchTokenBalances: { ...previous.watchTokenBalances, ...freshWatchResults },
      tokenBalancesSettled: true,
      balancesUpdatedAtMs: landedFresh
        ? Date.now()
        : skippedFreshAtMs !== null &&
            (previous.balancesUpdatedAtMs === null ||
              skippedFreshAtMs > previous.balancesUpdatedAtMs)
          ? skippedFreshAtMs
          : previous.balancesUpdatedAtMs,
    }));
    // Phase 7 (7B-3): stamp the completed token pass before the
    // rejection re-throw below — same rule as the native pass: a
    // pass with any token in 'error' is never fresh. hadFailure is
    // the raw adapter outcome (see mergeResult), so a failed token
    // with a last-good value — stored stale-available — still counts.
    tokenPassLast.current = {
      atMs: Date.now(),
      fingerprint,
      hadFailure,
    };
    // A-F13: a failed pass re-runs whole — stamp it so the
    // fresh-cache skip will not serve its rows on the next pass
    // (see tokenFailedPassAt).
    if (hadFailure) tokenFailedPassAt.current = Date.now();
    for (const entry of settled) {
      if (entry.status === 'rejected') throw entry.reason;
    }
  }, [update, noteBalanceRateLimit, balanceBrakeActive, ownerAddressesFor]);

  // Phase 7 (7B-3, mount-fetch freshness guard): the guarded token
  // entry point — same join/skip/force rules as refreshBalances
  // above. The token fingerprint adds the enabled-chain set and the
  // token list, so adding a token or re-enabling its chain re-runs
  // the pass even inside the freshness window.
  const refreshTokenBalances = useCallback(async (options?: RefreshBalancesOptions) => {
    const force = options?.force === true;
    const fingerprint = tokenBalanceFingerprint();
    if (!force) {
      const inFlight = tokenPassInFlight.current;
      if (inFlight !== null && inFlight.fingerprint === fingerprint) {
        return inFlight.promise;
      }
      const last = tokenPassLast.current;
      if (
        last !== null &&
        last.fingerprint === fingerprint &&
        !last.hadFailure &&
        Date.now() - last.atMs < BALANCE_REFRESH_FRESHNESS_MS
      ) {
        return;
      }
    }
    const run = runRefreshTokenBalances(fingerprint, force, options?.bypassRateLimitBrake === true);
    tokenPassInFlight.current = { promise: run, fingerprint };
    try {
      await run;
    } finally {
      if (tokenPassInFlight.current?.promise === run) {
        tokenPassInFlight.current = null;
      }
    }
  }, [tokenBalanceFingerprint, runRefreshTokenBalances]);

  // Adding a watch-only wallet issues NO network request: import
  // is a purely local operation (validate, derive, persist). The
  // add-time balance/history refresh that used to live here is gone
  // on purpose (fix-import-err-name-not-resolved, 2026-11-29): it
  // fanned one 0x address out to every EVM chain's RPC endpoint —
  // two POSTs per endpoint (chain id, then balance), per-endpoint
  // failover, up to 3x retry — so a single import bought hundreds
  // of lottery tickets on third-party hosts, and any one host's DNS
  // failure logged a console error on a screen that shows no
  // balances. Token gaps, item 6 still holds — a wallet added after
  // boot must show its balances without a reload or a manual refresh
  // — but it is kept by the viewing screens now: useLiveBalances
  // refreshes on mount, so the dashboard and the asset list fetch as
  // soon as the user looks at them. (removeXpub below still
  // refreshes: wallet management shows balances.) These live below
  // refreshBalances/refreshHistory so their stable identities can
  // be listed as dependencies.
  // Iter25: explicit watch-only persistence with a result. The
  // state effect further down keeps memory and storage in step but
  // cannot report failure to the caller that just added a wallet.
  const persistXpubs = useCallback((xpubs: WalletState['xpubs']): boolean => {
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(xpubs));
      return true;
    } catch {
      return false;
    }
  }, []);

  const addXpub = useCallback(async (chain: ChainId, xpub: string, label: string) => {
    const request = ++additions.current[chain];
    const epoch = lifetime.current;
    const publicKey = xpub.trim();
    const { validateWatchOnlyImport } = await import('../engine/boundary');
    const validation = await validateWatchOnlyImport(chain, publicKey);
    if (!validation.ok) throw new Error(validation.message);
    if (epoch !== lifetime.current || request !== additions.current[chain]) return true;
    changed.current[chain] = true;
    const trimmedLabel = label.trim();
    if (trimmedLabel.length > LABEL_MAX_LENGTH) {
      throw new Error(`Label must be at most ${LABEL_MAX_LENGTH} characters.`);
    }
    // For TON, xpub holds the validated TON public address (see
    // contracts). TON has one address because its path is fully hardened.
    const wallet = { chain, xpub: publicKey, label: trimmedLabel, derivedCount: chain === 'ton' ? 1 : 5 };
    await putWallet(chain, wallet);
    // Iter25: report persistence. The xpub effect below swallows
    // write failures, so under full storage the add claimed success
    // and the wallet vanished on reload.
    return persistXpubs(current.current.xpubs);
  }, [putWallet, persistXpubs]);

  // Lane B (Finish the Product): add a plain public address watch-only,
  // fanned out to every chain in its family. One 0x address is the same
  // address on all sixty-four 0x EVM chains (Lane 80-APP), so importing
  // it watches all of
  // them; every other address family is a single chain. The stored value
  // is the address itself (derivedCount 1): refreshChain derives it via
  // the address branch of engine/boundary.ts deriveAddress, and the
  // balance/history/token refreshes then read it like any other
  // watch-only address — no per-chain special-casing downstream.
  // A chain that already has a watch-only entry is skipped, never
  // overwritten: replacing an extended-key entry with a single address
  // would silently drop its five derived addresses.
  const addWatchOnlyAddress = useCallback(async (chain: ChainId, address: string, label: string) => {
    const epoch = lifetime.current;
    const publicAddress = address.trim();
    const { validateWatchOnlyImport } = await import('../engine/boundary');
    const validation = await validateWatchOnlyImport(chain, publicAddress);
    if (!validation.ok) throw new Error(validation.message);
    if (validation.kind !== 'address') {
      throw new Error('Expected a public address for this import.');
    }
    if (epoch !== lifetime.current) return { added: [], skipped: [], persisted: true };
    const trimmedLabel = label.trim();
    if (trimmedLabel.length > LABEL_MAX_LENGTH) {
      throw new Error(`Label must be at most ${LABEL_MAX_LENGTH} characters.`);
    }
    const family = watchOnlyFamilyChains(chain);
    const added: ChainId[] = [];
    const skipped: ChainId[] = [];
    for (const familyChain of family) {
      if (current.current.xpubs[familyChain] !== null) {
        skipped.push(familyChain);
        continue;
      }
      ++additions.current[familyChain];
      changed.current[familyChain] = true;
      const wallet: WatchOnlyWallet = {
        chain: familyChain,
        xpub: publicAddress,
        label: trimmedLabel,
        derivedCount: 1,
      };
      // putWallet awaits refreshChain, which derives the address; the
      // awaits are sequential so a late family member cannot overwrite
      // an earlier one's state.
      await putWallet(familyChain, wallet);
      added.push(familyChain);
    }
    // No balance/history refresh here: see addXpub above — import
    // is local, and the viewing screens fetch on mount. (Lane B:
    // the viewing screens' 45 s poll now refreshes history too, so a
    // newly watched wallet's history lands within one poll tick of
    // opening a portfolio screen — no import-time fetch needed.)
    // Iter25: persisted reports the storage write (see addXpub).
    return { added, skipped, persisted: persistXpubs(current.current.xpubs) };
  }, [putWallet, persistXpubs]);

  const removeXpub = useCallback((chain: ChainId) => {
    ++additions.current[chain];
    changed.current[chain] = true;
    void putWallet(chain, null).finally(() => {
      // Lane 3C: a user action, still parallel — history runs through
      // its own 2-slot limiter now, never taking a balance slot.
      void refreshBalances().catch(() => {});
      void refreshHistory().catch(() => {});
    });
  }, [putWallet, refreshBalances, refreshHistory]);

  // Enable/disable one registry chain. Persisted (public data only) and
  // kept in registry order. Enabling re-fetches the chain's native
  // balance and its tokens; disabling hides its rows (AssetRows filters
  // on enabledChains) and marks its tokens unavailable/disabled.
  // Phase 8: the result is clamped to the template allowlist — the
  // Networks screen only lists allowed chains, and this is the backstop
  // for any other caller (a toggle for an excluded chain is a no-op).
  const setChainEnabled = useCallback((chain: ChainId, enabled: boolean) => {
    // Iter22: re-read the stored list before writing. Writing the
    // whole list from this tab's in-memory state lost a chain
    // another tab had just enabled (verified live: Abstract on in
    // tab A, ApeChain on in stale tab B, Abstract gone).
    const stored = readEnabledChains(
      undefined,
      templateDefaultChains() ?? DEFAULT_ENABLED_CHAINS,
    );
    const base = stored.length > 0 ? stored : current.current.enabledChains;
    // Iter75: at least one chain stays on. Disabling the last
    // enabled chain emptied the stored list, which read back
    // as corrupt and resurrected the defaults on reload; bulk
    // turn-off walked into the same empty list mid-walk and
    // silently did nothing. Networks explains this to the
    // user; this is the backstop for any other caller.
    if (!enabled && base.length === 1 && base[0] === chain) {
      return false;
    }
    const next = enabled
      ? [...base, chain]
      : base.filter((candidate) => candidate !== chain);
    const ordered = filterAllowedChains(
      SUPPORTED_CHAINS.filter((candidate) => next.includes(candidate)),
      { emptyMeansUnchanged: false },
    );
    const saved = writeEnabledChains(ordered);
    update(previous => ({ ...previous, enabledChains: ordered }));
    if (enabled) {
      void refreshBalances();
      void refreshTokenBalances();
    }
    return saved;
  }, [update, refreshBalances, refreshTokenBalances]);

  // Adds a user-verified token record (the Add Token dialog verifies
  // before calling). Duplicates are checked against the defaults AND
  // the custom list — adding USDC again must say "Already added", not
  // create a second row. Persisted (public data only), then its balance
  // is fetched.
  const addCustomToken = useCallback((record: TokenRecord) => {
    // Iter23: re-read the stored list before writing. Writing the
    // whole list from this tab's in-memory state lost a token
    // another tab had just added (the iter22 chain race, here).
    const stored = readCustomTokens();
    if (
      isDuplicateToken(
        [...DEFAULT_TOKENS, ...stored],
        record.chain,
        record.contract,
      )
    ) {
      return { ok: false as const, error: 'Already added' };
    }
    const result = addCustomTokenToList(stored, record);
    if ('error' in result) {
      return { ok: false as const, error: result.error };
    }
    // Iter16: a failed write must not read as "Token added" — the
    // token would vanish on reload. Refuse honestly instead.
    if (!writeCustomTokens(result.list)) {
      return {
        ok: false as const,
        error:
          'Not saved — storage is full or blocked on this device. Free space or use a normal window, then try again.',
      };
    }
    update(previous => ({ ...previous, customTokens: result.list }));
    void refreshTokenBalances();
    return { ok: true as const };
  }, [update, refreshTokenBalances]);

  // Remove a user-added token (Lane C §6b fix): the mirror of
  // addCustomToken — same persistence, same state update, same
  // balance refresh, so the row disappears everywhere at once.
  const removeCustomToken = useCallback((chain: ChainId, contract: string) => {
    // Iter23: re-read before writing (see addCustomToken) — a stale
    // tab removing one token must not resurrect another tab's
    // removal or drop its addition.
    const result = removeCustomTokenFromList(readCustomTokens(), chain, contract);
    if ('error' in result) {
      return { ok: false as const, error: result.error };
    }
    if (!writeCustomTokens(result.list)) {
      return {
        ok: false as const,
        error:
          'Not removed — storage is full or blocked on this device.',
      };
    }
    update(previous => ({ ...previous, customTokens: result.list }));
    void refreshTokenBalances();
    return { ok: true as const };
  }, [update, refreshTokenBalances]);

  // Vault-backed accounts. An xpub can never be upgraded into signing keys:
  // spending requires vault creation or mnemonic restoration. Watch-only xpubs
  // stay a separate, explicitly labelled account type (see xpubs above).
  // `selection` is explicit so setVaultAccount never derives with a stale
  // captured vaultAccount: the caller passes the new selection in the same
  // call that stores it. Other callers pass nothing and the current
  // selection from current.current is used.
  const refreshVaultAccounts = useCallback(async (selection?: {
    account: number;
    index: number;
  }, options?: VaultRefreshOptions) => {
    const request = ++vaultDerivations.current;
    // Lane D (FIX-ALL): attempt the prompt-free open FIRST. The old order
    // read computeVaultState() (in-memory lock state) before awaiting
    // autoUnlock(), and || short-circuited - so a call made before the
    // mount open effect finished bailed to the persisted-restore path
    // without ever attempting the open, even though the comment below
    // promised it restores the mnemonic. That made a boot re-derivation
    // silently no-op. openVaultIfPasswordless is idempotent: an already
    // open vault returns true at once, and a password vault returns false
    // without touching anything (the password is the only way in).
    const unlocked = await vault.openVaultIfPasswordless();
    const vaultState = computeVaultState();
    const profileIds = vault.safeVaultProfiles();
    const selected = selection ?? current.current.vaultAccount;
    const storedAccounts = syncedVaultAccounts();
    const passphraseNeeded = computePassphraseNeeded(vaultState);
    // Derivation needs the mnemonic in the vault closure.
    // openVaultIfPasswordless() opens it when it can (a passwordless
    // vault, e.g. after a reload); it returns false for a password vault
    // that is still locked. The BIP-39 session passphrase is never
    // persisted, so a passphrase wallet whose passphrase is unknown must
    // not re-derive: deriving with '' would produce (and persist) the
    // wrong addresses. In all of those cases the persisted public
    // addresses for this selection are still usable for public balance
    // reads (see VAULT_ADDRESSES_KEY). Any other selection has no
    // addresses in memory.
    const passphraseKnown =
      !isPassphraseUsed() || vault.getSessionPassphrase() !== '';
    if (
      vaultState !== 'unlocked' ||
      !passphraseKnown ||
      !unlocked
    ) {
      const persisted = readPersistedVaultAddresses(
        devnetEnabledRef.current ? VAULT_ADDRESSES_KEY_DEVNET : VAULT_ADDRESSES_KEY,
      );
      // While locked, derived addresses must remain hidden.
      const restored =
        vaultState === 'unlocked'
          && persisted !== null
          && persisted.account === selected.account
          && persisted.index === selected.index
          ? persisted.addresses
          : perChain<string[]>(() => []);
      update(previous => ({
        ...previous,
        vaultState,
        vaultHasPassword: vault.vaultHasPassword(),
        vaultProfileIds: profileIds,
        vaultAddresses: restored,
        vaultAccounts: storedAccounts,
        vaultAccountNames: syncedVaultAccountNames(),
        vaultPassphraseNeeded: passphraseNeeded,
        // W-03: while locked, derived addresses stay hidden — the
        // discovered receive addresses go with the main ones.
        discoveredReceiveAddresses: perChain<DiscoveredReceiveAddress[]>(() => []),
        // Iter22: a deleted vault leaves no balances/history in
        // state for a poll to re-cache under its addresses.
        ...(vaultState === 'no-vault'
          ? {
              balances: clearedBalances(),
              history: clearedHistory(),
              tokenBalances: {},
              balancesUpdatedAtMs: null,
              tokenBalancesSettled: false,
              receiveAddresses: perChain<string | null>(() => null),
            }
          : {}),
      }));
      return;
    }
    let derived: Record<ChainId, string>;
    try {
      const core = await loadVaultCore();
      // TEMPORARY devnet mode: derive the testnet addresses (BTC at
      // m/84'/1'/..., TON testnet-flagged) and persist them under the
      // separate devnet key — the mainnet record is never overwritten.
      const devnet = devnetEnabledRef.current;
      derived = await vault.withMnemonic((mnemonic) =>
        devnet
          ? core.deriveDevnetAddressesAt(
              mnemonic,
              // The passphrase lane (p13a) already landed: derive with the
              // session passphrase, never '' when one is in use.
              vault.getSessionPassphrase(),
              selected.account,
              selected.index,
            )
          : core.deriveAddressesAt(
              mnemonic,
              vault.getSessionPassphrase(),
              selected.account,
              selected.index,
            ),
      );
    } catch (error: unknown) {
      if (request !== vaultDerivations.current) return;
      update(previous => ({
        ...previous,
        vaultState,
        vaultHasPassword: vault.vaultHasPassword(),
        vaultProfileIds: profileIds,
        vaultAddresses: perChain<string[]>(() => []),
        vaultAccounts: storedAccounts,
        vaultAccountNames: syncedVaultAccountNames(),
        vaultPassphraseNeeded: passphraseNeeded,
        // W-03: a failed derivation leaves no addresses at all.
        discoveredReceiveAddresses: perChain<DiscoveredReceiveAddress[]>(() => []),
      }));
      throw error;
    }
    if (request !== vaultDerivations.current) return;
    const addresses = Object.fromEntries(
      ALL_CHAIN_IDS.map((chain) => [chain, [derived[chain]]]),
    ) as PerChain<string[]>;
    update(previous => ({
      ...previous,
      vaultState,
      vaultHasPassword: vault.vaultHasPassword(),
      vaultProfileIds: profileIds,
      vaultAddresses: addresses,
      vaultAccounts: storedAccounts,
      vaultAccountNames: syncedVaultAccountNames(),
      vaultPassphraseNeeded: false,
    }));
    // Persist the PUBLIC addresses only (never keys or the mnemonic), so a
    // reload or direct load can fetch balances/history without an unlock.
    // In devnet mode the devnet record is written; the mainnet record
    // is left untouched, so toggling off restores it.
    persistVaultAddresses(
      selected.account,
      selected.index,
      addresses,
      devnetEnabledRef.current ? VAULT_ADDRESSES_KEY_DEVNET : VAULT_ADDRESSES_KEY,
    );
    // W-03 (receive discovery): re-derive every address this wallet
    // rotated to (indices 1..receiveIndex per chain) and restore the
    // persisted discovered record for this account, so the balance /
    // history / token refreshes below aggregate them. Derivation is
    // grouped by index across chains (one deriveAddressesAt call per
    // index, like refreshReceiveAddresses), and only runs for indices
    // the user actually rotated to — an untouched wallet derives
    // nothing extra. The discovered record is mainnet-only: in devnet
    // mode the rotated addresses are derived in memory and never
    // persisted (a devnet BTC/TON address must never overwrite the
    // mainnet record), and the persisted mainnet record is not read.
    // A failure here never blocks the main addresses above: discovery
    // is best-effort, and the next unlock retries it.
    {
      const devnet = devnetEnabledRef.current;
      let discovered: DiscoveredReceiveState = devnet
        ? {}
        : readDiscoveredReceive(selected.account, selected.index);
      try {
        const core = await loadVaultCore();
        const indices = current.current.receiveIndices;
        const maxRotated = Math.max(
          0,
          ...ALL_CHAIN_IDS.map((chain) => indices[chain] ?? 0),
        );
        if (maxRotated > 0) {
          await vault.withMnemonicAsync(async (mnemonic) => {
            for (let index = 1; index <= maxRotated; index += 1) {
              const chainsAtIndex = ALL_CHAIN_IDS.filter(
                (chain) => (indices[chain] ?? 0) >= index,
              );
              if (chainsAtIndex.length === 0) continue;
              const all = devnet
                ? await core.deriveDevnetAddressesAt(
                    mnemonic,
                    vault.getSessionPassphrase(),
                    selected.account,
                    index,
                  )
                : await core.deriveAddressesAt(
                    mnemonic,
                    vault.getSessionPassphrase(),
                    selected.account,
                    index,
                  );
              for (const chain of chainsAtIndex) {
                discovered = withDiscoveredAddress(discovered, chain, {
                  index,
                  address: all[chain],
                });
              }
            }
          });
        }
      } catch {
        // Best-effort: the persisted record above still applies.
      }
      if (request !== vaultDerivations.current) return;
      if (!devnet) {
        writeDiscoveredReceive(selected.account, selected.index, discovered);
      }
      const discoveredState = perChain<DiscoveredReceiveAddress[]>(() => []);
      for (const chain of ALL_CHAIN_IDS) {
        if (discovered[chain] !== undefined) {
          discoveredState[chain] = discovered[chain] as DiscoveredReceiveAddress[];
        }
      }
      update(previous => ({
        ...previous,
        discoveredReceiveAddresses: discoveredState,
      }));
    }
    // Balances/history load in the background: this function returns as
    // soon as the derived addresses are in state, so the wallet shows
    // immediately. A failed background refresh leaves the per-chain
    // error/unavailable state (or the previous state) and the dashboard
    // Retry button re-runs it; it never throws here. The import flow
    // opts out (skipBackgroundRefresh): it must stay a local operation
    // with zero network requests, and the viewing screens fetch on
    // mount instead (useLiveBalances).
    if (!options?.skipBackgroundRefresh) {
      // Lane 3C: history runs only after balances settle (same rule
      // as the boot effect) — the dashboard total is never on
      // history's tail. The .finally() runs history even when a
      // balance fetch threw.
      void refreshBalances()
        .catch(() => {})
        .finally(() => {
          void refreshHistory().catch(() => {});
        });
    }
  }, [update, refreshBalances, refreshHistory]);

  // Switch the derived vault account. Validates like deriveAddressesAt
  // (which re-validates), stores the selection, then re-derives with the
  // NEW selection passed explicitly — never with captured state.
  // Deep programme: the receive counter is NOT reset on account
  // switch. It is one monotonic map; deleting it destroyed the
  // previous account's counter and switching back reissued index 1
  // (same address, two live payment pages). Gaps are harmless.
  const setVaultAccount = useCallback(async (account: number, index: number, options?: VaultRefreshOptions) => {
    if (!Number.isSafeInteger(account) || account < 0) {
      throw new RangeError('account must be a non-negative safe integer');
    }
    if (!Number.isSafeInteger(index) || index < 0 || index >= 0x80000000) {
      throw new RangeError(
        'index must be a non-negative safe integer below 0x80000000',
      );
    }
    const selection = { account, index };
    update(previous => ({
      ...previous,
      vaultAccount: selection,
      receiveIndices: previous.receiveIndices,
      receiveAddresses: perChain<string | null>(() => null),
      // W-03: discovered addresses belong to the account alone —
      // discovered addresses belong to it alone — refreshVaultAccounts
      // below restores the new account's own record (or nothing).
      discoveredReceiveAddresses: perChain<DiscoveredReceiveAddress[]>(() => []),
    }));
    await refreshVaultAccounts(selection, options);
  }, [update, refreshVaultAccounts]);

  // Lane C, item 7: switch to another account from the same phrase,
  // keeping the current address index.
  const selectVaultAccount = useCallback(async (account: number, options?: VaultRefreshOptions) => {
    await setVaultAccount(account, current.current.vaultAccount.index, options);
  }, [setVaultAccount]);

  // Lane C, items 6/7/17: create `count` NEW accounts from the vault
  // phrase (Account 1 exists → 10 more gives Account 2–11). Only public
  // index numbers are recorded; derivation happens on selection, so no
  // unlock is needed to create them. Returns the new indices.
  const createVaultAccounts = useCallback(async (count: number) => {
    if (!vault.hasVault()) {
      throw new Error('No vault exists yet. Create or import a wallet first.');
    }
    const merged = vault.nextVaultAccounts(current.current.vaultAccounts, count);
    const added = merged.filter(
      (account) => !current.current.vaultAccounts.includes(account),
    );
    try {
      vault.writeVaultAccounts(merged);
    } catch {
      // Iter27: never show the raw storage exception (it names the
      // internal key); the accounts were not saved.
      throw new Error(
        'Accounts not saved — storage is full or blocked on this device.',
      );
    }
    update(previous => ({ ...previous, vaultAccounts: merged }));
    return added;
  }, [update]);

  // Lane E, item 4a: rename one account. Only its label changes — the
  // phrase, the keys and every other account are untouched. Throws
  // when the account is not on record (the screen only offers rename
  // for listed accounts) or the name is over the length limit.
  const renameVaultAccount = useCallback((account: number, name: string) => {
    if (!current.current.vaultAccounts.includes(account)) {
      throw new Error('Account not found.');
    }
    // Iter23: stored names win over this tab's possibly stale map
    // (another tab may have renamed a different account); session-
    // only names for accounts not in storage survive the merge.
    const names = vault.renameAccountName(
      {
        ...current.current.vaultAccountNames,
        ...vault.readVaultAccountNames(),
      },
      account,
      name,
    );
    try {
      vault.writeVaultAccountNames(names);
    } catch {
      // Iter25: never show the raw storage exception (it names the
      // internal key); the name simply was not saved.
      throw new Error(
        'Name not saved — storage is full or blocked on this device.',
      );
    }
    update(previous => ({ ...previous, vaultAccountNames: names }));
  }, [update]);

  // Lane E, item 4a: delete one account from this wallet. Storage is
  // written BEFORE any switch, because setVaultAccount re-reads the
  // stored list through refreshVaultAccounts. Deleting the Current
  // account moves Current to the first remaining account (the lowest
  // index — Account 1 when it survives); deleting any other account
  // leaves Current where it is. The last account is refused: a vault
  // always keeps at least one account, and removing the only one is
  // what Delete vault (Security settings) is for. The vault itself is
  // never touched — only the accounts list and the names map change.
  const deleteVaultAccount = useCallback(async (account: number) => {
    if (!current.current.vaultAccounts.includes(account)) {
      throw new Error('Account not found.');
    }
    const remaining = current.current.vaultAccounts.filter(
      (entry) => entry !== account,
    );
    if (remaining.length === 0) {
      return { ok: false as const, reason: 'last-account' as const };
    }
    const names = vault.removeAccountName(
      current.current.vaultAccountNames,
      account,
    );
    try {
      vault.writeVaultAccounts(remaining);
      vault.writeVaultAccountNames(names);
    } catch {
      throw new Error(
        'Account not deleted — storage is full or blocked on this device.',
      );
    }
    update(previous => ({
      ...previous,
      vaultAccounts: remaining,
      vaultAccountNames: names,
    }));
    const wasCurrent = current.current.vaultAccount.account === account;
    const nextCurrent = wasCurrent
      ? (remaining[0] as number)
      : current.current.vaultAccount.account;
    if (wasCurrent) {
      await setVaultAccount(nextCurrent, current.current.vaultAccount.index);
    }
    return { ok: true as const, current: nextCurrent };
  }, [update, setVaultAccount]);

  // Lane C, item 8: (re-)derive the HD receive addresses for the current
  // account. Chains sharing one receive index are derived in a single
  // deriveAddressesAt call; Lane A: SOL and TON rotate through the same
  // call. A locked vault, or a passphrase the session does not know,
  // leaves every address unknown.
  const refreshReceiveAddresses = useCallback(async () => {
    // Lane D (FIX-ALL): own generation counter (see vaultDerivations
    // above) and the prompt-free open attempted before the state check,
    // for the same short-circuit reason as refreshVaultAccounts.
    const request = ++receiveDerivations.current;
    const selection = current.current.vaultAccount;
    const indices = current.current.receiveIndices;
    const passphraseKnown =
      !isPassphraseUsed() || vault.getSessionPassphrase() !== '';
    const unlocked = await vault.openVaultIfPasswordless();
    if (
      computeVaultState() !== 'unlocked' ||
      !passphraseKnown ||
      !unlocked
    ) {
      update(previous => ({
        ...previous,
        receiveAddresses: perChain<string | null>(() => null),
      }));
      return;
    }
    const out: PerChain<string | null> = perChain<string | null>(() => null);
    const rotatable = ALL_CHAIN_IDS.filter(
      (chain) => canRotateReceiveAddress(chain),
    );
    const byIndex = new Map<number, ChainId[]>();
    for (const chain of rotatable) {
      const index = indices[chain] ?? 0;
      const list = byIndex.get(index) ?? [];
      list.push(chain);
      byIndex.set(index, list);
    }
    try {
      const core = await loadVaultCore();
      const devnet = devnetEnabledRef.current;
      await vault.withMnemonicAsync(async (mnemonic) => {
        for (const [index, chains] of byIndex) {
          const all = devnet
            ? await core.deriveDevnetAddressesAt(
                mnemonic,
                vault.getSessionPassphrase(),
                selection.account,
                index,
              )
            : await core.deriveAddressesAt(
                mnemonic,
                vault.getSessionPassphrase(),
                selection.account,
                index,
              );
          for (const chain of chains) {
            out[chain] = all[chain];
          }
        }
      });
    } catch {
      if (request !== receiveDerivations.current) return;
      update(previous => ({
        ...previous,
        receiveAddresses: perChain<string | null>(() => null),
      }));
      return;
    }
    if (request !== receiveDerivations.current) return;
    update(previous => ({ ...previous, receiveAddresses: out }));
  }, [update]);

  // Lane C, item 8: advance one chain's receive index and derive its
  // fresh address. Lane A: every chain rotates, SOL and TON included.
  // W-03: the fresh address is recorded as a discovered receive
  // address at once (it is an owned address from the moment it is
  // shown), so a payment to it is picked up by the next balance /
  // history refresh without waiting for a re-derive on reload — and
  // the refresh below runs so the new address's (zero) balance lands
  // with the aggregate instead of lagging a poll behind.
  const nextReceiveAddress = useCallback(async (
    chain: ChainId,
    options?: { requireVerifiableProbe?: boolean },
  ) => {
    const previousIndices = { ...current.current.receiveIndices };
    const indices = { ...previousIndices };
    const advance = (first: boolean) => {
      if (isEvmTxChain(chain)) {
        // One EVM-group index: same 0x derivation on every EVM
        // chain, so per-chain counters issued the same address on
        // two networks. Allocate max over the group + 1 for all.
        let groupNext = 0;
        for (const evmChain of EVM_TX_CHAINS) {
          groupNext = Math.max(
            groupNext,
            nextReceiveIndex(
              evmChain,
              indices,
              first
                ? maxDiscoveredIndex(current.current.discoveredReceiveAddresses, evmChain)
                : indices[evmChain] ?? 0,
            ),
          );
        }
        for (const evmChain of EVM_TX_CHAINS) indices[evmChain] = groupNext;
      } else {
        indices[chain] = nextReceiveIndex(
          chain,
          indices,
          first
            ? maxDiscoveredIndex(current.current.discoveredReceiveAddresses, chain)
            : indices[chain] ?? 0,
        );
      }
    };
    const rollback = async () => {
      writeReceiveIndices(previousIndices);
      update(previous => ({ ...previous, receiveIndices: { ...previousIndices } }));
      await refreshReceiveAddresses();
    };
    // H3 cross-device reuse: probe the candidate before issuing,
    // on Receive rotation as well as payment creation (the first
    // version probed only the batched payment path and failed
    // open on adapter errors). Used indices are skipped; a probe
    // error fails closed with the index rolled back, so the
    // unchecked address is never issued. 'unverifiable' (no
    // history capability for this chain) issues for plain
    // rotation — most chains have no history read and rotation
    // must not break permanently; the balance read still ran.
    // Payment issuance passes requireVerifiableProbe and fails
    // closed there too. Devnet skips the probe.
    const skippedUsed: Array<{ index: number; address: string }> = [];
    let address: string | null | undefined;
    for (let attempt = 0; ; attempt += 1) {
      advance(attempt === 0);
      if (!writeReceiveIndices(indices)) {
        throw new Error('Could not save the new address on this device. Retry.');
      }
      update(previous => ({ ...previous, receiveIndices: { ...indices } }));
      await refreshReceiveAddresses();
      address = current.current.receiveAddresses[chain];
      if (address === null || address === undefined || address === '') break;
      if (devnetEnabledRef.current) break;
      const { resolveAdapter } = await loadAdapters();
      const probe = await probeCandidate(resolveAdapter(chain), address);
      if (probe === 'used') {
        if (attempt >= RECEIVE_DISCOVERY_GAP_LIMIT) {
          await rollback();
          throw new Error(
            'Every new address checked was already used. Look for older payments on this screen, then retry.',
          );
        }
        skippedUsed.push({ index: indices[chain] as number, address });
        continue;
      }
      if (probe === 'unknown') {
        await rollback();
        throw new Error(
          'Could not check whether the new address was already used. Check your connection and retry.',
        );
      }
      if (probe === 'unverifiable' && options?.requireVerifiableProbe) {
        await rollback();
        throw new Error(
          'Whether the new payment address was already used cannot be checked on this network yet, so it was not issued.',
        );
      }
      break;
    }
    const index = indices[chain] as number;
    if (address !== null && address !== undefined && address !== '') {
      const selection = current.current.vaultAccount;
      let discovered: DiscoveredReceiveState = {};
      for (const entryChain of ALL_CHAIN_IDS) {
        const entries = current.current.discoveredReceiveAddresses[entryChain];
        if (entries !== undefined && entries.length > 0) {
          discovered[entryChain] = [...entries];
        }
      }
      for (const skipped of skippedUsed) {
        discovered = withDiscoveredAddress(discovered, chain, skipped);
      }
      discovered = withDiscoveredAddress(discovered, chain, { index, address });
      if (!devnetEnabledRef.current) {
        writeDiscoveredReceive(selection.account, selection.index, discovered);
      }
      const discoveredState = perChain<DiscoveredReceiveAddress[]>(() => []);
      for (const entryChain of ALL_CHAIN_IDS) {
        if (discovered[entryChain] !== undefined) {
          discoveredState[entryChain] = discovered[entryChain] as DiscoveredReceiveAddress[];
        }
      }
      update(previous => ({
        ...previous,
        discoveredReceiveAddresses: discoveredState,
      }));
      void refreshBalances()
        .catch(() => {})
        .finally(() => {
          void refreshHistory().catch(() => {});
        });
    }
  }, [update, refreshReceiveAddresses, refreshBalances, refreshHistory, loadAdapters, probeCandidate]);

  // S6 (payment pages): the create flow needs the fresh address back,
  // not just the state update — the link is built from it at once.
  const createFreshReceiveAddress = useCallback(async (chain: ChainId) => {
    await nextReceiveAddress(chain, { requireVerifiableProbe: true });
    const address = current.current.receiveAddresses[chain];
    return address !== null && address !== undefined && address !== ''
      ? address
      : null;
  }, [nextReceiveAddress]);

  // L-02 (UI/UX REDO 2 residuals): the batched form of
  // createFreshReceiveAddress, for payment-create "all" mode. One
  // index bump per chain in a single write, ONE
  // refreshReceiveAddresses (one deriveAddressesAt per distinct
  // index value — two values for a fresh wallet, not one per
  // chain), one discovered-record write, one balance/history
  // refresh. The per-chain loop ran all of that per chain, so
  // all-mode creation (26 chains) did 26 full refreshes and 26
  // balance/history storms and never reached the ready state in
  // live preview (SG-QA L-02); the batch is the same work as a
  // single-chain creation. A single refresh also has no
  // generation-counter race to dodge — the S6-07 sequential fix
  // (b8b681b8) only mattered because concurrent refreshes discard
  // each other's results.
  const createFreshReceiveAddresses = useCallback(async (
    chains: ChainId[],
  ): Promise<Partial<Record<ChainId, string | null>>> => {
    const unique = [...new Set(chains)];
    const previousIndices = { ...current.current.receiveIndices };
    const indices = { ...previousIndices };
    if (unique.some((chain) => isEvmTxChain(chain))) {
      let groupNext = 0;
      for (const evmChain of EVM_TX_CHAINS) {
        groupNext = Math.max(
          groupNext,
          nextReceiveIndex(
            evmChain,
            indices,
            maxDiscoveredIndex(current.current.discoveredReceiveAddresses, evmChain),
          ),
        );
      }
      for (const evmChain of EVM_TX_CHAINS) indices[evmChain] = groupNext;
    }
    for (const chain of unique) {
      if (isEvmTxChain(chain)) continue;
      indices[chain] = nextReceiveIndex(
        chain,
        indices,
        maxDiscoveredIndex(current.current.discoveredReceiveAddresses, chain),
      );
    }
    // Lane B/H3 cross-device reuse: the index counter is
    // per-device, so the same phrase on another device re-issues
    // the same index/address. Probe each candidate on-chain
    // before issuing and skip indices already used (bounded by
    // the discovery gap limit); skipped addresses join the
    // discovered record below. Payment issuance fails closed: a
    // probe error ('unknown') or a chain whose use cannot be
    // checked ('unverifiable') rolls the indices back and throws
    // instead of issuing a possibly-used payment address — the
    // first version failed open here. Devnet skips the probe
    // (test addresses are expected to repeat).
    const skippedUsed: Array<{
      chain: ChainId;
      index: number;
      address: string;
    }> = [];
    const out: Partial<Record<ChainId, string | null>> = {};
    let anyAddress = false;
    for (let attempt = 0; ; attempt += 1) {
      if (!writeReceiveIndices(indices)) {
        throw new Error('Could not save the new address on this device. Retry.');
      }
      update(previous => ({ ...previous, receiveIndices: { ...indices } }));
      await refreshReceiveAddresses();
      anyAddress = false;
      for (const chain of unique) {
        const address = current.current.receiveAddresses[chain];
        const fresh =
          address !== null && address !== undefined && address !== ''
            ? address
            : null;
        out[chain] = fresh;
        if (fresh !== null) anyAddress = true;
      }
      if (!anyAddress || devnetEnabledRef.current) break;
      const { resolveAdapter } = await loadAdapters();
      const usedChains: ChainId[] = [];
      let probeFailure: 'unknown' | 'unverifiable' | null = null;
      await Promise.all(
        unique.map(async (chain) => {
          const address = out[chain];
          if (address === null || address === undefined) return;
          const probe = await probeCandidate(
            resolveAdapter(chain),
            address,
          );
          if (probe === 'used') usedChains.push(chain);
          else if (probe === 'unknown') probeFailure = 'unknown';
          else if (probe === 'unverifiable' && probeFailure === null) {
            probeFailure = 'unverifiable';
          }
        }),
      );
      if (probeFailure !== null) {
        writeReceiveIndices(previousIndices);
        update(previous => ({
          ...previous,
          receiveIndices: { ...previousIndices },
        }));
        await refreshReceiveAddresses();
        throw new Error(
          probeFailure === 'unknown'
            ? 'Could not check whether the new payment address was already used. Check your connection and retry.'
            : 'Whether the new payment address was already used cannot be checked on one of these networks yet, so it was not issued.',
        );
      }
      if (usedChains.length === 0) break;
      if (attempt >= RECEIVE_DISCOVERY_GAP_LIMIT) {
        writeReceiveIndices(previousIndices);
        update(previous => ({
          ...previous,
          receiveIndices: { ...previousIndices },
        }));
        await refreshReceiveAddresses();
        throw new Error(
          'Every new payment address checked was already used. Look for older payments on the Receive screen, then retry.',
        );
      }
      for (const chain of usedChains) {
        const address = out[chain];
        if (address !== null && address !== undefined) {
          skippedUsed.push({
            chain,
            index: indices[chain] as number,
            address,
          });
        }
      }
      if (usedChains.some((chain) => isEvmTxChain(chain))) {
        let groupNext = 0;
        for (const evmChain of EVM_TX_CHAINS) {
          groupNext = Math.max(
            groupNext,
            nextReceiveIndex(evmChain, indices, indices[evmChain] ?? 0),
          );
        }
        for (const evmChain of EVM_TX_CHAINS) indices[evmChain] = groupNext;
      }
      for (const chain of usedChains) {
        if (isEvmTxChain(chain)) continue;
        indices[chain] = nextReceiveIndex(
          chain,
          indices,
          indices[chain] ?? 0,
        );
      }
    }
    if (anyAddress) {
      const selection = current.current.vaultAccount;
      let discovered: DiscoveredReceiveState = {};
      for (const entryChain of ALL_CHAIN_IDS) {
        const entries = current.current.discoveredReceiveAddresses[entryChain];
        if (entries !== undefined && entries.length > 0) {
          discovered[entryChain] = [...entries];
        }
      }
      for (const skipped of skippedUsed) {
        discovered = withDiscoveredAddress(discovered, skipped.chain, {
          index: skipped.index,
          address: skipped.address,
        });
      }
      for (const chain of unique) {
        const address = out[chain];
        if (address !== null && address !== undefined) {
          discovered = withDiscoveredAddress(discovered, chain, {
            index: indices[chain] as number,
            address,
          });
        }
      }
      if (!devnetEnabledRef.current) {
        writeDiscoveredReceive(selection.account, selection.index, discovered);
      }
      const discoveredState = perChain<DiscoveredReceiveAddress[]>(() => []);
      for (const entryChain of ALL_CHAIN_IDS) {
        if (discovered[entryChain] !== undefined) {
          discoveredState[entryChain] = discovered[entryChain] as DiscoveredReceiveAddress[];
        }
      }
      update(previous => ({
        ...previous,
        discoveredReceiveAddresses: discoveredState,
      }));
      void refreshBalances()
        .catch(() => {})
        .finally(() => {
          void refreshHistory().catch(() => {});
        });
    }
    return out;
  }, [update, refreshReceiveAddresses, refreshBalances, refreshHistory, loadAdapters, probeCandidate]);

  // W-03 (receive discovery): scan one chain's receive indices past
  // the highest known one (the rotation index, or a previously
  // discovered one), up to the BIP-44 gap limit of 20 consecutive
  // unused addresses, and record every used address found. Used means
  // a non-zero balance or any history (a received-then-spent address
  // has a zero balance but must still stop the gap count). Runs only
  // while the vault is unlocked — derivation needs the phrase — and
  // throws otherwise. Found addresses join the discovered record and
  // the balance / history refresh below aggregates them; the caller
  // (Receive screen) reports the outcome, including a probe error,
  // which still keeps the addresses found before it.
  const discoverReceiveAddresses = useCallback(async (chain: ChainId): Promise<ReceiveScanResult> => {
    if (
      computeVaultState() !== 'unlocked' ||
      !(await vault.openVaultIfPasswordless())
    ) {
      throw new Error('Unlock your wallet to look for older payments.');
    }
    const selection = current.current.vaultAccount;
    const startIndex =
      Math.max(
        current.current.receiveIndices[chain] ?? 0,
        maxDiscoveredIndex(current.current.discoveredReceiveAddresses, chain),
      ) + 1;
    const { resolveAdapter } = await loadAdapters();
    const adapter = resolveAdapter(chain);
    if (!adapter) {
      throw new Error(`No adapter is available for ${chain}.`);
    }
    const result = await scanReceiveIndices(async (index) => {
      const core = await loadVaultCore();
      const devnet = devnetEnabledRef.current;
      let address: string | undefined;
      await vault.withMnemonicAsync(async (mnemonic) => {
        // L-42: derive only the scanned chain's address — the old code
        // derived all 95 chains per scanned index and used one.
        address = devnet
          ? await core.deriveDevnetAddressAt(
              mnemonic,
              vault.getSessionPassphrase(),
              chain,
              selection.account,
              index,
            )
          : await core.deriveAddressAt(
              mnemonic,
              vault.getSessionPassphrase(),
              chain,
              selection.account,
              index,
            );
      });
      if (address === undefined || address === '') {
        throw new Error('Could not derive an address for this index.');
      }
      const balance = await fetchWithRetry(() => adapter.getBalance(address as string));
      if (balance.status === 'ok' && BigInt(balance.data.valueBaseUnits) > 0n) {
        return { address: address as string, used: true };
      }
      if (balance.status !== 'ok' && balance.status !== 'unavailable') {
        throw new Error(balance.reason);
      }
      const history = await fetchWithRetry(() =>
        adapter.getHistory(address as string, RECEIVE_DISCOVERY_HISTORY_PROBE_LIMIT),
      );
      if (history.status === 'ok') {
        return { address: address as string, used: history.data.length > 0 };
      }
      if (history.status === 'unavailable') {
        return { address: address as string, used: false };
      }
      throw new Error(history.reason);
    }, startIndex, RECEIVE_DISCOVERY_GAP_LIMIT);
    if (result.found.length > 0) {
      let discovered: DiscoveredReceiveState = {};
      for (const entryChain of ALL_CHAIN_IDS) {
        const entries = current.current.discoveredReceiveAddresses[entryChain];
        if (entries !== undefined && entries.length > 0) {
          discovered[entryChain] = [...entries];
        }
      }
      for (const found of result.found) {
        discovered = withDiscoveredAddress(discovered, chain, found);
      }
      if (!devnetEnabledRef.current) {
        writeDiscoveredReceive(selection.account, selection.index, discovered);
      }
      const discoveredState = perChain<DiscoveredReceiveAddress[]>(() => []);
      for (const entryChain of ALL_CHAIN_IDS) {
        if (discovered[entryChain] !== undefined) {
          discoveredState[entryChain] = discovered[entryChain] as DiscoveredReceiveAddress[];
        }
      }
      update(previous => ({
        ...previous,
        discoveredReceiveAddresses: discoveredState,
      }));
      await refreshBalances().catch(() => {});
      await refreshHistory().catch(() => {});
    }
    return result;
  }, [update, loadAdapters, refreshBalances, refreshHistory]);

  // A vault's receive indices belong to its phrase: a new phrase starts
  // at index 0, and a deleted vault leaves nothing to rotate. Called by
  // the screens that create or delete a vault. W-03: the discovered
  // receive addresses belong to the same phrase, so they go with the
  // rotation — including the persisted record.
  const resetReceiveRotation = useCallback(() => {
    resetReceiveIndices();
    clearDiscoveredReceive();
    update(previous => ({
      ...previous,
      receiveIndices: {},
      receiveAddresses: perChain<string | null>(() => null),
      discoveredReceiveAddresses: perChain<DiscoveredReceiveAddress[]>(() => []),
    }));
  }, [update]);

  // Lane C (bot use case): export the current account's extended public
  // key for one chain. Locked vault → null (the screen hides the key).
  // The mnemonic is borrowed inside the vault closure and never leaves
  // this function; only the public key is returned.
  const exportAccountExtendedPublicKey = useCallback(
    async (chain: ChainId): Promise<string | null> => {
      if (
        computeVaultState() !== 'unlocked' ||
        !(await vault.openVaultIfPasswordless())
      ) {
        return null;
      }
      const core = await loadVaultCore();
      let result: string | null = null;
      await vault.withMnemonicAsync(async (mnemonic) => {
        result = await core.getAccountExtendedPublicKey(
          mnemonic,
          vault.getSessionPassphrase(),
          chain,
          current.current.vaultAccount.account,
        );
      });
      return result;
    },
    [],
  );

  // Iter70: when this tab's session began (mount or last
  // unlock), for the back-forward-cache lock recheck below.
  const sessionStartedAtRef = useRef(Date.now());

  const unlockVault = useCallback(async (password: string, passphrase = '') => {
    if (isPassphraseUsed() && !passphrase) {
      throw new Error('This wallet uses a passphrase. Enter it to unlock.');
    }
    await vault.unlock(password, passphrase);
    sessionStartedAtRef.current = Date.now();
    // Iter70: ask the browser not to evict Bawa storage, once
    // per profile (see storage-persistence.ts). Never blocks
    // or fails the unlock.
    void requestStoragePersistenceOnce().catch(() => undefined);
    await refreshVaultAccounts();
  }, [refreshVaultAccounts]);

  const lockVault = useCallback(
    (source: 'manual' | 'auto' | 'remote' = 'manual') => {
    ++vaultDerivations.current;
    ++receiveDerivations.current;
    vault.lock();
    // Iter21: a manual lock locks every open tab, not just this
    // one. Auto-lock stays per-tab (see lock-signal.ts).
    if (source === 'manual' && vault.vaultHasPassword()) {
      broadcastManualLock(window.localStorage, Date.now(), Math.random());
    }
    update(previous => ({
      ...previous,
      vaultState: computeVaultState(),
      vaultHasPassword: vault.vaultHasPassword(),
      vaultProfileIds: vault.safeVaultProfiles(),
      vaultAddresses: perChain<string[]>(() => []),
      vaultPassphraseNeeded: false,
      receiveAddresses: perChain<string | null>(() => null),
      // W-03: derived addresses stay hidden while locked — the
      // discovered receive addresses go with the main ones.
      discoveredReceiveAddresses: perChain<DiscoveredReceiveAddress[]>(() => []),
      balances: clearedBalances(),
      watchBalances: clearedBalances(),
      history: clearedHistory(),
      balancesUpdatedAtMs: null,
      tokenBalances: {},
      watchTokenBalances: {},
      tokenBalancesSettled: false,
    }));
    },
    [update],
  );

  // Iter21: hear a manual lock from another tab and lock here too.
  // Iter22: the same signal now also fires on delete / password
  // change / import-replace, so lock even when the vault is gone or
  // passwordless now, then refresh — no-vault after a delete,
  // prompt-free reopen only for a genuinely passwordless vault,
  // locked (new password) after a password change. Also sync the
  // enabled-chains list, the auto-lock setting and the selected
  // account, which all went stale across tabs (verified live).
  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (isLockSignalKey(event.key)) {
        if (!vault.isLocked()) {
          lockVault('remote');
        }
        void refreshVaultAccounts().catch(() => undefined);
        return;
      }
      if (event.key === ENABLED_CHAINS_KEY) {
        const read = readEnabledChains(
          undefined,
          templateDefaultChains() ?? DEFAULT_ENABLED_CHAINS,
        );
        const clamped = filterAllowedChains(read, {
          emptyMeansUnchanged: false,
        });
        if (clamped.length > 0) {
          update(previous => ({ ...previous, enabledChains: clamped }));
        }
        return;
      }
      if (event.key === AUTO_LOCK_ENABLED_KEY) {
        setAutoLockEnabledState(readAutoLockEnabled());
        return;
      }
      if (event.key === AUTO_LOCK_MINUTES_KEY) {
        setAutoLockMinutesState(readAutoLockMinutes());
        return;
      }
      // Iter23: custom tokens, account names, devnet mode and
      // watch-only wallets went stale across tabs (verified live
      // for devnet: tab A in devnet, tab B still handing out a
      // mainnet Receive address while storage said devnet).
      if (event.key === CUSTOM_TOKENS_KEY) {
        update(previous => ({
          ...previous,
          customTokens: readCustomTokens(),
        }));
        return;
      }
      if (event.key === vault.VAULT_ACCOUNT_NAMES_KEY) {
        update(previous => ({
          ...previous,
          vaultAccountNames: {
            ...previous.vaultAccountNames,
            ...syncedVaultAccountNames(),
          },
        }));
        return;
      }
      if (event.key === DEVNET_ENABLED_KEY) {
        const enabled = readDevnetEnabled();
        if (enabled !== devnetEnabledRef.current) {
          devnetEnabledRef.current = enabled;
          setDevnetEnabledState(enabled);
          void refreshVaultAccounts().catch(() => undefined);
        }
        return;
      }
      if (event.key === STORAGE_KEY) {
        // Watch-only wallets: adopt the stored map chain by chain
        // where it differs, so the write effect below rewrites the
        // same content and the tabs converge instead of ping-
        // ponging. Shape-checked; derivation failures are caught
        // by refreshChain like any stored wallet.
        try {
          if ((event.newValue ?? '').length > 262_144) return;
          const parsed: unknown = JSON.parse(event.newValue ?? '{}');
          if (!isRecord(parsed)) return;
          const next = { ...current.current.xpubs };
          const changedChains: ChainId[] = [];
          for (const chain of ALL_CHAIN_IDS) {
            const raw = parsed[chain];
            let wallet: WatchOnlyWallet | null = null;
            if (isRecord(raw)) {
              const { xpub, label, derivedCount } = raw as {
                xpub?: unknown;
                label?: unknown;
                derivedCount?: unknown;
              };
              // Iter46: cross-tab sync trusted more than boot —
              // any xpub/label string entered state and persisted
              // (401k chars live). Bound like the boot reader:
              // trimmed xpub, label over the cap dropped to ''.
              if (
                typeof xpub === 'string' &&
                xpub.trim() !== '' &&
                xpub.trim().length <= 512 &&
                typeof label === 'string' &&
                Number.isSafeInteger(derivedCount) &&
                (derivedCount as number) >= 1 &&
                (derivedCount as number) <= 20
              ) {
                const trimmedLabel = label.trim();
                wallet = {
                  chain,
                  xpub: xpub.trim(),
                  label:
                    trimmedLabel.length > LABEL_MAX_LENGTH
                      ? ''
                      : trimmedLabel,
                  derivedCount: derivedCount as number,
                };
              }
            }
            if (
              JSON.stringify(next[chain] ?? null) !==
              JSON.stringify(wallet)
            ) {
              next[chain] = wallet;
              changedChains.push(chain);
            }
          }
          if (changedChains.length > 0) {
            update(previous => ({ ...previous, xpubs: next }));
            for (const chain of changedChains) {
              void refreshChain(chain).catch(() => undefined);
            }
            void refreshBalances().catch(() => undefined);
          }
        } catch {
          // A corrupt record syncs nothing; this tab stays as it is.
        }
        return;
      }
      if (event.key === VAULT_ADDRESSES_KEY && !vault.isLocked()) {
        try {
          if ((event.newValue ?? '').length > 524_288) return;
          const parsed: unknown = JSON.parse(event.newValue ?? 'null');
          if (
            parsed !== null &&
            typeof parsed === 'object' &&
            'account' in parsed &&
            'index' in parsed
          ) {
            const account = (parsed as { account: unknown }).account;
            const index = (parsed as { index: unknown }).index;
            const currentSelection = current.current.vaultAccount;
            // Iter46: any safe integer (even negative) reached
            // setVaultAccount from another tab; bound account
            // like the vault record and index like the
            // persisted-address reader.
            if (
              Number.isSafeInteger(account) &&
              (account as number) >= 0 &&
              (account as number) <= 100_000 &&
              Number.isSafeInteger(index) &&
              (index as number) >= 0 &&
              (index as number) < 0x80000000 &&
              (account !== currentSelection.account ||
                index !== currentSelection.index)
            ) {
              void setVaultAccount(
                account as number,
                index as number,
              ).catch(() => undefined);
            }
          }
        } catch {
          // A corrupt record syncs nothing; this tab stays as it is.
        }
      }
    };
    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, [
    lockVault,
    refreshBalances,
    refreshChain,
    refreshVaultAccounts,
    setVaultAccount,
    update,
  ]);

  const setAutoLockMinutes = useCallback((minutes: number) => {
    if (!(AUTO_LOCK_OPTIONS as readonly number[]).includes(minutes)) return;
    // Iter26: a setting that cannot be stored must not appear
    // changed — reload and other tabs would disagree.
    if (!writeAutoLockMinutes(minutes)) {
      throw new Error(
        'Not saved — storage is full or blocked on this device.',
      );
    }
    setAutoLockMinutesState(minutes);
  }, []);

  // Toggling is a preference flip only. No key is stored or deleted anywhere:
  // the removed auto-unlock mechanism used to persist the derived key while
  // auto-lock was off, and that is gone (owner order 2026-11-28). Enabling
  // leaves the vault open in memory until the timer fires or the page
  // reloads; disabling while locked needs no password step any more.
  const setAutoLockEnabled = useCallback(async (enabled: boolean) => {
    if (!writeAutoLockEnabled(enabled)) {
      throw new Error(
        'Not saved — storage is full or blocked on this device.',
      );
    }
    setAutoLockEnabledState(enabled);
  }, []);

  // TEMPORARY devnet mode (mirrors setAutoLockEnabled). The ref is
  // updated before the re-derivation so refreshVaultAccounts (and the
  // balance/history refreshes it triggers) see the new mode at once.
  // Toggling off re-derives the mainnet addresses from the untouched
  // mainnet record.
  const setDevnetEnabled = useCallback(async (enabled: boolean) => {
    if (!writeDevnetEnabled(enabled)) {
      throw new Error(
        'Not saved — storage is full or blocked on this device.',
      );
    }
    devnetEnabledRef.current = enabled;
    setDevnetEnabledState(enabled);
    await refreshVaultAccounts();
  }, [refreshVaultAccounts]);

  // NO persisted deadline: the removed timer honored a stored deadline across
  // reloads, so an earlier-session deadline could fire minutes early even though
  // the setting said 5 minutes. Always count the FULL chosen duration from the
  // last unlock or activity, in the live session only.
  // A vault with no password never arms the timer: there is nothing to
  // lock, and locking it would be undone at once by the prompt-free open.
  // Iter70: a page restored from the back-forward cache
  // received no storage events while frozen, so a manual lock,
  // delete or vault replacement in another tab (iter21/22)
  // never reached it — Back restored the unlocked in-memory
  // session. Re-read the lock signal on a persisted pageshow
  // and apply it exactly as the storage-event path does.
  useEffect(() => {
    const onPageShow = (event: PageTransitionEvent) => {
      if (!event.persisted) return;
      const signalAt = readLockSignalTimestamp(window.localStorage);
      if (signalAt === null || signalAt <= sessionStartedAtRef.current) {
        return;
      }
      sessionStartedAtRef.current = Date.now();
      if (!vault.isLocked()) {
        lockVault('remote');
      }
      void refreshVaultAccounts().catch(() => undefined);
    };
    window.addEventListener('pageshow', onPageShow);
    return () => window.removeEventListener('pageshow', onPageShow);
  }, [lockVault, refreshVaultAccounts]);

  useEffect(() => {
    if (
      state.vaultState !== "unlocked" ||
      !autoLockEnabled ||
      !state.vaultHasPassword
    ) {
      return;
    }

    if (autoLockMinutes === 0) {
      const handleVisibilityChange = () => {
        if (document.visibilityState === "hidden") {
          lockVault('auto');
        }
      };

      const handlePageHide = () => {
        lockVault('auto');
      };

      document.addEventListener("visibilitychange", handleVisibilityChange);
      window.addEventListener("pagehide", handlePageHide);

      return () => {
        document.removeEventListener("visibilitychange", handleVisibilityChange);
        window.removeEventListener("pagehide", handlePageHide);
      };
    }

    // Iter69: a bare timer is delayed by hidden-tab throttling
    // and by device sleep, so the chosen minutes could pass with
    // the vault still open on return. Keep a deadline, reset it
    // on activity, and lock at once when the tab comes back
    // after it.
    let deadlineMs = Date.now() + autoLockDurationMs(autoLockMinutes);
    const armAutoLockTimer = () =>
      window.setTimeout(() => lockVault('auto'), autoLockDurationMs(autoLockMinutes));

    let autoLockTimerId = armAutoLockTimer();

    const handleActivity = () => {
      deadlineMs = Date.now() + autoLockDurationMs(autoLockMinutes);
      window.clearTimeout(autoLockTimerId);
      autoLockTimerId = armAutoLockTimer();
    };
    const checkDeadline = () => {
      if (Date.now() >= deadlineMs) lockVault('auto');
    };
    const handleVisibilityReturn = () => {
      if (document.visibilityState === "visible") checkDeadline();
    };

    window.addEventListener("pointerdown", handleActivity, { passive: true });
    window.addEventListener("keydown", handleActivity, { passive: true });
    window.addEventListener("wheel", handleActivity, { passive: true });
    document.addEventListener("visibilitychange", handleVisibilityReturn);
    window.addEventListener("focus", checkDeadline);
    window.addEventListener("pageshow", checkDeadline);

    return () => {
      window.removeEventListener("pointerdown", handleActivity);
      window.removeEventListener("keydown", handleActivity);
      window.removeEventListener("wheel", handleActivity);
      document.removeEventListener("visibilitychange", handleVisibilityReturn);
      window.removeEventListener("focus", checkDeadline);
      window.removeEventListener("pageshow", checkDeadline);
      window.clearTimeout(autoLockTimerId);
    };
  }, [state.vaultState, state.vaultHasPassword, autoLockEnabled, autoLockMinutes, lockVault]);


  useEffect(() => {
    let cancelled = false;
    const saved = readStored();
    // Lane G7: the putWallet calls below are awaited, not void —
    // refreshChain derives the watched addresses into state, and
    // hydrating only clears once every derivation has landed.
    // Fire-and-forget let the home route render Welcome for ~130ms
    // on a watch-only-only boot before the addresses arrived.
    void Promise.all(ALL_CHAIN_IDS.map(async chain => {
      const entry = saved[chain];
      if (changed.current[chain] || !isRecord(entry) || typeof entry.xpub !== 'string') return;
      const publicKey = entry.xpub.trim();
      // An over-long stored label is dropped to '' (T43 r2b Fix (b)):
      // restore-to-'' rather than truncation, so a persisted prefix of
      // a pasted secret is not kept. The persistence effect below then
      // overwrites the stored label with ''.
      const rawLabel = typeof entry.label === 'string' ? entry.label.trim() : '';
      const label = rawLabel.length > LABEL_MAX_LENGTH ? '' : rawLabel;
      try {
        const { validateWatchOnlyImport } = await import('../engine/boundary');
        const validation = await validateWatchOnlyImport(chain, publicKey);
        if (!cancelled && !changed.current[chain]) {
          if (validation.ok) {
            // For TON, xpub holds the validated TON public address (see
            // contracts). TON has one address because its path is fully hardened.
            const wallet = { chain, xpub: publicKey, label, derivedCount: chain === 'ton' ? 1 : 5 };
            await putWallet(chain, wallet);
          }
          // Keep well-formed non-account keys and labels visible and stored for
          // investigation. putWallet triggers refreshChain; deriveAddresses ->
          // deriveAddress enforces validateAccountKey and throws the not-account-key
          // message before deriving any addresses. refreshChain catches the error
          // and sets the chain to the error state with that message.
          else if (validation.reason === 'not-account-key') {
            const wallet = { chain, xpub: publicKey, label, derivedCount: chain === 'ton' ? 1 : 5 };
            await putWallet(chain, wallet);
          }
        }
      } catch {
        // Ignore corrupt or unverifiable entries; never restore unvalidated data.
      }
    })).then(() => {
      if (!cancelled) {
        setHydrated(true);
        update(previous => ({ ...previous, hydrating: false }));
      }
    });
    return () => {
      cancelled = true;
      ++lifetime.current;
      ALL_CHAIN_IDS.forEach(chain => { ++derivations.current[chain]; });
    };
  }, [putWallet, update]);

  // Vault open on mount: a passwordless vault is opened into the vault
  // closure with no prompt, so the vault is open from boot; a password
  // vault stays locked until the user unlocks it. First, the one-time
  // upgrade cleanup: any `bawa-vault-key` left by the removed auto-unlock
  // mechanism is deleted (it is never read). vaultState/vaultProfileIds
  // are read from storage at the same time (no vault -> 'no-vault'). The
  // public addresses rehydrated from storage in initialWalletState need
  // no unlock to be read; fresh derivation happens in refreshVaultAccounts
  // (e.g. setVaultAccount).
  useEffect(() => {
    let cancelled = false;
    vault.removeLegacyStoredKey();
    void vault.openVaultIfPasswordless().then(() => {
      if (cancelled) return;
      update(previous => ({
        ...previous,
        vaultState: computeVaultState(),
        vaultHasPassword: vault.vaultHasPassword(),
        vaultProfileIds: vault.safeVaultProfiles(),
        vaultAccounts: syncedVaultAccounts(),
        vaultAccountNames: syncedVaultAccountNames(),
        vaultPassphraseNeeded: computePassphraseNeeded(computeVaultState()),
      }));
    });
    return () => {
      cancelled = true;
    };
  }, [update]);

  useEffect(() => {
    if (!hydrated || typeof window === 'undefined') return;
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(state.xpubs));
    } catch {
      // Storage may be unavailable; keep validated public data in memory.
    }
  }, [hydrated, state.xpubs]);

  // Boot refresh (Lane G, Phase 3): once hydration finishes, balances and
  // history load for the rehydrated vault or watch-only addresses, so a
  // direct load or reload shows data without an unlock. History starts
  // only after balances settle (the Lane B balance-before-history rule).
  // Lane D (FIX-ALL): the boot ALSO re-derives the vault addresses when
  // the persisted record for the current mode/selection cannot serve
  // them - otherwise a reload strands the wallet with no addresses at
  // all. The strand is real: the devnet pill flips before its
  // re-derivation finishes, so navigating (or reloading) mid-derivation
  // kills the derivation before it persists the devnet record, and
  // nothing on the boot path re-derived - Receive settled on 'No
  // receiving address available for this chain' forever (E2E-02, 3 of 4
  // full runs; the immediate-reload probe reproduced 3/3). The
  // re-derivation runs beside the balance refresh, not before it, so
  // boot is not delayed behind a full derivation when the record is
  // present.
  useEffect(() => {
    if (!hydrated) return;
    // 1C-F02: reconcile pending broadcasts on boot, even when the
    // boot refresh below is skipped (fresh cache) or the vault is
    // locked — the lookups are public-indexer reads and need no keys.
    // The history-pass hook in refreshHistory covers every later pass.
    void reconcilePendingBroadcastsNow(devnetEnabledRef.current).catch(
      () => {},
    );
    void (async () => {
      await vault.openVaultIfPasswordless();
      if (computeVaultState() !== 'unlocked') return;
      // A passphrase wallet whose passphrase is unknown must not
      // re-derive: deriving with '' would produce (and persist) the
      // wrong addresses (same guard as refreshVaultAccounts).
      if (isPassphraseUsed() && vault.getSessionPassphrase() === '') return;
      const persisted = readPersistedVaultAddresses(
        devnetEnabledRef.current ? VAULT_ADDRESSES_KEY_DEVNET : VAULT_ADDRESSES_KEY,
      );
      const selection = current.current.vaultAccount;
      const hasAddresses =
        persisted !== null
        && persisted.account === selection.account
        && persisted.index === selection.index
        && ALL_CHAIN_IDS.some((chain) => persisted.addresses[chain].length > 0);
      if (!hasAddresses) {
        await refreshVaultAccounts().catch(() => {});
      }
    })();
    // Lane PERF: skip the boot refresh when there is nothing for it
    // to do. The guard reads STATE, not storage: a stored xpub that
    // fails validation never becomes an in-state wallet, yet the
    // initial state still starts that chain at 'loading', and only the
    // boot refresh resolves it out to 'unavailable'
    // (wallet-context-lane-g.test: "starts at loading when a stored
    // xpub may yield an address"). A storage-based guard was tried
    // first and broke that test: the persistence effect (declared
    // above, same hydrated commit) overwrites the stored xpubs with
    // the in-state ones - all null for the invalid key - before this
    // effect reads storage, so the guard saw "nothing stored" and
    // skipped the refresh that would have resolved the chain.
    // The state itself encodes the need: initialWalletState starts
    // balances/history at 'loading' exactly when a fetch may run, at
    // 'unavailable' when none can, and restores cached balances as
    // stale - so a refresh is needed iff some chain is loading or
    // holds a stale cached value. In the pure no-wallet case every
    // chain is 'unavailable' with no stale value, so skipping changes
    // nothing; the re-derivation path above refreshes on its own when
    // it derives addresses, and a wallet created or added later
    // refreshes through its own callers (createVaultAccounts, addXpub),
    // never this effect.
    const needsBootRefresh = ALL_CHAIN_IDS.some((chain) => {
      const balance = current.current.balances[chain];
      const history = current.current.history[chain];
      return (
        balance.status === 'loading' ||
        balance.stale === true ||
        history.status === 'loading' ||
        history.stale === true
      );
    });
    if (!needsBootRefresh) return;
    // Lane 3C: history runs only after balances settle — the
    // dashboard total is never on history's tail. The .finally() runs
    // history even when a balance fetch threw. (F4's parallel start
    // is gone: history renders from its last-good cache first, and
    // the fresh fetch follows balances.)
    void refreshBalances()
      .catch(() => {})
      .finally(() => {
        void refreshHistory().catch(() => {});
      });
  }, [hydrated, refreshBalances, refreshHistory, refreshVaultAccounts]);

  // Lane B (history lag, 2026-12-08): a settled native balance that
  // changes value means a receipt (or a send) landed on that chain —
  // the balance poll already reports it promptly, but history had no
  // equivalent trigger: it refreshed only at boot and on Activity
  // open, so a receipt mined after boot never reached Home Recent
  // Activity or the detail page's loaded-history check, however long
  // the user waited (a 0.00001 ETH receipt sat unlisted ~35 min while
  // the balance showed the new total). A changed balance now
  // force-refreshes history for exactly those chains, so the receipt
  // appears within one poll tick of the balance update. A chain arms
  // only on its first fresh (non-stale) settle: a cache-restored
  // (stale) value must not fire on the first live pass after boot, or
  // the boot refresh would double-fetch every chain, and a
  // loading/unavailable previous value never fires — the first settle
  // only sets the baseline. A failed pass leaves the baseline and the
  // armed flag untouched (its entry is not settled, or keeps the old
  // value stale), so a recovery that lands a changed value still
  // fires. History never feeds back into balances, so this cannot loop.
  const settledBalanceRef = useRef<
    Partial<Record<ChainId, { value: string; armed: boolean }>>
  >({});
  useEffect(() => {
    const changed: ChainId[] = [];
    for (const chain of ALL_CHAIN_IDS) {
      const entry = state.balances[chain];
      if (entry === undefined) continue;
      if (entry.status !== 'available' && entry.status !== 'zero') continue;
      const value = entry.value;
      if (typeof value !== 'string') continue;
      const prev = settledBalanceRef.current[chain];
      const fresh = entry.stale !== true;
      if (fresh) {
        if (prev !== undefined && prev.armed && prev.value !== value) {
          changed.push(chain);
        }
        settledBalanceRef.current[chain] = {
          value,
          armed: true,
        };
      } else if (prev === undefined) {
        // A stale first sighting (a cache restore) sets the baseline
        // without arming, so the first live pass after boot does not
        // fire on the restored value alone.
        settledBalanceRef.current[chain] = {
          value,
          armed: false,
        };
      }
    }
    if (changed.length === 0) return;
    void refreshHistory({ force: true, chains: changed }).catch(() => {});
  }, [state.balances, refreshHistory]);

  const value = useMemo<WalletContextValue>(() => ({
    ...state, selectedChain, setSelectedChain, addXpub, addWatchOnlyAddress, removeXpub, refreshChain,
    setVaultAccount, selectVaultAccount, createVaultAccounts,
    renameVaultAccount, deleteVaultAccount,
    refreshReceiveAddresses, nextReceiveAddress, createFreshReceiveAddress, createFreshReceiveAddresses, resetReceiveRotation,
    discoverReceiveAddresses, receiveIndexForAddress,
    exportAccountExtendedPublicKey,
    refreshVaultAccounts, refreshBalances, refreshHistory,
    historyLimit, loadMoreHistory,
    refreshTokenBalances, setChainEnabled, addCustomToken, removeCustomToken,
    lockVault, unlockVault, autoLockEnabled, autoLockMinutes, setAutoLockMinutes, setAutoLockEnabled,
    devnetEnabled, setDevnetEnabled,
  }), [state, selectedChain, addXpub, addWatchOnlyAddress, removeXpub, refreshChain, setVaultAccount, selectVaultAccount, createVaultAccounts, renameVaultAccount, deleteVaultAccount, refreshReceiveAddresses, nextReceiveAddress, createFreshReceiveAddress, createFreshReceiveAddresses, resetReceiveRotation, discoverReceiveAddresses, receiveIndexForAddress, exportAccountExtendedPublicKey, refreshVaultAccounts, refreshBalances, refreshHistory, historyLimit, loadMoreHistory, refreshTokenBalances, setChainEnabled, addCustomToken, removeCustomToken, lockVault, unlockVault, autoLockEnabled, autoLockMinutes, setAutoLockMinutes, setAutoLockEnabled, devnetEnabled, setDevnetEnabled]);
  return <WalletContext.Provider value={value}>{children}</WalletContext.Provider>;
}

export function useWallet(): WalletContextValue {
  const context = useContext(WalletContext);
  if (!context) throw new Error('useWallet must be used within a WalletProvider.');
  return context;
}
