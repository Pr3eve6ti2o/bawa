import { afterEach, describe, expect, it, vi } from 'vitest';
import { simulateEvmSendCall } from './tx-simulation';
import type { EvmRpcClient } from './adapters/token-balances';

const FROM = '0x1111111111111111111111111111111111111111';
const RECIPIENT = '0x2222222222222222222222222222222222222222';
const TOKEN = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';

afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

function uint256Hex(value: bigint): string {
  return value.toString(16).padStart(64, '0');
}

function transferData(to: string, amount: bigint): string {
  return `0xa9059cbb${to.toLowerCase().replace(/^0x/, '').padStart(64, '0')}${uint256Hex(amount)}`;
}

/** ABI-encoded `Error(string)` revert data for the given reason. */
function errorStringData(reason: string): string {
  const bytes = new TextEncoder().encode(reason);
  const data = [...bytes].map((b) => b.toString(16).padStart(2, '0')).join('');
  const padded = data.padEnd(Math.ceil(data.length / 64) * 64, '0');
  return `0x08c379a0${uint256Hex(32n)}${uint256Hex(BigInt(bytes.length))}${padded}`;
}

/** ABI-encoded `Panic(uint256)` revert data for the given code. */
function panicData(code: bigint): string {
  return `0x4e487b71${uint256Hex(code)}`;
}

function mockClient(
  impl: (args: { method: string; params?: unknown[] }) => Promise<unknown>,
): EvmRpcClient {
  return { request: vi.fn(impl) };
}

describe('simulateEvmSendCall', () => {
  it('native ok: the exact call is eth_call-ed and the preview figures are reported', async () => {
    const request = vi.fn(async () => '0x');
    const client: EvmRpcClient = { request };
    const result = await simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: RECIPIENT,
      data: '0x',
      value: '1000000000000000000',
      gasLimitBaseUnits: '21000',
      evmClient: client,
    });
    expect(result).toEqual({
      status: 'ok',
      chain: 'eth',
      kind: 'native',
      amountBaseUnits: '1000000000000000000',
      recipient: RECIPIENT,
      approvalsChange: 'none',
      note: expect.any(String),
    });
    expect(request).toHaveBeenCalledWith({
      method: 'eth_call',
      params: [
        {
          from: FROM,
          to: RECIPIENT,
          data: '0x',
          value: '0xde0b6b3a7640000',
          gas: '0x5208',
        },
        'latest',
      ],
    });
  });

  it('ERC-20 ok: a true return decodes the recipient and amount from the calldata', async () => {
    const client = mockClient(async () => `0x${uint256Hex(1n)}`);
    const result = await simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: TOKEN,
      data: transferData(RECIPIENT, 2500000n),
      value: '0',
      evmClient: client,
    });
    expect(result).toEqual({
      status: 'ok',
      chain: 'eth',
      kind: 'token',
      amountBaseUnits: '2500000',
      recipient: RECIPIENT,
      approvalsChange: 'none',
      note: expect.any(String),
    });
  });

  it('ERC-20 ok: an empty return is a non-standard token (USDT-style), not a failure', async () => {
    const client = mockClient(async () => '0x');
    const result = await simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: TOKEN,
      data: transferData(RECIPIENT, 2500000n),
      value: '0',
      evmClient: client,
    });
    expect(result.status).toBe('ok');
    expect(result).toMatchObject({ kind: 'token', amountBaseUnits: '2500000' });
  });

  it('ERC-20 false return: the transfer would return false, so it reverts', async () => {
    const client = mockClient(async () => `0x${uint256Hex(0n)}`);
    const result = await simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: TOKEN,
      data: transferData(RECIPIENT, 2500000n),
      value: '0',
      evmClient: client,
    });
    expect(result).toEqual({
      status: 'revert',
      chain: 'eth',
      reason: 'The token transfer would return false — the tokens would not move.',
    });
  });

  it('revert: a reason string in the error message is parsed', async () => {
    const client = mockClient(async () => {
      throw new Error('execution reverted: ERC20: transfer amount exceeds balance');
    });
    const result = await simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: RECIPIENT,
      data: '0x',
      value: '1000000000000000000',
      evmClient: client,
    });
    expect(result).toEqual({
      status: 'revert',
      chain: 'eth',
      reason: 'ERC20: transfer amount exceeds balance',
    });
  });

  it('revert: a bare "revert X" message is parsed', async () => {
    const client = mockClient(async () => {
      throw new Error('revert Not enough tokens');
    });
    const result = await simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: RECIPIENT,
      data: '0x',
      value: '1000000000000000000',
      evmClient: client,
    });
    expect(result).toEqual({
      status: 'revert',
      chain: 'eth',
      reason: 'Not enough tokens',
    });
  });

  it('revert: Error(string) data is ABI-decoded and kept as raw data', async () => {
    const data = errorStringData('Insufficient balance');
    const client = mockClient(async () => {
      throw Object.assign(new Error('execution reverted'), { data });
    });
    const result = await simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: RECIPIENT,
      data: '0x',
      value: '1000000000000000000',
      evmClient: client,
    });
    expect(result).toEqual({
      status: 'revert',
      chain: 'eth',
      reason: 'Insufficient balance',
      rawRevertData: data,
    });
  });

  it('revert: Panic(uint256) data is decoded to plain language', async () => {
    const data = panicData(0x11n);
    const client = mockClient(async () => {
      throw Object.assign(new Error('execution reverted'), { data });
    });
    const result = await simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: RECIPIENT,
      data: '0x',
      value: '1000000000000000000',
      evmClient: client,
    });
    expect(result).toEqual({
      status: 'revert',
      chain: 'eth',
      reason: 'The contract hit an arithmetic overflow.',
      rawRevertData: data,
    });
  });

  it('revert: an unparseable revert falls back to the generic reason', async () => {
    const client = mockClient(async () => {
      throw new Error('execution reverted');
    });
    const result = await simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: RECIPIENT,
      data: '0x',
      value: '1000000000000000000',
      evmClient: client,
    });
    expect(result).toEqual({
      status: 'revert',
      chain: 'eth',
      reason: 'The transaction would revert on-chain.',
    });
  });

  it('RPC throws: an ordinary failure is unavailable, never a fake ok', async () => {
    const client = mockClient(async () => {
      throw new Error('fetch failed');
    });
    const result = await simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: RECIPIENT,
      data: '0x',
      value: '1000000000000000000',
      evmClient: client,
    });
    expect(result).toEqual({
      status: 'unavailable',
      chain: 'eth',
      reason: 'The network did not answer the simulation check.',
    });
  });

  it('timeout: a call that never answers is unavailable after 10 s', async () => {
    vi.useFakeTimers();
    const client = mockClient(() => new Promise<unknown>(() => {}));
    const promise = simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: RECIPIENT,
      data: '0x',
      value: '1000000000000000000',
      evmClient: client,
    });
    const assertion = expect(promise).resolves.toEqual({
      status: 'unavailable',
      chain: 'eth',
      reason: 'The simulation check timed out before the network answered.',
    });
    await vi.advanceTimersByTimeAsync(10_000);
    await assertion;
  });

  it('unparseable token return: a malformed return is unavailable, not ok', async () => {
    const client = mockClient(async () => '0x1234');
    const result = await simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: TOKEN,
      data: transferData(RECIPIENT, 2500000n),
      value: '0',
      evmClient: client,
    });
    expect(result.status).toBe('unavailable');
  });

  it('unsupported call: data that is not a native send or a transfer is unavailable', async () => {
    const client = mockClient(async () => '0x');
    const result = await simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: TOKEN,
      data: '0x095ea7b300000000000000000000000022222222222222222222222222222222222222220000000000000000000000000000000000000000000000000000000000000001',
      value: '0',
      evmClient: client,
    });
    expect(result).toEqual({
      status: 'unavailable',
      chain: 'eth',
      reason: 'The simulation cannot check this call type.',
    });
  });
});

