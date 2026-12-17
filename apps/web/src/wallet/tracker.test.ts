import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { getAdapter, registerAdapter, registerDevnetAdapter } from './adapters/index';
import { hexToBytes, sha256 } from 'viem';
import { encodeBase58 } from '../engine/address-codecs';
import { base64ToHex } from './adapters/ton';
import type { ChainAdapter } from './adapters/types';
import {
  getPaymentHistory,
  getPaymentTokenHistory,
  getRecentActivity,
  hashShape,
  lookupTransaction,
  lookupTransactionAnyChain,
  parseBlockcypherDogeTx,
  parseBtcTx,
  parseDogeTx,
  parseEthTx,
  parseTonTxEntry,
  parseTrxTx,
} from './tracker';

const BTC_TX = {
  txid: 'f4184fc596403b9d638783cf57adfe4c75c605f6356fbc91338530e9831e9e16',
  fee: 0,
  status: {
    confirmed: true,
    block_height: 170,
    block_hash: '00000000d1145790a8694403d4063f323d499e655c83426834d4ce2f8dd4a2ee',
    block_time: 1231731025,
  },
  vin: [{
    txid: '0437cd7f8525ceed2324359c2d0ba26006d92d856a9c20fa0241106ee5a597c9',
    vout: 0,
    prevout: { scriptpubkey_address: null, value: 5000000000 },
    is_coinbase: false,
  }],
  vout: [
    { scriptpubkey_address: null, value: 1000000000 },
    { scriptpubkey_address: null, value: 4000000000 },
  ],
};

const ETH_TX = {
  hash: '0xbb4b3fc2b746877dce70862850602f1d19bd890ab4db47e6b7ee1da1fe578a0d',
  status: 'ok',
  block_number: 20000000,
  confirmations: 6451173,
  fee: { type: 'actual', value: '1584659750723964' },
  value: '1050180096',
  from: { hash: '0xae2Fc483527B8EF99EB5D9B44875F005ba1FaE13' },
  to: { hash: '0x6b75d8AF000000e20B7a7DDf000Ba900b4009A80' },
  timestamp: '2024-06-01T22:36:47.000000Z',
};

const TRX_TX = {
  txID: '0ef4ce5930da667a1b70189bbb959ce37c7a18688b86db2303abd3517382b7a3',
  raw_data: {
    timestamp: 1795115756363,
    contract: [{
      type: 'TransferContract',
      parameter: {
        value: {
          owner_address: '411240838d48c12297c0de7b81498550e2f727c6cb',
          to_address: '41fd7b2568bff923aa93f3674696f4df25cd7b6c71',
          amount: 4746000,
        },
      },
    }],
  },
  ret: [{ contractRet: 'SUCCESS' }],
};

const TON_ENTRY = {
  transaction_id: {
    lt: '117514529000003',
    hash: 'PvYm0C79pRYIX/Y8mn6pf/HWH6G4hGE06DOnKyxkhSk=',
  },
  fee: '6668',
  utime: 1795020702,
  in_msg: {
    source: 'EQB6GAOYDXeH-mbkLsP7OoXF1a8RUCPIajHI1QDF9TGg-68I',
    value: '2000000000',
  },
  out_msgs: [],
};

const TON_HASH = base64ToHex(TON_ENTRY.transaction_id.hash)!;
const TON_ADDRESS = 'EQCD39VS5jcptHL8vMjEXrzGaRcCVYto7HUn4bpAOg8xqB2N';

const BTC_FIELDS = {
  hash: BTC_TX.txid,
  status: 'confirmed',
  blockHeight: 170,
  confirmations: 976455,
  amountBaseUnits: '5000000000',
  feeBaseUnits: '0',
  from: null,
  to: null,
  timestamp: 1231731025 * 1000,
  source: 'mempool.space',
  explorerUrl: `https://mempool.space/tx/${BTC_TX.txid}`,
};

