// @vitest-environment jsdom
// The live caller for the confirmation policy (1C-F01) and the
// boot/pass consumer for the pending-broadcast store (1C-F02).
// Lookups are stubbed (no network, no indexer); the canonical-hash
// and solidified-block fetches run against a stubbed global fetch.
// Nothing here sends, resubmits or broadcasts.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  listPendingBroadcasts,
  listPendingBroadcastsDevnet,
  recordPendingBroadcast,
  recordPendingBroadcastDevnet,
} from './pending-broadcasts';
import {
  reconcilePendingBroadcastsNow,
  resolvePendingBroadcast,
} from './pending-broadcast-reconcile';
import type { TrackedTx } from '../wallet/tracker';

const HASH_A = 'aa'.repeat(32);
const HASH_B = 'bb'.repeat(32);

function trackedTx(overrides: Partial<TrackedTx> = {}): TrackedTx {
  return {
    hash: 'tx-1',
    chain: 'btc',
    networkId: 'bip122:000000000019d6689c085ae165831e93',
    status: 'confirmed',
    statusLabel: 'confirmed',
    confirmations: 6,
    blockHeight: 100,
    blockHash: HASH_A,
    tipHeight: 105,
    from: null,
    to: null,
    amountBaseUnits: '1000',
    feeBaseUnits: null,
    timestamp: null,
    explorerUrl: 'https://mempool.space/tx/tx-1',
    source: 'mempool.space',
    fetchedAt: Date.now(),
    ...overrides,
  };
}

function lookupOk(tx: TrackedTx) {
  return vi.fn(async () => ({ status: 'ok' as const, data: tx }));
}

beforeEach(() => {
  localStorage.clear();
  // Canonical-hash fetch (BTC/LTC) reads .text(); the TRX
  // solidified fetch reads .json(). One stub serves both.
  vi.stubGlobal(
    'fetch',
    vi.fn(async () => ({
      ok: true,
      status: 200,
      text: async () => HASH_A,
      json: async () => ({
        block_header: { raw_data: { number: 200 } },
      }),
    })),
  );
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe('resolvePendingBroadcast', () => {
  it('BTC at 1 confirmation is included, not settled — the entry stays (1C-F01)', async () => {
    const entry = recordPendingBroadcast({ txHash: 'tx-1', chain: 'btc' });
    const outcome = await resolvePendingBroadcast(entry, {
      lookup: lookupOk(trackedTx({ tipHeight: 100, confirmations: 1 })),
    });
    expect(outcome.resolution).toBe('unknown');
    // 1C-F03: the first on-chain sighting persists 'included' — the
    // two-pass design needs it, or the 6-confirmation sighting would
    // land on 'unknown' and only reach 'included', never settle.
    expect(outcome.nextState).toBe('included');
  });

  it('BTC at 6 confirmations with a matching canonical hash settles on the second sighting (1C-F01)', async () => {
    const entry = recordPendingBroadcast({ txHash: 'tx-1', chain: 'btc' });
    const lookup = lookupOk(trackedTx());
    const first = await resolvePendingBroadcast(entry, { lookup });
    // transition() cannot skip inclusion: unknown -> included.
    expect(first).toEqual({
      resolution: 'unknown',
      nextState: 'included',
    });
    const second = await resolvePendingBroadcast(
      { ...entry, confirmationState: 'included' },
      { lookup },
    );
    expect(second).toEqual({ resolution: 'confirmed' });
  });

  it('BTC with a canonical-hash mismatch is reorged and stays (1C-F01)', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({
        ok: true,
        status: 200,
        text: async () => HASH_B,
        json: async () => ({}),
      })),
    );
    const entry = recordPendingBroadcast({ txHash: 'tx-1', chain: 'btc' });
    const outcome = await resolvePendingBroadcast(entry, {
      lookup: lookupOk(trackedTx()),
    });
    expect(outcome.resolution).toBe('unknown');
    // R1 (Lane B): the reorg is now recorded — the entry stays for
    // human review with state 'reorged' instead of silently keeping
    // its previous state.
    expect(outcome.nextState).toBe('reorged');
  });

  it('BTC with a failed canonical fetch fails closed to unknown (1C-F01)', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => { throw new Error('no network'); }));
    const entry = recordPendingBroadcast({ txHash: 'tx-1', chain: 'btc' });
    const outcome = await resolvePendingBroadcast(entry, {
      lookup: lookupOk(trackedTx()),
    });
    expect(outcome.resolution).toBe('unknown');
  });

  it('BTC with an incomplete observation (no block hash) never confirms (1C-F01)', async () => {
    const entry = recordPendingBroadcast({ txHash: 'tx-1', chain: 'btc' });
    const outcome = await resolvePendingBroadcast(entry, {
      lookup: lookupOk(trackedTx({ blockHash: null })),
    });
    expect(outcome.resolution).toBe('unknown');
  });

  it('TRX below the solidified block stays; at/above it settles on the second sighting (1C-F01)', async () => {
    const trx = trackedTx({
      chain: 'trx',
      blockHeight: 100,
      blockHash: null,
      tipHeight: null,
      confirmations: null,
      source: 'trongrid',
    });
    const entry = recordPendingBroadcast({ txHash: 'tx-1', chain: 'trx' });
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({
        ok: true,
        status: 200,
        text: async () => '',
        json: async () => ({
          block_header: { raw_data: { number: 99 } },
        }),
      })),
    );
    const below = await resolvePendingBroadcast(entry, {
      lookup: lookupOk(trx),
    });
    expect(below.resolution).toBe('unknown');
    // 1C-F03: as for BTC above — the below-solidified sighting is an
    // on-chain observation, so it persists 'included'.
    expect(below.nextState).toBe('included');
    // The solidified block catches up: the next pass observes the
    // confirmed evaluation and advances unknown -> included.
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({
        ok: true,
        status: 200,
        text: async () => '',
        json: async () => ({
          block_header: { raw_data: { number: 200 } },
        }),
      })),
    );
    const first = await resolvePendingBroadcast(entry, {
      lookup: lookupOk(trx),
    });
    expect(first.nextState).toBe('included');
    const second = await resolvePendingBroadcast(
      { ...entry, confirmationState: 'included' },
      { lookup: lookupOk(trx) },
    );
    expect(second.resolution).toBe('confirmed');
  });

  it('a failed transaction is terminal and settles at once (1C-F02)', async () => {
    const entry = recordPendingBroadcast({ txHash: 'tx-1', chain: 'eth' });
    const outcome = await resolvePendingBroadcast(entry, {
      lookup: lookupOk(
        trackedTx({ chain: 'eth', status: 'failed', statusLabel: 'error' }),
      ),
    });
    expect(outcome).toEqual({ resolution: 'confirmed' });
  });

  it('an EVM confirmed lookup settles on the second sighting via the indexer status (1C-F01)', async () => {
    const entry = recordPendingBroadcast({ txHash: 'tx-1', chain: 'eth' });
    const lookup = lookupOk(trackedTx({ chain: 'eth' }));
    const first = await resolvePendingBroadcast(entry, { lookup });
    expect(first.nextState).toBe('included');
    const second = await resolvePendingBroadcast(
      { ...entry, confirmationState: 'included' },
      { lookup },
    );
    expect(second.resolution).toBe('confirmed');
  });

  it('a pending lookup is seen, not settled (1C-F02)', async () => {
    const entry = recordPendingBroadcast({ txHash: 'tx-1', chain: 'eth' });
    const outcome = await resolvePendingBroadcast(entry, {
      lookup: lookupOk(
        trackedTx({ chain: 'eth', status: 'pending', blockHeight: null }),
      ),
    });
    expect(outcome.resolution).toBe('unknown');
  });

  it('a not-found lookup and a throwing lookup both fail closed (1C-F02)', async () => {
    const entry = recordPendingBroadcast({ txHash: 'tx-1', chain: 'eth' });
    const notFound = await resolvePendingBroadcast(entry, {
      lookup: vi.fn(async () => ({ status: 'not-found' as const })),
    });
    expect(notFound.resolution).toBe('unknown');
    const throwing = await resolvePendingBroadcast(entry, {
      lookup: vi.fn(async () => { throw new Error('boom'); }),
    });
    expect(throwing.resolution).toBe('unknown');
    expect(listPendingBroadcasts()).toHaveLength(1);
  });
});

