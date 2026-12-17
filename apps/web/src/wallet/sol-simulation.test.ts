import { describe, expect, it, vi } from 'vitest';
import { encodeBase58 } from '../engine/address-codecs';
import type { FetchTransport } from './adapters/types';
import { deriveAssociatedTokenAddress } from './adapters/token-balances';
import { SolTransaction } from './solana-tx';
import { simulateSolanaSend } from './sol-simulation';

// A real mainnet address (PublicNode probe, sol.ts header).
const FROM = '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM';
// Deterministic valid addresses built from fixed bytes — no
// invented base58 strings that might not decode to 32 bytes.
const TO = encodeBase58(
  new Uint8Array(Array.from({ length: 32 }, (_v, i) => i + 1)),
);
const BLOCKHASH = encodeBase58(
  new Uint8Array(Array.from({ length: 32 }, (_v, i) => (i * 7 + 3) % 256)),
);
// USDC mint (token-balances.test.ts SOL_USDC_MINT), 6 decimals.
const MINT = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
const SYSTEM_PROGRAM = '11111111111111111111111111111111';
const TOKEN_PROGRAM = 'TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA';
const ASSOCIATED_TOKEN_PROGRAM = 'ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL';

type SimHandlers = {
  blockhash?: string | Error;
  balance?: number | Error;
  accountInfo?: unknown | Error;
  simulate?: unknown | Error;
};

/**
 * Fake Solana JSON-RPC transport: dispatches on the method parsed
 * from the request body, like the sol adapter tests. Every handler
 * defaults to a benign value; an Error throws like a dead endpoint.
 */
function mockTransport(
  handlers: SimHandlers,
): FetchTransport & { request: ReturnType<typeof vi.fn> } {
  const request = vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}')) as {
      method?: string;
      params?: unknown[];
    };
    if (body.method === 'getLatestBlockhash') {
      if (handlers.blockhash instanceof Error) throw handlers.blockhash;
      return {
        jsonrpc: '2.0',
        id: 1,
        result: {
          context: { slot: 1 },
          value: {
            blockhash: handlers.blockhash ?? BLOCKHASH,
            lastValidBlockHeight: 100,
          },
        },
      };
    }
    if (body.method === 'getBalance') {
      if (handlers.balance instanceof Error) throw handlers.balance;
      return {
        jsonrpc: '2.0',
        id: 1,
        result: { context: { slot: 1 }, value: handlers.balance ?? 0 },
      };
    }
    if (body.method === 'getAccountInfo') {
      if (handlers.accountInfo instanceof Error) throw handlers.accountInfo;
      return {
        jsonrpc: '2.0',
        id: 1,
        result: { context: { slot: 1 }, value: handlers.accountInfo ?? null },
      };
    }
    if (body.method === 'simulateTransaction') {
      if (handlers.simulate instanceof Error) throw handlers.simulate;
      return {
        jsonrpc: '2.0',
        id: 1,
        result: { context: { slot: 1 }, value: handlers.simulate },
      };
    }
    throw new Error('unexpected method ' + String(body.method ?? ''));
  });
  return { request };
}

/** A jsonParsed SPL token account with the given token amount. */
function tokenAccountJson(amount: string): Record<string, unknown> {
  return {
    lamports: 2039280,
    owner: TOKEN_PROGRAM,
    data: {
      parsed: {
        info: {
          mint: MINT,
          owner: TO,
          state: 'initialized',
          tokenAmount: { amount, decimals: 6, uiAmount: Number(amount) / 1000000 },
        },
        type: 'account',
      },
      program: 'spl-token',
      space: 165,
    },
    executable: false,
    rentEpoch: 0,
  };
}

/** A jsonParsed system account with the given lamports. */
function systemAccountJson(lamports: number): Record<string, unknown> {
  return {
    lamports,
    owner: SYSTEM_PROGRAM,
    data: ['', 'base64'],
    executable: false,
    rentEpoch: 0,
  };
}

