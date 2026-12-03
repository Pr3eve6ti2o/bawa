import { afterEach, describe, expect, it, vi } from 'vitest';
import { bytesToBase64Url, crc16Xmodem } from '../../engine/address-codecs';
import { base64ToHex, createTonAdapter } from './ton';
import { BROADCAST_DISABLED_MESSAGE, type TonWalletVersion } from './types';

const ADDRESS = 'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn';
const OTHER = 'UQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ';

// The EQ (bounceable) spellings of ADDRESS and OTHER — same accounts,
// flag 0x11 instead of 0x51, CRC recomputed (verified with a Python
// CRC16-XMODEM check on 2026-12-02).
const ADDRESS_EQ = 'EQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wDyEi';
const OTHER_EQ = 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c';

// base64 of 32 zero bytes except the last byte 0x01 — deterministic fixture.
const HASH_B64 = 'AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAE=';

function mockRpcSequence(results: unknown[]): void {
  const queue = [...results];
  vi.stubGlobal(
    'fetch',
    vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({ ok: true, result: queue.shift() }),
    })),
  );
}

type RawResponse = { ok: boolean; status: number; body: unknown };

/** Raw HTTP responses (ok/status), for retry tests where fetch must fail. */
function mockFetchRawSequence(responses: RawResponse[]): ReturnType<typeof vi.fn> {
  const queue = [...responses];
  const fetchMock = vi.fn(async () => {
    const next = queue.shift();
    if (!next) throw new Error('fetch queue exhausted');
    return { ok: next.ok, status: next.status, json: async () => next.body };
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

const okRpc = (result: unknown): RawResponse => ({
  ok: true,
  status: 200,
  body: { ok: true, result },
});
const http503 = (): RawResponse => ({ ok: false, status: 503, body: {} });
const http404 = (): RawResponse => ({ ok: false, status: 404, body: {} });

// The masterchain genesis (`init`) pins are the network identity
// (L-36): mainnet's and testnet's differ, both read live from
// toncenter.com / testnet.toncenter.com on 2026-12-02.
const MASTERCHAIN_INIT = {
  workchain: -1,
  shard: '0',
  seqno: 0,
  root_hash: 'F6OpKZKqvqeFp6CQmFomXNMfMj2EnaUSOXN+Mh+wVWk=',
  file_hash: 'XplPz01CXAps5qeSWUtxcyBfdAo5zVb1N979KLSKD24=',
};
const TESTNET_MASTERCHAIN_INIT = {
  workchain: -1,
  shard: '0',
  seqno: 0,
  root_hash: 'gj+B8wb/AmlPk1z1AhVI484rhrUpgSr2oSFIh56VoSg=',
  file_hash: 'Z+IKwYS54DmmJmesw/nAD5DzWadnOCMzee+kdgSYDOg=',
};

const MASTERCHAIN = {
  last: { seqno: 12345678 },
  init: MASTERCHAIN_INIT,
};
const TESTNET_MASTERCHAIN = {
  last: { seqno: 12345678 },
  init: TESTNET_MASTERCHAIN_INIT,
};

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe('base64ToHex', () => {
  it('converts a TonCenter tx hash to hex', () => {
    expect(base64ToHex(HASH_B64)).toBe(
      '0000000000000000000000000000000000000000000000000000000000000001',
    );
  });
});

describe('ton adapter — balance', () => {
  it('returns the nanoTON balance with decimals 9', async () => {
    mockRpcSequence([MASTERCHAIN, '123456789']);
    const adapter = createTonAdapter();
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('123456789');
      expect(result.data.decimals).toBe(9);
      expect(result.data.networkId).toBe('ton:-239');
    }
  });

  it('reports an exact zero, not an error', async () => {
    mockRpcSequence([MASTERCHAIN, '0']);
    const adapter = createTonAdapter();
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.data.valueBaseUnits).toBe('0');
  });

  it('rejects an invalid address', async () => {
    const adapter = createTonAdapter();
    const result = await adapter.getBalance('not-a-ton-address');
    expect(result.status).toBe('error');
  });

  it('maps TonCenter ok:false to an error result', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({
        ok: true,
        status: 200,
        json: async () => ({ ok: false, error: 'account not found' }),
      })),
    );
    const adapter = createTonAdapter();
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') expect(result.reason).toMatch(/account not found/);
  });
});

