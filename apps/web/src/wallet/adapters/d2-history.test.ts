/**
 * Tests for the D2 history shells (optional-four Item 1, 2026-12-12).
 * Fixtures only — no network, no real key. Pins: gate OFF by default
 * for all eight chains, honest blockers, request shaping, strict
 * parsing, and that Hyperliquid ledger rows can never read as a
 * received payment (amount '0', ledger-prefixed hash).
 */
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  D2_CHAIN_SHELLS,
  buildEtherscanTxlistUrl,
  buildHyperliquidFillsBody,
  buildProvenanceTxSearchPath,
  buildSuiHistoryBody,
  d2HistoryEnabled,
  d2HistoryFlagOn,
  d2NotConfiguredReason,
  d2ShellFor,
  fetchD2History,
  parseEtherscanTxlist,
  parseHyperliquidFills,
  parseProvenanceHistory,
  parseSuiHistory,
  type D2ChainId,
} from './d2-history';
import type { FetchTransport } from './types';

const ADDRESS = '0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045';
const OTHER = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
const ALL: D2ChainId[] = [
  'robinhood', 'arc', 'plasma', 'stable',
  'pharos', 'sui', 'provenance', 'hyperliquid',
];

afterEach(() => {
  vi.unstubAllEnvs();
  vi.restoreAllMocks();
});

describe('D2 gate (OFF by default)', () => {
  it('covers exactly the eight blocked chains', () => {
    expect(D2_CHAIN_SHELLS.map((s) => s.chain)).toEqual(ALL);
  });

  it('flag is off and every chain refuses with no env set', async () => {
    expect(d2HistoryFlagOn()).toBe(false);
    for (const chain of ALL) {
      expect(d2HistoryEnabled(chain)).toBe(false);
      expect(d2NotConfiguredReason(chain)).toContain('switched off');
      const result = await fetchD2History(chain, ADDRESS);
      expect(result.status).toBe('unavailable');
    }
  });

  it('flag alone is not enough — the chain env is still required', () => {
    vi.stubEnv('VITE_BAWA_D2_HISTORY', '1');
    for (const chain of ALL) {
      expect(d2HistoryEnabled(chain)).toBe(false);
      expect(d2NotConfiguredReason(chain)).toContain('not set up yet');
    }
  });

  it('flag values other than exactly 1 stay off', () => {
    vi.stubEnv('VITE_BAWA_D2_HISTORY', 'true');
    vi.stubEnv('VITE_ETHERSCAN_API_KEY', 'fixture-key');
    expect(d2HistoryFlagOn()).toBe(false);
    expect(d2HistoryEnabled('plasma')).toBe(false);
  });

  it('enables only when flag and chain env are both set', () => {
    vi.stubEnv('VITE_BAWA_D2_HISTORY', '1');
    vi.stubEnv('VITE_ETHERSCAN_API_KEY', 'fixture-key');
    expect(d2HistoryEnabled('plasma')).toBe(true);
    expect(d2HistoryEnabled('sui')).toBe(false);
    expect(d2HistoryEnabled('pharos')).toBe(false);
  });

  it('states honestly which chains a key alone cannot fix', () => {
    const byChain = new Map(D2_CHAIN_SHELLS.map((s) => [s.chain, s]));
    expect(byChain.get('robinhood')?.worksWithKeyOnly).toBe(false);
    expect(byChain.get('arc')?.worksWithKeyOnly).toBe(false);
    expect(byChain.get('pharos')?.worksWithKeyOnly).toBe(false);
    expect(byChain.get('provenance')?.worksWithKeyOnly).toBe(false);
    expect(byChain.get('hyperliquid')?.worksWithKeyOnly).toBe(false);
    expect(byChain.get('hyperliquid')?.blocker).toContain('exchange ledger');
    expect(byChain.get('sui')?.blocker).toContain('non-payable');
  });
});

describe('D2 request shaping', () => {
  it('builds an Etherscan V2 txlist URL with the chain id', () => {
    const shell = d2ShellFor('robinhood');
    if (shell === null) throw new Error('shell missing');
    const url = new URL(buildEtherscanTxlistUrl(shell, ADDRESS, 'fixture-key', 25));
    expect(url.origin + url.pathname).toBe('https://api.etherscan.io/v2/api');
    expect(url.searchParams.get('chainid')).toBe('4663');
    expect(url.searchParams.get('action')).toBe('txlist');
    expect(url.searchParams.get('address')).toBe(ADDRESS);
    expect(url.searchParams.get('sort')).toBe('desc');
  });

  it('caps the Etherscan page size', () => {
    const shell = d2ShellFor('arc');
    if (shell === null) throw new Error('shell missing');
    const url = new URL(buildEtherscanTxlistUrl(shell, ADDRESS, 'k', 5000));
    expect(url.searchParams.get('offset')).toBe('100');
    expect(url.searchParams.get('chainid')).toBe('5042');
  });

  it('shapes the Sui GraphQL body with variables, not interpolation', () => {
    const body = buildSuiHistoryBody('0xabc', 10);
    expect(body.variables).toEqual({ address: '0xabc', first: 10 });
    expect(String(body.query)).toContain('$address');
    expect(String(body.query)).not.toContain('0xabc');
  });

  it('shapes the Provenance LCD search path', () => {
    const path = buildProvenanceTxSearchPath('pb1fixture', 5);
    expect(path.startsWith('/cosmos/tx/v1beta1/txs?')).toBe(true);
    expect(decodeURIComponent(path)).toContain("message.sender='pb1fixture'");
  });

  it('shapes the Hyperliquid fills body', () => {
    expect(buildHyperliquidFillsBody(ADDRESS)).toEqual({
      type: 'userFills',
      user: ADDRESS,
    });
  });
});

