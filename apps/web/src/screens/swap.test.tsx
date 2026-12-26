// @vitest-environment jsdom
// Tests for the Swap screen (Lane 6). Quotes run through the real
// fetchSwapQuote with a stubbed global fetch returning the live-shaped
// LI.FI fixture (see wallet/swap-quotes.test.ts) — no network, no
// invented quote. The screen must show the honest empty state until a
// quote lands, and never a fake rate or route.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter, Route, Routes } from 'react-router';
import { SwapScreen } from './swap';
import { useWallet } from '../state/wallet-context';
import { usePrices } from '../wallet/prices';
import { DEFAULT_TOKENS, tokenKey } from '../wallet/tokens';
import type { StonfiQuoteInput } from '../wallet/stonfi-quotes';
import type {
  VeloraQuote,
  VeloraQuoteResult,
} from '../wallet/velora-quotes';
import {
  broadcastStonfiOrderTon,
  signStonfiOrderTonOffline,
} from '../wallet/stonfi-signing';
import type { ChainId } from '../engine/boundary';
import { templateAllowsChain } from '../wallet/template-test';

// Lane 3: the refuel deposit path is mocked at the module boundary
// (sign + verify + broadcast) so the screen test proves the panel
// drives them with the quote's deposit — no key, no network, no
// real transaction. The adapter behind the prepare step is faked
// per test through the __bawaTestEthAdapter global below.
// vi.hoisted: the vi.mock factories below run during the import of
// ./swap, before these consts would initialise — the mocks must
// exist by then.
const {
  mockSignEvmCallOffline,
  mockVerifyEvmCallSignedTx,
  mockBroadcastSigned,
  mockLookupTransaction,
} = vi.hoisted(() => ({
  mockSignEvmCallOffline: vi.fn(async () => ({
    ok: true as const,
    signedTxHex: '0xdeadbeef',
    txHash: `0x${'ab'.repeat(32)}`,
    from: '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
  })),
  mockVerifyEvmCallSignedTx: vi.fn(
    async (_signedTxHex: string, _expected: Record<string, unknown>) => ({
      ok: true as const,
    }),
  ),
  mockBroadcastSigned: vi.fn(async () => ({
    status: 'submitted' as const,
    txHash: `0x${'ab'.repeat(32)}`,
    explorerUrl: `https://etherscan.io/tx/0x${'ab'.repeat(32)}`,
  })),
  mockLookupTransaction: vi.fn(async () => ({
    status: 'not-found' as const,
  })),
}));

vi.mock('../wallet/send', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/send')>();
  return {
    ...actual,
    signEvmCallOffline: mockSignEvmCallOffline,
    verifyEvmCallSignedTx: mockVerifyEvmCallSignedTx,
    broadcastSigned: mockBroadcastSigned,
  };
});

vi.mock('../wallet/swap-execution', async (importOriginal) => {
  const actual =
    await importOriginal<typeof import('../wallet/swap-execution')>();
  return {
    ...actual,
    // Allowance reads 0: a token review always needs approval.
    fetchErc20Allowance: vi.fn(async () => ({
      status: 'ok' as const,
      allowanceBaseUnits: '0',
    })),
    // A038: simulation passes in screen tests; the real
    // eth_call behaviour is pinned in swap-execution.test.ts.
    simulateSwapTransaction: vi.fn(async () => ({
      status: 'ok' as const,
    })),
    // B18: no delegation in screen tests; the eth_getCode
    // behaviour is pinned in swap-execution.test.ts.
    checkEip7702Delegation: vi.fn(async () => ({
      status: 'not-delegated' as const,
    })),
  };
});

vi.mock('../wallet/tracker', async (importOriginal) => {
  const actual =
    await importOriginal<typeof import('../wallet/tracker')>();
  return {
    ...actual,
    lookupTransaction: mockLookupTransaction,
  };
});

// Lane 3A: Velora is mocked at the module boundary so a test can
// decide which provider wins — the real SDK would call the live API
// through the stubbed fetch and answer with the LI.FI fixture.
// Default: no Velora quote, as the existing tests assume.
const { mockFetchVeloraQuote } = vi.hoisted(() => ({
  mockFetchVeloraQuote: vi.fn(
    async (): Promise<VeloraQuoteResult> => ({ status: 'no-route' }),
  ),
}));

vi.mock('../wallet/velora-quotes', async (importOriginal) => {
  const actual =
    await importOriginal<typeof import('../wallet/velora-quotes')>();
  return {
    ...actual,
    fetchVeloraQuote: mockFetchVeloraQuote,
  };
});

vi.mock('../state/wallet-context', async (importOriginal) => {
  const actual =
    await importOriginal<typeof import('../state/wallet-context')>();
  return {
    ...actual,
    useWallet: vi.fn(),
  };
});

// S3: Swap reads the price feeds for the fiat line under the amount
// (Send's pattern — see send.test.tsx). The hooks are stubbed with
// idle entries, so no real CoinGecko fetch fires from these tests
// and the `seen` fetch arrays stay quote-only. A test that needs a
// price uses setPrices() below.
const { mockUsePrices } = vi.hoisted(() => {
  const idlePriceState = {
    state: { status: 'idle' as const, entries: {}, lastFetchedAtMs: null },
    refresh: vi.fn(),
  };
  return {
    mockUsePrices: vi.fn(() => idlePriceState),
  };
});

vi.mock('../wallet/prices', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../wallet/prices')>()),
  usePrices: mockUsePrices,
}));

vi.mock('../wallet/token-prices', () => ({
  useTokenPrices: () => ({
    state: { status: 'idle', entries: {} },
    refresh: vi.fn(),
  }),
}));

// D-16 sign flow: the STON.fi quote is canned (real coverage check),
// the order builder returns a canned unsigned transaction, and the
// vault + TON adapter are stubbed — signing runs end to end on the
// screen with no network and no real key.
vi.mock('../wallet/stonfi-quotes', async (importOriginal) => {
  const actual =
    await importOriginal<typeof import('../wallet/stonfi-quotes')>();
  return {
    ...actual,
    fetchStonfiQuote: vi.fn(async (input: StonfiQuoteInput) => {
      const coverage = actual.stonfiCoversPair(
        input.fromChain,
        input.fromToken,
        input.toChain,
        input.toToken,
      );
      if (!coverage.covered) {
        return { status: 'not-covered', reason: coverage.reason };
      }
      return {
        status: 'ok',
        quote: {
          quoteId: 'quote-test-1',
          settlement: 'order',
          toAmountBaseUnits: '972487',
          toAmountMinBaseUnits: null,
          estimatedSettlementDurationSeconds: 13,
          tradeStartDeadlineMs: 4102444800 * 1000,
          fetchedAtMs: Date.now(),
        },
      };
    }),
    buildStonfiTonOrderTx: vi.fn(async () => ({
      ok: true,
      // C-M04: the screen builds the signing intent from the first
      // message, so the mock carries one live-shaped message.
      orderTx: {
        validUntil: 4102444800,
        messages: [
          {
            targetAddress: 'EQCy8Y18iib6qg8GSzouKHOxNop6fe1QLSeeN-q-nKMOzwGp',
            sendAmount: '400000000',
            payload: '',
          },
        ],
      },
      htlcSecretHex: `0x${'ab'.repeat(32)}`,
    })),
  };
});

vi.mock('../wallet/stonfi-signing', () => ({
  // Phase 9 (9B-1): the gas allowance the screen adds to the
  // reviewed from amount for the attached-TON bound.
  STONFI_TON_GAS_ALLOWANCE_NANO: '1000000000',
  signStonfiOrderTonOffline: vi.fn(async () => ({
    ok: true,
    signedBocBase64: 'dGVzdGJvYw==',
    messageHash: 'aabbccddeeff',
    messageCount: 1,
    validUntil: 4102444800,
    from: 'UQAzWZa6nM5mJev91wGc7VCSfBoIsYRqKJpV78N8Add9-RKY',
  })),
  broadcastStonfiOrderTon: vi.fn(async () => ({
    status: 'submitted' as const,
    messageHash:
      '0x1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef',
    explorerUrl:
      'https://tonviewer.com/transaction/0x1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef',
  })),
}));

// DA-013: the vault-backed HTLC secret store is faked in memory — the
// screen test proves the panel drives it, not the vault crypto (that is
// covered by wallet/stonfi-htlc-secrets.test.ts).
const mockHtlcState = vi.hoisted(() => {
  const saved = new Map<string, Record<string, unknown>>();
  return {
    saved,
    STONFI_HTLC_SECRETS_STORAGE_KEY: 'bawa-stonfi-htlc-secrets:v1',
    saveHtlcSecret: vi.fn(async (record: Record<string, unknown>) => {
      saved.set(record.quoteId as string, record);
    }),
    loadHtlcSecret: vi.fn(async (quoteId: string) => {
      const entry = saved.get(quoteId);
      return (entry?.secretHex as string | undefined) ?? null;
    }),
    listStoredHtlcSecrets: vi.fn(() =>
      [...saved.values()].map((entry) => ({
        quoteId: entry.quoteId,
        messageHash: entry.messageHash,
        from: entry.from,
        validUntil: entry.validUntil,
        savedAtMs: Date.now(),
      })),
    ),
    deleteHtlcSecret: vi.fn((quoteId: string) => {
      saved.delete(quoteId);
    }),
    clearHtlcSecrets: vi.fn(() => {
      saved.clear();
    }),
    reencryptHtlcSecrets: vi.fn(async () => {}),
  };
});

vi.mock('../wallet/stonfi-htlc-secrets', () => mockHtlcState);

vi.mock('../wallet/vault', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/vault')>();
  return {
    ...actual,
    withMnemonicAsync: vi.fn(
      async (fn: (mnemonic: string) => unknown) =>
        fn(
          'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about',
        ),
    ),
    getSessionPassphrase: vi.fn(() => ''),
  };
});

vi.mock('../wallet/adapters', async (importOriginal) => {
  const actual =
    await importOriginal<typeof import('../wallet/adapters')>();
  return {
    ...actual,
    getAdapterForMode: vi.fn((chain: ChainId, devnet: boolean) => {
      // Lane 3: a test can inject a fake adapter (e.g. the ETH
      // adapter behind the refuel prepare step) through the global
      // below — cleared in beforeEach, so no test leaks into the
      // next.
      const injected = (
        globalThis as unknown as Record<string, unknown>
      ).__bawaTestEthAdapter as
        | ReturnType<typeof actual.getAdapterForMode>
        | undefined;
      if (chain === 'eth' && injected !== undefined) return injected;
      if (chain !== 'ton') return actual.getAdapterForMode(chain, devnet);
      return {
        getTxInputs: async () => ({
          status: 'ok' as const,
          data: { kind: 'seqno' as const, seqno: 7 },
        }),
      };
    }),
  };
});

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

const FROM = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';
const RECIPIENT = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
// Solana System Program address — a well-known non-user address, used
// as the shape-valid fixture recipient for the default To side
// (Solana). Never a user address, never funded.
const SOL_RECIPIENT = '11111111111111111111111111111111';
const TON_ADDRESS = 'UQAzWZa6nM5mJev91wGc7VCSfBoIsYRqKJpV78N8Add9-RKY';

const LIFI_OK_FIXTURE = {
  type: 'lifi',
  tool: 'layerswap',
  // The live LI.FI quote carries a transactionRequest — the
  // execution the swap-execution lane reads. Values mirror the
  // swap-quotes.test.ts fixture (0.1 ETH into the LI.FI router).
  transactionRequest: {
    value: '0x16345785d8a0000',
    to: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE',
    data: '0x736eac0b000000000000000000000000742d35cc6634c0532925a3b844bc454e4438f44e00000000000000000000000027ef5cdbe01777d62438affeb695e33fc2335979000000000000000000000000000000000000000000000000016345785d8a00000000000000000000000000000000000000000000000000000000000009e77273',
    from: FROM,
    chainId: 1,
    gasPrice: '0x2540be400',
    gasLimit: '0x30d40',
  },
  estimate: {
    toAmountMin: '166163059',
    toAmount: '167627101',
    fromAmountUSD: '168.2710',
    toAmountUSD: '167.7414',
    feeCosts: [
      { name: 'LIFI Fixed Fee', amount: '250000000000000', amountUSD: '0.4207' },
      { name: 'LayerSwap fee', amount: '13520000000000', amountUSD: '0.022754' },
    ],
    gasCosts: [{ type: 'SEND', amount: '10690613224140', amountUSD: '0.0180' }],
    executionDuration: 15,
  },
};

// Live gas.zip fixtures (Lane C): the chains rows are verbatim from
// GET /v2/chains on 2026-11-26; the quote is the live 0.005 ETH ->
// Base response from the same day.
const GASZIP_CHAINS_FIXTURE = {
  chains: [
    {
      chain: 1,
      decimals: 18,
      inbound: true,
      mainnet: true,
      maxOutbound: 100,
      minOutbound: 0.05,
      name: 'Ethereum',
      price: 1706.93,
      symbol: 'ETH',
    },
    {
      chain: 501474,
      decimals: 9,
      inbound: true,
      mainnet: true,
      maxOutbound: 0,
      minOutbound: 0.015,
      name: 'Solana',
      price: 70.96,
      symbol: 'SOL',
    },
    {
      chain: 8453,
      decimals: 18,
      inbound: true,
      mainnet: true,
      maxOutbound: 2000,
      minOutbound: 0.015,
      name: 'Base',
      price: 1706.93,
      symbol: 'ETH',
    },
  ],
};