describe('ton adapter — rate limiting', () => {
  it('concurrent balance and history share one identity check', async () => {
    mockRpcSequence([MASTERCHAIN, '123456789', []]);
    const adapter = createTonAdapter();

    const [balance, history] = await Promise.all([
      adapter.getBalance(ADDRESS),
      adapter.getHistory(ADDRESS),
    ]);

    expect(balance.status).toBe('ok');
    expect(history.status).toBe('ok');
    expect(
      (fetch as unknown as { mock: { calls: unknown[][] } }).mock.calls.length,
    ).toBe(3);
  });

  it('spaces concurrent calls by the minimum gap (serial gate)', async () => {
    // Phase 3, Lane H: TonCenter's keyless tier allows ~1 req/s. The
    // identity check, the balance and the history must start at least
    // one gap apart, or history 429s. A 50 ms test gap keeps this fast.
    const startedAt: number[] = [];
    const queue = [MASTERCHAIN, '123456789', []];
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        startedAt.push(Date.now());
        return {
          ok: true,
          status: 200,
          json: async () => ({ ok: true, result: queue.shift() }),
        };
      }),
    );
    const adapter = createTonAdapter({ minCallGapMs: 50 });

    const [balance, history] = await Promise.all([
      adapter.getBalance(ADDRESS),
      adapter.getHistory(ADDRESS),
    ]);

    expect(balance.status).toBe('ok');
    expect(history.status).toBe('ok');
    expect(startedAt).toHaveLength(3);
    // 45 ms allows timer slop on the 50 ms gap; a missing gate would
    // show ~0 ms between the identity check and the balance.
    expect((startedAt[1] as number) - (startedAt[0] as number)).toBeGreaterThanOrEqual(45);
    expect((startedAt[2] as number) - (startedAt[1] as number)).toBeGreaterThanOrEqual(45);
  });

  it('a 429 then a 200 returns the balance', async () => {
    vi.stubGlobal(
      'fetch',
      vi
        .fn()
        .mockResolvedValueOnce({
          ok: false,
          status: 429,
          json: async () => ({
            ok: false,
            result: 'Ratelimit exceed',
            code: 429,
          }),
        })
        .mockResolvedValueOnce({
          ok: true,
          status: 200,
          json: async () => ({ ok: true, result: MASTERCHAIN }),
        })
        .mockResolvedValueOnce({
          ok: true,
          status: 200,
          json: async () => ({ ok: true, result: '456' }),
        }),
    );
    const adapter = createTonAdapter({ retryDelaysMs: [1, 1] });

    const result = await adapter.getBalance(ADDRESS);

    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('456');
    }
  });

  it('a persistent 429 returns an honest error, never zero', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({
        ok: false,
        status: 429,
        json: async () => ({
          ok: false,
          result: 'Ratelimit exceed',
          code: 429,
        }),
      })),
    );
    const adapter = createTonAdapter({ retryDelaysMs: [1, 1] });

    const result = await adapter.getBalance(ADDRESS);

    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toMatch(/rate limit/i);
    }
    expect(result.status).not.toBe('ok');
  });
});

// Lane B V3 fixtures: a minimal cell bit-writer plus a friendly
// address encoder, so Jetton bodies are built from readable parts
// (op, amount, addresses) instead of hardcoded base64.
/** Hex string to bytes. */
function hexBytes(hex: string): Uint8Array {
  const out = new Uint8Array(hex.length / 2);
  for (let i = 0; i < out.length; i += 1) {
    out[i] = Number.parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  }
  return out;
}

/** Bounceable mainnet friendly address for a workchain + 32-byte hash. */
function friendlyAddress(workchain: number, hash: Uint8Array): string {
  const bytes = new Uint8Array(36);
  bytes[0] = 0x11;
  bytes[1] = workchain & 0xff;
  bytes.set(hash, 2);
  const crc = crc16Xmodem(bytes.slice(0, 34));
  bytes[34] = (crc >> 8) & 0xff;
  bytes[35] = crc & 0xff;
  return bytesToBase64Url(bytes);
}

