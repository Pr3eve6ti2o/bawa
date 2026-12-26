// P2.4: unverified execution paths are OFF by default at the
// library level. These tests run with no env stub first (the
// shipped default), then opt in per test with stubEnv — the
// Vitest config must never force-enable the flag for the suite.
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  UNVERIFIED_PATHS_ENV,
  unverifiedPathDisabledReason,
  unverifiedPathsEnabled,
} from './unverified-paths';
import {
  buildGasZipDepositTx,
  fetchGasZipChains,
  fetchGasZipQuote,
  type GasZipQuote,
} from './gaszip-refuel';
import { fetchStonfiQuote } from './stonfi-quotes';
import {
  broadcastStonfiOrderTon,
  signStonfiOrderTonOffline,
} from './stonfi-signing';
import { providersForPair } from './swap-providers';

afterEach(() => {
  vi.unstubAllEnvs();
});

describe('unverifiedPathsEnabled (default off)', () => {
  it('is off when the env var is unset', () => {
    vi.stubEnv(UNVERIFIED_PATHS_ENV, '');
    expect(unverifiedPathsEnabled()).toBe(false);
  });

  it('is off for 0, false and any other value', () => {
    for (const value of ['0', 'false', 'no', 'yes', '2', 'on']) {
      vi.stubEnv(UNVERIFIED_PATHS_ENV, value);
      expect(unverifiedPathsEnabled()).toBe(false);
    }
  });

  it('is on only for 1 or true (trimmed, case-insensitive)', () => {
    for (const value of ['1', 'true', ' TRUE ', 'True']) {
      vi.stubEnv(UNVERIFIED_PATHS_ENV, value);
      expect(unverifiedPathsEnabled()).toBe(true);
    }
  });

  it('names the path and the opt-in in the disabled reason', () => {
    const reason = unverifiedPathDisabledReason('gas.zip refuel');
    expect(reason).toContain('gas.zip refuel');
    expect(reason).toContain(`${UNVERIFIED_PATHS_ENV}=1`);
  });
});

