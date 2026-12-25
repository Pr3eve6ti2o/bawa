// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import { CreateWalletScreen } from './create-wallet';
import { createWallet } from '../wallet/core';
import { loadCore } from '../engine/boundary';
import { createVault, hasVault } from '../wallet/vault';
import { readBackupDone } from '../wallet/backup-state';
import { isPassphraseUsed } from '../wallet/passphrase';
import { useWallet } from '../state/wallet-context';

vi.mock('../wallet/core', () => ({
  createWallet: vi.fn(),
}));

vi.mock('../wallet/vault', () => ({
  createVault: vi.fn(),
  hasVault: vi.fn(),
}));

vi.mock('../engine/boundary', () => ({
  loadCore: vi.fn(),
}));

const mockRefreshVaultAccounts = vi.fn();
const mockResetReceiveRotation = vi.fn();

vi.mock('../state/wallet-context', () => ({
  useWallet: vi.fn(),
}));

// Disposable test mnemonic — never a real secret.
const TEST_MNEMONIC = [...Array(23).fill('abandon'), 'about'].join(' ');
const TEST_PASSWORD = 'correct horse battery staple';
const TEST_ADDRESSES = {
  btc: ['bc1qtest'],
  eth: ['0xTestEthAddress'],
  trx: ['TTestTrxAddress'],
  ton: ['UQTestTonAddress'],
};

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

function setInputValue(input: HTMLInputElement, value: string): void {
  const setter = Object.getOwnPropertyDescriptor(
    window.HTMLInputElement.prototype,
    'value',
  )?.set;
  if (!setter) throw new Error('no input value setter');
  setter.call(input, value);
  input.dispatchEvent(new Event('input', { bubbles: true }));
}

function findButton(div: HTMLDivElement, text: string): HTMLButtonElement {
  const button = [...div.querySelectorAll('button')].find(
    (candidate) => candidate.textContent === text,
  );
  expect(button).not.toBeUndefined();
  return button as HTMLButtonElement;
}

// handleGenerate/handleConfirm yield to the event loop between stages
// (yieldFrame); act() does not flush those timers, so let them run.
async function settle(ms = 200): Promise<void> {
  await act(async () => {
    await new Promise((resolve) => setTimeout(resolve, ms));
  });
}

