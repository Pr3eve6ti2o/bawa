// @vitest-environment jsdom
// Receive-address discovery (audit W-03): gap-limit scan, aggregation
// helpers and persistence. Pure logic — no vault, no network.
import { describe, expect, it, beforeEach } from 'vitest';
import {
  RECEIVE_DISCOVERY_GAP_LIMIT,
  clearDiscoveredReceive,
  isCandidateAddressUsed,
  probeCandidateAddress,
  maxDiscoveredIndex,
  mergeHistories,
  ownerReceiveAddresses,
  readDiscoveredReceive,
  scanReceiveIndices,
  sumBaseUnits,
  withDiscoveredAddress,
  writeDiscoveredReceive,
} from './receive-discovery';
import type { AdapterTx } from './adapters/types';

beforeEach(() => {
  localStorage.clear();
});

describe('sumBaseUnits', () => {
  it('sums smallest-unit values, including zeros', () => {
    expect(sumBaseUnits(['100', '0', '250'])).toBe('350');
    expect(sumBaseUnits(['0'])).toBe('0');
    expect(sumBaseUnits([])).toBe('0');
  });

  it('fails closed on a non-integer value instead of guessing', () => {
    expect(sumBaseUnits(['100', '1.5'])).toBeNull();
    expect(sumBaseUnits(['100', '-5'])).toBeNull();
    expect(sumBaseUnits(['100', ''])).toBeNull();
  });

  it('refuses a value beyond the 1,000-digit bound (Iter41)', () => {
    expect(sumBaseUnits(['9'.repeat(1_001)])).toBeNull();
    expect(sumBaseUnits(['9'.repeat(1_000)])).toBe('9'.repeat(1_000));
  });
});

describe('mergeHistories', () => {
  const tx = (hash: string, timestamp: number | null): AdapterTx => ({
    hash,
    chain: 'eth',
    networkId: 'eip155:1',
    direction: 'in',
    amountBaseUnits: '1',
    counterparty: null,
    timestamp,
    status: 'confirmed',
    explorerUrl: null,
  });

  it('dedupes by hash, newest first, unknown timestamps last', () => {
    const merged = mergeHistories([
      [tx('0xa', 100), tx('0xb', 300)],
      [tx('0xb', 300), tx('0xc', null), tx('0xd', 200)],
    ]);
    expect(merged.map((entry) => entry.hash)).toEqual([
      '0xb',
      '0xd',
      '0xa',
      '0xc',
    ]);
  });

  it('caps at the limit', () => {
    const merged = mergeHistories(
      [[tx('0xa', 3), tx('0xb', 2), tx('0xc', 1)]],
      2,
    );
    expect(merged).toHaveLength(2);
  });

  it('keeps two hash-less Aptos rows with different timestamps (R5)', () => {
    // Aptos rows carry hash '' — keying on hash alone collapsed
    // every transfer to one address into a single row.
    const merged = mergeHistories([
      [tx('', 100), tx('', 200)],
      [tx('', 100)],
    ]);
    expect(merged).toHaveLength(2);
    expect(merged.map((entry) => entry.timestamp)).toEqual([200, 100]);
  });
});