describe('library gates with the flag off (shipped default)', () => {
  it('gas.zip chains and quote refuse before any network call', async () => {
    vi.stubEnv(UNVERIFIED_PATHS_ENV, '');
    const fetchFn = vi.fn(async () => {
      throw new Error('must not be called');
    });
    const chains = await fetchGasZipChains({
      fetchFn: fetchFn as unknown as typeof fetch,
    });
    expect(chains.status).toBe('unavailable');
    const quote = await fetchGasZipQuote(
      {
        fromChain: 'eth',
        toChain: 'base',
        fromAmountBaseUnits: '5000000000000000',
        fromAddress: '0x1111111111111111111111111111111111111111',
        toAddress: '0x1111111111111111111111111111111111111111',
      },
      { fetchFn: fetchFn as unknown as typeof fetch },
    );
    expect(quote.status).toBe('unavailable');
    expect(fetchFn).not.toHaveBeenCalled();
  });

  it('gas.zip deposit build refuses even for an existing quote', () => {
    vi.stubEnv(UNVERIFIED_PATHS_ENV, '');
    const quote = {
      depositTo: '0x2222222222222222222222222222222222222222',
      depositData: '0x',
      depositValueHex: '0x1',
    } as GasZipQuote;
    const built = buildGasZipDepositTx(quote, '1');
    expect(built.ok).toBe(false);
    if (!built.ok) {
      expect(built.reason).toContain('gas.zip refuel is switched off');
    }
  });

  it('STON.fi quote, signing and broadcast refuse', async () => {
    vi.stubEnv(UNVERIFIED_PATHS_ENV, '');
    const quote = await fetchStonfiQuote({
      fromChain: 'ton',
      toChain: 'base',
      fromToken: {
        kind: 'token',
        contract: 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
        symbol: 'USDT',
        decimals: 6,
      },
      toToken: {
        kind: 'token',
        contract: '0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913',
        symbol: 'USDC',
        decimals: 6,
      },
      fromAmountBaseUnits: '1000000',
    } as Parameters<typeof fetchStonfiQuote>[0]);
    expect(quote.status).toBe('not-covered');

    const signed = await signStonfiOrderTonOffline(
      'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about',
      '',
      { messages: [] } as Parameters<typeof signStonfiOrderTonOffline>[2],
      0,
      {
        maxTotalSendNano: '0',
        intent: {
          kind: 'transaction',
          chain: 'ton',
          to: 'UQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ',
          amountBaseUnits: '0',
          sequence: '0',
        },
        expectedFromAddress:
          'UQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ',
        expectedTargets: [
          'UQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ',
        ],
        maxJettonAmountBaseUnits: '0',
      },
    );
    expect(signed.ok).toBe(false);
    if (!signed.ok) {
      expect(signed.reason).toContain('STON.fi swaps is switched off');
    }

    const fetchFn = vi.fn(async () => {
      throw new Error('must not be called');
    });
    const broadcast = await broadcastStonfiOrderTon('AAAA', {
      fetchFn: fetchFn as unknown as typeof fetch,
    });
    expect(broadcast.status).toBe('error');
    expect(fetchFn).not.toHaveBeenCalled();
  });

  it('coverage wording mirrors the gate; Velora stays covered', () => {
    vi.stubEnv(UNVERIFIED_PATHS_ENV, '');
    const statuses = providersForPair(
      'eth',
      { kind: 'native', symbol: 'ETH', decimals: 18 },
      'eth',
      {
        kind: 'token',
        contract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
        symbol: 'USDC',
        decimals: 6,
      },
    );
    const byProvider = new Map(statuses.map((s) => [s.provider, s]));
    // LI.FI is P2.5 (router pinning), not gated here.
    expect(byProvider.get('lifi')?.status).toBe('covered');
    expect(byProvider.get('stonfi')?.status).toBe('not-covered');
    expect(byProvider.get('velora')?.status).toBe('covered');
  });

  it('opting in restores STON.fi coverage wording', () => {
    vi.stubEnv(UNVERIFIED_PATHS_ENV, '1');
    const statuses = providersForPair(
      'ton',
      {
        kind: 'token',
        contract: 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
        symbol: 'USDT',
        decimals: 6,
      },
      'base',
      {
        kind: 'token',
        contract: '0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913',
        symbol: 'USDC',
        decimals: 6,
      },
    );
    const stonfi = statuses.find((s) => s.provider === 'stonfi');
    expect(stonfi?.status).toBe('covered');
  });
});

describe('TON devnet signing (P2.4 + S4 separate key)', () => {
  const MNEMONIC =
    'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about';

  it('refuses devnet signing by default, before key use', async () => {
    vi.stubEnv(UNVERIFIED_PATHS_ENV, '');
    const { signTonOffline } = await import('./send');
    const result = await signTonOffline(
      MNEMONIC,
      '',
      '0QAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ',
      '100000000',
      0,
      { devnet: true },
    );
    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.reason).toContain('TON devnet signing is switched off');
    }
  });

  it('devnet TON address comes from a separate key, not the mainnet key re-flagged', async () => {
    const { deriveAddressesAt, deriveDevnetAddressesAt } =
      await import('./core');
    const { toTonTestnetUqAddress, tonAccountIdentity } =
      await import('./devnet');
    const mainnet = await deriveAddressesAt(MNEMONIC, '', 0, 0);
    const devnet = await deriveDevnetAddressesAt(MNEMONIC, '', 0, 0);
    // Not the old S4 shape: devnet is not mainnet with a new flag.
    expect(devnet.ton).not.toBe(toTonTestnetUqAddress(mainnet.ton));
    expect(tonAccountIdentity(devnet.ton)).not.toBe(
      tonAccountIdentity(mainnet.ton),
    );
  });

  it('enabled devnet signing signs from the separate devnet address', async () => {
    vi.stubEnv(UNVERIFIED_PATHS_ENV, '1');
    const { signTonOffline } = await import('./send');
    const { deriveDevnetAddressesAt } = await import('./core');
    const devnet = await deriveDevnetAddressesAt(MNEMONIC, '', 0, 0);
    const result = await signTonOffline(
      MNEMONIC,
      '',
      devnet.ton,
      '100000000',
      0,
      { devnet: true },
    );
    expect(result.ok).toBe(true);
    if (result.ok) expect(result.from).toBe(devnet.ton);
  });
});
