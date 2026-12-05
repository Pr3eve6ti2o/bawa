// @vitest-environment jsdom
// asset-rows.test.tsx — unit tests for the §5.8 (U2a) grouping:
// canonicalTokenSymbol, formatSummedAmount and groupAssetModels.
// These are pure helpers; the screens assert the rendered result in
// dashboard.test.tsx, asset-list.test.tsx and asset-detail.test.tsx.
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { groupAssetModels, watchOnlyOnlyFundedChains } from './asset-rows';
import { availableFor } from '../wallet/chains';
import { tokenKey } from '../wallet/tokens';
import { canonicalTokenSymbol, formatSummedAmount } from './token-groups';
import type { ChainId } from '../engine/boundary';
import type { BalanceState } from '../state/wallet-context';
import type { TokenRecord } from '../wallet/tokens';

vi.mock('../state/wallet-context', () => ({
  useWallet: vi.fn(),
}));

vi.mock('../wallet/chains', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/chains')>();
  return {
    ...actual,
    availableFor: vi.fn(),
    chainConfig: vi.fn((chain: ChainId) => actual.chainConfig(chain)),
  };
});

beforeEach(() => {
  vi.clearAllMocks();
});

// The row at an index, or a thrown error — the tests below assert
// the length first, so an empty list is a test failure, not a
// silent undefined drifting through the assertions.
function first<T>(list: readonly T[]): T {
  const item = list[0];
  if (item === undefined) throw new Error('expected a row');
  return item;
}

type ReadyModel = Extract<
  Parameters<typeof groupAssetModels>[0][number],
  { kind: 'ready' }
>;

function readyToken(overrides: {
  chain: ChainId;
  symbol: string;
  title?: string;
  baseUnits: string;
  decimals?: number;
  minorUnits?: number;
  contract?: string;
  watchAddress?: string;
}): ReadyModel {
  const decimals = overrides.decimals ?? 6;
  return {
    kind: 'ready',
    key: `${overrides.chain}:${overrides.symbol.toLowerCase()}`,
    title: overrides.title ?? 'Tether USD',
    subtitle: '0x0000…0000',
    symbol: overrides.symbol,
    balanceStatus: 'available',
    amount: '1',
    listAmount: '1',
    valueText: '$1.00',
    valueMinorUnits: overrides.minorUnits ?? 100,
    detail: 'Ethereum',
    price: { kind: 'fresh', text: '$1.00' },
    link: `/assets/${overrides.chain}/${overrides.symbol.toLowerCase()}`,
    isToken: true,
    chain: overrides.chain,
    logoChain: null,
    logoSymbol: overrides.symbol,
    ticker: overrides.symbol,
    chainChip: 'Ethereum',
    contractCopyValue: overrides.contract ?? '0x0000000000000000000000000000000000000000',
    amountBaseUnits: overrides.baseUnits,
    amountDecimals: decimals,
    ...(overrides.watchAddress !== undefined
      ? { watchOnly: true as const, watchAddress: overrides.watchAddress }
      : {}),
  };
}

describe('canonicalTokenSymbol', () => {
  it('folds the USDT family to USDT', () => {
    expect(canonicalTokenSymbol('USDT')).toBe('USDT');
    expect(canonicalTokenSymbol('USDT0')).toBe('USDT');
    expect(canonicalTokenSymbol('USD₮0')).toBe('USDT');
    expect(canonicalTokenSymbol('USDt')).toBe('USDT');
    expect(canonicalTokenSymbol('USD₮')).toBe('USDT');
  });

  it('drops the bridged .e suffix and uppercases', () => {
    expect(canonicalTokenSymbol('USDC.e')).toBe('USDC');
    expect(canonicalTokenSymbol('usdc')).toBe('USDC');
  });

  it('keeps genuinely different assets apart', () => {
    expect(canonicalTokenSymbol('WETH')).toBe('WETH');
    expect(canonicalTokenSymbol('ETH')).toBe('ETH');
    expect(canonicalTokenSymbol('DAI')).toBe('DAI');
  });
});