describe('discovery persistence', () => {
  it('round-trips per vault account and drops malformed entries', () => {
    writeDiscoveredReceive(0, 0, {
      eth: [
        { index: 2, address: '0xindex2' },
        { index: 1, address: '0xindex1' },
      ],
    });
    const read = readDiscoveredReceive(0, 0);
    expect(read.eth).toEqual([
      { index: 1, address: '0xindex1' },
      { index: 2, address: '0xindex2' },
    ]);
    // Another account sees nothing: addresses never leak across accounts.
    expect(readDiscoveredReceive(1, 0)).toEqual({});
    clearDiscoveredReceive();
    expect(readDiscoveredReceive(0, 0)).toEqual({});
  });

  it('keeps account A intact when account B rotates or scans (1A-F09)', () => {
    // Write A's discovered addresses, switch to B and write B's, then
    // read A back: B's write must not destroy A's record.
    writeDiscoveredReceive(0, 0, {
      eth: [{ index: 1, address: '0xaccount-a-1' }],
      btc: [{ index: 2, address: 'bc1account-a-2' }],
    });
    writeDiscoveredReceive(1, 0, {
      eth: [{ index: 1, address: '0xaccount-b-1' }],
    });
    expect(readDiscoveredReceive(0, 0)).toEqual({
      eth: [{ index: 1, address: '0xaccount-a-1' }],
      btc: [{ index: 2, address: 'bc1account-a-2' }],
    });
    expect(readDiscoveredReceive(1, 0)).toEqual({
      eth: [{ index: 1, address: '0xaccount-b-1' }],
    });
    // Clearing B's record (empty write) leaves A untouched.
    writeDiscoveredReceive(1, 0, {});
    expect(readDiscoveredReceive(1, 0)).toEqual({});
    expect(readDiscoveredReceive(0, 0)).toEqual({
      eth: [{ index: 1, address: '0xaccount-a-1' }],
      btc: [{ index: 2, address: 'bc1account-a-2' }],
    });
  });

  it('migrates a legacy v1 single record into the per-account map', () => {
    localStorage.setItem(
      'bawa-discovered-receive:v1',
      JSON.stringify({
        version: 1,
        account: 0,
        index: 0,
        chains: { eth: [{ index: 1, address: '0xlegacy' }] },
      }),
    );
    // A write for another account preserves the legacy record.
    writeDiscoveredReceive(1, 0, {
      eth: [{ index: 1, address: '0xother' }],
    });
    expect(readDiscoveredReceive(0, 0)).toEqual({
      eth: [{ index: 1, address: '0xlegacy' }],
    });
    expect(readDiscoveredReceive(1, 0)).toEqual({
      eth: [{ index: 1, address: '0xother' }],
    });
  });

  it('ignores a record for a different account or a bad version', () => {
    localStorage.setItem(
      'bawa-discovered-receive:v1',
      JSON.stringify({
        version: 1,
        account: 1,
        index: 0,
        chains: { eth: [{ index: 1, address: '0xother' }] },
      }),
    );
    expect(readDiscoveredReceive(0, 0)).toEqual({});
    localStorage.setItem(
      'bawa-discovered-receive:v1',
      JSON.stringify({
        version: 2,
        account: 0,
        index: 0,
        chains: { eth: [{ index: 1, address: '0xother' }] },
      }),
    );
    expect(readDiscoveredReceive(0, 0)).toEqual({});
  });

  it('drops index-0 and duplicate entries on read', () => {
    localStorage.setItem(
      'bawa-discovered-receive:v1',
      JSON.stringify({
        version: 1,
        account: 0,
        index: 0,
        chains: {
          eth: [
            { index: 0, address: '0xmain' },
            { index: 1, address: '0xone' },
            { index: 1, address: '0xduplicate' },
            { index: -1, address: '0xbad' },
            { index: 2, address: '' },
          ],
        },
      }),
    );
    expect(readDiscoveredReceive(0, 0)).toEqual({
      eth: [{ index: 1, address: '0xone' }],
    });
  });

  it('drops non-canonical account keys instead of orphaning (Iter41)', () => {
    localStorage.setItem(
      'bawa-discovered-receive:v1',
      JSON.stringify({
        version: 2,
        accounts: {
          '0x0:0': { chains: { eth: [{ index: 1, address: '0xhex' }] } },
          '00:0': { chains: { eth: [{ index: 1, address: '0xleading' }] } },
          '0:0': { chains: { eth: [{ index: 1, address: '0xcanonical' }] } },
        },
      }),
    );
    expect(readDiscoveredReceive(0, 0)).toEqual({
      eth: [{ index: 1, address: '0xcanonical' }],
    });
    // A later write does not resurrect the orphaned records.
    writeDiscoveredReceive(1, 0, {
      eth: [{ index: 1, address: '0xother' }],
    });
    const stored = JSON.parse(
      localStorage.getItem('bawa-discovered-receive:v1') ?? '{}',
    ) as { accounts?: Record<string, unknown> };
    expect(Object.keys(stored.accounts ?? {}).sort()).toEqual(['0:0', '1:0']);
  });
});

