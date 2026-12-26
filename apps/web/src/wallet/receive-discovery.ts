// Receive-address discovery (audit W-03, 2026-11-30).
//
// "New address" on the Receive screen derives index 1, 2, ... from the
// vault phrase, but balances, history and Send only ever read index 0 —
// funds sent to a rotated address were invisible and unspendable in
// this wallet (the keys exist, so the funds were recoverable with other
// tooling, but the wallet showed them as missing). This module is the
// discovery half of the fix:
//
// - Every address the wallet itself rotated to (indices 1..receiveIndex)
//   is an owned address: it is recorded here and always included in the
//   balance / history / token reads, so a payment to it lands in the
//   dashboard total and in history the next refresh.
// - Addresses the wallet never showed (used by other tooling from the
//   same phrase) are found by an on-demand gap-limit scan: probe
//   indices upward from the highest known one and stop after
//   RECEIVE_DISCOVERY_GAP_LIMIT (20, the BIP-44 gap limit) consecutive
//   unused addresses. An address counts as used when its balance is
//   non-zero OR it has any history (a received-then-spent address has a
//   zero balance but must still stop the gap count).
// - Send spends from a discovered address through the same signers,
//   which take the address index (see wallet/send.ts `addressIndex`):
//   one address funds one send, so the signing key is always the single
//   key at that address's path. No multi-key transaction is ever built.
//
// Only public addresses are stored here (never keys or the mnemonic).
// The record is keyed by vault account + address index, so switching
// accounts never leaks one account's receiving addresses into another's.

import type { ChainId } from '../engine/boundary';
import { isRecord } from './guards';
import type { AdapterTx } from './adapters/types';

/** BIP-44 gap limit: stop a scan after this many consecutive unused addresses. */
export const RECEIVE_DISCOVERY_GAP_LIMIT = 20;

/** How many history rows the scan reads per address: one is enough to tell used from unused. */
export const RECEIVE_DISCOVERY_HISTORY_PROBE_LIMIT = 1;

export interface DiscoveredReceiveAddress {
  /** HD receive index (1, 2, ... — index 0 is the main address and is never listed here). */
  index: number;
  address: string;
}

/** Per-chain discovered (rotated or scanned) receive addresses, index 1 and up. */
export type DiscoveredReceiveState = Partial<
  Record<ChainId, DiscoveredReceiveAddress[]>
>;

export const RECEIVE_DISCOVERY_KEY = 'bawa-discovered-receive:v1';

function isStoredAddress(value: unknown): value is string {
  return typeof value === 'string' && value.length > 0 && value.length <= 512;
}

/** Iter45: caps aligned with the vault account-index cap. */
const MAX_DISCOVERED_INDEX = 100_000;
const MAX_DISCOVERED_PER_CHAIN = 1000;
const MAX_DISCOVERED_ACCOUNTS = 256;

/**
 * Validate one account's `chains` record into a DiscoveredReceiveState.
 * Anything malformed is dropped, never thrown. Shared by the v1
 * (single-record) and v2 (per-account map) readers.
 */
function parseChainsRecord(value: unknown): DiscoveredReceiveState {
  const out: DiscoveredReceiveState = {};
  if (!isRecord(value)) return out;
  // The record's own keys are iterated (not a registry list — the
  // screen tests mock the chains module partially, and a registry
  // import here would break them at load time; see ALL_CHAIN_IDS in
  // state/wallet-context.tsx). Keys are written only by the context
  // from real ChainIds; an unknown key in storage is inert — no
  // chain lookup ever matches it — and is dropped on the next write.
  // Iter45: chain keys, entries per chain and the index
  // itself were unbounded, and dedupe was O(n^2) — a crafted
  // record froze the read. Bound all three; dedupe by Set.
  for (const chain of Object.keys(value).slice(0, 200) as ChainId[]) {
    if (chain.length > 32) continue;
    const entries: unknown = value[chain];
    if (!Array.isArray(entries)) continue;
    const kept: DiscoveredReceiveAddress[] = [];
    const seen = new Set<number>();
    for (const entry of (entries as unknown[]).slice(0, 10_000)) {
      if (!isRecord(entry)) continue;
      if (
        typeof entry.index !== 'number' ||
        !Number.isSafeInteger(entry.index) ||
        entry.index < 1 ||
        entry.index > MAX_DISCOVERED_INDEX
      ) {
        continue;
      }
      if (!isStoredAddress(entry.address)) continue;
      if (seen.has(entry.index)) continue;
      seen.add(entry.index);
      kept.push({ index: entry.index, address: entry.address });
      if (kept.length >= MAX_DISCOVERED_PER_CHAIN) break;
    }
    if (kept.length > 0) {
      kept.sort((a, b) => a.index - b.index);
      out[chain] = kept;
    }
  }
  return out;
}

