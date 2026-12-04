// @vitest-environment node
// G-02 Lane C: the send-flow simulation dispatch — which engine runs
// for which chain, with which inputs, and what devnet does. The
// engines themselves are mocked; their behaviour is covered in
// tx-simulation.test.ts and sol-simulation.test.ts.
import { afterEach, describe, expect, it, vi } from 'vitest';
import { runSendSimulation } from './run-send-simulation';
import { simulateEvmSendCall } from './tx-simulation';
import { simulateSolanaSend } from './sol-simulation';
import { buildErc20TransferData } from './send';
import { evmClientForChain } from './adapters/token-balances';
import { DEVNET_CHAIN_CONFIGS } from './devnet-endpoints';
import type { TokenRecord } from './tokens';

vi.mock('./tx-simulation', () => ({
  simulateEvmSendCall: vi.fn(),
}));

vi.mock('./sol-simulation', () => ({
  simulateSolanaSend: vi.fn(),
}));

// The real encoder lives in wallet/send.ts; this test only needs the
// dispatch to pass the encoder's output through, so a local encoder
// with the same shape (selector + padded address + padded amount)
// stands in for it. The encoder itself is covered in send.test.ts.
vi.mock('./send', () => ({
  buildErc20TransferData: vi.fn(
    (to: string, amount: string) =>
      `0xa9059cbb${to.toLowerCase().replace(/^0x/, '').padStart(64, '0')}${BigInt(amount).toString(16).padStart(64, '0')}`,
  ),
}));

vi.mock('./adapters/token-balances', () => ({
  evmClientForChain: vi.fn(() => ({ request: vi.fn() })),
}));

const FROM = '0x1111111111111111111111111111111111111111';
const RECIPIENT = '0x2222222222222222222222222222222222222222';
const TOKEN = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';
const AMOUNT = '1000000000000000000';

const EVM_OK = {
  status: 'ok',
  chain: 'eth',
  kind: 'native',
  amountBaseUnits: AMOUNT,
  recipient: RECIPIENT,
  approvalsChange: 'none',
} as const;

afterEach(() => {
  vi.restoreAllMocks();
  vi.mocked(simulateEvmSendCall).mockReset();
  vi.mocked(simulateSolanaSend).mockReset();
  vi.mocked(buildErc20TransferData).mockClear();
  vi.mocked(evmClientForChain).mockClear();
});

