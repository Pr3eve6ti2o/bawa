// @vitest-environment jsdom
// S6 (UI/UX REDO 2): the merchant create wizard — step 1 key, step 2
// chains + tokens + price, step 3 embed + share. The vault bridging
// (fresh address, API key) is mocked; the link building, validation
// and records are real. Fixture addresses only, never a real wallet.
import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest';
import { createRoot, type Root } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import {
  PaymentCreateScreen,
  PaymentQr,
  shouldRenderPaymentQr,
} from './payment-create';
import { useWallet } from '../state/wallet-context';
import { deriveApiKeyForVault } from '../wallet/api-key';
import { PAYMENT_PAGE_RECORDS_KEY } from '../wallet/payment-pages';

vi.mock('../state/wallet-context', () => ({
  useWallet: vi.fn(),
}));

vi.mock('../wallet/api-key', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/api-key')>();
  return {
    ...actual,
    deriveApiKeyForVault: vi.fn(),
  };
});

vi.mock('../wallet/prices', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/prices')>();
  return {
    ...actual,
    usePrices: () => ({
      state: { status: 'idle', entries: {} },
      refresh: vi.fn(),
    }),
  };
});

vi.mock('../wallet/token-prices', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../wallet/token-prices')>();
  return {
    ...actual,
    useTokenPrices: () => ({
      state: { status: 'idle', entries: {} },
      refresh: vi.fn(),
    }),
  };
});

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

// Fake test key (47 chars: 'bwk_' + 43), never a real key.
const KEY_A = `bwk_${'a'.repeat(39)}0001`;
const BTC_GENESIS = '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa';
const ETH_ADDRESS = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';

function addressFor(chain: string): string {
  return chain === 'btc' ? BTC_GENESIS : ETH_ADDRESS;
}

function setWallet(overrides: Record<string, unknown> = {}): {
  createFreshReceiveAddresses: ReturnType<typeof vi.fn>;
} {
  // L-02: the screen derives fresh addresses with one batched call
  // (createFreshReceiveAddresses), never one call per chain.
  const createFreshReceiveAddresses = vi.fn(async (chains: string[]) =>
    Object.fromEntries(chains.map((chain) => [chain, addressFor(chain)])),
  );
  vi.mocked(useWallet).mockReturnValue({
    vaultState: 'unlocked',
    devnetEnabled: false,
    customTokens: [],
    createFreshReceiveAddresses,
    ...overrides,
  } as unknown as ReturnType<typeof useWallet>);
  vi.mocked(deriveApiKeyForVault).mockResolvedValue({
    key: KEY_A,
    generation: 0,
    createdAt: '2026-12-02T04:00:00.000Z',
    fingerprint: 'test-fingerprint',
  });
  return { createFreshReceiveAddresses };
}

let root: Root | null = null;
let div: HTMLDivElement | null = null;

async function mount(initialEntry = '/pay/create') {
  div = document.createElement('div');
  document.body.appendChild(div);
  root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root?.render(
      <MemoryRouter initialEntries={[initialEntry]}>
        <PaymentCreateScreen />
      </MemoryRouter>,
    );
  });
  await act(async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
  });
  return {
    cleanup: async () => {
      try {
        await act(async () => {
          root?.unmount();
        });
      } finally {
        root = null;
        if (div !== null) {
          div.remove();
          div = null;
        }
        testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
      }
    },
  };
}

beforeEach(() => {
  globalThis.localStorage?.removeItem(PAYMENT_PAGE_RECORDS_KEY);
  vi.clearAllMocks();
});

afterEach(async () => {
  if (root !== null) {
    await act(async () => {
      root?.unmount();
    });
    root = null;
  }
  if (div !== null) {
    div.remove();
    div = null;
  }
});

function buttonByText(text: string): HTMLButtonElement | undefined {
  return Array.from(document.querySelectorAll('button')).find(
    (button) => button.textContent?.trim() === text,
  );
}

async function goToStep2(): Promise<void> {
  await act(async () => {
    buttonByText('Continue')?.click();
    await new Promise((resolve) => setTimeout(resolve, 0));
  });
}

async function chooseSpecificMode(): Promise<void> {
  await act(async () => {
    buttonByText('Choose tokens')?.click();
    await new Promise((resolve) => setTimeout(resolve, 0));
  });
}