async function mountScreen() {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter initialEntries={['/create-wallet']}>
        <CreateWalletScreen />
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

async function fillPasswords(div: HTMLDivElement) {
  const password = div.querySelector('#vault-password') as HTMLInputElement;
  const confirm = div.querySelector('#vault-password-confirm') as HTMLInputElement;
  await act(async () => {
    setInputValue(password, TEST_PASSWORD);
    setInputValue(confirm, TEST_PASSWORD);
  });
}


// Lane B (Phase 2): step 2 now opens with a Rabby-style risk check — the
// phrase is not rendered until all three boxes are ticked and the user
// continues. Every flow that reaches the phrase screen goes through this.
async function acknowledgeRisk(div: HTMLDivElement) {
  await act(async () => {
    const boxes = [...div.querySelectorAll('[id^="risk-check-"]')];
    expect(boxes.length).toBe(3);
    boxes.forEach((box) => (box as HTMLButtonElement).click());
  });
  await act(async () => {
    findButton(div, 'Show phrase').click();
  });
  await act(async () => {
    findButton(div, 'Reveal phrase').click();
  });
  await settle();
}

async function generate(div: HTMLDivElement) {
  await fillPasswords(div);
  await act(async () => {
    findButton(div, 'Generate recovery phrase').click();
  });
  await settle();
  await acknowledgeRisk(div);
}

beforeEach(() => {
  vi.clearAllMocks();
  localStorage.clear();
  sessionStorage.clear();
  vi.mocked(createWallet).mockResolvedValue(TEST_MNEMONIC);
  vi.mocked(createVault).mockResolvedValue(undefined);
  vi.mocked(hasVault).mockReturnValue(false);
  vi.mocked(loadCore).mockResolvedValue(undefined as unknown as Awaited<ReturnType<typeof loadCore>>);
  mockRefreshVaultAccounts.mockResolvedValue(undefined);
  mockResetReceiveRotation.mockClear();
  vi.mocked(useWallet).mockReturnValue({
    vaultAddresses: TEST_ADDRESSES,
    refreshVaultAccounts: mockRefreshVaultAccounts,
    resetReceiveRotation: mockResetReceiveRotation,
  } as unknown as ReturnType<typeof useWallet>);
});

describe('create wallet screen', () => {
  it('gives the watch-only link a 44px touch target', async () => {
    const { div, cleanup } = await mountScreen();
    try {
      const link = div.querySelector('a[href="/import-wallet?mode=watch-only"]');
      expect(link).not.toBeNull();
      expect(link?.classList.contains('py-3.5')).toBe(true);
      expect(link?.classList.contains('-my-3.5')).toBe(true);
    } finally {
      await cleanup();
    }
  });

  it('shows an accessible stepper for the real step state', async () => {
    const mounted = await mountScreen();
    try {
      const stepper = mounted.div.querySelector('ol[aria-label="Creation progress"]');
      expect(stepper).not.toBeNull();
      expect(stepper?.textContent).toContain('Password');
      expect(stepper?.textContent).toContain('Phrase');
      expect(stepper?.textContent).not.toContain('Recovery phrase');
      expect(stepper?.textContent).toContain('Confirm');
      expect(stepper?.textContent).toContain('Done');
      const current = stepper?.querySelector('[aria-current="step"]');
      expect(current?.textContent).toContain('Password');
      const bar = mounted.div.querySelector('[role="progressbar"]');
      expect(bar?.getAttribute('aria-valuenow')).toBe('1');
      expect(bar?.getAttribute('aria-valuemax')).toBe('4');
      // Text diet: semantics kept, visual bar gone.
      expect(bar?.classList.contains('sr-only')).toBe(true);
      // Passphrase sits behind the Advanced disclosure, closed by default.
      const advanced = [...mounted.div.querySelectorAll('details')].find((d) =>
        d.querySelector('summary')?.textContent?.includes('Advanced'),
      );
      expect(advanced).not.toBeUndefined();
      expect(advanced?.open).toBe(false);
      expect(advanced?.querySelector('#vault-passphrase')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('labels the extra field BIP-39 passphrase and warns it changes the wallet', async () => {
    // W-07 (audit fix): the label was "Recovery passphrase", which is
    // misleading — it is a BIP-39 passphrase, not a recovery aid — and
    // the helper said only "you'll need it to restore". The same 24
    // words with a different passphrase open a different wallet.
    const mounted = await mountScreen();
    try {
      const label = mounted.div.querySelector('label[for="vault-passphrase"]');
      expect(label?.textContent).toContain('BIP-39 passphrase (optional)');
      expect(mounted.div.textContent).toContain(
        'Different passphrase = different wallet',
      );
      expect(mounted.div.textContent).toContain('Not your vault password');
    } finally {
      await mounted.cleanup();
    }
  });

  it('empty password is not a silent default: acknowledgement required', async () => {
    const mounted = await mountScreen();
    try {
      // Warning + acknowledgement are visible while both fields empty.
      expect(mounted.div.textContent).toContain(
        'anyone with this device or a copy of its browser storage can open this wallet and spend from it',
      );
      const box = mounted.div.querySelector(
        '#no-password-acknowledgement',
      ) as HTMLInputElement | null;
      expect(box).not.toBeNull();
      // Submitting empty without ticking generates nothing.
      await act(async () => {
        findButton(mounted.div, 'Generate recovery phrase').click();
      });
      await settle();
      expect(createWallet).not.toHaveBeenCalled();
      expect(mounted.div.textContent).toContain('tick the box');
      // Ticking makes the deliberate no-password choice proceed.
      await act(async () => {
        box?.click();
      });
      await act(async () => {
        findButton(mounted.div, 'Generate recovery phrase').click();
      });
      await settle();
      expect(createWallet).toHaveBeenCalledTimes(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('typing a password removes the acknowledgement requirement', async () => {
    const mounted = await mountScreen();
    try {
      await fillPasswords(mounted.div);
      expect(
        mounted.div.querySelector('#no-password-acknowledgement'),
      ).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('blocks generation when the passwords do not match', async () => {
    const mounted = await mountScreen();
    try {
      const password = mounted.div.querySelector('#vault-password') as HTMLInputElement;
      const confirm = mounted.div.querySelector(
        '#vault-password-confirm',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(password, TEST_PASSWORD);
        setInputValue(confirm, 'a different password');
      });
      await act(async () => {
        findButton(mounted.div, 'Generate recovery phrase').click();
      });
      await settle();
      expect(createWallet).not.toHaveBeenCalled();
      expect(mounted.div.textContent).toContain('Passwords do not match.');
    } finally {
      await mounted.cleanup();
    }
  });

  it('blocks progress when confirmation words are wrong', async () => {
    const mounted = await mountScreen();
    try {
      await generate(mounted.div);
      expect(mounted.div.textContent).toContain('Write down your recovery phrase');
      await act(async () => {
        findButton(mounted.div, 'Written down').click();
      });
      const inputs = [...mounted.div.querySelectorAll('input[id^="confirm-word-"]')];
      expect(inputs.length).toBe(3);
      await act(async () => {
        inputs.forEach((input) =>
          setInputValue(input as HTMLInputElement, 'wrongword'),
        );
      });
      await act(async () => {
        findButton(mounted.div, 'Create wallet').click();
      });
      await settle();
      expect(createVault).not.toHaveBeenCalled();
      expect(mounted.div.textContent).toContain('do not match your phrase');
    } finally {
      await mounted.cleanup();
    }
  });

  it('gives every risk checkbox a 44px label target (1B-F06)', async () => {
    const mounted = await mountScreen();
    try {
      // Stop on the risk step itself: generate() acknowledges it
      // and moves on, so do its first half only.
      await fillPasswords(mounted.div);
      await act(async () => {
        findButton(mounted.div, 'Generate recovery phrase').click();
      });
      await settle();
      const labels = [
        ...mounted.div.querySelectorAll('label[for^="risk-check-"]'),
      ];
      expect(labels.length).toBe(3);
      // The checkbox itself is 24px, below the 44px bar — the label
      // is the touch target, so it must clear the bar even when its
      // text is a single line.
      for (const label of labels) {
        expect(label.className).toContain('min-h-11');
      }
    } finally {
      await mounted.cleanup();
    }
  });

  it('creates the vault with all thirty profileIds and clears the words', async () => {
    const mounted = await mountScreen();
    try {
      await generate(mounted.div);
      await act(async () => {
        findButton(mounted.div, 'Written down').click();
      });
      const words = TEST_MNEMONIC.split(' ');
      const inputs = [...mounted.div.querySelectorAll('input[id^="confirm-word-"]')];
      expect(inputs.length).toBe(3);
      await act(async () => {
        inputs.forEach((input) => {
          const position = Number(
            (input as HTMLInputElement).id.replace('confirm-word-', ''),
          );
          setInputValue(input as HTMLInputElement, words[position] as string);
        });
      });
      await act(async () => {
        findButton(mounted.div, 'Create wallet').click();
      });
      await settle();
      expect(createVault).toHaveBeenCalledTimes(1);
      expect(createVault).toHaveBeenCalledWith(TEST_MNEMONIC, TEST_PASSWORD, [
        'bawa-btc-bip84-v1',
        'bawa-evm-bip44-v1',
        'bawa-trx-bip44-v1',
        'bawa-ton-v4r2-v1',
        'bawa-sol-bip44-v1',
        'bawa-ltc-bip84-v1',
        'bawa-doge-bip44-v1',
        'bawa-cosmos-bip44-v1',
        'bawa-osmosis-bip44-v1',
        'bawa-xrp-bip44-v1',
        'bawa-stellar-bip44-v1',
        'bawa-polkadot-bip44-v1',
        'bawa-near-bip44-v1',
        'bawa-aptos-bip44-v1',
        'bawa-tezos-bip44-v1',
        'bawa-algorand-bip44-v1',
        'bawa-hedera-bip44-v1',
        'bawa-injective-bip44-v1',
        'bawa-celestia-bip44-v1',
        'bawa-dydx-bip44-v1',
        'bawa-seicosmos-bip44-v1',
        'bawa-axelar-bip44-v1',
        'bawa-noble-bip44-v1',
        'bawa-juno-bip44-v1',
        'bawa-cardano-cip1852-v1',
        'bawa-kaspa-bip44-v1',
        'bawa-starknet-bip44-v1',
        'bawa-sui-bip44-v1',
        'bawa-provenance-bip44-v1',
        'bawa-hyperliquid-bip44-v1',
      ], '');
      expect(mockRefreshVaultAccounts).toHaveBeenCalledTimes(1);
      // S3-A follow-up: Create completed, so the backup-done flag is
      // set — Wallets shows "Backup step done" instead of the nudge.
      expect(readBackupDone()).toBe(true);
      // The mnemonic is cleared: no recovery word is shown any more.
      expect(mounted.div.textContent).not.toContain('abandon');
      expect(mounted.div.textContent).toContain('Your wallet is ready');
      // Batch 4 ready step: chains summary + next actions, no raw
      // address dump.
      const text = mounted.div.textContent as string;
      expect(text).not.toContain('chains ready');
      expect(text).not.toContain('each network has its own address');
      expect(text).not.toContain(TEST_ADDRESSES.btc[0]);
      expect(text).not.toContain(TEST_ADDRESSES.eth[0]);
      expect(mounted.div.querySelector('a[href="/"]')?.textContent).toContain('Go to wallet');
      expect(mounted.div.querySelector('a[href="/receive"]')).not.toBeNull();
      const bar = mounted.div.querySelector('[role="progressbar"]');
      expect(bar?.getAttribute('aria-valuenow')).toBe('4');
    } finally {
      await mounted.cleanup();
    }
  });

  it('offers to continue to a pending send link from the ready screen', async () => {
    // (UI/UX round 2, deep-link fix): the wallet was created from a
    // shared payment link — the ready screen must offer to continue
    // to Send with that payment filled in, not drop the link.
    sessionStorage.setItem(
      'bawa-pending-send-link',
      'chain=eth&to=0x742d35Cc6634C0532925a3b844Bc454e4438f44e&amount=0.5',
    );
    const mounted = await mountScreen();
    try {
      await generate(mounted.div);
      await act(async () => {
        findButton(mounted.div, 'Written down').click();
      });
      const words = TEST_MNEMONIC.split(' ');
      const inputs = [...mounted.div.querySelectorAll('input[id^="confirm-word-"]')];
      expect(inputs.length).toBe(3);
      await act(async () => {
        inputs.forEach((input) => {
          const position = Number(
            (input as HTMLInputElement).id.replace('confirm-word-', ''),
          );
          setInputValue(input as HTMLInputElement, words[position] as string);
        });
      });
      await act(async () => {
        findButton(mounted.div, 'Create wallet').click();
      });
      await settle();
      expect(mounted.div.textContent).toContain('Your wallet is ready');
      const link = mounted.div.querySelector(
        'a[href="/send?chain=eth&to=0x742d35Cc6634C0532925a3b844Bc454e4438f44e&amount=0.5"]',
      );
      expect(link).not.toBeNull();
      expect(link?.textContent).toContain('Continue to send');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no continue-to-send link without a pending send link', async () => {
    const mounted = await mountScreen();
    try {
      await generate(mounted.div);
      await act(async () => {
        findButton(mounted.div, 'Written down').click();
      });
      const words = TEST_MNEMONIC.split(' ');
      const inputs = [...mounted.div.querySelectorAll('input[id^="confirm-word-"]')];
      await act(async () => {
        inputs.forEach((input) => {
          const position = Number(
            (input as HTMLInputElement).id.replace('confirm-word-', ''),
          );
          setInputValue(input as HTMLInputElement, words[position] as string);
        });
      });
      await act(async () => {
        findButton(mounted.div, 'Create wallet').click();
      });
      await settle();
      expect(mounted.div.textContent).toContain('Your wallet is ready');
      expect(mounted.div.textContent).not.toContain('Continue to send');
    } finally {
      await mounted.cleanup();
    }
  });

  it('stays on step 3 when address derivation fails', async () => {
    const mounted = await mountScreen();
    try {
      await generate(mounted.div);
      await act(async () => {
        findButton(mounted.div, 'Written down').click();
      });
      const words = TEST_MNEMONIC.split(' ');
      const inputs = [...mounted.div.querySelectorAll('input[id^="confirm-word-"]')];
      expect(inputs.length).toBe(3);
      await act(async () => {
        inputs.forEach((input) => {
          const position = Number(
            (input as HTMLInputElement).id.replace('confirm-word-', ''),
          );
          setInputValue(input as HTMLInputElement, words[position] as string);
        });
      });
      mockRefreshVaultAccounts.mockRejectedValueOnce(new Error('refresh failed'));
      await act(async () => {
        findButton(mounted.div, 'Create wallet').click();
      });
      await settle();
      expect(createVault).toHaveBeenCalledTimes(1);
      expect(mockRefreshVaultAccounts).toHaveBeenCalledTimes(1);
      // A new phrase starts HD receive rotation at index 0.
      expect(mockResetReceiveRotation).toHaveBeenCalledTimes(1);
      // Create did not complete: the backup-done flag stays unset.
      expect(readBackupDone()).toBe(false);
      const bar = mounted.div.querySelector('[role="progressbar"]');
      expect(bar?.getAttribute('aria-valuenow')).toBe('3');
      const text = mounted.div.textContent as string;
      expect(text).toContain('could not be saved');
      expect(text).not.toContain('Your wallet is ready');
    } finally {
      await mounted.cleanup();
    }
  });

  it('stays on step 3 when vault creation fails', async () => {
    const mounted = await mountScreen();
    try {
      await generate(mounted.div);
      await act(async () => {
        findButton(mounted.div, 'Written down').click();
      });
      const words = TEST_MNEMONIC.split(' ');
      const inputs = [...mounted.div.querySelectorAll('input[id^="confirm-word-"]')];
      expect(inputs.length).toBe(3);
      await act(async () => {
        inputs.forEach((input) => {
          const position = Number(
            (input as HTMLInputElement).id.replace('confirm-word-', ''),
          );
          setInputValue(input as HTMLInputElement, words[position] as string);
        });
      });
      vi.mocked(createVault).mockRejectedValueOnce(new Error('save failed'));
      await act(async () => {
        findButton(mounted.div, 'Create wallet').click();
      });
      await settle();
      expect(createVault).toHaveBeenCalledTimes(1);
      expect(mockRefreshVaultAccounts).not.toHaveBeenCalled();
      // Create did not complete: the backup-done flag stays unset.
      expect(readBackupDone()).toBe(false);
      const bar = mounted.div.querySelector('[role="progressbar"]');
      expect(bar?.getAttribute('aria-valuenow')).toBe('3');
      const text = mounted.div.textContent as string;
      expect(text).toContain('could not be saved');
      expect(text).not.toContain('Your wallet is ready');
    } finally {
      await mounted.cleanup();
    }
  });

  it('passes a passphrase to the vault and records that one is used', async () => {
    const mounted = await mountScreen();
    try {
      await fillPasswords(mounted.div);
      const passphrase = mounted.div.querySelector(
        '#vault-passphrase',
      ) as HTMLInputElement;
      expect(passphrase).not.toBeNull();
      await act(async () => {
        setInputValue(passphrase, 'TREZOR');
      });
      await act(async () => {
        findButton(mounted.div, 'Generate recovery phrase').click();
      });
      await settle();
      await acknowledgeRisk(mounted.div);
      await act(async () => {
        findButton(mounted.div, 'Written down').click();
      });
      const words = TEST_MNEMONIC.split(' ');
      const inputs = [...mounted.div.querySelectorAll('input[id^="confirm-word-"]')];
      await act(async () => {
        inputs.forEach((input) => {
          const position = Number(
            (input as HTMLInputElement).id.replace('confirm-word-', ''),
          );
          setInputValue(input as HTMLInputElement, words[position] as string);
        });
      });
      await act(async () => {
        findButton(mounted.div, 'Create wallet').click();
      });
      await settle();
      expect(createVault).toHaveBeenCalledWith(TEST_MNEMONIC, TEST_PASSWORD, [
        'bawa-btc-bip84-v1',
        'bawa-evm-bip44-v1',
        'bawa-trx-bip44-v1',
        'bawa-ton-v4r2-v1',
        'bawa-sol-bip44-v1',
        'bawa-ltc-bip84-v1',
        'bawa-doge-bip44-v1',
        'bawa-cosmos-bip44-v1',
        'bawa-osmosis-bip44-v1',
        'bawa-xrp-bip44-v1',
        'bawa-stellar-bip44-v1',
        'bawa-polkadot-bip44-v1',
        'bawa-near-bip44-v1',
        'bawa-aptos-bip44-v1',
        'bawa-tezos-bip44-v1',
        'bawa-algorand-bip44-v1',
        'bawa-hedera-bip44-v1',
        'bawa-injective-bip44-v1',
        'bawa-celestia-bip44-v1',
        'bawa-dydx-bip44-v1',
        'bawa-seicosmos-bip44-v1',
        'bawa-axelar-bip44-v1',
        'bawa-noble-bip44-v1',
        'bawa-juno-bip44-v1',
        'bawa-cardano-cip1852-v1',
        'bawa-kaspa-bip44-v1',
        'bawa-starknet-bip44-v1',
        'bawa-sui-bip44-v1',
        'bawa-provenance-bip44-v1',
        'bawa-hyperliquid-bip44-v1',
      ], 'TREZOR');
      expect(isPassphraseUsed()).toBe(true);
      expect(mounted.div.textContent).toContain('Your wallet is ready');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the risk check before the recovery phrase and hides the phrase until acknowledged', async () => {
    const mounted = await mountScreen();
    try {
      // Drive generation without the acknowledgeRisk helper: the phrase
      // must not be shown yet.
      await fillPasswords(mounted.div);
      await act(async () => {
        findButton(mounted.div, 'Generate recovery phrase').click();
      });
      await settle();
      expect(mounted.div.textContent).toContain('Before you see your phrase');
      expect(mounted.div.textContent).not.toContain('abandon');
      expect(mounted.div.textContent).not.toContain('Written down');
      const boxes = [...mounted.div.querySelectorAll('[id^="risk-check-"]')];
      expect(boxes.length).toBe(3);
      const continueButton = findButton(
        mounted.div,
        'Show phrase',
      );
      expect(continueButton.disabled).toBe(true);
      // Two of three ticked: still gated.
      await act(async () => {
        (boxes[0] as HTMLButtonElement).click();
        (boxes[1] as HTMLButtonElement).click();
      });
      expect(continueButton.disabled).toBe(true);
      expect(mounted.div.textContent).not.toContain('abandon');
      // All three ticked: the phrase appears.
      await act(async () => {
        (boxes[2] as HTMLButtonElement).click();
      });
      expect(continueButton.disabled).toBe(false);
      await act(async () => {
        continueButton.click();
      });
      await settle();
      expect(mounted.div.textContent).toContain('Write down your recovery phrase');
      // Reveal/hide: hidden until revealed, and continuing is gated
      // until the phrase has been seen once.
      expect(mounted.div.textContent).not.toContain('abandon');
      expect(findButton(mounted.div, 'Written down').disabled).toBe(true);
      await act(async () => {
        findButton(mounted.div, 'Reveal phrase').click();
      });
      expect(mounted.div.textContent).toContain('abandon');
      expect(findButton(mounted.div, 'Written down').disabled).toBe(false);
      await act(async () => {
        findButton(mounted.div, 'Hide phrase').click();
      });
      expect(mounted.div.textContent).not.toContain('abandon');
      expect(findButton(mounted.div, 'Written down').disabled).toBe(false);
    } finally {
      await mounted.cleanup();
    }
  });

  it('tells the user to add an account instead of deleting the vault', async () => {
    vi.mocked(hasVault).mockReturnValue(true);
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('A wallet already exists');
      expect(createWallet).not.toHaveBeenCalled();
      // Item 17 (Lane X, Lane D #31): no delete wall any more — another
      // account comes from the Wallets screen.
      expect(mounted.div.textContent).toContain(
        'Add an account in Wallets.',
      );
      expect(mounted.div.textContent).not.toContain(
        'To start over, delete the existing vault',
      );
      expect(mounted.div.querySelector('a[href="/wallets"]')).not.toBeNull();
      expect(mounted.div.querySelector('a[href="/security"]')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('copies the recovery phrase from step 2', async () => {
    const writeText = vi.fn(async () => {});
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true,
    });
    const mounted = await mountScreen();
    try {
      await generate(mounted.div);
      const button = mounted.div.querySelector(
        // Text diet: visible label is "Copy", contained in the
        // accessible name "Copy all 24 words" (WCAG 2.5.3).
        '[aria-label="Copy all 24 words"]',
      ) as HTMLButtonElement;
      expect(button).not.toBeNull();
      expect(button.textContent).toBe('Copy');
      await act(async () => {
        button.click();
      });
      expect(writeText).toHaveBeenCalledWith(TEST_MNEMONIC);
      // DA-124: a sensitive copy says how long it lingers, and the
      // warning sits on the copy action itself.
      expect(button.textContent).toBe('All 24 words copied — clears in 60 s');
      expect(mounted.div.textContent).not.toContain('clears the clipboard after 60 seconds');
    } finally {
      await mounted.cleanup();
    }
  });

  it('ready step shows no raw addresses to copy', async () => {
    const mounted = await mountScreen();
    try {
      await generate(mounted.div);
      await act(async () => {
        findButton(mounted.div, 'Written down').click();
      });
      const words = TEST_MNEMONIC.split(' ');
      const inputs = [...mounted.div.querySelectorAll('input[id^="confirm-word-"]')];
      await act(async () => {
        inputs.forEach((input) => {
          const position = Number(
            (input as HTMLInputElement).id.replace('confirm-word-', ''),
          );
          setInputValue(input as HTMLInputElement, words[position] as string);
        });
      });
      await act(async () => {
        findButton(mounted.div, 'Create wallet').click();
      });
      await settle();
      expect(mounted.div.textContent).toContain('Your wallet is ready');
      expect(mounted.div.querySelector('[aria-label="Copy Ethereum address"]')).toBeNull();
      expect(mounted.div.textContent).not.toContain(TEST_ADDRESSES.eth[0]);
    } finally {
      await mounted.cleanup();
    }
  });

  it('warns before leaving while the vault is being created, and stops warning once it is saved', async () => {
    // Q3 (DECISIONS §61 follow-up): navigating away mid-create used
    // to silently abort vault creation (no vault, no error). The
    // screen arms a beforeunload guard for the createVault window
    // only — not while generating or showing the phrase, and not
    // after the vault is persisted.
    let resolveVault: (() => void) | undefined;
    vi.mocked(createVault).mockImplementationOnce(
      () =>
        new Promise<void>((resolve) => {
          resolveVault = resolve;
        }),
    );
    const dispatchBeforeUnload = () =>
      window.dispatchEvent(new Event('beforeunload', { cancelable: true }));
    const mounted = await mountScreen();
    try {
      await generate(mounted.div);
      // No guard while the phrase is being shown: nothing is being
      // persisted yet, so leaving loses nothing but an unshown phrase.
      expect(dispatchBeforeUnload()).toBe(true);
      await act(async () => {
        findButton(mounted.div, 'Written down').click();
      });
      const words = TEST_MNEMONIC.split(' ');
      const inputs = [...mounted.div.querySelectorAll('input[id^="confirm-word-"]')];
      await act(async () => {
        inputs.forEach((input) => {
          const position = Number(
            (input as HTMLInputElement).id.replace('confirm-word-', ''),
          );
          setInputValue(input as HTMLInputElement, words[position] as string);
        });
      });
      await act(async () => {
        findButton(mounted.div, 'Create wallet').click();
      });
      await settle();
      expect(createVault).toHaveBeenCalledTimes(1);
      // Guard armed while createVault is in flight: the unload is cancelled.
      expect(dispatchBeforeUnload()).toBe(false);
      await act(async () => {
        resolveVault?.();
      });
      await settle();
      expect(mounted.div.textContent).toContain('Your wallet is ready');
      // Vault persisted: the guard is gone.
      expect(dispatchBeforeUnload()).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });

  it('stops warning once vault creation has failed', async () => {
    // Q3: a failed creation is definitive — the error is shown and
    // the user can retry, so the guard must not linger and trap them.
    let rejectVault: ((error: Error) => void) | undefined;
    vi.mocked(createVault).mockImplementationOnce(
      () =>
        new Promise<void>((_resolve, reject) => {
          rejectVault = reject;
        }),
    );
    const dispatchBeforeUnload = () =>
      window.dispatchEvent(new Event('beforeunload', { cancelable: true }));
    const mounted = await mountScreen();
    try {
      await generate(mounted.div);
      await act(async () => {
        findButton(mounted.div, 'Written down').click();
      });
      const words = TEST_MNEMONIC.split(' ');
      const inputs = [...mounted.div.querySelectorAll('input[id^="confirm-word-"]')];
      await act(async () => {
        inputs.forEach((input) => {
          const position = Number(
            (input as HTMLInputElement).id.replace('confirm-word-', ''),
          );
          setInputValue(input as HTMLInputElement, words[position] as string);
        });
      });
      await act(async () => {
        findButton(mounted.div, 'Create wallet').click();
      });
      await settle();
      expect(createVault).toHaveBeenCalledTimes(1);
      expect(dispatchBeforeUnload()).toBe(false);
      await act(async () => {
        rejectVault?.(new Error('save failed'));
      });
      await settle();
      expect(mounted.div.textContent).toContain('could not be saved');
      expect(dispatchBeforeUnload()).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });
});