describe('reconcilePendingBroadcastsNow', () => {
  it('removes settled entries and persists the advanced state for kept ones (1C-F02)', async () => {
    recordPendingBroadcast({ txHash: 'tx-1', chain: 'btc' });
    recordPendingBroadcast({ txHash: 'tx-2', chain: 'btc' });
    const lookup = vi.fn(async (chain: string, hash: string) => {
      if (hash === 'tx-1') return { status: 'ok' as const, data: trackedTx({ hash: 'tx-1' }) };
      return { status: 'not-found' as const };
    });
    const first = await reconcilePendingBroadcastsNow(false, { lookup });
    expect(first).toEqual({ confirmed: 0, stillUnknown: 2 });
    expect(listPendingBroadcasts()[0]?.confirmationState).toBe('included');
    const second = await reconcilePendingBroadcastsNow(false, { lookup });
    expect(second).toEqual({ confirmed: 1, stillUnknown: 1 });
    expect(listPendingBroadcasts().map((entry) => entry.txHash)).toEqual([
      'tx-2',
    ]);
  });

  it('an empty store resolves immediately with no lookups (1C-F02)', async () => {
    const lookup = vi.fn();
    const outcome = await reconcilePendingBroadcastsNow(false, { lookup });
    expect(outcome).toEqual({ confirmed: 0, stillUnknown: 0 });
    expect(lookup).not.toHaveBeenCalled();
  });

  it('reconciles the devnet store only when devnet is set (1C-F02)', async () => {
    recordPendingBroadcast({ txHash: 'tx-main', chain: 'eth' });
    recordPendingBroadcastDevnet({ txHash: 'tx-dev', chain: 'eth' });
    const lookup = lookupOk(trackedTx({ chain: 'eth', hash: 'tx-dev' }));
    const first = await reconcilePendingBroadcastsNow(true, { lookup });
    expect(first).toEqual({ confirmed: 0, stillUnknown: 1 });
    const second = await reconcilePendingBroadcastsNow(true, { lookup });
    expect(second).toEqual({ confirmed: 1, stillUnknown: 0 });
    expect(listPendingBroadcastsDevnet()).toHaveLength(0);
    expect(listPendingBroadcasts()).toHaveLength(1);
  });

  it('concurrent calls join the in-flight run instead of doubling lookups (1C-F02)', async () => {
    recordPendingBroadcast({ txHash: 'tx-1', chain: 'eth' });
    const lookup = lookupOk(trackedTx({ chain: 'eth' }));
    const [a, b] = await Promise.all([
      reconcilePendingBroadcastsNow(false, { lookup }),
      reconcilePendingBroadcastsNow(false, { lookup }),
    ]);
    expect(a).toEqual(b);
    expect(lookup).toHaveBeenCalledTimes(1);
  });
});
