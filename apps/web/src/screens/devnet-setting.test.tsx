// @vitest-environment jsdom

import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { MemoryRouter } from 'react-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { useWallet } from '../state/wallet-context';
import { DevnetSetting } from './devnet-setting';

vi.mock('../state/wallet-context', () => ({
  useWallet: vi.fn(),
}));

(
  globalThis as typeof globalThis & {
    IS_REACT_ACT_ENVIRONMENT: boolean;
  }
).IS_REACT_ACT_ENVIRONMENT = true;

type Wallet = ReturnType<typeof useWallet>;

function setWallet(overrides: Partial<Wallet> = {}) {
  const wallet = {
    vaultState: 'unlocked',
    devnetEnabled: false,
    setDevnetEnabled: vi.fn(async () => {}),
    ...overrides,
  } as Wallet;

  vi.mocked(useWallet).mockReturnValue(wallet);
  return wallet;
}

function mount() {
  const div = document.createElement('div');
  document.body.appendChild(div);

  const root = createRoot(div);
  act(() => {
    root.render(
      <MemoryRouter initialEntries={['/networks']}>
        <DevnetSetting />
      </MemoryRouter>,
    );
  });

  return {
    div,
    cleanup() {
      act(() => {
        root.unmount();
      });
      div.remove();
    },
  };
}

function getSwitch(div: HTMLDivElement) {
  const toggle = div.querySelector<HTMLElement>(
    '[role="switch"][aria-label^="Devnet"]',
  );
  expect(toggle).not.toBeNull();
  return toggle!;
}

describe('DevnetSetting', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('shows no status sentence when devnet is off (diet)', () => {
    setWallet();
    const { div, cleanup } = mount();

    try {
      expect(div.textContent).not.toContain('Off — using mainnet.');
      expect(div.textContent).toContain('Devnet test mode');
      expect(div.textContent).not.toContain('Bitcoin testnet4');
    } finally {
      cleanup();
    }
  });

  it('enables devnet when the switch is clicked', async () => {
    const wallet = setWallet();
    const { div, cleanup } = mount();

    try {
      const toggle = getSwitch(div);

      await act(async () => {
        toggle.click();
      });

      expect(wallet.setDevnetEnabled).toHaveBeenCalledTimes(1);
      expect(wallet.setDevnetEnabled).toHaveBeenCalledWith(true);
    } finally {
      cleanup();
    }
  });

  it('keeps a 44px switch target with an sr-only label (diet)', async () => {
    const wallet = setWallet();
    const { div, cleanup } = mount();

    try {
      const label = div.querySelector<HTMLLabelElement>(
        'label[for="devnet-enabled"]',
      );
      expect(label).not.toBeNull();
      // Diet: the visible label is gone (card title names it); the
      // switch hit area is h-11 (44px) and the sr-only label still
      // toggles it.
      expect(label?.className).toContain('sr-only');
      expect(getSwitch(div).className).toContain('h-11');
      await act(async () => {
        label?.click();
      });
      expect(wallet.setDevnetEnabled).toHaveBeenCalledTimes(1);
      expect(wallet.setDevnetEnabled).toHaveBeenCalledWith(true);
    } finally {
      cleanup();
    }
  });

  it('disables devnet when the switch is clicked while on', async () => {
    const wallet = setWallet({ devnetEnabled: true });
    const { div, cleanup } = mount();

    try {
      const toggle = getSwitch(div);

      await act(async () => {
        toggle.click();
      });

      expect(wallet.setDevnetEnabled).toHaveBeenCalledTimes(1);
      expect(wallet.setDevnetEnabled).toHaveBeenCalledWith(false);
    } finally {
      cleanup();
    }
  });

  it('states temporary, test-only and valueless tokens when devnet is on', () => {
    setWallet({ devnetEnabled: true });
    const { div, cleanup } = mount();

    try {
      expect(div.textContent).toContain('Test tokens have no value.');
      expect(div.textContent).not.toContain('Mainnet is untouched');
    } finally {
      cleanup();
    }
  });

  it('lists the per-chain devnet status when devnet is on', () => {
    setWallet({ devnetEnabled: true });
    const { div, cleanup } = mount();

    try {
      const details = [...div.querySelectorAll('details')].find((el) =>
        el.querySelector('summary')?.textContent?.includes('Test networks'),
      );
      if (details && !details.open) {
        act(() => {
          details.open = true;
          details.dispatchEvent(new Event('toggle'));
        });
      }
      expect(div.textContent).toContain('Bitcoin testnet4');
      expect(div.textContent).toContain('Ethereum Sepolia');
      expect(div.textContent).toContain('TRON Nile');
      expect(div.textContent).toContain('TON testnet');
      // 2026-12-08 extension: the new testnets list too.
      expect(div.textContent).toContain('BNB Smart Chain testnet');
      expect(div.textContent).toContain('Base Sepolia');
      expect(div.textContent).toContain('Solana devnet');
      // Diet: no per-chain Active pill — every listed chain is active.
      expect(div.textContent).not.toContain('Active');
    } finally {
      cleanup();
    }
  });

  it('stays switchable with no vault (Batch 2: the mode is a preference)', () => {
    setWallet({ vaultState: 'no-vault' });
    const { div, cleanup } = mount();

    try {
      expect(div.textContent).not.toContain(
        'Create or import a wallet first.',
      );
      expect((getSwitch(div) as HTMLButtonElement).disabled).toBe(false);
    } finally {
      cleanup();
    }
  });

  it('shows the error when toggling fails', async () => {
    const wallet = setWallet({
      setDevnetEnabled: vi.fn(async () => {
        throw new Error('toggle failed');
      }),
    });
    const { div, cleanup } = mount();

    try {
      const toggle = getSwitch(div);

      await act(async () => {
        toggle.click();
      });

      expect(wallet.setDevnetEnabled).toHaveBeenCalledTimes(1);
      expect(div.textContent).toContain('toggle failed');
    } finally {
      cleanup();
    }
  });
});
