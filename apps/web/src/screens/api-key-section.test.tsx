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

// S5-01: the section is a 3-step form now. Stepper buttons carry
// aria-label "Step N: <name>"; Back/Next move between steps.
function stepButton(div: HTMLDivElement, step: number): HTMLButtonElement {
  const button = div.querySelector(
    `button[aria-label="Step ${step}: ${['Your key', 'Verify a key', 'Regenerate key'][step - 1]}"]`,
  ) as HTMLButtonElement;
  return button;
}

async function clickStep(div: HTMLDivElement, step: number): Promise<void> {
  const button = stepButton(div, step);
  expect(button).not.toBeNull();
  await act(async () => {
    button.click();
  });
}

function navButton(
  div: HTMLDivElement,
  label: 'Back' | 'Next',
): HTMLButtonElement | undefined {
  return Array.from(div.querySelectorAll('button')).find(
    (button) => button.textContent === label,
  ) as HTMLButtonElement | undefined;
}

async function clickNav(
  div: HTMLDivElement,
  label: 'Back' | 'Next',
): Promise<void> {
  const button = navButton(div, label);
  expect(button).not.toBeUndefined();
  await act(async () => {
    button?.click();
  });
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
      // Lane 5A: the per-phrase scope, the xpub's job, and the
      // no-email-setup fact. The revoke line lives on step 3 and the
      // Verify step on step 2 — see the stepper test below.
      expect(text).toContain(
        'One key per recovery phrase: every wallet from this phrase shares this key.',
      );
      expect(text).toContain('A wallet created with a new phrase gets a new key.');
      expect(text).toContain(
        'No email setup: the key is derived from your recovery phrase.',
      );
      expect(text).toContain(
        'Your payment addresses are derived from this.',
      );
      expect(text).toContain('It can show your addresses, never spend from them.');
      expect(text).toContain('Create a payment page');
      expect(text).toContain('xpub6TestWal…90abcdef');
      // S5-01: the stepper is atop the form, on step 1.
      expect(text).toContain('Step 1 of 3: Your key');
      expect(stepButton(mounted.div, 1)).not.toBeNull();
      expect(stepButton(mounted.div, 2)).not.toBeNull();
      expect(stepButton(mounted.div, 3)).not.toBeNull();
      expect(
        stepButton(mounted.div, 1).getAttribute('aria-current'),
      ).toBe('step');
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

  it('steps through Verify and Regenerate, with Back and Next', async () => {
    setWallet('unlocked');
    setIssued(KEY_A);
    const mounted = await mountSection();
    try {
      // Step 1: Next only, no Back.
      expect(navButton(mounted.div, 'Back')).toBeUndefined();
      expect(navButton(mounted.div, 'Next')).not.toBeUndefined();
      expect(mounted.div.textContent).not.toContain('Verify a key');
      expect(mounted.div.textContent).not.toContain(
        'To revoke this key, regenerate it',
      );

      // Step 2 via the stepper: verify form, Back + Next.
      await clickStep(mounted.div, 2);
      expect(mounted.div.textContent).toContain('Step 2 of 3: Verify a key');
      expect(mounted.div.textContent).toContain(
        'Check whether a key copied into a server or integration is still the current one for this phrase.',
      );
      expect(mounted.div.querySelector('#verify-api-key')).not.toBeNull();
      expect(navButton(mounted.div, 'Back')).not.toBeUndefined();
      expect(navButton(mounted.div, 'Next')).not.toBeUndefined();
      // Step 1 content is hidden while on step 2.
      expect(keyCode(mounted.div)).toBeNull();

      // Step 3 via Next: revoke line + Regenerate, Back only.
      await clickNav(mounted.div, 'Next');
      expect(mounted.div.textContent).toContain(
        'Step 3 of 3: Regenerate key',
      );
      expect(mounted.div.textContent).toContain(
        'To revoke this key, regenerate it — the old key stops working immediately and cannot be restored.',
      );
      expect(
        Array.from(mounted.div.querySelectorAll('button')).find(
          (button) => button.textContent === 'Regenerate',
        ),
      ).not.toBeUndefined();
      expect(navButton(mounted.div, 'Back')).not.toBeUndefined();
      expect(navButton(mounted.div, 'Next')).toBeUndefined();

      // Back returns to step 2, then step 1.
      await clickNav(mounted.div, 'Back');
      expect(mounted.div.textContent).toContain('Step 2 of 3: Verify a key');
      await clickNav(mounted.div, 'Back');
      expect(mounted.div.textContent).toContain('Step 1 of 3: Your key');
      expect(keyCode(mounted.div)).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('keeps the reveal state when moving between steps', async () => {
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
      await clickNav(mounted.div, 'Next');
      expect(mounted.div.textContent).toContain('Step 2 of 3: Verify a key');
      await clickNav(mounted.div, 'Back');
      expect(mounted.div.textContent).toContain('Step 1 of 3: Your key');
      // Reveal survived the round trip — switching steps never clears
      // step state (form-cro back-preserves-data).
      expect(keyCode(mounted.div)?.textContent).toBe(KEY_A);
    } finally {
      await mounted.cleanup();
    }
  });

  it('keeps the pasted verify candidate when moving between steps', async () => {
    setWallet('unlocked');
    setIssued(KEY_A);
    const mounted = await mountSection();
    try {
      await clickStep(mounted.div, 2);
      const input = mounted.div.querySelector(
        '#verify-api-key',
      ) as HTMLInputElement;
      await act(async () => {
        fillInput(input, KEY_B);
      });
      expect(input.value).toBe(KEY_B);
      await clickNav(mounted.div, 'Next');
      expect(mounted.div.textContent).toContain(
        'Step 3 of 3: Regenerate key',
      );
      await clickNav(mounted.div, 'Back');
      const inputAgain = mounted.div.querySelector(
        '#verify-api-key',
      ) as HTMLInputElement;
      expect(inputAgain.value).toBe(KEY_B);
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
      // S5-01: no stepper while locked — the steps need the key.
      expect(text).not.toContain('Step 1 of 3');
      expect(mounted.div.querySelector('ol[aria-label="API key steps"]')).toBeNull();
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
      // S5-01: Regenerate lives on step 3.
      await clickStep(mounted.div, 3);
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

      // Cancel: nothing rotates. Still on step 3, so the key row is
      // hidden; go back to step 1 to see the old key is still there.
      const cancel = Array.from(document.querySelectorAll('button')).find(
        (button) => button.textContent === 'Cancel',
      ) as HTMLButtonElement;
      await act(async () => {
        cancel.click();
      });
      expect(document.body.textContent).not.toContain('Regenerate API key');
      expect(regenerateApiKeyForVault).not.toHaveBeenCalled();
      await clickStep(mounted.div, 1);
      expect(keyCode(mounted.div)?.textContent).toContain('0001');

      // Confirm: the new key shows, with a status line — and the flow
      // returns to step 1 so the new key is seen with the notice.
      // Re-query the button: the step changes above detached the
      // earlier node.
      await clickStep(mounted.div, 3);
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
      // S5-01: the flow returns to step 1, so the new key is visible
      // with the notice.
      expect(mounted.div.textContent).toContain('Step 1 of 3: Your key');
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
      // S5-01: the verify form lives on step 2.
      await clickStep(mounted.div, 2);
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
      await clickStep(mounted.div, 2);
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
      await clickStep(mounted.div, 2);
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
      await clickStep(mounted.div, 2);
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
      await clickStep(mounted.div, 3);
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

  it('shows a loading state while the key derives, with no stepper yet', async () => {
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
      expect(text).not.toContain('Step 1 of 3');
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
      await clickStep(mounted.div, 2);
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
      await clickStep(mounted.div, 3);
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
