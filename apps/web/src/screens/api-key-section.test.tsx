// @vitest-environment jsdom
// S5 (UI/UX next-phase): the API key section on the Security page.
// The vault-bridging functions are mocked (the real derivation is
// covered by api-key.test.ts); the mask is real. Key values below are
// obviously fake test constants, never a real key.
import { describe, expect, it, vi, beforeEach } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
// S6: the section now links to /pay/create, so it renders inside a
// router (bare ApiKeySection has no router context for Link).
import { MemoryRouter } from 'react-router';
import { ApiKeySection } from './api-key-section';
import { useWallet } from '../state/wallet-context';
import {
  deriveApiKeyForVault,
  regenerateApiKeyForVault,
  verifyApiKeyForVault,
} from '../wallet/api-key';

vi.mock('../state/wallet-context', () => ({
  useWallet: vi.fn(),
}));

vi.mock('../wallet/api-key', async (importOriginal) => {
  const actual =
    await importOriginal<typeof import('../wallet/api-key')>();
  return {
    ...actual,
    deriveApiKeyForVault: vi.fn(),
    regenerateApiKeyForVault: vi.fn(),
    verifyApiKeyForVault: vi.fn(),
  };
});

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

// Fake test keys (47 chars: 'bwk_' + 43), never a real key.
const KEY_A = `bwk_${'a'.repeat(39)}0001`;
const KEY_B = `bwk_${'b'.repeat(39)}0002`;
const XPUB = 'xpub6TestWallet1234567890abcdef';

function setWallet(vaultState: string, xpub: string | null = XPUB): void {
  vi.mocked(useWallet).mockReturnValue({
    vaultState,
    exportAccountExtendedPublicKey: vi.fn(async () => xpub),
  } as unknown as ReturnType<typeof useWallet>);
}

function setIssued(key: string): void {
  vi.mocked(deriveApiKeyForVault).mockResolvedValue({
    key,
    generation: 0,
    createdAt: '2026-12-02T04:00:00.000Z',
    fingerprint: 'test-fingerprint',
  });
  vi.mocked(regenerateApiKeyForVault).mockResolvedValue({
    key: KEY_B,
    generation: 1,
    createdAt: '2026-12-02T05:00:00.000Z',
    fingerprint: 'test-fingerprint',
  });
}

function setVerify(matches: boolean): void {
  vi.mocked(verifyApiKeyForVault).mockResolvedValue(matches);
}

// React tracks the input value through its own setter: assigning
// .value directly does not fire onChange. Use the native setter and
// dispatch the input event, the way a real paste does.
function fillInput(input: HTMLInputElement, value: string): void {
  const setter = Object.getOwnPropertyDescriptor(
    window.HTMLInputElement.prototype,
    'value',
  )?.set;
  if (setter !== undefined) setter.call(input, value);
  else input.value = value;
  input.dispatchEvent(new Event('input', { bubbles: true }));
}

