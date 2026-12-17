// Pending-broadcast bookkeeping (repo-study Phase 3, item 28).
//
// Broadcast is live for EVM Send/swap (owner order 2026-11-29; send.tsx
// and swap.tsx record pending broadcasts here), and still DISABLED for the
// other mainnet adapters (BTC/TRX/TON/DOGE/LTC/SOL), which throw
// BROADCAST_DISABLED_MESSAGE. This module is the bookkeeping for an
// ambiguous broadcast, and nothing else:
//
// - persist the transaction hash + chain + nonce when a broadcast is
//   attempted, so an ambiguous broadcast (sent, but the acknowledgement
//   was lost) is not forgotten;
// - reconcile the list on the next load against an observation source
//   the caller supplies;
// - NEVER auto-resubmit. An ambiguous broadcast stays 'unknown' until
//   a human — or a confirmed observation — resolves it.
//
// The module never fetches, signs or broadcasts anything itself. The
// reconcile resolver is read-only by contract: it answers whether a
// hash is confirmed, not found, or still unknown, and — for an entry
// that stays — the next confirmation state to persist. The step owns
// the write; the resolver never writes to the store itself.
//
// 1C-F01/1C-F02 (Lane D, 2026-12-02): the reconcile step has a live
// caller now — state/pending-broadcast-reconcile.ts, run on boot and
// after every history pass from state/wallet-context.tsx.
//
// TEMPORARY devnet mode: the devnet record lives under a separate key
// (bawa-pending-broadcasts-devnet) with parallel record/list/remove/
// reconcile functions, so a devnet broadcast is never reconciled
// against mainnet observations or vice versa.
import type { ChainId } from '@bawa/contracts';
import { SUPPORTED_CHAINS } from '../wallet/chains';
import type { ConfirmationState } from '../engine/confirmation-policy';

export interface PendingBroadcast {
  txHash: string;
  chain: ChainId;
  nonce?: number;
  recordedAt: number;
  /** Always 'unknown' until reconciled: the broadcast may or may not have landed. */
  status: 'unknown';
  /**
   * 1C-F01: the confirmation state machine's current state for this
   * entry (see engine/confirmation-policy.ts transition()). Absent
   * until the first reconcile pass observes it. Persisted so a
   * transaction cannot skip inclusion: a first sighting of a
   * confirmed evaluation moves 'unknown' to 'included', and only a
   * second confirmed evaluation settles it to 'confirmed' (removed).
   */
  confirmationState?: ConfirmationState;
}

const STORAGE_KEY = 'bawa-pending-broadcasts';
const DEVNET_STORAGE_KEY = 'bawa-pending-broadcasts-devnet';
const MAX_ENTRIES = 50;

// One storage backend, decided once: localStorage when it works, an
// in-memory list otherwise. Never mix the two — a cleared localStorage
// must not resurrect entries from the memory copy. Mainnet and devnet
// records are separate stores under separate keys.
type BroadcastStore = { key: string; memory: PendingBroadcast[] };
const mainnetStore: BroadcastStore = { key: STORAGE_KEY, memory: [] };
const devnetStore: BroadcastStore = { key: DEVNET_STORAGE_KEY, memory: [] };

function storageWorks(): boolean {
  try {
    // Lane B C4: probe with a throwaway key, never the real one —
    // the old probe wrote STORAGE_KEY with '' when it was absent,
    // leaving a junk key behind (readStored then JSON.parse('')→[]).
    const probeKey = '__bawa_storage_probe__';
    window.localStorage.setItem(probeKey, '1');
    window.localStorage.removeItem(probeKey);
    return true;
  } catch {
    return false;
  }
}

const useLocalStorage = storageWorks();

function readStored(store: BroadcastStore): PendingBroadcast[] {
  if (!useLocalStorage) return [...store.memory];
  try {
    const raw = window.localStorage.getItem(store.key);
    // Iter50: writes cap at MAX_ENTRIES; bound the raw read.
    if (raw === null || raw.length > 262_144) return [];
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    // Iter44: stored records were trusted by type only — any
    // chain string, an unbounded hash, a negative or far-future
    // recordedAt, an unchecked confirmationState and an
    // unbounded array (writes cap at MAX_ENTRIES) all read
    // back, so crafted records meant thousands of sequential
    // reconcile lookups and bogus chains pending for ever.
    // Bound every field and cap the read at the write cap.
    if (parsed.length > 10_000) return [];
    return parsed
      .filter(
        (entry): entry is PendingBroadcast =>
          typeof entry === 'object' &&
          entry !== null &&
          typeof (entry as PendingBroadcast).txHash === 'string' &&
          (entry as PendingBroadcast).txHash !== '' &&
          (entry as PendingBroadcast).txHash.length <= 256 &&
          typeof (entry as PendingBroadcast).chain === 'string' &&
          (SUPPORTED_CHAINS as readonly string[]).includes(
            (entry as PendingBroadcast).chain,
          ) &&
          typeof (entry as PendingBroadcast).recordedAt === 'number' &&
          Number.isFinite((entry as PendingBroadcast).recordedAt) &&
          (entry as PendingBroadcast).recordedAt > 0 &&
          (entry as PendingBroadcast).recordedAt <= Date.now() + 60_000 &&
          ((entry as PendingBroadcast).confirmationState === undefined ||
            (entry as PendingBroadcast).confirmationState === 'seen' ||
            (entry as PendingBroadcast).confirmationState === 'included' ||
            (entry as PendingBroadcast).confirmationState === 'confirmed' ||
            (entry as PendingBroadcast).confirmationState === 'reorged' ||
            (entry as PendingBroadcast).confirmationState === 'unknown') &&
          // L-39: a stored record must carry the status enum and, when
          // present, an integer nonce. A hand-edited or older record with
          // a wrong status ('confirmed', a typo) or a fractional nonce
          // is dropped instead of being reconciled as a live broadcast.
          (entry as PendingBroadcast).status === 'unknown' &&
          ((entry as PendingBroadcast).nonce === undefined ||
            (Number.isSafeInteger((entry as PendingBroadcast).nonce) &&
              ((entry as PendingBroadcast).nonce as number) >= 0)),
      )
      .slice(-MAX_ENTRIES);
  } catch {
    return [];
  }
}