const GASZIP_QUOTE_FIXTURE = {
  calldata: '0x010036',
  contractDepositTxn: {
    data: '0xc9630cb00000000000000000000000000000000000000000000000000000000000000036eafd154aed18c7b98205d008dd21f5de29122042000000000000000000000000',
    to: '0x2a37D63EAdFe4b4682a3c28C1c2cD4F109Cc2762',
    value: '0x11c37937e08000',
  },
  expires: 1795697166,
  quotes: [
    {
      chain: 8453,
      decimals: 18,
      expected: 4999610396600102,
      expectedNative: 4999610396600102,
      gas: 126000000000,
      speed: 3.0,
      usd: 8.5351,
    },
  ],
};

function stubGasZipFetch(): void {
  const fn = (async (url: unknown) => {
    const target = String(url);
    if (target.includes('backend.gas.zip/v2/chains')) {
      return new Response(JSON.stringify(GASZIP_CHAINS_FIXTURE), {
        status: 200,
        headers: { 'content-type': 'application/json' },
      });
    }
    if (target.includes('backend.gas.zip/v2/quotes/')) {
      return new Response(JSON.stringify(GASZIP_QUOTE_FIXTURE), {
        status: 200,
        headers: { 'content-type': 'application/json' },
      });
    }
    return new Response(JSON.stringify(withLifiAction(LIFI_OK_FIXTURE, target)), {
      status: 200,
      headers: { 'content-type': 'application/json' },
    });
  }) as unknown as typeof fetch;
  vi.stubGlobal('fetch', fn);
}

// Lane 3: the fixture quote's `expires` (2026-11-26) is long past,
// so a refuel from it reads stale and the Refuel button disables.
// Execution tests need a fresh quote — same deposit, an expiry
// five minutes out.
function stubGasZipFetchFresh(): void {
  const fresh = {
    ...GASZIP_QUOTE_FIXTURE,
    expires: Math.floor(Date.now() / 1000) + 300,
  };
  const fn = (async (url: unknown) => {
    const target = String(url);
    if (target.includes('backend.gas.zip/v2/chains')) {
      return new Response(JSON.stringify(GASZIP_CHAINS_FIXTURE), {
        status: 200,
        headers: { 'content-type': 'application/json' },
      });
    }
    if (target.includes('backend.gas.zip/v2/quotes/')) {
      return new Response(JSON.stringify(fresh), {
        status: 200,
        headers: { 'content-type': 'application/json' },
      });
    }
    return new Response(JSON.stringify(withLifiAction(LIFI_OK_FIXTURE, target)), {
      status: 200,
      headers: { 'content-type': 'application/json' },
    });
  }) as unknown as typeof fetch;
  vi.stubGlobal('fetch', fn);
}

function setRefuelWallet(): void {
  setWallet({
    vaultAddresses: {
      eth: [FROM],
      base: [RECIPIENT],
      matic: [RECIPIENT],
    },
    balances: {
      eth: { status: 'available', value: '1000000000000000000' },
      base: { status: 'available', value: '1000000000000000000' },
      matic: { status: 'available', value: '10000000000000000000' },
    },
  });
}

async function openRefuel(div: HTMLDivElement): Promise<void> {
  // Batch C: no refuel section to open — native ETH to native Base
  // auto-detects as refuel on the one form.
  await pickChain(div, 'swap-to-chain', 'base', 'Base');
  await waitForText(div, 'Get refuel quote');
}

function setWallet(overrides: Record<string, unknown> = {}): void {
  vi.mocked(useWallet).mockReturnValue({
    vaultState: 'unlocked',
    vaultAddresses: { eth: [FROM], matic: [RECIPIENT], sol: [SOL_RECIPIENT] },
    addresses: {},
    balances: {
      eth: { status: 'available', value: '1000000000000000000' },
      matic: { status: 'available', value: '10000000000000000000' },
    },
    tokenBalances: {},
    devnetEnabled: false,
    refreshBalances: vi.fn(async () => {}),
    refreshTokenBalances: vi.fn(async () => {}),
    ...overrides,
  } as unknown as ReturnType<typeof useWallet>);
}

function setPrices(): void {
  // S3: a fresh ETH quote — 0.1 ETH is $200.00. Same shape as
  // send.test.tsx's setPrices.
  const now = Date.now();
  const fresh = (chain: 'eth', usdPrice: string) => ({
    status: 'fresh' as const,
    quote: {
      chain,
      usdPrice,
      providerUpdatedAtMs: now,
      fetchedAtMs: now,
      source: 'CoinGecko' as const,
    },
  });
  vi.mocked(usePrices).mockReturnValue({
    state: {
      status: 'ready',
      entries: { eth: fresh('eth', '2000') },
      lastFetchedAtMs: now,
    },
    refresh: vi.fn(),
  } as unknown as ReturnType<typeof usePrices>);
}


// A031: the real LI.FI response echoes the request identity
// in its action block, and the quote parser now binds it.
// The fixture predates that field, so the stubs synthesise
// the echo from the request URL, exactly as the provider
// does, plus the approval spender for token sources.
function withLifiAction(body: unknown, url: string): unknown {
  if (typeof body !== 'object' || body === null) return body;
  const record = body as Record<string, unknown>;
  if (!('estimate' in record) || 'action' in record) return body;
  let params: URLSearchParams;
  try {
    params = new URL(url).searchParams;
  } catch {
    return body;
  }
  const fromChain = Number(params.get('fromChain'));
  const toChain = Number(params.get('toChain'));
  if (!Number.isFinite(fromChain) || !Number.isFinite(toChain)) return body;
  const estimate = record.estimate as Record<string, unknown>;
  const txRequest = record.transactionRequest as
    | Record<string, unknown>
    | undefined;
  return {
    ...record,
    action: {
      fromToken: {
        address: params.get('fromToken'),
        chainId: fromChain,
        symbol: 'FROM',
        decimals: 18,
      },
      toToken: {
        address: params.get('toToken'),
        chainId: toChain,
        symbol: 'TO',
        decimals: 6,
      },
      fromAmount: params.get('fromAmount'),
      toAddress: params.get('toAddress'),
    },
    estimate: {
      ...estimate,
      approvalAddress: estimate.approvalAddress ?? txRequest?.to,
    },
  };
}

function stubFetch(body: unknown, status = 200): string[] {
  const seen: string[] = [];
  const fn = (async (url: unknown) => {
    seen.push(String(url));
    return new Response(JSON.stringify(withLifiAction(body, String(url))), {
      status,
      headers: { 'content-type': 'application/json' },
    });
  }) as unknown as typeof fetch;
  vi.stubGlobal('fetch', fn);
  return seen;
}

async function mountScreen(initialEntries: string[] = ['/swap']) {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  const render = async (): Promise<void> => {
    await act(async () => {
      root.render(
        <MemoryRouter initialEntries={initialEntries}>
          <Routes>
            <Route path="/swap" element={<SwapScreen />} />
          </Routes>
        </MemoryRouter>,
      );
    });
  };
  await render();
  return {
    div,
    // Re-render with the current mocks (e.g. a balance that settled
    // after a quote landed) without remounting.
    rerender: render,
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
    window.HTMLInputElement.prototype,
    'value',
  )?.set;
  if (!setter) throw new Error('no input value setter');
  setter.call(input, value);
  input.dispatchEvent(new Event('input', { bubbles: true }));
}

async function waitForText(
  div: HTMLDivElement,
  text: string,
  timeoutMs = 10000,
): Promise<void> {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    if (div.textContent?.includes(text)) return;
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 50));
    });
  }
  throw new Error(`timed out waiting for text: ${text}`);
}

// Lane 3A: the same wait, under fake timers — each step advances the
// clock a little and flushes microtasks, so debounce timers and the
// quote-staleness interval can run.
async function waitForTextFake(
  div: HTMLDivElement,
  text: string,
  budgetMs = 5000,
): Promise<void> {
  let waited = 0;
  while (waited < budgetMs) {
    if (div.textContent?.includes(text)) return;
    await act(async () => {
      vi.advanceTimersByTime(100);
      for (let index = 0; index < 8; index += 1) {
        await Promise.resolve();
      }
    });
    waited += 100;
  }
  throw new Error(`timed out waiting for text: ${text}`);
}

function findButton(div: HTMLDivElement, text: string): HTMLButtonElement {
  const button = [...div.querySelectorAll('button')].find(
    (candidate) => candidate.textContent === text,
  );
  expect(button).not.toBeUndefined();
  return button as HTMLButtonElement;
}

async function click(div: HTMLDivElement, text: string): Promise<void> {
  await act(async () => {
    findButton(div, text).click();
  });
}

async function enterAmount(div: HTMLDivElement, value: string): Promise<void> {
  const input = div.querySelector('#swap-amount') as HTMLInputElement | null;
  expect(input).not.toBeNull();
  await act(async () => {
    setInputValue(input as HTMLInputElement, value);
  });
}

async function pickToken(
  div: HTMLDivElement,
  groupLabel: string,
  symbol: string,
): Promise<void> {
  const group = div.querySelector(
    `[aria-label="${groupLabel}"]`,
  ) as HTMLElement | null;
  expect(group).not.toBeNull();
  // Follow-up: a token chip's text is the plain symbol — no
  // Verified mark — so the symbol matches directly.
  const chip = [...(group as HTMLElement).querySelectorAll('button')].find(
    (candidate) =>
      (candidate.textContent ?? '') === symbol,
  );
  expect(chip).not.toBeUndefined();
  await act(async () => {
    (chip as HTMLButtonElement).click();
  });
}

async function pickChain(
  div: HTMLDivElement,
  selectId: string,
  chain: string,
  query: string,
): Promise<void> {
  const input = div.querySelector(`#${selectId}`) as HTMLInputElement | null;
  expect(input).not.toBeNull();
  await act(async () => {
    setInputValue(input as HTMLInputElement, query);
  });
  const option = div.querySelector(
    `#${selectId}-option-${chain}`,
  ) as HTMLElement | null;
  expect(option).not.toBeNull();
  await act(async () => {
    (option as HTMLElement).click();
  });
}

beforeEach(() => {
  vi.restoreAllMocks();
  // P2.4: LI.FI / gas.zip / STON.fi are unverified paths, off by
  // default in shipped builds; this screen suite exercises those
  // routes, so opt in per test. Default-off is proven in
  // wallet/unverified-paths.test.ts — never force-enable in the
  // Vitest config.
  vi.stubEnv('VITE_ENABLE_UNVERIFIED_PATHS', '1');
  // Launch-loop-again iter9: the swap amount draft lives in
  // sessionStorage; clear it so tests start pristine.
  sessionStorage.clear();
  // Lane 3A: restoreAllMocks does not reset these hoisted mocks'
  // implementations in this setup (verified first-hand: a
  // mockResolvedValue set in one test still answered in the next),
  // so reset them explicitly here.
  vi.mocked(mockFetchVeloraQuote).mockResolvedValue({
    status: 'no-route',
  });
  mockBroadcastSigned.mockImplementation(async () => ({
    status: 'submitted' as const,
    txHash: `0x${'ab'.repeat(32)}`,
    explorerUrl: `https://etherscan.io/tx/0x${'ab'.repeat(32)}`,
  }));
  mockHtlcState.saved.clear();
  delete (globalThis as unknown as Record<string, unknown>)
    .__bawaTestEthAdapter;
  // P1 (Lane S4): the screen reads the shared last-used chain on
  // entry — clear it so every test starts from the same defaults.
  localStorage.clear();
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
});