function accountKey(account: number, index: number): string {
  return `${account}:${index}`;
}

function isAccountKey(value: string): boolean {
  // Iter41: Number(part) accepted "0x0", "1e2", " 1 " and
  // "01", so a record could be kept under a key the
  // canonical "account:index" lookup never finds and its
  // discovered addresses were orphaned. Canonical decimal
  // parts only, as written by accountKey above.
  const parts = value.split(':');
  return (
    parts.length === 2 &&
    parts.every((part) => /^(0|[1-9]\d{0,14})$/.test(part))
  );
}

/**
 * Read every stored account's record as a map keyed by "account:index".
 * Understands both shapes: v2 `{version: 2, accounts: {key: {chains}}}`
 * and the legacy v1 single record `{version: 1, account, index, chains}`
 * (migrated into the map on the next write). Anything malformed is
 * dropped, never thrown.
 */
function readAllStoredAccounts(): Record<string, DiscoveredReceiveState> {
  try {
    if (typeof window === 'undefined') return {};
    const raw = window.localStorage.getItem(RECEIVE_DISCOVERY_KEY);
    if (raw === null || raw.length > 4_000_000) return {};
    const parsed: unknown = JSON.parse(raw);
    if (!isRecord(parsed)) return {};
    if (parsed.version === 2 && isRecord(parsed.accounts)) {
      const out: Record<string, DiscoveredReceiveState> = {};
      // Iter45: bound the account walk.
      for (const key of Object.keys(parsed.accounts).slice(
        0,
        MAX_DISCOVERED_ACCOUNTS,
      )) {
        if (!isAccountKey(key)) continue;
        const entry: unknown = parsed.accounts[key];
        // Each account entry is `{chains: {...}}`; a bare chains
        // record is tolerated too.
        const chains = isRecord(entry) ? (entry.chains ?? entry) : undefined;
        const state = parseChainsRecord(chains);
        if (Object.keys(state).length > 0) out[key] = state;
      }
      return out;
    }
    if (
      parsed.version === 1 &&
      typeof parsed.account === 'number' &&
      Number.isSafeInteger(parsed.account) &&
      parsed.account >= 0 &&
      parsed.account <= MAX_DISCOVERED_INDEX &&
      typeof parsed.index === 'number' &&
      Number.isSafeInteger(parsed.index) &&
      parsed.index >= 0 &&
      parsed.index <= MAX_DISCOVERED_INDEX
    ) {
      const state = parseChainsRecord(parsed.chains);
      if (Object.keys(state).length === 0) return {};
      return { [accountKey(parsed.account, parsed.index)]: state };
    }
    return {};
  } catch {
    return {};
  }
}

/**
 * Read the persisted discovered addresses for one vault account.
 * Anything malformed is dropped (an empty record), never thrown.
 * The stored record is a map keyed per (account, index), so one
 * account's addresses are never overwritten by another's (1A-F09).
 */
export function readDiscoveredReceive(
  account: number,
  index: number,
): DiscoveredReceiveState {
  return readAllStoredAccounts()[accountKey(account, index)] ?? {};
}