function writeStored(store: BroadcastStore, entries: PendingBroadcast[]): void {
  if (!useLocalStorage) {
    store.memory = [...entries];
    return;
  }
  try {
    window.localStorage.setItem(store.key, JSON.stringify(entries));
  } catch {
    // Storage failed mid-write; the in-memory copy is not promoted —
    // the next read retries localStorage rather than serving stale data.
  }
}

/**
 * Shared record step for the mainnet and devnet stores: build the
 * record, drop any earlier entry for the same hash + chain, append
 * (capped). The exported wrappers keep the two stores apart.
 */
function recordBroadcastInStore(
  store: BroadcastStore,
  entry: { txHash: string; chain: ChainId; nonce?: number },
): PendingBroadcast {
  // L-39: a bad nonce is dropped at write time, never stored — the
  // read filter would drop the whole record otherwise.
  const nonce =
    entry.nonce !== undefined &&
    Number.isSafeInteger(entry.nonce) &&
    entry.nonce >= 0
      ? entry.nonce
      : undefined;
  const recorded: PendingBroadcast = {
    txHash: entry.txHash,
    chain: entry.chain,
    ...(nonce !== undefined ? { nonce } : {}),
    recordedAt: Date.now(),
    status: 'unknown',
  };
  const rest = readStored(store).filter(
    (item) => !(item.txHash === recorded.txHash && item.chain === recorded.chain),
  );
  writeStored(store, [...rest, recorded].slice(-MAX_ENTRIES));
  return recorded;
}

/**
 * Shared reconcile step for the mainnet and devnet stores: confirmed
 * entries are removed (they settled); anything else stays pending,
 * with the resolver's next confirmation state persisted when it
 * advanced. This never resubmits a transaction.
 */
async function reconcileBroadcastsInStore(
  store: BroadcastStore,
  resolve: (entry: PendingBroadcast) => Promise<BroadcastReconcileOutcome>,
): Promise<{ confirmed: number; stillUnknown: number }> {
  const entries = readStored(store);
  let confirmed = 0;
  const remaining: PendingBroadcast[] = [];
  for (const entry of entries) {
    const outcome = await resolve(entry);
    if (outcome.resolution === 'confirmed') {
      confirmed += 1;
    } else {
      remaining.push(
        outcome.nextState === undefined
          ? entry
          : { ...entry, confirmationState: outcome.nextState },
      );
    }
  }
  writeStored(store, remaining);
  return { confirmed, stillUnknown: remaining.length };
}

/** Record a broadcast attempt. Re-recording the same hash + chain replaces it. */
export function recordPendingBroadcast(entry: {
  txHash: string;
  chain: ChainId;
  nonce?: number;
}): PendingBroadcast {
  return recordBroadcastInStore(mainnetStore, entry);
}

export function listPendingBroadcasts(): PendingBroadcast[] {
  return readStored(mainnetStore);
}

export function removePendingBroadcast(txHash: string, chain: ChainId): void {
  writeStored(
    mainnetStore,
    readStored(mainnetStore).filter(
      (item) => !(item.txHash === txHash && item.chain === chain),
    ),
  );
}

/** TEMPORARY devnet mode: the parallel devnet record, separate key. */
export function recordPendingBroadcastDevnet(entry: {
  txHash: string;
  chain: ChainId;
  nonce?: number;
}): PendingBroadcast {
  return recordBroadcastInStore(devnetStore, entry);
}

export function listPendingBroadcastsDevnet(): PendingBroadcast[] {
  return readStored(devnetStore);
}

export function removePendingBroadcastDevnet(
  txHash: string,
  chain: ChainId,
): void {
  writeStored(
    devnetStore,
    readStored(devnetStore).filter(
      (item) => !(item.txHash === txHash && item.chain === chain),
    ),
  );
}

type BroadcastResolution = 'confirmed' | 'not-found' | 'unknown';

/**
 * What one reconcile resolution answers: whether the entry settled,
 * and — for an entry that stays — the next confirmation state to
 * persist. The resolver never writes: the reconcile step owns the
 * write, so a resolution cannot corrupt the store. This never
 * resubmits a transaction.
 */
export type BroadcastReconcileOutcome = {
  resolution: BroadcastResolution;
  nextState?: ConfirmationState;
};

/**
 * Reconcile every pending broadcast against a read-only resolver.
 * Confirmed entries are removed (they settled); anything else stays
 * pending. This never resubmits a transaction.
 */
export async function reconcilePendingBroadcasts(
  resolve: (entry: PendingBroadcast) => Promise<BroadcastReconcileOutcome>,
): Promise<{ confirmed: number; stillUnknown: number }> {
  return reconcileBroadcastsInStore(mainnetStore, resolve);
}

/** TEMPORARY devnet mode: reconcile the devnet record only. */
export async function reconcilePendingBroadcastsDevnet(
  resolve: (entry: PendingBroadcast) => Promise<BroadcastReconcileOutcome>,
): Promise<{ confirmed: number; stillUnknown: number }> {
  return reconcileBroadcastsInStore(devnetStore, resolve);
}