function bitWriter(): {
  write(value: bigint, count: number): void;
  writeCoins(amount: bigint): void;
  writeAddress(workchain: number, hash: Uint8Array): void;
  toBase64(): string;
} {
  const bits: number[] = [];
  const write = (value: bigint, count: number): void => {
    for (let i = count - 1; i >= 0; i -= 1) {
      bits.push(Number((value >> BigInt(i)) & 1n));
    }
  };
  const writeCoins = (amount: bigint): void => {
    const bytes: number[] = [];
    let rest = amount;
    while (rest > 0n) {
      bytes.unshift(Number(rest & 0xffn));
      rest >>= 8n;
    }
    write(BigInt(bytes.length), 4);
    for (const byte of bytes) write(BigInt(byte), 8);
  };
  const writeAddress = (workchain: number, hash: Uint8Array): void => {
    write(2n, 2);
    write(0n, 1);
    write(BigInt(workchain & 0xff), 8);
    for (const byte of hash) write(BigInt(byte), 8);
  };
  const toBase64 = (): string => {
    const bytes = new Uint8Array(Math.ceil(bits.length / 8));
    bits.forEach((bit, i) => {
      if (bit === 1) {
        const index = Math.floor(i / 8);
        bytes[index] = (bytes[index] ?? 0) | (1 << (7 - (i % 8)));
      }
    });
    let binary = '';
    for (const byte of bytes) binary += String.fromCharCode(byte);
    return btoa(binary);
  };
  return { write, writeCoins, writeAddress, toBase64 };
}

// The ADDRESS hash (decoded from the real UQ address above, CRC-verified).
const USER_HASH_HEX = 'bb819bc655d0b16613c06b3663e376da80171261f36fc1066899e8de98ce700f';