const TON_FIELDS = {
  hash: TON_HASH,
  amountBaseUnits: '2000000000',
  feeBaseUnits: '6668',
  from: 'EQB6GAOYDXeH-mbkLsP7OoXF1a8RUCPIajHI1QDF9TGg-68I',
  to: null,
  timestamp: 1795020702 * 1000,
  status: 'confirmed',
  source: 'toncenter',
};

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe('tracker (offline)', () => {
  const queue: unknown[] = [];

  beforeEach(() => {
    queue.length = 0;
    vi.stubGlobal('fetch', vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => queue.shift(),
    })));
  });

  it.each([
    { tipHeight: 976624, confirmations: 976455 },
    { tipHeight: null, confirmations: null },
  ])('parses recorded BTC with tip $tipHeight', ({ tipHeight, confirmations }) => {
    expect(parseBtcTx(BTC_TX, tipHeight)).toMatchObject({ ...BTC_FIELDS, confirmations });
  });

  it('exposes the inclusion block hash and tip height for the confirmation policy (1C-F01)', () => {
    const parsed = parseBtcTx(BTC_TX, 976624);
    expect(parsed).toMatchObject({
      blockHash: '00000000d1145790a8694403d4063f323d499e655c83426834d4ce2f8dd4a2ee',
      tipHeight: 976624,
    });
  });

  it('reports no block hash for a mempool-only BTC transaction (1C-F01)', () => {
    const unconfirmed = {
      ...BTC_TX,
      status: { confirmed: false, block_height: 0, block_time: 0 },
    };
    const parsed = parseBtcTx(unconfirmed, 976624);
    expect(parsed).toMatchObject({
      status: 'pending',
      blockHeight: null,
      blockHash: null,
      tipHeight: 976624,
    });
  });

  it('exposes the ETH inclusion block hash, bare (1C-F01)', () => {
    const parsed = parseEthTx({
      ...ETH_TX,
      block_hash: '0xbb4b3fc2b746877dce70862850602f1d19bd890ab4db47e6b7ee1da1fe578a0d',
    });
    expect(parsed).toMatchObject({
      blockHash: 'bb4b3fc2b746877dce70862850602f1d19bd890ab4db47e6b7ee1da1fe578a0d',
      tipHeight: null,
    });
  });

  it('exposes the TRX inclusion block number for the solidification policy (1C-F01)', () => {
    const parsed = parseTrxTx({ ...TRX_TX, blockNumber: 12345 });
    expect(parsed).toMatchObject({ blockHeight: 12345 });
    expect(parseTrxTx(TRX_TX)).toMatchObject({ blockHeight: null });
  });

  it('excludes change from the BTC amount and takes "to" from the recipient output (A-9)', () => {
    const sender = 'bc1qsender0000000000000000000000000000000000';
    const recipient = 'bc1qrecipient0000000000000000000000000000000';
    const tx = {
      ...BTC_TX,
      fee: 10000,
      vin: [
        {
          ...BTC_TX.vin[0],
          prevout: { scriptpubkey_address: sender, value: 100000 },
        },
      ],
      vout: [
        { scriptpubkey_address: sender, value: 40000 },
        { scriptpubkey_address: recipient, value: 50000 },
      ],
    };
    expect(parseBtcTx(tx, 976624)).toMatchObject({
      ...BTC_FIELDS,
      amountBaseUnits: '50000',
      feeBaseUnits: '10000',
      from: sender,
      to: recipient,
    });
  });

  it('reports a zero BTC amount for a self-send whose outputs are all change (A-9)', () => {
    const sender = 'bc1qsender0000000000000000000000000000000000';
    const tx = {
      ...BTC_TX,
      fee: 10000,
      vin: [
        {
          ...BTC_TX.vin[0],
          prevout: { scriptpubkey_address: sender, value: 100000 },
        },
      ],
      vout: [{ scriptpubkey_address: sender, value: 90000 }],
    };
    expect(parseBtcTx(tx, 976624)).toMatchObject({
      amountBaseUnits: '0',
      from: sender,
      to: sender,
    });
  });

  it('reports unknown confirmations when the tip is behind the block (A-9)', () => {
    expect(parseBtcTx(BTC_TX, 100)).toMatchObject({ confirmations: null });
  });

  it('rejects wrong-shaped BTC and empty TRX transactions', () => {
    expect(parseBtcTx({ nope: true }, null)).toBeNull();
    expect(parseTrxTx({})).toBeNull();
  });

  it('parses recorded ETH', () => {
    expect(parseEthTx(ETH_TX)).toMatchObject({
      status: 'confirmed',
      blockHeight: 20000000,
      confirmations: 6451173,
      amountBaseUnits: '1050180096',
      feeBaseUnits: '1584659750723964',
      from: '0xae2Fc483527B8EF99EB5D9B44875F005ba1FaE13',
      to: '0x6b75d8AF000000e20B7a7DDf000Ba900b4009A80',
      timestamp: Date.parse('2024-06-01T22:36:47.000000Z'),
      source: 'blockscout',
    });
  });

  it('distinguishes pending and failed ETH transactions', () => {
    expect(parseEthTx({ ...ETH_TX, block_number: null, confirmations: 0 }))
      .toMatchObject({ status: 'pending' });
    expect(parseEthTx({ ...ETH_TX, status: 'error' })).toMatchObject({ status: 'failed' });
  });

  // 1A-F10: a malformed Blockscout response must not pass a
  // non-numeric amount or fee into the detail screen.
  it('rejects a non-numeric ETH value or fee', () => {
    expect(parseEthTx({ ...ETH_TX, value: 'abc' })).toBeNull();
    expect(parseEthTx({ ...ETH_TX, value: '1.5' })).toBeNull();
    expect(parseEthTx({ ...ETH_TX, value: '-5' })).toBeNull();
    expect(
      parseEthTx({ ...ETH_TX, fee: { type: 'actual', value: 'xyz' } }),
    ).toBeNull();
    expect(
      parseEthTx({ ...ETH_TX, fee: { type: 'actual', value: '12.5' } }),
    ).toBeNull();
  });

  it('parses recorded TRX', () => {
    expect(parseTrxTx(TRX_TX)).toMatchObject({
      status: 'confirmed',
      statusLabel: 'SUCCESS',
      amountBaseUnits: '4746000',
      from: '411240838d48c12297c0de7b81498550e2f727c6cb',
      to: '41fd7b2568bff923aa93f3674696f4df25cd7b6c71',
      blockHeight: null,
      confirmations: null,
      timestamp: 1795115756363,
      source: 'trongrid',
    });
  });

  // Lane B C9: a TRC-20 transfer decodes recipient + amount from
  // the TriggerSmartContract calldata (a9059cbb + 32-byte to word +
  // 32-byte amount word), instead of reporting 0 from the empty
  // value fields.
  it('parses a TRC-20 transfer from its TriggerSmartContract calldata', () => {
    const toHex = 'fd7b2568bff923aa93f3674696f4df25cd7b6c71';
    const data =
      'a9059cbb' +
      '000000000000000000000000' +
      toHex +
      '0000000000000000000000000000000000000000000000000000000005dc09c0';
    const tx = {
      ...TRX_TX,
      raw_data: {
        timestamp: 1795115756363,
        contract: [
          {
            type: 'TriggerSmartContract',
            parameter: {
              value: {
                owner_address: '411240838d48c12297c0de7b81498550e2f727c6cb',
                contract_address: '41a614f803b6fd780986a42c78ec9c7f77e6ded13c',
                data,
              },
            },
          },
        ],
      },
    };
    const parsed = parseTrxTx(tx);
    // The expected base58 address (0x41 + 20 bytes + 4-byte checksum).
    const payload = hexToBytes(`0x41${toHex}`);
    const checksum = hexToBytes(sha256(hexToBytes(sha256(payload)))).subarray(0, 4);
    const expectedTo = encodeBase58(new Uint8Array([...payload, ...checksum]));
    expect(parsed).toMatchObject({
      status: 'confirmed',
      amountBaseUnits: '98306496',
      from: '411240838d48c12297c0de7b81498550e2f727c6cb',
      to: expectedTo,
    });
  });

  // Lane B C9: a non-transfer contract call keeps the old behaviour
  // (amount 0, no recipient) instead of mis-decoding the calldata.
  it('keeps amount 0 for a non-transfer TriggerSmartContract call', () => {
    const data =
      '095ea7b3' +
      '000000000000000000000000' +
      'fd7b2568bff923aa93f3674696f4df25cd7b6c71' +
      '0000000000000000000000000000000000000000000000000000000005dc09c0';
    const tx = {
      ...TRX_TX,
      raw_data: {
        timestamp: 1795115756363,
        contract: [
          {
            type: 'TriggerSmartContract',
            parameter: {
              value: {
                owner_address: '411240838d48c12297c0de7b81498550e2f727c6cb',
                contract_address: '41a614f803b6fd780986a42c78ec9c7f77e6ded13c',
                data,
              },
            },
          },
        ],
      },
    };
    expect(parseTrxTx(tx)).toMatchObject({ amountBaseUnits: '0', to: null });
  });

  it('parses recorded TON and converts its base64 hash', () => {
    expect(parseTonTxEntry(TON_ENTRY)).toMatchObject(TON_FIELDS);
  });

  it('looks up BTC using the transaction and tip responses', async () => {
    queue.push(BTC_TX, 976624);
    expect(await lookupTransaction('btc', BTC_TX.txid))
      .toMatchObject({ status: 'ok', data: BTC_FIELDS });
  });

  it('reports HTTP 404 as not-found', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => ({
      ok: false,
      status: 404,
      json: async () => ({}),
    })));
    expect(await lookupTransaction('btc', '0'.repeat(64)))
      .toMatchObject({ status: 'not-found' });
  });

  it.each([
    { chain: 'eth' as const, hash: '0x' + '0'.repeat(64), raw: { message: 'Not found' } },
    { chain: 'trx' as const, hash: '0'.repeat(64), raw: {} },
  ])('reports an empty $chain response as not-found', async ({ chain, hash, raw }) => {
    queue.push(raw);
    expect(await lookupTransaction(chain, hash)).toMatchObject({ status: 'not-found' });
  });

  it('requires an address for TON lookup', async () => {
    expect(await lookupTransaction('ton', TON_ENTRY.transaction_id.hash))
      .toMatchObject({ status: 'unsupported' });
    expect(fetch).not.toHaveBeenCalled();
  });

  it('looks up TON by hexadecimal hash with an address', async () => {
    queue.push({ ok: true, result: [TON_ENTRY] });
    expect(await lookupTransaction('ton', TON_HASH, { address: TON_ADDRESS }))
      .toMatchObject({ status: 'ok', data: TON_FIELDS });
  });

  // Issue 6 (Lane B): the send result screen shows the message hash, so
  // /track must resolve it — a user pasting the hash they were just shown
  // must not get a false "not found".
  it('looks up TON by the message hash the send screen displays', async () => {
    const messageHash =
      '97a806498152ff9003aabef57a84e1b702d3af99e2e4315fda964ed63c88a975';
    const entry = {
      ...TON_ENTRY,
      in_msg: {
        ...TON_ENTRY.in_msg,
        hash: 'l6gGSYFS/5ADqr71eoThtwLTr5ni5DFf2pZO1jyIqXU=',
      },
    };
    queue.push({ ok: true, result: [entry] });
    expect(
      await lookupTransaction('ton', messageHash, { address: TON_ADDRESS }),
    ).toMatchObject({ status: 'ok', data: TON_FIELDS });
  });

  it('looks up TON by a 0x-prefixed message hash, as the result screen shows it', async () => {
    const entry = {
      ...TON_ENTRY,
      in_msg: {
        ...TON_ENTRY.in_msg,
        hash: 'l6gGSYFS/5ADqr71eoThtwLTr5ni5DFf2pZO1jyIqXU=',
      },
    };
    queue.push({ ok: true, result: [entry] });
    expect(
      await lookupTransaction(
        'ton',
        '0x97a806498152ff9003aabef57a84e1b702d3af99e2e4315fda964ed63c88a975',
        { address: TON_ADDRESS },
      ),
    ).toMatchObject({ status: 'ok', data: TON_FIELDS });
  });

  it('explains the 10-most-recent TON lookup window when not found', async () => {
    queue.push({ ok: true, result: [] });
    const result = await lookupTransaction('ton', TON_HASH, { address: TON_ADDRESS });
    expect(result).toMatchObject({
      status: 'not-found',
      note: expect.stringMatching(/10 most recent/i),
    });
  });

  it('reports a network failure as error, not not-found or ok', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => {
      throw new Error('boom');
    }));
    expect(await lookupTransaction('btc', BTC_TX.txid)).toMatchObject({ status: 'error' });
  });

  it('rejects an invalid BTC hash before fetching', async () => {
    expect(await lookupTransaction('btc', 'not-a-hash')).toMatchObject({ status: 'error' });
    expect(fetch).not.toHaveBeenCalled();
  });

  it('defaults recent activity to 10 entries and clamps its limit to 100', async () => {
    const address = 'bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh';
    const previous = getAdapter('btc');
    const getHistory = vi.fn(async (_address: string, _limit: number) => ({
      status: 'ok',
      data: [],
      source: 'stub',
      fetchedAt: 1,
    }));
    registerAdapter({ chain: 'btc', getHistory } as unknown as ChainAdapter);

    try {
      // An empty ok list means 'no transactions found', never 'unused address'.
      expect(await getRecentActivity('btc', address)).toMatchObject({ status: 'ok', data: [] });
      expect(getHistory).toHaveBeenNthCalledWith(1, address, 10);
      // Audit W-15: the Activity screen pages 25 at a time, so the
      // ceiling must admit more than one page (four pages = 100).
      expect(await getRecentActivity('btc', address, 100))
        .toMatchObject({ status: 'ok', data: [] });
      expect(getHistory).toHaveBeenNthCalledWith(2, address, 100);
      expect(await getRecentActivity('btc', address, 500))
        .toMatchObject({ status: 'ok', data: [] });
      expect(getHistory).toHaveBeenNthCalledWith(3, address, 100);
    } finally {
      if (previous) {
        registerAdapter(previous);
      }
    }
  });
});

