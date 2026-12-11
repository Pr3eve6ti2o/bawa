// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { ADD_TOKEN_SEARCH_TIMEOUT_MS, AddTokenDialog } from './add-token';
import { useWallet } from '../state/wallet-context';
import {
  resolveTokenCoingeckoId,
  verifyEvmToken,
  verifyJettonToken,
  verifySplToken,
  verifyTronToken,
} from '../wallet/adapters/token-balances';
import {
  checkBannedToken,
  resolveTokenIcon,
  resolveTokenListVerification,
} from '../wallet/token-verification';
import type { TokenRecord } from '../wallet/tokens';
import {
  templateAllowsChain,
  templateExpectedChains,
} from '../wallet/template-test';
import { SUPPORTED_CHAINS } from '../wallet/chains';
import type { ChainId } from '../engine/boundary';

vi.mock('../state/wallet-context', async (importOriginal) => {
  // Phase 4 (3B F24/F26/F27): the screens import humanReasonMessage
  // from this module — keep the real mapper, mock only useWallet.
  const actual =
    await importOriginal<typeof import('../state/wallet-context')>();
  return {
    ...actual,
    useWallet: vi.fn(),
  };
});

vi.mock('../wallet/adapters/token-balances', () => ({
  verifyEvmToken: vi.fn(),
  verifyTronToken: vi.fn(),
  verifySplToken: vi.fn(),
  verifyJettonToken: vi.fn(),
  resolveTokenCoingeckoId: vi.fn(),
}));

vi.mock('../wallet/token-verification', () => ({
  checkBannedToken: vi.fn(),
  resolveTokenListVerification: vi.fn(),
  resolveTokenIcon: vi.fn(),
}));

// Lane 4: the preview's live price is fetched through token-prices.
// Mocked here so no test touches the network: the default is "no
// price" ({}), and the fiat helper mirrors the real rule — a zero
// balance is $0.00, a priced non-zero balance gets its honest fiat
// value, anything unpriced is unavailable.
vi.mock('../wallet/token-prices', () => ({
  fetchTokenPrices: vi.fn(),
  tokenPriceRequests: vi.fn(),
  fiatValueForTokenBalance: vi.fn(),
}));

import {
  fetchTokenPrices,
  fiatValueForTokenBalance,
  tokenPriceRequests,
} from '../wallet/token-prices';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

const ETH_ADDRESS = '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7';
const TRON_ADDRESS = 'TN3W4H6rK2ce4vX9YnFQHwKENnHjoxb3m9';
const SOL_ADDRESS = 'DFeDnNjEonL96pQywDtanNuVGxSnjjq1aHjGGLjtxset';
const TON_ADDRESS = 'UQBfcPvE9ZZ0VXxBN_8zs7oJpf9q6ta8p7GZaaB97uWzvH5M';
const USDC_CONTRACT = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';
const TRON_USDT = 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t';
const SOL_USDC_MINT = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
const TON_USDT_MASTER = 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs';

const USDC_RECORD: TokenRecord = {
  chain: 'eth',
  contract: USDC_CONTRACT,
  name: 'USD Coin',
  symbol: 'USDC',
  decimals: 6,
  coingeckoId: 'usd-coin',
  addedAtMs: 0,
};

const mockSetChainEnabled = vi.fn();
const mockAddCustomToken = vi.fn();

// Phase 11, Lane F: the fixture enables 12 chains — all of them in the
// curated 22, so a curated template still offers the other 10 as
// addable, while the minimal template offers none (its only chain is
// already enabled).
const FIXTURE_ENABLED_CHAINS: readonly ChainId[] = [
  'btc', 'eth', 'trx', 'ton', 'bsc', 'matic', 'arb', 'op', 'base', 'avax', 'ltc', 'doge',
];

function setWallet(overrides: Record<string, unknown> = {}): void {
  vi.mocked(useWallet).mockReturnValue({
    enabledChains: [...FIXTURE_ENABLED_CHAINS],
    setChainEnabled: mockSetChainEnabled,
    customTokens: [],
    addCustomToken: mockAddCustomToken,
    vaultAddresses: {
      eth: [ETH_ADDRESS],
      trx: [TRON_ADDRESS],
      btc: [], ton: [], sol: [], bsc: [], matic: [], arb: [], op: [], base: [], avax: [], ltc: [], doge: [],
    },
    addresses: {
      eth: [{ address: ETH_ADDRESS }],
      trx: [{ address: TRON_ADDRESS }],
      btc: [], ton: [], sol: [], bsc: [], matic: [], arb: [], op: [], base: [], avax: [], ltc: [], doge: [],
    },
    ...overrides,
  } as unknown as ReturnType<typeof useWallet>);
}

async function mountDialog() {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(<AddTokenDialog open onOpenChange={() => {}} />);
  });
  return {
    div,
    cleanup: async () => {
      try {
        await act(async () => {
          root.unmount();
        });
      } finally {
        div.remove();
        if (previousActEnvironment === undefined) {
          delete testGlobal.IS_REACT_ACT_ENVIRONMENT;
        } else {
          testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
        }
      }
    },
  };
}

function setInputValue(input: HTMLInputElement, value: string): void {
  const setter = Object.getOwnPropertyDescriptor(
    HTMLInputElement.prototype,
    'value',
  )!.set!;
  act(() => {
    setter.call(input, value);
    input.dispatchEvent(new Event('input', { bubbles: true }));
  });
}

// U1 (§5.3): stub DexScreener's contract search — the dialog's EVM
// chain detection. `chains` maps a lowercase contract to the chains
// it trades on, with the pair's name/symbol per chain. Any other
// fetch throws, so a test that needs CoinGecko uses
// stubCoinGeckoSearch instead.
function stubDexSearch(
  chains: Record<
    string,
    { chainId: string; name: string; symbol: string; liquidity?: number }[]
  >,
): void {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string) => {
      const match = url.match(/\/latest\/dex\/search\?q=([^&]+)/);
      if (match === null) throw new Error(`unexpected url ${url}`);
      const address = decodeURIComponent(match[1]!).toLowerCase();
      const found = chains[address] ?? [];
      return {
        ok: true,
        status: 200,
        json: async () => ({
          pairs: found.map((entry) => ({
            chainId: entry.chainId,
            baseToken: {
              address,
              name: entry.name,
              symbol: entry.symbol,
            },
            quoteToken: {
              address: '0xbb4CdB9CBd36B01bD1cBaEBF2De08d9173',
              name: 'Wrapped BNB',
              symbol: 'WBNB',
            },
            liquidity: { usd: entry.liquidity ?? 1000000 },
          })),
        }),
        headers: { get: () => null },
      };
    }),
  );
}

function clickButton(root: ParentNode, text: string): void {
  const button = [...root.querySelectorAll('button')].find(
    (candidate) => candidate.textContent?.trim() === text,
  );
  expect(button).not.toBeUndefined();
  act(() => {
    button!.dispatchEvent(new MouseEvent('click', { bubbles: true }));
  });
}

async function submitForm(root: ParentNode): Promise<void> {
  const form = root.querySelector('form');
  expect(form).not.toBeNull();
  await act(async () => {
    form!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
  });
}

async function submitAndConfirm(root: ParentNode): Promise<void> {
  // Lane 4: Add is two steps now — the first submit checks the token
  // and shows the pre-add preview, the second confirms it. The wait
  // settles the preview's async price fetch between the presses.
  await submitForm(root);
  await act(async () => {
    await new Promise((resolve) => setTimeout(resolve, 100));
  });
  await submitForm(root);
}

function previewRegion(): HTMLElement | null {
  return document.querySelector('[aria-label="Token preview"]');
}

