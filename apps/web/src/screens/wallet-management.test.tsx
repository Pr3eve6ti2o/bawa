// @vitest-environment jsdom
import { describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import { WalletManagementScreen } from './wallet-management';
import { ensureAdapters, useWallet } from '../state/wallet-context';
import { clearBackupDone, writeBackupDone } from '../wallet/backup-state';

vi.mock('../state/wallet-context', () => ({
  useWallet: vi.fn(),
  ensureAdapters: vi.fn(),
}));

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

const TEST_ADDRESSES = {
  btc: ['bc1qtest'],
  eth: ['0xTestEthAddress'],
  trx: ['TTestTrxAddress'],
  ton: ['UQTestTonAddress'],
};

function setWallet(
  setVaultAccount: (account: number, index: number) => Promise<void>,
  vaultAccount = { account: 0, index: 0 },
  options: {
    vaultAccounts?: number[];
    vaultAccountNames?: Record<number, string>;
    vaultPassphraseNeeded?: boolean;
    createVaultAccounts?: (count: number) => Promise<number[]>;
    selectVaultAccount?: (account: number) => Promise<void>;
    renameVaultAccount?: (account: number, name: string) => void;
    deleteVaultAccount?: (
      account: number,
    ) => Promise<
      | { ok: true; current: number }
      | { ok: false; reason: 'last-account' }
    >;
  } = {},
): void {
  vi.mocked(useWallet).mockReturnValue({
    xpubs: { btc: null, eth: null, trx: null, ton: null },
    removeXpub: vi.fn(),
    vaultAccount,
    setVaultAccount,
    vaultAddresses: TEST_ADDRESSES,
    vaultAccounts: options.vaultAccounts ?? [0],
    vaultAccountNames: options.vaultAccountNames ?? {},
    vaultPassphraseNeeded: options.vaultPassphraseNeeded ?? false,
    createVaultAccounts: options.createVaultAccounts ?? vi.fn(async () => []),
    selectVaultAccount: options.selectVaultAccount ?? vi.fn(async () => {}),
    renameVaultAccount: options.renameVaultAccount ?? vi.fn(),
    deleteVaultAccount:
      options.deleteVaultAccount ??
      vi.fn(async () => ({ ok: true as const, current: 0 })),
  } as unknown as ReturnType<typeof useWallet>);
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

async function mountScreen() {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter initialEntries={['/wallets']}>
        <WalletManagementScreen />
      </MemoryRouter>,
    );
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

describe('wallet management — vault account selection', () => {
  it('shows the derived addresses and the Solana/TON note (the vault is always unlocked)', async () => {
    setWallet(vi.fn(async () => {}));
    const mounted = await mountScreen();
    try {
      expect(
        mounted.div.querySelector('#vault-account'),
      ).not.toBeNull();
      expect(mounted.div.textContent).toContain('bc1qtest');
      expect(mounted.div.textContent).toContain('0xTestEthAddress');
      expect(mounted.div.textContent).toContain('TTestTrxAddress');
      expect(mounted.div.textContent).toContain('UQTestTonAddress');
      expect(mounted.div.textContent).toContain(
        'Solana and TON addresses change with the account as well',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('puts a copy button beside every address on the list', async () => {
    // Polish F2 (S4 I-24): the one thing a user wants to do with an
    // address on this screen is copy it.
    setWallet(vi.fn(async () => {}));
    const mounted = await mountScreen();
    try {
      for (const name of ['Bitcoin', 'Ethereum', 'TRON', 'TON']) {
        expect(
          mounted.div.querySelector(`[aria-label="Copy ${name} address"]`),
        ).not.toBeNull();
      }
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows an em dash with no copy button when an address is missing (S3-05 state matrix)', async () => {
    // A chain with no derived address yet renders "—" in its row,
    // and there is nothing to copy.
    vi.mocked(useWallet).mockReturnValue({
      xpubs: { btc: null, eth: null, trx: null, ton: null },
      removeXpub: vi.fn(),
      vaultAccount: { account: 0, index: 0 },
      setVaultAccount: vi.fn(async () => {}),
      vaultAddresses: {},
      vaultAccounts: [0],
      vaultPassphraseNeeded: false,
      createVaultAccounts: vi.fn(async () => []),
      selectVaultAccount: vi.fn(async () => {}),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Addresses for this account');
      for (const name of ['Bitcoin', 'Ethereum', 'TRON', 'TON']) {
        expect(
          mounted.div.querySelector(`[aria-label="Copy ${name} address"]`),
        ).toBeNull();
      }
      expect(mounted.div.textContent).toContain('—');
    } finally {
      await mounted.cleanup();
    }
  });

  it('creates a single account at once, with no confirm step', async () => {
    // Polish F2 (S3 W5): only bulk creates ask first.
    const createVaultAccounts = vi.fn(async () => [1]);
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0],
      createVaultAccounts,
    });
    const mounted = await mountScreen();
    try {
      const create = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Create accounts',
      ) as HTMLButtonElement;
      await act(async () => {
        create.click();
      });
      expect(createVaultAccounts).toHaveBeenCalledWith(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('always shows the accounts section', async () => {
    // DA-150: the old title claimed "the vault never locks" — wrong.
    // The vault DOES lock (password-only order, 2026-11-28; E2E-02).
    // What is true is that this screen never reads the lock state, so
    // the section renders in this harness (mocked unlocked wallet)
    // and is not gated on it; the shell routes a locked vault to /lock
    // before this screen is reachable.
    setWallet(vi.fn(async () => {}));
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('#vault-account')).not.toBeNull();
      expect(mounted.div.textContent).toContain('Your accounts');
    } finally {
      await mounted.cleanup();
    }
  });

  it('applies the entered account/index and refuses invalid input instead of silently applying 0', async () => {
    const setVaultAccount = vi.fn(async () => {});
    setWallet(setVaultAccount);
    const mounted = await mountScreen();
    try {
      const index = mounted.div.querySelector(
        '#vault-index',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(index, '1');
      });
      const apply = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Apply',
      ) as HTMLButtonElement;
      await act(async () => {
        apply.click();
      });
      expect(setVaultAccount).toHaveBeenCalledWith(0, 1);

      const account = mounted.div.querySelector(
        '#vault-account',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(account, '-3');
        setInputValue(index, 'not a number');
      });
      await act(async () => {
        apply.click();
      });
      // 1B-F26: invalid input is refused with a message — the old
      // clamp silently applied (0, 0) and hid the typo.
      expect(setVaultAccount).toHaveBeenCalledTimes(1);
      expect(mounted.div.textContent).toContain(
        'Account and address number must be whole numbers 0 or higher. Nothing was changed.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the error when setVaultAccount throws', async () => {
    setWallet(async () => {
      throw new RangeError('index must be a non-negative safe integer below 0x80000000');
    });
    const mounted = await mountScreen();
    try {
      const index = mounted.div.querySelector(
        '#vault-index',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(index, '2147483648');
      });
      const apply = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Apply',
      ) as HTMLButtonElement;
      await act(async () => {
        apply.click();
      });
      expect(mounted.div.textContent).toContain(
        'index must be a non-negative safe integer below 0x80000000',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('names the account and address the number fields are showing (S3-02)', async () => {
    // The status line ties the 0-based inputs to the account the
    // user is looking at — display name beside its number, so "0"
    // is the first account and the first address for it.
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0, 1],
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Account and address numbers');
      expect(mounted.div.textContent).toContain(
        'Currently showing Account 1 (account 0), receiving address 0.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('explains in plain English what Wallets is for and how accounts work', async () => {
    setWallet(vi.fn(async () => {}));
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain(
        'Wallets is where you manage the wallets this app knows about.',
      );
      expect(mounted.div.textContent).toContain(
        'Your recovery phrase holds all your accounts.',
      );
      expect(mounted.div.textContent).toContain('multichain wallet');
      expect(mounted.div.textContent).toContain('HD wallet');
      expect(mounted.div.textContent).toContain('Addresses for this account');
      // Polish F2 (S3 W4, S4 I-25): plain-language labels — "HD" is
      // gone, and the hint says what 0 means for both fields.
      expect(mounted.div.textContent).toContain(
        'Receiving address number',
      );
      expect(mounted.div.textContent).not.toContain(
        'Receiving address number (HD)',
      );
      expect(mounted.div.textContent).toContain(
        '0 is your first account; 0 is the first address for it.',
      );
      expect(mounted.div.textContent).toContain('Apply changes both.');
      expect(mounted.div.textContent).toContain(
        'Watching only shows what is already public on the network — it cannot send.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('lists a watch-only Solana wallet, not just the four original chains', async () => {
    // Token gaps, item 6 + item 8: the Wallets screen only listed
    // watch-only wallets for BTC/ETH/TRX/TON, so an imported SOL
    // wallet was invisible here even though it was stored.
    vi.mocked(useWallet).mockReturnValue({
      xpubs: {
        btc: null,
        eth: null,
        trx: null,
        ton: null,
        sol: {
          chain: 'sol',
          xpub: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
          label: '',
          derivedCount: 1,
        },
      },
      removeXpub: vi.fn(),
      vaultAccount: { account: 0, index: 0 },
      setVaultAccount: vi.fn(async () => {}),
      vaultAddresses: TEST_ADDRESSES,
      vaultAccounts: [0],
      vaultPassphraseNeeded: false,
      createVaultAccounts: vi.fn(async () => []),
      selectVaultAccount: vi.fn(async () => {}),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Solana');
      expect(mounted.div.textContent).toContain('4uQeVj5tqViQ');
      expect(mounted.div.textContent).toContain('WCJziofM');
    } finally {
      await mounted.cleanup();
    }
  });

  it('forgetting all stored keys takes two taps', async () => {
    // UX-major Lane 5: a one-tap destructive action with no confirm
    // (DESIGN-SYSTEM §6). The first tap arms it; only the second
    // forgets anything.
    const removeXpub = vi.fn();
    vi.mocked(useWallet).mockReturnValue({
      xpubs: {
        btc: null,
        eth: null,
        trx: null,
        ton: null,
        sol: {
          chain: 'sol',
          xpub: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
          label: '',
          derivedCount: 1,
        },
      },
      removeXpub,
      vaultAccount: { account: 0, index: 0 },
      setVaultAccount: vi.fn(async () => {}),
      vaultAddresses: TEST_ADDRESSES,
      vaultAccounts: [0],
      vaultPassphraseNeeded: false,
      createVaultAccounts: vi.fn(async () => []),
      selectVaultAccount: vi.fn(async () => {}),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen();
    try {
      const first = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Forget all stored keys',
      ) as HTMLButtonElement;
      expect(first).toBeDefined();
      await act(async () => {
        first.click();
      });
      expect(removeXpub).not.toHaveBeenCalled();
      const armed = [...mounted.div.querySelectorAll('button')].find(
        (candidate) =>
          candidate.textContent === 'Tap again to forget all stored keys',
      ) as HTMLButtonElement;
      expect(armed).toBeDefined();
      await act(async () => {
        armed.click();
      });
      expect(removeXpub).toHaveBeenCalledTimes(95);
      expect(removeXpub).toHaveBeenCalledWith('btc');
      expect(removeXpub).toHaveBeenCalledWith('sol');
    } finally {
      await mounted.cleanup();
    }
  });

  it('forgetting one watched wallet takes two taps on its card', async () => {
    // Watch-only display programme (audit F11): the 59 per-chain
    // "Forget stored key" buttons are gone — forgetting is one
    // two-tap control per card. The first tap arms it; only the
    // second forgets the wallet's chains.
    const removeXpub = vi.fn();
    vi.mocked(useWallet).mockReturnValue({
      xpubs: {
        btc: null,
        eth: null,
        trx: null,
        ton: null,
        sol: {
          chain: 'sol',
          xpub: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
          label: '',
          derivedCount: 1,
        },
      },
      removeXpub,
      vaultAccount: { account: 0, index: 0 },
      setVaultAccount: vi.fn(async () => {}),
      vaultAddresses: TEST_ADDRESSES,
      vaultAccounts: [0],
      vaultPassphraseNeeded: false,
      createVaultAccounts: vi.fn(async () => []),
      selectVaultAccount: vi.fn(async () => {}),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen();
    try {
      const first = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Forget this wallet',
      ) as HTMLButtonElement;
      expect(first).toBeDefined();
      await act(async () => {
        first.click();
      });
      expect(removeXpub).not.toHaveBeenCalled();
      const armed = [...mounted.div.querySelectorAll('button')].find(
        (candidate) =>
          candidate.textContent === 'Tap again to forget this wallet',
      ) as HTMLButtonElement;
      expect(armed).toBeDefined();
      await act(async () => {
        armed.click();
      });
      expect(removeXpub).toHaveBeenCalledTimes(1);
      expect(removeXpub).toHaveBeenCalledWith('sol');
    } finally {
      await mounted.cleanup();
    }
  });

  it('stacks the vault card above the imported wallets in one column (S1)', async () => {
    // S1 (single-column stacked): the vault card sits above the imported
    // list (or the empty card), the note and the Forget-all button in
    // one column at every width - no right rail. The vault address list
    // is a single column too. Adapted from the tag's test: HEAD's
    // setWallet takes no xpubs, so the imported wallet is mocked
    // directly, as HEAD's watch-only tests do.
    vi.mocked(useWallet).mockReturnValue({
      xpubs: {
        btc: {
          chain: 'btc',
          xpub: 'xpub6TestBtc1234567890abcdef',
          label: '',
          derivedCount: 1,
        },
        eth: null,
        trx: null,
        ton: null,
      },
      removeXpub: vi.fn(),
      vaultAccount: { account: 0, index: 0 },
      setVaultAccount: vi.fn(async () => {}),
      vaultAddresses: TEST_ADDRESSES,
      vaultAccounts: [0],
      vaultPassphraseNeeded: false,
      createVaultAccounts: vi.fn(async () => []),
      selectVaultAccount: vi.fn(async () => {}),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen();
    try {
      const section = mounted.div.querySelector('section');
      expect(section?.className).toContain('space-y-8');
      expect(section?.className).not.toContain('lg:grid');
      expect(section?.className).not.toContain('lg:grid-cols-[7fr_5fr]');
      expect(section?.className).not.toMatch(
        /(^|\s)grid-cols-\[7fr_5fr\](\s|$)/,
      );
      // S1: no grid placement any more - the About Wallets disclosure,
      // the vault card and the watch-only section stack in reading
      // order, so no auto-placement can push the vault card anywhere
      // but below the disclosure.
      const about = [...mounted.div.querySelectorAll('details')].find((el) =>
        el.textContent?.includes('About Wallets'),
      );
      expect(about?.textContent).toContain('About Wallets');
      // Lane 4B (mobile shell): the disclosure summary is a 44px touch
      // target (min-h-11 + py-3.5; jsdom does no layout, so the test
      // asserts the classes that set the height). Same for the inline
      // links in the vault card and the rail below.
      const aboutSummary = about?.querySelector('summary');
      expect(aboutSummary?.className).toContain('min-h-11');
      expect(aboutSummary?.className).toContain('py-3.5');
      // Both Security settings links — the vault-card one and the one
      // inside the (closed) "How accounts work" disclosure — carry
      // the same 44px treatment, so each is a full target when shown.
      // (The disclosure link used to read "security settings" in
      // lowercase; the copy is "Security settings" on both now, so
      // the test asserts the pair instead of casing them apart.)
      const securityLinks = [...mounted.div.querySelectorAll('a[href="/security"]')];
      expect(securityLinks.length).toBe(2);
      for (const link of securityLinks) {
        expect(link.textContent).toContain('Security settings');
        expect(link.className).toContain('py-3.5');
        expect(link.className).toContain('-my-3.5');
      }
      const assetsLink = mounted.div.querySelector('a[href="/assets"]');
      expect(assetsLink?.textContent).toContain('all assets');
      expect(assetsLink?.className).toContain('py-3.5');
      expect(assetsLink?.className).toContain('-my-3.5');
      const addressBookLink = mounted.div.querySelector(
        'a[href="/address-book"]',
      );
      expect(addressBookLink?.textContent).toContain('address book');
      expect(addressBookLink?.className).toContain('py-3.5');
      expect(addressBookLink?.className).toContain('-my-3.5');
      // The backup prompt renders when the vault is not backed up
      // (this setup reads no backup-done flag, so the link shows).
      const backupLink = mounted.div.querySelector(
        'a[href="/mnemonic-backup"]',
      );
      expect(backupLink?.textContent).toContain('Back up your recovery phrase');
      expect(backupLink?.className).toContain('py-3.5');
      expect(backupLink?.className).toContain('-my-3.5');
      const vaultCard = [...mounted.div.querySelectorAll('div[data-slot="card"]')].find(
        (el) => el.textContent?.includes('Your accounts'),
      );
      expect(vaultCard?.textContent).toContain('Your accounts');
      const railHeading = [...mounted.div.querySelectorAll('h2')].find(
        (el) => el.textContent === 'Watch-only wallets',
      );
      const rail = railHeading?.parentElement;
      expect(rail?.textContent).toContain('Watch-only wallets');
      // S3-03: the vault address list is a <ul> of full-width Rows
      // now (one bordered row per chain), still a single column —
      // no grid class, no two-column layout at any width.
      expect(mounted.div.querySelector('dl')).toBeNull();
      const addressesHeading = [...mounted.div.querySelectorAll('h2')].find(
        (el) => el.textContent === 'Addresses for this account',
      );
      let addressesList: Element | null =
        addressesHeading?.nextElementSibling ?? null;
      while (addressesList && addressesList.tagName !== 'UL') {
        addressesList = addressesList.nextElementSibling;
      }
      expect(addressesList?.className).toContain('space-y-2');
      expect(addressesList?.className).not.toContain('lg:grid');
      expect(addressesList?.className).not.toMatch(
        /(^|\s)grid-cols-2(\s|$)/,
      );
      const addressRows = addressesList?.querySelectorAll('li') ?? [];
      expect(addressRows.length).toBe(4);
      for (const row of addressRows) {
        expect(row.className).toContain('rounded-flat border');
      }
      // Watch-only display programme (audit F11): the 59 per-chain
      // "Forget stored key" buttons are gone — forgetting is one
      // two-tap "Forget this wallet" per card now — so the cards list
      // is found by that button instead.
      const list = [...mounted.div.querySelectorAll('ul')].find((el) =>
        [...el.querySelectorAll('button')].some(
          (button) => button.textContent === 'Forget this wallet',
        ),
      );
      expect(list?.className).not.toContain('lg:grid');
      expect(list?.className).not.toContain('lg:grid-cols-1');
      expect(list?.className).not.toContain('lg:grid-cols-2');
      expect(list?.className).toContain('space-y-4');
      expect(list?.className).not.toMatch(/(^|\s)grid-cols-2(\s|$)/);
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('wallet management — accounts list and bulk creation', () => {
  // Lane C, items 7 + 17: one recovery phrase holds many named accounts.
  // The Wallets screen lists them (Account 1, Account 2, …), lets the
  // user create more in bulk, and switches between them — without ever
  // asking them to delete anything.
  function findButton(div: HTMLElement, text: string): HTMLButtonElement {
    const found = [...div.querySelectorAll('button')].find(
      (candidate) => candidate.textContent === text,
    );
    if (!found) throw new Error(`no button with text ${text}`);
    return found as HTMLButtonElement;
  }

  it('lists the accounts with a Current badge and a Switch button', async () => {
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0, 1],
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Account 1');
      expect(mounted.div.textContent).toContain('Account 2');
      expect(mounted.div.textContent).toContain('Current');
      expect(
        [...mounted.div.querySelectorAll('button')].some(
          (candidate) =>
            candidate.textContent === 'Switch to Account 2',
        ),
      ).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });

  it('switching calls selectVaultAccount with the account index', async () => {
    const selectVaultAccount = vi.fn(async () => {});
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0, 1],
      selectVaultAccount,
    });
    const mounted = await mountScreen();
    try {
      await act(async () => {
        findButton(mounted.div, 'Switch to Account 2').click();
      });
      expect(selectVaultAccount).toHaveBeenCalledWith(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('bulk 1/10/50 buttons are 44px wide (Lane G5, F1; S3-02 adds the 1)', async () => {
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0],
    });
    const mounted = await mountScreen();
    try {
      // The "10" label measured 41 px wide live (sm is h-11 px-3,
      // so a two-digit label is only as wide as its glyphs); min-w-11
      // pins both buttons at the 44 px touch width.
      for (const label of ['1 — create 1 account', '10 — create 10 accounts', '50 — create 50 accounts']) {
        const button = mounted.div.querySelector(
          `[aria-label="${label}"]`,
        ) as HTMLButtonElement | null;
        expect(button).not.toBeNull();
        expect(button?.className).toContain('min-w-11');
      }
    } finally {
      await mounted.cleanup();
    }
  });

  it('creates 10 new accounts from the bulk control and names them', async () => {
    const created = Array.from({ length: 10 }, (_, i) => i + 1);
    const createVaultAccounts = vi.fn(async () => created);
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0],
      createVaultAccounts,
    });
    const mounted = await mountScreen();
    try {
      const count = mounted.div.querySelector(
        '#create-accounts-count',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(count, '10');
      });
      // Polish F2 (S3 W5): a bulk create asks first — the first click
      // arms, the second creates.
      await act(async () => {
        findButton(mounted.div, 'Create accounts').click();
      });
      expect(createVaultAccounts).not.toHaveBeenCalled();
      expect(mounted.div.textContent).toContain(
        'Tap again to create 10 accounts',
      );
      await act(async () => {
        findButton(mounted.div, 'Tap again to create 10 accounts').click();
      });
      expect(createVaultAccounts).toHaveBeenCalledWith(10);
      expect(mounted.div.textContent).toContain(
        'Account 2 to Account 11 created',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('quick pick 1 creates one account at once, with no confirm step (S3-02)', async () => {
    // The "1" quick pick is the one-tap path for the common case —
    // a single account still creates immediately (S3 W5).
    const createVaultAccounts = vi.fn(async () => [1]);
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0],
      createVaultAccounts,
    });
    const mounted = await mountScreen();
    try {
      const pick = mounted.div.querySelector(
        '[aria-label="1 — create 1 account"]',
      ) as HTMLButtonElement;
      expect(pick.textContent).toBe('1');
      await act(async () => {
        pick.click();
      });
      expect(createVaultAccounts).toHaveBeenCalledWith(1);
      expect(createVaultAccounts).toHaveBeenCalledTimes(1);
      expect(mounted.div.textContent).toContain('Account 2 created');
    } finally {
      await mounted.cleanup();
    }
  });

  it('quick pick 50 creates 50 accounts', async () => {    const created = Array.from({ length: 50 }, (_, i) => i + 1);
    const createVaultAccounts = vi.fn(async () => created);
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0],
      createVaultAccounts,
    });
    const mounted = await mountScreen();
    try {
      const pick = mounted.div.querySelector(
        '[aria-label="50 — create 50 accounts"]',
      ) as HTMLButtonElement;
      // Polish F2 (S3 W5): a bulk create asks first — the first click
      // arms, the second creates.
      await act(async () => {
        pick.click();
      });
      expect(createVaultAccounts).not.toHaveBeenCalled();
      expect(pick.textContent).toBe('Tap again to create 50');
      await act(async () => {
        pick.click();
      });
      expect(createVaultAccounts).toHaveBeenCalledWith(50);
      expect(mounted.div.textContent).toContain(
        'Account 2 to Account 51 created',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('lists fifty accounts from one recovery phrase (S3-05 state matrix)', async () => {
    // Long content: the list renders every account, not just the
    // first few, and the count line says so.
    const accounts = Array.from({ length: 50 }, (_, i) => i);
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: accounts,
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain(
        '50 accounts from one recovery phrase.',
      );
      expect(mounted.div.textContent).toContain('Account 50');
    } finally {
      await mounted.cleanup();
    }
  });

  it('rejects a count outside 1–50 without calling create', async () => {
    const createVaultAccounts = vi.fn(async () => []);
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0],
      createVaultAccounts,
    });
    const mounted = await mountScreen();
    try {
      const count = mounted.div.querySelector(
        '#create-accounts-count',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(count, '0');
      });
      await act(async () => {
        findButton(mounted.div, 'Create accounts').click();
      });
      expect(createVaultAccounts).not.toHaveBeenCalled();
      expect(mounted.div.textContent).toContain('between 1 and 50');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the error when creating accounts throws (S3-05 state matrix)', async () => {
    // A failed create keeps the count and says what happened, as a
    // role=alert — the input is not lost.
    const createVaultAccounts = vi.fn(async () => {
      throw new Error('cannot create accounts while locked');
    });
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0],
      createVaultAccounts,
    });
    const mounted = await mountScreen();
    try {
      await act(async () => {
        findButton(mounted.div, 'Create accounts').click();
      });
      expect(createVaultAccounts).toHaveBeenCalledWith(1);
      expect(mounted.div.textContent).toContain(
        'cannot create accounts while locked',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the passphrase notice with a link to unlock', async () => {
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0],
      vaultPassphraseNeeded: true,
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('BIP-39 passphrase');
      const link = mounted.div.querySelector(
        'a[href="/lock"]',
      ) as HTMLAnchorElement;
      expect(link).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows an empty state with no vault, and a way to create one', async () => {
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [],
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain(
        "You don't have a wallet yet",
      );
      // Deep Audit 2 (D-F13): with no vault the card subtitle must
      // not claim the vault is "Made from your recovery phrase".
      expect(mounted.div.textContent).toContain(
        'Your accounts live here, made from one recovery phrase.',
      );
      expect(mounted.div.textContent).not.toContain(
        'Made from your recovery phrase.',
      );
      expect(
        mounted.div.querySelector('a[href="/create-wallet"]'),
      ).not.toBeNull();
      expect(mounted.div.querySelector('#vault-account')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('the import empty state says what watching is, what appears, and offers one primary action (S3-04)', async () => {
    // Onboarding empty state: what the area is for, what it looks
    // like with data, one clear primary action. The honest
    // watch-only sentence is unchanged.
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0],
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('No wallets imported');
      expect(mounted.div.textContent).toContain(
        'follow any public address or public key',
      );
      expect(mounted.div.textContent).toContain(
        'Imported wallets appear here, with their balances per chain.',
      );
      expect(mounted.div.textContent).toContain(
        'Watching only shows what is already public on the network — it cannot send.',
      );
      const importLink = mounted.div.querySelector(
        'a[href="/import-wallet"]',
      ) as HTMLAnchorElement | null;
      expect(importLink).not.toBeNull();
      expect(importLink?.textContent).toContain('Import a wallet');
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('wallet management — watch-only balances (Lane B)', () => {
  // Lane B (Finish the Product, 2026-11-23): balances[chain] is
  // vault-shadowed — refreshBalances reads the vault address first —
  // so a watch-only balance never reaches the asset rows while a vault
  // exists. The Wallets screen is where a watch-only account lives as
  // an entity, so its row shows its own balance, fetched for the
  // watched address. Vitalik's address holds 5.799564 ETH (live
  // mainnet value 2026-11-23; the test uses the recorded figure).
  const VITALIK = '0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045';
  const VITALIK_WEI = '5799564000000000000';

  async function flush(): Promise<void> {
    await act(async () => {
      await Promise.resolve();
      await Promise.resolve();
    });
  }

  function setWatchOnlyEth(
    getBalance: ReturnType<typeof vi.fn>,
  ): void {
    vi.mocked(ensureAdapters).mockResolvedValue({
      getAdapter: () => ({ getBalance }),
    } as unknown as Awaited<ReturnType<typeof ensureAdapters>>);
    vi.mocked(useWallet).mockReturnValue({
      xpubs: {
        btc: null,
        eth: {
          chain: 'eth',
          xpub: VITALIK,
          label: 'Vitalik',
          derivedCount: 1,
        },
        trx: null,
        ton: null,
        sol: null,
      },
      addresses: { eth: [{ address: VITALIK }] },
      removeXpub: vi.fn(),
      vaultAccount: { account: 0, index: 0 },
      setVaultAccount: vi.fn(async () => {}),
      vaultAddresses: TEST_ADDRESSES,
      vaultAccounts: [0],
      vaultPassphraseNeeded: false,
      createVaultAccounts: vi.fn(async () => []),
      selectVaultAccount: vi.fn(async () => {}),
    } as unknown as ReturnType<typeof useWallet>);
  }

  function findButton(div: HTMLElement, text: string): HTMLButtonElement {
    const found = [...div.querySelectorAll('button')].find(
      (candidate) => candidate.textContent === text,
    );
    if (!found) throw new Error(`no button with text ${text}`);
    return found as HTMLButtonElement;
  }

  // 1B-F24: jsdom does not toggle a native <details> on summary click,
  // so open it the way the browser would — set open and fire toggle.
  async function openBalances(div: HTMLElement): Promise<void> {
    const details = [...div.querySelectorAll('details')].find((candidate) =>
      candidate
        .querySelector('summary')
        ?.textContent?.includes('show balances'),
    );
    if (!details) throw new Error('no balances disclosure');
    await act(async () => {
      details.open = true;
      details.dispatchEvent(new Event('toggle'));
    });
  }

  it('fetches no balance while the disclosure is closed (1B-F24)', async () => {
    const getBalance = vi.fn(async () => ({
      status: 'ok',
      data: { valueBaseUnits: VITALIK_WEI },
    }));
    setWatchOnlyEth(getBalance);
    const mounted = await mountScreen();
    try {
      await flush();
      expect(getBalance).not.toHaveBeenCalled();
      await openBalances(mounted.div);
      await flush();
      expect(getBalance).toHaveBeenCalledWith(VITALIK);
      expect(mounted.div.textContent).toContain('5.799564 ETH');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows Loading balance… while the balance is being fetched (S3-05 state matrix)', async () => {
    // The row mounts in its loading state before the adapter
    // resolves, then shows the balance.
    let resolveBalance:
      | ((value: { status: 'ok'; data: { valueBaseUnits: string } }) => void)
      | null = null;
    const getBalance = vi.fn(
      () =>
        new Promise<{ status: 'ok'; data: { valueBaseUnits: string } }>(
          (resolve) => {
            resolveBalance = resolve;
          },
        ),
    );
    setWatchOnlyEth(getBalance);
    const mounted = await mountScreen();
    try {
      await openBalances(mounted.div);
      expect(mounted.div.textContent).toContain('Loading balance…');
      await act(async () => {
        if (resolveBalance === null) {
          throw new Error('balance fetch never started');
        }
        resolveBalance({
          status: 'ok',
          data: { valueBaseUnits: VITALIK_WEI },
        });
      });
      await flush();
      expect(mounted.div.textContent).toContain('5.799564 ETH');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the watched address balance on its row', async () => {
    const getBalance = vi.fn(async () => ({
      status: 'ok',
      data: { valueBaseUnits: VITALIK_WEI },
    }));
    setWatchOnlyEth(getBalance);
    const mounted = await mountScreen();
    try {
      await openBalances(mounted.div);
      await flush();
      expect(getBalance).toHaveBeenCalledWith(VITALIK);
      expect(mounted.div.textContent).toContain('5.799564 ETH');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows an honest failure with a retry that refetches', async () => {
    const getBalance = vi.fn()
      .mockResolvedValueOnce({ status: 'error', reason: 'rate-limited' })
      .mockResolvedValue({
        status: 'ok',
        data: { valueBaseUnits: VITALIK_WEI },
      });
    setWatchOnlyEth(getBalance);
    const mounted = await mountScreen();
    try {
      await openBalances(mounted.div);
      await flush();
      expect(mounted.div.textContent).toContain('Could not load balance');
      expect(getBalance).toHaveBeenCalledTimes(1);
      await act(async () => {
        findButton(mounted.div, 'Retry balance').click();
      });
      await flush();
      expect(getBalance).toHaveBeenCalledTimes(2);
      expect(mounted.div.textContent).toContain('5.799564 ETH');
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('wallet management — export list search (Lane 6)', () => {
  it('filters the 95-chain export list by name and shows the count', async () => {
    setWallet(vi.fn(async () => {}));
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('95 of 95 chains');
      const input =
        mounted.div.querySelector<HTMLInputElement>('#export-chain-search');
      expect(input).not.toBeNull();
      await act(async () => {
        setInputValue(input!, 'gnosis');
      });
      expect(mounted.div.textContent).toContain('1 of 95 chains');
      expect(mounted.div.textContent).toContain('Gnosis');
      // Zora is export-list-only, so it must be gone after filtering.
      expect(mounted.div.textContent).not.toContain('Zora');
    } finally {
      await mounted.cleanup();
    }
  });

  it('labels each watch-only card Watch-only', async () => {
    vi.mocked(useWallet).mockReturnValue({
      xpubs: {
        btc: null,
        eth: null,
        trx: null,
        ton: null,
        sol: {
          chain: 'sol',
          xpub: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
          label: '',
          derivedCount: 1,
        },
      },
      removeXpub: vi.fn(),
      vaultAccount: { account: 0, index: 0 },
      setVaultAccount: vi.fn(async () => {}),
      vaultAddresses: TEST_ADDRESSES,
      vaultAccounts: [0],
      vaultPassphraseNeeded: false,
      createVaultAccounts: vi.fn(async () => []),
      selectVaultAccount: vi.fn(async () => {}),
    } as unknown as ReturnType<typeof useWallet>);
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Solana');
      expect(mounted.div.textContent).toContain('Watch-only');
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('wallet management — backup-completion state (S3-A, F28)', () => {
  it('shows a Backed up badge once the phrase was revealed or shares were created', async () => {
    writeBackupDone();
    setWallet(vi.fn(async () => {}));
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Backed up');
      expect(mounted.div.textContent).not.toContain(
        'Back up your recovery phrase',
      );
    } finally {
      await mounted.cleanup();
      clearBackupDone();
    }
  });

  it('nudges to the Backup screen while the wallet is not backed up', async () => {
    clearBackupDone();
    setWallet(vi.fn(async () => {}));
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).not.toContain('Backed up');
      const link = mounted.div.querySelector(
        'a[href="/mnemonic-backup"]',
      ) as HTMLAnchorElement | null;
      expect(link).not.toBeNull();
      expect(link?.textContent).toContain('Back up your recovery phrase');
    } finally {
      await mounted.cleanup();
      clearBackupDone();
    }
  });

  it('shows neither badge nor nudge without a vault', async () => {
    writeBackupDone();
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, { vaultAccounts: [] });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).not.toContain('Backed up');
      expect(mounted.div.textContent).not.toContain(
        'Back up your recovery phrase',
      );
    } finally {
      await mounted.cleanup();
      clearBackupDone();
    }
  });
});

describe('wallet management — address identicons (Lane P2-C, M6)', () => {
  function setWalletWithXpubs(xpubs: Record<string, unknown>): void {
    vi.mocked(useWallet).mockReturnValue({
      xpubs,
      removeXpub: vi.fn(),
      vaultAccount: { account: 0, index: 0 },
      setVaultAccount: vi.fn(async () => {}),
      vaultAddresses: TEST_ADDRESSES,
      vaultAccounts: [0],
      vaultPassphraseNeeded: false,
      createVaultAccounts: vi.fn(async () => []),
      selectVaultAccount: vi.fn(async () => {}),
    } as unknown as ReturnType<typeof useWallet>);
  }

  // The watch-only section, scoped so the vault card's own identicons
  // (the TON/SOL export rows below) never leak into the count.
  // S1: the rail classes are gone - the section is found by its heading.
  function watchOnlyRail(div: HTMLDivElement): Element | null {
    const heading = [...div.querySelectorAll('h2')].find(
      (el) => el.textContent === 'Watch-only wallets',
    );
    return heading?.parentElement ?? null;
  }

  it('pairs a watch-only address import with its identicon', async () => {
    // SOL's stored value is always the address itself — it gets an
    // identicon beside the truncated value.
    setWalletWithXpubs({
      btc: null,
      eth: null,
      trx: null,
      ton: null,
      sol: {
        chain: 'sol',
        xpub: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
        label: '',
        derivedCount: 1,
      },
    });
    const mounted = await mountScreen();
    try {
      const rail = watchOnlyRail(mounted.div);
      expect(rail?.textContent).toContain('Watch-only wallets');
      expect(rail?.textContent).toContain('4uQeVj5tqViQ');
      expect(
        rail?.querySelectorAll('svg[data-testid="address-identicon"]'),
      ).toHaveLength(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('gives no identicon to a stored extended public key', async () => {
    // An xpub is a key, not an address — the identicon belongs on
    // address displays only.
    setWalletWithXpubs({
      btc: {
        chain: 'btc',
        xpub: 'xpub6TestBtc1234567890abcdef',
        label: '',
        derivedCount: 1,
      },
      eth: null,
      trx: null,
      ton: null,
    });
    const mounted = await mountScreen();
    try {
      const rail = watchOnlyRail(mounted.div);
      // The card shows the truncated key (shortXpub), not the full one.
      expect(rail?.textContent).toContain('xpub6TestBtc');
      expect(
        rail?.querySelectorAll('svg[data-testid="address-identicon"]'),
      ).toHaveLength(0);
    } finally {
      await mounted.cleanup();
    }
  });

  it('pairs the TON vault address in the export list with its identicon', async () => {
    setWallet(vi.fn(async () => {}));
    const mounted = await mountScreen();
    try {
      const disclosure = [...mounted.div.querySelectorAll('details')].find(
        (details) =>
          details.textContent?.includes('Show the extended public keys'),
      );
      expect(disclosure).not.toBeUndefined();
      // Lane 4B (mobile shell): the disclosure summary is a 44px touch
      // target (min-h-11 + py-3.5; jsdom does no layout).
      const xpubSummary = disclosure?.querySelector('summary');
      expect(xpubSummary?.className).toContain('min-h-11');
      expect(xpubSummary?.className).toContain('py-3.5');
      expect(disclosure?.textContent).toContain('UQTestTonAddress');
      // TON has a vault address here; SOL has none (TEST_ADDRESSES
      // has no sol entry), so exactly one identicon in the list.
      expect(
        disclosure?.querySelectorAll('svg[data-testid="address-identicon"]'),
      ).toHaveLength(1);
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('wallet management — rename and per-account delete', () => {
  // Lane E, item 4a: an account can be renamed (the name shows in the
  // list and in the Switch button, with its default beside it) and
  // deleted with a two-tap confirm, like Delete vault and the address
  // book's Remove. Deleting the Current account moves Current; the
  // only account has no Delete button at all.
  function rowFor(div: HTMLElement, text: string): HTMLLIElement {
    const row = [...div.querySelectorAll('li')].find((candidate) =>
      candidate.textContent?.includes(text),
    );
    if (!row) throw new Error(`no account row containing ${text}`);
    return row as HTMLLIElement;
  }

  function buttonIn(row: HTMLElement, text: string): HTMLButtonElement {
    const found = [...row.querySelectorAll('button')].find(
      (candidate) => candidate.textContent === text,
    );
    if (!found) throw new Error(`no button with text ${text}`);
    return found as HTMLButtonElement;
  }

  it('shows a custom name in the list and the Switch button', async () => {
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0, 1],
      vaultAccountNames: { 1: 'Trading' },
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Trading');
      // The default stays visible beside the custom name.
      expect(rowFor(mounted.div, 'Trading').textContent).toContain(
        'Account 2',
      );
      expect(
        [...mounted.div.querySelectorAll('button')].some(
          (candidate) => candidate.textContent === 'Switch to Trading',
        ),
      ).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });

  it('renames an account from the inline editor', async () => {
    const renameVaultAccount = vi.fn();
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0, 1],
      renameVaultAccount,
    });
    const mounted = await mountScreen();
    try {
      await act(async () => {
        buttonIn(rowFor(mounted.div, 'Account 2'), 'Rename').click();
      });
      const input = mounted.div.querySelector(
        '#rename-account-1',
      ) as HTMLInputElement;
      expect(input).not.toBeNull();
      expect(input.value).toBe('Account 2');
      await act(async () => {
        setInputValue(input, 'Savings');
      });
      await act(async () => {
        buttonIn(rowFor(mounted.div, 'Account 2'), 'Save name').click();
      });
      expect(renameVaultAccount).toHaveBeenCalledWith(1, 'Savings');
      expect(
        mounted.div.querySelector('#rename-account-1'),
      ).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('cancelling a rename leaves the name unchanged', async () => {
    const renameVaultAccount = vi.fn();
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0, 1],
      renameVaultAccount,
    });
    const mounted = await mountScreen();
    try {
      await act(async () => {
        buttonIn(rowFor(mounted.div, 'Account 2'), 'Rename').click();
      });
      await act(async () => {
        buttonIn(rowFor(mounted.div, 'Account 2'), 'Cancel').click();
      });
      expect(renameVaultAccount).not.toHaveBeenCalled();
      expect(
        mounted.div.querySelector('#rename-account-1'),
      ).toBeNull();
      expect(mounted.div.textContent).toContain('Account 2');
    } finally {
      await mounted.cleanup();
    }
  });

  it('a blank rename clears the custom name', async () => {
    const renameVaultAccount = vi.fn();
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0, 1],
      vaultAccountNames: { 1: 'Trading' },
      renameVaultAccount,
    });
    const mounted = await mountScreen();
    try {
      await act(async () => {
        buttonIn(rowFor(mounted.div, 'Trading'), 'Rename').click();
      });
      const input = mounted.div.querySelector(
        '#rename-account-1',
      ) as HTMLInputElement;
      expect(input.value).toBe('Trading');
      await act(async () => {
        setInputValue(input, '   ');
      });
      await act(async () => {
        // The editor row no longer contains 'Trading' in its text, so
        // scope from the input instead of re-finding the row by name.
        buttonIn(
          input.closest('li') as HTMLLIElement,
          'Save name',
        ).click();
      });
      expect(renameVaultAccount).toHaveBeenCalledWith(1, '');
    } finally {
      await mounted.cleanup();
    }
  });

  it('deleting a non-current account takes two taps', async () => {
    const deleteVaultAccount = vi.fn(async () => ({
      ok: true as const,
      current: 0,
    }));
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0, 1],
      deleteVaultAccount,
    });
    const mounted = await mountScreen();
    try {
      await act(async () => {
        buttonIn(rowFor(mounted.div, 'Account 2'), 'Delete').click();
      });
      expect(deleteVaultAccount).not.toHaveBeenCalled();
      expect(
        buttonIn(rowFor(mounted.div, 'Account 2'), 'Tap again to delete'),
      ).not.toBeNull();
      await act(async () => {
        buttonIn(
          rowFor(mounted.div, 'Account 2'),
          'Tap again to delete',
        ).click();
      });
      expect(deleteVaultAccount).toHaveBeenCalledWith(1);
      expect(mounted.div.textContent).toContain('Account 2 deleted.');
    } finally {
      await mounted.cleanup();
    }
  });

  it('deleting the current account says where Current moves', async () => {
    const deleteVaultAccount = vi.fn(async () => ({
      ok: true as const,
      current: 0,
    }));
    setWallet(vi.fn(async () => {}), { account: 1, index: 0 }, {
      vaultAccounts: [0, 1],
      deleteVaultAccount,
    });
    const mounted = await mountScreen();
    try {
      await act(async () => {
        buttonIn(rowFor(mounted.div, 'Account 2'), 'Delete').click();
      });
      await act(async () => {
        buttonIn(
          rowFor(mounted.div, 'Account 2'),
          'Tap again to delete',
        ).click();
      });
      expect(deleteVaultAccount).toHaveBeenCalledWith(1);
      expect(mounted.div.textContent).toContain(
        'Account 2 deleted. Current account is now Account 1.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('offers no Delete button for the only account, and points at Delete vault', async () => {
    setWallet(vi.fn(async () => {}), { account: 0, index: 0 }, {
      vaultAccounts: [0],
    });
    const mounted = await mountScreen();
    try {
      expect(
        [...mounted.div.querySelectorAll('button')].some(
          (candidate) => candidate.textContent === 'Delete',
        ),
      ).toBe(false);
      expect(mounted.div.textContent).toContain(
        'This is your only account.',
      );
      expect(
        mounted.div.querySelector('a[href="/security"]'),
      ).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });
});
