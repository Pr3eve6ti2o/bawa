/**
 * Cosmos-family balance adapter tests (iteration 28, 2026-12-16).
 * Fixtures mirror the live Polkachu LCD shapes probed the same
 * day for all nine chains. No network: a stub transport answers
 * by URL. Pins: native denom selection among other denoms,
 * empty list is a genuine zero, unreadable body is an error,
 * prefix validation per chain, history/fee/tx-inputs honestly
 * unavailable, and the nine-chain spec table (denom, decimals,
 * network id) so a silent edit cannot drift from chains.ts.
 */
import { describe, expect, it } from 'vitest';
import {
  COSMOS_BALANCE_CHAINS,
  createCosmosAdapter,
  isCosmosAddress,
  parseCosmosBalance,
} from './cosmos';
import type { FetchTransport } from './types';

const ADDRESSES: Record<string, string> = {
  cosmos: 'cosmos1qqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqnrql8a',
  osmosis: 'osmo1qqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqmcn030',
  injective: 'inj1qqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqe2hm49',
  celestia: 'celestia1qqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqzf30as',
  dydx: 'dydx1qqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqq66wm82',
  seicosmos: 'sei1qqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqq703fpu',
  axelar: 'axelar1qqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqhdkhvu',
  noble: 'noble1qqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqmq4hln',
  juno: 'juno1qqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqq93ryqp',
};

describe('cosmos balance spec table', () => {
  it('covers the nine chains with pinned denom and decimals', () => {
    expect(COSMOS_BALANCE_CHAINS.map((spec) => spec.chain)).toEqual([
      'cosmos', 'osmosis', 'injective', 'celestia', 'dydx',
      'seicosmos', 'axelar', 'noble', 'juno',
    ]);
    const byChain = new Map(COSMOS_BALANCE_CHAINS.map((s) => [s.chain, s]));
    expect(byChain.get('cosmos')).toMatchObject({ denom: 'uatom', decimals: 6, networkId: 'cosmos:cosmoshub-4' });
    expect(byChain.get('injective')).toMatchObject({ denom: 'inj', decimals: 18 });
    expect(byChain.get('dydx')).toMatchObject({ denom: 'adydx', decimals: 18 });
    expect(byChain.get('noble')).toMatchObject({ denom: 'uusdc', decimals: 6 });
    expect(byChain.get('seicosmos')).toMatchObject({ denom: 'usei', decimals: 6, networkId: 'cosmos:pacific-1' });
  });

  it('address prefix validation is per chain', () => {
    for (const spec of COSMOS_BALANCE_CHAINS) {
      expect(isCosmosAddress(spec, ADDRESSES[spec.chain] as string)).toBe(true);
      expect(isCosmosAddress(spec, '0x000000000000000000000000000000000000dEaD')).toBe(false);
    }
    const cosmos = COSMOS_BALANCE_CHAINS[0] as (typeof COSMOS_BALANCE_CHAINS)[number];
    expect(isCosmosAddress(cosmos, ADDRESSES['osmosis'] as string)).toBe(false);
  });
});

describe('cosmos balance parsing', () => {
  it('selects the native denom, empty list is zero, unreadable is null', () => {
    expect(parseCosmosBalance({
      balances: [
        { denom: 'ibc/ABC', amount: '5' },
        { denom: 'uatom', amount: '42000000' },
      ],
    }, 'uatom')).toBe('42000000');
    expect(parseCosmosBalance({ balances: [] }, 'uatom')).toBe('0');
    expect(parseCosmosBalance({ balances: [{ denom: 'uusd', amount: '5' }] }, 'uatom')).toBe('0');
    expect(parseCosmosBalance({ balances: [{ denom: 'uatom', amount: '1.5' }] }, 'uatom')).toBeNull();
    expect(parseCosmosBalance({}, 'uatom')).toBeNull();
    expect(parseCosmosBalance(null, 'uatom')).toBeNull();
  });
});

describe('cosmos adapter (stub transport)', () => {
  it('balance ok, history and fee honestly unavailable', async () => {
    const spec = COSMOS_BALANCE_CHAINS[0] as (typeof COSMOS_BALANCE_CHAINS)[number];
    const transport = {
      request: async (url: string) => {
        expect(url).toContain('/cosmos/bank/v1beta1/balances/cosmos1');
        return { balances: [{ denom: 'uatom', amount: '7000000' }] };
      },
    } as FetchTransport;
    const adapter = createCosmosAdapter(spec, { transport });
    const balance = await adapter.getBalance(ADDRESSES['cosmos'] as string);
    expect(balance.status).toBe('ok');
    if (balance.status === 'ok') {
      expect(balance.data.valueBaseUnits).toBe('7000000');
      expect(balance.data.decimals).toBe(6);
      expect(balance.data.chain).toBe('cosmos');
    }
    expect((await adapter.getHistory(ADDRESSES['cosmos'] as string)).status).toBe('unavailable');
    expect((await adapter.estimateFee()).status).toBe('unavailable');
    expect((await adapter.getTxInputs(ADDRESSES['cosmos'] as string)).status).toBe('unavailable');
  });

  it('fallback LCD answers when the primary fails', async () => {
    const spec = COSMOS_BALANCE_CHAINS[0] as (typeof COSMOS_BALANCE_CHAINS)[number];
    expect(spec.fallbackBase).toBe('https://cosmos-rest.publicnode.com');
    const transport = {
      request: async (url: string) => {
        if (url.includes('polkachu')) throw new Error('HTTP 503');
        expect(url).toContain('cosmos-rest.publicnode.com');
        return { balances: [{ denom: 'uatom', amount: '3000000' }] };
      },
    } as FetchTransport;
    const balance = await createCosmosAdapter(spec, { transport })
      .getBalance(ADDRESSES['cosmos'] as string);
    expect(balance.status).toBe('ok');
    if (balance.status === 'ok') {
      expect(balance.data.valueBaseUnits).toBe('3000000');
      expect(balance.data.source).toBe('cosmos-lcd-fallback');
    }
  });

  it('invalid address and unreadable body are errors, never zero', async () => {
    const spec = COSMOS_BALANCE_CHAINS[0] as (typeof COSMOS_BALANCE_CHAINS)[number];
    const transport = {
      request: async () => ({ nope: true }),
    } as FetchTransport;
    const adapter = createCosmosAdapter(spec, { transport });
    expect((await adapter.getBalance('nope')).status).toBe('error');
    expect((await adapter.getBalance(ADDRESSES['cosmos'] as string)).status).toBe('error');
  });
});