describe('withDiscoveredAddress / maxDiscoveredIndex', () => {
  it('adds by index, replaces a re-derived address for the same index', () => {
    let state = withDiscoveredAddress({}, 'eth', { index: 1, address: '0xa' });
    state = withDiscoveredAddress(state, 'eth', { index: 2, address: '0xb' });
    state = withDiscoveredAddress(state, 'eth', { index: 1, address: '0xa2' });
    expect(state.eth).toEqual([
      { index: 1, address: '0xa2' },
      { index: 2, address: '0xb' },
    ]);
    expect(maxDiscoveredIndex(state, 'eth')).toBe(2);
    expect(maxDiscoveredIndex(state, 'btc')).toBe(0);
  });
});

describe('ownerReceiveAddresses', () => {
  it('lists the main address first, then discovered indices in order', () => {
    expect(
      ownerReceiveAddresses('0xmain', [
        { index: 2, address: '0xtwo' },
        { index: 1, address: '0xone' },
      ]),
    ).toEqual([
      { index: 0, address: '0xmain' },
      { index: 2, address: '0xtwo' },
      { index: 1, address: '0xone' },
    ]);
    expect(ownerReceiveAddresses(undefined, undefined)).toEqual([]);
  });
});

describe('scanReceiveIndices (gap limit)', () => {
  it(`finds a used index past unused ones and stops after ${RECEIVE_DISCOVERY_GAP_LIMIT} consecutive unused`, async () => {
    const used = new Set([2, 5]);
    let probes = 0;
    const result = await scanReceiveIndices(async (index) => {
      probes += 1;
      return { address: `addr-${index}`, used: used.has(index) };
    }, 1);
    expect(result.stopped).toBe('gap');
    expect(result.found).toEqual([
      { index: 2, address: 'addr-2' },
      { index: 5, address: 'addr-5' },
    ]);
    // Last used is 5, then 20 unused (6..25) stop the scan.
    expect(result.scannedTo).toBe(25);
    expect(probes).toBe(25);
  });

  it('stops on a probe error and keeps what was found so far', async () => {
    const result = await scanReceiveIndices(async (index) => {
      if (index === 3) throw new Error('network down');
      return { address: `addr-${index}`, used: index === 1 };
    }, 1);
    expect(result.stopped).toBe('error');
    expect(result.error).toBe('network down');
    expect(result.found).toEqual([{ index: 1, address: 'addr-1' }]);
    expect(result.scannedTo).toBe(2);
  });

  it('rejects a bad start index or gap limit', async () => {
    await expect(
      scanReceiveIndices(async () => ({ address: 'x', used: false }), 0),
    ).rejects.toThrow(RangeError);
    await expect(
      scanReceiveIndices(async () => ({ address: 'x', used: false }), 1, 0),
    ).rejects.toThrow(RangeError);
  });
});

describe('stored discovery bounds (iter45)', () => {
  it('drops huge indices and caps entries per chain', () => {
    const entries = [
      { index: 1, address: 'addr-1' },
      { index: 9007199254740991, address: 'addr-huge' },
      { index: 2, address: 'x'.repeat(5000) },
      ...Array.from({ length: 2000 }, (_, i) => ({
        index: i + 3,
        address: 'addr-' + (i + 3),
      })),
    ];
    localStorage.setItem(
      'bawa-discovered-receive:v1',
      JSON.stringify({
        version: 2,
        accounts: { '0:0': { chains: { eth: entries } } },
      }),
    );
    const read = readDiscoveredReceive(0, 0);
    expect(read.eth).toHaveLength(1000);
    expect(read.eth?.[0]).toEqual({ index: 1, address: 'addr-1' });
    expect(
      read.eth?.some((entry) => entry.index > 100000),
    ).toBe(false);
  });
});