describe('getPaymentHistory / getPaymentTokenHistory — deep scan (B2)', () => {
  const ADDRESS = '0x25b9d186a368db5867c50b56f43b2f08cd3a016d';
  const CONTRACT = '0x833589fcd6edb6e08f4c7c32d4f71b54bd029029';

  function tx(hash: string, direction: 'in' | 'out', amount: string, status: 'confirmed' | 'failed' = 'confirmed') {
    return {
      hash,
      direction,
      amountBaseUnits: amount,
      status,
      timestamp: 1_797_000_000_000,
      counterparty: null,
      explorerUrl: null,
    };
  }

  it('walks pages until the incoming sum covers the expected amount', async () => {
    const previous = getAdapter('base');
    const getHistoryPage = vi.fn(async (_address: string, _limit: number, cursor?: string) => {
      if (cursor === undefined) {
        return {
          status: 'ok',
          data: {
            txs: [tx('0xaa01', 'out', '100'), tx('0xaa02', 'out', '200')],
            nextCursor: 'page-2',
          },
          source: 'stub',
          fetchedAt: 1,
        };
      }
      return {
        status: 'ok',
        data: {
          txs: [tx('0xaa03', 'in', '500'), tx('0xaa04', 'in', '50')],
          nextCursor: 'page-3',
        },
        source: 'stub',
        fetchedAt: 1,
      };
    });
    registerAdapter({ chain: 'base', getHistoryPage } as unknown as ChainAdapter);
    try {
      const result = await getPaymentHistory('base', ADDRESS, '500');
      expect(result.status).toBe('ok');
      if (result.status !== 'ok') return;
      expect(result.data.map((row) => row.hash)).toEqual(['0xaa01', '0xaa02', '0xaa03', '0xaa04']);
      expect(getHistoryPage).toHaveBeenCalledTimes(2);
      expect(getHistoryPage).toHaveBeenNthCalledWith(1, ADDRESS, 50, undefined);
      expect(getHistoryPage).toHaveBeenNthCalledWith(2, ADDRESS, 50, 'page-2');
    } finally {
      if (previous) registerAdapter(previous);
    }
  });

  it('stops after the first page when it already covers the amount (early exit)', async () => {
    const previous = getAdapter('base');
    const getHistoryPage = vi.fn(async () => ({
      status: 'ok',
      data: {
        txs: [tx('0xaa01', 'in', '500')],
        nextCursor: 'page-2',
      },
      source: 'stub',
      fetchedAt: 1,
    }));
    registerAdapter({ chain: 'base', getHistoryPage } as unknown as ChainAdapter);
    try {
      const result = await getPaymentHistory('base', ADDRESS, '500');
      expect(result.status).toBe('ok');
      if (result.status !== 'ok') return;
      expect(result.data).toHaveLength(1);
      expect(getHistoryPage).toHaveBeenCalledTimes(1);
    } finally {
      if (previous) registerAdapter(previous);
    }
  });

  it('does not count failed or outgoing transfers toward the expected amount', async () => {
    const previous = getAdapter('base');
    const getHistoryPage = vi.fn(async (_address: string, _limit: number, cursor?: string) => {
      if (cursor === undefined) {
        return {
          status: 'ok',
          data: {
            txs: [tx('0xaa01', 'in', '500', 'failed'), tx('0xaa02', 'out', '500')],
            nextCursor: 'page-2',
          },
          source: 'stub',
          fetchedAt: 1,
        };
      }
      return {
        status: 'ok',
        data: { txs: [tx('0xaa03', 'in', '500')], nextCursor: null },
        source: 'stub',
        fetchedAt: 1,
      };
    });
    registerAdapter({ chain: 'base', getHistoryPage } as unknown as ChainAdapter);
    try {
      const result = await getPaymentHistory('base', ADDRESS, '500');
      expect(result.status).toBe('ok');
      expect(getHistoryPage).toHaveBeenCalledTimes(2);
    } finally {
      if (previous) registerAdapter(previous);
    }
  });

  it('stops at the page cap and returns what was accumulated', async () => {
    const previous = getAdapter('base');
    let calls = 0;
    const getHistoryPage = vi.fn(async () => {
      calls += 1;
      return {
        status: 'ok',
        data: {
          txs: [tx(`0xaa0${calls}`, 'out', '1')],
          nextCursor: 'page-next',
        },
        source: 'stub',
        fetchedAt: 1,
      };
    });
    registerAdapter({ chain: 'base', getHistoryPage } as unknown as ChainAdapter);
    try {
      const result = await getPaymentHistory('base', ADDRESS, '500', { maxPages: 2 });
      expect(result.status).toBe('ok');
      if (result.status !== 'ok') return;
      expect(result.data).toHaveLength(2);
      expect(getHistoryPage).toHaveBeenCalledTimes(2);
    } finally {
      if (previous) registerAdapter(previous);
    }
  });

  it('fails the whole read when a later page errors (no partial page)', async () => {
    const previous = getAdapter('base');
    const getHistoryPage = vi.fn(async (_address: string, _limit: number, cursor?: string) => {
      if (cursor === undefined) {
        return {
          status: 'ok',
          data: { txs: [tx('0xaa01', 'out', '1')], nextCursor: 'page-2' },
          source: 'stub',
          fetchedAt: 1,
        };
      }
      return { status: 'error', reason: 'Ankr rate limit reached.' };
    });
    registerAdapter({ chain: 'base', getHistoryPage } as unknown as ChainAdapter);
    try {
      const result = await getPaymentHistory('base', ADDRESS, '500');
      expect(result.status).toBe('error');
    } finally {
      if (previous) registerAdapter(previous);
    }
  });

  it('falls back to a single getHistory fetch when the adapter does not paginate', async () => {
    const previous = getAdapter('btc');
    const getHistory = vi.fn(async (_address: string, _limit: number) => ({
      status: 'ok',
      data: [tx('0xbb01', 'in', '500')],
      source: 'stub',
      fetchedAt: 1,
    }));
    registerAdapter({ chain: 'btc', getHistory } as unknown as ChainAdapter);
    try {
      const result = await getPaymentHistory('btc', 'bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh', '500');
      expect(result.status).toBe('ok');
      expect(getHistory).toHaveBeenCalledTimes(1);
      expect(getHistory).toHaveBeenCalledWith(
        'bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh',
        50,
      );
    } finally {
      if (previous) registerAdapter(previous);
    }
  });

  it('walks token pages the same way, and falls back to getTokenHistory without paging', async () => {
    const previous = getAdapter('base');
    const getTokenHistoryPage = vi.fn(async () => ({
      status: 'ok',
      data: {
        txs: [tx('0xcc01', 'in', '25000000')],
        nextCursor: 'page-2',
      },
      source: 'stub',
      fetchedAt: 1,
    }));
    registerAdapter({ chain: 'base', getTokenHistoryPage } as unknown as ChainAdapter);
    try {
      const result = await getPaymentTokenHistory('base', CONTRACT, ADDRESS, '25000000');
      expect(result.status).toBe('ok');
      expect(getTokenHistoryPage).toHaveBeenCalledTimes(1);
      expect(getTokenHistoryPage).toHaveBeenCalledWith(CONTRACT, ADDRESS, 50, undefined);
    } finally {
      if (previous) registerAdapter(previous);
    }
  });

  it('errors honestly on a repeated cursor instead of reading as unpaid (iteration 38)', async () => {
    const previous = getAdapter('base');
    const getHistoryPage = vi.fn(async () => ({
      status: 'ok',
      data: { txs: [tx('0xaa01', 'out', '1')], nextCursor: 'same' },
      source: 'stub',
      fetchedAt: 1,
    }));
    registerAdapter({ chain: 'base', getHistoryPage } as unknown as ChainAdapter);
    try {
      const result = await getPaymentHistory('base', ADDRESS, '500');
      expect(result.status).toBe('error');
      expect(getHistoryPage).toHaveBeenCalledTimes(2);
    } finally {
      if (previous) registerAdapter(previous);
    }
  });

  it('errors on an A-B-A cursor loop in the token walk (iteration 38)', async () => {
    const previous = getAdapter('base');
    const cursors = ['a', 'b', 'a'];
    let calls = 0;
    const getTokenHistoryPage = vi.fn(async () => {
      const nextCursor = cursors[calls] ?? null;
      calls += 1;
      return {
        status: 'ok',
        data: { txs: [tx('0xcc0' + calls, 'out', '1')], nextCursor },
        source: 'stub',
        fetchedAt: 1,
      };
    });
    registerAdapter({ chain: 'base', getTokenHistoryPage } as unknown as ChainAdapter);
    try {
      const result = await getPaymentTokenHistory('base', CONTRACT, ADDRESS, '500');
      expect(result.status).toBe('error');
      expect(getTokenHistoryPage).toHaveBeenCalledTimes(3);
    } finally {
      if (previous) registerAdapter(previous);
    }
  });

  it('clamps a non-finite or huge maxPages to a finite walk (iteration 38)', async () => {
    const previous = getAdapter('base');
    let calls = 0;
    const getHistoryPage = vi.fn(async () => {
      calls += 1;
      return {
        status: 'ok',
        data: { txs: [tx('0xaa' + calls, 'out', '1')], nextCursor: 'page-' + calls },
        source: 'stub',
        fetchedAt: 1,
      };
    });
    registerAdapter({ chain: 'base', getHistoryPage } as unknown as ChainAdapter);
    try {
      // Infinity and NaN fall back to the default 5-page walk;
      // neither is unbounded nor an empty ok without a read.
      const inf = await getPaymentHistory('base', ADDRESS, '500', {
        maxPages: Number.POSITIVE_INFINITY,
      });
      expect(inf.status).toBe('ok');
      expect(getHistoryPage).toHaveBeenCalledTimes(5);
      const nan = await getPaymentHistory('base', ADDRESS, '500', {
        maxPages: Number.NaN,
      });
      expect(nan.status).toBe('ok');
      expect(getHistoryPage).toHaveBeenCalledTimes(10);
      const huge = await getPaymentHistory('base', ADDRESS, '500', {
        maxPages: 100000,
      });
      expect(huge.status).toBe('ok');
      expect(getHistoryPage).toHaveBeenCalledTimes(30);
    } finally {
      if (previous) registerAdapter(previous);
    }
  });

  it('reports unavailable when no adapter exists for the chain', async () => {
    const result = await getPaymentHistory('zilliqa' as never, ADDRESS, '500');
    expect(result.status).toBe('unavailable');
  });
});

