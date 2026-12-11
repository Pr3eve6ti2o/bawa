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

// Batch 2: one card, no stepper. Verify + xpub live under Advanced.
async function openAdvanced(div: HTMLDivElement): Promise<void> {
  const button = Array.from(div.querySelectorAll('button')).find(
    (candidate) =>
      candidate.getAttribute('aria-expanded') === 'false' &&
      (candidate.textContent ?? '').startsWith('Advanced'),
  );
  if (button !== undefined) {
    await act(async () => {
      button.click();
    });
  }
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

  it('shows the masked key and created date in one card, xpub under Advanced', async () => {
    setWallet('unlocked');
    setIssued(KEY_A);
    const mounted = await mountSection();
    try {
      const text = mounted.div.textContent ?? '';
      const heading = mounted.div.querySelector('h2');
      expect(heading?.textContent).toBe('API key');
      expect(text).toContain('gates nothing server-side today');
      expect(text).toContain('cannot move funds');
      expect(text).not.toContain('Phrase 1');
      expect(text).toContain('Active');
      expect(text).toContain('Created 2 Dec 2026');
      expect(text).toContain('Create a payment page');
      expect(text).toContain('Regenerate');
      // No fake wizard.
      expect(text).not.toContain('Step 1 of 3');
      expect(mounted.div.querySelector('ol')).toBeNull();
      // Verify + xpub are behind Advanced, closed by default.
      expect(mounted.div.querySelector('#verify-api-key')).toBeNull();
      expect(text).not.toContain('Account xpub · Ethereum');
      const code = keyCode(mounted.div);
      expect(code).not.toBeNull();
      expect(code?.textContent).toContain('bwk_');
      expect(code?.textContent).toContain('0001');
      expect(code?.textContent).not.toContain('a'.repeat(39));
      expect(code?.textContent).not.toBe(KEY_A);
      expect(code?.className).not.toContain('break-all');
      await openAdvanced(mounted.div);
      expect(mounted.div.querySelector('#verify-api-key')).not.toBeNull();
      expect(mounted.div.textContent).toContain('Account xpub · Ethereum');
      expect(mounted.div.textContent).toContain('xpub6TestWal…90abcdef');
    } finally {
      await mounted.cleanup();
    }
  });

  it('keeps reveal and verify candidate across Advanced toggling', async () => {
    setWallet('unlocked');
    setIssued(KEY_A);
    const mounted = await mountSection();
    try {
      const show = mounted.div.querySelector(
        'button[aria-label="Show API key"]',
      ) as HTMLButtonElement;
      await act(async () => {
        show.click();
      });
      expect(keyCode(mounted.div)?.textContent).toBe(KEY_A);
      expect(keyCode(mounted.div)?.className).toContain('break-all');
      await openAdvanced(mounted.div);
      const input = mounted.div.querySelector(
        '#verify-api-key',
      ) as HTMLInputElement;
      await act(async () => {
        fillInput(input, KEY_B);
      });
      // Close and reopen Advanced: state survives.
      const advanced = Array.from(
        mounted.div.querySelectorAll('button'),
      ).find((candidate) =>
        (candidate.textContent ?? '').startsWith('Advanced'),
      ) as HTMLButtonElement;
      await act(async () => {
        advanced.click();
      });
      expect(mounted.div.querySelector('#verify-api-key')).toBeNull();
      await openAdvanced(mounted.div);
      const inputAgain = mounted.div.querySelector(
        '#verify-api-key',
      ) as HTMLInputElement;
      expect(inputAgain.value).toBe(KEY_B);
      expect(keyCode(mounted.div)?.textContent).toBe(KEY_A);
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
      expect(text).not.toContain('Step 1 of 3');
      expect(mounted.div.querySelector('ol')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('says the xpub could not be loaded when the export fails', async () => {
    setWallet('unlocked', null);
    setIssued(KEY_A);
    const mounted = await mountSection();
    try {
      await openAdvanced(mounted.div);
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
        'The old key stops working immediately and cannot be restored.',
      );
      expect(document.body.textContent).toContain(
        'Anything using it breaks; payment links already shared keep working.',
      );
      expect(regenerateApiKeyForVault).not.toHaveBeenCalled();

      // Cancel: nothing rotates; the old key is still there.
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
      const regenAgain = Array.from(
        mounted.div.querySelectorAll('button'),
      ).find(
        (button) => button.textContent === 'Regenerate',
      ) as HTMLButtonElement;
      expect(regenAgain).not.toBeUndefined();
      await act(async () => {
        regenAgain.click();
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
      await openAdvanced(mounted.div);
      const check = Array.from(mounted.div.querySelectorAll('button')).find(
        (button) => button.textContent === 'Check key',
      ) as HTMLButtonElement;
      expect(check).not.toBeUndefined();
      expect(check.disabled).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });

  it('verifies the current key and keeps the pasted value', async () => {
    setWallet('unlocked');
    setIssued(KEY_A);
    setVerify(true);
    const mounted = await mountSection();
    try {
      await openAdvanced(mounted.div);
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
      // Deep Audit 2 (C-F11): the pasted key stays in the input
      // after the check — clearing it left the result
      // unattributable and forced a re-paste to check again.
      expect(input.value).toBe(KEY_A);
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
      await openAdvanced(mounted.div);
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
      // Deep Audit 2 (C-F11): the mismatch names the checked key by
      // its ends, so the result is attributable to what was pasted.
      expect(mounted.div.textContent).toContain(
        'bwk_…0002 does not match your current API key.',
      );
      expect(mounted.div.textContent).toContain(
        'It may be an old key from before a regeneration, or from a different phrase.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows Checking… while the verification is in flight', async () => {
    setWallet('unlocked');
    setIssued(KEY_A);
    let resolveVerify: (value: boolean) => void = () => {};
    vi.mocked(verifyApiKeyForVault).mockImplementation(
      () =>
        new Promise<boolean>((resolve) => {
          resolveVerify = resolve;
        }),
    );
    const mounted = await mountSection();
    try {
      await openAdvanced(mounted.div);
      const input = mounted.div.querySelector(
        '#verify-api-key',
      ) as HTMLInputElement;
      await act(async () => {
        fillInput(input, KEY_A);
      });
      const check = Array.from(mounted.div.querySelectorAll('button')).find(
        (button) => button.textContent === 'Check key',
      ) as HTMLButtonElement;
      let checkClicked: Promise<void>;
      await act(async () => {
        checkClicked = (async () => {
          check.click();
        })();
      });
      // Still pending: the button says Checking… and stays disabled.
      expect(check.textContent).toBe('Checking…');
      expect(check.disabled).toBe(true);
      await act(async () => {
        resolveVerify(true);
        await checkClicked;
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(mounted.div.textContent).toContain(
        'This matches your current API key.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows Regenerating… while the rotation is in flight', async () => {
    setWallet('unlocked');
    setIssued(KEY_A);
    let resolveRegen: (value: {
      key: string;
      generation: number;
      createdAt: string;
      fingerprint: string;
    }) => void = () => {};
    vi.mocked(regenerateApiKeyForVault).mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveRegen = resolve;
        }),
    );
    const mounted = await mountSection();
    try {
      
      const regen = Array.from(mounted.div.querySelectorAll('button')).find(
        (button) => button.textContent === 'Regenerate',
      ) as HTMLButtonElement;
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
      expect(confirm.textContent).toBe('Regenerating…');
      expect(confirm.disabled).toBe(true);
      await act(async () => {
        resolveRegen({
          key: KEY_B,
          generation: 1,
          createdAt: '2026-12-02T05:00:00.000Z',
          fingerprint: 'test-fingerprint',
        });
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(mounted.div.textContent).toContain(
        'New API key created. The old key no longer works.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows a loading state while the key derives', async () => {
    setWallet('unlocked');
    // Never-resolving derive: the section must stay in its loading
    // state instead of flashing an empty form.
    vi.mocked(deriveApiKeyForVault).mockImplementation(
      () => new Promise(() => {}),
    );
    const mounted = await mountSection();
    try {
      const text = mounted.div.textContent ?? '';
      expect(text).toContain('Loading API key…');
      expect(keyCode(mounted.div)).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('says the check failed when verification throws', async () => {
    setWallet('unlocked');
    setIssued(KEY_A);
    vi.mocked(verifyApiKeyForVault).mockRejectedValueOnce(
      new Error('boom'),
    );
    const mounted = await mountSection();
    try {
      await openAdvanced(mounted.div);
      const input = mounted.div.querySelector(
        '#verify-api-key',
      ) as HTMLInputElement;
      await act(async () => {
        fillInput(input, KEY_A);
      });
      const check = Array.from(mounted.div.querySelectorAll('button')).find(
        (button) => button.textContent === 'Check key',
      ) as HTMLButtonElement;
      await act(async () => {
        check.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(mounted.div.textContent).toContain('Could not check the key.');
      // Deep Audit 2 (C-F11): the pasted key stays in the input
      // after a failed check too, so it can be checked again
      // without re-pasting.
      expect(input.value).toBe(KEY_A);
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the regeneration error in the dialog and keeps it open', async () => {
    setWallet('unlocked');
    setIssued(KEY_A);
    vi.mocked(regenerateApiKeyForVault).mockRejectedValueOnce(
      new Error('rotation failed'),
    );
    const mounted = await mountSection();
    try {
      
      const regen = Array.from(mounted.div.querySelectorAll('button')).find(
        (button) => button.textContent === 'Regenerate',
      ) as HTMLButtonElement;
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
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(regenerateApiKeyForVault).toHaveBeenCalledTimes(1);
      // The dialog stays open with the error; nothing rotates.
      expect(document.body.textContent).toContain('Regenerate API key');
      expect(document.body.textContent).toContain('rotation failed');
      expect(mounted.div.textContent).not.toContain(
        'New API key created. The old key no longer works.',
      );
    } finally {
      await mounted.cleanup();
    }
  });
});
