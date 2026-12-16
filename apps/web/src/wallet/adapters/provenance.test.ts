/**
 * Provenance adapter tests (Batch 3, 2026-12-13). Fixtures mirror
 * the live LCD shapes probed the same day (bank balances, tx search
 * with MsgSend + contract-call messages). No network: a stub
 * transport answers by URL. Pins: nhash balance (empty list is a
 * genuine zero, unreadable body is an error), MsgSend in/out rows
 * with counterparty and amount, contract calls dropped, failed
 * code, sender+recipient merge dedupe, invalid address refusal.
 */
import { describe, expect, it } from 'vitest';
import {
  createProvenanceAdapter,
  isProvenanceAddress,
  parseProvenanceBalance,
  parseProvenanceHistory,
} from './provenance';
import type { FetchTransport } from './types';

const OWNER = 'pb1fpwxdyscnu2dzjwghpstx7l9xtvsap48l5gnrm';
const OTHER = 'pb16kw59vpuyx3w23lwgnn3399j95queh38ttu20v';

function txSearchBody(
  messages: unknown[],
  code: number = 0,
  hash: string = 'ABC123',
): unknown {
  return {
    txs: [{ body: { messages } }],
    tx_responses: [
      { txhash: hash, code, timestamp: '2026-12-13T12:00:00Z' },
    ],
    pagination: null,
    total: '1',
  };
}

const sendIn = {
  '@type': '/cosmos.bank.v1beta1.MsgSend',
  from_address: OTHER,
  to_address: OWNER,
  amount: [{ denom: 'nhash', amount: '1500000000' }],
};
const sendOut = {
  '@type': '/cosmos.bank.v1beta1.MsgSend',
  from_address: OWNER,
  to_address: OTHER,
  amount: [{ denom: 'nhash', amount: '2000000000' }],
};
const contractCall = {
  '@type': '/cosmwasm.wasm.v1.MsgExecuteContract',
  sender: OWNER,
  contract: OTHER,
  msg: {},
};

describe('provenance balance parsing', () => {
  it('reads nhash, empty list is zero, unreadable is null', () => {
    expect(
      parseProvenanceBalance({
        balances: [{ denom: 'nhash', amount: '42000000000' }],
      }),
    ).toBe('42000000000');
    expect(parseProvenanceBalance({ balances: [] })).toBe('0');
    expect(
      parseProvenanceBalance({ balances: [{ denom: 'uusd', amount: '5' }] }),
    ).toBe('0');
    expect(parseProvenanceBalance({})).toBeNull();
    expect(parseProvenanceBalance(null)).toBeNull();
  });

  it('address shape', () => {
    expect(isProvenanceAddress(OWNER)).toBe(true);
    expect(isProvenanceAddress('0x000000000000000000000000000000000000dEaD')).toBe(false);
    expect(isProvenanceAddress('pb1short')).toBe(false);
  });
});

describe('provenance history parsing', () => {
  it('MsgSend in and out rows carry amount, counterparty, status', () => {
    const rows = parseProvenanceHistory(
      txSearchBody([sendIn, sendOut, contractCall]),
      OWNER,
    );
    expect(rows).toHaveLength(2);
    expect(rows?.[0]).toMatchObject({
      direction: 'in',
      amountBaseUnits: '1500000000',
      counterparty: OTHER,
      status: 'confirmed',
      chain: 'provenance',
    });
    expect(rows?.[1]).toMatchObject({
      direction: 'out',
      amountBaseUnits: '2000000000',
      counterparty: OTHER,
    });
  });

  it('failed code reports failed; unreadable body is null', () => {
    const rows = parseProvenanceHistory(txSearchBody([sendIn], 5), OWNER);
    expect(rows?.[0]?.status).toBe('failed');
    expect(parseProvenanceHistory({}, OWNER)).toBeNull();
    expect(
      parseProvenanceHistory({ txs: [], tx_responses: [] }, OWNER),
    ).toEqual([]);
  });
});

describe('provenance adapter (stub transport)', () => {
  function stubTransport(): FetchTransport {
    return {
      request: async (url: string) => {
        if (url.includes('/balances/')) {
          return { balances: [{ denom: 'nhash', amount: '7000000000' }] };
        }
        if (url.includes('message.sender')) {
          return txSearchBody([sendOut], 0, 'HASHOUT');
        }
        if (url.includes('transfer.recipient')) {
          return txSearchBody([sendIn, sendOut], 0, 'HASHIN');
        }
        throw new Error(`unexpected url ${url}`);
      },
    } as FetchTransport;
  }

  it('balance and merged history', async () => {
    const adapter = createProvenanceAdapter({ transport: stubTransport() });
    const balance = await adapter.getBalance(OWNER);
    expect(balance.status).toBe('ok');
    if (balance.status === 'ok') {
      expect(balance.data.valueBaseUnits).toBe('7000000000');
      expect(balance.data.decimals).toBe(9);
    }
    const history = await adapter.getHistory(OWNER);
    expect(history.status).toBe('ok');
    if (history.status === 'ok') {
      // HASHOUT out + HASHIN in; the duplicated sendOut inside the
      // recipient search carries a different hash, so both stay.
      expect(history.data.map((row) => row.hash)).toEqual([
        'HASHOUT',
        'HASHIN',
        'HASHIN',
      ]);
    }
  });

  it('invalid address refuses without a request', async () => {
    const adapter = createProvenanceAdapter({ transport: stubTransport() });
    expect((await adapter.getBalance('nope')).status).toBe('error');
    expect((await adapter.getHistory('nope')).status).toBe('error');
    expect((await adapter.estimateFee()).status).toBe('unavailable');
  });
});

describe('Iter43 history shape bounds', () => {
  it('refuses an oversized page and nulls a far-future timestamp', () => {
    expect(
      parseProvenanceHistory(
        { txs: Array.from({ length: 10001 }, () => ({})), tx_responses: [] },
        OWNER,
      ),
    ).toBeNull();
    const rows = parseProvenanceHistory(
      {
        txs: [{ body: { messages: [{
          '@type': '/cosmos.bank.v1beta1.MsgSend',
          from_address: OTHER,
          to_address: OWNER,
          amount: [{ denom: 'nhash', amount: '1000' }],
        }] } }],
        tx_responses: [{ txhash: 'ABC123', code: 0, timestamp: '9999-01-01T00:00:00Z' }],
      },
      OWNER,
    );
    expect(rows?.[0]?.timestamp).toBeNull();
  });
});