describe('ton adapter — history', () => {
  it('maps in/out with base64→hex hashes', async () => {
    mockRpcSequence([
      MASTERCHAIN,
      [
        {
          transaction_id: { lt: '100', hash: HASH_B64 },
          utime: 1700000000,
          in_msg: { source: OTHER, destination: ADDRESS, value: '500000000' },
          out_msgs: [],
        },
        {
          transaction_id: { lt: '101', hash: HASH_B64 },
          utime: 1700000001,
          in_msg: { source: '', destination: ADDRESS, value: '0' },
          out_msgs: [{ destination: OTHER, value: '250000000' }],
        },
      ],
    ]);
    const adapter = createTonAdapter();
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(2);
      expect(result.data[0]?.direction).toBe('in');
      expect(result.data[0]?.amountBaseUnits).toBe('500000000');
      expect(result.data[0]?.counterparty).toBe(OTHER);
      expect(result.data[0]?.hash).toBe(
        '0000000000000000000000000000000000000000000000000000000000000001',
      );
      expect(result.data[0]?.timestamp).toBe(1700000000000);
      expect(result.data[1]?.direction).toBe('out');
      expect(result.data[1]?.amountBaseUnits).toBe('250000000');
      expect(result.data[1]?.explorerUrl).toContain('https://tonviewer.com/transaction/');
    }
  });

  it('falls back to a zero amount for a non-numeric in-message value (1A-F41)', async () => {
    mockRpcSequence([
      MASTERCHAIN,
      [
        {
          transaction_id: { lt: '100', hash: HASH_B64 },
          utime: 1700000000,
          in_msg: { source: OTHER, destination: ADDRESS, value: 'not-a-number' },
          out_msgs: [],
        },
      ],
    ]);
    const adapter = createTonAdapter();
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]?.direction).toBe('in');
      expect(result.data[0]?.amountBaseUnits).toBe('0');
    }
  });

  // Lane B V3 (remainder): a plain-TON transaction with several out
  // messages sums every out value — the old code showed only the
  // first leg (outMsgs[0]).
  it('sums every out message instead of showing only the first leg', async () => {
    mockRpcSequence([
      MASTERCHAIN,
      [
        {
          transaction_id: { lt: '100', hash: HASH_B64 },
          utime: 1700000000,
          in_msg: { source: OTHER, destination: ADDRESS, value: '900000000' },
          out_msgs: [
            { destination: OTHER, value: '250000000' },
            { destination: OTHER, value: '100000000' },
          ],
        },
      ],
    ]);
    const adapter = createTonAdapter();
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        direction: 'out',
        amountBaseUnits: '350000000',
        counterparty: OTHER,
      });
    }
  });

  it('shows no counterparty when the out messages go to different destinations', async () => {
    mockRpcSequence([
      MASTERCHAIN,
      [
        {
          transaction_id: { lt: '100', hash: HASH_B64 },
          utime: 1700000000,
          in_msg: { source: '', destination: ADDRESS, value: '0' },
          out_msgs: [
            { destination: OTHER, value: '250000000' },
            { destination: ADDRESS, value: '100000000' },
          ],
        },
      ],
    ]);
    const adapter = createTonAdapter();
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        direction: 'out',
        amountBaseUnits: '350000000',
        counterparty: null,
      });
    }
  });

  // L-36: the self-transfer check compares by account, not by string —
  // the wallet address is UQ, the out message names it in its EQ
  // spelling, and the row must still read as a self-transfer.
  it('names a self-transfer when the counterparty arrives in the other spelling', async () => {
    mockRpcSequence([
      MASTERCHAIN,
      [
        {
          transaction_id: { lt: '100', hash: HASH_B64 },
          utime: 1700000000,
          in_msg: { source: '', destination: ADDRESS, value: '0' },
          out_msgs: [{ destination: ADDRESS_EQ, value: '250000000' }],
        },
      ],
    ]);
    const adapter = createTonAdapter();
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        direction: 'self',
        amountBaseUnits: '250000000',
        counterparty: null,
      });
    }
  });

  // L-36: the destination dedupe is by account too — two out messages
  // to one account, one in each spelling, are one counterparty.
  it('names one counterparty when the same account arrives in both spellings', async () => {
    mockRpcSequence([
      MASTERCHAIN,
      [
        {
          transaction_id: { lt: '100', hash: HASH_B64 },
          utime: 1700000000,
          in_msg: { source: '', destination: ADDRESS, value: '0' },
          out_msgs: [
            { destination: OTHER, value: '250000000' },
            { destination: OTHER_EQ, value: '100000000' },
          ],
        },
      ],
    ]);
    const adapter = createTonAdapter();
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        direction: 'out',
        amountBaseUnits: '350000000',
        counterparty: OTHER,
      });
    }
  });

  it('returns an empty list when there are no transactions', async () => {
    mockRpcSequence([MASTERCHAIN, []]);
    const adapter = createTonAdapter();
    const result = await adapter.getHistory(ADDRESS);
    expect(result).toEqual(expect.objectContaining({ status: 'ok', data: [] }));
  });

  // Lane B L6: a malformed tx hash skips the entry instead of
  // throwing out of the whole history list.
  it('skips an entry with a malformed transaction hash', async () => {
    mockRpcSequence([
      MASTERCHAIN,
      [
        {
          transaction_id: { lt: '100', hash: '!!!not-base64!!!' },
          utime: 1700000000,
          in_msg: { source: OTHER, destination: ADDRESS, value: '500000000' },
          out_msgs: [],
        },
        {
          transaction_id: { lt: '101', hash: HASH_B64 },
          utime: 1700000001,
          in_msg: { source: OTHER, destination: ADDRESS, value: '500000000' },
          out_msgs: [],
        },
      ],
    ]);
    const adapter = createTonAdapter();
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]?.amountBaseUnits).toBe('500000000');
    }
  });

  // Lane B V3: a Jetton transfer renders the token amount (25 USDT),
  // not the attached TON (0.01 TON of gas/forwarding).
  it('renders a Jetton transfer as the token leg, not the attached TON', async () => {
    const jettonWalletHash = new Uint8Array(32).fill(2);
    const jettonWallet = friendlyAddress(0, jettonWalletHash);
    const jettonWalletRaw = `0:${[...jettonWalletHash]
      .map((b) => b.toString(16).padStart(2, '0'))
      .join('')}`;
    const recipientHash = new Uint8Array(32).fill(3);
    const recipient = friendlyAddress(0, recipientHash);
    const writer = bitWriter();
    writer.write(0x0f8a7ea5n, 32);
    writer.write(1n, 64);
    writer.writeCoins(25000000n);
    writer.writeAddress(0, recipientHash);
    writer.writeAddress(0, hexBytes(USER_HASH_HEX));
    writer.write(0n, 1);
    writer.writeCoins(1n);
    writer.write(0n, 1);
    const bodyB64 = writer.toBase64();
    const queue = [
      MASTERCHAIN,
      [
        {
          transaction_id: { lt: '102', hash: HASH_B64 },
          utime: 1700000002,
          in_msg: { source: '', destination: ADDRESS, value: '0' },
          out_msgs: [
            {
              destination: jettonWallet,
              value: '10000000',
              msg_data: { '@type': 'msg.dataRaw', body: bodyB64 },
              // The real field carries a trailing newline (trimmed).
              message: `${bodyB64}\n`,
            },
          ],
        },
      ],
    ];
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        if (url.includes('tonapi.io')) {
          return {
            ok: true,
            status: 200,
            json: async () => ({
              wallet_address: { address: jettonWalletRaw },
            }),
          };
        }
        return {
          ok: true,
          status: 200,
          json: async () => ({ ok: true, result: queue.shift() }),
        };
      }),
    );
    const adapter = createTonAdapter({ minCallGapMs: 0 });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        direction: 'out',
        amountBaseUnits: '25000000',
        token: { symbol: 'USD\u20ae', decimals: 6 },
        counterparty: recipient,
      });
    }
  });

  // Lane B V3: a Jetton leg the wallet lookup cannot attribute falls
  // back to the plain-TON rendering (the attached TON, with the
  // Jetton wallet as the counterparty).
  it('falls back to plain TON when a Jetton leg cannot be attributed', async () => {
    const jettonWalletHash = new Uint8Array(32).fill(2);
    const jettonWallet = friendlyAddress(0, jettonWalletHash);
    const recipientHash = new Uint8Array(32).fill(3);
    const writer = bitWriter();
    writer.write(0x0f8a7ea5n, 32);
    writer.write(1n, 64);
    writer.writeCoins(25000000n);
    writer.writeAddress(0, recipientHash);
    writer.writeAddress(0, hexBytes(USER_HASH_HEX));
    writer.write(0n, 1);
    writer.writeCoins(1n);
    writer.write(0n, 1);
    const bodyB64 = writer.toBase64();
    const queue = [
      MASTERCHAIN,
      [
        {
          transaction_id: { lt: '102', hash: HASH_B64 },
          utime: 1700000002,
          in_msg: { source: '', destination: ADDRESS, value: '0' },
          out_msgs: [
            {
              destination: jettonWallet,
              value: '10000000',
              msg_data: { '@type': 'msg.dataRaw', body: bodyB64 },
              message: bodyB64,
            },
          ],
        },
      ],
    ];
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        if (url.includes('tonapi.io')) {
          // A wallet for a different master: no attribution.
          return {
            ok: true,
            status: 200,
            json: async () => ({
              wallet_address: {
                address: `0:${'09'.repeat(32)}`,
              },
            }),
          };
        }
        return {
          ok: true,
          status: 200,
          json: async () => ({ ok: true, result: queue.shift() }),
        };
      }),
    );
    const adapter = createTonAdapter({ minCallGapMs: 0 });
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toHaveLength(1);
      expect(result.data[0]).toMatchObject({
        direction: 'out',
        amountBaseUnits: '10000000',
        counterparty: jettonWallet,
      });
      expect(result.data[0]?.token).toBeUndefined();
    }
  });
});