export function writeDiscoveredReceive(
  account: number,
  index: number,
  state: DiscoveredReceiveState,
): void {
  try {
    if (typeof window === 'undefined') return;
    // Preserve every other account's record: the stored value is a
    // map keyed per (account, index), and only this account's entry
    // is replaced (1A-F09 — the old single-record write destroyed
    // account A's addresses when account B rotated or scanned).
    const accounts = readAllStoredAccounts();
    const key = accountKey(account, index);
    const chains: Partial<Record<ChainId, DiscoveredReceiveAddress[]>> = {};
    for (const chain of Object.keys(state) as ChainId[]) {
      const entries = state[chain];
      if (entries !== undefined && entries.length > 0) {
        chains[chain] = [...entries].sort((a, b) => a.index - b.index);
      }
    }
    if (Object.keys(chains).length === 0) {
      delete accounts[key];
    } else {
      accounts[key] = chains;
    }
    window.localStorage.setItem(
      RECEIVE_DISCOVERY_KEY,
      JSON.stringify({ version: 2, accounts }),
    );
  } catch {
    // Persistence is best-effort; the in-memory record still works.
  }
}

export function clearDiscoveredReceive(): void {
  try {
    if (typeof window === 'undefined') return;
    window.localStorage.removeItem(RECEIVE_DISCOVERY_KEY);
  } catch {
    // Best-effort; the in-memory record is cleared by the caller.
  }
}

/**
 * Merge one address into a chain's discovered list (by index — a
 * re-derived address replaces the stored one for its index, so a
 * derivation drift can never leave two addresses for one index).
 * Returns a new state object; the input is untouched.
 */
export function withDiscoveredAddress(
  state: DiscoveredReceiveState,
  chain: ChainId,
  entry: DiscoveredReceiveAddress,
): DiscoveredReceiveState {
  const previous = state[chain] ?? [];
  const next = previous.filter((kept) => kept.index !== entry.index);
  next.push({ index: entry.index, address: entry.address });
  next.sort((a, b) => a.index - b.index);
  return { ...state, [chain]: next };
}

/** Highest discovered index for a chain (0 when none is discovered). */
export function maxDiscoveredIndex(
  state: DiscoveredReceiveState,
  chain: ChainId,
): number {
  const entries = state[chain] ?? [];
  let max = 0;
  for (const entry of entries) {
    if (entry.index > max) max = entry.index;
  }
  return max;
}

/**
 * Every owned address for a chain, main address first: index 0 plus
 * each discovered index, in index order. The balance / history / token
 * reads sum over exactly this list.
 */
export function ownerReceiveAddresses(
  mainAddress: string | undefined,
  discovered: DiscoveredReceiveAddress[] | undefined,
): Array<{ index: number; address: string }> {
  const out: Array<{ index: number; address: string }> = [];
  if (mainAddress !== undefined && mainAddress !== '') {
    out.push({ index: 0, address: mainAddress });
  }
  for (const entry of discovered ?? []) {
    if (!out.some((kept) => kept.address === entry.address)) {
      out.push({ index: entry.index, address: entry.address });
    }
  }
  return out;
}

/**
 * Sum smallest-unit balances. Returns null when any value is not an
 * unsigned decimal integer string — the caller fails closed on null
 * instead of summing a guessed number.
 */
export function sumBaseUnits(values: string[]): string | null {
  try {
    let total = 0n;
    for (const value of values) {
      // Iter41: 1,000-digit bound, as in tryBigInt.
      if (value.length > 1_000 || !/^[0-9]+$/.test(value)) return null;
      total += BigInt(value);
    }
    return total.toString();
  } catch {
    return null;
  }
}

/**
 * Merge histories from several owned addresses into one list: deduped
 * by transaction hash, newest first (unknown timestamps last), capped
 * at `limit` rows. A transaction that touched two owned addresses
 * (an internal move) appears once. Hash-less rows (Aptos: the adapter
 * returns no hash) dedupe on amount + timestamp instead (R5) — keying
 * them on hash alone dropped all but the first.
 */