describe('unbounded simulation inputs (iter49)', () => {
  it('refuses an oversized amount without calling the network', async () => {
    const client = mockClient(async () => '0x');
    const result = await simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: RECIPIENT,
      data: '0x',
      value: '9'.repeat(1_001),
      evmClient: client,
    });
    expect(result.status).toBe('unavailable');
  });

  it('refuses oversized calldata as an unsupported call', async () => {
    const client = mockClient(async () => '0x');
    const result = await simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: TOKEN,
      data: '0x' + 'ab'.repeat(100_000),
      value: '0',
      evmClient: client,
    });
    expect(result).toEqual({
      status: 'unavailable',
      chain: 'eth',
      reason: 'The simulation cannot check this call type.',
    });
  });

  it('bounds retained revert data and message scanning', async () => {
    const error = Object.assign(
      new Error('execution reverted: ' + 'x'.repeat(20_000)),
      { data: '0x08c379a0' + 'ab'.repeat(20_000), code: 3 },
    );
    const client = mockClient(async () => {
      throw error;
    });
    const result = await simulateEvmSendCall({
      chain: 'eth',
      from: FROM,
      to: RECIPIENT,
      data: '0x',
      value: '1',
      evmClient: client,
    });
    expect(result.status).toBe('revert');
    if (result.status === 'revert') {
      expect(result.reason.length).toBeLessThanOrEqual(301);
      expect((result.rawRevertData ?? '').length).toBeLessThanOrEqual(25_000);
    }
  });
});