// Live-only: skipped in normal runs and deliberately uses the real fetch.
it.skipIf(process.env.BAWA_LIVE_TRACKER !== '1')('live: known BTC hash returns real data', async () => {
  const result = await lookupTransaction('btc', BTC_TX.txid);
  expect(result).toMatchObject({
    status: 'ok',
    data: { hash: BTC_TX.txid, status: 'confirmed' },
  });
}, 30_000);

describe('tracker devnet (temporary devnet mode)', () => {
  const queue: unknown[] = [];

  beforeEach(() => {
    queue.length = 0;
    vi.stubGlobal('fetch', vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => queue.shift(),
    })));
  });

  it('parses devnet transactions with devnet network ids and explorers', () => {
    expect(parseBtcTx(BTC_TX, 976624, true)).toMatchObject({
      networkId:
        'bip122:00000000da84f2bafbbc53dee25a72ae507ff4914b867c565be350b0da8bf043',
      explorerUrl: `https://mempool.space/testnet4/tx/${BTC_TX.txid}`,
    });
    expect(parseEthTx(ETH_TX, true)).toMatchObject({
      networkId: 'eip155:11155111',
      explorerUrl: `https://sepolia.etherscan.io/tx/${ETH_TX.hash}`,
    });
    expect(parseTrxTx(TRX_TX, true)).toMatchObject({
      networkId: 'tron:nile',
      explorerUrl: `https://nile.tronscan.org/#/transaction/${TRX_TX.txID}`,
    });
    expect(parseTonTxEntry(TON_ENTRY, true)).toMatchObject({
      networkId: 'ton:-3',
      explorerUrl: `https://testnet.tonviewer.com/transaction/${TON_HASH}`,
    });
  });

  it('mainnet parses are unchanged', () => {
    expect(parseBtcTx(BTC_TX, 976624)).toMatchObject({
      networkId: 'bip122:000000000019d6689c085ae165831e93',
      explorerUrl: `https://mempool.space/tx/${BTC_TX.txid}`,
    });
    expect(parseEthTx(ETH_TX)).toMatchObject({
      networkId: 'eip155:1',
      explorerUrl: `https://eth.blockscout.com/tx/${ETH_TX.hash}`,
    });
    expect(parseTrxTx(TRX_TX)).toMatchObject({
      networkId: 'tron:0x2b6653dc',
      explorerUrl: `https://tronscan.org/#/transaction/${TRX_TX.txID}`,
    });
    expect(parseTonTxEntry(TON_ENTRY)).toMatchObject({
      networkId: 'ton:-239',
      explorerUrl: `https://tonviewer.com/transaction/${TON_HASH}`,
    });
  });

  it('looks up devnet BTC from the testnet4 endpoints', async () => {
    queue.push(BTC_TX, 162786);
    const result = await lookupTransaction('btc', BTC_TX.txid, {
      devnet: true,
    });
    expect(result).toMatchObject({
      status: 'ok',
      data: {
        networkId:
          'bip122:00000000da84f2bafbbc53dee25a72ae507ff4914b867c565be350b0da8bf043',
      },
    });
    const calls = vi.mocked(fetch).mock.calls;
    expect(calls[0]?.[0]).toContain('/testnet4/api/tx/');
    expect(calls[1]?.[0]).toContain('/testnet4/api/blocks/tip/height');
  });

  it('looks up devnet ETH from Sepolia Blockscout', async () => {
    queue.push(ETH_TX);
    const result = await lookupTransaction('eth', ETH_TX.hash, {
      devnet: true,
    });
    expect(result).toMatchObject({
      status: 'ok',
      data: { networkId: 'eip155:11155111' },
    });
    expect(vi.mocked(fetch).mock.calls[0]?.[0]).toContain(
      'eth-sepolia.blockscout.com',
    );
  });

  it('looks up devnet TRX from Nile', async () => {
    queue.push(TRX_TX);
    const result = await lookupTransaction('trx', TRX_TX.txID, {
      devnet: true,
    });
    expect(result).toMatchObject({
      status: 'ok',
      data: { networkId: 'tron:nile' },
    });
    expect(vi.mocked(fetch).mock.calls[0]?.[0]).toContain('nile.trongrid.io');
  });

  it('fills the TRX inclusion block from gettransactioninfobyid (fix-remainders R2)', async () => {
    // gettransactionbyid carries no blockNumber (verified live
    // 2026-12-03 on three included transactions): without the info
    // fetch the lookup reports blockHeight null and the reconcile
    // TRX evaluation can never run.
    queue.push(TRX_TX, { id: TRX_TX.txID, blockNumber: 12345 });
    const result = await lookupTransaction('trx', TRX_TX.txID, {
      devnet: true,
    });
    expect(result).toMatchObject({
      status: 'ok',
      data: { networkId: 'tron:nile', blockHeight: 12345 },
    });
    const calls = vi.mocked(fetch).mock.calls;
    expect(calls[1]?.[0]).toContain('gettransactioninfobyid');
  });

  it('looks up devnet TON from testnet TonCenter', async () => {
    queue.push({ ok: true, result: [TON_ENTRY] });
    const result = await lookupTransaction('ton', TON_HASH, {
      address: TON_ADDRESS,
      devnet: true,
    });
    expect(result).toMatchObject({
      status: 'ok',
      data: { networkId: 'ton:-3' },
    });
    expect(vi.mocked(fetch).mock.calls[0]?.[0]).toContain(
      'testnet.toncenter.com',
    );
  });

  it('getRecentActivity uses the devnet adapter in devnet mode', async () => {
    const address = 'tb1qw508d6qejxtdg4y5r3zarvary0c5xw7kxpjzsx';
    const getHistory = vi.fn(async (_address: string, _limit: number) => ({
      status: 'ok' as const,
      data: [],
      source: 'stub',
      fetchedAt: 1,
    }));
    registerDevnetAdapter({
      chain: 'btc',
      networkId:
        'bip122:00000000da84f2bafbbc53dee25a72ae507ff4914b867c565be350b0da8bf043',
      getHistory,
    } as unknown as ChainAdapter);
    const result = await getRecentActivity('btc', address, 10, {
      devnet: true,
    });
    expect(result).toMatchObject({ status: 'ok', data: [] });
    expect(getHistory).toHaveBeenCalledWith(address, 10);
  });
});