function base64ToBytes(base64: string): Uint8Array {
  const binary = atob(base64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

/**
 * The simulateTransaction call the implementation made: the
 * base64 transaction and the config object, read back from the
 * mock's recorded calls.
 */
function simulateCall(
  transport: FetchTransport & { request: ReturnType<typeof vi.fn> },
): { txBase64: string; config: Record<string, unknown> } {
  for (const call of transport.request.mock.calls) {
    const init = call[1] as RequestInit | undefined;
    const body = JSON.parse(String(init?.body ?? '{}')) as {
      method?: string;
      params?: unknown[];
    };
    if (body.method === 'simulateTransaction') {
      return {
        txBase64: String(body.params?.[0] ?? ''),
        config: (body.params?.[1] ?? {}) as Record<string, unknown>,
      };
    }
  }
  throw new Error('no simulateTransaction call recorded');
}

describe('simulateSolanaSend — native SOL', () => {
  it('returns ok with the observed recipient lamports', async () => {
    const transport = mockTransport({
      balance: 1000000,
      simulate: {
        err: null,
        logs: [
          'Program 11111111111111111111111111111111 invoke [1]',
          'Program 11111111111111111111111111111111 success',
        ],
        accounts: [systemAccountJson(900000), systemAccountJson(1500000)],
        unitsConsumed: 0,
      },
    });
    const result = await simulateSolanaSend({
      from: FROM,
      to: TO,
      amountBaseUnits: '500000',
      kind: 'native',
      transport,
    });
    expect(result).toEqual({
      status: 'ok',
      chain: 'sol',
      kind: 'native',
      amountBaseUnits: '500000',
      recipient: TO,
      approvalsChange: 'none',
      observedRecipientAmountBaseUnits: '500000',
    });
  });

  it('submits the exact unsigned transfer the send flow signs', async () => {
    const transport = mockTransport({
      balance: 1000000,
      simulate: {
        err: null,
        logs: [],
        accounts: [systemAccountJson(900000), systemAccountJson(1500000)],
        unitsConsumed: 0,
      },
    });
    await simulateSolanaSend({
      from: FROM,
      to: TO,
      amountBaseUnits: '500000',
      kind: 'native',
      transport,
    });
    const { txBase64, config } = simulateCall(transport);
    expect(config['sigVerify']).toBe(false);
    expect(config['commitment']).toBe('processed');
    expect(config['encoding']).toBe('base64');
    const accountsConfig = config['accounts'] as Record<string, unknown>;
    expect(accountsConfig['encoding']).toBe('jsonParsed');
    expect(accountsConfig['addresses']).toEqual([FROM, TO]);
    const parsed = SolTransaction.from(base64ToBytes(txBase64));
    expect(parsed.feePayer.toBase58()).toBe(FROM);
    expect(parsed.recentBlockhash).toBe(BLOCKHASH);
    expect(parsed.instructions).toHaveLength(1);
    const instruction = parsed.instructions[0]!;
    expect(instruction.programId.toBase58()).toBe(SYSTEM_PROGRAM);
    // SystemProgram.transfer: u32-LE index 2, u64-LE lamports.
    const view = new DataView(instruction.data.buffer);
    expect(view.getUint32(0, true)).toBe(2);
    expect(view.getBigUint64(4, true)).toBe(500000n);
    expect(instruction.keys[0]!.pubkey.toBase58()).toBe(FROM);
    expect(instruction.keys[1]!.pubkey.toBase58()).toBe(TO);
  });
});

describe('simulateSolanaSend — SPL tokens', () => {
  it('returns ok with the observed recipient token amount', async () => {
    const transport = mockTransport({
      accountInfo: tokenAccountJson('100'),
      simulate: {
        err: null,
        logs: [],
        accounts: [tokenAccountJson('500'), tokenAccountJson('600')],
        unitsConsumed: 0,
      },
    });
    const result = await simulateSolanaSend({
      from: FROM,
      to: TO,
      amountBaseUnits: '500',
      kind: 'token',
      mint: MINT,
      decimals: 6,
      transport,
    });
    expect(result).toEqual({
      status: 'ok',
      chain: 'sol',
      kind: 'token',
      amountBaseUnits: '500',
      recipient: TO,
      approvalsChange: 'none',
      observedRecipientAmountBaseUnits: '500',
    });
  });

  it('submits TransferChecked alone when the recipient token account exists', async () => {
    const transport = mockTransport({
      accountInfo: tokenAccountJson('100'),
      simulate: {
        err: null,
        logs: [],
        accounts: [tokenAccountJson('500'), tokenAccountJson('600')],
        unitsConsumed: 0,
      },
    });
    await simulateSolanaSend({
      from: FROM,
      to: TO,
      amountBaseUnits: '500',
      kind: 'token',
      mint: MINT,
      decimals: 6,
      transport,
    });
    const { txBase64, config } = simulateCall(transport);
    const senderAta = deriveAssociatedTokenAddress(FROM, MINT);
    const recipientAta = deriveAssociatedTokenAddress(TO, MINT);
    const accountsConfig = config['accounts'] as Record<string, unknown>;
    expect(accountsConfig['addresses']).toEqual([senderAta, recipientAta]);
    const parsed = SolTransaction.from(base64ToBytes(txBase64));
    expect(parsed.instructions).toHaveLength(1);
    const instruction = parsed.instructions[0]!;
    expect(instruction.programId.toBase58()).toBe(TOKEN_PROGRAM);
    // TransferChecked: u8 discriminator 12, u64-LE amount, u8 decimals.
    expect(instruction.data[0]).toBe(12);
    expect(new DataView(instruction.data.buffer).getBigUint64(1, true)).toBe(500n);
    expect(instruction.data[9]).toBe(6);
  });

  it('creates the recipient token account first when it is missing, with pre-sim zero', async () => {
    const transport = mockTransport({
      accountInfo: null,
      simulate: {
        err: null,
        logs: [],
        accounts: [tokenAccountJson('500'), tokenAccountJson('500')],
        unitsConsumed: 0,
      },
    });
    const result = await simulateSolanaSend({
      from: FROM,
      to: TO,
      amountBaseUnits: '500',
      kind: 'token',
      mint: MINT,
      decimals: 6,
      transport,
    });
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.observedRecipientAmountBaseUnits).toBe('500');
      expect(result.note).toContain('does not exist yet');
    }
    const { txBase64 } = simulateCall(transport);
    const parsed = SolTransaction.from(base64ToBytes(txBase64));
    expect(parsed.instructions).toHaveLength(2);
    expect(parsed.instructions[0]!.programId.toBase58()).toBe(
      ASSOCIATED_TOKEN_PROGRAM,
    );
    expect(parsed.instructions[0]!.data).toHaveLength(0);
    expect(parsed.instructions[1]!.programId.toBase58()).toBe(TOKEN_PROGRAM);
  });
});

