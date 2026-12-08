// @vitest-environment jsdom
// asset-rows.test.tsx — unit tests for the §5.8 (U2a) grouping:
// canonicalTokenSymbol, formatSummedAmount and groupAssetModels.
// These are pure helpers; the screens assert the rendered result in
// dashboard.test.tsx, asset-list.test.tsx and asset-detail.test.tsx.
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { groupAssetModels, sortByAmountDesc, unpricedValueLabel, watchOnlyOnlyFundedChains, watchWalletChains } from './asset-rows';
import { availableFor } from '../wallet/chains';
import { tokenKey } from '../wallet/tokens';
import {
  canonicalTokenSymbol,
  compareSummedAmounts,
  formatSummedAmount,
} from './token-groups';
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
  /** Token-sort programme: a zero member carries no priced value. */
  balanceStatus?: 'zero' | 'available';
  valueText?: string | undefined;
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
    balanceStatus: overrides.balanceStatus ?? 'available',
    amount: '1',
    listAmount: '1',
    valueText: 'valueText' in overrides ? overrides.valueText : '$1.00',
    ...(overrides.minorUnits === undefined
      ? {}
      : { valueMinorUnits: overrides.minorUnits }),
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

describe('compareSummedAmounts', () => {
  it('compares exactly across different decimals', () => {
    // 1.5 USDT at 6 decimals is less than 2.25 USDT at 18 decimals.
    expect(
      compareSummedAmounts(
        [{ baseUnits: '1500000', decimals: 6 }],
        [{ baseUnits: '2250000000000000000', decimals: 18 }],
      ),
    ).toBe(-1);
    expect(
      compareSummedAmounts(
        [{ baseUnits: '2250000000000000000', decimals: 18 }],
        [{ baseUnits: '1500000', decimals: 6 }],
      ),
    ).toBe(1);
  });

  it('returns 0 for equal sums, including empty holdings', () => {
    expect(
      compareSummedAmounts(
        [
          { baseUnits: '1000000', decimals: 6 },
          { baseUnits: '2000000', decimals: 6 },
        ],
        [{ baseUnits: '3000000', decimals: 6 }],
      ),
    ).toBe(0);
    expect(compareSummedAmounts([], [])).toBe(0);
    expect(
      compareSummedAmounts([], [{ baseUnits: '0', decimals: 6 }]),
    ).toBe(0);
  });

  it('counts an unparseable part as zero, never as a failure', () => {
    expect(
      compareSummedAmounts(
        [{ baseUnits: 'not-a-number', decimals: 6 }],
        [{ baseUnits: '1', decimals: 6 }],
      ),
    ).toBe(-1);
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

  it('values an all-zero group at $0.00 even when no member has a price', () => {
    // Token-sort programme: a nil holding is $0.00, not a dash — 0 x
    // any price is $0.00, even with no price entry at all.
    const grouped = groupAssetModels([
      readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '0', balanceStatus: 'zero', valueText: undefined }),
      readyToken({ chain: 'trx', symbol: 'USDT', baseUnits: '0', balanceStatus: 'zero', valueText: undefined }),
    ]);
    expect(grouped).toHaveLength(1);
    const group = first(grouped);
    expect(group.kind).toBe('ready');
    if (group.kind === 'ready') {
      expect(group.balanceStatus).toBe('zero');
      expect(group.valueText).toBe('$0.00');
      expect(group.amount).toBe('0 USDT');
    } else {
      throw new Error('expected a ready group');
    }
  });

  it('keeps a funded group without a price valueless, never $0.00', () => {
    // Token-sort programme: real holdings with no price feed are
    // unknown, not worthless — the row reads "No price" at render,
    // and the model keeps valueText undefined so nothing upstream
    // can mistake the holding for $0.00.
    const grouped = groupAssetModels([
      readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '1000000', valueText: undefined }),
      readyToken({ chain: 'trx', symbol: 'USDT', baseUnits: '2000000', valueText: undefined }),
    ]);
    expect(grouped).toHaveLength(1);
    const group = first(grouped);
    expect(group.kind).toBe('ready');
    if (group.kind === 'ready') {
      expect(group.balanceStatus).toBe('available');
      expect(group.valueText).toBeUndefined();
      expect(group.valueMinorUnits).toBeUndefined();
    } else {
      throw new Error('expected a ready group');
    }
  });
});