describe('formatSummedAmount', () => {
  it('sums exactly across different decimals', () => {
    // 1.5 USDT at 6 decimals + 2.25 USDT at 18 decimals (BSC) = 3.75.
    expect(
      formatSummedAmount(
        [
          { baseUnits: '1500000', decimals: 6 },
          { baseUnits: '2250000000000000000', decimals: 18 },
        ],
        'USDT',
      ),
    ).toBe('3.75 USDT');
  });

  it('sums same-decimal parts', () => {
    expect(
      formatSummedAmount(
        [
          { baseUnits: '1000000', decimals: 6 },
          { baseUnits: '2000000', decimals: 6 },
          { baseUnits: '500000', decimals: 6 },
        ],
        'USDT',
      ),
    ).toBe('3.5 USDT');
  });
});

describe('groupAssetModels', () => {
  it('folds three USDT rows into one group with the summed amount', () => {
    const grouped = groupAssetModels([
      readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '1000000', minorUnits: 100 }),
      readyToken({ chain: 'trx', symbol: 'USDT', baseUnits: '2000000', minorUnits: 200 }),
      readyToken({ chain: 'ton', symbol: 'USD₮', baseUnits: '500000', minorUnits: 50 }),
    ]);
    expect(grouped).toHaveLength(1);
    const group = first(grouped);
    expect(group.kind).toBe('ready');
    expect(group.key).toBe('group:USDT');
    expect(group.link).toBe('/assets/token/usdt');
    expect(group.title).toBe('Tether USD');
    if (group.kind === 'ready') {
      expect(group.chainChip).toBe('3 chains');
      expect(group.amount).toBe('3.5 USDT');
      expect(group.valueMinorUnits).toBe(350);
      expect(group.group?.members).toHaveLength(3);
      expect(group.group?.failedCount).toBe(0);
    } else {
      throw new Error('expected a ready group');
    }
  });

  it('leaves singletons ungrouped with their plain link', () => {
    const grouped = groupAssetModels([
      readyToken({ chain: 'eth', symbol: 'USDC', title: 'USD Coin', baseUnits: '1000000' }),
    ]);
    expect(grouped).toHaveLength(1);
    const single = first(grouped);
    expect(single.group).toBeUndefined();
    expect(single.link).toBe('/assets/eth/usdc');
  });

  it('does not fold WETH into ETH', () => {
    const grouped = groupAssetModels([
      readyToken({ chain: 'eth', symbol: 'WETH', title: 'Wrapped Ether', baseUnits: '1000000000000000000', decimals: 18 }),
      {
        kind: 'ready',
        key: 'eth',
        title: 'Ethereum',
        subtitle: 'Ethereum',
        symbol: 'ETH',
        balanceStatus: 'available',
        amount: '1 ETH',
        listAmount: '1 ETH',
        valueText: '$1,774.93',
        valueMinorUnits: 177493,
        detail: 'Ethereum',
        price: { kind: 'fresh', text: '$1,774.93' },
        link: '/assets/eth',
        isToken: false,
        chain: 'eth',
        logoChain: 'eth',
        logoSymbol: 'ETH',
        ticker: 'ETH',
        amountBaseUnits: '1000000000000000000',
        amountDecimals: 18,
      },
    ]);
    expect(grouped).toHaveLength(2);
  });

  it('stays a loading row while any member is still loading', () => {
    const grouped = groupAssetModels([
      readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '1000000' }),
      {
        kind: 'loading',
        key: 'trx:usdt',
        title: 'Tether USD',
        subtitle: 'TR7NHq…jLj6t',
        link: '/assets/trx/usdt',
        isToken: true,
        chain: 'trx',
        logoChain: null,
        logoSymbol: 'USDT',
      },
    ]);
    expect(grouped).toHaveLength(1);
    const loadingGroup = first(grouped);
    expect(loadingGroup.kind).toBe('loading');
    expect(loadingGroup.link).toBe('/assets/token/usdt');
  });

  it('is a failed row with a named note when every member failed', () => {
    const grouped = groupAssetModels([
      {
        kind: 'unavailable',
        key: 'eth:usdt',
        title: 'Tether USD',
        subtitle: '0xdac1…31ec7',
        symbol: 'USDT',
        statusText: 'Could not load balance',
        price: { kind: 'state', text: 'Price unavailable' },
        link: '/assets/eth/usdt',
        isToken: true,
        chain: 'eth',
        logoChain: null,
        logoSymbol: 'USDT',
      },
      {
        kind: 'unavailable',
        key: 'trx:usdt',
        title: 'Tether USD',
        subtitle: 'TR7NHq…jLj6t',
        symbol: 'USDT',
        statusText: 'Could not load balance',
        price: { kind: 'state', text: 'Price unavailable' },
        link: '/assets/trx/usdt',
        isToken: true,
        chain: 'trx',
        logoChain: null,
        logoSymbol: 'USDT',
      },
    ]);
    expect(grouped).toHaveLength(1);
    const failedGroup = first(grouped);
    expect(failedGroup.kind).toBe('unavailable');
    expect(failedGroup.subtitle).toContain('2 balances unavailable');
  });

  it('marks a partial group: ready, but names the failed member', () => {
    const grouped = groupAssetModels([
      readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '1000000', minorUnits: 100 }),
      {
        kind: 'unavailable',
        key: 'trx:usdt',
        title: 'Tether USD',
        subtitle: 'TR7NHq…jLj6t',
        symbol: 'USDT',
        statusText: 'Could not load balance',
        price: { kind: 'state', text: 'Price unavailable' },
        link: '/assets/trx/usdt',
        isToken: true,
        chain: 'trx',
        logoChain: null,
        logoSymbol: 'USDT',
      },
    ]);
    expect(grouped).toHaveLength(1);
    const partialGroup = first(grouped);
    expect(partialGroup.kind).toBe('ready');
    expect(partialGroup.subtitle).toContain('1 balance unavailable');
    if (partialGroup.kind === 'ready') {
      expect(partialGroup.group?.failedCount).toBe(1);
    } else {
      throw new Error('expected a ready group');
    }
  });

  it('keeps the watch address on a watch-only group link', () => {
    // A group of watch rows links to the grouped detail with
    // ?wallet=watch:<address>, so it never leads to a screen showing
    // the vault's balances. The vault/watch separation itself lives
    // in AssetRows, which groups the main list and the watch list
    // separately — groupAssetModels only folds by symbol.
    const watchAddress = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';
    const grouped = groupAssetModels([
      readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '1000000', watchAddress }),
      readyToken({ chain: 'trx', symbol: 'USDT', baseUnits: '2000000', watchAddress }),
    ]);
    expect(grouped).toHaveLength(1);
    const watchGroup = first(grouped);
    expect(watchGroup.watchOnly).toBe(true);
    expect(watchGroup.link).toBe(
      `/assets/token/usdt?wallet=watch:${watchAddress.toLowerCase()}`,
    );
  });
});