describe('ton adapter — fee, seqno, broadcast', () => {
  it('fee estimation is unavailable, never a fabricated number', async () => {
    const adapter = createTonAdapter();
    const result = await adapter.estimateFee();
    expect(result.status).toBe('unavailable');
  });

  it('returns the wallet seqno from runGetMethod', async () => {
    mockRpcSequence([
      MASTERCHAIN,
      { exit_code: 0, stack: [['num', '0x1a']] },
    ]);
    const adapter = createTonAdapter();
    const result = await adapter.getTxInputs(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toEqual({ kind: 'seqno', seqno: 26, walletVersion: 'v4r2' });
    }
  });

  it('seqno 0 is a valid seqno, never a missing value (item 3 regression)', async () => {
    // A fresh wallet has seqno 0. The ton 16.3.0 validUntil regression was
    // exactly this: seqno 0 treated as absent/bogus. It must parse to 0.
    mockRpcSequence([
      MASTERCHAIN,
      { exit_code: 0, stack: [['num', '0x0']] },
    ]);
    const adapter = createTonAdapter();
    const result = await adapter.getTxInputs(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toEqual({ kind: 'seqno', seqno: 0, walletVersion: 'v4r2' });
    }
  });

  it('returns seqno 0 for an uninitialized wallet whose seqno run fails', async () => {
    // Live devnet finding (Lane D, 2026-11-22): TonCenter answers
    // runGetMethod seqno on an uninitialized wallet with ok:true but
    // exit_code -13 and a garbage stack (0x14c97). The stack value is
    // meaningless on a failed run and must never be read as a seqno —
    // the wallet was signed with seqno 85143 and the network rejected
    // the message. An uninitialized account has seqno 0 by definition.
    mockRpcSequence([
      MASTERCHAIN,
      { exit_code: -13, stack: [['num', '0x14c97']] },
      { state: 'uninitialized' },
    ]);
    const adapter = createTonAdapter();
    const result = await adapter.getTxInputs(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toEqual({ kind: 'seqno', seqno: 0, walletVersion: 'v4r2' });
    }
  });

  it('rejects a failed seqno run when the account is active', async () => {
    // A failed run on an active account is a real error, not a fresh
    // wallet: the original invalid-response error is surfaced.
    mockRpcSequence([
      MASTERCHAIN,
      { exit_code: -13, stack: [['num', '0x14c97']] },
      { state: 'active' },
    ]);
    const adapter = createTonAdapter();
    const result = await adapter.getTxInputs(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toMatch(/Invalid response/);
    }
  });

  it('rejects a failed seqno run when the account state cannot be read', async () => {
    mockRpcSequence([
      MASTERCHAIN,
      { exit_code: -13, stack: [['num', '0x14c97']] },
      {},
    ]);
    const adapter = createTonAdapter();
    const result = await adapter.getTxInputs(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toMatch(/Invalid response/);
    }
  });

  it('broadcast stays disabled', async () => {
    const adapter = createTonAdapter();
    await expect(adapter.broadcast('deadbeef')).rejects.toThrow(
      BROADCAST_DISABLED_MESSAGE,
    );
  });
});