// Lane B (Finish the Product, 2026-11-23): the /track hash lookup now
// covers the four newly-wired Blockscout chains (Optimism, Scroll, Celo,
// Aurora) with their own host, network id and explorer. Avalanche and
// Mantle stay unsupported for lookup — their history runs on Routescan,
// whose tx-info shape differs from Blockscout v2.
// (Appended to wallet/tracker.test.ts.)
describe('tracker — Blockscout v2 chains (Lane B)', () => {
  const queue: unknown[] = [];

  beforeEach(() => {
    queue.length = 0;
    vi.stubGlobal('fetch', vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => queue.shift(),
    })));
  });

  it('parses an Optimism transaction with its own chain, network and explorer', () => {
    expect(
      parseEthTx(ETH_TX, false, {
        chain: 'op',
        networkId: 'eip155:10',
        explorerBase: 'https://explorer.optimism.io',
      }),
    ).toMatchObject({
      chain: 'op',
      networkId: 'eip155:10',
      status: 'confirmed',
      explorerUrl: `https://explorer.optimism.io/tx/${ETH_TX.hash}`,
      source: 'blockscout',
    });
  });

  it('keeps the ETH parse exactly as before when no options are passed', () => {
    expect(parseEthTx(ETH_TX)).toMatchObject({
      chain: 'eth',
      networkId: 'eip155:1',
      explorerUrl: `https://eth.blockscout.com/tx/${ETH_TX.hash}`,
    });
  });

  it.each([
    { chain: 'op' as const, host: 'explorer.optimism.io', networkId: 'eip155:10' },
    { chain: 'scroll' as const, host: 'scrollscan.com', networkId: 'eip155:534352' },
    { chain: 'celo' as const, host: 'celo.blockscout.com', networkId: 'eip155:42220' },
    { chain: 'aurora' as const, host: 'explorer.aurora.dev', networkId: 'eip155:1313161554' },
    { chain: 'matic' as const, host: 'polygon.blockscout.com', networkId: 'eip155:137' },
    { chain: 'arb' as const, host: 'arbitrum.blockscout.com', networkId: 'eip155:42161' },
  ])('looks up a $chain transaction from its own Blockscout host', async ({ chain, host, networkId }) => {
    queue.push(ETH_TX);
    const result = await lookupTransaction(chain, ETH_TX.hash);
    expect(result).toMatchObject({
      status: 'ok',
      data: { chain, networkId, status: 'confirmed' },
    });
    expect(vi.mocked(fetch).mock.calls[0]?.[0]).toContain(
      `${host}/api/v2/transactions/${ETH_TX.hash}`,
    );
  });

  it('rejects a malformed hash for a Blockscout chain', async () => {
    expect(await lookupTransaction('op', 'not-a-hash')).toMatchObject({
      status: 'error',
    });
  });

  it('reports lookup unsupported for Base (its Blockscout host answers no CORS headers)', async () => {
    expect(await lookupTransaction('base', ETH_TX.hash)).toMatchObject({
      status: 'unsupported',
    });
  });

  it('reports lookup unsupported for Avalanche and Mantle (Routescan shape)', async () => {
    expect(await lookupTransaction('avax', ETH_TX.hash)).toMatchObject({
      status: 'unsupported',
    });
    expect(await lookupTransaction('mantle', ETH_TX.hash)).toMatchObject({
      status: 'unsupported',
    });
  });

  it('reports lookup unsupported for Linea (lineascan has no v2 route)', async () => {
    // Lane B V1, 2026-11-29, probed live: lineascan.build/api/v2/transactions
    // 302s to a 404 page, so a Linea lookup used to report "not found" for
    // confirmed transactions. The gate now excludes Linea before any fetch.
    expect(await lookupTransaction('linea', ETH_TX.hash)).toMatchObject({
      status: 'unsupported',
    });
    expect(vi.mocked(fetch)).not.toHaveBeenCalled();
  });

  it('reports lookup mainnet-only for the new chains in devnet mode', async () => {
    expect(
      await lookupTransaction('op', ETH_TX.hash, { devnet: true }),
    ).toMatchObject({ status: 'unsupported' });
  });
});

