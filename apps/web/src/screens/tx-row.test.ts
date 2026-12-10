import { describe, expect, it } from 'vitest';
import { txRowKey } from './tx-row';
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