describe('ton adapter — schema validation (item 3)', () => {
  it('rejects a non-string balance instead of passing it on', async () => {
    mockRpcSequence([MASTERCHAIN, 12345]);
    const adapter = createTonAdapter();
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toMatch(/Invalid response/);
    }
  });

  it('rejects a masterchain response without a seqno', async () => {
    mockRpcSequence([{ last: {} }]);
    const adapter = createTonAdapter();
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') expect(result.reason).toMatch(/identity/i);
  });

  // L-36: the identity check pins the network's genesis `init` block,
  // not just a well-formed seqno — a testnet endpoint answering with
  // its own init must fail on the mainnet adapter, and vice versa.
  it('rejects a testnet masterchain on the mainnet adapter', async () => {
    mockRpcSequence([TESTNET_MASTERCHAIN]);
    const adapter = createTonAdapter();
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toMatch(/identity/i);
      expect(result.reason).toMatch(/mainnet/i);
    }
  });

  it('accepts the testnet masterchain on the devnet adapter, and rejects the mainnet one', async () => {
    // Devnet mode accepts testnet-flagged forms only (kQ/0Q) — a
    // mainnet UQ address is an isolation error, so the devnet calls
    // use ADDRESS's kQ spelling (same account, flag 0x91, CRC
    // recomputed — verified with a Python CRC16-XMODEM check).
    const ADDRESS_TESTNET =
      'kQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD5qo';
    mockRpcSequence([TESTNET_MASTERCHAIN, '123456789']);
    const devnet = createTonAdapter({ acceptTestnetAddresses: true });
    const ok = await devnet.getBalance(ADDRESS_TESTNET);
    expect(ok.status).toBe('ok');

    mockRpcSequence([MASTERCHAIN]);
    const wrong = createTonAdapter({ acceptTestnetAddresses: true });
    const result = await wrong.getBalance(ADDRESS_TESTNET);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toMatch(/identity/i);
      expect(result.reason).toMatch(/testnet/i);
    }
  });

  it('rejects a malformed seqno stack', async () => {
    mockRpcSequence([MASTERCHAIN, { stack: [['num', 'not-hex']] }]);
    const adapter = createTonAdapter();
    const result = await adapter.getTxInputs(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toMatch(/Invalid response/);
    }
  });

  it('rejects a non-list transaction response', async () => {
    mockRpcSequence([MASTERCHAIN, { not: 'a list' }]);
    const adapter = createTonAdapter();
    const result = await adapter.getHistory(ADDRESS);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toMatch(/Invalid response/);
    }
  });
});