// Deep Audit 2 (D U4): chain groups start collapsed — open one by
// its header before touching the rows inside it.
async function expandChain(name: string): Promise<void> {
  await act(async () => {
    const header = Array.from(
      document.querySelectorAll<HTMLButtonElement>('button[aria-expanded]'),
    ).find((button) => button.textContent?.includes(name));
    expect(header).not.toBeUndefined();
    header?.click();
    await new Promise((resolve) => setTimeout(resolve, 0));
  });
}

async function fillAmountAndLabel(amount: string, label: string): Promise<void> {
  await act(async () => {
    const amountInput = document.querySelector<HTMLInputElement>('#payment-amount');
    const labelInput = document.querySelector<HTMLInputElement>('#payment-label');
    const setter = Object.getOwnPropertyDescriptor(
      window.HTMLInputElement.prototype,
      'value',
    )?.set;
    if (amountInput !== undefined && amountInput !== null) {
      setter?.call(amountInput, amount);
      amountInput.dispatchEvent(new Event('input', { bubbles: true }));
    }
    if (labelInput !== undefined && labelInput !== null) {
      setter?.call(labelInput, label);
      labelInput.dispatchEvent(new Event('input', { bubbles: true }));
    }
    await new Promise((resolve) => setTimeout(resolve, 0));
  });
}

async function waitTick(): Promise<void> {
  await act(async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
  });
}