beforeEach(() => {
  vi.clearAllMocks();
  // P1 (Lane S1): the chain starts at the last-used chain now, so a
  // pick in one test must not leak into the next.
  localStorage.clear();
  mockAddCustomToken.mockReturnValue({ ok: true });
  vi.mocked(resolveTokenCoingeckoId).mockResolvedValue({ id: 'usd-coin', image: null });
  vi.mocked(checkBannedToken).mockResolvedValue('not-banned');
  vi.mocked(resolveTokenListVerification).mockResolvedValue({ verified: false, source: null, logoUri: null });
  vi.mocked(resolveTokenIcon).mockResolvedValue({ iconUrl: null, iconSource: null });
  vi.mocked(verifyEvmToken).mockResolvedValue({
    ok: true,
    metadata: { name: 'USD Coin', symbol: 'USDC', decimals: 6 },
    balanceBaseUnits: '2500000',
  });
  vi.mocked(verifyTronToken).mockResolvedValue({
    ok: true,
    metadata: { name: 'Tether USD', symbol: 'USDT', decimals: 6 },
    balanceBaseUnits: '5000000',
  });
  vi.mocked(verifySplToken).mockResolvedValue({
    ok: true,
    metadata: { name: 'USD Coin', symbol: 'USDC', decimals: 6 },
    balanceBaseUnits: '2500000',
  });
  vi.mocked(verifyJettonToken).mockResolvedValue({
    ok: true,
    metadata: { name: 'Tether USD', symbol: 'USD₮', decimals: 6 },
    balanceBaseUnits: '1000000',
  });
  // Lane 4: the preview price feed — no price by default (the
  // "Price unavailable" preview), one CoinGecko request per token,
  // and the fiat rule the asset row uses.
  vi.mocked(tokenPriceRequests).mockImplementation((tokens) =>
    tokens.map((token) => ({
      kind: 'coingecko' as const,
      key: `${token.chain}:${token.contract.toLowerCase()}`,
      coingeckoId: token.coingeckoId ?? '',
    })),
  );
  vi.mocked(fetchTokenPrices).mockResolvedValue({});
  vi.mocked(fiatValueForTokenBalance).mockImplementation(
    (balance, decimals, entry) => {
      if (
        balance.status === 'zero' ||
        balance.value === undefined ||
        balance.value === '0'
      ) {
        return { kind: 'zero' };
      }
      if (entry?.status !== 'fresh') return { kind: 'unavailable' };
      const amount = Number(balance.value) / 10 ** decimals;
      const fiat = amount * Number(entry.quote.usdPrice);
      return {
        kind: 'fiat',
        minorUnits: Math.round(fiat * 100),
        text: `$${fiat.toFixed(2)}`,
      };
    },
  );
  setWallet();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('AddTokenDialog — add chain mode', () => {
  it.skipIf(!templateAllowsChain('sol'))('lists disabled registry chains only and adds one', async () => {
    const mounted = await mountDialog();
    try {
      clickButton(document, 'Add chain');
      // Lane X (Lane D #151): the add-chain list shows disabled
      // chains only — enabled ones (Ethereum, Dogecoin in this
      // fixture) are already in the wallet and are not listed.
      expect(document.body.textContent).toContain('Solana');
      const chainList = document.querySelector('ul[class*="max-h-[50vh]"]');
      const addRows = [...(chainList?.querySelectorAll('li') ?? [])].filter((li) =>
        [...li.querySelectorAll('button')].some(
          (button) => button.textContent?.trim() === 'Add',
        ),
      );
      // Phase 11, Lane F: 95 registry chains minus the 12 enabled in
      // this fixture — under a narrowed template, the template's share
      // of the registry minus the enabled chains it also offers
      // (10 under a curated template).
      const expectedRows =
        templateExpectedChains(SUPPORTED_CHAINS).length -
        FIXTURE_ENABLED_CHAINS.filter((chain) => templateAllowsChain(chain)).length;
      expect(addRows).toHaveLength(expectedRows);
      expect(
        addRows.some(
          (li) =>
            li.textContent?.includes('Ethereum') &&
            !li.textContent?.includes('Ethereum Classic'),
        ),
      ).toBe(false);
      expect(addRows.some((li) => li.textContent?.includes('Dogecoin'))).toBe(false);
      // Solana is disabled in the mock wallet.
      // P1 (Lane S1): the list is family-grouped now, so a 'Solana'
      // group heading precedes the row — match the row (the li with
      // the Add button), not the heading.
      const solanaRow = [...document.querySelectorAll('li')].find(
        (li) =>
          li.textContent?.includes('Solana') &&
          [...li.querySelectorAll('button')].some(
            (button) => button.textContent?.trim() === 'Add',
          ),
      );
      expect(solanaRow).not.toBeUndefined();
      const addButton = [...(solanaRow?.querySelectorAll('button') ?? [])].find(
        (button) => button.textContent?.trim() === 'Add',
      );
      expect(addButton).not.toBeUndefined();
      act(() => {
        addButton!.dispatchEvent(new MouseEvent('click', { bubbles: true }));
      });
      expect(mockSetChainEnabled).toHaveBeenCalledWith('sol', true);
      expect(document.body.textContent).toContain('Solana added');
    } finally {
      await mounted.cleanup();
    }
  });

  it('hides enabled chains from the add-chain list', async () => {
    const mounted = await mountDialog();
    try {
      clickButton(document, 'Add chain');
      // Lane X (Lane D #151): an enabled chain is already in the
      // wallet, so it is not listed at all — no "Enabled" row, no
      // Add button for it. (Ethereum Classic is disabled in this
      // fixture, so it still lists — exclude it from the check.)
      const chainList = document.querySelector('ul[class*="max-h-[50vh]"]');
      const addRows = [...(chainList?.querySelectorAll('li') ?? [])].filter((li) =>
        [...li.querySelectorAll('button')].some(
          (button) => button.textContent?.trim() === 'Add',
        ),
      );
      expect(
        addRows.some(
          (li) =>
            li.textContent?.includes('Ethereum') &&
            !li.textContent?.includes('Ethereum Classic'),
        ),
      ).toBe(false);
      expect(addRows.some((li) => li.textContent?.includes('Dogecoin'))).toBe(false);
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('AddTokenDialog — add token mode', () => {
  it('has no chain picker — the chain is detected from the contract', async () => {
    // U1 (§5.3): Add Token never asks for the chain any more. The
    // picker is gone; pasting an EVM contract detects Ethereum
    // through DexScreener, with no chain step at all.
    const SHIB_CONTRACT = '0x95aD61b0a150d79219dCF64E1E6Cc01f0B64C4cE';
    stubDexSearch({
      [SHIB_CONTRACT.toLowerCase()]: [
        { chainId: 'ethereum', name: 'Shiba Inu', symbol: 'SHIB' },
      ],
    });
    vi.mocked(verifyEvmToken).mockResolvedValue({
      ok: true,
      metadata: { name: 'Shiba Inu', symbol: 'SHIB', decimals: 18 },
      balanceBaseUnits: '0',
    });
    const mounted = await mountDialog();
    try {
      expect(document.querySelector('#add-token-chain')).toBeNull();
      const label = document.querySelector('label[for="add-token-contract"]');
      expect(label?.textContent).toContain('Token name, ticker, or contract address');
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, SHIB_CONTRACT);
      await submitForm(document);
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      expect(previewRegion()).not.toBeNull();
      expect(previewRegion()?.textContent).toContain('Shiba Inu (SHIB)');
      expect(verifyEvmToken).toHaveBeenCalledTimes(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('probes enabled EVM chains when DexScreener has no pair for the contract', async () => {
    // Batch 8 E2E split: a real token with no DexScreener pair
    // (ANTS on BSC) could not be added at all — detection resolved
    // nowhere and the dialog refused it. The fallback probes the
    // enabled EVM chains on-chain and previews the one chain where
    // verification succeeds; no chain is guessed.
    const ANTS_CONTRACT = '0x74346aE29A2823DA37695d35A6d47cC4F57C06b4';
    stubDexSearch({});
    setWallet({
      vaultAddresses: {
        eth: [ETH_ADDRESS], bsc: [ETH_ADDRESS], matic: [ETH_ADDRESS],
        arb: [ETH_ADDRESS], op: [ETH_ADDRESS], base: [ETH_ADDRESS],
        avax: [ETH_ADDRESS], trx: [TRON_ADDRESS],
        btc: [], ton: [], sol: [], ltc: [], doge: [],
      },
    });
    vi.mocked(verifyEvmToken).mockImplementation(async ({ chain }) =>
      chain === 'bsc'
        ? {
            ok: true,
            metadata: { name: '蚂蚁', symbol: 'ANTS', decimals: 18 },
            balanceBaseUnits: '0',
          }
        : { ok: false, error: 'not a token contract here' },
    );
    const mounted = await mountDialog();
    try {
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, ANTS_CONTRACT);
      await submitForm(document);
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      expect(previewRegion()).not.toBeNull();
      expect(previewRegion()?.textContent).toContain('蚂蚁 (ANTS)');
      // Every enabled EVM chain was probed, plus the preview's own
      // verification on the resolved chain.
      const probedChains = vi
        .mocked(verifyEvmToken)
        .mock.calls.map(([arg]) => arg.chain);
      expect(new Set(probedChains)).toEqual(
        new Set(['eth', 'bsc', 'matic', 'arb', 'op', 'base', 'avax']),
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('says a pasted Bitcoin address is a native coin, not a token', async () => {
    // U1 (§5.3): native coins have no tokens to add — a Bitcoin
    // address gets that answer, not a token-contract format error.
    const mounted = await mountDialog();
    try {
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa');
      await submitForm(document);
      expect(document.querySelector('[role="alert"]')?.textContent).toContain(
        'native coins — they have no tokens to add',
      );
      expect(verifyEvmToken).not.toHaveBeenCalled();
      expect(mockAddCustomToken).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the chains when a contract trades on more than one, and adds the picked one', async () => {
    // U1 (§5.3): the same contract on Ethereum and BNB Smart Chain
    // is a pick, never a guess — both chains are listed, and the
    // picked one is the one previewed and added.
    const SHIB_CONTRACT = '0x95aD61b0a150d79219dCF64E1E6Cc01f0B64C4cE';
    stubDexSearch({
      [SHIB_CONTRACT.toLowerCase()]: [
        { chainId: 'ethereum', name: 'Shiba Inu', symbol: 'SHIB', liquidity: 2000000 },
        { chainId: 'bsc', name: 'Shiba Inu', symbol: 'SHIB', liquidity: 5000 },
      ],
    });
    vi.mocked(verifyEvmToken).mockResolvedValue({
      ok: true,
      metadata: { name: 'Shiba Inu', symbol: 'SHIB', decimals: 18 },
      balanceBaseUnits: '0',
    });
    const mounted = await mountDialog();
    try {
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, SHIB_CONTRACT);
      await submitForm(document);
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      expect(document.body.textContent).toContain('is on 2 chains — pick one');
      expect(document.body.textContent).toContain('Ethereum');
      expect(document.body.textContent).toContain('BNB Smart Chain');
      expect(previewRegion()).toBeNull();
      expect(mockAddCustomToken).not.toHaveBeenCalled();
      const useButton = [...document.querySelectorAll('button')].find((candidate) =>
        candidate.textContent?.includes('Use'),
      );
      expect(useButton).not.toBeUndefined();
      act(() => {
        useButton!.dispatchEvent(new MouseEvent('click', { bubbles: true }));
      });
      await submitAndConfirm(document);
      expect(mockAddCustomToken).toHaveBeenCalledTimes(1);
      const record = mockAddCustomToken.mock.calls[0]![0] as TokenRecord;
      // The first row is the highest-liquidity chain (Ethereum).
      expect(record.chain).toBe('eth');
    } finally {
      await mounted.cleanup();
    }
  });

  it('guides the user to Networks when the detected token is on a turned-off chain', async () => {
    // U1 (§5.3): Celo is not enabled in this fixture. The token is
    // real, its chain is off — the dialog says so and points at
    // Networks instead of adding it silently (its rows would stay
    // hidden) or calling it an error.
    const SHIB_CONTRACT = '0x95aD61b0a150d79219dCF64E1E6Cc01f0B64C4cE';
    stubDexSearch({
      [SHIB_CONTRACT.toLowerCase()]: [
        { chainId: 'celo', name: 'Shiba Inu', symbol: 'SHIB' },
      ],
    });
    const mounted = await mountDialog();
    try {
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, SHIB_CONTRACT);
      await submitForm(document);
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      const status = document.querySelector('[role="status"]');
      expect(status?.textContent).toContain('Shiba Inu (SHIB) is on Celo');
      expect(status?.textContent).toContain('turned off');
      expect(status?.textContent).toContain('Turn on Celo in Networks');
      expect(document.querySelector('[role="alert"]')).toBeNull();
      expect(previewRegion()).toBeNull();
      expect(verifyEvmToken).not.toHaveBeenCalled();
      expect(mockAddCustomToken).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it('rejects a short contract address with a specific inline error and adds nothing', async () => {
    const mounted = await mountDialog();
    try {
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      expect(input).not.toBeNull();
      setInputValue(input!, '0xA0b86991c6218b36c1d19D4a');
      await submitForm(document);
      const alert = document.querySelector('[role="alert"]');
      expect(alert?.textContent).toContain('Enter a 40-character contract address starting with 0x');
      expect(verifyEvmToken).not.toHaveBeenCalled();
      expect(mockAddCustomToken).not.toHaveBeenCalled();
      // The input stays intact and keeps focus.
      expect(input!.value).toBe('0xA0b86991c6218b36c1d19D4a');
      expect(document.activeElement).toBe(input);
    } finally {
      await mounted.cleanup();
    }
  });

  it('adds a verified ERC-20 token by contract with its real metadata', async () => {
    // Lane 4: USDC is a default, so it can no longer stand in for
    // "a token to add" — the preview refuses it as "Already added"
    // before any verification (see the duplicate test below). SHIB
    // is the non-default stand-in here.
    const SHIB_CONTRACT = '0x95aD61b0a150d79219dCF64E1E6Cc01f0B64C4cE';
    // U1 (§5.3): the chain is detected, not picked — DexScreener
    // resolves the contract to Ethereum.
    stubDexSearch({
      [SHIB_CONTRACT.toLowerCase()]: [
        { chainId: 'ethereum', name: 'Shiba Inu', symbol: 'SHIB' },
      ],
    });
    vi.mocked(resolveTokenCoingeckoId).mockResolvedValue({ id: 'shiba-inu', image: null });
    vi.mocked(verifyEvmToken).mockResolvedValue({
      ok: true,
      metadata: { name: 'Shiba Inu', symbol: 'SHIB', decimals: 18 },
      balanceBaseUnits: '0',
    });
    const mounted = await mountDialog();
    try {
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, SHIB_CONTRACT);
      // Lane 4: the first submit only previews — nothing is added yet.
      await submitForm(document);
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      expect(mockAddCustomToken).not.toHaveBeenCalled();
      expect(previewRegion()).not.toBeNull();
      expect(previewRegion()?.textContent).toContain('Shiba Inu (SHIB)');
      expect(verifyEvmToken).toHaveBeenCalledTimes(1);
      expect(resolveTokenCoingeckoId).toHaveBeenCalledWith({
        platform: 'ethereum',
        contract: SHIB_CONTRACT,
      });
      // The second submit confirms the previewed token.
      await submitForm(document);
      expect(mockAddCustomToken).toHaveBeenCalledTimes(1);
      const record = mockAddCustomToken.mock.calls[0]![0] as TokenRecord;
      expect(record).toMatchObject({
        chain: 'eth',
        contract: SHIB_CONTRACT,
        name: 'Shiba Inu',
        symbol: 'SHIB',
        decimals: 18,
        coingeckoId: 'shiba-inu',
      });
      expect(document.body.textContent).toContain('Token added');
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('ton'))('resolves a Jetton CoinGecko id via the-open-network', async () => {
    const NOT_MASTER = 'EQAvlWFDxGF2lXm67y4yzC17wYKD9A0guwPkMs1gOsM__NOT';
    vi.mocked(resolveTokenCoingeckoId).mockResolvedValue({ id: 'notcoin', image: null });
    vi.mocked(verifyJettonToken).mockResolvedValue({
      ok: true,
      metadata: { name: 'Notcoin', symbol: 'NOT', decimals: 9 },
      balanceBaseUnits: '0',
    });
    setWallet({
      vaultAddresses: {
        eth: [ETH_ADDRESS],
        trx: [TRON_ADDRESS],
        btc: [],
        ton: [TON_ADDRESS],
        sol: [],
        bsc: [],
        matic: [],
        arb: [],
        op: [],
        base: [],
        avax: [],
        ltc: [],
        doge: [],
      },
      addresses: {
        eth: [{ address: ETH_ADDRESS }],
        trx: [{ address: TRON_ADDRESS }],
        btc: [],
        ton: [{ address: TON_ADDRESS }],
        sol: [],
        bsc: [],
        matic: [],
        arb: [],
        op: [],
        base: [],
        avax: [],
        ltc: [],
        doge: [],
      },
    });
    const mounted = await mountDialog();
    try {
      // U1 (§5.3): no chain pick — the EQ… master shape detects TON.
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, NOT_MASTER);
      await submitAndConfirm(document);
      expect(verifyJettonToken).toHaveBeenCalledTimes(1);
      expect(resolveTokenCoingeckoId).toHaveBeenCalledWith({
        platform: 'the-open-network',
        contract: NOT_MASTER,
      });
      expect(mockAddCustomToken).toHaveBeenCalledTimes(1);
      const record = mockAddCustomToken.mock.calls[0]![0] as TokenRecord;
      expect(record).toMatchObject({
        chain: 'ton',
        contract: NOT_MASTER,
        name: 'Notcoin',
        symbol: 'NOT',
        decimals: 9,
        coingeckoId: 'notcoin',
      });
      expect(document.body.textContent).toContain('Token added');
    } finally {
      await mounted.cleanup();
    }
  });

  it('still adds the token when the CoinGecko lookup 404s, with no price id', async () => {
    // SHIB is not a default, so with no listing it is Unverified —
    // USDC would be verified by the default list even with no id.
    const SHIB_CONTRACT = '0x95aD61b0a150d79219dCF64E1E6Cc01f0B64C4cE';
    // U1 (§5.3): the chain is detected, not picked — DexScreener
    // resolves the contract to Ethereum.
    stubDexSearch({
      [SHIB_CONTRACT.toLowerCase()]: [
        { chainId: 'ethereum', name: 'Shiba Inu', symbol: 'SHIB' },
      ],
    });
    vi.mocked(resolveTokenCoingeckoId).mockResolvedValue(null);
    vi.mocked(verifyEvmToken).mockResolvedValue({
      ok: true,
      metadata: { name: 'Shiba Inu', symbol: 'SHIB', decimals: 18 },
      balanceBaseUnits: '0',
    });
    const mounted = await mountDialog();
    try {
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, SHIB_CONTRACT);
      await submitAndConfirm(document);
      expect(mockAddCustomToken).toHaveBeenCalledTimes(1);
      const record = mockAddCustomToken.mock.calls[0]![0] as TokenRecord;
      expect(record.coingeckoId).toBeNull();
      expect(document.body.textContent).toContain('Token added');
      // Lane 1: no listing, no tick — the result says Unverified.
      expect(document.body.textContent).toContain('Token added — Unverified');
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane A (token-verify): a token CoinGecko does not list is still
  // Verified when a trusted list holds it — here the 1inch list —
  // and the add result names the list.
  it('verifies a token via 1inch when CoinGecko has no listing for it', async () => {
    const AAMPL_CONTRACT = '0x1e6bb68acec8fefbd87d192be09bb274170a0548';
    // U1 (§5.3): the chain is detected, not picked — DexScreener
    // resolves the contract to Ethereum.
    stubDexSearch({
      [AAMPL_CONTRACT.toLowerCase()]: [
        {
          chainId: 'ethereum',
          name: 'Aave interest bearing AMPL',
          symbol: 'aAMPL',
        },
      ],
    });
    vi.mocked(resolveTokenCoingeckoId).mockResolvedValue(null);
    vi.mocked(resolveTokenListVerification).mockResolvedValue({
      verified: true,
      source: 'one-inch',
      logoUri: null,
    });
    vi.mocked(verifyEvmToken).mockResolvedValue({
      ok: true,
      metadata: { name: 'Aave interest bearing AMPL', symbol: 'aAMPL', decimals: 9 },
      balanceBaseUnits: '0',
    });
    const mounted = await mountDialog();
    try {
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, AAMPL_CONTRACT);
      await submitAndConfirm(document);
      expect(resolveTokenListVerification).toHaveBeenCalledTimes(1);
      const listCall = vi.mocked(resolveTokenListVerification).mock.calls[0]?.[0];
      expect(listCall?.chain).toBe('eth');
      // The contract is checksummed by validation; compare case-insensitively.
      expect(listCall?.contract.toLowerCase()).toBe(AAMPL_CONTRACT);
      expect(mockAddCustomToken).toHaveBeenCalledTimes(1);
      const record = mockAddCustomToken.mock.calls[0]![0] as TokenRecord;
      expect(record.coingeckoId).toBeNull();
      expect(record.verifiedSource).toBe('one-inch');
      expect(document.body.textContent).toContain('Token added — Verified by 1inch');
    } finally {
      await mounted.cleanup();
    }
  });

  // Deep Audit 2 (D-F18): the preview used to race the list
  // verification against a 10 s timeout, so a slow-but-answering list
  // previewed Unverified on the first run. The race is gone: the
  // preview waits for the list verdict, however slow, and the token
  // keeps the list's Verified mark. Fake timers make the 11 s wait
  // instant; the submits are driven one at a time so the timer can
  // advance while the first submit is pending.
  it('waits for a slow list verification instead of timing out to Unverified', async () => {
    vi.useFakeTimers();
    try {
      const AAMPL_CONTRACT = '0x1e6bb68acec8fefbd87d192be09bb274170a0548';
      // U1 (§5.3): the chain is detected, not picked — DexScreener
      // resolves the contract to Ethereum.
      stubDexSearch({
        [AAMPL_CONTRACT.toLowerCase()]: [
          {
            chainId: 'ethereum',
            name: 'Aave interest bearing AMPL',
            symbol: 'aAMPL',
          },
        ],
      });
      vi.mocked(resolveTokenCoingeckoId).mockResolvedValue(null);
      vi.mocked(resolveTokenListVerification).mockImplementation(
        () =>
          new Promise((resolve) => {
            setTimeout(
              () =>
                resolve({
                  verified: true,
                  source: 'one-inch' as const,
                  logoUri: null,
                }),
              11_000,
            );
          }),
      );
      vi.mocked(verifyEvmToken).mockResolvedValue({
        ok: true,
        metadata: { name: 'Aave interest bearing AMPL', symbol: 'aAMPL', decimals: 9 },
        balanceBaseUnits: '0',
      });
      const mounted = await mountDialog();
      try {
        const input = document.querySelector<HTMLInputElement>('#add-token-contract');
        setInputValue(input!, AAMPL_CONTRACT);
        // First submit builds the preview; the list verdict arrives
        // after 11 s of fake time, so advance past it while the
        // submit is still pending.
        const firstSubmit = submitForm(document);
        await vi.advanceTimersByTimeAsync(11_000);
        // Deep Audit 4 (gates): one more tick inside act so the
        // preview render scheduled by the list verdict flushes
        // into the DOM before the assertion reads it.
        await act(async () => {
          await vi.advanceTimersByTimeAsync(1);
        });
        await firstSubmit;
        expect(previewRegion()).not.toBeNull();
        // Second submit confirms the previewed token.
        await submitForm(document);
        expect(mockAddCustomToken).toHaveBeenCalledTimes(1);
        const record = mockAddCustomToken.mock.calls[0]![0] as TokenRecord;
        expect(record.verifiedSource).toBe('one-inch');
        expect(document.body.textContent).toContain('Token added — Verified by 1inch');
      } finally {
        await mounted.cleanup();
      }
    } finally {
      vi.useRealTimers();
    }
  });

  // Lane A (token-verify): a mint on Jupiter's banned list is refused
  // outright — it is never added, so it can never show a tick.
  it.skipIf(!templateAllowsChain('sol'))('refuses a banned Solana mint', async () => {
    const BANNED_MINT = '3mXx1bNiB5bhgwznk4eeqM9eoy6DU3CeCkm1LPabeoEh';
    setWallet({
      // U1 (§5.3): the mint's shape detects Solana, but the chain
      // must be enabled for the check to run at all.
      enabledChains: [...FIXTURE_ENABLED_CHAINS, 'sol'],
      vaultAddresses: {
        eth: [ETH_ADDRESS],
        trx: [TRON_ADDRESS],
        sol: [SOL_ADDRESS],
        ton: [TON_ADDRESS],
        btc: [],
        bsc: [],
        matic: [],
        arb: [],
        op: [],
        base: [],
        avax: [],
        ltc: [],
        doge: [],
      },
    });
    vi.mocked(checkBannedToken).mockResolvedValue('banned');
    const mounted = await mountDialog();
    try {
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, BANNED_MINT);
      await submitForm(document);
      expect(verifySplToken).toHaveBeenCalledTimes(1);
      expect(checkBannedToken).toHaveBeenCalledWith({
        chain: 'sol',
        contract: BANNED_MINT,
      });
      expect(mockAddCustomToken).not.toHaveBeenCalled();
      expect(document.body.textContent).toContain("banned-token list");
    } finally {
      await mounted.cleanup();
    }
  });

  // 1A-F17: a list that could not be fetched still refuses the add
  // (fail closed), but the dialog says the list could not be checked
  // instead of calling the token banned.
  it.skipIf(!templateAllowsChain('sol'))('refuses to add when the banned list cannot be checked', async () => {
    const BANNED_MINT = '3mXx1bNiB5bhgwznk4eeqM9eoy6DU3CeCkm1LPabeoEh';
    setWallet({
      // U1 (§5.3): the mint's shape detects Solana, but the chain
      // must be enabled for the check to run at all.
      enabledChains: [...FIXTURE_ENABLED_CHAINS, 'sol'],
      vaultAddresses: {
        eth: [ETH_ADDRESS],
        trx: [TRON_ADDRESS],
        sol: [SOL_ADDRESS],
        ton: [TON_ADDRESS],
        btc: [],
        bsc: [],
        matic: [],
        arb: [],
        op: [],
        base: [],
        avax: [],
        ltc: [],
        doge: [],
      },
    });
    vi.mocked(checkBannedToken).mockResolvedValue('unknown');
    const mounted = await mountDialog();
    try {
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, BANNED_MINT);
      await submitForm(document);
      expect(mockAddCustomToken).not.toHaveBeenCalled();
      expect(document.body.textContent).toContain('could not be checked');
      expect(document.body.textContent).not.toContain("on Jupiter's banned-token list");
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows Already added for a duplicate and verifies nothing', async () => {
    setWallet({ customTokens: [USDC_RECORD] });
    const mounted = await mountDialog();
    try {
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, '0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48');
      await submitForm(document);
      expect(document.querySelector('[role="alert"]')?.textContent).toContain('Already added');
      expect(verifyEvmToken).not.toHaveBeenCalled();
      expect(mockAddCustomToken).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the on-chain rejection and adds nothing when the address is not a token contract', async () => {
    // Lane 4: SHIB, not USDC — USDC is a default, so the preview
    // step refuses it as "Already added" before any verification runs.
    const SHIB_CONTRACT = '0x95aD61b0a150d79219dCF64E1E6Cc01f0B64C4cE';
    // U1 (§5.3): the chain is detected, not picked — DexScreener
    // resolves the contract to Ethereum.
    stubDexSearch({
      [SHIB_CONTRACT.toLowerCase()]: [
        { chainId: 'ethereum', name: 'Shiba Inu', symbol: 'SHIB' },
      ],
    });
    vi.mocked(verifyEvmToken).mockResolvedValue({
      ok: false,
      error: 'This address is not a token contract on Ethereum',
    });
    const mounted = await mountDialog();
    try {
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, SHIB_CONTRACT);
      await submitForm(document);
      expect(document.querySelector('[role="alert"]')?.textContent).toContain(
        'This address is not a token contract on Ethereum',
      );
      expect(mockAddCustomToken).not.toHaveBeenCalled();
      expect(input!.value).toBe(SHIB_CONTRACT);
    } finally {
      await mounted.cleanup();
    }
  });

  it('disables the Add button with Checking… while verification is in flight', async () => {
    // Lane 4: SHIB, not USDC — USDC is a default, so the preview
    // step refuses it as "Already added" before any verification
    // runs, and there is no Checking… state to observe.
    const SHIB_CONTRACT = '0x95aD61b0a150d79219dCF64E1E6Cc01f0B64C4cE';
    // U1 (§5.3): the chain is detected, not picked — DexScreener
    // resolves the contract to Ethereum.
    stubDexSearch({
      [SHIB_CONTRACT.toLowerCase()]: [
        { chainId: 'ethereum', name: 'Shiba Inu', symbol: 'SHIB' },
      ],
    });
    let resolveVerify!: (value: {
      ok: true;
      metadata: { name: string; symbol: string; decimals: number };
      balanceBaseUnits: string;
    }) => void;
    vi.mocked(verifyEvmToken).mockReturnValue(
      new Promise((resolve) => {
        resolveVerify = resolve;
      }),
    );
    const mounted = await mountDialog();
    try {
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, SHIB_CONTRACT);
      const form = document.querySelector('form');
      act(() => {
        form!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
      });
      const button = [...document.querySelectorAll('button')].find(
        (candidate) => candidate.textContent?.includes('Checking'),
      );
      expect(button).not.toBeUndefined();
      expect(button!.disabled).toBe(true);
      await act(async () => {
        resolveVerify({
          ok: true,
          metadata: { name: 'Shiba Inu', symbol: 'SHIB', decimals: 18 },
          balanceBaseUnits: '0',
        });
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      // Lane 4: resolving the check shows the preview, not the add.
      expect(previewRegion()).not.toBeNull();
      expect(previewRegion()?.textContent).toContain('Shiba Inu (SHIB)');
      expect(mockAddCustomToken).not.toHaveBeenCalled();
      // The confirm press adds it.
      await submitForm(document);
      expect(mockAddCustomToken).toHaveBeenCalledTimes(1);
      expect(document.body.textContent).toContain('Token added');
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('trx'))('adds a TRC-20 token by contract on TRON', async () => {
    // Lane 4: TRON USDT is a default, so the preview step refuses it
    // as "Already added" before any verification. The contract below
    // is a format-valid TRON address from the fixtures; the on-chain
    // read is mocked, so it exercises the TRON verify path and the
    // chain routing, not the address itself.
    const mounted = await mountDialog();
    try {
      // U1 (§5.3): no chain pick — the T… address shape detects TRON.
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, TRON_ADDRESS);
      await submitAndConfirm(document);
      expect(verifyTronToken).toHaveBeenCalledTimes(1);
      expect(verifyEvmToken).not.toHaveBeenCalled();
      expect(mockAddCustomToken).toHaveBeenCalledTimes(1);
      const record = mockAddCustomToken.mock.calls[0]![0] as TokenRecord;
      expect(record).toMatchObject({
        chain: 'trx',
        contract: TRON_ADDRESS,
        name: 'Tether USD',
        symbol: 'USDT',
        decimals: 6,
      });
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('sol'))('adds a verified SPL token by mint with its real metadata', async () => {
    // Lane 4: Solana USDC is a default, so the preview step refuses
    // it as "Already added" before any verification. The mint below
    // is a format-valid Solana address from the fixtures; the
    // on-chain read is mocked, so it exercises the SPL verify path
    // and the chain routing, not the address itself.
    setWallet({
      // U1 (§5.3): the mint's shape detects Solana, but the chain
      // must be enabled for the check to run at all.
      enabledChains: [...FIXTURE_ENABLED_CHAINS, 'sol'],
      vaultAddresses: {
        eth: [ETH_ADDRESS],
        trx: [TRON_ADDRESS],
        sol: [SOL_ADDRESS],
        ton: [TON_ADDRESS],
        btc: [],
        bsc: [],
        matic: [],
        arb: [],
        op: [],
        base: [],
        avax: [],
        ltc: [],
        doge: [],
      },
    });
    const mounted = await mountDialog();
    try {
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, SOL_ADDRESS);
      await submitAndConfirm(document);
      expect(verifySplToken).toHaveBeenCalledTimes(1);
      expect(verifySplToken).toHaveBeenCalledWith({
        contract: SOL_ADDRESS,
        ownerAddress: SOL_ADDRESS,
      });
      expect(resolveTokenCoingeckoId).toHaveBeenCalledWith({
        platform: 'solana',
        contract: SOL_ADDRESS,
      });
      expect(mockAddCustomToken).toHaveBeenCalledTimes(1);
      const record = mockAddCustomToken.mock.calls[0]![0] as TokenRecord;
      expect(record).toMatchObject({
        chain: 'sol',
        contract: SOL_ADDRESS,
        name: 'USD Coin',
        symbol: 'USDC',
        decimals: 6,
        coingeckoId: 'usd-coin',
      });
      expect(document.body.textContent).toContain('Token added');
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('ton'))('adds a verified Jetton token by master with its real metadata', async () => {
    // Lane 4: TON USDT is a default, so the preview step refuses it
    // as "Already added" before any verification. The master below
    // is a format-valid TON address from the fixtures; the TonAPI
    // read is mocked, so it exercises the Jetton verify path and the
    // chain routing, not the address itself.
    setWallet({
      vaultAddresses: {
        eth: [ETH_ADDRESS],
        trx: [TRON_ADDRESS],
        sol: [SOL_ADDRESS],
        ton: [TON_ADDRESS],
        btc: [],
        bsc: [],
        matic: [],
        arb: [],
        op: [],
        base: [],
        avax: [],
        ltc: [],
        doge: [],
      },
    });
    const mounted = await mountDialog();
    try {
      // U1 (§5.3): no chain pick — the UQ… master shape detects TON.
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, TON_ADDRESS);
      await submitAndConfirm(document);
      expect(verifyJettonToken).toHaveBeenCalledTimes(1);
      expect(verifyJettonToken).toHaveBeenCalledWith({
        contract: TON_ADDRESS,
        ownerAddress: TON_ADDRESS,
      });
      expect(mockAddCustomToken).toHaveBeenCalledTimes(1);
      const record = mockAddCustomToken.mock.calls[0]![0] as TokenRecord;
      expect(record).toMatchObject({
        chain: 'ton',
        contract: TON_ADDRESS,
        name: 'Tether USD',
        symbol: 'USD₮',
        decimals: 6,
      });
      expect(document.body.textContent).toContain('Token added');
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('AddTokenDialog — find by ticker or name', () => {
  // Lane 1: stub CoinGecko /search + /coins/{id} for the dialog's
  // remote search. `details` maps coin id -> detail payload (or
  // 'rate-limited' for a 429 on that coin's detail fetch, or
  // 'server-error' for a 500 — Deep Audit 5, D-N5).
  // Real SUSHI contract, read live from CoinGecko 2026-11-24: the
  // lowercase form is what CoinGecko returns (and what a search
  // candidate carries).
  const SUSHI_CONTRACT = '0x6b3595068778dd592e39a122f4f5a5cf09c90fe2';
  const SUSHI_DETAIL = {
    id: 'sushi',
    name: 'Sushi',
    symbol: 'sushi',
    detail_platforms: {
      ethereum: { decimal_place: 18, contract_address: SUSHI_CONTRACT },
    },
  };
  function stubCoinGeckoSearch(
    searchCoins: unknown[],
    details: Record<string, unknown | 'rate-limited' | 'server-error'>,
  ): void {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        if (url.includes('/api/v3/search?')) {
          return {
            ok: true,
            status: 200,
            json: async () => ({ coins: searchCoins }),
            headers: { get: () => null },
          };
        }
        const match = url.match(/\/api\/v3\/coins\/([^?]+)/);
        const detail = match !== null ? details[match[1]!] : undefined;
        if (detail === 'rate-limited' || detail === 'server-error' || detail === undefined) {
          return {
            ok: false,
            status:
              detail === 'rate-limited' ? 429 : detail === 'server-error' ? 500 : 404,
            json: async () => ({}),
            headers: { get: () => null },
          };
        }
        return {
          ok: true,
          status: 200,
          json: async () => detail,
          headers: { get: () => null },
        };
      }),
    );
  }

  it('resolves USDC from the local registry and prefills chain + contract', async () => {
    // Token gaps, item 2: a ticker search resolves to the token with
    // its chain and contract — no network call for a registry token.
    const mounted = await mountDialog();
    try {
      const search = document.querySelector<HTMLInputElement>('#add-token-search');
      expect(search).not.toBeNull();
      setInputValue(search!, 'USDC');
      await act(async () => {
        clickButton(document, 'Search');
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 50));
      });
      expect(document.body.textContent).toContain('USD Coin (USDC)');
      expect(document.body.textContent).toContain('0xA0b8…eB48');
      const useButton = [...document.querySelectorAll('button')].find((candidate) =>
        candidate.textContent?.includes('Use'),
      );
      expect(useButton).not.toBeUndefined();
      act(() => {
        useButton!.dispatchEvent(new MouseEvent('click', { bubbles: true }));
      });
      const contract = document.querySelector<HTMLInputElement>('#add-token-contract');
      expect(contract?.value).toBe(USDC_CONTRACT);
      const status = document.querySelector('[role="status"]');
      expect(status?.textContent).toContain('USD Coin (USDC) on Ethereum');
    } finally {
      await mounted.cleanup();
    }
  });

  it('says honestly when a ticker resolves nowhere', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({
        ok: true,
        status: 200,
        json: async () => ({ coins: [] }),
        headers: { get: () => null },
      })),
    );
    const mounted = await mountDialog();
    try {
      const search = document.querySelector<HTMLInputElement>('#add-token-search');
      setInputValue(search!, 'zzzznonexistent');
      await act(async () => {
        clickButton(document, 'Search');
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      // Lane 4: a genuine no-match gets its own empty state — what
      // was searched, why nothing matched, what to try next — not a
      // bare error line.
      const emptyState = document.querySelector('[role="status"]');
      expect(emptyState?.textContent).toContain('No token found for “zzzznonexistent”');
      expect(emptyState?.textContent).toContain('We searched your added tokens and CoinGecko');
      expect(emptyState?.textContent).toContain('adding the token by contract address below');
      // U1 (§5.3): the empty state points at Networks — the token
      // may live on a chain that is turned off.
      expect(emptyState?.textContent).toContain('turn the chain on in Networks');
      expect(document.querySelector('[role="alert"]')).toBeNull();
      expect(mockAddCustomToken).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the verified mark on a CoinGecko search result', async () => {
    // Lane 1: "sushi" is not in the local registry, so the remote
    // search resolves it — and the result carries the verified mark,
    // because its contract came from CoinGecko itself.
    stubCoinGeckoSearch(
      [{ id: 'sushi', name: 'Sushi', symbol: 'SUSHI' }],
      { sushi: SUSHI_DETAIL },
    );
    const mounted = await mountDialog();
    try {
      const search = document.querySelector<HTMLInputElement>('#add-token-search');
      setInputValue(search!, 'sushi');
      await act(async () => {
        clickButton(document, 'Search');
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      expect(document.body.textContent).toContain('Sushi (SUSHI)');
      // 1B-F02: the Verified badge is plain text now — its aria-label
      // was dead (a role-less Badge), so the test asserts the visible
      // text instead of the attribute.
      expect(document.body.textContent).toContain('Verified');
      expect(document.body.textContent).not.toContain('Unverified');
      expect(document.body.textContent).toContain('0x6b35…0fe2');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows "Not checked yet" on a search result with no CoinGecko listing', async () => {
    // Lane 1: a user-added token with no listing is a local match.
    // Deep Audit 2 (D-F14): the row used to say Unverified, but
    // verification has not run yet at list time — the preview is
    // what verifies — so the row says so instead of understating it.
    const UNLISTED_RECORD: TokenRecord = {
      chain: 'eth',
      contract: '0x00000000000000000000000000000000000000A1',
      name: 'Unlisted Token',
      symbol: 'UNL',
      decimals: 18,
      coingeckoId: null,
      addedAtMs: 1,
    };
    setWallet({ customTokens: [UNLISTED_RECORD] });
    const mounted = await mountDialog();
    try {
      const search = document.querySelector<HTMLInputElement>('#add-token-search');
      setInputValue(search!, 'UNL');
      await act(async () => {
        clickButton(document, 'Search');
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      expect(document.body.textContent).toContain('Unlisted Token (UNL)');
      expect(document.body.textContent).toContain('Not checked yet');
      // 1B-F02: no 'Verified' badge.
      expect(document.body.textContent).not.toContain('Verified');
    } finally {
      await mounted.cleanup();
    }
  });

  it('names the detail failure and the by-contract alternative when the detail fetch fails (Deep Audit 5, D-N5)', async () => {
    // D-N5: a detail fetch that fails (non-timeout, non-429 — here
    // a 500) used to surface the generic "Search failed: Please try
    // again later.", which hid the by-contract alternative and
    // misattributed a detail failure as a search failure. The
    // specific reason (already a user-facing sentence in
    // token-search.ts) is now shown as-is.
    stubCoinGeckoSearch(
      [{ id: 'sushi', name: 'Sushi', symbol: 'SUSHI' }],
      { sushi: 'server-error' },
    );
    const mounted = await mountDialog();
    try {
      const search = document.querySelector<HTMLInputElement>('#add-token-search');
      setInputValue(search!, 'sushi');
      await act(async () => {
        clickButton(document, 'Search');
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      expect(document.body.textContent).toContain(
        'CoinGecko token details could not be loaded',
      );
      expect(document.body.textContent).toContain('add the token by contract address');
      expect(document.body.textContent).not.toContain('Search failed: Please try again later.');
    } finally {
      await mounted.cleanup();
    }
  });

  it('runs the search when Enter is pressed in the search box (Deep Audit 5, E-N8)', async () => {
    // E-N8: Enter in the search box used to submit the add-token
    // form — which errors "Type a token name, ticker, or contract
    // address." even when a name was typed — instead of searching.
    // Enter now runs the search, like the Search button.
    stubCoinGeckoSearch(
      [{ id: 'sushi', name: 'Sushi', symbol: 'SUSHI' }],
      { sushi: SUSHI_DETAIL },
    );
    const mounted = await mountDialog();
    try {
      const search = document.querySelector<HTMLInputElement>('#add-token-search');
      expect(search).not.toBeNull();
      setInputValue(search!, 'sushi');
      await act(async () => {
        search!.dispatchEvent(
          new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true }),
        );
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      expect(document.body.textContent).toContain('Sushi (SUSHI)');
      expect(document.body.textContent).not.toContain(
        'Type a token name, ticker, or contract address.',
      );
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('AddTokenDialog — ticker in the contract field', () => {
  // Real SUSHI contract, read live from CoinGecko 2026-11-24: the
  // lowercase form is what CoinGecko returns (and what a search
  // candidate carries); the checksummed form is what the submit
  // normalizes it to before verifying.
  const SUSHI_CONTRACT = '0x6b3595068778dd592e39a122f4f5a5cf09c90fe2';
  const SUSHI_CONTRACT_CHECKSUMMED = '0x6B3595068778DD592e39A122f4f5a5cF09C90fE2';
  const SUSHI_DETAIL = {
    id: 'sushi',
    name: 'Sushi',
    symbol: 'sushi',
    detail_platforms: {
      ethereum: { decimal_place: 18, contract_address: SUSHI_CONTRACT },
    },
  };
  function stubCoinGeckoSearch(
    searchCoins: unknown[],
    details: Record<string, unknown | 'rate-limited'>,
  ): void {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        if (url.includes('/api/v3/search?')) {
          return {
            ok: true,
            status: 200,
            json: async () => ({ coins: searchCoins }),
            headers: { get: () => null },
          };
        }
        const match = url.match(/\/api\/v3\/coins\/([^?]+)/);
        const detail = match !== null ? details[match[1]!] : undefined;
        if (detail === 'rate-limited' || detail === undefined) {
          return {
            ok: false,
            status: detail === 'rate-limited' ? 429 : 404,
            json: async () => ({}),
            headers: { get: () => null },
          };
        }
        return {
          ok: true,
          status: 200,
          json: async () => detail,
          headers: { get: () => null },
        };
      }),
    );
  }
  async function submitTicker(value: string): Promise<void> {
    const input = document.querySelector<HTMLInputElement>('#add-token-contract');
    setInputValue(input!, value);
    await submitForm(document);
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 100));
    });
  }

  it('adds sushi by typing its ticker in the contract field', async () => {
    // Lane 1: the owner's case — "sushi" in the contract field used
    // to fail with a format error. One unambiguous match is filled in
    // and previewed, with its real CoinGecko id and the verified
    // result. Lane 4: the first submit only previews — the token is
    // added by the confirm press that follows it.
    stubCoinGeckoSearch(
      [{ id: 'sushi', name: 'Sushi', symbol: 'SUSHI' }],
      { sushi: SUSHI_DETAIL },
    );
    vi.mocked(resolveTokenCoingeckoId).mockResolvedValue({ id: 'sushi', image: null });
    vi.mocked(verifyEvmToken).mockResolvedValue({
      ok: true,
      metadata: { name: 'Sushi', symbol: 'SUSHI', decimals: 18 },
      balanceBaseUnits: '0',
    });
    const mounted = await mountDialog();
    try {
      await submitTicker('sushi');
      expect(verifyEvmToken).toHaveBeenCalledWith({
        chain: 'eth',
        contract: SUSHI_CONTRACT_CHECKSUMMED,
        ownerAddress: ETH_ADDRESS,
      });
      expect(mockAddCustomToken).not.toHaveBeenCalled();
      expect(previewRegion()).not.toBeNull();
      expect(previewRegion()?.textContent).toContain('Sushi (SUSHI)');
      await submitForm(document);
      expect(mockAddCustomToken).toHaveBeenCalledTimes(1);
      const record = mockAddCustomToken.mock.calls[0]![0] as TokenRecord;
      expect(record).toMatchObject({
        chain: 'eth',
        contract: SUSHI_CONTRACT_CHECKSUMMED,
        name: 'Sushi',
        symbol: 'SUSHI',
        decimals: 18,
        coingeckoId: 'sushi',
      });
      expect(document.body.textContent).toContain('Token added — Verified');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the matches when a ticker in the contract field is ambiguous', async () => {
    // Lane 1: "usdc" matches seven registry tokens — the dialog shows
    // them for the user to pick and adds nothing on its own.
    const mounted = await mountDialog();
    try {
      await submitTicker('usdc');
      expect(document.body.textContent).toContain('USD Coin (USDC)');
      expect(document.body.textContent).toContain('pick one, then Add');
      expect(verifyEvmToken).not.toHaveBeenCalled();
      expect(mockAddCustomToken).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it('says honestly when a ticker in the contract field resolves nowhere', async () => {
    // Lane 4: a name that resolves nowhere is not a mistyped address
    // — the message says so, instead of the contract format error.
    stubCoinGeckoSearch([], {});
    const mounted = await mountDialog();
    try {
      await submitTicker('zzzznonexistent');
      expect(document.querySelector('[role="alert"]')?.textContent).toContain(
        'No token found for "zzzznonexistent"',
      );
      // U1 (§5.3): the not-found message points at Networks — the
      // token may live on a chain that is turned off.
      expect(document.querySelector('[role="alert"]')?.textContent).toContain(
        'turn it on in Networks',
      );
      expect(verifyEvmToken).not.toHaveBeenCalled();
      expect(mockAddCustomToken).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the search error when the ticker lookup is rate-limited', async () => {
    // Lane 1: a 429 is a search failure, not "no token found" — and
    // not a format error either.
    stubCoinGeckoSearch(
      [{ id: 'sushi', name: 'Sushi', symbol: 'SUSHI' }],
      { sushi: 'rate-limited' },
    );
    const mounted = await mountDialog();
    try {
      await submitTicker('sushi');
      // Deep Audit 2 (D-F7): the cause is named now — a rate-limit
      // reads as a rate-limit with a retry, not the generic
      // transient message.
      expect(document.querySelector('[role="alert"]')?.textContent).toContain(
        'Search was rate-limited — try again in a minute.',
      );
      expect(verifyEvmToken).not.toHaveBeenCalled();
      expect(mockAddCustomToken).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it('keeps a picked token verified when the CoinGecko re-lookup is rate-limited', async () => {
    // Lane 1: search finds sushi (CoinGecko-confirmed), the user
    // picks it, then the second lookup returns null — the add keeps
    // the picked candidate's listing id, so the token stays verified.
    stubCoinGeckoSearch(
      [{ id: 'sushi', name: 'Sushi', symbol: 'SUSHI' }],
      { sushi: SUSHI_DETAIL },
    );
    vi.mocked(resolveTokenCoingeckoId).mockResolvedValue(null);
    vi.mocked(verifyEvmToken).mockResolvedValue({
      ok: true,
      metadata: { name: 'Sushi', symbol: 'SUSHI', decimals: 18 },
      balanceBaseUnits: '0',
    });
    const mounted = await mountDialog();
    try {
      const search = document.querySelector<HTMLInputElement>('#add-token-search');
      setInputValue(search!, 'sushi');
      await act(async () => {
        clickButton(document, 'Search');
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      const useButton = [...document.querySelectorAll('button')].find((candidate) =>
        candidate.textContent?.includes('Use'),
      );
      expect(useButton).not.toBeUndefined();
      act(() => {
        useButton!.dispatchEvent(new MouseEvent('click', { bubbles: true }));
      });
      const contract = document.querySelector<HTMLInputElement>('#add-token-contract');
      expect(contract?.value).toBe(SUSHI_CONTRACT);
      await submitForm(document);
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      // Lane 4: the first submit after picking only previews — the
      // token is added by the confirm press that follows it.
      expect(mockAddCustomToken).not.toHaveBeenCalled();
      expect(previewRegion()).not.toBeNull();
      expect(previewRegion()?.textContent).toContain('Sushi (SUSHI)');
      await submitForm(document);
      expect(mockAddCustomToken).toHaveBeenCalledTimes(1);
      const record = mockAddCustomToken.mock.calls[0]![0] as TokenRecord;
      expect(record.coingeckoId).toBe('sushi');
      expect(document.body.textContent).toContain('Token added — Verified');
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('AddTokenDialog — pre-add preview (Lane 4)', () => {
  const SHIB_CONTRACT = '0x95aD61b0a150d79219dCF64E1E6Cc01f0B64C4cE';
  const SHIB_KEY = 'eth:0x95ad61b0a150d79219dcf64e1e6cc01f0b64c4ce';

  function freshPrice(usdPrice: string, change24hPct?: number) {
    return {
      [SHIB_KEY]: {
        status: 'fresh' as const,
        quote: {
          chain: 'eth' as const,
          assetId: SHIB_CONTRACT,
          providerAssetId: 'shiba-inu',
          usdPrice,
          providerUpdatedAtMs: Date.now(),
          fetchedAtMs: Date.now(),
          source: 'CoinGecko' as const,
          ...(change24hPct !== undefined ? { change24hPct } : {}),
        },
      },
    };
  }

  function mockShibVerify(balanceBaseUnits: string): void {
    vi.mocked(verifyEvmToken).mockResolvedValue({
      ok: true,
      metadata: { name: 'Shiba Inu', symbol: 'SHIB', decimals: 18 },
      balanceBaseUnits,
    });
  }

  async function submitContract(value: string): Promise<void> {
    // U1 (§5.3): an EVM contract detects its chain through
    // DexScreener — every preview submit here resolves to Ethereum.
    // (A local-registry hit, like USDC, never reaches the fetch.)
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        const match = url.match(/\/latest\/dex\/search\?q=([^&]+)/);
        if (match === null) throw new Error(`unexpected url ${url}`);
        const address = decodeURIComponent(match[1]!);
        return {
          ok: true,
          status: 200,
          json: async () => ({
            pairs: [
              {
                chainId: 'ethereum',
                baseToken: {
                  address,
                  name: 'Shiba Inu',
                  symbol: 'SHIB',
                },
                quoteToken: {
                  address: '0xbb4CdB9CBd36B01bD1cBaEBF2De08d9173',
                  name: 'Wrapped BNB',
                  symbol: 'WBNB',
                },
                liquidity: { usd: 1000000 },
              },
            ],
          }),
          headers: { get: () => null },
        };
      }),
    );
    const input = document.querySelector<HTMLInputElement>('#add-token-contract');
    setInputValue(input!, value);
    await submitForm(document);
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 100));
    });
  }

  it('refuses a default token at the preview step without verifying', async () => {
    // Lane 4: the duplicate rule (defaults + user-added) now runs
    // before any network call — adding USDC used to burn a full
    // verification round before the persistence boundary refused it.
    const mounted = await mountDialog();
    try {
      await submitContract(USDC_CONTRACT);
      expect(document.querySelector('[role="alert"]')?.textContent).toContain('Already added');
      expect(verifyEvmToken).not.toHaveBeenCalled();
      expect(previewRegion()).toBeNull();
      expect(mockAddCustomToken).not.toHaveBeenCalled();
      // Phase 11, Lane F: the duplicate rule is checked per chain the
      // template offers — Ethereum always, the others only where
      // offered (the TRON/Solana/TON blocks are the same check on
      // their chain's default token). U1 (§5.3): no chain pick — the
      // address shape detects the chain, and a duplicate answers
      // "Already added" even when its chain is turned off (Solana
      // is not enabled in this fixture).
      if (templateAllowsChain('trx')) {
        await submitContract(TRON_USDT);
        expect(document.querySelector('[role="alert"]')?.textContent).toContain('Already added');
        expect(verifyTronToken).not.toHaveBeenCalled();
        expect(previewRegion()).toBeNull();
      }
      if (templateAllowsChain('sol')) {
        await submitContract(SOL_USDC_MINT);
        expect(document.querySelector('[role="alert"]')?.textContent).toContain('Already added');
        expect(verifySplToken).not.toHaveBeenCalled();
        expect(previewRegion()).toBeNull();
      }
      if (templateAllowsChain('ton')) {
        await submitContract(TON_USDT_MASTER);
        expect(document.querySelector('[role="alert"]')?.textContent).toContain('Already added');
        expect(verifyJettonToken).not.toHaveBeenCalled();
        expect(previewRegion()).toBeNull();
      }
    } finally {
      await mounted.cleanup();
    }
  });

  it('rejects the zero address at the contract step, never offering it as a token (Deep Audit 2, D-F9)', async () => {
    const mounted = await mountDialog();
    try {
      await submitContract('0x0000000000000000000000000000000000000000');
      expect(document.querySelector('[role="alert"]')?.textContent).toContain(
        'That is the zero address, not a token contract.',
      );
      expect(document.body.textContent).not.toContain('Ether (ETH)');
      expect(previewRegion()).toBeNull();
      expect(mockAddCustomToken).not.toHaveBeenCalled();
      await submitContract('0x000000000000000000000000000000000000dead');
      expect(document.querySelector('[role="alert"]')?.textContent).toContain(
        'That is the zero address, not a token contract.',
      );
      expect(previewRegion()).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('clears stale candidates when the contract field is submitted empty (Deep Audit 2, D-F10)', async () => {
    // A contract on two chains shows two candidate rows; clearing
    // the field and submitting empty used to keep them visible
    // under the empty-input error.
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        const match = url.match(/\/latest\/dex\/search\?q=([^&]+)/);
        if (match === null) throw new Error(`unexpected url ${url}`);
        const address = decodeURIComponent(match[1]!);
        const pairFor = (chainId: string) => ({
          chainId,
          baseToken: { address, name: 'Test Token', symbol: 'TEST' },
          quoteToken: {
            address: '0xbb4CdB9CBd36B01bD1cBaEBF2De08d9173',
            name: 'Wrapped BNB',
            symbol: 'WBNB',
          },
          liquidity: { usd: 1000000 },
        });
        return {
          ok: true,
          status: 200,
          json: async () => ({ pairs: [pairFor('ethereum'), pairFor('base')] }),
          headers: { get: () => null },
        };
      }),
    );
    const mounted = await mountDialog();
    try {
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, '0x1111111111111111111111111111111111111111');
      await submitForm(document);
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      expect(document.body.textContent).toContain('Test Token (TEST)');
      expect(document.body.textContent).toContain('is on 2 chains');
      setInputValue(input!, '');
      await submitForm(document);
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      expect(document.querySelector('[role="alert"]')?.textContent).toContain(
        'Type a token name, ticker, or contract address.',
      );
      expect(document.body.textContent).not.toContain('Test Token (TEST)');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the pre-add preview with live price and balance, and adds only on the confirm press', async () => {
    vi.mocked(resolveTokenCoingeckoId).mockResolvedValue({ id: 'shiba-inu', image: null });
    vi.mocked(fetchTokenPrices).mockResolvedValue(freshPrice('0.1435', 0.35));
    mockShibVerify('0');
    const mounted = await mountDialog();
    try {
      await submitContract(SHIB_CONTRACT);
      // Nothing added by the first submit — the preview is the result.
      expect(mockAddCustomToken).not.toHaveBeenCalled();
      const region = previewRegion();
      expect(region).not.toBeNull();
      expect(region?.textContent).toContain('Check before you add');
      expect(region?.textContent).toContain('Shiba Inu (SHIB)');
      expect(region?.textContent).toContain('Ethereum');
      expect(region?.textContent).toContain(SHIB_CONTRACT);
      expect(region?.textContent).toContain('0x95aD…C4cE');
      expect(region?.textContent).toContain('Verified');
      // S4-03: the badge is the plain word "Verified" and the source
      // follows as adjacent text — never "Verified (CoinGecko)".
      expect(region?.textContent).toContain('Verified by CoinGecko');
      expect(region?.textContent).not.toContain('Verified (CoinGecko)');
      expect(region?.textContent).toContain('$0.1435');
      expect(region?.textContent).toContain('24h +0.35%');
      expect(region?.textContent).toContain('0 SHIB');
      expect(region?.textContent).toContain('Your balance: 0 SHIB ($0.00)');
      expect(region?.textContent).toContain('The row will show 0 until this wallet holds the token.');
      // The submit button is the confirmation step now.
      const addButton = [...document.querySelectorAll('button')].find(
        (candidate) => candidate.textContent?.trim() === 'Add SHIB',
      );
      expect(addButton).not.toBeUndefined();
      // The confirm press adds it and the preview goes away.
      await submitForm(document);
      expect(mockAddCustomToken).toHaveBeenCalledTimes(1);
      expect(previewRegion()).toBeNull();
      expect(document.body.textContent).toContain('Token added — Verified by CoinGecko');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the contract short with a Copy button, and expands it on tap', async () => {
    // U1 (§5.2): token first, the chain beside it as a chip, the
    // contract below it — short, never a broken wrap, full value on
    // tap or copy. The chain chip sits beside the name; the old
    // "SYMBOL · chain · short" middle line is gone.
    vi.mocked(resolveTokenCoingeckoId).mockResolvedValue({ id: 'shiba-inu', image: null });
    mockShibVerify('0');
    const mounted = await mountDialog();
    try {
      await submitContract(SHIB_CONTRACT);
      const region = previewRegion();
      expect(region).not.toBeNull();
      expect(region?.textContent).toContain('Shiba Inu (SHIB)');
      expect(region?.textContent).toContain('Ethereum');
      // The chain is a chip beside the name, not a middle line.
      expect(region?.textContent).not.toContain('SHIB · Ethereum');
      // Short form visible, full value present, Copy button copies it.
      expect(region?.textContent).toContain('0x95aD…C4cE');
      expect(region?.textContent).toContain(SHIB_CONTRACT);
      const copyButton = region?.querySelector(
        'button[aria-label="Copy contract address"]',
      );
      expect(copyButton).not.toBeNull();
      expect(copyButton?.textContent).toContain('Copy');
      // Tap to expand: the toggle starts collapsed, expands to the
      // full address, and collapses back.
      const toggle = region?.querySelector('button[aria-expanded]');
      expect(toggle).not.toBeNull();
      expect(toggle?.getAttribute('aria-expanded')).toBe('false');
      act(() => {
        toggle!.dispatchEvent(new MouseEvent('click', { bubbles: true }));
      });
      expect(toggle?.getAttribute('aria-expanded')).toBe('true');
      expect(toggle?.textContent).toContain(SHIB_CONTRACT);
      act(() => {
        toggle!.dispatchEvent(new MouseEvent('click', { bubbles: true }));
      });
      expect(toggle?.getAttribute('aria-expanded')).toBe('false');
    } finally {
      await mounted.cleanup();
    }
  });

  it('previews a non-zero balance with its fiat value', async () => {
    vi.mocked(resolveTokenCoingeckoId).mockResolvedValue({ id: 'shiba-inu', image: null });
    vi.mocked(fetchTokenPrices).mockResolvedValue(freshPrice('1.5'));
    mockShibVerify('2000000000000000000');
    const mounted = await mountDialog();
    try {
      await submitContract(SHIB_CONTRACT);
      const region = previewRegion();
      expect(region).not.toBeNull();
      expect(region?.textContent).toContain('2 SHIB');
      expect(region?.textContent).toContain('$1.50');
      expect(region?.textContent).toContain('Your balance: 2 SHIB ($3.00)');
      expect(region?.textContent).not.toContain('The row will show 0 until');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows an unverified preview with the copycat warning and no tick', async () => {
    vi.mocked(resolveTokenCoingeckoId).mockResolvedValue(null);
    mockShibVerify('0');
    const mounted = await mountDialog();
    try {
      await submitContract(SHIB_CONTRACT);
      const region = previewRegion();
      expect(region).not.toBeNull();
      expect(region?.textContent).toContain('Shiba Inu (SHIB)');
      expect(region?.textContent).toContain('Unverified');
      expect(region?.textContent).toContain('Not verified by any trusted list');
      expect(region?.textContent).toContain('a copycat can share');
      // 1B-F02: no 'Verified' badge (see above).
      expect(region?.textContent).not.toContain('Verified');
      // The confirm press still adds it — as Unverified, honestly.
      await submitForm(document);
      expect(mockAddCustomToken).toHaveBeenCalledTimes(1);
      expect(document.body.textContent).toContain('Token added — Unverified');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows Price unavailable in the preview when no feed prices the token', async () => {
    vi.mocked(resolveTokenCoingeckoId).mockResolvedValue(null);
    mockShibVerify('0');
    const mounted = await mountDialog();
    try {
      await submitContract(SHIB_CONTRACT);
      const region = previewRegion();
      expect(region).not.toBeNull();
      expect(region?.textContent).toContain('Price unavailable');
      expect(region?.textContent).toContain('0 SHIB');
      expect(region?.textContent).toContain('Your balance: 0 SHIB ($0.00)');
      // A missing price never blocks the preview or the add.
      await submitForm(document);
      expect(mockAddCustomToken).toHaveBeenCalledTimes(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('discards the preview when the contract is edited, and never confirms the old token', async () => {
    vi.mocked(resolveTokenCoingeckoId).mockResolvedValue({ id: 'shiba-inu', image: null });
    mockShibVerify('0');
    const OTHER_CONTRACT = '0x95ad61b0a150d79219dcf64e1e6cc01f0b64c4cf';
    const mounted = await mountDialog();
    try {
      await submitContract(SHIB_CONTRACT);
      expect(previewRegion()).not.toBeNull();
      const input = document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(input!, OTHER_CONTRACT);
      expect(previewRegion()).toBeNull();
      // The Add button is back to a check, not a confirm.
      const addButton = [...document.querySelectorAll('button')].find(
        (candidate) => candidate.textContent?.trim() === 'Add',
      );
      expect(addButton).not.toBeUndefined();
      // The next submit checks the NEW contract — the old token is
      // never added, and verification runs again for the new one.
      await submitForm(document);
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      expect(verifyEvmToken).toHaveBeenCalledTimes(2);
      expect(vi.mocked(verifyEvmToken).mock.calls[1]?.[0].contract.toLowerCase()).toBe(
        OTHER_CONTRACT,
      );
      expect(mockAddCustomToken).not.toHaveBeenCalled();
      expect(previewRegion()?.textContent?.toLowerCase()).toContain('0x95ad…c4cf');
      expect(previewRegion()?.textContent).not.toContain(SHIB_CONTRACT);
    } finally {
      await mounted.cleanup();
    }
  });

  it('marks already-added candidates as Added in the search results', async () => {
    const mounted = await mountDialog();
    try {
      const search = document.querySelector<HTMLInputElement>('#add-token-search');
      setInputValue(search!, 'USDC');
      await act(async () => {
        clickButton(document, 'Search');
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 50));
      });
      expect(document.body.textContent).toContain('USD Coin (USDC)');
      expect(document.body.querySelector('[aria-label="Already added"]')).not.toBeNull();
      // Use still fills the form, so the contract can be checked.
      expect(
        [...document.querySelectorAll('button')].some((candidate) =>
          candidate.textContent?.includes('Use'),
        ),
      ).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('AddTokenDialog — devnet mode', () => {
  it('blocks adding a mainnet token while devnet is on and verifies nothing', async () => {
    setWallet({ devnetEnabled: true });
    const mounted = await mountDialog();
    try {
      // DialogContent portals to document.body, not the mount div.
      expect(document.body.textContent).toContain(
        'Adding tokens is off in devnet.',
      );
      const addButton = [...document.querySelectorAll('button')].find(
        (candidate) => candidate.textContent?.trim() === 'Add',
      );
      expect(addButton).not.toBeUndefined();
      expect(addButton!.disabled).toBe(true);
      const contract =
        document.querySelector<HTMLInputElement>('#add-token-contract');
      setInputValue(contract!, USDC_CONTRACT);
      await submitForm(document);
      expect(verifyEvmToken).not.toHaveBeenCalled();
      expect(mockAddCustomToken).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('AddTokenDialog — search timeout (Deep Audit 3, D-N1)', () => {
  // Real SUSHI contract, read live from CoinGecko 2026-11-24 (see the
  // 'find by ticker or name' block above for the same fixture).
  const SUSHI_CONTRACT = '0x6b3595068778dd592e39a122f4f5a5cf09c90fe2';

  // The feed stalls after headers: fetch resolves, but the body
  // never arrives, so response.json() never settles — the inner 10 s
  // fetch timeouts in token-search cannot save this, only the
  // dialog's own time box can.
  function stubStalledSearch(): void {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({
        ok: true,
        status: 200,
        json: async () => new Promise(() => {}),
        headers: { get: () => null },
      })),
    );
  }

  // A healthy CoinGecko search for 'sushi' with its detail payload.
  function stubSushiSearch(): void {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        if (url.includes('/api/v3/search?')) {
          return {
            ok: true,
            status: 200,
            json: async () => ({
              coins: [{ id: 'sushi', name: 'Sushi', symbol: 'SUSHI' }],
            }),
            // The header getter carries an explicit return type:
            // without it tsc infers the stub response circularly
            // through vi.fn and flags TS7023 on `get`.
            headers: { get: (_name: string): string | null => null },
          };
        }
        return {
          ok: true,
          status: 200,
          json: async () => ({
            id: 'sushi',
            name: 'Sushi',
            symbol: 'sushi',
            detail_platforms: {
              ethereum: { decimal_place: 18, contract_address: SUSHI_CONTRACT },
            },
          }),
          headers: { get: (_name: string): string | null => null },
        };
      }),
    );
  }

  it('time-boxes the search at 45 s', () => {
    expect(ADD_TOKEN_SEARCH_TIMEOUT_MS).toBe(45_000);
  });

  it('surfaces the unavailable message and a Retry button when the search stalls, and stops the spinner', async () => {
    vi.useFakeTimers();
    try {
      stubStalledSearch();
      const mounted = await mountDialog();
      try {
        // 'sushi' is not in the local registry, so the search goes
        // remote — and stalls there.
        const search = document.querySelector<HTMLInputElement>('#add-token-search');
        setInputValue(search!, 'sushi');
        await act(async () => {
          clickButton(document, 'Search');
        });
        expect(document.body.textContent).toContain('Searching…');
        await act(async () => {
          await vi.advanceTimersByTimeAsync(ADD_TOKEN_SEARCH_TIMEOUT_MS);
        });
        // The D-F7 network/timeout variant, now reachable: the
        // timeout resolves the search as an error with reason
        // 'timeout', which searchFailureMessage maps here.
        const alert = document.querySelector('[role="alert"]');
        expect(alert?.textContent).toContain(
          'Search is unavailable right now — check your connection and try again shortly.',
        );
        expect(document.body.textContent).not.toContain('Searching…');
        // Retry re-runs the search for the same query: with a
        // healthy feed it lands.
        stubSushiSearch();
        await act(async () => {
          clickButton(document, 'Retry search');
        });
        await act(async () => {
          await vi.advanceTimersByTimeAsync(100);
        });
        expect(document.body.textContent).toContain('Sushi (SUSHI)');
        expect(document.body.textContent).toContain('0x6b35…0fe2');
        expect(document.querySelector('[role="alert"]')).toBeNull();
      } finally {
        await mounted.cleanup();
      }
    } finally {
      vi.useRealTimers();
    }
  });

  it('cancels the pending timeout when the query is cleared, and a fresh search is not poisoned by it', async () => {
    vi.useFakeTimers();
    try {
      stubStalledSearch();
      const mounted = await mountDialog();
      try {
        const search = document.querySelector<HTMLInputElement>('#add-token-search');
        setInputValue(search!, 'sushi');
        await act(async () => {
          clickButton(document, 'Search');
        });
        expect(document.body.textContent).toContain('Searching…');
        // Clearing the field retires the in-flight search: the
        // spinner stops at once, and the retired timeout never fires
        // an error for the abandoned query.
        setInputValue(search!, '');
        expect(document.body.textContent).not.toContain('Searching…');
        await act(async () => {
          await vi.advanceTimersByTimeAsync(ADD_TOKEN_SEARCH_TIMEOUT_MS + 1000);
        });
        expect(document.querySelector('[role="alert"]')).toBeNull();
        expect(document.body.textContent).not.toContain('Searching…');
        // A fresh search after the cancel works, and advancing past
        // the retired search's would-be timeout surfaces no error.
        stubSushiSearch();
        setInputValue(search!, 'sushi');
        await act(async () => {
          clickButton(document, 'Search');
        });
        await act(async () => {
          await vi.advanceTimersByTimeAsync(100);
        });
        expect(document.body.textContent).toContain('Sushi (SUSHI)');
        await act(async () => {
          await vi.advanceTimersByTimeAsync(ADD_TOKEN_SEARCH_TIMEOUT_MS + 1000);
        });
        expect(document.querySelector('[role="alert"]')).toBeNull();
      } finally {
        await mounted.cleanup();
      }
    } finally {
      vi.useRealTimers();
    }
  });

  // Deep Audit 4 (F3, D-F18 gap (b)): the submit resolutions used to
  // await resolveQuery / resolveContract unbounded — a feed that
  // stalls after headers (fetch resolves, json() never settles) left
  // the form locked on "Checking…" forever, past every inner 10 s
  // abort. Both now race the same 45 s time box as the search, so a
  // stalled submit surfaces the D-F7 message and unlocks the form.
  it('time-boxes the ticker submit at 45 s when the feed stalls after headers', async () => {
    vi.useFakeTimers();
    try {
      stubStalledSearch();
      const mounted = await mountDialog();
      try {
        // 'sushi' is not in the local registry, so the submit goes
        // remote — and stalls there.
        const input = document.querySelector<HTMLInputElement>('#add-token-contract');
        setInputValue(input!, 'sushi');
        // Awaiting the submit flushes the form into its locked
        // "Checking…" state; the resolution itself is still pending
        // on the stalled feed.
        await submitForm(document);
        expect(document.body.textContent).toContain('Checking…');
        await act(async () => {
          await vi.advanceTimersByTimeAsync(ADD_TOKEN_SEARCH_TIMEOUT_MS);
        });
        const alert = document.querySelector('[role="alert"]');
        expect(alert?.textContent).toContain(
          'Search is unavailable right now — check your connection and try again shortly.',
        );
        expect(document.body.textContent).not.toContain('Checking…');
      } finally {
        await mounted.cleanup();
      }
    } finally {
      vi.useRealTimers();
    }
  });

  it('time-boxes the contract submit at 45 s when the feed stalls after headers', async () => {
    vi.useFakeTimers();
    try {
      stubStalledSearch();
      const mounted = await mountDialog();
      try {
        // aAMPL is not in the local registry, so the contract submit
        // goes to DexScreener — and stalls there.
        const AAMPL_CONTRACT = '0x1e6bb68acec8fefbd87d192be09bb274170a0548';
        const input = document.querySelector<HTMLInputElement>('#add-token-contract');
        setInputValue(input!, AAMPL_CONTRACT);
        await submitForm(document);
        expect(document.body.textContent).toContain('Checking…');
        await act(async () => {
          await vi.advanceTimersByTimeAsync(ADD_TOKEN_SEARCH_TIMEOUT_MS);
        });
        const alert = document.querySelector('[role="alert"]');
        expect(alert?.textContent).toContain(
          'Search is unavailable right now — check your connection and try again shortly.',
        );
        expect(document.body.textContent).not.toContain('Checking…');
      } finally {
        await mounted.cleanup();
      }
    } finally {
      vi.useRealTimers();
    }
  });
});
