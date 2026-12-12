import { describe, expect, it } from 'vitest';
import {
  createSuiAdapter,
  normaliseSuiAddress,
  suiTxToAdapterTx,
} from './sui';
import type { FetchTransport } from './types';

const OWNER =
  '0x545b5ec1a8470d410bcb2ecaa700b5c0690a341943bcf5fcc708e3b0125fe817';
const OTHER =
  '0x0000000000000000000000000000000000000000000000000000000000000abc';
const SUI_TYPE =
  '0x0000000000000000000000000000000000000000000000000000000000000002::sui::SUI';

function txNode(over: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    digest: 'DigestFixture11111111111111111111111111111',
    sender: { address: OWNER },
    effects: {
      timestamp: '2026-12-13T00:00:00.000Z',
      status: 'SUCCESS',
      balanceChanges: {
        nodes: [
          { amount: '-98900099', owner: { address: OWNER }, coinType: { repr: SUI_TYPE } },
          { amount: '98000000', owner: { address: OTHER }, coinType: { repr: SUI_TYPE } },
        ],
      },
    },
    ...over,
  };
}

describe('normaliseSuiAddress', () => {
  it('lowercases, expands the short form and rejects junk', () => {
    expect(normaliseSuiAddress(OWNER.toUpperCase().replace('0X', '0x'))).toBe(OWNER);
    expect(normaliseSuiAddress('0x2')).toBe('0x' + '0'.repeat(63) + '2');
    expect(normaliseSuiAddress('abc')).toBeNull();
    expect(normaliseSuiAddress('0xzz')).toBeNull();
    expect(normaliseSuiAddress('0x')).toBeNull();
    expect(normaliseSuiAddress('0x' + 'a'.repeat(65))).toBeNull();
  });
});

describe('suiTxToAdapterTx', () => {
  it('maps an outgoing SUI change with the other owner as counterparty', () => {
    const tx = suiTxToAdapterTx(txNode(), OWNER);
    expect(tx).not.toBeNull();
    expect(tx?.direction).toBe('out');
    expect(tx?.amountBaseUnits).toBe('98900099');
    expect(tx?.counterparty).toBe(OTHER);
    expect(tx?.status).toBe('confirmed');
    expect(tx?.chain).toBe('sui');
    expect(tx?.timestamp).toBe(Date.parse('2026-12-13T00:00:00.000Z'));
  });

  it('maps an incoming SUI change (the payment proof shape)', () => {
    const node = txNode({
      sender: { address: OTHER },
      effects: {
        timestamp: '2026-12-13T00:00:00.000Z',
        status: 'SUCCESS',
        balanceChanges: {
          nodes: [
            { amount: '-1000900000', owner: { address: OTHER }, coinType: { repr: SUI_TYPE } },
            { amount: '1000000000', owner: { address: OWNER }, coinType: { repr: SUI_TYPE } },
          ],
        },
      },
    });
    const tx = suiTxToAdapterTx(node, OWNER);
    expect(tx?.direction).toBe('in');
    expect(tx?.amountBaseUnits).toBe('1000000000');
    expect(tx?.counterparty).toBe(OTHER);
  });

  it('reports FAILURE as failed and ignores non-SUI / zero rows', () => {
    const failed = txNode({
      effects: {
        timestamp: null,
        status: 'FAILURE',
        balanceChanges: {
          nodes: [
            { amount: '-900000', owner: { address: OWNER }, coinType: { repr: SUI_TYPE } },
          ],
        },
      },
    });
    expect(suiTxToAdapterTx(failed, OWNER)?.status).toBe('failed');
    const nonSui = txNode({
      effects: {
        timestamp: null,
        status: 'SUCCESS',
        balanceChanges: {
          nodes: [
            {
              amount: '5',
              owner: { address: OWNER },
              coinType: { repr: '0xabc::token::TOKEN' },
            },
          ],
        },
      },
    });
    expect(suiTxToAdapterTx(nonSui, OWNER)).toBeNull();
    expect(suiTxToAdapterTx(null, OWNER)).toBeNull();
    expect(suiTxToAdapterTx({ digest: '' }, OWNER)).toBeNull();
  });
});

function fixtureTransport(pages: unknown[]): FetchTransport {
  let call = 0;
  return {
    request: async () => {
      const page = pages[Math.min(call, pages.length - 1)];
      call += 1;
      return page;
    },
  };
}

describe('createSuiAdapter', () => {
  it('reads history newest-first from GraphQL last:', async () => {
    const older = txNode({ digest: 'OlderDigest' });
    const newer = txNode({ digest: 'NewerDigest' });
    const adapter = createSuiAdapter({
      transport: fixtureTransport([
        { data: { address: { transactions: { nodes: [older, newer] } } } },
      ]),
    });
    const result = await adapter.getHistory(OWNER, 25);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.map((tx) => tx.hash)).toEqual([
        'NewerDigest',
        'OlderDigest',
      ]);
    }
  });

  it('reads the SUI balance from the balances list', async () => {
    const adapter = createSuiAdapter({
      transport: fixtureTransport([
        {
          data: {
            address: {
              balances: {
                nodes: [
                  { coinType: { repr: '0xabc::token::TOKEN' }, totalBalance: '7' },
                  { coinType: { repr: SUI_TYPE }, totalBalance: '335509313688' },
                ],
              },
            },
          },
        },
      ]),
    });
    const result = await adapter.getBalance(OWNER);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('335509313688');
      expect(result.data.decimals).toBe(9);
    }
  });

  it('a 429 is a retryable error, never an empty history', async () => {
    const transport: FetchTransport = {
      request: async () => {
        throw new Error('HTTP 429');
      },
    };
    const adapter = createSuiAdapter({ transport });
    const result = await adapter.getHistory(OWNER, 25);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('rate limit');
    }
  });

  it('rejects an invalid address and keeps fee/broadcast unavailable', async () => {
    const adapter = createSuiAdapter({ transport: fixtureTransport([{}]) });
    expect((await adapter.getHistory('nope')).status).toBe('error');
    expect((await adapter.estimateFee()).status).toBe('unavailable');
    expect((await adapter.getTxInputs(OWNER)).status).toBe('unavailable');
    await expect(adapter.broadcast('0x00')).rejects.toThrow();
  });
});