// Lane B (token-verify, 2026-11-24): the ten expanded chains whose
// Blockscout v2 API hash-matched live (mode, manta, ronin, fuse,
// syscoin, songbird, etc, flare, zetachain, hemi) are looked up from
// their own host, like the eight original chains. The wiring lane
// set their historyExplorerBase but never extended the lookup gate,
// so /track answered "not supported" for all ten.
describe('tracker — Blockscout v2 expanded chains (Lane B)', () => {
  const queue: unknown[] = [];

  beforeEach(() => {
    queue.length = 0;
    vi.stubGlobal('fetch', vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => queue.shift(),
    })));
  });

  it.each([
    { chain: 'mode' as const, host: 'explorer.mode.network', networkId: 'eip155:34443' },
    { chain: 'arc' as const, host: 'explorer.testnet.arc.io', networkId: 'eip155:5042' },
    { chain: 'ronin' as const, host: 'explorer.roninchain.com', networkId: 'eip155:2020' },
    { chain: 'fuse' as const, host: 'explorer.fuse.io', networkId: 'eip155:122' },
    { chain: 'syscoin' as const, host: 'explorer.syscoin.org', networkId: 'eip155:57' },
    { chain: 'songbird' as const, host: 'songbird-explorer.flare.network', networkId: 'eip155:19' },
    { chain: 'etc' as const, host: 'etc.blockscout.com', networkId: 'eip155:61' },
    { chain: 'flare' as const, host: 'flare-explorer.flare.network', networkId: 'eip155:14' },
    { chain: 'zetachain' as const, host: 'zetascan.com', networkId: 'eip155:7000' },
    { chain: 'hemi' as const, host: 'explorer.hemi.xyz', networkId: 'eip155:43111' },
  ])('looks up a $chain transaction from its own Blockscout host', async ({ chain, host, networkId }) => {
    queue.push(ETH_TX);
    const result = await lookupTransaction(chain, ETH_TX.hash);
    expect(result).toMatchObject({
      status: 'ok',
      data: { chain, networkId, status: 'confirmed' },
    });
    expect(vi.mocked(fetch).mock.calls[0]?.[0]).toContain(
      `${host}/api/v2/transactions/${ETH_TX.hash}`,
    );
  });

  it('answers unsupported for Manta: its Caldera explorer has no Blockscout v2 (2026-12-13)', async () => {
    expect(await lookupTransaction('manta', ETH_TX.hash)).toMatchObject({
      status: 'unsupported',
    });
  });

  it('rejects a malformed hash for an expanded Blockscout chain', async () => {
    expect(await lookupTransaction('mode', 'not-a-hash')).toMatchObject({
      status: 'error',
    });
  });

  it('reports lookup mainnet-only for an expanded chain in devnet mode', async () => {
    expect(
      await lookupTransaction('mode', ETH_TX.hash, { devnet: true }),
    ).toMatchObject({ status: 'unsupported' });
  });
});

// Lane W (§75 still-open (7)): PulseChain's Blockscout v2 API lives on
// a different host from its explorer — the lookup fetches
// api.scan.pulsechain.com while the explorer link stays
// scan.pulsechain.com. Rootstock has no v2 host at all, so its lookup
// stays unsupported (probed live 2026-11-30: explorer.rsk.co 308s to
// explorer.rootstock.io; /api/v2/stats 404s on both).
describe('tracker — PulseChain split API host (Lane W)', () => {
  const queue: unknown[] = [];

  beforeEach(() => {
    queue.length = 0;
    vi.stubGlobal('fetch', vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => queue.shift(),
    })));
  });

  it('looks up a PulseChain transaction from the API host, linking to the explorer host', async () => {
    queue.push(ETH_TX);
    const result = await lookupTransaction('pulsechain', ETH_TX.hash);
    expect(result).toMatchObject({
      status: 'ok',
      data: { chain: 'pulsechain', networkId: 'eip155:369', status: 'confirmed' },
    });
    expect(vi.mocked(fetch).mock.calls[0]?.[0]).toBe(
      `https://api.scan.pulsechain.com/api/v2/transactions/${ETH_TX.hash}`,
    );
    expect(result).toMatchObject({
      data: { explorerUrl: `https://scan.pulsechain.com/tx/${ETH_TX.hash}` },
    });
  });

  it('reports lookup unsupported for Rootstock (no Blockscout v2 host)', async () => {
    expect(await lookupTransaction('rootstock', ETH_TX.hash)).toMatchObject({
      status: 'unsupported',
    });
    expect(vi.mocked(fetch)).not.toHaveBeenCalled();
  });
});