async function mountSection() {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter>
        <ApiKeySection />
      </MemoryRouter>,
    );
  });
  // Let the derive effect settle: the mocked derive resolves on a
  // microtask, and the re-render needs a macrotask to flush inside act.
  await act(async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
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

function keyCode(div: HTMLDivElement): HTMLElement | null {
  return div.querySelector('[data-api-key-value]');
}

describe('ApiKeySection', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    // Explicit per-test implementation (a hoisted vi.fn keeps its
    // implementation across clearAllMocks — see the Section 3 trap).
    vi.mocked(verifyApiKeyForVault).mockResolvedValue(true);
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText: vi.fn(async () => {}) },
      configurable: true,
    });
  });

  it('shows the masked key, created date and xpub alongside it', async () => {
    setWallet('unlocked');
    setIssued(KEY_A);
    const mounted = await mountSection();
    try {
      const text = mounted.div.textContent ?? '';
      expect(text).toContain('API key');
      expect(text).toContain(
        'Create payment pages without sharing your recovery phrase.',
      );
      expect(text).toContain('This key cannot move funds or recover a wallet.');
      expect(text).toContain('Phrase 1');
      expect(text).toContain('Created 2 Dec 2026');
      expect(text).toContain('Account xpub · Ethereum');
      // Lane 5A: the per-phrase scope, the xpub's job, and the honest
      // revoke line (regenerate IS the revoke — no separate button).
      expect(text).toContain(
        'One key per recovery phrase: every wallet from this phrase shares this key.',
      );
      expect(text).toContain('A wallet created with a new phrase gets a new key.');
      expect(text).toContain(
        'Your payment addresses are derived from this.',
      );
      expect(text).toContain('It can show your addresses, never spend from them.');
      expect(text).toContain(
        'To revoke this key, regenerate it — the old key stops working immediately and cannot be restored.',
      );
      expect(text).toContain('Verify a key');
      expect(text).toContain('xpub6TestWal…90abcdef');
      expect(text).toContain('Regenerate');
      const code = keyCode(mounted.div);
      expect(code).not.toBeNull();
      // Masked by default: prefix + dots + last 4, never the middle.
      expect(code?.textContent).toContain('bwk_');
      expect(code?.textContent).toContain('0001');
      expect(code?.textContent).not.toContain('a'.repeat(39));
      expect(code?.textContent).not.toBe(KEY_A);
    } finally {
      await mounted.cleanup();
    }
  });

  it('reveals on eye toggle and masks again', async () => {
    setWallet('unlocked');
    setIssued(KEY_A);
    const mounted = await mountSection();
    try {
      const show = mounted.div.querySelector(
        'button[aria-label="Show API key"]',
      ) as HTMLButtonElement;
      expect(show).not.toBeNull();
      await act(async () => {
        show.click();
      });
      expect(keyCode(mounted.div)?.textContent).toBe(KEY_A);
      const hide = mounted.div.querySelector(
        'button[aria-label="Hide API key"]',
      ) as HTMLButtonElement;
      expect(hide).not.toBeNull();
      await act(async () => {
        hide.click();
      });
      expect(keyCode(mounted.div)?.textContent).not.toBe(KEY_A);
    } finally {
      await mounted.cleanup();
    }
  });

  it('copies the full key as a sensitive copy', async () => {
    const writeText = vi.fn(async () => {});
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true,
    });
    setWallet('unlocked');
    setIssued(KEY_A);
    const mounted = await mountSection();
    try {
      const copy = Array.from(mounted.div.querySelectorAll('button')).find(
        (button) => button.getAttribute('aria-label') === 'Copy API key',
      ) as HTMLButtonElement;
      expect(copy).not.toBeUndefined();
      await act(async () => {
        copy.click();
      });
      expect(writeText).toHaveBeenCalledWith(KEY_A);
      expect(copy.getAttribute('aria-label')).toBe('Copied — clears in 60 s');
    } finally {
      await mounted.cleanup();
    }
  });

  it('asks for a locked vault instead of showing the key', async () => {
    setWallet('locked');
    const mounted = await mountSection();
    try {
      const text = mounted.div.textContent ?? '';
      expect(text).toContain('API key');
      expect(text).toContain('Unlock the vault to view your API key.');
      expect(keyCode(mounted.div)).toBeNull();
      expect(deriveApiKeyForVault).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  it('says the xpub could not be loaded when the export fails', async () => {
    setWallet('unlocked', null);
    setIssued(KEY_A);
    const mounted = await mountSection();
    try {
      const text = mounted.div.textContent ?? '';
      expect(text).toContain('Account xpub could not be loaded.');
      expect(text).not.toContain('xpub6TestWal');
      // The key row still renders: the xpub is secondary.
      expect(keyCode(mounted.div)).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('retries the load after a failure (1B-F17)', async () => {
    setWallet('unlocked');
    vi.mocked(deriveApiKeyForVault)
      .mockRejectedValueOnce(new Error('boom'))
      .mockResolvedValue({
        key: KEY_A,
        generation: 0,
        createdAt: '2026-12-02T04:00:00.000Z',
        fingerprint: 'test-fingerprint',
      });
    const mounted = await mountSection();
    try {
      expect(mounted.div.textContent).toContain(
        'Could not load the API key.',
      );
      const retry = [...mounted.div.querySelectorAll('button')].find(
        (button) => button.textContent === 'Retry',
      );
      expect(retry).not.toBeUndefined();
      await act(async () => {
        retry?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(deriveApiKeyForVault).toHaveBeenCalledTimes(2);
      expect(keyCode(mounted.div)).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('regenerates only after confirm, then shows the new key', async () => {
    setWallet('unlocked');
    setIssued(KEY_A);
    const mounted = await mountSection();
    try {
      const regen = Array.from(mounted.div.querySelectorAll('button')).find(
        (button) => button.textContent === 'Regenerate',
      ) as HTMLButtonElement;
      expect(regen).not.toBeUndefined();
      await act(async () => {
        regen.click();
      });
      // The dialog portals to document.body, outside the mounted div.
      expect(document.body.textContent).toContain('Regenerate API key');
      expect(document.body.textContent).toContain(
        'Regenerating revokes the current key permanently',
      );
      expect(document.body.textContent).toContain('cannot be restored');
      expect(regenerateApiKeyForVault).not.toHaveBeenCalled();

      // Cancel: nothing rotates.
      const cancel = Array.from(document.querySelectorAll('button')).find(
        (button) => button.textContent === 'Cancel',
      ) as HTMLButtonElement;
      await act(async () => {
        cancel.click();
      });
      expect(document.body.textContent).not.toContain('Regenerate API key');
      expect(regenerateApiKeyForVault).not.toHaveBeenCalled();
      expect(keyCode(mounted.div)?.textContent).toContain('0001');

      // Confirm: the new key shows, with a status line.
      await act(async () => {
        regen.click();
      });
      const confirm = Array.from(
        document.querySelectorAll('button'),
      ).find(
        (button) => button.textContent === 'Regenerate key',
      ) as HTMLButtonElement;
      await act(async () => {
        confirm.click();
      });
      expect(regenerateApiKeyForVault).toHaveBeenCalledTimes(1);
      expect(mounted.div.textContent).toContain(
        'New API key created. The old key no longer works.',
      );
      expect(keyCode(mounted.div)?.textContent).toContain('0002');
      expect(keyCode(mounted.div)?.textContent).not.toContain('0001');
    } finally {
      await mounted.cleanup();
    }
  });

  it('keeps Check key disabled until a key is pasted', async () => {
    setWallet('unlocked');
    setIssued(KEY_A);
    const mounted = await mountSection();
    try {
      const check = Array.from(mounted.div.querySelectorAll('button')).find(
        (button) => button.textContent === 'Check key',
      ) as HTMLButtonElement;
      expect(check).not.toBeUndefined();
      expect(check.disabled).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });

  it('verifies the current key, then clears the pasted value', async () => {
    setWallet('unlocked');
    setIssued(KEY_A);
    setVerify(true);
    const mounted = await mountSection();
    try {
      const input = mounted.div.querySelector(
        '#verify-api-key',
      ) as HTMLInputElement;
      expect(input).not.toBeNull();
      await act(async () => {
        fillInput(input, KEY_A);
      });
      const check = Array.from(mounted.div.querySelectorAll('button')).find(
        (button) => button.textContent === 'Check key',
      ) as HTMLButtonElement;
      expect(check.disabled).toBe(false);
      await act(async () => {
        check.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(verifyApiKeyForVault).toHaveBeenCalledWith(KEY_A);
      expect(mounted.div.textContent).toContain(
        'This matches your current API key.',
      );
      // The pasted key lives in memory only for the check itself.
      expect(input.value).toBe('');
    } finally {
      await mounted.cleanup();
    }
  });

  it('says a rotated or foreign key does not match', async () => {
    setWallet('unlocked');
    setIssued(KEY_A);
    setVerify(false);
    const mounted = await mountSection();
    try {
      const input = mounted.div.querySelector(
        '#verify-api-key',
      ) as HTMLInputElement;
      await act(async () => {
        fillInput(input, KEY_B);
      });
      const check = Array.from(mounted.div.querySelectorAll('button')).find(
        (button) => button.textContent === 'Check key',
      ) as HTMLButtonElement;
      await act(async () => {
        check.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(verifyApiKeyForVault).toHaveBeenCalledWith(KEY_B);
      expect(mounted.div.textContent).toContain(
        'This does not match your current API key.',
      );
      expect(mounted.div.textContent).toContain(
        'It may be an old key from before a regeneration, or from a different phrase.',
      );
    } finally {
      await mounted.cleanup();
    }
  });
});
