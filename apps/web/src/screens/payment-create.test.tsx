// @vitest-environment jsdom
// S6 (UI/UX next-phase): the merchant create form. The vault bridging
// (fresh address, API key) is mocked; the link building, validation
// and records are real. Fixture addresses only, never a real wallet.
import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest';
import { createRoot, type Root } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import { PaymentCreateScreen } from './payment-create';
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
  createFreshReceiveAddress: ReturnType<typeof vi.fn>;
} {
  const createFreshReceiveAddress = vi.fn(async (chain: string) =>
    addressFor(chain),
  );
  vi.mocked(useWallet).mockReturnValue({
    vaultState: 'unlocked',
    devnetEnabled: false,
    customTokens: [],
    createFreshReceiveAddress,
    ...overrides,
  } as unknown as ReturnType<typeof useWallet>);
  vi.mocked(deriveApiKeyForVault).mockResolvedValue({
    key: KEY_A,
    generation: 0,
    createdAt: '2026-12-02T04:00:00.000Z',
    fingerprint: 'test-fingerprint',
  });
  return { createFreshReceiveAddress };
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

describe('payment create screen', () => {
  it('renders the form, with Create disabled until amount + label are valid', async () => {
    setWallet();
    const { cleanup } = await mount();
    try {
      expect(document.body.textContent).toContain('Create a payment page');
      expect(document.body.textContent).toContain('Expires after');
      // Lane 6B (mobile): the token-filter placeholder must fit a
      // 390px input — the old "Find a token by ticker or name —
      // e.g. USDC" clipped at the input edge. The sr-only label
      // keeps the full wording; the placeholder stays short.
      const tokenFilter = document.querySelector<HTMLInputElement>('#payment-token-filter');
      expect(tokenFilter?.placeholder).toBe('Find a token — e.g. USDC');
      const createButton = Array.from(document.querySelectorAll('button')).find(
        (button) => button.textContent === 'Create payment page',
      );
      expect(createButton?.disabled).toBe(true);
    } finally {
      await cleanup();
    }
  });

  it('shows the masked API key for the phrase', async () => {
    setWallet();
    const { cleanup } = await mount();
    try {
      expect(document.body.textContent).toContain('bwk_••••••••0001');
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
      expect(walletLink?.classList.contains('py-3.5')).toBe(true);
      expect(walletLink?.classList.contains('-my-3.5')).toBe(true);
    } finally {
      await first.cleanup();
    }
    setWallet({ vaultState: 'locked' });
    const second = await mount();
    try {
      expect(document.body.textContent).toContain('Unlock your wallet to create a payment page.');
      const unlockLink = document.querySelector('a[href="/lock"]');
      expect(unlockLink).not.toBeNull();
      expect(unlockLink?.classList.contains('py-3.5')).toBe(true);
      expect(unlockLink?.classList.contains('-my-3.5')).toBe(true);
    } finally {
      await second.cleanup();
    }
  });

  it('refuses creation in devnet mode', async () => {
    setWallet({ devnetEnabled: true });
    const { cleanup } = await mount();
    try {
      expect(document.body.textContent).toContain('Payment pages are for mainnet.');
      const createButton = Array.from(document.querySelectorAll('button')).find(
        (button) => button.textContent === 'Create payment page',
      );
      expect(createButton?.disabled).toBe(true);
    } finally {
      await cleanup();
    }
  });

  it('creates a page with a fresh address and shows the link + QR', async () => {
    const { createFreshReceiveAddress } = setWallet();
    const { cleanup } = await mount();
    try {
      const amount = document.querySelector<HTMLInputElement>('#payment-amount');
      const label = document.querySelector<HTMLInputElement>('#payment-label');
      expect(amount).not.toBeNull();
      expect(label).not.toBeNull();
      await act(async () => {
        amount?.focus();
      });
      await act(async () => {
        const setter = Object.getOwnPropertyDescriptor(
          window.HTMLInputElement.prototype,
          'value',
        )?.set;
        setter?.call(amount, '0.001');
        amount?.dispatchEvent(new Event('input', { bubbles: true }));
        setter?.call(label, 'S6 test payment');
        label?.dispatchEvent(new Event('input', { bubbles: true }));
      });
      const createButton = Array.from(document.querySelectorAll('button')).find(
        (button) => button.textContent === 'Create payment page',
      );
      expect(createButton?.disabled).toBe(false);
      await act(async () => {
        createButton?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(document.body.textContent).toContain('Payment page ready');
      const linkInput = document.querySelector<HTMLInputElement>('#payment-page-link');
      expect(linkInput?.value).toContain('/pay?');
      expect(linkInput?.value).toContain('label=S6+test+payment');
      expect(createFreshReceiveAddress).toHaveBeenCalledTimes(1);
      const calledChain = (
        createFreshReceiveAddress as unknown as { mock: { calls: unknown[][] } }
      ).mock.calls[0]?.[0];
      expect(linkInput?.value).toContain(`to=${addressFor(String(calledChain))}`);
      expect(document.body.textContent).toContain('Recent payment pages');
      expect(document.body.textContent).toContain('S6 test payment');
      // Both "Open" links are 44px targets (Lane 6A: prose-link pattern).
      const openPageLink = Array.from(document.querySelectorAll('a')).find(
        (link) => link.textContent === 'Open payment page',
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
      // Only the five most recent render — and the cap is stated,
      // with the total, instead of failing silently.
      const section = document.querySelector(
        'section[aria-labelledby="pay-recent-heading"]',
      );
      expect(section).not.toBeNull();
      expect(section?.querySelectorAll('li')).toHaveLength(5);
      expect(document.body.textContent).toContain(
        'Showing the 5 most recent of 7 payment pages.',
      );
      expect(document.body.textContent).not.toContain('Test page 5');
      expect(document.body.textContent).not.toContain('Test page 6');
    } finally {
      await cleanup();
    }
  });

  it('reports a fresh-address failure instead of a broken page', async () => {
    setWallet({
      createFreshReceiveAddress: vi.fn(async () => null),
    });
    const { cleanup } = await mount();
    try {
      const amount = document.querySelector<HTMLInputElement>('#payment-amount');
      const label = document.querySelector<HTMLInputElement>('#payment-label');
      await act(async () => {
        const setter = Object.getOwnPropertyDescriptor(
          window.HTMLInputElement.prototype,
          'value',
        )?.set;
        setter?.call(amount, '0.001');
        amount?.dispatchEvent(new Event('input', { bubbles: true }));
        setter?.call(label, 'S6 test payment');
        label?.dispatchEvent(new Event('input', { bubbles: true }));
      });
      const createButton = Array.from(document.querySelectorAll('button')).find(
        (button) => button.textContent === 'Create payment page',
      );
      await act(async () => {
        createButton?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(document.body.textContent).toContain('Could not make a new address. Try again.');
      expect(document.body.textContent).not.toContain('Payment page ready');
    } finally {
      await cleanup();
    }
  });

  it('prefills chain + token from the asset-detail link', async () => {
    setWallet();
    const { cleanup } = await mount('/pay/create?chain=eth&token=usdc');
    try {
      // USDC's row is the selected one (aria-pressed).
      const rows = Array.from(document.querySelectorAll('button[aria-pressed="true"]'));
      expect(rows.some((row) => (row.textContent ?? '').includes('USDC'))).toBe(true);
      const amount = document.querySelector<HTMLInputElement>('#payment-amount');
      expect(amount?.closest('div')?.textContent ?? document.body.textContent).toContain(
        'Amount (USDC)',
      );
    } finally {
      await cleanup();
    }
  });
});