// Lane P2-B (F30): the detail route resolves ANY real hash with the
// same lookup /track uses — Litecoin and Dogecoin gain a lookup, and
// lookupTransactionAnyChain tries every candidate chain for the
// hash's shape instead of the one chain the screen guessed.
// (Appended to wallet/tracker.test.ts.)
describe('tracker — any-chain lookup (Lane P2-B)', () => {
  const queue: unknown[] = [];

  beforeEach(() => {
    queue.length = 0;
    vi.stubGlobal('fetch', vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => queue.shift(),
    })));
  });

  // The real Litecoin transaction 3869fed5… (tip-block txid, verified
  // live against litecoinspace.org on 2026-11-27); the inputs/outputs
  // below are the mempool.shape the parser needs, not a recorded body.
  const LTC_TXID =
    '3869fed5d5b58005977830385d0310986abbc9140b6b61491992ca5ca93203c4';
  const LTC_TX = {
    txid: LTC_TXID,
    fee: 1000,
    status: {
      confirmed: true,
      block_height: 3220509,
      block_hash: '7e3ee7cf4e889a1fa9ad7b32c720bb9b779472bbcf35b982386bd0b49d0f3cbd',
      block_time: 1795819000,
    },
    vin: [{
      txid: '0000000000000000000000000000000000000000000000000000000000000000',
      vout: 0,
      prevout: { scriptpubkey_address: 'ltc1qsenderaddress0000000000000000000000', value: 2500000000 },
      is_coinbase: false,
    }],
    vout: [
      { scriptpubkey_address: 'ltc1qrecipient0000000000000000000000000000', value: 1000000000 },
      { scriptpubkey_address: 'ltc1qsenderaddress0000000000000000000000', value: 1499999000 },
    ],
  };
  const LTC_NETWORK_ID =
    'bip122:12a765e31ffd4059bada1e25190f6e98c99d9714d334efa41a195a7e7e04bfe2';

  const DOGE_TXID =
    '15107524d13e6930159ca8eb1e7e0d27256d6abde0683e73a57f0fb743f52c38';
  const DOGE_SENDER = 'D8r8y7SenderAddress0000000000000000000';
  const DOGE_RECIPIENT = 'D9s9zRecipientAddress000000000000000000';
  const DOGE_SOCHAIN = {
    status: 'success',
    data: {
      txid: DOGE_TXID,
      block_no: 6000000,
      confirmations: 120,
      time: 1795819000,
      inputs: [{ address: DOGE_SENDER, value: '100.50000000' }],
      outputs: [
        { address: DOGE_RECIPIENT, value: '100.00000000' },
        { address: DOGE_SENDER, value: '0.49900000' },
      ],
    },
  };
  const DOGE_BLOCKCYPHER = {
    hash: DOGE_TXID,
    block_height: 6000000,
    confirmations: 120,
    fees: 100000,
    confirmed: '2026-11-27T22:00:00.000Z',
    inputs: [{ addresses: [DOGE_SENDER], output_value: 10050000000 }],
    outputs: [
      { addresses: [DOGE_RECIPIENT], value: 10000000000 },
      { addresses: [DOGE_SENDER], value: 4999000000 },
    ],
  };

  it('classifies hash shapes before any network call', () => {
    expect(hashShape('0x' + 'a'.repeat(64))).toBe('evm');
    expect(hashShape('a'.repeat(64))).toBe('utxo');
    expect(
      hashShape('4Bq5kEwFejLnvu8khYxbFPzU9JKbpXgHnvmsvBMK2xjkPo7Km2zwf1X2jhsZpDXXMdrRMWXHVCmBSc1N3QEuPQUd'),
    ).toBe('sol');
    expect(hashShape('not-a-hash')).toBeNull();
    expect(hashShape('')).toBeNull();
  });

  it('parses a Litecoin transaction with the mempool shape and LTC identity', () => {
    expect(
      parseBtcTx(LTC_TX, 3220509, false, {
        chain: 'ltc',
        networkId: LTC_NETWORK_ID,
        explorerBase: 'https://litecoinspace.org',
        source: 'litecoinspace',
      }),
    ).toMatchObject({
      chain: 'ltc',
      networkId: LTC_NETWORK_ID,
      status: 'confirmed',
      confirmations: 1,
      blockHeight: 3220509,
      // Change (1.499999 LTC back to the sender) is excluded.
      amountBaseUnits: '1000000000',
      feeBaseUnits: '1000',
      from: 'ltc1qsenderaddress0000000000000000000000',
      to: 'ltc1qrecipient0000000000000000000000000000',
      explorerUrl: `https://litecoinspace.org/tx/${LTC_TXID}`,
      source: 'litecoinspace',
    });
  });

  it('looks up Litecoin from litecoinspace', async () => {
    queue.push(LTC_TX, 3220509);
    const result = await lookupTransaction('ltc', LTC_TXID);
    expect(result).toMatchObject({
      status: 'ok',
      data: { chain: 'ltc', status: 'confirmed', confirmations: 1 },
    });
    expect(vi.mocked(fetch).mock.calls[0]?.[0]).toContain(
      `litecoinspace.org/api/tx/${LTC_TXID}`,
    );
  });

  it('reports Litecoin lookup mainnet-only in devnet mode', async () => {
    expect(
      await lookupTransaction('ltc', LTC_TXID, { devnet: true }),
    ).toMatchObject({ status: 'unsupported' });
    expect(fetch).not.toHaveBeenCalled();
  });

  it('parses a Dogecoin transaction from the SoChain shape', () => {
    expect(parseDogeTx(DOGE_SOCHAIN, DOGE_TXID)).toMatchObject({
      chain: 'doge',
      status: 'confirmed',
      confirmations: 120,
      blockHeight: 6000000,
      // Change (0.499 DOGE back to the sender) is excluded.
      amountBaseUnits: '10000000000',
      feeBaseUnits: null,
      from: DOGE_SENDER,
      to: DOGE_RECIPIENT,
      explorerUrl: `https://dogechain.info/tx/${DOGE_TXID}`,
      source: 'sochain',
    });
  });

  it('parses a Dogecoin transaction from the BlockCypher shape', () => {
    expect(parseBlockcypherDogeTx(DOGE_BLOCKCYPHER, DOGE_TXID)).toMatchObject({
      chain: 'doge',
      status: 'confirmed',
      confirmations: 120,
      blockHeight: 6000000,
      amountBaseUnits: '10000000000',
      feeBaseUnits: '100000',
      from: DOGE_SENDER,
      to: DOGE_RECIPIENT,
      explorerUrl: `https://dogechain.info/tx/${DOGE_TXID}`,
      source: 'blockcypher',
    });
  });

  it('rejects a Dogecoin parse whose hash does not match the request', () => {
    expect(parseDogeTx(DOGE_SOCHAIN, '0'.repeat(64))).toBeNull();
    expect(parseBlockcypherDogeTx(DOGE_BLOCKCYPHER, '0'.repeat(64))).toBeNull();
  });

  it('looks up Dogecoin from SoChain', async () => {
    queue.push(DOGE_SOCHAIN);
    const result = await lookupTransaction('doge', DOGE_TXID);
    expect(result).toMatchObject({
      status: 'ok',
      data: { chain: 'doge', status: 'confirmed', source: 'sochain' },
    });
    expect(vi.mocked(fetch).mock.calls[0]?.[0]).toContain(
      `sochain.com/api/v3/tx/DOGE/${DOGE_TXID}`,
    );
  });

  it('falls through to BlockCypher when SoChain has no such transaction', async () => {
    queue.push({ status: 'fail', data: { error_message: 'not found' } }, DOGE_BLOCKCYPHER);
    const result = await lookupTransaction('doge', DOGE_TXID);
    expect(result).toMatchObject({
      status: 'ok',
      data: { chain: 'doge', status: 'confirmed', source: 'blockcypher' },
    });
  });

  it('reports Dogecoin lookup mainnet-only in devnet mode', async () => {
    expect(
      await lookupTransaction('doge', DOGE_TXID, { devnet: true }),
    ).toMatchObject({ status: 'unsupported' });
    expect(fetch).not.toHaveBeenCalled();
  });

  it('resolves an Optimism hash through the any-chain lookup', async () => {
    // The fan-out fires one fetch per Blockscout chain, ETH first:
    // ETH, Polygon and Arbitrum answer not-found, Optimism answers
    // with the transaction, the rest answer not-found. The queue
    // serves in call order, so the Optimism response sits fourth.
    const opHash =
      '0x2bfcadb4c53025f00c074e7990a5240aca38b1f0bf772f4b40eeb190e33c70ca';
    const notFound = { message: 'Not found' };
    queue.push(
      notFound,
      notFound,
      notFound,
      { ...ETH_TX, hash: opHash },
      notFound, notFound, notFound, notFound, notFound, notFound,
      notFound, notFound, notFound, notFound, notFound, notFound,
      notFound, notFound, notFound,
    );
    const result = await lookupTransactionAnyChain(opHash);
    expect(result).toMatchObject({
      status: 'ok',
      chain: 'op',
      data: { hash: opHash, status: 'confirmed' },
    });
  });

  it('resolves a Litecoin hash through the any-chain lookup', async () => {
    // Sequential: Bitcoin 404s, TRON answers empty, Litecoin answers.
    vi.stubGlobal('fetch', vi.fn(async (url: unknown) => {
      const target = String(url);
      if (target.includes('mempool.space')) {
        return { ok: false, status: 404, json: async () => ({}) };
      }
      if (target.includes('trongrid')) {
        return { ok: true, status: 200, json: async () => ({}) };
      }
      if (target.includes('litecoinspace.org/api/tx/')) {
        return { ok: true, status: 200, json: async () => LTC_TX };
      }
      return { ok: true, status: 200, json: async () => 3220509 };
    }));
    const result = await lookupTransactionAnyChain(LTC_TXID);
    expect(result).toMatchObject({
      status: 'ok',
      chain: 'ltc',
      data: { hash: LTC_TXID, status: 'confirmed' },
    });
  });

  it('an indexer error on one chain does not hide a hit on another', async () => {
    // Bitcoin 429s; Litecoin still resolves.
    vi.stubGlobal('fetch', vi.fn(async (url: unknown) => {
      const target = String(url);
      if (target.includes('mempool.space/api/tx/')) {
        throw new Error('HTTP 429');
      }
      if (target.includes('trongrid')) {
        return { ok: true, status: 200, json: async () => ({}) };
      }
      if (target.includes('litecoinspace.org/api/tx/')) {
        return { ok: true, status: 200, json: async () => LTC_TX };
      }
      return { ok: true, status: 200, json: async () => 3220509 };
    }));
    const result = await lookupTransactionAnyChain(LTC_TXID);
    expect(result).toMatchObject({ status: 'ok', chain: 'ltc' });
  });

  it('says a Solana signature is unsupported, not malformed', async () => {
    const result = await lookupTransactionAnyChain(
      '4Bq5kEwFejLnvu8khYxbFPzU9JKbpXgHnvmsvBMK2xjkPo7Km2zwf1X2jhsZpDXXMdrRMWXHVCmBSc1N3QEuPQUd',
    );
    expect(result).toMatchObject({ status: 'unsupported' });
    expect(fetch).not.toHaveBeenCalled();
  });

  it('reports not-found when no candidate chain has the hash', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => ({
      ok: false,
      status: 404,
      json: async () => ({}),
    })));
    const result = await lookupTransactionAnyChain('0'.repeat(64));
    expect(result).toMatchObject({ status: 'not-found' });
  });

  // 1A-F11: like the UTXO branch, an EVM not-found names the
  // networks that could not be reached instead of a bare not-found.
  it('names unreachable networks on an EVM not-found', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: unknown) => {
        const target = String(url);
        if (target.includes('eth.blockscout.com')) {
          throw new Error('HTTP 429');
        }
        return { ok: false, status: 404, json: async () => ({}) };
      }),
    );
    const result = await lookupTransactionAnyChain(`0x${'0'.repeat(64)}`);
    expect(result).toMatchObject({
      status: 'not-found',
      note: 'Some networks could not be reached; Retry may help.',
    });
  });

  // Iteration 35: one stalled explorer stranded the detail
  // screen on Loading past 42 s live — the fan-out verdict
  // waited for the slowest candidate with no deadline. A
  // stalled candidate now counts as unreachable and the
  // bounded verdict lands with the note naming it.
  it('bounds the EVM fan-out when every explorer stalls', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(() => new Promise(() => {})),
    );
    const result = await lookupTransactionAnyChain(
      `0x${'0'.repeat(64)}`,
      { deadlineMs: 50 },
    );
    expect(result).toMatchObject({
      status: 'error',
      reason: 'Network error: request timed out',
    });
  });

  it('a stalled explorer does not hide a not-found verdict', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: unknown) => {
        if (String(url).includes('eth.blockscout.com')) {
          return new Promise(() => {});
        }
        return { ok: false, status: 404, json: async () => ({}) };
      }),
    );
    const result = await lookupTransactionAnyChain(
      `0x${'0'.repeat(64)}`,
      { deadlineMs: 50 },
    );
    expect(result).toMatchObject({
      status: 'not-found',
      note: 'Some networks could not be reached; Retry may help.',
    });
  });

  it('bounds the sequential UTXO candidates by one deadline', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(() => new Promise(() => {})),
    );
    const startedAt = Date.now();
    const result = await lookupTransactionAnyChain('0'.repeat(64), {
      deadlineMs: 50,
    });
    expect(result).toMatchObject({ status: 'error' });
    expect(Date.now() - startedAt).toBeLessThan(5_000);
  });
});