describe('D2 parsers', () => {
  it('parses an Etherscan txlist page with direction and status', () => {
    const shell = d2ShellFor('plasma');
    if (shell === null) throw new Error('shell missing');
    const txs = parseEtherscanTxlist(
      {
        status: '1',
        result: [
          { hash: '0xaaa', from: OTHER, to: ADDRESS, value: '1000', timeStamp: '1700000000', isError: '0' },
          { hash: '0xbbb', from: ADDRESS, to: OTHER, value: '2000', timeStamp: '1700000100', isError: '1' },
        ],
      },
      shell,
      ADDRESS,
    );
    expect(txs).toHaveLength(2);
    expect(txs?.[0]).toMatchObject({
      chain: 'plasma', direction: 'in', amountBaseUnits: '1000',
      counterparty: OTHER, timestamp: 1700000000000, status: 'confirmed',
    });
    expect(txs?.[1]).toMatchObject({ direction: 'out', status: 'failed' });
  });

  it('fails the whole Etherscan page on a malformed row', () => {
    const shell = d2ShellFor('stable');
    if (shell === null) throw new Error('shell missing');
    expect(parseEtherscanTxlist({ result: [{ hash: '0xaaa' }] }, shell, ADDRESS)).toBeNull();
    expect(parseEtherscanTxlist({ status: '0', result: 'paid tier required' }, shell, ADDRESS)).toBeNull();
    expect(parseEtherscanTxlist(null, shell, ADDRESS)).toBeNull();
  });

  it('parses Sui GraphQL nodes with zero amount (no payment use)', () => {
    const txs = parseSuiHistory(
      {
        data: {
          address: {
            transactions: {
              nodes: [
                { digest: 'DigestOne', sender: { address: '0xabc' }, effects: { timestamp: '2026-01-01T00:00:00Z', status: 'SUCCESS' } },
              ],
            },
          },
        },
      },
      '0xabc',
    );
    expect(txs).toHaveLength(1);
    expect(txs?.[0]).toMatchObject({
      chain: 'sui', hash: 'DigestOne', direction: 'out', amountBaseUnits: '0',
    });
    expect(parseSuiHistory({ data: {} }, '0xabc')).toBeNull();
  });

  it('parses Provenance LCD responses', () => {
    const txs = parseProvenanceHistory({
      tx_responses: [
        { txhash: 'ABC123', timestamp: '2026-01-01T00:00:00Z', code: 0 },
        { txhash: 'DEF456', timestamp: '2026-01-02T00:00:00Z', code: 5 },
      ],
    });
    expect(txs?.map((t) => t.status)).toEqual(['confirmed', 'failed']);
    expect(parseProvenanceHistory({})).toBeNull();
  });

  it('parses Hyperliquid fills as ledger rows that cannot confirm a payment', () => {
    const txs = parseHyperliquidFills([
      { tid: 42, side: 'B', time: 1700000000000 },
      { tid: 43, side: 'A', time: 1700000100000 },
    ]);
    expect(txs).toHaveLength(2);
    for (const tx of txs ?? []) {
      expect(tx.amountBaseUnits).toBe('0');
      expect(tx.hash.startsWith('hyperliquid-ledger-')).toBe(true);
    }
    expect(parseHyperliquidFills({})).toBeNull();
    expect(parseHyperliquidFills([{ side: 'B' }])).toBeNull();
  });
});

describe('D2 gated read with a fake transport', () => {
  it('reads through the transport only when fully configured', async () => {
    vi.stubEnv('VITE_BAWA_D2_HISTORY', '1');
    vi.stubEnv('VITE_ETHERSCAN_API_KEY', 'fixture-key');
    const seen: string[] = [];
    const transport: FetchTransport = {
      request: async (url: string) => {
        seen.push(url);
        return {
          status: '1',
          result: [
            { hash: '0xaaa', from: OTHER, to: ADDRESS, value: '7', timeStamp: '1700000000', isError: '0' },
          ],
        };
      },
    };
    const result = await fetchD2History('stable', ADDRESS, 25, transport);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.source).toBe('d2-etherscan-v2');
    }
    expect(seen[0]).toContain('chainid=988');
  });

  it('never touches the transport while the gate is off', async () => {
    let calls = 0;
    const transport: FetchTransport = {
      request: async () => { calls += 1; return {}; },
    };
    const result = await fetchD2History('robinhood', ADDRESS, 25, transport);
    expect(result.status).toBe('unavailable');
    expect(calls).toBe(0);
  });
});

describe('Iter43 history shape bounds', () => {
  it('bounds amounts, timestamps and page size', () => {
    const shell = d2ShellFor('plasma');
    if (shell === null) throw new Error('shell missing');
    const row = { hash: '0xaaa', from: OTHER, to: ADDRESS, value: '1000', timeStamp: '1700000000', isError: '0' };
    expect(
      parseEtherscanTxlist({ result: [{ ...row, value: '9'.repeat(1001) }] }, shell, ADDRESS),
    ).toBeNull();
    expect(
      parseEtherscanTxlist({ result: Array.from({ length: 10001 }, () => row) }, shell, ADDRESS),
    ).toBeNull();
    const future = parseEtherscanTxlist(
      { result: [{ ...row, timeStamp: '9999999999' }] },
      shell,
      ADDRESS,
    );
    expect(future?.[0]?.timestamp).toBeNull();
    expect(parseHyperliquidFills([{ tid: 'x'.repeat(65), time: 1700000000000, side: 'B' }])).toBeNull();
    const fills = parseHyperliquidFills([{ tid: 7, time: 9999999999999, side: 'B' }]);
    expect(fills?.[0]?.timestamp).toBeNull();
  });
});
