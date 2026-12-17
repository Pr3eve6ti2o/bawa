import { describe, expect, it } from 'vitest';
import { formatClockTime, txRowKey } from './tx-row';
import type { AdapterTx } from '../wallet/adapters/types';

const tx = (overrides: Partial<AdapterTx>): AdapterTx => ({
  hash: '',
  chain: 'aptos',
  networkId: 'aptos:1',
  direction: 'in',
  amountBaseUnits: '100',
  counterparty: null,
  timestamp: 1000,
  status: 'confirmed',
  explorerUrl: null,
  ...overrides,
});

describe('formatClockTime (iter63)', () => {
  const nowMs = new Date(2026, 11, 17, 12, 0).getTime();

  it('names only the time on the same day', () => {
    const stamp = new Date(2026, 11, 17, 8, 18).getTime();
    expect(formatClockTime(stamp, nowMs)).toBe('08:18');
  });

  it('names the date on another day, past or future', () => {
    const yesterday = new Date(2026, 11, 16, 8, 18).getTime();
    expect(formatClockTime(yesterday, nowMs)).toBe('16 Dec 2026, 08:18');
    const tomorrow = new Date(2026, 11, 18, 8, 18).getTime();
    expect(formatClockTime(tomorrow, nowMs)).toBe('18 Dec 2026, 08:18');
  });

  it('is null for a malformed stamp', () => {
    expect(formatClockTime(Number.NaN, nowMs)).toBeNull();
    expect(formatClockTime(Number.POSITIVE_INFINITY, nowMs)).toBeNull();
  });
});

describe('txRowKey (R17)', () => {
  it('keys hash-less Aptos rows by hash + timestamp + amount', () => {
    // Two Aptos transfers to one address used to collide on the empty
    // string — React logged duplicate-key warnings and could reuse
    // the wrong row's state on updates.
    expect(txRowKey(tx({}))).toBe(':1000:100');
    expect(txRowKey(tx({ timestamp: 2000 }))).toBe(':2000:100');
    expect(txRowKey(tx({ amountBaseUnits: '200' }))).toBe(':1000:200');
    expect(txRowKey(tx({}))).toBe(txRowKey(tx({})));
  });

  it('keys hashed rows by hash first', () => {
    expect(txRowKey(tx({ hash: '0xabc' }))).toBe('0xabc:1000:100');
    expect(txRowKey(tx({ hash: '0xabc' }))).not.toBe(
      txRowKey(tx({ hash: '0xabd' })),
    );
  });
});