describe('isCandidateAddressUsed (Lane B cross-device reuse)', () => {
  const adapter = (balance: unknown, history: unknown) => ({
    getBalance: async () => balance as never,
    getHistory: async () => history as never,
  });

  it('used when the balance is non-zero or history exists', async () => {
    expect(
      await isCandidateAddressUsed(
        adapter(
          { status: 'ok', data: { valueBaseUnits: '5' } },
          { status: 'ok', data: [] },
        ),
        'addr',
      ),
    ).toBe(true);
    expect(
      await isCandidateAddressUsed(
        adapter(
          { status: 'ok', data: { valueBaseUnits: '0' } },
          { status: 'ok', data: [{ hash: 'x' }] },
        ),
        'addr',
      ),
    ).toBe(true);
  });

  it('unused when both reads are empty; unproven when reads fail', async () => {
    expect(
      await isCandidateAddressUsed(
        adapter(
          { status: 'ok', data: { valueBaseUnits: '0' } },
          { status: 'ok', data: [] },
        ),
        'addr',
      ),
    ).toBe(false);
    expect(
      await isCandidateAddressUsed(
        adapter({ status: 'unavailable' }, { status: 'unavailable' }),
        'addr',
      ),
    ).toBe(false);
    expect(await isCandidateAddressUsed(null, 'addr')).toBe(false);
    const throwing = {
      getBalance: async () => {
        throw new Error('offline');
      },
      getHistory: async () => {
        throw new Error('offline');
      },
    };
    expect(await isCandidateAddressUsed(throwing, 'addr')).toBe(false);
  });
});

describe('probeCandidateAddress (H3 fail-closed outcomes)', () => {
  const adapter = (balance: unknown, history: unknown) => ({
    getBalance: async () => balance as never,
    getHistory: async () => history as never,
  });
  const zero = { status: 'ok', data: { valueBaseUnits: '0' } };
  const empty = { status: 'ok', data: [] };

  it('distinguishes used / unused / unknown / unverifiable', async () => {
    expect(await probeCandidateAddress(adapter(zero, empty), 'a')).toBe('unused');
    expect(
      await probeCandidateAddress(
        adapter({ status: 'ok', data: { valueBaseUnits: '5' } }, empty),
        'a',
      ),
    ).toBe('used');
    // Transient error on either read: unknown, never unused.
    expect(
      await probeCandidateAddress(adapter({ status: 'error' }, empty), 'a'),
    ).toBe('unknown');
    expect(
      await probeCandidateAddress(adapter(zero, { status: 'error' }), 'a'),
    ).toBe('unknown');
    const throwing = {
      getBalance: async () => {
        throw new Error('offline');
      },
      getHistory: async () => empty as never,
    };
    expect(await probeCandidateAddress(throwing, 'a')).toBe('unknown');
    // Malformed balance is unknown, not zero.
    expect(
      await probeCandidateAddress(
        adapter({ status: 'ok', data: { valueBaseUnits: 'x' } }, empty),
        'a',
      ),
    ).toBe('unknown');
    // Capability unavailable: unverifiable (distinct from error).
    expect(
      await probeCandidateAddress(adapter(zero, { status: 'unavailable' }), 'a'),
    ).toBe('unverifiable');
    expect(await probeCandidateAddress(null, 'a')).toBe('unverifiable');
    // Definitive use wins even when the other read errors.
    expect(
      await probeCandidateAddress(
        adapter(
          { status: 'error' },
          { status: 'ok', data: [{ hash: 'x' }] },
        ),
        'a',
      ),
    ).toBe('used');
  });
});