describe('watchOnlyOnlyFundedChains', () => {
  // Deep Audit 2 (A-F1): the hero totals every balance chain, so a
  // funded non-enabled chain must join the rows — otherwise the hero
  // exceeds the itemised list by exactly that holding.
  const etcToken: TokenRecord = {
    chain: 'etc',
    contract: '0x0000000000000000000000000000000000000000',
    name: 'Ether',
    symbol: 'ETC',
    decimals: 18,
    coingeckoId: 'ethereum-classic',
    addedAtMs: 0,
  };

  function fundedChains(): ChainId[] {
    return ['eth', 'etc', 'btc'];
  }

  it('includes a funded non-enabled chain and skips zero, loading and failed ones', () => {
    vi.mocked(availableFor).mockReturnValue(fundedChains());
    const balances: Partial<Record<ChainId, BalanceState>> = {
      eth: { status: 'available', value: '1000000000000000000' },
      etc: { status: 'available', value: '5000000000000000000' },
      btc: { status: 'zero', value: '0' },
    };
    expect(watchOnlyOnlyFundedChains(true, balances, {}, [])).toEqual([
      'eth',
      'etc',
    ]);
  });

  it('includes a chain funded only by a token balance', () => {
    vi.mocked(availableFor).mockReturnValue(fundedChains());
    const balances: Partial<Record<ChainId, BalanceState>> = {
      eth: { status: 'zero', value: '0' },
      btc: { status: 'zero', value: '0' },
    };
    const tokenBalances: Record<string, BalanceState> = {
      [tokenKey('etc', etcToken.contract)]: {
        status: 'available',
        value: '1000000',
      },
    };
    expect(
      watchOnlyOnlyFundedChains(true, balances, tokenBalances, [etcToken]),
    ).toEqual(['etc']);
  });

  it('returns nothing outside the watch-only-only state', () => {
    vi.mocked(availableFor).mockReturnValue(fundedChains());
    const balances: Partial<Record<ChainId, BalanceState>> = {
      eth: { status: 'available', value: '1000000000000000000' },
    };
    expect(watchOnlyOnlyFundedChains(false, balances, {}, [])).toEqual([]);
  });
});