describe('ton adapter — wallet version (item 4)', () => {
  it('carries the configured version in the tx inputs', async () => {
    mockRpcSequence([MASTERCHAIN, { stack: [['num', '0x1a']] }]);
    const adapter = createTonAdapter({ version: 'v5r1' });
    const result = await adapter.getTxInputs(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data).toEqual({ kind: 'seqno', seqno: 26, walletVersion: 'v5r1' });
    }
  });

  it('throws at construction on an unknown version', () => {
    // assertTonWalletVersion throws BawaError INVALID_INPUT ('Invalid input.').
    expect(
      () => createTonAdapter({ version: 'v9' as unknown as TonWalletVersion }),
    ).toThrow('Invalid input.');
  });
});

describe('ton adapter — retry (item 2)', () => {
  it('retries a transient 503 and then succeeds', async () => {
    const fetchMock = mockFetchRawSequence([
      okRpc(MASTERCHAIN),
      http503(),
      http503(),
      okRpc('123456789'),
    ]);
    const adapter = createTonAdapter();
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.data.valueBaseUnits).toBe('123456789');
    // 1 identity + 3 balance attempts: the two 503s were retried, not lost.
    expect(fetchMock).toHaveBeenCalledTimes(4);
  });

  it('does not retry a terminal 404', async () => {
    const fetchMock = mockFetchRawSequence([
      okRpc(MASTERCHAIN),
      http404(),
      http404(),
    ]);
    const adapter = createTonAdapter();
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
    // 1 identity + 1 TonCenter balance attempt + 1 TonAPI fallback
    // attempt: a 404 is terminal, never retried — the TonAPI call is a
    // different endpoint, not a retry of the same one.
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });
});

describe('ton adapter — TonAPI balance fallback (UI/UX fixes, item 19)', () => {
  const TONAPI = 'https://tonapi.invalid';

  /** TonCenter is down; TonAPI answers the account + head reads. */
  function mockTonApiFallback(): void {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        if (url.startsWith('https://toncenter.com')) {
          throw new Error('Network error: toncenter down');
        }
        if (url.startsWith(`${TONAPI}/v2/accounts/`)) {
          return { ok: true, status: 200, json: async () => ({ balance: '987654321' }) };
        }
        if (url.startsWith(`${TONAPI}/v2/blockchain/masterchain-head`)) {
          return { ok: true, status: 200, json: async () => ({ seqno: 107174694 }) };
        }
        throw new Error(`unexpected url ${url}`);
      }),
    );
  }

  it('loads a balance through TonAPI when TonCenter is down', async () => {
    mockTonApiFallback();
    const adapter = createTonAdapter({ tonApiBaseUrl: TONAPI });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('987654321');
      expect(result.data.source).toBe('tonapi');
    }
  });

  it('errors when TonCenter and TonAPI are both down', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        throw new Error('Network error: all endpoints down');
      }),
    );
    const adapter = createTonAdapter({ tonApiBaseUrl: TONAPI });
    const result = await adapter.getBalance(ADDRESS);
    expect(result.status).toBe('error');
  });
});