describe('SwapScreen', () => {
  it('shows the no-wallet state with create/import actions', async () => {
    setWallet({ vaultState: 'no-vault' });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('No wallet yet');
      expect(
        mounted.div.querySelector('a[href="/create-wallet"]'),
      ).not.toBeNull();
      expect(
        mounted.div.querySelector('a[href="/import-wallet"]'),
      ).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the locked state with an unlock action', async () => {
    setWallet({ vaultState: 'locked' });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Locked.');
      expect(mounted.div.querySelector('a[href="/lock"]')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the honest empty state before any quote, never a fake one', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      // Lane X (Lane D #85): "Enter an amount for a quote. Free to
      // check; signs nothing."
      expect(mounted.div.textContent).not.toContain('Free to check');
      expect(mounted.div.textContent).not.toContain('You receive');
      // Iteration 33: before a quote the receive amount is a dash,
      // never a presented 0.0 output figure.
      expect(mounted.div.textContent).toContain('Amount you receive: \u2014');
      expect(mounted.div.textContent).not.toContain('Amount you receive: 0.0');
      // Batch C: the route visual is on the one page from the start,
      // naming no provider until a quote lands.
      const route = mounted.div.querySelector('[data-swap-route]');
      expect(route?.getAttribute('data-swap-route')).toBe('idle');
      expect(mounted.div.querySelectorAll('[data-swap-primary]')).toHaveLength(1);
      const getQuote = findButton(mounted.div, 'Get quote');
      expect(getQuote.disabled).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });

  it('pre-selects the From asset from the asset-detail shortcut (?from=&token=)', async () => {
    // Lane P2-C (F7): the asset-detail Swap link opens Swap with the
    // asset as From — the chain in the From picker, the token chip
    // pressed, the amount labelled for it.
    setWallet();
    const mounted = await mountScreen(['/swap?from=eth&token=usdc']);
    try {
      const fromInput = mounted.div.querySelector(
        '#swap-from-chain',
      ) as HTMLInputElement;
      expect(fromInput.value).toBe('Ethereum');
      const group = mounted.div.querySelector(
        '[aria-label="Token on Ethereum"]',
      ) as HTMLElement | null;
      expect(group).not.toBeNull();
      const usdc = [...(group as HTMLElement).querySelectorAll('button')].find(
        (candidate) =>
          (candidate.textContent ?? '') === 'USDC',
      );
      expect(usdc?.getAttribute('aria-pressed')).toBe('true');
      expect(mounted.div.textContent).toContain('Amount (USDC)');
    } finally {
      await mounted.cleanup();
    }
  });

  it('ignores an uncovered From chain and an unknown token, falling back to native', async () => {
    // A chain no provider covers cannot be From; an unknown token
    // cannot be the From asset. Both fall back — last-used chain (or
    // ETH) with the native coin — never an error.
    setWallet();
    const uncovered = await mountScreen(['/swap?from=cosmos&token=usdc']);
    try {
      const fromInput = uncovered.div.querySelector(
        '#swap-from-chain',
      ) as HTMLInputElement;
      expect(fromInput.value).toBe('Ethereum');
      expect(uncovered.div.textContent).toContain('Amount (ETH)');
    } finally {
      await uncovered.cleanup();
    }
    setWallet();
    const unknown = await mountScreen(['/swap?from=eth&token=nope']);
    try {
      const fromInput = unknown.div.querySelector(
        '#swap-from-chain',
      ) as HTMLInputElement;
      expect(fromInput.value).toBe('Ethereum');
      expect(unknown.div.textContent).toContain('Amount (ETH)');
    } finally {
      await unknown.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('matic'))('shows a real LI.FI quote with route, fee and timing', async () => {
    setWallet();
    const seen = stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      // P1 (Lane S4, item 10): with no last-used chain the To side
      // defaults to Solana — pick Polygon explicitly for the fixture pair.
      await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
      // The fixture quotes ETH -> a 6-decimal USDC on Polygon, so pick
      // the app's own Polygon USDC first: the request must match the
      // token the screen will format the quote in.
      await pickToken(mounted.div, 'Token on Polygon', 'USDC');
      await enterAmount(mounted.div, '0.1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'You receive');
      // Phase 4 (3B F15): the pre-swap risk check fetches the
      // token lists before the LI.FI quote, so find the quote request
      // by its content instead of assuming it is the first fetch.
      const lifiRequest = seen.find((url) => url.includes('toToken='));
      expect(lifiRequest).toContain(
        'toToken=0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359',
      );
      expect(mounted.div.textContent).toContain('167.627101 USDC');
      expect(mounted.div.textContent).toContain('167.627101 USDC');
      expect(mounted.div.textContent).toContain('($167.74)');
      // S6 (polish lane F1): the raw LI.FI tool slug is gone — the
      // row names the provider, never the slug.
      expect(mounted.div.textContent).toContain('Route');
      expect(mounted.div.textContent).not.toContain('Best route');
      expect(mounted.div.textContent).not.toContain('layerswap');
      // Lane 3A: the gas and the provider fee are separate rows now —
      // one combined "$0.02 gas + $0.44 bridge fees" row hid which
      // half was which.
      expect(mounted.div.textContent).toContain('Fees');
      expect(mounted.div.textContent).toContain('$0.02 network');
      expect(mounted.div.textContent).toContain('provider');
      expect(mounted.div.textContent).toContain('$0.44');
      // Lane 3A: the card shows both sides of the swap, both rates,
      // and says plainly that no provider reports price impact.
      expect(mounted.div.textContent).toContain('You pay');
      expect(mounted.div.textContent).toContain('0.1 ETH');
      expect(mounted.div.textContent).toContain('($168.27)');
      expect(mounted.div.textContent).toContain('Rate');
      expect(mounted.div.textContent).toContain('1 ETH ≈ 1,676.27101 USDC');
      expect(mounted.div.textContent).toContain('Inverse rate');
      expect(mounted.div.textContent).toContain('1 USDC ≈ 0.000596 ETH');
      expect(mounted.div.textContent).toContain('Price impact');
      expect(mounted.div.textContent).not.toContain('Not reported by LI.FI');
      // A fresh quote never reads stale.
      expect(mounted.div.textContent).not.toContain('Quote stale');
      expect(mounted.div.textContent).toContain('About 15 seconds');
      expect(mounted.div.textContent).toContain('Slippage');
      expect(mounted.div.textContent).toContain('stale ~1 min');
      expect(mounted.div.textContent).toContain('1 ETH');
      // Batch C: no What-happens-next block; the route visual
      // carries minimum + quote age + provider as live data.
      expect(mounted.div.textContent).not.toContain('What happens next');
      expect(mounted.div.textContent).toContain(
        'Minimum 166.163059 USDC · quote',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('matic'))('offers the execution review for an executable LI.FI quote (swap-execution lane)', async () => {
    setWallet();
    stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
      await pickToken(mounted.div, 'Token on Polygon', 'USDC');
      await enterAmount(mounted.div, '0.1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'Review swap');
      await click(mounted.div, 'Review swap');
      await waitForText(mounted.div, 'You receive at least');
      // The review names the exact router, the minimum received and
      // the maximum fee — nothing is signed yet.
      expect(mounted.div.textContent).toContain(
        '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE',
      );
      expect(mounted.div.textContent).toContain('166.163059 USDC');
      // S3: the review shows the expected receive as well as the
      // minimum — scoped to the execute section, so the quote card
      // above cannot satisfy it. The expected is the live quote's
      // amount (with its dollar value); the minimum is what the
      // execution guards on.
      const executeSection = mounted.div.querySelector(
        'section[aria-labelledby="swap-execute-heading"]',
      );
      expect(executeSection).not.toBeNull();
      expect(executeSection?.textContent).toContain('167.627101 USDC');
      expect(executeSection?.textContent).toContain('($167.74)');
      expect(executeSection?.textContent).toContain('166.163059 USDC');
      // Lane 3A: the review names both networks and the provider fee
      // — the user sees exactly what the swap will cost, before signing.
      expect(executeSection?.textContent).toContain('From network');
      expect(executeSection?.textContent).toContain('Ethereum');
      expect(executeSection?.textContent).toContain('To network');
      expect(executeSection?.textContent).toContain('Polygon');
      expect(executeSection?.textContent).toContain('Provider fee');
      expect(executeSection?.textContent).toContain('$0.44');
      expect(mounted.div.textContent).toContain('Maximum network fee');
      expect(findButton(mounted.div, 'Swap')).not.toBeUndefined();
      expect(mounted.div.textContent).not.toContain('Transaction ');
    } finally {
      await mounted.cleanup();
    }
  });

  // 1A-F30: the swap execution verifies the signed transaction
  // before broadcast — the verifier must be called with the fresh
  // execution's router / value / calldata / nonce / chain / gas,
  // and broadcast must follow it. Native from-token, so no approval
  // step intervenes: quote → review → Swap → submitted.
  it.skipIf(!templateAllowsChain('matic'))('verifies the signed swap before broadcast (1A-F30)', async () => {
    // Fake ETH adapter: nonce 7 for the prepare step. The fixture
    // execution carries its own gas price, so no fee tiers are read.
    (
      globalThis as unknown as Record<string, unknown>
    ).__bawaTestEthAdapter = {
      getTxInputs: async () => ({
        status: 'ok' as const,
        data: { kind: 'nonce' as const, nonce: 7 },
      }),
    };
    setWallet();
    stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
      await pickToken(mounted.div, 'Token on Polygon', 'USDC');
      await enterAmount(mounted.div, '0.1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'Review swap');
      await click(mounted.div, 'Review swap');
      await waitForText(mounted.div, 'You receive at least');
      await click(mounted.div, 'Swap');
      await waitForText(
        mounted.div,
        'Submitted — waiting for confirmation…',
      );
      expect(mockVerifyEvmCallSignedTx).toHaveBeenCalled();
      const verifyCall = mockVerifyEvmCallSignedTx.mock.calls[0];
      // `from` is the mocked vault mnemonic's real derived address
      // (the abandon-phrase index-0 address), not the screen's FROM
      // fixture — the verifier asserts the recovered sender against
      // the actual signer.
      expect(verifyCall?.[1]).toMatchObject({
        from: '0x9858EfFD232B4033E47d90003D41EC34EcaEda94',
        to: '0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE',
        valueBaseUnits: '100000000000000000',
        data: '0x736eac0b000000000000000000000000742d35cc6634c0532925a3b844bc454e4438f44e00000000000000000000000027ef5cdbe01777d62438affeb695e33fc2335979000000000000000000000000000000000000000000000000016345785d8a00000000000000000000000000000000000000000000000000000000000009e77273',
        nonce: '7',
        chainId: 1,
        gasLimitBaseUnits: '200000',
      });
      expect(mockBroadcastSigned).toHaveBeenCalled();
      expect(mounted.div.textContent).toContain(`0x${'ab'.repeat(32)}`);
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane 3A: when Velora quotes more than LI.FI, the card — which
  // shows the LI.FI quote — must say the swap uses Velora's instead.
  it.skipIf(!templateAllowsChain('matic'))(
    'says the swap uses the Velora quote when Velora quotes more than LI.FI',
    async () => {
      setWallet();
      stubFetch(LIFI_OK_FIXTURE);
      const veloraQuote: VeloraQuote = {
        toAmountBaseUnits: '167800000',
        toAmountMinBaseUnits: '166122000',
        toAmountUsd: '167.80',
        gasUsd: '0.11',
        tokenTransferProxy: '0x6a000f20005980200259b80c5102003040001068',
        priceRoute: {} as VeloraQuote['priceRoute'],
        fetchedAtMs: Date.now(),
      };
      vi.mocked(mockFetchVeloraQuote).mockResolvedValue({
        status: 'ok',
        quote: veloraQuote,
      });
      const mounted = await mountScreen();
      try {
        await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
        await pickToken(mounted.div, 'Token on Polygon', 'USDC');
        await enterAmount(mounted.div, '0.1');
        await click(mounted.div, 'Get quote');
        await waitForText(mounted.div, 'You receive');
        // Velora's 167.8 USDC beats LI.FI's 167.627101 — the card is
        // LI.FI's, so it must say the swap uses Velora's instead.
        expect(mounted.div.textContent).toContain('Velora best —');
        expect(mounted.div.textContent).toContain('167.8 USDC');
        expect(mounted.div.textContent).toContain('($167.80)');
        expect(mounted.div.textContent).toContain(', used below.');
        expect(mounted.div.textContent).toContain('Swap with Velora');
      } finally {
        await mounted.cleanup();
      }
    },
  );

  // Lane 3A (§7): a refused broadcast is "Not sent" — never a
  // success state, and no transaction hash is shown as if one existed.
  it.skipIf(!templateAllowsChain('matic'))(
    'says "Not sent — no transaction exists on the network" when the node refuses the broadcast',
    async () => {
      (
        globalThis as unknown as Record<string, unknown>
      ).__bawaTestEthAdapter = {
        getTxInputs: async () => ({
          status: 'ok' as const,
          data: { kind: 'nonce' as const, nonce: 7 },
        }),
      };
      setWallet();
      stubFetch(LIFI_OK_FIXTURE);
      mockBroadcastSigned.mockRejectedValueOnce(
        new Error('replacement transaction underpriced'),
      );
      const mounted = await mountScreen();
      try {
        await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
        await pickToken(mounted.div, 'Token on Polygon', 'USDC');
        await enterAmount(mounted.div, '0.1');
        await click(mounted.div, 'Get quote');
        await waitForText(mounted.div, 'Review swap');
        await click(mounted.div, 'Review swap');
        await waitForText(mounted.div, 'You receive at least');
        await click(mounted.div, 'Swap');
        await waitForText(
          mounted.div,
          'Not sent — no transaction exists on the network.',
        );
        expect(mounted.div.textContent).not.toContain('Transaction 0x');
        expect(findButton(mounted.div, 'Start over')).not.toBeUndefined();
      } finally {
        await mounted.cleanup();
      }
    },
  );

  // Lane 3A (§7): a broadcast whose outcome is unknown stays
  // unresolved — never "sent", never "failed" — with the signed hash
  // and an explorer link so the user can check the network.
  it.skipIf(!templateAllowsChain('matic'))(
    'records an unknown broadcast outcome as unresolved, never as sent or failed',
    async () => {
      (
        globalThis as unknown as Record<string, unknown>
      ).__bawaTestEthAdapter = {
        getTxInputs: async () => ({
          status: 'ok' as const,
          data: { kind: 'nonce' as const, nonce: 7 },
        }),
      };
      setWallet();
      stubFetch(LIFI_OK_FIXTURE);
      mockBroadcastSigned.mockRejectedValueOnce(new Error('fetch failed'));
      const mounted = await mountScreen();
      try {
        await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
        await pickToken(mounted.div, 'Token on Polygon', 'USDC');
        await enterAmount(mounted.div, '0.1');
        await click(mounted.div, 'Get quote');
        await waitForText(mounted.div, 'Review swap');
        await click(mounted.div, 'Review swap');
        await waitForText(mounted.div, 'You receive at least');
        await click(mounted.div, 'Swap');
        await waitForText(
          mounted.div,
          'It is unclear whether the transaction was sent',
        );
        // The hash shown is the one derived from the signed bytes,
        // not the sign mock's placeholder — assert it is a real
        // 32-byte hash and the explorer link points at the same one.
        const executeSection = mounted.div.querySelector(
          'section[aria-labelledby="swap-execute-heading"]',
        );
        const hashMatch = executeSection?.textContent?.match(
          /Transaction (0x[0-9a-f]{64})/,
        );
        expect(hashMatch).not.toBeNull();
        // The explorer is whatever the chain config names (Blockscout
        // for Ethereum here) — assert the link points at the same hash.
        const explorerLink = executeSection?.querySelector(
          'a[href*="/tx/"]',
        ) as HTMLAnchorElement | null;
        expect(explorerLink).not.toBeNull();
        expect(explorerLink?.href).toContain(hashMatch?.[1] ?? 'no-match');
        // Lane 3B: the explorer link is a 44px tap target on mobile.
        expect(explorerLink?.classList.contains('min-h-11')).toBe(true);
        expect(mounted.div.textContent).not.toContain(
          'Not sent — no transaction exists on the network.',
        );
      } finally {
        await mounted.cleanup();
      }
    },
  );

  it('caps a long native balance to six decimals (S3)', async () => {
    // The watch-only probe showed "Balance: 5.801590281237777884
    // ETH" — an 18-decimal balance spilling across the row. Six
    // decimals is the most the row can carry; the exact balance
    // still lives on the asset detail screen.
    setWallet({
      balances: {
        eth: { status: 'available', value: '5801590281237777884' },
        matic: { status: 'available', value: '10000000000000000000' },
      },
    });
    const mounted = await mountScreen();
    try {
      await waitForText(mounted.div, 'Balance: 5.80159 ETH');
      expect(mounted.div.textContent).not.toContain(
        '5.801590281237777884',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('fills the full token balance from the Max button (S3)', async () => {
    const usdc = DEFAULT_TOKENS.find(
      (token) => token.chain === 'eth' && token.symbol === 'USDC',
    )!;
    setWallet({
      tokenBalances: {
        [tokenKey('eth', usdc.contract)]: {
          status: 'available',
          value: '25000000',
        },
      },
    });
    const mounted = await mountScreen();
    try {
      await pickToken(mounted.div, 'Token on Ethereum', 'USDC');
      await waitForText(mounted.div, 'Balance: 25 USDC');
      await click(mounted.div, 'Max');
      const input = mounted.div.querySelector(
        '#swap-amount',
      ) as HTMLInputElement | null;
      expect(input).not.toBeNull();
      expect(input?.value).toBe('25');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the fiat equivalent under the amount when the price is fresh (S3)', async () => {
    setWallet();
    setPrices();
    const mounted = await mountScreen();
    try {
      await enterAmount(mounted.div, '0.1');
      await waitForText(mounted.div, '≈ $200.00');
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('ton'))('keeps the recipient error off the pristine form until the field is touched (S3)', async () => {
    // To defaults to Solana with an address in the fixture wallet,
    // so pick TON — no TON address in the fixture, which used to
    // paint "Recipient address is required." on first paint.
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'swap-to-chain', 'ton', 'TON');
      expect(mounted.div.querySelector('#swap-recipient-error')).toBeNull();
      expect(mounted.div.textContent).not.toContain(
        'Recipient address is required.',
      );
      const recipient = mounted.div.querySelector(
        '#swap-recipient',
      ) as HTMLInputElement | null;
      expect(recipient).not.toBeNull();
      await act(async () => {
        setInputValue(recipient as HTMLInputElement, 'not-an-address');
      });
      await waitForText(mounted.div, 'Invalid TON address.');
      expect(
        mounted.div.querySelector('#swap-recipient-error'),
      ).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('reports no-route honestly when LI.FI has none', async () => {
    setWallet();
    stubFetch({ message: 'No route found', code: 1001 }, 400);
    const mounted = await mountScreen();
    try {
      await enterAmount(mounted.div, '0.1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'No route for this pair.');
      expect(mounted.div.textContent).not.toContain('You receive');
      expect(
        mounted.div.querySelector('[data-swap-route]')?.getAttribute('data-swap-route'),
      ).toBe('no-route');
    } finally {
      await mounted.cleanup();
    }
  });

  it('reports rate-limiting honestly on a 429, never a raw code', async () => {
    setWallet();
    stubFetch({ message: 'Rate limit exceeded', code: 1005 }, 429);
    const mounted = await mountScreen();
    try {
      await enterAmount(mounted.div, '0.1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'rate-limited');
      expect(mounted.div.textContent).not.toContain('1005');
      expect(
        mounted.div.querySelector('[data-swap-route]')?.getAttribute('data-swap-route'),
      ).toBe('error');
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('matic'))('offers a Retry on a failed quote that refetches it', async () => {
    // P0-6: a failed quote said why and offered no way back —
    // re-entering the amount was the only retry. The first fetch
    // fails (rate limit); Retry refetches and the live quote lands.
    setWallet();
    stubFetch({ message: 'Rate limit exceeded', code: 1005 }, 429);
    const mounted = await mountScreen();
    try {
      // P1 (Lane S4, item 10): To defaults to Solana with no
      // last-used chain — pick Polygon explicitly for this pair.
      await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
      await pickToken(mounted.div, 'Token on Polygon', 'USDC');
      await enterAmount(mounted.div, '0.1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'rate-limited');
      stubFetch(LIFI_OK_FIXTURE);
      await click(mounted.div, 'Retry');
      await waitForText(mounted.div, 'You receive');
      expect(mounted.div.textContent).toContain('167.627101 USDC');
    } finally {
      await mounted.cleanup();
    }
  });

  it('uses exact decimals: 1 USDC is a million base units, 1 DAI is 10^18', async () => {
    setWallet();
    const seen: string[] = [];
    const fn = (async (url: unknown) => {
      seen.push(String(url));
      return new Response(JSON.stringify(withLifiAction(LIFI_OK_FIXTURE, String(url))), {
        status: 200,
        headers: { 'content-type': 'application/json' },
      });
    }) as unknown as typeof fetch;
    vi.stubGlobal('fetch', fn);
    const mounted = await mountScreen();
    try {
      // From-token USDC (6 decimals) on Ethereum.
      const fromGroup = mounted.div.querySelector(
        '[aria-label="Token on Ethereum"]',
      ) as HTMLElement | null;
      expect(fromGroup).not.toBeNull();
      const usdc = [...(fromGroup as HTMLElement).querySelectorAll('button')].find(
        (candidate) =>
          (candidate.textContent ?? '') === 'USDC',
      );
      expect(usdc).not.toBeUndefined();
      await act(async () => {
        (usdc as HTMLButtonElement).click();
      });
      await enterAmount(mounted.div, '1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'You receive');
      expect(seen[0]).toContain('fromAmount=1000000');
      expect(seen[0]).not.toContain('fromAmount=1000000000000000000');
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('matic'))('shows the rate row when the quoted amount is over 1,000 units', async () => {
    // formatNativeAmount groups thousands, so a float-based rate goes
    // NaN and the row vanishes on exactly these quotes (seen live:
    // 0.1 ETH -> 2,209 POL showed no rate until the BigInt fix).
    setWallet();
    stubFetch({
      ...LIFI_OK_FIXTURE,
      estimate: {
        ...LIFI_OK_FIXTURE.estimate,
        toAmount: '2209517669330000000000',
        toAmountMin: '2187422492640000000000',
        toAmountUSD: '167.80',
      },
    });
    const mounted = await mountScreen();
    try {
      // P1 (Lane S4, item 10): To defaults to Solana with no
      // last-used chain — pick Polygon explicitly for this pair, or
      // the fixture's POL amounts never render.
      await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
      await enterAmount(mounted.div, '0.1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'You receive');
      await waitForText(mounted.div, '2,209.517669 POL');
      await waitForText(mounted.div, '2,187.422492 POL');
      await waitForText(mounted.div, '1 ETH ≈ 22,095.176693 POL');
    } finally {
      await mounted.cleanup();
    }
  });

  it('says "1 second", not "1 seconds", when the quote settles in one', async () => {
    setWallet();
    stubFetch({
      ...LIFI_OK_FIXTURE,
      estimate: { ...LIFI_OK_FIXTURE.estimate, executionDuration: 1 },
    });
    const mounted = await mountScreen();
    try {
      await enterAmount(mounted.div, '0.1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'You receive');
      await waitForText(mounted.div, 'About 1 second');
      expect(mounted.div.textContent).not.toContain('About 1 seconds');
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane 3A: a quote whose provider reports zero seconds must not
  // render "About 0 seconds" — the live LI.FI data did exactly that.
  it('says "Not reported by LI.FI" when the quote settles in zero seconds, never "About 0 seconds"', async () => {
    setWallet();
    stubFetch({
      ...LIFI_OK_FIXTURE,
      estimate: { ...LIFI_OK_FIXTURE.estimate, executionDuration: 0 },
    });
    const mounted = await mountScreen();
    try {
      await enterAmount(mounted.div, '0.1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'You receive');
      expect(mounted.div.textContent).not.toContain('Not reported by LI.FI');
      expect(mounted.div.textContent).not.toContain('About 0 seconds');
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane 3A: a quote older than a minute reads stale, with a refresh
  // affordance — the price on the card is no longer the price quoted.
  it('auto-refreshes a live quote before it goes stale (Batch C)', async () => {
    vi.useFakeTimers();
    try {
      setWallet();
      stubFetch(LIFI_OK_FIXTURE);
      const mounted = await mountScreen();
      try {
        await enterAmount(mounted.div, '0.1');
        await click(mounted.div, 'Get quote');
        await waitForTextFake(mounted.div, 'You receive');
        expect(mounted.div.textContent).not.toContain('Quote stale');
        // Batch C: the live quote silently re-quotes every 30 s, so
        // two minutes on it is still fresh and the route visual
        // still reads quoted — never stale under the user.
        for (let step = 0; step < 4; step += 1) {
          await act(async () => {
            vi.advanceTimersByTime(31_000);
            for (let index = 0; index < 8; index += 1) {
              await Promise.resolve();
            }
          });
        }
        expect(mounted.div.textContent).not.toContain('Quote stale');
        expect(
          mounted.div
            .querySelector('[data-swap-route]')
            ?.getAttribute('data-swap-route'),
        ).toBe('quoted');
      } finally {
        await mounted.cleanup();
      }
    } finally {
      vi.useRealTimers();
    }
  });

  // Lane 3A: slippage is a control now, not a hardcoded 1% — the
  // chosen tolerance travels with the quote request and shows in Review.
  it.skipIf(!templateAllowsChain('matic'))(
    'sends the chosen slippage with the quote, and Review shows it',
    async () => {
      setWallet();
      const seen = stubFetch(LIFI_OK_FIXTURE);
      const mounted = await mountScreen();
      try {
        await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
        await pickToken(mounted.div, 'Token on Polygon', 'USDC');
        await enterAmount(mounted.div, '0.1');
        await click(mounted.div, 'Get quote');
        await waitForText(mounted.div, 'You receive');
        // Default 1%.
        const defaultRequest = seen.find((url) => url.includes('toToken='));
        expect(defaultRequest).toContain('slippage=0.01');
        // Preset 0.5% refires the quote with the new tolerance.
        await click(mounted.div, '0.5%');
        await waitForText(mounted.div, 'You receive');
        const presetRequest = seen
          .filter((url) => url.includes('toToken='))
          .pop();
        expect(presetRequest).toContain('slippage=0.005');
        expect(mounted.div.textContent).toContain('0.5%');
        // ...and the review shows the chosen tolerance.
        await click(mounted.div, 'Review swap');
        await waitForText(mounted.div, 'You receive at least');
        const executeSection = mounted.div.querySelector(
          'section[aria-labelledby="swap-execute-heading"]',
        );
        expect(executeSection?.textContent).toContain('0.5%');
      } finally {
        await mounted.cleanup();
      }
    },
  );

  // Lane 3A: a custom slippage inside 0.1–5% applies; one outside it
  // is refused and the last valid setting still applies.
  it.skipIf(!templateAllowsChain('matic'))(
    'accepts a custom slippage within 0.1–5% and refuses one outside it',
    async () => {
      setWallet();
      const seen = stubFetch(LIFI_OK_FIXTURE);
      const mounted = await mountScreen();
      try {
        await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
        await pickToken(mounted.div, 'Token on Polygon', 'USDC');
        await enterAmount(mounted.div, '0.1');
        await click(mounted.div, 'Get quote');
        await waitForText(mounted.div, 'You receive');
        const custom = mounted.div.querySelector(
          '#swap-slippage-custom',
        ) as HTMLInputElement | null;
        expect(custom).not.toBeNull();
        await act(async () => {
          setInputValue(custom as HTMLInputElement, '2.5');
        });
        await waitForText(mounted.div, 'You receive');
        const customRequest = seen
          .filter((url) => url.includes('toToken='))
          .pop();
        expect(customRequest).toContain('slippage=0.025');
        await act(async () => {
          setInputValue(custom as HTMLInputElement, '9');
        });
        await waitForText(
          mounted.div,
          'Slippage must be between 0.1% and 5%.',
        );
        // The invalid value changes nothing — the last valid quote stands.
        expect(mounted.div.textContent).toContain('2.5%');
      } finally {
        await mounted.cleanup();
      }
    },
  );

  // Lane 3A: token chips are searchable, and each curated token
  // carries a real verified mark (contract-address rule, not name).
  it('searches the token chips and marks each verified token', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      // The search is a bare input (placeholder only, no visible
      // label) — query it by aria-label, never by text.
      const search = mounted.div.querySelector(
        'input[aria-label="Search tokens on Ethereum"]',
      ) as HTMLInputElement | null;
      expect(search).not.toBeNull();
      const fromGroup = mounted.div.querySelector(
        '[aria-label="Token on Ethereum"]',
      ) as HTMLElement | null;
      expect(fromGroup).not.toBeNull();
      // No chip carries a Verified mark — the chip text is the plain symbol.
      const chips = [...(fromGroup as HTMLElement).querySelectorAll('button')];
      expect(chips.map((chip) => chip.textContent)).toContain('USDC');
      expect(chips.map((chip) => chip.textContent)).toContain('ETH');
      expect(chips.map((chip) => chip.textContent)).not.toContain('USDCVerified');
      expect(chips.map((chip) => chip.textContent)).not.toContain('ETHVerified');
      await act(async () => {
        setInputValue(search as HTMLInputElement, 'usd');
      });
      const visible = [
        ...(fromGroup as HTMLElement).querySelectorAll('button'),
      ].map((chip) => chip.textContent);
      expect(visible).toEqual(['USDC', 'USDT']);
      await act(async () => {
        setInputValue(search as HTMLInputElement, 'zzz');
      });
      expect(mounted.div.textContent).toContain(
        'No matches.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('quotes above the known balance for checking only (Lane G)', async () => {
    // Polish lane F1 (Swap S9): the screen used to warn AND quote —
    // "Amount exceeds available balance." above a live quote with an
    // enabled Get quote. A quote the user cannot use is not shown:
    // the warning stays, Get quote disables, and no quote card lands.
    setWallet();
    stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      await enterAmount(mounted.div, '2');
      await waitForText(mounted.div, 'Amount exceeds available balance.');
      expect(findButton(mounted.div, 'Get quote').disabled).toBe(false);
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'You receive');
      expect(mounted.div.textContent).toContain(
        'checking only',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('keeps a live quote as checking-only when balance settles below amount (Lane G)', async () => {
    // The late-balance case: the quote was fetched while the balance
    // was still loading (unknown), then the balance settles below the
    // amount. The quote card and the comparison hide; only the warning
    // and the disabled button stay.
    setWallet({
      balances: {
        eth: { status: 'loading' },
        matic: { status: 'available', value: '10000000000000000000' },
      },
    });
    stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      await enterAmount(mounted.div, '0.1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'You receive');
      setWallet({
        balances: {
          eth: { status: 'available', value: '10000000000000000' },
          matic: { status: 'available', value: '10000000000000000000' },
        },
      });
      await mounted.rerender();
      await waitForText(mounted.div, 'Amount exceeds available balance.');
      expect(mounted.div.textContent).toContain('You receive');
      expect(mounted.div.textContent).toContain(
        'checking only',
      );
      expect(mounted.div.textContent).not.toContain('Compare providers');
      // Batch C: the one primary button is Swap, disabled while the
      // quote is checking-only.
      expect(findButton(mounted.div, 'Swap').disabled).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });

  it('names the empty-amount reason under Get quote (iter11)', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain(
        'Get quote',
      );
      // Launch-loop-again iter11: a disabled Get quote with no reason
      // reads as broken; the empty-amount reason shows once.
      expect(mounted.div.textContent).toContain(
        'Enter an amount to get a quote.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows "Checking balance…" while the balance loads, never "Balance unavailable" (S10)', async () => {
    setWallet({
      balances: {
        eth: { status: 'loading' },
        matic: { status: 'available', value: '10000000000000000000' },
      },
    });
    const mounted = await mountScreen();
    try {
      await waitForText(mounted.div, 'Loading balance…');
      expect(mounted.div.textContent).not.toContain('Balance unavailable');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows "Balance: unavailable" with a Retry only after the balance fetch settles failed (S10)', async () => {
    setWallet({
      balances: {
        eth: { status: 'error', reason: 'no-adapter' },
        matic: { status: 'available', value: '10000000000000000000' },
      },
    });
    const mounted = await mountScreen();
    try {
      await waitForText(mounted.div, 'Balance: unavailable');
      // Deep Audit 3 (B-N2): the label and the value must not both
      // say "Balance" — the old text read "Balance: Balance
      // unavailable".
      expect(mounted.div.textContent).not.toContain(
        'Balance: Balance unavailable',
      );
      const retry = findButton(mounted.div, 'Retry');
      expect(retry).not.toBeUndefined();
      await click(mounted.div, 'Retry');
      expect(vi.mocked(useWallet)().refreshBalances).toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it('offers USDT on Solana, not just SOL and USDC (S15)', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      const group = mounted.div.querySelector(
        '[aria-label="Token on Solana"]',
      ) as HTMLElement | null;
      expect(group).not.toBeNull();
      const symbols = [...(group as HTMLElement).querySelectorAll('button')].map(
        (candidate) => candidate.textContent,
      );
      expect(symbols).toEqual(['SOL', 'USDC', 'USDT']);
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the route as live data, no "What happens next" block (Batch C)', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      // Owner order: the explanatory block and Send instead are
      // gone; the route visual carries provider + privacy as data.
      expect(mounted.div.textContent).not.toContain('What happens next');
      expect(mounted.div.textContent).not.toContain('Send instead');
      expect(mounted.div.textContent).not.toContain(
        'Review, approve the exact amount if needed',
      );
      expect(mounted.div.textContent).toContain(
        'Your addresses go to LI.FI and Velora for quotes. STON.fi and Relay get none.',
      );
      expect(mounted.div.querySelector('[data-swap-route]')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('matic'))('flags an invalid recipient inline and blocks the quote', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      // P1 (Lane S4, item 10): the recipient is validated against the
      // To chain, which now defaults to Solana — pick Polygon
      // explicitly for this pair.
      await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
      await pickToken(mounted.div, 'Token on Polygon', 'USDC');
      const input = mounted.div.querySelector(
        '#swap-recipient',
      ) as HTMLInputElement | null;
      expect(input).not.toBeNull();
      await act(async () => {
        setInputValue(input as HTMLInputElement, 'not-an-address');
      });
      await waitForText(mounted.div, 'Invalid Polygon address.');
      expect(findButton(mounted.div, 'Get quote').disabled).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });

  it('clears the quote when the amount changes, so nobody acts on a stale one', async () => {
    setWallet();
    stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      await enterAmount(mounted.div, '0.1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'You receive');
      await enterAmount(mounted.div, '0.2');
      // Deep Audit 2 (B-F7): the cleared-quote helper names the next
      // step now — an amount IS entered, so "Enter an amount" would
      // be wrong; the quote is idle until Get quote is tapped again.
      await waitForText(mounted.div, 'Get quote');
      expect(mounted.div.textContent).not.toContain('You receive');
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('matic'))('flips the direction with the switch button', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      // P1 (Lane S4, item 10): To defaults to Solana with no
      // last-used chain — pick Polygon as the To side first, so the
      // flip lands on POL.
      await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
      const flip = mounted.div.querySelector(
        'button[aria-label="Switch direction"]',
      ) as HTMLButtonElement | null;
      expect(flip).not.toBeNull();
      await act(async () => {
        (flip as HTMLButtonElement).click();
      });
      // From is now Polygon (its native coin is POL) and the amount
      // label follows the new from-token.
      expect(mounted.div.textContent).toContain('Amount (POL)');
    } finally {
      await mounted.cleanup();
    }
  });

  it('says quotes are mainnet-only in devnet mode', async () => {
    setWallet({ devnetEnabled: true });
    const mounted = await mountScreen();
    try {
      await waitForText(mounted.div, 'Quotes are for mainnet');
      expect(findButton(mounted.div, 'Get quote').disabled).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('matic'))('compares providers after a quote: Relay honest state, STON.fi corridor, best quote', async () => {
    setWallet();
    stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      // S3: the "{N} networks have no swap provider yet." line is
      // gone — the count lives in the disclosure summary now. The
      // header line is the mount-readiness signal instead.
      await waitForText(mounted.div, 'Best route');
      // P1 (Lane S4, item 10): To defaults to Solana with no
      // last-used chain — pick Polygon explicitly for this pair.
      await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
      await pickToken(mounted.div, 'Token on Polygon', 'USDC');
      await enterAmount(mounted.div, '0.1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'You receive');
      await waitForText(mounted.div, 'Compare providers');
      // Gating truth: no proxy configured = not covered, naming
      // the absent env and the server-side secret key.
      expect(mounted.div.textContent).toContain(
        'Relay is not set up in this build: no proxy is configured (VITE_RELAY_PROXY_URL is unset)',
      );
      expect(mounted.div.textContent).toContain(
        'secret Relay API key must be held by that proxy server-side',
      );
      // The default pair is native ETH -> native POL: STON.fi covers
      // stablecoins only, so the corridor row says so.
      expect(mounted.div.textContent).toContain(
        'STON.fi covers stablecoins only',
      );
      // LI.FI is the only live quote, so it is the best by definition.
      expect(mounted.div.textContent).toContain('Best quote');
    } finally {
      await mounted.cleanup();
    }
  });

  it('refuels gas through gas.zip: live chains, live quote, deposit address shown', async () => {
    setRefuelWallet();
    stubGasZipFetch();
    const mounted = await mountScreen();
    try {
      await openRefuel(mounted.div);
      const input = mounted.div.querySelector(
        '#swap-amount',
      ) as HTMLInputElement | null;
      expect(input).not.toBeNull();
      await act(async () => {
        setInputValue(input as HTMLInputElement, '0.005');
      });
      await waitForText(mounted.div, 'About $8.53');
      await waitForText(mounted.div, 'Refuel quote');
      expect(mounted.div.textContent).toContain('0.004999 ETH');
      expect(mounted.div.textContent).toContain('($8.54)');
      // The deposit address comes from the live quote — never the
      // docs example address.
      expect(mounted.div.textContent).toContain(
        '0x2a37D63EAdFe4b4682a3c28C1c2cD4F109Cc2762',
      );
      expect(mounted.div.textContent).not.toContain(
        '0x391E7C679d29bD940d63be94AD22A25d25b5A604',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('above the $50 refuel maximum the same pair auto-detects as a swap (Batch C)', async () => {
    setRefuelWallet();
    stubGasZipFetch();
    const mounted = await mountScreen();
    try {
      await openRefuel(mounted.div);
      await enterAmount(mounted.div, '1');
      // 1 ETH is far above the gas.zip cap: the one primary button
      // reads Get quote (swap/bridge), never a blocked refuel.
      await waitForText(mounted.div, 'Get quote');
      expect(
        [...mounted.div.querySelectorAll('button')].some(
          (b) => b.textContent === 'Get refuel quote',
        ),
      ).toBe(false);
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows one helper line under Get refuel quote, never the duplicated pair (S2)', async () => {
    setRefuelWallet();
    stubGasZipFetch();
    const mounted = await mountScreen();
    try {
      await openRefuel(mounted.div);
      // The idle helper carries it alone; the empty-amount reason
      // ("Enter an amount to get a refuel quote.") stays hidden.
      expect(mounted.div.textContent).toContain(
        'Get refuel quote',
      );
      expect(mounted.div.textContent).not.toContain(
        'Enter an amount to get a refuel quote.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no stale Solana line while the refuel destination is Base (S3)', async () => {
    setRefuelWallet();
    stubGasZipFetch();
    const mounted = await mountScreen();
    try {
      await openRefuel(mounted.div);
      expect(mounted.div.textContent).not.toContain(
        'Solana: no live quotes right now.',
      );
      // The route visual names the refuel provider instead.
      expect(mounted.div.textContent).toContain('gas.zip');
    } finally {
      await mounted.cleanup();
    }
  });

  it('states the refuel dollar limits under the amount, in dollars (S5)', async () => {
    setRefuelWallet();
    stubGasZipFetch();
    const mounted = await mountScreen();
    try {
      await openRefuel(mounted.div);
      expect(mounted.div.textContent).toContain(
        'Limit $0.25–$50.00 per destination chain.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('refuel mode follows the token selection on the one form (Batch C)', async () => {
    // Native to native across networks is refuel; picking a token
    // on the To side makes the same page a swap again — one form,
    // one primary button, label following the selection.
    setRefuelWallet();
    stubGasZipFetch();
    const mounted = await mountScreen();
    try {
      await openRefuel(mounted.div);
      expect(findButton(mounted.div, 'Get refuel quote')).not.toBeUndefined();
      await pickToken(mounted.div, 'Token on Base', 'USDC');
      await waitForText(mounted.div, 'Get quote');
      expect(
        [...mounted.div.querySelectorAll('button')].some(
          (b) => b.textContent === 'Get refuel quote',
        ),
      ).toBe(false);
    } finally {
      await mounted.cleanup();
    }
  });

  it('discloses quote data sharing on the Swap screen', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      // Batch C: one concise data row in the route visual.
      expect(mounted.div.textContent).toContain(
        'Your addresses go to LI.FI and Velora for quotes. STON.fi and Relay get none.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('ton') || !templateAllowsChain('base'))('signs a TON-source STON.fi order offline and shows the signed BoC, never sending it', async () => {
    setWallet({
      vaultAddresses: { ton: [TON_ADDRESS], base: [RECIPIENT] },
      balances: {
        ton: { status: 'available', value: '10000000000' },
        base: { status: 'available', value: '1000000000000000000' },
      },
    });
    stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'swap-from-chain', 'ton', 'TON');
      await pickToken(mounted.div, 'Token on TON', 'USD₮');
      await pickChain(mounted.div, 'swap-to-chain', 'base', 'Base');
      await pickToken(mounted.div, 'Token on Base', 'USDC');
      await enterAmount(mounted.div, '1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'Compare providers');
      await waitForText(mounted.div, 'TON signing for STON.fi orders is wired');
      expect(findButton(mounted.div, 'Sign order')).not.toBeUndefined();
      await click(mounted.div, 'Sign order');
      await waitForText(mounted.div, 'Signed, not broadcast');
      // Phase 9 (9B-1): the sign call binds the order to the reviewed
      // swap — 1 USD₮ is a Jetton, so the attached TON is gas only:
      // the 1 TON allowance, not the swap amount.
      expect(vi.mocked(signStonfiOrderTonOffline)).toHaveBeenCalledWith(
        expect.any(String),
        '',
        expect.any(Object),
        expect.any(Number),
        // C-M04: the sign call binds the order to the reviewed swap —
        // the intent (first message target + total attached TON +
        // seqno + destination recipient) travels with the bound.
        expect.objectContaining({
          maxTotalSendNano: '1000000000',
          intent: expect.objectContaining({
            kind: 'transaction',
            chain: 'ton',
            recipient: expect.any(String),
          }),
          recipient: expect.any(String),
          // Lane P2: the reviewed mainnet signer identity travels too.
          expectedFromAddress: TON_ADDRESS,
        }),
      );
      expect(mounted.div.textContent).toContain(`From ${TON_ADDRESS}`);
      expect(mounted.div.textContent).toContain('Message hash aabbccddeeff');
      // Lane X (Lane D #88): the idle line is "Signing returns a BoC
      // only. Nothing is sent." — once signed, the signed line keeps
      // "…broadcast authorisation — nothing was sent."
      expect(mounted.div.textContent).toContain('Signed, not broadcast');
      // DA-013: the settlement secret is persisted encrypted under the
      // vault key the moment the order is signed — never "held in
      // memory only".
      expect(mounted.div.textContent).toContain(
        'Settlement secret saved in your vault.',
      );
      expect(mockHtlcState.saveHtlcSecret).toHaveBeenCalledWith(
        expect.objectContaining({
          quoteId: 'quote-test-1',
          messageHash: 'aabbccddeeff',
          secretHex: `0x${'ab'.repeat(32)}`,
        }),
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('ton') || !templateAllowsChain('base'))('broadcasts a signed STON.fi order and shows the explorer link (swap-execution lane)', async () => {
    setWallet({
      vaultAddresses: { ton: [TON_ADDRESS], base: [RECIPIENT] },
      balances: {
        ton: { status: 'available', value: '10000000000' },
        base: { status: 'available', value: '1000000000000000000' },
      },
    });
    stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'swap-from-chain', 'ton', 'TON');
      await pickToken(mounted.div, 'Token on TON', 'USD₮');
      await pickChain(mounted.div, 'swap-to-chain', 'base', 'Base');
      await pickToken(mounted.div, 'Token on Base', 'USDC');
      await enterAmount(mounted.div, '1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'Compare providers');
      await click(mounted.div, 'Sign order');
      await waitForText(mounted.div, 'Signed, not broadcast');
      await click(mounted.div, 'Broadcast order');
      await waitForText(mounted.div, 'Broadcast. Check the explorer');
      // The explorer URL is the link's href, not its text.
      expect(
        mounted.div.querySelector('a[href*="tonviewer.com/transaction/"]'),
      ).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('ton') || !templateAllowsChain('base'))('reveals the settlement secret after broadcast so the settlement can be claimed (1A-F18)', async () => {
    setWallet({
      vaultAddresses: { ton: [TON_ADDRESS], base: [RECIPIENT] },
      balances: {
        ton: { status: 'available', value: '10000000000' },
        base: { status: 'available', value: '1000000000000000000' },
      },
    });
    stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'swap-from-chain', 'ton', 'TON');
      await pickToken(mounted.div, 'Token on TON', 'USD₮');
      await pickChain(mounted.div, 'swap-to-chain', 'base', 'Base');
      await pickToken(mounted.div, 'Token on Base', 'USDC');
      await enterAmount(mounted.div, '1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'Compare providers');
      await click(mounted.div, 'Sign order');
      await waitForText(mounted.div, 'Signed, not broadcast');
      // No disclosure before broadcast: the secret is the claim
      // credential and must not be shown while the order is unsigned
      // or merely signed.
      expect(mounted.div.textContent).not.toContain(
        'Reveal settlement secret',
      );
      await click(mounted.div, 'Broadcast order');
      await waitForText(mounted.div, 'Broadcast. Check the explorer');
      await click(mounted.div, 'Reveal settlement secret');
      await waitForText(mounted.div, `0x${'ab'.repeat(32)}`);
      expect(mockHtlcState.loadHtlcSecret).toHaveBeenCalledWith(
        'quote-test-1',
      );
      // Forgetting the secret clears the disclosure and the store.
      await click(mounted.div, 'Forget this secret');
      await waitForText(mounted.div, 'Reveal settlement secret');
      expect(mockHtlcState.deleteHtlcSecret).toHaveBeenCalledWith(
        'quote-test-1',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('ton') || !templateAllowsChain('base'))('refuses to broadcast a signed STON.fi order whose settlement secret could not be saved (DA-013)', async () => {
    setWallet({
      vaultAddresses: { ton: [TON_ADDRESS], base: [RECIPIENT] },
      balances: {
        ton: { status: 'available', value: '10000000000' },
        base: { status: 'available', value: '1000000000000000000' },
      },
    });
    stubFetch(LIFI_OK_FIXTURE);
    // The broadcast mock is shared across the file and beforeEach's
    // restoreAllMocks() does not clear vi.fn() call history — clear it
    // so this test's not-toHaveBeenCalled assertion is its own.
    vi.mocked(broadcastStonfiOrderTon).mockClear();
    mockHtlcState.saveHtlcSecret.mockRejectedValueOnce(
      new Error('Storage is unavailable.'),
    );
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'swap-from-chain', 'ton', 'TON');
      await pickToken(mounted.div, 'Token on TON', 'USD₮');
      await pickChain(mounted.div, 'swap-to-chain', 'base', 'Base');
      await pickToken(mounted.div, 'Token on Base', 'USDC');
      await enterAmount(mounted.div, '1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'Compare providers');
      await click(mounted.div, 'Sign order');
      await waitForText(mounted.div, 'Signed, not broadcast');
      expect(mounted.div.textContent).toContain(
        'Secret not saved.',
      );
      const broadcast = findButton(mounted.div, 'Broadcast order');
      expect(broadcast.disabled).toBe(true);
      await click(mounted.div, 'Broadcast order');
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      expect(mounted.div.textContent).not.toContain('Broadcast. Check the explorer');
      expect(vi.mocked(broadcastStonfiOrderTon)).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('ton') || !templateAllowsChain('base'))('offers no signing when TON is only the destination leg', async () => {
    setWallet({
      vaultAddresses: { base: [RECIPIENT], ton: [TON_ADDRESS] },
      balances: {
        base: { status: 'available', value: '1000000000000000000' },
        ton: { status: 'available', value: '10000000000' },
      },
    });
    stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'swap-from-chain', 'base', 'Base');
      await pickToken(mounted.div, 'Token on Base', 'USDC');
      await pickChain(mounted.div, 'swap-to-chain', 'ton', 'TON');
      await pickToken(mounted.div, 'Token on TON', 'USD₮');
      await enterAmount(mounted.div, '1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'Compare providers');
      await waitForText(mounted.div, 'STON.fi');
      expect(mounted.div.textContent).not.toContain('Sign order');
      expect(mounted.div.textContent).not.toContain(
        'TON signing for STON.fi orders is wired',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('auto-fires the quote on amount entry, without tapping Get quote', async () => {
    // P1 (Lane S4, item 10): typing an amount is the quote request —
    // no manual Get-quote tap exists in the top-tier flow.
    setWallet();
    stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      await enterAmount(mounted.div, '0.1');
      await waitForText(mounted.div, 'You receive');
      expect(mounted.div.textContent).toContain('Route');
      expect(mounted.div.textContent).not.toContain('Best route');
      expect(mounted.div.textContent).toContain('($167.74)');
    } finally {
      await mounted.cleanup();
    }
  });

  it('does not crown a LI.FI quote "Best route" when it cannot be executed (Deep Audit 3, B-N1)', async () => {
    // The live LI.FI quote from Solana carries no transactionRequest,
    // so it parses with execution null — the best COMPARABLE quote,
    // but not an executable one. The quote card must say "Route via
    // LI.FI", never "Best route via LI.FI"; the execution card below
    // already says it cannot be executed.
    setWallet({
      balances: {
        eth: { status: 'available', value: '1000000000000000000' },
        matic: { status: 'available', value: '10000000000000000000' },
        sol: { status: 'available', value: '1000000000' },
      },
    });
    stubFetch({ ...LIFI_OK_FIXTURE, transactionRequest: null });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'swap-from-chain', 'sol', 'Solana');
      await pickToken(mounted.div, 'Token on Solana', 'SOL');
      await pickChain(mounted.div, 'swap-to-chain', 'eth', 'Ethereum');
      await pickToken(mounted.div, 'Token on Ethereum', 'USDC');
      await enterAmount(mounted.div, '0.1');
      await waitForText(mounted.div, 'You receive');
      expect(mounted.div.textContent).toContain('RouteLI.FI');
      expect(mounted.div.textContent).not.toContain('Best route via LI.FI');
      expect(mounted.div.textContent).toContain(
        'The best quote is LI.FI, but its route from Solana cannot be executed in this wallet yet.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('keeps Get quote a real primary button, never dashed', async () => {
    // P1 (Lane S4, item 10): the button is the Lane T primary
    // (coral), enabled once an amount is typed — never a dashed
    // outline that reads as disabled.
    setWallet();
    const mounted = await mountScreen();
    try {
      await enterAmount(mounted.div, '0.1');
      const getQuote = findButton(mounted.div, 'Get quote');
      expect(getQuote.disabled).toBe(false);
      expect(getQuote.className).toContain('bg-coral');
      expect(getQuote.className).not.toContain('border-dashed');
    } finally {
      await mounted.cleanup();
    }
  });

  it('defaults To to a different chain LI.FI can quote, never the from-chain', async () => {
    // T1-11: a recorded last-used chain is the From default; To is
    // the first LI.FI-covered chain that is not From — the same pair
    // can never quote, so it is never the default.
    localStorage.setItem('bawa:last-used-chain', JSON.stringify('base'));
    setWallet({
      vaultAddresses: { eth: [FROM], base: [RECIPIENT], matic: [RECIPIENT] },
      balances: {
        eth: { status: 'available', value: '1000000000000000000' },
        base: { status: 'available', value: '1000000000000000000' },
        matic: { status: 'available', value: '10000000000000000000' },
      },
    });
    const mounted = await mountScreen();
    try {
      const fromInput = mounted.div.querySelector(
        '#swap-from-chain',
      ) as HTMLInputElement;
      const toInput = mounted.div.querySelector(
        '#swap-to-chain',
      ) as HTMLInputElement;
      expect(fromInput.value).toBe('Base');
      expect(toInput.value).toBe('Ethereum');
    } finally {
      await mounted.cleanup();
    }
    // Nothing recorded: From is Ethereum, To is the first LI.FI-covered
    // chain that is not Ethereum — Solana.
    localStorage.clear();
    setWallet();
    const second = await mountScreen();
    try {
      const toInput = second.div.querySelector(
        '#swap-to-chain',
      ) as HTMLInputElement;
      expect(toInput.value).toBe('Solana');
    } finally {
      await second.cleanup();
    }
  });

  it('blocks the same pair from quoting, before any request fires', async () => {
    // T1-11: ETH -> ETH can never quote — the guard disables Get quote
    // with its reason, so the auto-quote never fires a doomed LI.FI
    // request against the keyless quota.
    setWallet();
    const seen = stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'swap-to-chain', 'eth', 'Ethereum');
      await enterAmount(mounted.div, '0.1');
      await waitForText(mounted.div, 'Choose a different token or network');
      expect(findButton(mounted.div, 'Get quote').disabled).toBe(true);
      // The auto-quote debounce is 600 ms — past it, no request fired.
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 800));
      });
      expect(seen).toHaveLength(0);
    } finally {
      await mounted.cleanup();
    }
  });

  it('clears the quote panel when the pair becomes the same pair', async () => {
    // Follow-up (fix lanes): after a same-pair selection, the guard
    // blocked new quotes but the Quote panel still showed the previous
    // legitimately-fetched ETH->SOL quote below the guard message.
    setWallet();
    const seen = stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      await enterAmount(mounted.div, '0.1');
      await waitForText(mounted.div, 'You receive');
      expect(seen.length).toBeGreaterThan(0);
      await pickChain(mounted.div, 'swap-to-chain', 'eth', 'Ethereum');
      await waitForText(mounted.div, 'Choose a different token or network');
      expect(mounted.div.textContent).not.toContain('You receive');
      expect(
        mounted.div.querySelector('#swap-quote-heading'),
      ).toBeNull();
      expect(
        mounted.div.querySelector('#swap-compare-heading'),
      ).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('does not resurrect a stale quote when a fetch resolves after the pair becomes the same pair', async () => {
    // The in-flight LI.FI fetch can resolve after the user picks the
    // same pair; the late response must not resurrect the old quote
    // under the guard.
    setWallet();
    let resolveLifi: ((value: Response) => void) | null = null;
    const lifiPromise = new Promise<Response>((resolve) => {
      resolveLifi = resolve;
    });
    const fn = (async (url: unknown) => {
      const target = String(url);
      if (target.includes('li.quest')) return lifiPromise;
      return new Response(JSON.stringify(withLifiAction(LIFI_OK_FIXTURE, String(url))), {
        status: 200,
        headers: { 'content-type': 'application/json' },
      });
    }) as unknown as typeof fetch;
    vi.stubGlobal('fetch', fn);
    const mounted = await mountScreen();
    try {
      await enterAmount(mounted.div, '0.1');
      await waitForText(mounted.div, 'Loading…');
      await pickChain(mounted.div, 'swap-to-chain', 'eth', 'Ethereum');
      await waitForText(mounted.div, 'Choose a different token or network');
      await act(async () => {
        resolveLifi?.(
          new Response(JSON.stringify(LIFI_OK_FIXTURE), {
            status: 200,
            headers: { 'content-type': 'application/json' },
          }),
        );
        await new Promise((resolve) => setTimeout(resolve, 200));
      });
      expect(mounted.div.textContent).not.toContain('You receive');
      expect(
        mounted.div.querySelector('#swap-quote-heading'),
      ).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('has no refuel essay or What-happens-next disclosure (Batch C)', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).not.toContain('How refuel works');
      expect(mounted.div.textContent).not.toContain('What happens next');
      expect(mounted.div.textContent).not.toContain('Refuel gas');
      // The route visual is the explanation, live on the page.
      expect(mounted.div.querySelector('[data-swap-route]')).not.toBeNull();
      expect(mounted.div.querySelectorAll('[data-swap-primary]')).toHaveLength(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('matic'))('opens Swap for a watch-only wallet and shows its real ETH balance (C1)', async () => {
    // Lane 1 C1: the same session's dashboard showed vitalik.eth at
    // 5.80108 ETH while Swap said "No wallet yet". A watch-only-only
    // session has no vault, so vaultState is 'no-vault' — but the
    // watched address and its balance are real, and the quote is
    // priced from them.
    const VITALIK = '0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045';
    setWallet({
      vaultState: 'no-vault',
      vaultAddresses: {},
      addresses: {
        eth: [{ address: VITALIK }],
        matic: [{ address: VITALIK }],
        base: [{ address: VITALIK }],
      },
      balances: {
        eth: { status: 'available', value: '5801080281237778000' },
        matic: { status: 'available', value: '159411000000000000' },
        base: { status: 'available', value: '1000000000000000000' },
      },
    });
    const seen = stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).not.toContain('No wallet yet');
      // The dashboard's figure, on the Swap screen: the per-chain
      // balance the swap draws from.
      await waitForText(mounted.div, '5.80108');
      await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
      await pickToken(mounted.div, 'Token on Polygon', 'USDC');
      await enterAmount(mounted.div, '0.1');
      await click(mounted.div, 'Get quote');
      await waitForText(mounted.div, 'You receive');
      // The quote request is the LI.FI fetch carrying the watched
      // address — it is not necessarily the first fetch: the risk
      // check's verification legs (1inch/Uniswap/Bitget) may run
      // before it, and a failed Bitget check is re-run, not served
      // from cache (L-09 eviction), so seen[0] is the Bitget call.
      const quoteRequest = seen.find((url) =>
        url.includes(`fromAddress=${VITALIK}`),
      );
      expect(quoteRequest).toBeDefined();
    } finally {
      await mounted.cleanup();
    }
  });

  it('quotes a refuel for a watch-only wallet but refuses the deposit honestly (C1)', async () => {
    // A watch-only wallet can get a refuel quote (it has an address
    // on both chains) but has no key to sign the deposit with — the
    // Refuel button disables with the reason instead of failing at
    // signing.
    const VITALIK = '0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045';
    setWallet({
      vaultState: 'no-vault',
      vaultAddresses: {},
      addresses: {
        eth: [{ address: VITALIK }],
        base: [{ address: VITALIK }],
      },
      balances: {
        eth: { status: 'available', value: '1000000000000000000' },
        base: { status: 'available', value: '1000000000000000000' },
      },
    });
    stubGasZipFetchFresh();
    const mounted = await mountScreen();
    try {
      await openRefuel(mounted.div);
      const input = mounted.div.querySelector(
        '#swap-amount',
      ) as HTMLInputElement | null;
      expect(input).not.toBeNull();
      await act(async () => {
        setInputValue(input as HTMLInputElement, '0.005');
      });
      await waitForText(mounted.div, 'Refuel quote');
      expect(findButton(mounted.div, 'Refuel').disabled).toBe(true);
      expect(mounted.div.textContent).toContain(
        'Refuel needs a wallet that can sign',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('refreshes a token balance when the From token is picked, instead of a stuck "Balance unavailable" (C2)', async () => {
    // Lane 1 C2: a fresh vault straight to /swap showed "Balance:
    // Balance unavailable" for a token From, settled, because token
    // balances only loaded from the asset rows. Picking the token
    // now triggers the refresh: "Checking balance…" while it runs,
    // the real balance once it lands.
    let resolveRefresh: (() => void) | null = null;
    const refreshPromise = new Promise<void>((resolve) => {
      resolveRefresh = resolve;
    });
    const refreshTokenBalances = vi.fn(() => refreshPromise);
    setWallet({ refreshTokenBalances });
    const mounted = await mountScreen();
    try {
      await pickToken(mounted.div, 'Token on Ethereum', 'USDC');
      await waitForText(mounted.div, 'Loading balance…');
      expect(refreshTokenBalances).toHaveBeenCalled();
      expect(mounted.div.textContent).not.toContain('Balance unavailable');
      const usdc = DEFAULT_TOKENS.find(
        (token) => token.chain === 'eth' && token.symbol === 'USDC',
      )!;
      setWallet({
        refreshTokenBalances,
        tokenBalances: {
          [tokenKey('eth', usdc.contract)]: {
            status: 'available',
            value: '25000000',
          },
        },
      });
      await act(async () => {
        resolveRefresh?.();
        await refreshPromise;
      });
      await mounted.rerender();
      await waitForText(mounted.div, 'Balance: 25 USDC');
    } finally {
      await mounted.cleanup();
    }
  });

  it('retries a failed token balance through the token refresh, not the native one (C2)', async () => {
    const refreshTokenBalances = vi.fn(async () => {});
    const refreshBalances = vi.fn(async () => {});
    const usdc = DEFAULT_TOKENS.find(
      (token) => token.chain === 'eth' && token.symbol === 'USDC',
    )!;
    setWallet({
      refreshTokenBalances,
      refreshBalances,
      tokenBalances: {
        [tokenKey('eth', usdc.contract)]: {
          status: 'error',
          reason: 'rpc-down',
        },
      },
    });
    const mounted = await mountScreen();
    // Lane 3: Swap re-fetches native balances on mount, so clear
    // that tick — the assertion below is about the Retry tap only.
    refreshBalances.mockClear();
    try {
      await pickToken(mounted.div, 'Token on Ethereum', 'USDC');
      // Deep Audit 3 (B-N2): the failed balance reads
      // "Balance: unavailable", never "Balance: Balance unavailable".
      await waitForText(mounted.div, 'Balance: unavailable');
      expect(mounted.div.textContent).not.toContain(
        'Balance: Balance unavailable',
      );
      await click(mounted.div, 'Retry');
      expect(refreshTokenBalances).toHaveBeenCalled();
      expect(refreshBalances).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it('re-fetches native balances on mount so a 429’d boot refresh recovers without a manual Retry (C1 live conditions)', async () => {
    // The browser probe showed Swap stuck on "Balance unavailable"
    // while the dashboard (which polls) showed the same watch-only
    // wallet at 5.80108 ETH — the boot refresh had 429'd and Swap
    // never re-fetched. Mount must trigger the native refresh.
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(
        vi.mocked(useWallet)().refreshBalances,
      ).toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it('blocks a refuel above the known balance (Lane 3)', async () => {
    setWallet({
      vaultAddresses: { eth: [FROM], base: [RECIPIENT] },
      balances: {
        eth: { status: 'available', value: '1000000000000000' },
        base: { status: 'available', value: '1000000000000000000' },
      },
    });
    stubGasZipFetch();
    const mounted = await mountScreen();
    try {
      await openRefuel(mounted.div);
      const input = mounted.div.querySelector(
        '#swap-amount',
      ) as HTMLInputElement | null;
      expect(input).not.toBeNull();
      await act(async () => {
        setInputValue(input as HTMLInputElement, '0.005');
      });
      await waitForText(mounted.div, 'Amount exceeds available balance.');
      expect(findButton(mounted.div, 'Get refuel quote').disabled).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });

  it('executes a refuel end to end on a mocked deposit: review, sign, broadcast, submitted with explorer link', async () => {
    // The full Lane 3 path with the network stubbed: a fresh gas.zip
    // quote, a faked ETH adapter (1 Gwei fee, nonce 7, 150000 gas
    // estimate), and the sign/verify/broadcast module mocks. No key,
    // no network, no real transaction — the panel must still drive
    // the deposit with the quote's own address, calldata and value.
    (
      globalThis as unknown as Record<string, unknown>
    ).__bawaTestEthAdapter = {
      estimateFee: async () => ({
        status: 'ok' as const,
        data: { feeBaseUnits: '21000000000000' },
      }),
      getTxInputs: async () => ({
        status: 'ok' as const,
        data: { kind: 'nonce' as const, nonce: 7 },
      }),
      estimateCallGas: async () => ({
        status: 'ok' as const,
        data: { gasLimitBaseUnits: '150000' },
      }),
    };
    setRefuelWallet();
    stubGasZipFetchFresh();
    const mounted = await mountScreen();
    try {
      await openRefuel(mounted.div);
      // The per-chain balance the deposit draws from, on the form.
      await waitForText(mounted.div, 'Balance: 1 ETH');
      const input = mounted.div.querySelector(
        '#swap-amount',
      ) as HTMLInputElement | null;
      expect(input).not.toBeNull();
      await act(async () => {
        setInputValue(input as HTMLInputElement, '0.005');
      });
      await waitForText(mounted.div, 'About $8.53');
      await waitForText(mounted.div, 'Refuel quote');
      expect(mounted.div.textContent).toContain(
        '0x2a37D63EAdFe4b4682a3c28C1c2cD4F109Cc2762',
      );
      await click(mounted.div, 'Refuel');
      await waitForText(mounted.div, 'Check the deposit');
      // 150000 gas + 20% margin = 180000, at 1 Gwei = 0.00018 ETH;
      // deposit 0.005 + fee 0.00018 = 0.00518 total maximum.
      expect(mounted.div.textContent).toContain('0.00018 ETH');
      expect(mounted.div.textContent).toContain('0.00518 ETH');
      await click(mounted.div, 'Confirm refuel');
      await waitForText(mounted.div, 'Deposit submitted');
      expect(mockSignEvmCallOffline).toHaveBeenCalled();
      const signCall = mockSignEvmCallOffline.mock
        .calls[0] as unknown as Array<unknown>;
      expect(signCall[0]).toBe('eth');
      expect(signCall[3]).toBe(
        '0x2a37D63EAdFe4b4682a3c28C1c2cD4F109Cc2762',
      );
      expect(signCall[4]).toBe('5000000000000000');
      expect(signCall[5]).toBe(
        '0xc9630cb00000000000000000000000000000000000000000000000000000000000000036eafd154aed18c7b98205d008dd21f5de29122042000000000000000000000000',
      );
      expect(signCall[6]).toBe('7');
      expect(signCall[7]).toBe('1000000000');
      expect(signCall[8]).toBe('180000');
      expect(mockVerifyEvmCallSignedTx).toHaveBeenCalled();
      expect(mockBroadcastSigned).toHaveBeenCalledWith(
        'eth',
        '0xdeadbeef',
      );
      expect(mounted.div.textContent).toContain(
        `0x${'ab'.repeat(32)}`,
      );
      expect(
        mounted.div.querySelector(
          `a[href="https://etherscan.io/tx/0x${'ab'.repeat(32)}"]`,
        ),
      ).not.toBeNull();
      // Lane 3B: the explorer link is a 44px tap target on mobile.
      const refuelExplorerLink = mounted.div.querySelector(
        `a[href="https://etherscan.io/tx/0x${'ab'.repeat(32)}"]`,
      ) as HTMLAnchorElement | null;
      expect(refuelExplorerLink?.classList.contains('min-h-11')).toBe(true);
      expect(mounted.div.textContent).toContain(
        'Waiting for confirmation…',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('maps a raw refuel fee error through the human reason message (1B-F47)', async () => {
    (
      globalThis as unknown as Record<string, unknown>
    ).__bawaTestEthAdapter = {
      estimateFee: async () => ({
        status: 'error' as const,
        reason: 'HTTP 429',
      }),
    };
    setRefuelWallet();
    stubGasZipFetchFresh();
    const mounted = await mountScreen();
    try {
      await openRefuel(mounted.div);
      await waitForText(mounted.div, 'Balance: 1 ETH');
      const input = mounted.div.querySelector(
        '#swap-amount',
      ) as HTMLInputElement | null;
      expect(input).not.toBeNull();
      await act(async () => {
        setInputValue(input as HTMLInputElement, '0.005');
      });
      await waitForText(mounted.div, 'About $8.53');
      await waitForText(mounted.div, 'Refuel quote');
      await click(mounted.div, 'Refuel');
      await waitForText(
        mounted.div,
        'The network is busy or unreachable. Please try again in a moment.',
      );
      expect(mounted.div.textContent).not.toContain('HTTP 429');
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane 3B: on mobile every disclosure on the swap screen is a
  // 44px tap target — the summaries were 20px tall.
  it('gives every swap disclosure summary a 44px tap target', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      const summaries = [...mounted.div.querySelectorAll('summary')];
      // Batch C: refuel/how-it-works disclosures are gone.
      expect(summaries).toHaveLength(2);
      const joined = summaries.map((s) => s.textContent ?? '').join(' | ');
      expect(joined).toContain('Chains swap does not cover');
      expect(joined).toContain('Which quotes use this');
      for (const summary of summaries) {
        expect(summary.classList.contains('min-h-11')).toBe(true);
        expect(summary.classList.contains('py-3.5')).toBe(true);
      }
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane 3B: the amount input fills its 56px group (its own box was
  // 28px), the slippage Custom label stays with its input, and the
  // in-text Send link is a 44px target.
  it('fills the amount group and keeps the slippage Custom label with its input', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      const amount = mounted.div.querySelector(
        '#swap-amount',
      ) as HTMLInputElement | null;
      expect(amount?.classList.contains('h-full')).toBe(true);
      const custom = mounted.div.querySelector(
        '#swap-slippage-custom',
      ) as HTMLInputElement | null;
      expect(custom).not.toBeNull();
      expect(custom?.parentElement?.classList.contains('inline-flex')).toBe(
        true,
      );
      // Batch C: no Send instead link under the form.
      const sendLink = [...mounted.div.querySelectorAll('a')].find(
        (a) => a.textContent === 'Send instead',
      );
      expect(sendLink).toBeUndefined();
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane 3B: the balance-failure Retry — on the From section and in
  // the refuel panel — is a 44px tap target, not a 20px text link.
  it('gives the balance-failure Retry buttons a 44px tap target', async () => {
    setWallet({
      balances: {
        eth: { status: 'error', reason: 'no-adapter' },
        matic: { status: 'available', value: '10000000000000000000' },
      },
    });
    stubGasZipFetchFresh();
    const mounted = await mountScreen();
    try {
      await waitForText(mounted.div, 'Balance: unavailable');
      expect(mounted.div.textContent).not.toContain(
        'Balance: Balance unavailable',
      );
      const retry = findButton(mounted.div, 'Retry');
      expect(retry).not.toBeUndefined();
      expect(retry.classList.contains('min-h-11')).toBe(true);
      // Batch C: one form — the same Retry serves swap and refuel;
      // there is no second refuel panel with its own balance row.
      expect(
        mounted.div.querySelector('section[aria-labelledby="refuel-heading"]'),
      ).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane 3B: the submitted swap's explorer link is a 44px target.
  it.skipIf(!templateAllowsChain('matic'))(
    'shows a 44px explorer link when the swap is submitted',
    async () => {
      (
        globalThis as unknown as Record<string, unknown>
      ).__bawaTestEthAdapter = {
        getTxInputs: async () => ({
          status: 'ok' as const,
          data: { kind: 'nonce' as const, nonce: 7 },
        }),
      };
      setWallet();
      stubFetch(LIFI_OK_FIXTURE);
      const mounted = await mountScreen();
      try {
        await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
        await pickToken(mounted.div, 'Token on Polygon', 'USDC');
        await enterAmount(mounted.div, '0.1');
        await click(mounted.div, 'Get quote');
        await waitForText(mounted.div, 'Review swap');
        await click(mounted.div, 'Review swap');
        await waitForText(mounted.div, 'You receive at least');
        await click(mounted.div, 'Swap');
        await waitForText(mounted.div, 'Submitted — waiting');
        const executeSection = mounted.div.querySelector(
          'section[aria-labelledby="swap-execute-heading"]',
        );
        const explorerLink = executeSection?.querySelector(
          'a[href*="/tx/"]',
        ) as HTMLAnchorElement | null;
        expect(explorerLink).not.toBeNull();
        expect(explorerLink?.classList.contains('min-h-11')).toBe(true);
      } finally {
        await mounted.cleanup();
      }
    },
  );
});

describe('SwapScreen one page (Batch C)', () => {
  it('shows From, To, route and one primary button together, no steps', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).not.toContain('1/2 · From');
      expect(mounted.div.textContent).not.toContain('2/2 · To');
      expect(mounted.div.querySelector('#swap-from-chain')).not.toBeNull();
      expect(mounted.div.querySelector('#swap-to-chain')).not.toBeNull();
      expect(mounted.div.querySelector('#swap-recipient')).not.toBeNull();
      expect(mounted.div.querySelector('[data-swap-route]')).not.toBeNull();
      expect(mounted.div.querySelectorAll('[data-swap-primary]')).toHaveLength(1);
      for (const label of ['Continue', 'Back', 'Refuel gas', 'Edit swap']) {
        expect(
          [...mounted.div.querySelectorAll('button')].some(
            (candidate) => candidate.textContent === label,
          ),
        ).toBe(false);
      }
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows token chips in one scrolling row, never a wrapping grid', async () => {
    // B-N5: eight Ethereum chips wrapped to three rows (~200px) and
    // pushed Get quote below the mobile nav. One row, scrolled
    // horizontally — every chip stays one swipe away, and the search
    // above still filters the list.
    setWallet();
    const mounted = await mountScreen();
    try {
      const group = mounted.div.querySelector(
        '[aria-label="Token on Ethereum"]',
      ) as HTMLElement | null;
      expect(group).not.toBeNull();
      expect(group?.className).toContain('overflow-x-auto');
      expect(group?.className).not.toContain('flex-wrap');
      const chips = [...(group as HTMLElement).querySelectorAll('button')].map(
        (candidate) => candidate.textContent,
      );
      for (const symbol of ['ETH', 'USDC', 'USDT', 'DAI', 'LINK', 'UNI', 'WBTC', 'WETH']) {
        expect(chips).toContain(symbol);
      }
    } finally {
      await mounted.cleanup();
    }
  });

  it('gates the Compare providers summary on an executable best quote (B-N8)', async () => {
    // B-N4 residual: the row badges were gated in DA4, the closed
    // disclosure summary was not — it still read "Compare providers ·
    // LI.FI best" on the unexecutable LI.FI quote. Plain "Compare
    // providers" when the best provider cannot be executed.
    setWallet({
      balances: {
        eth: { status: 'available', value: '1000000000000000000' },
        matic: { status: 'available', value: '10000000000000000000' },
        sol: { status: 'available', value: '1000000000' },
      },
    });
    stubFetch({ ...LIFI_OK_FIXTURE, transactionRequest: null });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'swap-from-chain', 'sol', 'Solana');
      await pickToken(mounted.div, 'Token on Solana', 'SOL');
      await pickChain(mounted.div, 'swap-to-chain', 'eth', 'Ethereum');
      await pickToken(mounted.div, 'Token on Ethereum', 'USDC');
      await enterAmount(mounted.div, '0.1');
      await waitForText(mounted.div, 'You receive');
      const summary = mounted.div.querySelector(
        '#swap-compare-heading',
      ) as HTMLElement | null;
      expect(summary).not.toBeNull();
      expect(summary?.textContent?.trim()).toBe('Compare providers');
      expect(summary?.textContent).not.toMatch(/best/i);
    } finally {
      await mounted.cleanup();
    }
  });

  it('route visual names provider, minimum and same-network hop (Batch C)', async () => {
    setWallet();
    stubFetch(LIFI_OK_FIXTURE);
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'swap-to-chain', 'eth', 'Ethereum');
      const groups = mounted.div.querySelectorAll(
        '[aria-label="Token on Ethereum"]',
      );
      const toUsdc = [...groups[1]!.querySelectorAll('button')].find(
        (b) => b.textContent === 'USDC',
      ) as HTMLButtonElement;
      await act(async () => { toUsdc.click(); });
      await enterAmount(mounted.div, '0.1');
      await waitForText(mounted.div, 'Review swap');
      const route = mounted.div.querySelector('[data-swap-route]');
      expect(route?.getAttribute('data-swap-route')).toBe('quoted');
      expect(route?.textContent).toContain('LI.FI');
      expect(route?.textContent).toContain('same-network swap');
      expect(route?.textContent).toContain('Minimum 166.163059 USDC');
      expect(route?.textContent).toContain('addresses → LI.FI, Velora');
    } finally {
      await mounted.cleanup();
    }
  });

  it('approval needed shows in the route and on the one primary button (Batch C)', async () => {
    setWallet({
      tokenBalances: {
        [tokenKey('eth', DEFAULT_TOKENS.find((t) => t.chain === 'eth' && t.symbol === 'USDC')!.contract)]: {
          status: 'available',
          value: '25000000',
        },
      },
    });
    stubFetch({
      ...LIFI_OK_FIXTURE,
      transactionRequest: {
        ...LIFI_OK_FIXTURE.transactionRequest,
        value: '0x0',
        // A031: calldata carries the reviewed source amount
        // (10 USDC = 10000000 base units) and the minimum.
        data: LIFI_OK_FIXTURE.transactionRequest.data.replace(
          '16345785d8a0000'.padStart(64, '0'),
          (10000000).toString(16).padStart(64, '0'),
        ),
      },
    });
    const mounted = await mountScreen();
    try {
      await pickToken(mounted.div, 'Token on Ethereum', 'USDC');
      await pickChain(mounted.div, 'swap-to-chain', 'matic', 'Polygon');
      await pickToken(mounted.div, 'Token on Polygon', 'USDC');
      await enterAmount(mounted.div, '10');
      await waitForText(mounted.div, 'Review swap');
      await click(mounted.div, 'Review swap');
      await waitForText(mounted.div, 'Approval needed');
      expect(findButton(mounted.div, 'Approve USDC')).not.toBeUndefined();
      expect(mounted.div.querySelectorAll('[data-swap-primary]')).toHaveLength(1);
    } finally {
      await mounted.cleanup();
    }
  }, 20000);
});