export function mergeHistories(
  lists: AdapterTx[][],
  limit = 25,
): AdapterTx[] {
  const seen = new Set<string>();
  const merged: AdapterTx[] = [];
  for (const list of lists) {
    for (const tx of list) {
      // R5 (Lane B): same rule as incomingTxMergeKey in payment-pages.ts.
      const key =
        tx.hash === '' ? `|${tx.amountBaseUnits}|${tx.timestamp ?? ''}` : tx.hash;
      if (seen.has(key)) continue;
      seen.add(key);
      merged.push(tx);
    }
  }
  merged.sort((a, b) => {
    if (a.timestamp === null && b.timestamp === null) return 0;
    if (a.timestamp === null) return 1;
    if (b.timestamp === null) return -1;
    return b.timestamp - a.timestamp;
  });
  return merged.slice(0, limit);
}

export interface ReceiveScanProbe {
  address: string;
  /** Used = non-zero balance OR any history (received-then-spent still counts). */
  used: boolean;
}

export interface ReceiveScanResult {
  /** Addresses found used, in index order. */
  found: DiscoveredReceiveAddress[];
  /** Highest index probed (inclusive). */
  scannedTo: number;
  /** 'gap' when the scan stopped on the gap limit, 'error' when a probe threw. */
  stopped: 'gap' | 'error';
  /** The probe error, when stopped is 'error'. */
  error?: string;
}

/**
 * Gap-limit scan over receive indices. `probe` derives the address
 * for an index and reports whether it was ever used; it may throw
 * (network / derivation failure), which stops the scan with
 * `stopped: 'error'` — the addresses found so far are still returned,
 * and the caller records them before reporting the error. Probing
 * stops after `gapLimit` consecutive unused addresses (default 20):
 * a used address resets the gap count. `startIndex` is the first
 * index to probe (the caller passes one past the highest known index,
 * so known addresses are never re-probed).
 */
export async function scanReceiveIndices(
  probe: (index: number) => Promise<ReceiveScanProbe>,
  startIndex: number,
  gapLimit: number = RECEIVE_DISCOVERY_GAP_LIMIT,
): Promise<ReceiveScanResult> {
  if (
    !Number.isSafeInteger(startIndex) ||
    startIndex < 1 ||
    !Number.isSafeInteger(gapLimit) ||
    gapLimit < 1
  ) {
    throw new RangeError('scanReceiveIndices needs startIndex >= 1 and gapLimit >= 1');
  }
  const found: DiscoveredReceiveAddress[] = [];
  let consecutiveUnused = 0;
  let index = startIndex;
  let scannedTo = startIndex - 1;
  while (consecutiveUnused < gapLimit) {
    let probeResult: ReceiveScanProbe;
    try {
      probeResult = await probe(index);
    } catch (error: unknown) {
      return {
        found,
        scannedTo,
        stopped: 'error',
        error: error instanceof Error ? error.message : 'Scan failed.',
      };
    }
    scannedTo = index;
    if (probeResult.used) {
      found.push({ index, address: probeResult.address });
      consecutiveUnused = 0;
    } else {
      consecutiveUnused += 1;
    }
    index += 1;
  }
  return { found, scannedTo, stopped: 'gap' };
}

/** Structural adapter slice the candidate probe needs. */
export interface CandidateProbeAdapter {
  getBalance(address: string): Promise<{
    status: string;
    data?: { valueBaseUnits: string };
  }>;
  getHistory(
    address: string,
    limit: number,
  ): Promise<{ status: string; data?: readonly unknown[] }>;
}