describe('simulateSolanaSend — revert', () => {
  it('returns revert with the first error log line as the reason', async () => {
    const transport = mockTransport({
      balance: 100,
      simulate: {
        err: { InstructionError: [0, { Custom: 1 }] },
        logs: [
          'Program 11111111111111111111111111111111 invoke [1]',
          'Program 11111111111111111111111111111111 failed: insufficient funds for instruction',
          'Program 11111111111111111111111111111111 failed: custom program error: 0x1',
        ],
        accounts: null,
        unitsConsumed: 0,
      },
    });
    const result = await simulateSolanaSend({
      from: FROM,
      to: TO,
      amountBaseUnits: '500000',
      kind: 'native',
      transport,
    });
    expect(result.status).toBe('revert');
    if (result.status === 'revert') {
      expect(result.reason).toContain('insufficient funds');
      expect(result.rawRevertData).toContain('InstructionError');
    }
  });

  it('returns revert with the plain fallback when the logs carry no reason', async () => {
    const transport = mockTransport({
      balance: 100,
      simulate: {
        err: { InstructionError: [0, 'InvalidAccountData'] },
        logs: [],
        accounts: null,
        unitsConsumed: 0,
      },
    });
    const result = await simulateSolanaSend({
      from: FROM,
      to: TO,
      amountBaseUnits: '500000',
      kind: 'native',
      transport,
    });
    expect(result).toEqual({
      status: 'revert',
      chain: 'sol',
      reason: 'The transaction would fail on-chain.',
      rawRevertData: '{"InstructionError":[0,"InvalidAccountData"]}',
    });
  });
});

