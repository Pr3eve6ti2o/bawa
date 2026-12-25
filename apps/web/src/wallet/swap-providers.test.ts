// Tests for the provider-aware swap comparison (Lane C): coverage
// labelling from the four provider clients, and route selection
// (cheapest live quote wins, Relay > STON.fi > Velora > LI.FI on ties).
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
// P2.4: this file's subject is an unverified path, off by default
// in shipped builds. Opt in per test here — never via the Vitest
// config — and prove the default-off gate in
// unverified-paths.test.ts.
beforeEach(() => {
  vi.stubEnv('VITE_ENABLE_UNVERIFIED_PATHS', '1');
  // Relay coverage is availability only with a configured proxy
  // holding the secret key server-side; stub one for the covered
  // cases and prove the absent case below.
  vi.stubEnv('VITE_RELAY_PROXY_URL', 'https://proxy.example.com/relay');
});
afterEach(() => {
  vi.unstubAllEnvs();
});

import {
  COMPARE_CHAINS,
  PROVIDER_INFO,
  UNCOVERED_CHAINS,
  providersForPair,
  selectBestRoute,
} from './swap-providers';
import type { SwapTokenChoice } from './swap-quotes';

const NATIVE = (symbol: string, decimals: number): SwapTokenChoice => ({
  kind: 'native',
  symbol,
  decimals,
});
const TON_USDT: SwapTokenChoice = {
  kind: 'token',
  contract: 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
  symbol: 'USDT',
  decimals: 6,
};
const BASE_USDC: SwapTokenChoice = {
  kind: 'token',
  contract: '0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913',
  symbol: 'USDC',
  decimals: 6,
};
const ETH_USDC: SwapTokenChoice = {
  kind: 'token',
  contract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
  symbol: 'USDC',
  decimals: 6,
};

describe('COMPARE_CHAINS / UNCOVERED_CHAINS', () => {
  it('offers every chain at least one provider covers', () => {
    expect(COMPARE_CHAINS).toContain('eth');
    expect(COMPARE_CHAINS).toContain('sol');
    expect(COMPARE_CHAINS).toContain('matic');
    // Relay adds these four to the pickers (LI.FI alone cannot route them).
    expect(COMPARE_CHAINS).toContain('btc');
    expect(COMPARE_CHAINS).toContain('trx');
    expect(COMPARE_CHAINS).toContain('ton');
    expect(COMPARE_CHAINS).toContain('xrp');
  });

  it('leaves the no-provider slice uncovered, with honest reasons', () => {
    expect(UNCOVERED_CHAINS).toContain('cosmos');
    expect(UNCOVERED_CHAINS).toContain('cardano');
    expect(UNCOVERED_CHAINS).toContain('starknet');
    expect(UNCOVERED_CHAINS).toContain('ltc');
    expect(UNCOVERED_CHAINS).toContain('doge');
    expect(UNCOVERED_CHAINS).toContain('stellar');
    expect(UNCOVERED_CHAINS).not.toContain('eth');
    expect(UNCOVERED_CHAINS).not.toContain('ton');
    expect(UNCOVERED_CHAINS).not.toContain('xrp');
    expect(UNCOVERED_CHAINS).not.toContain('btc');
  });
});