/**
 * Lane B/H3 cross-device reuse probe: is this candidate fresh
 * address already used on-chain? The receive index counter is
 * per-device, so the same phrase on a second device (or after a
 * storage wipe) re-issues index 1 and the same address for a new
 * payment — an earlier payment to it then sits on the new
 * invoice. Probing the candidate before issuing skips indices
 * another device already used.
 *
 * Four outcomes, never collapsed (H3 fix, 2026-12-24 reverify —
 * the first version returned `false` for every failure, so a
 * provider error silently issued a possibly-used address):
 *   - 'used': definitive evidence — non-zero balance or any
 *     history row. Skip this index.
 *   - 'unused': both reads answered and both are empty. Issue.
 *   - 'unknown': a read errored/threw or answered malformed, so
 *     reuse can neither be proved nor excluded. Callers must
 *     fail closed (retry), never issue on this.
 *   - 'unverifiable': no adapter, or a read reports the
 *     capability itself unavailable for this chain (the codebase
 *     semantics of 'unavailable': not configured, vs 'error':
 *     transient). Payment issuance fails closed on this too;
 *     plain Receive rotation may issue with the residual named
 *     at the call site, because most chains have no history
 *     capability and rotation must not break permanently.
 */
export type CandidateProbeResult =
  | 'used'
  | 'unused'
  | 'unknown'
  | 'unverifiable';

export async function probeCandidateAddress(
  adapter: CandidateProbeAdapter | null | undefined,
  address: string,
): Promise<CandidateProbeResult> {
  if (!adapter || address === '') return 'unverifiable';
  let balanceState: 'zero' | 'unknown' | 'unverifiable' = 'unknown';
  try {
    const balance = await adapter.getBalance(address);
    if (balance.status === 'ok') {
      if (
        balance.data !== undefined &&
        /^\d+$/.test(balance.data.valueBaseUnits)
      ) {
        if (BigInt(balance.data.valueBaseUnits) > 0n) return 'used';
        balanceState = 'zero';
      }
    } else if (balance.status === 'unavailable') {
      balanceState = 'unverifiable';
    }
  } catch {
    balanceState = 'unknown';
  }
  let historyState: 'empty' | 'unknown' | 'unverifiable' = 'unknown';
  try {
    const history = await adapter.getHistory(
      address,
      RECEIVE_DISCOVERY_HISTORY_PROBE_LIMIT,
    );
    if (history.status === 'ok' && history.data !== undefined) {
      if (history.data.length > 0) return 'used';
      historyState = 'empty';
    } else if (history.status === 'unavailable') {
      historyState = 'unverifiable';
    }
  } catch {
    historyState = 'unknown';
  }
  if (balanceState === 'unknown' || historyState === 'unknown') {
    return 'unknown';
  }
  if (balanceState === 'unverifiable' || historyState === 'unverifiable') {
    return 'unverifiable';
  }
  return 'unused';
}

/** Definitive-use check only; see probeCandidateAddress for issuance decisions. */
export async function isCandidateAddressUsed(
  adapter: CandidateProbeAdapter | null | undefined,
  address: string,
): Promise<boolean> {
  return (await probeCandidateAddress(adapter, address)) === 'used';
}


/**
 * N4: account-level discovery with the same gap limit as receive-index
 * discovery. Probes account indices from `startAccount` upward and stops
 * after RECEIVE_DISCOVERY_GAP_LIMIT consecutive unused accounts, so a
 * restore can find accounts beyond index 0 without scanning forever.
 * The probe decides what "used" means for the chain being restored.
 */
export async function scanAccountIndices(
  probe: (account: number) => Promise<boolean>,
  startAccount = 0,
  gapLimit: number = RECEIVE_DISCOVERY_GAP_LIMIT,
): Promise<{ usedAccounts: number[]; scanned: number }> {
  const usedAccounts: number[] = [];
  let unusedRun = 0;
  let scanned = 0;
  for (let account = startAccount; unusedRun < gapLimit; account += 1) {
    scanned += 1;
    if (await probe(account)) {
      usedAccounts.push(account);
      unusedRun = 0;
    } else {
      unusedRun += 1;
    }
  }
  return { usedAccounts, scanned };
}