describe('payment create wizard', () => {
  it('starts on step 1 (Your key) with the stepper, then step 2 has the form', async () => {
    setWallet();
    const { cleanup } = await mount();
    try {
      expect(document.body.textContent).toContain('Create a payment page');
      expect(document.body.textContent).toContain('Your key');
      expect(document.body.textContent).toContain('API key');
      // Batch 13: the key's limits are stated where it is shown.
      expect(document.body.textContent).toContain('cannot move funds');
      await goToStep2();
      expect(document.body.textContent).toContain('Chains & tokens');
      // Batch 1 (owner order): no Expires-after control — payment
      // pages do not expire.
      expect(document.body.textContent).not.toContain('Expires after');
      // All payable tokens is the default mode (segmented label).
      expect(document.body.textContent).toContain('All payable tokens');
      // Non-payable chains are named, never listed.
      expect(document.body.textContent).toContain('Starknet');
      expect(document.body.textContent).toContain('Aptos');
      const createButton = buttonByText('Create payment page');
      expect(createButton?.disabled).toBe(true);
    } finally {
      await cleanup();
    }
  });

  it('shows the masked API key for the phrase on step 1', async () => {
    setWallet();
    const { cleanup } = await mount();
    try {
      // The key derives async after mount; wait a tick for it. The
      // key sits in a read-only input, so assert its value — input
      // values are not in textContent.
      await waitTick();
      const keyInput = document.querySelector<HTMLInputElement>('#payment-api-key');
      expect(keyInput?.value).toBe('bwk_••••••••0001');
      expect(document.body.textContent).not.toContain('Created 02/12/2026');
    } finally {
      await cleanup();
    }
  });

  it('asks for a wallet when there is none, and for unlock when locked', async () => {
    setWallet({ vaultState: 'no-vault' });
    const first = await mount();
    try {
      expect(document.body.textContent).toContain('Create a wallet first.');
      const walletLink = document.querySelector('a[href="/create-wallet"]');
      expect(walletLink).not.toBeNull();
      // Deep Audit 2 (E-F16): the no-wallet state offers the coral
      // Button now, not a bare text link — the anchor carries the
      // Button slot and the primary coral class.
      expect(walletLink?.getAttribute('data-slot')).toBe('button');
      expect(walletLink?.classList.contains('bg-coral')).toBe(true);
    } finally {
      await first.cleanup();
    }
    setWallet({ vaultState: 'locked' });
    const second = await mount();
    try {
      expect(document.body.textContent).toContain('Unlock to create a payment page.');
      const unlockLink = document.querySelector('a[href="/lock"]');
      expect(unlockLink).not.toBeNull();
      // Batch 13: locked state offers the same Button as no-vault.
      expect(unlockLink?.getAttribute('data-slot')).toBe('button');
    } finally {
      await second.cleanup();
    }
  });

  it('allows creation in devnet mode (with the test-mode banner), no longer refusing it', async () => {
    setWallet({ devnetEnabled: true });
    const { cleanup } = await mount();
    try {
      await goToStep2();
      expect(document.body.textContent).toContain('Devnet test funds only');
      await fillAmountAndLabel('0.001', 'S6 devnet test payment');
      const createButton = buttonByText('Create payment page');
      expect(createButton?.disabled).toBe(false);
    } finally {
      await cleanup();
    }
  });

  it('creates a multi-token page with a fresh address and shows link + QR + snippets', async () => {
    const { createFreshReceiveAddresses } = setWallet();
    const { cleanup } = await mount();
    try {
      await goToStep2();
      await chooseSpecificMode();
      await expandChain('Ethereum');
      // Lane 6B (mobile): the token-filter placeholder must fit a
      // 390px input — the sr-only label keeps the full wording; the
      // placeholder stays short.
      const tokenFilter = document.querySelector<HTMLInputElement>('#payment-token-filter');
      expect(tokenFilter?.placeholder).toBe('Find a token — e.g. USDC');
      // ETH is listed per chain: the Ethereum native row is its own checkbox.
      const ethNative = document.querySelector<HTMLInputElement>(
        'input[aria-label="Ethereum · ETH · Native coin"]',
      );
      expect(ethNative).not.toBeNull();
      await act(async () => {
        ethNative?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(document.body.textContent).toContain('1 token on 1 network');
      await fillAmountAndLabel('0.001', 'S6 test payment');
      const createButton = buttonByText('Create payment page');
      expect(createButton?.disabled).toBe(false);
      await act(async () => {
        createButton?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(document.body.textContent).toContain('Payment page ready');
      expect(document.body.textContent).toContain('Embed & share');
      const linkInput = document.querySelector<HTMLInputElement>('#payment-page-link');
      expect(linkInput?.value).toContain('/pay?');
      expect(linkInput?.value).toContain('mode=multi');
      expect(linkInput?.value).toContain('label=S6+test+payment');
      expect(linkInput?.value).toContain(`aevm=${encodeURIComponent(ETH_ADDRESS)}`);
      expect(createFreshReceiveAddresses).toHaveBeenCalledTimes(1);
      expect(createFreshReceiveAddresses).toHaveBeenCalledWith(['eth']);
      // The QR renders for a short link, and both snippets are there.
      expect(document.querySelector('svg title')?.textContent).toBe(
        'Scan to open the payment page',
      );
      const snippet = document.querySelector<HTMLTextAreaElement>('#payment-website-snippet');
      expect(snippet?.value).toContain('<a href="');
      expect(snippet?.value).toContain('Pay with crypto</a>');
      expect(document.body.textContent).toContain('Share with a bot');
      expect(document.body.textContent).toContain('bwk_••••••••0001');
      expect(document.body.textContent).toContain('Recent payment links');
      expect(document.body.textContent).toContain('S6 test payment');
      // Both "Open" links are 44px targets (Lane 6A: prose-link pattern).
      const openPageLink = Array.from(document.querySelectorAll('a')).find(
        (link) => link.textContent === 'Open payment page (opens in a new tab)',
      );
      expect(openPageLink?.classList.contains('min-h-11')).toBe(true);
      const recentOpenLink = Array.from(document.querySelectorAll('a')).find(
        (link) => link.textContent === 'Open',
      );
      expect(recentOpenLink?.classList.contains('min-h-11')).toBe(true);
    } finally {
      await cleanup();
    }
  });

  it('starts step 3 with Embed, bot and API key collapsed behind disclosures (Deep Audit 5, D-N6)', async () => {
    // D-N6: step 3 ran to 2.58 viewports with Embed, Share with a
    // bot and the API key all open. They start collapsed now, so
    // the link + QR + Copy fit the first viewport; each opens on
    // tap and the content stays mounted inside (the F2 Send
    // fee-toggle pattern).
    setWallet();
    const { cleanup } = await mount();
    try {
      await goToStep2();
      await chooseSpecificMode();
      await expandChain('Ethereum');
      const ethNative = document.querySelector<HTMLInputElement>(
        'input[aria-label="Ethereum · ETH · Native coin"]',
      );
      await act(async () => {
        ethNative?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      await fillAmountAndLabel('0.001', 'D-N6 test payment');
      const createButton = buttonByText('Create payment page');
      await act(async () => {
        createButton?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(document.body.textContent).toContain('Payment page ready');
      // The link + QR are above the disclosures, still present.
      expect(document.querySelector('#payment-page-link')).not.toBeNull();
      expect(document.querySelector('svg title')?.textContent).toBe(
        'Scan to open the payment page',
      );
      // All three secondary sections start collapsed.
      const embedBody = document.querySelector<HTMLElement>('#pay-embed-body');
      const botBody = document.querySelector<HTMLElement>('#pay-bot-body');
      const keyBody = document.querySelector<HTMLElement>('#pay-step3-key-body');
      expect(embedBody?.hidden).toBe(true);
      expect(botBody?.hidden).toBe(true);
      expect(keyBody?.hidden).toBe(true);
      // The disclosure buttons carry the chevron in their text, so
      // the exact-match buttonByText misses them — select by the
      // aria-controls they name.
      const embedButton = document.querySelector<HTMLButtonElement>(
        'button[aria-controls="pay-embed-body"]',
      );
      expect(embedButton).not.toBeNull();
      expect(embedButton?.getAttribute('aria-expanded')).toBe('false');
      // Opening one reveals its content; the others stay collapsed.
      await act(async () => {
        embedButton?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(embedBody?.hidden).toBe(false);
      expect(embedButton?.getAttribute('aria-expanded')).toBe('true');
      expect(document.querySelector<HTMLTextAreaElement>('#payment-website-snippet')?.value).toContain(
        '<a href="',
      );
      expect(botBody?.hidden).toBe(true);
      expect(keyBody?.hidden).toBe(true);
    } finally {
      await cleanup();
    }
  });

  it('derives fresh addresses with one batched call, in chain order (L-02)', async () => {
    // Regression (L-02 / S6-07): the shared receive-derivation
    // refresh carries a generation counter, so parallel
    // fresh-address calls discard all but the last one's result and
    // creation fails with "Could not make a new address" — and the
    // sequential per-chain loop that fixed the race cost one full
    // refresh per chain, so all-mode creation (26 chains) never
    // reached the ready state in live preview. The screen now makes
    // ONE batched call for the whole page: no concurrent refreshes
    // exist to race, and the derivation work is one refresh.
    const createFreshReceiveAddresses = vi.fn(async (chains: string[]) =>
      Object.fromEntries(
        chains.map((chain) => [
          chain,
          // A real Solana address for the sol chain — the link
          // builder validates every address, and an 0x address is
          // not a sol one.
          chain === 'sol'
            ? 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK'
            : addressFor(chain),
        ]),
      ),
    );
    vi.mocked(useWallet).mockReturnValue({
      vaultState: 'unlocked',
      devnetEnabled: false,
      customTokens: [],
      createFreshReceiveAddresses,
    } as unknown as ReturnType<typeof useWallet>);
    vi.mocked(deriveApiKeyForVault).mockResolvedValue({
      key: KEY_A,
      generation: 0,
      createdAt: '2026-12-02T04:00:00.000Z',
      fingerprint: 'test-fingerprint',
    });
    const { cleanup } = await mount();
    try {
      await goToStep2();
      await chooseSpecificMode();
      await expandChain('Ethereum');
      await expandChain('Solana');
      const ethNative = document.querySelector<HTMLInputElement>(
        'input[aria-label="Ethereum · ETH · Native coin"]',
      );
      const solNative = document.querySelector<HTMLInputElement>(
        'input[aria-label="Solana · SOL · Native coin"]',
      );
      await act(async () => {
        ethNative?.click();
        solNative?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(document.body.textContent).toContain('2 tokens on 2 networks');
      await fillAmountAndLabel('0.001', 'S6 two-chain payment');
      const createButton = buttonByText('Create payment page');
      await act(async () => {
        createButton?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(document.body.textContent).toContain('Payment page ready');
      expect(createFreshReceiveAddresses).toHaveBeenCalledTimes(1);
      expect(createFreshReceiveAddresses).toHaveBeenCalledWith(['eth', 'sol']);
    } finally {
      await cleanup();
    }
  });

  it('creates an all-mode page with one batched call for every network (L-02)', async () => {
    // The mock returns one EVM address for every chain, so link
    // validation fails on the non-EVM chains and the ready state is
    // not reached here — the ready state for the batch is covered by
    // the two-chain test above (valid fixtures) and by the live
    // all-mode probe. What this test proves is the batching itself:
    // all-mode creation makes exactly one address call, carrying the
    // full page-chain list, instead of one refresh per chain.
    const { createFreshReceiveAddresses } = setWallet();
    const { cleanup } = await mount();
    try {
      await goToStep2();
      await fillAmountAndLabel('0.01', 'L02 all-mode test');
      const createButton = buttonByText('Create payment page');
      expect(createButton?.disabled).toBe(false);
      await act(async () => {
        createButton?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 50));
      });
      expect(createFreshReceiveAddresses).toHaveBeenCalledTimes(1);
      const arg = createFreshReceiveAddresses.mock.calls[0]?.[0] as string[];
      expect(arg.length).toBeGreaterThan(1);
      expect(new Set(arg).size).toBe(arg.length);
      expect(arg).toContain('eth');
      expect(arg).toContain('sol');
    } finally {
      await cleanup();
    }
  });

  it('Back preserves the typed amount and label', async () => {
    setWallet();
    const { cleanup } = await mount();
    try {
      await goToStep2();
      await fillAmountAndLabel('0.001', 'S6 kept payment');
      await act(async () => {
        buttonByText('Back')?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(document.body.textContent).toContain('Your key');
      await goToStep2();
      expect(document.querySelector<HTMLInputElement>('#payment-amount')?.value).toBe('0.001');
      expect(document.querySelector<HTMLInputElement>('#payment-label')?.value).toBe(
        'S6 kept payment',
      );
    } finally {
      await cleanup();
    }
  });

  it('states the cap when more than five pages exist (1B-F37)', async () => {
    const now = Date.now();
    const records = Array.from({ length: 7 }, (_, index) => ({
      id: `test-page-${index}`,
      chain: 'eth',
      address: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
      amount: '0.01',
      label: `Test page ${index}`,
      expiresAtMs: now + 3_600_000,
      createdAtMs: now - index * 60_000,
    }));
    globalThis.localStorage?.setItem(
      PAYMENT_PAGE_RECORDS_KEY,
      JSON.stringify(records),
    );
    const { cleanup } = await mount();
    try {
      await goToStep2();
      // Only the five most recent render — and the cap is stated,
      // with the total, instead of failing silently.
      const section = document.querySelector(
        'section[aria-labelledby="pay-recent-heading"]',
      );
      expect(section).not.toBeNull();
      expect(section?.querySelectorAll('li')).toHaveLength(5);
      expect(document.body.textContent).toContain(
        '5 of 7',
      );
      expect(document.body.textContent).not.toContain('Test page 5');
      expect(document.body.textContent).not.toContain('Test page 6');
    } finally {
      await cleanup();
    }
  });

  it('reports a fresh-address failure instead of a broken page', async () => {
    setWallet({
      createFreshReceiveAddresses: vi.fn(async () => ({ eth: null })),
    });
    const { cleanup } = await mount();
    try {
      await goToStep2();
      await chooseSpecificMode();
      await expandChain('Ethereum');
      const ethNative = document.querySelector<HTMLInputElement>(
        'input[aria-label="Ethereum · ETH · Native coin"]',
      );
      await act(async () => {
        ethNative?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      await fillAmountAndLabel('0.001', 'S6 test payment');
      const createButton = buttonByText('Create payment page');
      await act(async () => {
        createButton?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(document.body.textContent).toContain('Could not make a new address. Retry.');
      expect(document.body.textContent).not.toContain('Payment page ready');
    } finally {
      await cleanup();
    }
  });

  it('prefills chain + token from the asset-detail link', async () => {
    setWallet();
    const { cleanup } = await mount('/pay/create?chain=eth&token=usdc');
    try {
      await goToStep2();
      // USDC's checkbox is the checked one, and the price is in USDC.
      const usdc = document.querySelector<HTMLInputElement>('input[aria-label*="USDC"]');
      expect(usdc?.checked).toBe(true);
      const amount = document.querySelector<HTMLInputElement>('#payment-amount');
      expect(amount?.closest('div')?.textContent ?? document.body.textContent).toContain(
        'Amount (USDC)',
      );
    } finally {
      await cleanup();
    }
  });

  it('starts chain groups collapsed and opens them from the header or the filter (Deep Audit 2, D U4)', async () => {
    setWallet();
    const { cleanup } = await mount();
    try {
      await goToStep2();
      await chooseSpecificMode();
      // Collapsed: no token rows in the DOM yet.
      expect(
        document.querySelector('input[aria-label="Ethereum · ETH · Native coin"]'),
      ).toBeNull();
      await expandChain('Ethereum');
      expect(
        document.querySelector('input[aria-label="Ethereum · ETH · Native coin"]'),
      ).not.toBeNull();
      // Typing in the filter expands the matching group on its own.
      await act(async () => {
        const filter = document.querySelector<HTMLInputElement>('#payment-token-filter');
        const setter = Object.getOwnPropertyDescriptor(
          window.HTMLInputElement.prototype,
          'value',
        )?.set;
        setter?.call(filter, 'solana');
        filter?.dispatchEvent(new Event('input', { bubbles: true }));
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(
        document.querySelector('input[aria-label="Solana · SOL · Native coin"]'),
      ).not.toBeNull();
    } finally {
      await cleanup();
    }
  });

  it('renders the Price fields above the token list once a token is picked (Deep Audit 2, D-F16)', async () => {
    setWallet();
    const { cleanup } = await mount();
    try {
      await goToStep2();
      await chooseSpecificMode();
      await expandChain('Ethereum');
      const ethNative = document.querySelector<HTMLInputElement>(
        'input[aria-label="Ethereum · ETH · Native coin"]',
      );
      await act(async () => {
        ethNative?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      const amount = document.querySelector('#payment-amount');
      const filter = document.querySelector('#payment-token-filter');
      expect(amount).not.toBeNull();
      expect(filter).not.toBeNull();
      // The Price fields come before the token list in the document.
      expect(
        (amount as Element).compareDocumentPosition(filter as Element) &
          Node.DOCUMENT_POSITION_FOLLOWING,
      ).not.toBe(0);
    } finally {
      await cleanup();
    }
  });
});

describe('shouldRenderPaymentQr', () => {
  it('renders the QR for short links and hides it past 1,000 bytes', () => {
    expect(shouldRenderPaymentQr('https://example.invalid/pay?mode=multi')).toBe(true);
    expect(shouldRenderPaymentQr(`https://example.invalid/pay?${'x'.repeat(2000)}`)).toBe(false);
  });

  it('hides the QR for an all-payable-length link (fix loop 2 crash)', () => {
    // Live 2026-12-14: a manual all-payable link (~1,900 chars,
    // under the old 2,000 guard) overflowed QRCodeSVG, which threw
    // RangeError "Data too long" and crashed creation to the error
    // boundary with no link shown.
    const allPayableLength = `https://example.invalid/bawa/pay?mode=multi&all=1&${'a_eth=0x0000000000000000000000000000000000000000&'.repeat(38)}label=Manual+test+item`;
    expect(allPayableLength.length).toBeGreaterThan(1000);
    expect(allPayableLength.length).toBeLessThan(2000);
    expect(shouldRenderPaymentQr(allPayableLength)).toBe(false);
  });
});

describe('PaymentQr', () => {
  async function renderQr(link: string): Promise<{
    text: string;
    svgCount: number;
    cleanup: () => Promise<void>;
  }> {
    const host = document.createElement('div');
    document.body.appendChild(host);
    const qrRoot = createRoot(host);
    const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
    testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
    await act(async () => {
      qrRoot.render(<PaymentQr link={link} />);
    });
    return {
      text: host.textContent ?? '',
      svgCount: host.querySelectorAll('svg').length,
      cleanup: async () => {
        await act(async () => {
          qrRoot.unmount();
        });
        host.remove();
        testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
      },
    };
  }

  it('renders a QR svg for a short link', async () => {
    const { svgCount, cleanup } = await renderQr(
      'https://example.invalid/bawa/pay?mode=multi&price=0.001',
    );
    try {
      expect(svgCount).toBeGreaterThan(0);
    } finally {
      await cleanup();
    }
  });

  it('shows the too-long state instead of throwing for an over-capacity link', async () => {
    const overCapacity = `https://example.invalid/bawa/pay?${'x'.repeat(3000)}`;
    const { text, svgCount, cleanup } = await renderQr(overCapacity);
    try {
      expect(text).toContain('too long for a QR code');
      expect(svgCount).toBe(0);
    } finally {
      await cleanup();
    }
  });
});

describe('payment create step 2 actions', () => {
  it('keeps Create in a sticky bar above the mobile nav (fix loop 2)', async () => {
    setWallet();
    const { cleanup } = await mount();
    try {
      await goToStep2();
      const bar = document.querySelector('[data-pay-create-actions]');
      expect(bar).not.toBeNull();
      expect(bar?.className).toContain('sticky');
      expect(bar?.className).toContain('bottom-[69px]');
      expect(bar?.className).toContain('desktop:bottom-0');
      expect(bar?.textContent).toContain('Create payment page');
      expect(bar?.textContent).toContain('Back');
    } finally {
      await cleanup();
    }
  });
});