describe('providersForPair', () => {
  it('covers an EVM pair with LI.FI and Relay, not STON.fi (native is not a stablecoin)', () => {
    const statuses = providersForPair('eth', NATIVE('ETH', 18), 'matic', NATIVE('POL', 18));
    expect(statuses.find((entry) => entry.provider === 'lifi')?.status).toBe('covered');
    expect(statuses.find((entry) => entry.provider === 'relay')?.status).toBe('covered');
    const stonfi = statuses.find((entry) => entry.provider === 'stonfi');
    expect(stonfi?.status).toBe('not-covered');
    if (stonfi?.status === 'not-covered') {
      expect(stonfi.reason).toContain('stablecoins only');
    }
  });

  it('covers the TON corridor with STON.fi only for TON USDT', () => {
    const statuses = providersForPair('ton', TON_USDT, 'base', BASE_USDC);
    expect(statuses.find((entry) => entry.provider === 'stonfi')?.status).toBe('covered');
    expect(statuses.find((entry) => entry.provider === 'lifi')?.status).toBe('not-covered');
    // Relay's TON leg is GRAM only — a TON USDT is not a solver currency.
    expect(statuses.find((entry) => entry.provider === 'relay')?.status).toBe('not-covered');
  });

  it('covers a same-chain EVM pair with Velora, not a cross-chain one', () => {
    const sameChain = providersForPair('eth', NATIVE('ETH', 18), 'eth', ETH_USDC);
    expect(sameChain.find((entry) => entry.provider === 'velora')?.status).toBe('covered');
    const crossChain = providersForPair('eth', NATIVE('ETH', 18), 'matic', NATIVE('POL', 18));
    const veloraCross = crossChain.find((entry) => entry.provider === 'velora');
    expect(veloraCross?.status).toBe('not-covered');
    if (veloraCross?.status === 'not-covered') {
      expect(veloraCross.reason).toContain('one network');
    }
    // Velora's 8 chains are all LI.FI chains — it adds no new chain.
    expect(COMPARE_CHAINS).toContain('fantom');
    expect(crossChain.find((entry) => entry.provider === 'velora')?.status).toBe('not-covered');
  });

  it('Relay without a configured proxy is not covered, naming the absent key input', () => {
    vi.stubEnv('VITE_RELAY_PROXY_URL', '');
    const statuses = providersForPair('eth', NATIVE('ETH', 18), 'matic', NATIVE('POL', 18));
    const relay = statuses.find((entry) => entry.provider === 'relay');
    expect(relay?.status).toBe('not-covered');
    if (relay?.status === 'not-covered') {
      expect(relay.reason).toContain('VITE_RELAY_PROXY_URL');
      expect(relay.reason).toContain('secret Relay API key');
      expect(relay.reason).toContain('never in the app');
    }
    // A placeholder proxy URL reads as unset too, never as covered.
    vi.stubEnv('VITE_RELAY_PROXY_URL', 'https://relay.example');
    expect(
      providersForPair('eth', NATIVE('ETH', 18), 'matic', NATIVE('POL', 18))
        .find((entry) => entry.provider === 'relay')?.status,
    ).toBe('not-covered');
  });

  it('STON.fi with unverified paths off is not covered, naming the gate', () => {
    vi.stubEnv('VITE_ENABLE_UNVERIFIED_PATHS', '');
    const statuses = providersForPair('ton', TON_USDT, 'base', BASE_USDC);
    const stonfi = statuses.find((entry) => entry.provider === 'stonfi');
    expect(stonfi?.status).toBe('not-covered');
    if (stonfi?.status === 'not-covered') {
      expect(stonfi.reason).toContain('switched off');
      expect(stonfi.reason).toContain('VITE_ENABLE_UNVERIFIED_PATHS');
    }
  });

  it('does not cover a chain Velora does not serve, even same-chain', () => {
    const statuses = providersForPair('gnosis', NATIVE('xDAI', 18), 'gnosis', NATIVE('xDAI', 18));
    expect(statuses.find((entry) => entry.provider === 'velora')?.status).toBe('not-covered');
  });
});

describe('selectBestRoute', () => {
  it('picks the highest expected output', () => {
    expect(
      selectBestRoute([
        { provider: 'lifi', toAmountBaseUnits: '100', toAmountUsd: '1.00' },
        { provider: 'relay', toAmountBaseUnits: '99', toAmountUsd: '0.99' },
      ]),
    ).toBe('lifi');
    expect(
      selectBestRoute([
        { provider: 'lifi', toAmountBaseUnits: '100', toAmountUsd: '1.00' },
        { provider: 'relay', toAmountBaseUnits: '101', toAmountUsd: '1.01' },
      ]),
    ).toBe('relay');
  });

  it('breaks ties toward Relay, then STON.fi, then Velora, then LI.FI', () => {
    expect(
      selectBestRoute([
        { provider: 'lifi', toAmountBaseUnits: '100', toAmountUsd: '1.00' },
        { provider: 'relay', toAmountBaseUnits: '100', toAmountUsd: '1.00' },
      ]),
    ).toBe('relay');
    expect(
      selectBestRoute([
        { provider: 'lifi', toAmountBaseUnits: '100', toAmountUsd: '1.00' },
        { provider: 'stonfi', toAmountBaseUnits: '100', toAmountUsd: '1.00' },
      ]),
    ).toBe('stonfi');
    expect(
      selectBestRoute([
        { provider: 'lifi', toAmountBaseUnits: '100', toAmountUsd: '1.00' },
        { provider: 'velora', toAmountBaseUnits: '100', toAmountUsd: '1.00' },
      ]),
    ).toBe('velora');
    expect(
      selectBestRoute([
        { provider: 'velora', toAmountBaseUnits: '100', toAmountUsd: '1.00' },
        { provider: 'stonfi', toAmountBaseUnits: '100', toAmountUsd: '1.00' },
      ]),
    ).toBe('stonfi');
  });

  it('returns null when no provider returned a live quote', () => {
    expect(selectBestRoute([])).toBeNull();
  });

  it('names the providers with their fee notes', () => {
    expect(PROVIDER_INFO.relay.feeNote).toContain('0.00% bridge');
    expect(PROVIDER_INFO.stonfi.feeNote).toContain('0.3%');
    expect(PROVIDER_INFO.lifi.feeNote).toContain('0.25%');
    expect(PROVIDER_INFO.velora.feeNote).toContain('quoted output');
  });
});