describe('unpricedValueLabel', () => {
  it('reads Loading… while the first price fetch is still in flight', () => {
    // Token-sort programme: a priced token whose feed is merely slow
    // must not flash "No price" for seconds on every load. The
    // signal is the model's own price cell — 'missing' is exactly
    // the first-fetch-in-flight state.
    const loading = {
      ...readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '1000000', valueText: undefined }),
      price: { kind: 'missing' } as const,
    };
    expect(unpricedValueLabel(loading)).toBe('Loading…');
  });

  it('reads No price once the feed has settled without a price', () => {
    const settled = {
      ...readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '1000000', valueText: undefined }),
      price: { kind: 'state', text: 'Price unavailable' } as const,
    };
    expect(unpricedValueLabel(settled)).toBe('No price');
  });

  it('reads No price for a non-ready row, which has no value to load', () => {
    const loadingRow: Parameters<typeof unpricedValueLabel>[0] = {
      kind: 'loading',
      key: 'eth:usdt',
      title: 'Tether USD',
      subtitle: '0x0000…0000',
      link: '/assets/eth/usdt',
      isToken: true,
      chain: 'eth',
      logoChain: null,
      logoSymbol: 'USDT',
    };
    expect(unpricedValueLabel(loadingRow)).toBe('No price');
  });

  it('reads Loading… for a group while any member’s price is still missing', () => {
    // The primary (Ethereum) has settled without a price, but the
    // TRON member's feed is still in flight — the member check, not
    // just the group's own price cell, must catch it.
    const group = first(
      groupAssetModels([
        {
          ...readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '1000000', valueText: undefined }),
          price: { kind: 'state', text: 'Price unavailable' } as const,
        },
        {
          ...readyToken({ chain: 'trx', symbol: 'USDT', baseUnits: '2000000', valueText: undefined }),
          price: { kind: 'missing' } as const,
        },
      ]),
    );
    expect(group.kind).toBe('ready');
    if (group.kind === 'ready') {
      expect(group.price.kind).toBe('state');
      expect(unpricedValueLabel(group)).toBe('Loading…');
    } else {
      throw new Error('expected a ready group');
    }
  });

  it('reads No price for a group once every member’s feed has settled', () => {
    const settledPrice = { kind: 'state', text: 'Price unavailable' } as const;
    const group = first(
      groupAssetModels([
        {
          ...readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '1000000', valueText: undefined }),
          price: settledPrice,
        },
        {
          ...readyToken({ chain: 'trx', symbol: 'USDT', baseUnits: '2000000', valueText: undefined }),
          price: settledPrice,
        },
      ]),
    );
    expect(group.kind).toBe('ready');
    if (group.kind === 'ready') {
      expect(unpricedValueLabel(group)).toBe('No price');
    } else {
      throw new Error('expected a ready group');
    }
  });
});