describe('simulateSolanaSend — unavailable', () => {
  it('returns unavailable when the RPC throws', async () => {
    const transport = mockTransport({
      blockhash: new Error('network down'),
    });
    const result = await simulateSolanaSend({
      from: FROM,
      to: TO,
      amountBaseUnits: '500000',
      kind: 'native',
      transport,
    });
    expect(result.status).toBe('unavailable');
    if (result.status === 'unavailable') {
      expect(result.reason).toContain('could not be reached');
    }
  });

  it('returns unavailable on timeout', async () => {
    const hanging: FetchTransport = {
      request: () => new Promise<never>(() => {}),
    };
    const result = await simulateSolanaSend({
      from: FROM,
      to: TO,
      amountBaseUnits: '500000',
      kind: 'native',
      transport: hanging,
      timeoutMs: 50,
    });
    expect(result.status).toBe('unavailable');
    if (result.status === 'unavailable') {
      expect(result.reason).toContain('timed out');
    }
  });

  it('returns unavailable on an unparseable simulation response', async () => {
    const transport = mockTransport({
      balance: 1000000,
      simulate: {},
    });
    const result = await simulateSolanaSend({
      from: FROM,
      to: TO,
      amountBaseUnits: '500000',
      kind: 'native',
      transport,
    });
    expect(result.status).toBe('unavailable');
  });

  it('returns unavailable for invalid input without touching the network', async () => {
    const transport = mockTransport({ balance: 1000000 });
    const result = await simulateSolanaSend({
      from: FROM,
      to: 'not-an-address',
      amountBaseUnits: '500000',
      kind: 'native',
      transport,
    });
    expect(result.status).toBe('unavailable');
    expect(transport.request).not.toHaveBeenCalled();
  });
});

describe('unbounded simulation inputs (iter49)', () => {
  it('refuses an oversized amount without touching the network', async () => {
    const transport = mockTransport({ balance: 1000000 });
    const result = await simulateSolanaSend({
      from: FROM,
      to: TO,
      amountBaseUnits: '9'.repeat(1_001),
      kind: 'native',
      transport,
    });
    expect(result.status).toBe('unavailable');
    expect(transport.request).not.toHaveBeenCalled();
  });

  it('caps the log walk and bounds raw revert data', async () => {
    const transport = mockTransport({
      balance: 100,
      simulate: {
        err: { InstructionError: [0, { Custom: 'x'.repeat(5_000) }] },
        logs: [
          ...Array.from({ length: 1_001 }, () => 'Program log: ok'),
          'Program failed: too late to be read',
        ],
        accounts: null,
        unitsConsumed: 0,
      },
    });
    const result = await simulateSolanaSend({
      from: FROM,
      to: TO,
      amountBaseUnits: '500000',
      kind: 'native',
      transport,
    });
    expect(result.status).toBe('revert');
    if (result.status === 'revert') {
      expect(result.reason).toBe('The transaction would fail on-chain.');
      expect((result.rawRevertData ?? '').length).toBeLessThanOrEqual(500);
    }
  });
});