describe('runSendSimulation', () => {
  it('EVM native mainnet: eth_call-s the exact send (to recipient, data 0x, value amount)', async () => {
    vi.mocked(simulateEvmSendCall).mockResolvedValue(EVM_OK);
    const result = await runSendSimulation({
      chain: 'eth',
      from: FROM,
      to: RECIPIENT,
      amountBaseUnits: AMOUNT,
      token: null,
      gasLimitBaseUnits: '21000',
      devnet: false,
    });
    expect(result).toEqual(EVM_OK);
    expect(vi.mocked(simulateEvmSendCall).mock.calls).toHaveLength(1);
    expect(vi.mocked(simulateEvmSendCall).mock.calls[0]?.[0]).toEqual({
      chain: 'eth',
      from: FROM,
      to: RECIPIENT,
      data: '0x',
      value: AMOUNT,
      gasLimitBaseUnits: '21000',
    });
    expect(vi.mocked(simulateSolanaSend).mock.calls).toHaveLength(0);
  });

  it('EVM token mainnet: calls the token contract with transfer calldata, value 0', async () => {
    const tokenOk = {
      status: 'ok',
      chain: 'eth',
      kind: 'token',
      amountBaseUnits: '1000000',
      recipient: RECIPIENT,
      approvalsChange: 'none',
    } as const;
    vi.mocked(simulateEvmSendCall).mockResolvedValue(tokenOk);
    const token: TokenRecord = {
      chain: 'eth',
      contract: TOKEN,
      decimals: 6,
      symbol: 'USDC',
      name: 'USD Coin',
      coingeckoId: 'usd-coin',
      addedAtMs: 0,
    };
    const result = await runSendSimulation({
      chain: 'eth',
      from: FROM,
      to: RECIPIENT,
      amountBaseUnits: '1000000',
      token,
      gasLimitBaseUnits: '100000',
      devnet: false,
    });
    expect(result).toEqual(tokenOk);
    expect(vi.mocked(buildErc20TransferData).mock.calls).toEqual([
      [RECIPIENT, '1000000'],
    ]);
    const input = vi.mocked(simulateEvmSendCall).mock.calls[0]?.[0];
    expect(input?.to).toBe(TOKEN);
    expect(input?.value).toBe('0');
    expect(input?.data).toMatch(/^0xa9059cbb/);
  });

  it('EVM devnet (eth/Sepolia): the engine gets the devnet RPC client, not mainnet', async () => {
    vi.mocked(simulateEvmSendCall).mockResolvedValue(EVM_OK);
    const result = await runSendSimulation({
      chain: 'eth',
      from: FROM,
      to: RECIPIENT,
      amountBaseUnits: AMOUNT,
      token: null,
      devnet: true,
    });
    expect(result).toEqual(EVM_OK);
    expect(vi.mocked(evmClientForChain).mock.calls).toEqual([
      ['eth', DEVNET_CHAIN_CONFIGS.eth.rpcUrl],
    ]);
    const input = vi.mocked(simulateEvmSendCall).mock.calls[0]?.[0];
    expect(input?.evmClient).toBeDefined();
  });

  it('EVM devnet on a non-eth chain: unavailable, no engine called, never mainnet', async () => {
    const result = await runSendSimulation({
      chain: 'bsc',
      from: FROM,
      to: RECIPIENT,
      amountBaseUnits: AMOUNT,
      token: null,
      devnet: true,
    });
    expect(result?.status).toBe('unavailable');
    expect(vi.mocked(simulateEvmSendCall).mock.calls).toHaveLength(0);
    expect(vi.mocked(evmClientForChain).mock.calls).toHaveLength(0);
  });

  it('Solana native: simulateSolanaSend with kind native, no mint', async () => {
    const solOk = {
      status: 'ok',
      chain: 'sol',
      kind: 'native',
      amountBaseUnits: '1000000000',
      recipient: 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK',
      approvalsChange: 'none',
      observedRecipientAmountBaseUnits: '1000000000',
    } as const;
    vi.mocked(simulateSolanaSend).mockResolvedValue(solOk);
    const result = await runSendSimulation({
      chain: 'sol',
      from: 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK',
      to: 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK',
      amountBaseUnits: '1000000000',
      token: null,
      devnet: false,
    });
    expect(result).toEqual(solOk);
    expect(vi.mocked(simulateSolanaSend).mock.calls[0]?.[0]).toEqual({
      from: 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK',
      to: 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK',
      amountBaseUnits: '1000000000',
      kind: 'native',
      mint: undefined,
      decimals: undefined,
    });
    expect(vi.mocked(simulateEvmSendCall).mock.calls).toHaveLength(0);
  });

  it('Solana token: kind token with the mint and decimals', async () => {
    vi.mocked(simulateSolanaSend).mockResolvedValue({
      status: 'ok',
      chain: 'sol',
      kind: 'token',
      amountBaseUnits: '1000000',
      recipient: 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK',
      approvalsChange: 'none',
    });
    await runSendSimulation({
      chain: 'sol',
      from: 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK',
      to: 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK',
      amountBaseUnits: '1000000',
      token: {
        chain: 'sol',
        contract: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
        decimals: 6,
        symbol: 'USDC',
        name: 'USD Coin',
        coingeckoId: 'usd-coin',
        addedAtMs: 0,
      },
      devnet: false,
    });
    expect(vi.mocked(simulateSolanaSend).mock.calls[0]?.[0]).toEqual({
      from: 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK',
      to: 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK',
      amountBaseUnits: '1000000',
      kind: 'token',
      mint: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
      decimals: 6,
    });
  });

  it('Solana devnet: unavailable, no engine called, never mainnet', async () => {
    const result = await runSendSimulation({
      chain: 'sol',
      from: 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK',
      to: 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK',
      amountBaseUnits: '1000000000',
      token: null,
      devnet: true,
    });
    expect(result?.status).toBe('unavailable');
    expect(vi.mocked(simulateSolanaSend).mock.calls).toHaveLength(0);
  });

  it('BTC/TRX/TON: null — no simulation leg, never a faked result', async () => {
    for (const chain of ['btc', 'trx', 'ton'] as const) {
      const result = await runSendSimulation({
        chain,
        from: FROM,
        to: RECIPIENT,
        amountBaseUnits: AMOUNT,
        token: null,
        devnet: false,
      });
      expect(result).toBeNull();
    }
    expect(vi.mocked(simulateEvmSendCall).mock.calls).toHaveLength(0);
    expect(vi.mocked(simulateSolanaSend).mock.calls).toHaveLength(0);
  });
});
