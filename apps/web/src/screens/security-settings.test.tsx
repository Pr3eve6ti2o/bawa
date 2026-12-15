// @vitest-environment jsdom
import { describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import { SecuritySettingsScreen } from './security-settings';
import { useWallet } from '../state/wallet-context';
import packageJson from '../../package.json';

vi.mock('../state/wallet-context', () => ({
  useWallet: vi.fn(),
}));

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

vi.mock('../wallet/vault', () => ({
  changePassword: vi.fn(),
  deleteVault: vi.fn(),
  verifyVaultPassword: vi.fn(),
}));

// S5: the API key section derives through this module; the mock keeps
// the screen tests off the real vault (the derivation itself is
// covered by wallet/api-key.test.ts). maskApiKey stays real.
vi.mock('../wallet/api-key', async (importOriginal) => {
  const actual =
    await importOriginal<typeof import('../wallet/api-key')>();
  return {
    ...actual,
    deriveApiKeyForVault: vi.fn(async () => ({
      key: `bwk_${'a'.repeat(39)}0001`,
      generation: 0,
      createdAt: '2026-12-02T04:00:00.000Z',
      fingerprint: 'test-fingerprint',
    })),
    regenerateApiKeyForVault: vi.fn(async () => ({
      key: `bwk_${'b'.repeat(39)}0002`,
      generation: 1,
      createdAt: '2026-12-02T05:00:00.000Z',
      fingerprint: 'test-fingerprint',
    })),
  };
});

function setInputValue(input: HTMLInputElement, value: string): void {
  const setter = Object.getOwnPropertyDescriptor(
    window.HTMLInputElement.prototype,
    'value',
  )?.set;
  if (!setter) throw new Error('no input value setter');
  setter.call(input, value);
  input.dispatchEvent(new Event('input', { bubbles: true }));
}


async function openDisclosure(div: HTMLDivElement, title: string): Promise<void> {
  const button = Array.from(div.querySelectorAll('button')).find(
    (candidate) =>
      candidate.getAttribute('aria-expanded') === 'false' &&
      (candidate.textContent ?? '').startsWith(title),
  );
  if (button !== undefined) {
    await act(async () => {
      button.click();
    });
  }
}

async function fillChangePasswordForm(
  div: HTMLDivElement,
  current: string,
  next: string,
  confirm: string,
): Promise<void> {
  await openDisclosure(div, 'Change password');
  const currentInput = div.querySelector(
    '#change-current-password',
  ) as HTMLInputElement;
  const newInput = div.querySelector(
    '#change-new-password',
  ) as HTMLInputElement;
  const confirmInput = div.querySelector(
    '#change-confirm-password',
  ) as HTMLInputElement;
  expect(currentInput).not.toBeNull();
  expect(newInput).not.toBeNull();
  expect(confirmInput).not.toBeNull();
  await act(async () => {
    setInputValue(currentInput, current);
    setInputValue(newInput, next);
    setInputValue(confirmInput, confirm);
  });
}

async function submitChangePassword(div: HTMLDivElement): Promise<void> {
  const button = Array.from(div.querySelectorAll('button')).find(
    (candidate) => candidate.textContent === 'Change password',
  );
  expect(button).not.toBeUndefined();
  await act(async () => {
    button!.click();
  });
}

async function fillSetPasswordForm(
  div: HTMLDivElement,
  next: string,
  confirm: string,
): Promise<void> {
  await openDisclosure(div, 'Set a password');
  const newInput = div.querySelector(
    '#change-new-password',
  ) as HTMLInputElement;
  const confirmInput = div.querySelector(
    '#change-confirm-password',
  ) as HTMLInputElement;
  expect(newInput).not.toBeNull();
  expect(confirmInput).not.toBeNull();
  await act(async () => {
    setInputValue(newInput, next);
    setInputValue(confirmInput, confirm);
  });
}

async function fillRemovePasswordForm(
  div: HTMLDivElement,
  current: string,
): Promise<void> {
  await openDisclosure(div, 'Remove password');
  const currentInput = div.querySelector(
    '#remove-current-password',
  ) as HTMLInputElement;
  expect(currentInput).not.toBeNull();
  await act(async () => {
    setInputValue(currentInput, current);
  });
}

async function submitRemovePassword(div: HTMLDivElement): Promise<void> {
  const button = Array.from(div.querySelectorAll('button')).find(
    (candidate) => candidate.textContent === 'Remove password',
  );
  expect(button).not.toBeUndefined();
  await act(async () => {
    button!.click();
  });
}

function setWallet(
  vaultState: string,
  extra: Partial<ReturnType<typeof useWallet>> = {},
): void {
  vi.mocked(useWallet).mockReturnValue({
    vaultState,
    vaultHasPassword: true,
    autoLockEnabled: false,
    autoLockMinutes: 5,
    setAutoLockMinutes: vi.fn(),
    setAutoLockEnabled: vi.fn(async () => {}),
    unlockVault: vi.fn(async () => {}),
    refreshVaultAccounts: vi.fn(async () => {}),
    exportAccountExtendedPublicKey: vi.fn(
      async () => 'xpub6TestWallet1234567890abcdef',
    ),
    ...extra,
  } as unknown as ReturnType<typeof useWallet>);
}

async function mountScreen() {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter initialEntries={['/security']}>
        <SecuritySettingsScreen />
      </MemoryRouter>,
    );
  });
  return {
    div,
    // Re-render with the current useWallet mock, so a test can simulate
    // the context flip removal causes (vaultHasPassword true -> false).
    rerender: async () => {
      await act(async () => {
        root.render(
          <MemoryRouter initialEntries={['/security']}>
            <SecuritySettingsScreen />
          </MemoryRouter>,
        );
      });
    },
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

describe('security settings screen', () => {
  it('keeps the safety facts in one short line, without the essay', async () => {
    // P1 (S3-B, item 9 — F34): "What this wallet does" is folded into
    // one line, not a four-bullet essay. The facts stay — the essay
    // lived only here (P0 cut it from Welcome), so deleting it outright
    // would leave the app saying nothing about keys staying on-device.
    // F3 (polish, I-05): the sending policy is NOT one of those facts
    // any more — it lives on the Send screen, where sending happens
    // (send.tsx, send-review.tsx); the Security footer is just the
    // encryption line.
    setWallet('unlocked');
    const mounted = await mountScreen();
    try {
      const text = mounted.div.textContent ?? '';
      expect(text).not.toContain('What this wallet does');
      expect(text).not.toContain('What this starter does not do');
      expect(text).not.toContain('UI state only');
      expect(text).not.toContain('watch-only starter does not create');
      expect(text).not.toContain('kept encrypted in the vault');
      expect(text).not.toContain('Keys never leave this device');
      expect(text).toContain('Web wallet version 0.1.0');
      expect(text).not.toContain('Sending is off until approved');
      expect(text).not.toContain('Offline signing only');
      expect(text).not.toContain('Sending is on');
      expect(text).not.toContain('Send now');

    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the auto-lock setting instead of a stays-unlocked claim', async () => {
    setWallet('unlocked');
    const mounted = await mountScreen();
    try {
      const text = mounted.div.textContent ?? '';
      // Password-only: off means unlocked until reload, not "anyone
      // with this device can open it" — the password still guards a
      // reload.
      expect(text).toContain(
        'Unlocked until locked or reload.',
      );
      expect(text).not.toContain('Off — anyone with this device can open it.');
      expect(text).not.toContain('Vault stays unlocked');
      expect(mounted.div.querySelector('select#auto-lock')).toBeNull();
      // Beside the password controls, timeout stated while off.
      expect(text).toContain('When on, locks after 5 minutes idle.');
      expect(text.indexOf('Change password')).toBeLessThan(
        text.indexOf('Auto-lock'),
      );
      expect(text.indexOf('Auto-lock')).toBeLessThan(text.indexOf('Backup'));
      expect(
        mounted.div.querySelector(
          '[role="switch"][aria-label="Auto-lock"]',
        ),
      ).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }

    setWallet('unlocked', { autoLockEnabled: true });
    const autoLockMounted = await mountScreen();
    try {
      const select = autoLockMounted.div.querySelector('select#auto-lock');
      expect(select).not.toBeNull();
      expect(select?.querySelectorAll('option')).toHaveLength(6);
      expect(autoLockMounted.div.textContent ?? '').toContain(
        'Lock after',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the auto-lock setting with a no-vault notice when there is no vault', async () => {
    // Merge resolution: Lane D2 left an empty mount point here and asserted
    // it stayed empty; Lane D0 mounts the real AutoLockSetting at this
    // point, which renders a no-vault notice instead of the off copy.
    setWallet('no-vault');
    const mounted = await mountScreen();
    try {
      const text = mounted.div.textContent ?? '';
      expect(text).toContain('Auto-lock');
      expect(text).not.toContain('No vault yet');
      expect(text).toContain('Create wallet');
      expect(text).not.toContain('Vault stays unlocked');
    } finally {
      await mounted.cleanup();
    }
  });

  it('requires typing DELETE to delete a locked vault and refreshes accounts', async () => {
    const { deleteVault } = await import('../wallet/vault');
    vi.mocked(deleteVault).mockClear();
    const refreshVaultAccounts = vi.fn(async () => {});
    setWallet('locked', { refreshVaultAccounts });
    const { div, cleanup } = await mountScreen();

    try {
      // F3 (polish, I-02): the row label carries "Delete vault", so
      // the button is just "Delete" — the old row read the same words
      // twice.
      expect(div.textContent).toContain('Delete wallet');
      const deleteButton = Array.from(div.querySelectorAll('button')).find(
        (button) => button.textContent === 'Delete',
      );
      expect(deleteButton?.textContent).toBe('Delete');

      await act(async () => {
        deleteButton!.click();
      });

      // Type-to-confirm: the confirm button stays disabled until
      // DELETE is typed, and Cancel disarms it.
      const confirmButton = () =>
        Array.from(div.querySelectorAll('button')).find(
          (button) => button.textContent === 'Delete wallet',
        ) as HTMLButtonElement | undefined;
      expect(confirmButton()).not.toBeUndefined();
      expect(confirmButton()?.disabled).toBe(true);
      expect(deleteVault).not.toHaveBeenCalled();
      expect(refreshVaultAccounts).not.toHaveBeenCalled();
      const cancelButton = Array.from(div.querySelectorAll('button')).find(
        (button) => button.textContent === 'Cancel',
      );
      expect(cancelButton).not.toBeUndefined();
      await act(async () => {
        cancelButton!.click();
      });
      expect(div.querySelector('#delete-vault-confirm')).toBeNull();
      expect(deleteVault).not.toHaveBeenCalled();

      const deleteAgain = Array.from(div.querySelectorAll('button')).find(
        (button) => button.textContent === 'Delete',
      );
      await act(async () => {
        deleteAgain!.click();
      });
      const confirmInput = div.querySelector(
        '#delete-vault-confirm',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(confirmInput, 'DELETE');
      });
      expect(confirmButton()?.disabled).toBe(false);
      await act(async () => {
        confirmButton()!.click();
      });

      expect(deleteVault).toHaveBeenCalledTimes(1);
      expect(refreshVaultAccounts).toHaveBeenCalledTimes(1);
    } finally {
      await cleanup();
    }
  });

  it('shows an error and disarms when deleting the vault fails (1B-F19)', async () => {
    const { deleteVault } = await import('../wallet/vault');
    vi.mocked(deleteVault).mockClear();
    vi.mocked(deleteVault).mockRejectedValueOnce(
      new Error('storage unavailable'),
    );
    const refreshVaultAccounts = vi.fn(async () => {});
    setWallet('locked', { refreshVaultAccounts });
    const { div, cleanup } = await mountScreen();

    try {
      const deleteButton = Array.from(div.querySelectorAll('button')).find(
        (button) => button.textContent === 'Delete',
      );
      await act(async () => {
        deleteButton!.click();
      });
      const confirmInput = div.querySelector(
        '#delete-vault-confirm',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(confirmInput, 'DELETE');
      });
      const confirmButton = Array.from(div.querySelectorAll('button')).find(
        (button) => button.textContent === 'Delete wallet',
      );
      await act(async () => {
        confirmButton!.click();
      });
      expect(deleteVault).toHaveBeenCalledTimes(1);
      expect(refreshVaultAccounts).not.toHaveBeenCalled();
      // The failure is shown (not an unhandled rejection) and the
      // button disarms, so the user can try again.
      expect(div.textContent).toContain(
        'Could not delete vault. Try again.',
      );
      expect(
        Array.from(div.querySelectorAll('button')).find(
          (button) => button.textContent === 'Delete',
        ),
      ).not.toBeUndefined();
    } finally {
      await cleanup();
    }
  });

  it('shows no Delete wallet row when there is no wallet', async () => {
    setWallet('no-vault');
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent ?? '').not.toContain('Delete wallet');
    } finally {
      await mounted.cleanup();
    }
  });

  it('groups sections with h2 headings; Networks sits under Preferences', async () => {
    // P1 (S3-B, item 9 — F34): the two-column card grid is gone. One
    // single-column list; Backup, Backup shares and Networks are
    // one-line link rows; the Connected-wallets and Connections
    // link-cards are gone (the sidebar already links to Wallets and
    // Networks on desktop; the Networks row restores the mobile
    // path — Lane T2 T2-2).
    setWallet('unlocked');
    const mounted = await mountScreen();
    try {
      const section = mounted.div.querySelector('section') as HTMLElement;
      expect(section.className).not.toContain('lg:grid');
      expect(section.className).not.toContain('lg:grid-cols-2');
      expect(section.className).not.toContain('max-w-2xl');
      expect(mounted.div.innerHTML).not.toContain('lg:col-span-2');
      const headings = [...mounted.div.querySelectorAll('h2')].map(
        (heading) => heading.textContent,
      );
      // Owner order 2026-12-15: auto-lock switch sits in the same
      // place as the password controls, not its own Locking section.
      expect(headings).not.toContain('Locking');
      expect(headings).toContain('Password');
      expect(headings).toContain('Backup');
      expect(headings).toContain('API key');
      expect(headings).toContain('Danger zone');
      expect(headings).toContain('Preferences');
      // No invalid list nesting: no ul at all on this screen.
      expect(mounted.div.querySelector('ul')).toBeNull();
      const backupLink = mounted.div.querySelector(
        'a[href="/mnemonic-backup"]',
      ) as HTMLAnchorElement | null;
      expect(backupLink).not.toBeNull();
      expect(backupLink?.textContent).toContain('Recovery phrase');
      const sharesLink = mounted.div.querySelector(
        'a[href="/backup-shares"]',
      ) as HTMLAnchorElement | null;
      expect(sharesLink).not.toBeNull();
      expect(sharesLink?.textContent).toContain('Backup shares');
      const networksLink = mounted.div.querySelector(
        'a[href="/networks"]',
      ) as HTMLAnchorElement | null;
      expect(networksLink).not.toBeNull();
      expect(networksLink?.textContent).toContain('Networks');
      const text = mounted.div.textContent ?? '';
      expect(text).not.toContain('Open Wallets');
      expect(text).not.toContain('Open Networks');
      expect(text).not.toContain('Connected wallets');
      expect(text).not.toContain('live on the Networks screen');
      expect(text).not.toContain('RPC endpoints');
      expect(text).not.toContain('Use backup');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no dead WalletConnect line (Lane G)', async () => {
    // P1 (S3-B, item 9 — F34): the WalletConnect card (developer setup
    // instructions, VITE_WALLETCONNECT_PROJECT_ID, "restore files from
    // git history") is one greyed row. No link — there is no in-app
    // guide route to link to.
    setWallet('unlocked');
    const mounted = await mountScreen();
    try {
      const text = mounted.div.textContent ?? '';
      expect(text).not.toContain('WalletConnect');
      expect(text).not.toContain('not available in this build');
      expect(text).not.toContain('Reown Cloud project ID');
      expect(text).not.toContain('cloud.reown.com');
      expect(text).not.toContain('VITE_WALLETCONNECT_PROJECT_ID');
      expect(text).not.toContain('restore the WalletConnect files');
      const walletConnectLink = [...mounted.div.querySelectorAll('a')].find(
        (anchor) => anchor.textContent?.includes('WalletConnect'),
      );
      expect(walletConnectLink).toBeUndefined();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the app version as one line under the list', async () => {
    // P1 (S3-B, item 9 — F34): the About card is gone; the version
    // line stays, as one muted line under the list.
    setWallet('unlocked');
    const mounted = await mountScreen();
    try {
      const text = mounted.div.textContent ?? '';
      // The version line is a hardcoded string in the screen; it must
      // match package.json, or this fails on the next bump.
      expect(text).toContain(`Web wallet version ${packageJson.version}`);
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the Change password form when a vault exists, and hides it with no vault', async () => {
    // Lane E item 1e (broken): no change-password control existed
    // anywhere in the app. The form is a row in the same flat list.
    setWallet('unlocked');
    const mounted = await mountScreen();
    try {
      // Collapsed behind its row until opened.
      expect(
        mounted.div.querySelector('#change-current-password'),
      ).toBeNull();
      await openDisclosure(mounted.div, 'Change password');
      expect(
        mounted.div.querySelector('#change-current-password'),
      ).not.toBeNull();
      expect(
        mounted.div.querySelector('#change-new-password'),
      ).not.toBeNull();
      expect(
        mounted.div.querySelector('#change-confirm-password'),
      ).not.toBeNull();
      expect(mounted.div.textContent ?? '').toContain('Change password');
      expect(mounted.div.textContent ?? '').toContain(
        'Old password stops working; backup shares cancelled.',
      );
    } finally {
      await mounted.cleanup();
    }

    setWallet('no-vault');
    const noVault = await mountScreen();
    try {
      expect(noVault.div.textContent ?? '').not.toContain('Change password');
    } finally {
      await noVault.cleanup();
    }
  });

  it('rejects a wrong current password and never calls changePassword', async () => {
    const { changePassword, verifyVaultPassword } = await import(
      '../wallet/vault'
    );
    vi.mocked(verifyVaultPassword).mockReset();
    vi.mocked(verifyVaultPassword).mockResolvedValue(false);
    vi.mocked(changePassword).mockClear();
    setWallet('unlocked');
    const { div, cleanup } = await mountScreen();
    try {
      await fillChangePasswordForm(div, 'wrong password', 'new password here', 'new password here');
      await submitChangePassword(div);
      expect(div.textContent ?? '').toContain('Incorrect password.');
      expect(changePassword).not.toHaveBeenCalled();
      // The wrong current password is cleared; the new password stays
      // so the user only retypes the one that was wrong.
      expect(
        (div.querySelector('#change-current-password') as HTMLInputElement)
          .value,
      ).toBe('');
    } finally {
      await cleanup();
    }
  });

  it('rejects a new password shorter than 8 characters', async () => {
    const { changePassword, verifyVaultPassword } = await import(
      '../wallet/vault'
    );
    vi.mocked(verifyVaultPassword).mockReset();
    vi.mocked(verifyVaultPassword).mockResolvedValue(true);
    vi.mocked(changePassword).mockClear();
    setWallet('unlocked');
    const { div, cleanup } = await mountScreen();
    try {
      await fillChangePasswordForm(div, 'old password', 'short', 'short');
      await submitChangePassword(div);
      expect(div.textContent ?? '').toContain(
        'Password must be at least 8 characters.',
      );
      expect(changePassword).not.toHaveBeenCalled();
    } finally {
      await cleanup();
    }
  });

  it('rejects mismatched new passwords', async () => {
    const { changePassword, verifyVaultPassword } = await import(
      '../wallet/vault'
    );
    vi.mocked(verifyVaultPassword).mockReset();
    vi.mocked(verifyVaultPassword).mockResolvedValue(true);
    vi.mocked(changePassword).mockClear();
    setWallet('unlocked');
    const { div, cleanup } = await mountScreen();
    try {
      await fillChangePasswordForm(
        div,
        'old password',
        'new password here',
        'different password',
      );
      await submitChangePassword(div);
      expect(div.textContent ?? '').toContain('New passwords do not match.');
      expect(changePassword).not.toHaveBeenCalled();
    } finally {
      await cleanup();
    }
  });

  it('changes the password and reports success', async () => {
    const { changePassword, verifyVaultPassword } = await import(
      '../wallet/vault'
    );
    vi.mocked(verifyVaultPassword).mockReset();
    vi.mocked(verifyVaultPassword).mockResolvedValue(true);
    vi.mocked(changePassword).mockReset();
    vi.mocked(changePassword).mockResolvedValue(undefined);
    setWallet('unlocked');
    const { div, cleanup } = await mountScreen();
    try {
      await fillChangePasswordForm(div, 'old password', 'new password here', 'new password here');
      await submitChangePassword(div);
      expect(verifyVaultPassword).toHaveBeenCalledWith('old password');
      expect(changePassword).toHaveBeenCalledWith('new password here');
      expect(changePassword).toHaveBeenCalledTimes(1);
      expect(div.textContent ?? '').toContain('Password changed.');
      expect(
        (div.querySelector('#change-current-password') as HTMLInputElement)
          .value,
      ).toBe('');
      expect(
        (div.querySelector('#change-new-password') as HTMLInputElement).value,
      ).toBe('');
      expect(
        (div.querySelector('#change-confirm-password') as HTMLInputElement)
          .value,
      ).toBe('');
    } finally {
      await cleanup();
    }
  });

  it('unlocks a locked vault with the current password before changing it', async () => {
    // changePassword needs the mnemonic in the closure, which a locked
    // vault does not have — so the current password unlocks it first.
    const { changePassword, verifyVaultPassword } = await import(
      '../wallet/vault'
    );
    vi.mocked(verifyVaultPassword).mockReset();
    vi.mocked(verifyVaultPassword).mockResolvedValue(true);
    vi.mocked(changePassword).mockReset();
    vi.mocked(changePassword).mockResolvedValue(undefined);
    const unlockVault = vi.fn(async () => {});
    setWallet('locked', { unlockVault });
    const { div, cleanup } = await mountScreen();
    try {
      await fillChangePasswordForm(div, 'old password', 'new password here', 'new password here');
      await submitChangePassword(div);
      expect(unlockVault).toHaveBeenCalledWith('old password');
      expect(changePassword).toHaveBeenCalledWith('new password here');
      expect(div.textContent ?? '').toContain('Password changed.');
    } finally {
      await cleanup();
    }
  });

  it('shows the Set a password form when the vault has no password', async () => {
    const { changePassword, verifyVaultPassword } = await import(
      '../wallet/vault'
    );
    vi.mocked(verifyVaultPassword).mockReset();
    vi.mocked(changePassword).mockReset();
    vi.mocked(changePassword).mockResolvedValue(undefined);
    setWallet('unlocked', { vaultHasPassword: false });
    const { div, cleanup } = await mountScreen();
    try {
      expect(div.textContent ?? '').toContain('Set a password');
      expect(div.textContent ?? '').toContain(
        'Anyone with this device can open the wallet.',
      );
      // No current-password field and no remove form without a password.
      expect(div.querySelector('#change-current-password')).toBeNull();
      expect(div.querySelector('#remove-current-password')).toBeNull();
      expect(div.textContent ?? '').not.toContain('Remove password');
      // Setting needs no current-password check.
      await fillSetPasswordForm(div, 'new password here', 'new password here');
      const button = Array.from(div.querySelectorAll('button')).find(
        (candidate) => candidate.textContent === 'Set password',
      );
      expect(button).not.toBeUndefined();
      await act(async () => {
        button!.click();
      });
      expect(verifyVaultPassword).not.toHaveBeenCalled();
      expect(changePassword).toHaveBeenCalledWith('new password here');
      expect(div.textContent ?? '').toContain('Password set.');
    } finally {
      await cleanup();
    }
  });

  it('removes the password after verifying the current password', async () => {
    const { changePassword, verifyVaultPassword } = await import(
      '../wallet/vault'
    );
    vi.mocked(verifyVaultPassword).mockReset();
    vi.mocked(verifyVaultPassword).mockResolvedValue(true);
    vi.mocked(changePassword).mockReset();
    vi.mocked(changePassword).mockResolvedValue(undefined);
    setWallet('unlocked');
    const { div, rerender, cleanup } = await mountScreen();
    try {
      expect(div.textContent ?? '').toContain('Remove password');
      expect(div.textContent ?? '').toContain(
        'Wallet unprotected; backup shares cancelled.',
      );
      await fillRemovePasswordForm(div, 'old password');
      await submitRemovePassword(div);
      expect(verifyVaultPassword).toHaveBeenCalledWith('old password');
      expect(changePassword).toHaveBeenCalledWith('');
      expect(div.textContent ?? '').toContain('Password removed.');
      // F1: in the real app removal flips vaultHasPassword to false,
      // which unmounts the remove form. The success line is hoisted
      // outside that form, so it must still be visible after the flip —
      // alongside the durable "Set a password" form — not just
      // transiently while the form is still mounted.
      setWallet('unlocked', { vaultHasPassword: false });
      await rerender();
      expect(div.querySelector('#remove-current-password')).toBeNull();
      expect(div.textContent ?? '').toContain('Set a password');
      expect(div.textContent ?? '').toContain('Password removed.');
      expect(div.textContent ?? '').toContain(
        'Anyone with this device can open it.',
      );
    } finally {
      await cleanup();
    }
  });

  it('rejects a wrong current password when removing, and never calls changePassword', async () => {
    const { changePassword, verifyVaultPassword } = await import(
      '../wallet/vault'
    );
    vi.mocked(verifyVaultPassword).mockReset();
    vi.mocked(verifyVaultPassword).mockResolvedValue(false);
    vi.mocked(changePassword).mockClear();
    setWallet('unlocked');
    const { div, cleanup } = await mountScreen();
    try {
      await fillRemovePasswordForm(div, 'wrong password');
      await submitRemovePassword(div);
      expect(div.textContent ?? '').toContain('Incorrect password.');
      expect(changePassword).not.toHaveBeenCalled();
    } finally {
      await cleanup();
    }
  });

  it('shows the API key section with a vault, and hides it with no vault', async () => {
    // S5 (UI/UX next-phase): one row per phrase — the masked key with
    // copy, alongside the phrase's xpub. Gated on hasVault like the
    // password forms; the section itself handles the locked state.
    setWallet('unlocked');
    const mounted = await mountScreen();
    // The section derives the key in an effect; let it settle.
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 0));
    });
    try {
      const text = mounted.div.textContent ?? '';
      expect(text).toContain('API key');
      expect(text).toContain('gates nothing server-side today');
      expect(text).not.toContain('Phrase 1');
      expect(text).toContain('Created 2 Dec 2026');
      // xpub lives under Advanced, closed by default.
      expect(text).not.toContain('Ethereum xpub');
      expect(text).toContain('Regenerate');
      // Masked by default: the fake key's middle never renders.
      expect(text).not.toContain('a'.repeat(39));
    } finally {
      await mounted.cleanup();
    }

    setWallet('no-vault');
    const noVault = await mountScreen();
    try {
      expect(noVault.div.textContent ?? '').not.toContain('API key');
    } finally {
      await noVault.cleanup();
    }
  });

  it('states the no-password warning once, in the Set-a-password form', async () => {
    // F3 (polish, I-01/I-05): the warning used to appear three times
    // (auto-lock row, set-password form, footer) and the footer also
    // repeated it alongside the sending policy. Now it appears exactly
    // once — in the form that fixes it — and the footer carries no
    // repeat of the warning. (Its passworded line keeps the send-fix
    // 'Sending is on' sentence, corrected to the live semantics.)
    setWallet('unlocked', { vaultHasPassword: false });
    const mounted = await mountScreen();
    try {
      const text = mounted.div.textContent ?? '';
      expect(
        (text.match(
          /Anyone with this device can open the wallet\./g,
        ) ?? []).length,
      ).toBe(1);
      expect(text).not.toContain('Keys never leave this device');
      expect(text).not.toContain('Sending is off until approved');
      expect(text).not.toContain('Offline signing only');
    } finally {
      await mounted.cleanup();
    }
  });

  it('offers a show/hide toggle on every password field (Deep Audit 2, C U1)', async () => {
    setWallet('unlocked');
    const mounted = await mountScreen();
    try {
      await openDisclosure(mounted.div, 'Change password');
      await openDisclosure(mounted.div, 'Remove password');
      const toggles = [...mounted.div.querySelectorAll('button')].filter(
        (candidate) =>
          // The API key section has its own "Show API key" toggle —
          // password toggles end in "password".
          (candidate.getAttribute('aria-label')?.startsWith('Show ') &&
            candidate.getAttribute('aria-label')?.endsWith('password')) ??
          false,
      );
      // Change form (current, new, confirm) + remove form (current).
      expect(toggles.length).toBe(4);
      const current = mounted.div.querySelector(
        '#change-current-password',
      ) as HTMLInputElement;
      expect(current.type).toBe('password');
      const firstToggle = toggles[0];
      expect(firstToggle).not.toBeUndefined();
      await act(async () => {
        firstToggle?.click();
      });
      expect(
        (mounted.div.querySelector('#change-current-password') as HTMLInputElement)
          .type,
      ).toBe('text');
      expect(firstToggle?.getAttribute('aria-label')).toBe('Hide current password');
    } finally {
      await mounted.cleanup();
    }
  });
});