describe('unbounded tracker fields (iter49)', () => {
  it('rejects oversized BTC walks and hashes whole', () => {
    expect(
      parseBtcTx(
        {
          ...BTC_TX,
          vout: Array.from({ length: 100_001 }, () => ({
            scriptpubkey_address: null,
            value: 1,
          })),
        },
        976624,
      ),
    ).toBeNull();
    expect(parseBtcTx({ ...BTC_TX, txid: 'x'.repeat(257) }, 976624)).toBeNull();
  });

  it('rejects oversized ETH amounts and bounds addresses', () => {
    expect(
      parseEthTx({ ...ETH_TX, value: '9'.repeat(1_001) }),
    ).toBeNull();
    const parsed = parseEthTx({
      ...ETH_TX,
      from: { hash: 'x'.repeat(257) },
      timestamp: 'x'.repeat(65),
    });
    expect(parsed?.from).toBeNull();
    expect(parsed?.timestamp).toBeNull();
  });

  it('rejects oversized Tron contracts and status labels', () => {
    expect(
      parseTrxTx({
        ...TRX_TX,
        raw_data: {
          ...TRX_TX.raw_data,
          contract: Array.from({ length: 1_001 }, () => TRX_TX.raw_data.contract[0]),
        },
      }),
    ).toBeNull();
    expect(
      parseTrxTx({ ...TRX_TX, ret: [{ contractRet: 'x'.repeat(65) }] }),
    ).toBeNull();
  });

  it('bounds TON value, fee and addresses', () => {
    expect(
      parseTonTxEntry({
        ...TON_ENTRY,
        in_msg: { ...TON_ENTRY.in_msg, value: '9'.repeat(1_001) },
      }),
    ).toBeNull();
    const parsed = parseTonTxEntry({ ...TON_ENTRY, fee: 'not-a-number' });
    expect(parsed?.feeBaseUnits).toBeNull();
  });

  it('rejects oversized Dogecoin walks', () => {
    const hash = 'a'.repeat(64);
    expect(
      parseDogeTx(
        {
          status: 'success',
          data: {
            txid: hash,
            block_no: 1,
            confirmations: 1,
            time: 1,
            inputs: [],
            outputs: Array.from({ length: 100_001 }, () => ({
              address: 'D'.repeat(34),
              value: '1',
            })),
          },
        },
        hash,
      ),
    ).toBeNull();
    expect(
      parseBlockcypherDogeTx(
        {
          hash,
          inputs: [],
          outputs: Array.from({ length: 100_001 }, () => ({
            addresses: ['D'.repeat(34)],
            value: 1,
          })),
        },
        hash,
      ),
    ).toBeNull();
  });
});
