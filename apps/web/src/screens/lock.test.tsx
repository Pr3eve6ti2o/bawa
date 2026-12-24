// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter, Route, Routes } from 'react-router';
import { LockScreen } from './lock';
import { useWallet } from '../state/wallet-context';
import { setPassphraseUsed } from '../wallet/passphrase';
import { createWalletError, WalletErrorCodes } from '../wallet/errors';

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

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

function setWallet(
  vaultState: string,
  // Promise<unknown>: unlockVault's result is read as unknown by the
  // screen (a false resolution means "could not unlock"), so the
  // helper must accept a false-resolving mock too (Lane G1, ER03).
  unlockVault: () => Promise<unknown>,
  vaultHasPassword = true,
): void {
  vi.mocked(useWallet).mockReturnValue({
    vaultState,
    vaultHasPassword,
    unlockVault,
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

async function mountScreen(
  initialEntries: (
    | string
    | { pathname: string; search?: string; state?: unknown }
  )[] = ['/lock'],
) {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter initialEntries={initialEntries}>
        <Routes>
          <Route path="/lock" element={<LockScreen />} />
          <Route path="/" element={<div>Dashboard marker</div>} />
          <Route path="/assets/btc" element={<div>Asset detail marker</div>} />
        </Routes>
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

describe('lock screen', () => {
  beforeEach(() => {
    sessionStorage.clear();
  });

  it('unlocks and navigates home on the right password', async () => {
    const unlockVault = vi.fn(async () => {});
    setWallet('locked', unlockVault);
    const mounted = await mountScreen();
    try {
      const input = mounted.div.querySelector(
        '#lock-password',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(input, 'correct horse');
      });
      const button = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Unlock',
      ) as HTMLButtonElement;
      await act(async () => {
        button.click();
      });
      expect(unlockVault).toHaveBeenCalledWith('correct horse');
      expect(mounted.div.textContent).toContain('Dashboard marker');
    } finally {
      await mounted.cleanup();
    }
  });

  it('renders no main landmark itself — the app shell provides the one main', async () => {
    setWallet('locked', vi.fn(async () => {}));
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('main')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('gives the lock links 44px touch targets (Lane 4B, mobile shell)', async () => {
    // jsdom does no layout, so the test asserts the classes that set
    // the height: py-3.5 with -my-3.5 expands the inline links' hit
    // area without changing the line height.
    // U2b (§5.9): the auto-lock note (and its Security settings link)
    // is gone from the Unlock page — the explanation lives in
    // Security now — so the locked state has no /security link any
    // more; the restore link carries the corrected copy instead.
    setWallet('locked', vi.fn(async () => {}));
    const mounted = await mountScreen();
    try {
      const forgotten = mounted.div.querySelector(
        'a[href="/import-wallet"]',
      );
      expect(forgotten?.textContent).toContain('Restore with phrase');
      expect(forgotten?.getAttribute('aria-label')).toBe(
        'Restore with your recovery phrase',
      );
      expect(forgotten?.className).toContain('py-3.5');
      expect(forgotten?.className).toContain('-my-3.5');
      expect(mounted.div.textContent).toContain(
        'A forgotten password cannot be recovered',
      );
      expect(mounted.div.textContent).not.toContain(
        'Auto-lock hides derived addresses and pauses signing.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the vault error and clears the field on a wrong password', async () => {
    setWallet('locked', async () => {
      // The real unlock failure: the vault catalogue error (code 1001),
      // whose message is 'Incorrect password.' — the lock screen shows
      // the vault's own sentence, not a raw provider error.
      throw createWalletError(WalletErrorCodes.VAULT_WRONG_PASSWORD);
    });
    const mounted = await mountScreen();
    try {
      const input = mounted.div.querySelector(
        '#lock-password',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(input, 'wrong');
      });
      const button = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Unlock',
      ) as HTMLButtonElement;
      await act(async () => {
        button.click();
      });
      expect(mounted.div.textContent).toContain('Incorrect password.');
      expect(
        (mounted.div.querySelector('#lock-password') as HTMLInputElement)
          .value,
      ).toBe('');
    } finally {
      await mounted.cleanup();
    }
  });

  it('offers a show/hide toggle for the unlock password (Deep Audit 2, C U1)', async () => {
    setWallet('locked', async () => {});
    const mounted = await mountScreen();
    try {
      const input = mounted.div.querySelector(
        '#lock-password',
      ) as HTMLInputElement;
      expect(input.type).toBe('password');
      const toggle = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.getAttribute('aria-label') === 'Show password',
      ) as HTMLButtonElement;
      expect(toggle).not.toBeUndefined();
      await act(async () => {
        toggle.click();
      });
      expect(
        (mounted.div.querySelector('#lock-password') as HTMLInputElement).type,
      ).toBe('text');
      expect(toggle.getAttribute('aria-label')).toBe('Hide password');
      await act(async () => {
        toggle.click();
      });
      expect(
        (mounted.div.querySelector('#lock-password') as HTMLInputElement).type,
      ).toBe('password');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the generic fallback and clears the field when unlock resolves false (Lane G1, ER03)', async () => {
    // The fallback copy was reachable only when unlockVault resolved
    // false (handleSubmit throws the false result, vaultErrorMessage
    // maps it to the fallback) and no test covered it: the live
    // wrong-password path maps code 1001 to "Incorrect password."
    // instead. This pins the fallback.
    setWallet('locked', async () => false);
    const mounted = await mountScreen();
    try {
      await unlockWith(mounted.div, 'wrong');
      expect(mounted.div.textContent).toContain(
        'Unable to unlock your wallet. Please try again.',
      );
      expect(
        (mounted.div.querySelector('#lock-password') as HTMLInputElement)
          .value,
      ).toBe('');
    } finally {
      await mounted.cleanup();
    }
  });

  it('gives the no-password set-a-password link a 44px touch target (Lane G1)', async () => {
    // The "Set a password in Security settings" link measured 266x20
    // live — the one sub-44px target in the lock family. Same classes
    // as the locked-state links above.
    setWallet('locked', vi.fn(async () => {}), false);
    const mounted = await mountScreen();
    try {
      const link = mounted.div.querySelector('a[href="/security"]');
      expect(link?.textContent).toContain(
        'Set a password in Security',
      );
      expect(link?.className).toContain('py-3.5');
      expect(link?.className).toContain('-my-3.5');
    } finally {
      await mounted.cleanup();
    }
  });

  it('asks for the passphrase and sends it for a passphrase wallet', async () => {
    const unlockVault = vi.fn(async () => {});
    setWallet('locked', unlockVault);
    setPassphraseUsed(true);
    const mounted = await mountScreen();
    try {
      // unlockVault throws when a passphrase wallet sends none, so
      // the field must exist and its value must be passed through.
      const passphrase = mounted.div.querySelector(
        '#lock-passphrase',
      ) as HTMLInputElement;
      expect(passphrase).not.toBeNull();
      const password = mounted.div.querySelector(
        '#lock-password',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(password, 'correct horse');
        setInputValue(passphrase, 'extra words');
      });
      const button = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Unlock',
      ) as HTMLButtonElement;
      await act(async () => {
        button.click();
      });
      expect(unlockVault).toHaveBeenCalledWith(
        'correct horse',
        'extra words',
      );
      expect(mounted.div.textContent).toContain('Dashboard marker');
    } finally {
      await mounted.cleanup();
      setPassphraseUsed(false);
    }
  });

  it('shows no passphrase field for a wallet without one', async () => {
    setWallet('locked', vi.fn(async () => {}));
    setPassphraseUsed(false);
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('#lock-passphrase')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the NFKD composed-form warning in Advanced, matching create/import (D7)', async () => {
    setWallet('locked', vi.fn(async () => {}));
    const mounted = await mountScreen();
    try {
      const summary = mounted.div.querySelector('summary');
      expect(summary?.textContent).toContain('Advanced');
      expect(mounted.div.textContent).toContain(
        'composed-form passphrase',
      );
      expect(mounted.div.textContent).toContain(
        'your funds are not lost',
      );
      // Still no passphrase field: the warning is copy, not an input.
      expect(mounted.div.querySelector('#lock-passphrase')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the no-vault state with create/import links', async () => {
    setWallet('no-vault', async () => {});
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).not.toContain('No vault exists yet.');
      expect(mounted.div.querySelector('svg')).toBeNull();
      expect(
        mounted.div.querySelector('a[href="/create-wallet"]'),
      ).not.toBeNull();
      expect(
        mounted.div.querySelector('a[href="/import-wallet"]'),
      ).not.toBeNull();
      expect(mounted.div.querySelector('#lock-password')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('returns to ?from= after unlocking instead of the dashboard', async () => {
    const unlockVault = vi.fn(async () => {});
    setWallet('locked', unlockVault);
    const mounted = await mountScreen(['/lock?from=/assets/btc']);
    try {
      await unlockWith(mounted.div, 'correct horse');
      expect(unlockVault).toHaveBeenCalledWith('correct horse');
      expect(mounted.div.textContent).toContain('Asset detail marker');
      expect(mounted.div.textContent).not.toContain('Dashboard marker');
    } finally {
      await mounted.cleanup();
    }
  });

  it('returns to location state.from after unlocking', async () => {
    const unlockVault = vi.fn(async () => {});
    setWallet('locked', unlockVault);
    const mounted = await mountScreen([
      { pathname: '/lock', state: { from: '/assets/btc' } },
    ]);
    try {
      await unlockWith(mounted.div, 'correct horse');
      expect(mounted.div.textContent).toContain('Asset detail marker');
    } finally {
      await mounted.cleanup();
    }
  });

  it('returns to the stored pre-lock route after unlocking', async () => {
    const unlockVault = vi.fn(async () => {});
    setWallet('locked', unlockVault);
    sessionStorage.setItem('bawa-lock-return-to', '/assets/btc');
    const mounted = await mountScreen();
    try {
      await unlockWith(mounted.div, 'correct horse');
      expect(mounted.div.textContent).toContain('Asset detail marker');
      expect(sessionStorage.getItem('bawa-lock-return-to')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('ignores an off-site ?from= and falls back to the dashboard', async () => {
    const unlockVault = vi.fn(async () => {});
    setWallet('locked', unlockVault);
    const mounted = await mountScreen([
      '/lock?from=https://evil.example/assets/btc',
    ]);
    try {
      await unlockWith(mounted.div, 'correct horse');
      expect(mounted.div.textContent).toContain('Dashboard marker');
      expect(mounted.div.textContent).not.toContain('Asset detail marker');
    } finally {
      await mounted.cleanup();
    }
  });

  it('ignores a ?from= pointing back at /lock and falls back to the dashboard', async () => {
    const unlockVault = vi.fn(async () => {});
    setWallet('locked', unlockVault);
    const mounted = await mountScreen(['/lock?from=/lock']);
    try {
      await unlockWith(mounted.div, 'correct horse');
      expect(mounted.div.textContent).toContain('Dashboard marker');
    } finally {
      await mounted.cleanup();
    }
  });

  it('opens a passwordless wallet with no password field', async () => {
    const unlockVault = vi.fn(async () => {});
    setWallet('locked', unlockVault, false);
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Open your wallet');
      expect(mounted.div.textContent).toContain(
        'No password is set, so anyone with this device can open it.',
      );
      expect(mounted.div.querySelector('#lock-password')).toBeNull();
      const button = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Open wallet',
      ) as HTMLButtonElement;
      expect(button).not.toBeUndefined();
      await act(async () => {
        button.click();
      });
      expect(unlockVault).toHaveBeenCalledWith('');
      expect(mounted.div.textContent).toContain('Dashboard marker');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no auto-lock note for a passwordless vault', async () => {
    setWallet('locked', vi.fn(async () => {}), false);
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).not.toContain(
        'Auto-lock hides derived addresses and pauses signing.',
      );
    } finally {
      await mounted.cleanup();
    }
  });
});

async function unlockWith(div: HTMLDivElement, password: string) {
  const input = div.querySelector('#lock-password') as HTMLInputElement;
  await act(async () => {
    setInputValue(input, password);
  });
  const button = [...div.querySelectorAll('button')].find(
    (candidate) => candidate.textContent === 'Unlock',
  ) as HTMLButtonElement;
  await act(async () => {
    button.click();
  });
}