describe('sortByAmountDesc', () => {
  it('orders ready rows by numeric amount, highest first', () => {
    const sorted = sortByAmountDesc([
      readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '1000000', minorUnits: 100 }),
      readyToken({ chain: 'trx', symbol: 'USDT', baseUnits: '2500000', minorUnits: 250 }),
      readyToken({ chain: 'ton', symbol: 'USDT', baseUnits: '500000', minorUnits: 50 }),
    ]);
    // The three USDT rows group into one row before sorting in the
    // real list; sortByAmountDesc itself only orders the models it
    // is given, so this asserts the comparator through singletons.
    expect(sorted.map((model) => model.key)).toEqual([
      'trx:usdt',
      'eth:usdt',
      'ton:usdt',
    ]);
  });

  it('compares across decimals, not on the formatted string', () => {
    // 2.25 USDT at 18 decimals beats 1.5 USDT at 6 decimals, even
    // though its base-unit string is longer.
    const sorted = sortByAmountDesc([
      readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '1500000', decimals: 6 }),
      readyToken({ chain: 'bsc', symbol: 'USDT', baseUnits: '2250000000000000000', decimals: 18 }),
    ]);
    expect(sorted.map((model) => model.key)).toEqual(['bsc:usdt', 'eth:usdt']);
  });

  it('puts zero-amount rows last among the ready rows', () => {
    const sorted = sortByAmountDesc([
      readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '0', balanceStatus: 'zero', valueText: '$0.00' }),
      readyToken({ chain: 'trx', symbol: 'USDT', baseUnits: '1000000', minorUnits: 100 }),
    ]);
    expect(sorted.map((model) => model.key)).toEqual(['trx:usdt', 'eth:usdt']);
  });

  it('settles loading rows before failed rows, both after the ready rows', () => {
    const sorted = sortByAmountDesc([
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
      readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '1000000', minorUnits: 100 }),
      {
        kind: 'loading',
        key: 'ton:usdt',
        title: 'Tether USD',
        subtitle: 'EQCx…sDs',
        link: '/assets/ton/usdt',
        isToken: true,
        chain: 'ton',
        logoChain: null,
        logoSymbol: 'USDT',
      },
    ]);
    expect(sorted.map((model) => model.key)).toEqual([
      'eth:usdt',
      'ton:usdt',
      'trx:usdt',
    ]);
  });

  it('keeps equal amounts in their original order, never shuffling', () => {
    const sorted = sortByAmountDesc([
      readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '1000000', minorUnits: 100 }),
      readyToken({ chain: 'trx', symbol: 'USDT', baseUnits: '1000000', minorUnits: 100 }),
      readyToken({ chain: 'ton', symbol: 'USDT', baseUnits: '1000000', minorUnits: 100 }),
    ]);
    expect(sorted.map((model) => model.key)).toEqual([
      'eth:usdt',
      'trx:usdt',
      'ton:usdt',
    ]);
  });

  it('sums a group’s members for its amount', () => {
    // A USDT group holding 1 + 2 = 3 beats a lone 2.5 holding.
    const group = first(
      groupAssetModels([
        readyToken({ chain: 'eth', symbol: 'USDT', baseUnits: '1000000', minorUnits: 100 }),
        readyToken({ chain: 'trx', symbol: 'USDT', baseUnits: '2000000', minorUnits: 200 }),
      ]),
    );
    const single = readyToken({ chain: 'ton', symbol: 'USDC', title: 'USD Coin', baseUnits: '2500000', minorUnits: 250 });
    const sorted = sortByAmountDesc([single, group]);
    expect(sorted.map((model) => model.key)).toEqual(['group:USDT', 'ton:usdc']);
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

describe('watchWalletChains', () => {
  // Lane C (F-01): the chains one watched wallet occupies — the
  // partition the wallet filter uses, so viewing one watched wallet
  // keeps only its chains in the rows and the allocation.
  const vitalik = '0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045';
  const btc = 'bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu';
  const addresses = {
    eth: [{ address: vitalik }],
    base: [{ address: vitalik }],
    btc: [{ address: btc }],
  };

  it('fans an EVM address out to its whole family', () => {
    expect(watchWalletChains(addresses, vitalik)).toEqual(['eth', 'base']);
  });

  it('keeps a Bitcoin address to Bitcoin alone', () => {
    expect(watchWalletChains(addresses, btc)).toEqual(['btc']);
  });

  it('matches case-insensitively (stored addresses keep checksum case)', () => {
    expect(watchWalletChains(addresses, vitalik.toLowerCase())).toEqual([
      'eth',
      'base',
    ]);
  });

  it('returns nothing for an unknown address or no addresses', () => {
    expect(watchWalletChains(addresses, '0x0000000000000000000000000000000000000000')).toEqual([]);
    expect(watchWalletChains(undefined, vitalik)).toEqual([]);
  });
});
