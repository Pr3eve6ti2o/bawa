// @vitest-environment jsdom
/**
 * Send-from-imported-key screen tests (Batch 3, 2026-12-13).
 * Disposable key only (secp256k1 test scalar 1). The network legs
 * (balance, nonce, preview, broadcast) are mocked; sealing and
 * offline signing run for real, so the broadcast mock receives a
 * genuinely signed transaction from the imported address. Pins:
 * empty state with no key, form -> review transparency (from, to,
 * amount, network, fee), password required before signing, wrong
 * password refusal, and the submitted result.
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot, type Root } from 'react-dom/client';
import { act } from 'react';
import { MemoryRouter } from 'react-router';
import { SendImportedKeyScreen } from './send-imported-key';
import {
  IMPORTED_KEYS_STORAGE_KEY,
  sealImportedPrivateKey,
} from '../wallet/private-key-import';

const TEST_KEY =
  '0000000000000000000000000000000000000000000000000000000000000001';
const TEST_KEY_ADDRESS = '0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf';
const RECIPIENT = '0x000000000000000000000000000000000000dEaD';
const PASSWORD = 'disposable-test-password';

const broadcastSigned = vi.fn(async () => ({
  status: 'submitted' as const,
  txHash: '0xabc',
  explorerUrl: 'https://example.invalid/tx/0xabc',
}));

vi.mock('../state/wallet-context', () => ({
  useWallet: () => ({ devnetEnabled: false }),
  ensureAdapters: async () => {},
  ensureDevnetAdapters: async () => {},
}));

vi.mock('../wallet/adapters', () => ({
  getAdapterForMode: () => ({
    getBalance: async () => ({
      status: 'ok',
      data: { valueBaseUnits: '1000000000000000000' },
    }),
    getTxInputs: async () => ({ status: 'ok', data: { kind: 'nonce', nonce: 0 } }),
  }),
}));

vi.mock('../wallet/send', async (importOriginal) => {
  const original = await importOriginal<typeof import('../wallet/send')>();
  return {
    ...original,
    validateRecipient: async () => ({ ok: true as const }),
    previewSendAmount: async () => ({
      ok: true as const,
      amountBaseUnits: '1000000000000000',
      feeBaseUnits: '420000000000000',
      totalBaseUnits: '1420000000000000',
      feeNote: 'Native-transfer estimate; not a final fee',
      gasLimitBaseUnits: '21000',
      maxFeePerGasWei: '20000000000',
    }),
    broadcastSigned: (...args: unknown[]) =>
      broadcastSigned(...(args as [])),
  };
});

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

let root: Root | null = null;
let div: HTMLDivElement | null = null;

async function mount(): Promise<HTMLDivElement> {
  div = document.createElement('div');
  document.body.appendChild(div);
  root = createRoot(div);
  await act(async () => {
    root?.render(
      <MemoryRouter>
        <SendImportedKeyScreen />
      </MemoryRouter>,
    );
  });
  return div;
}

function setValue(element: HTMLInputElement, value: string): void {
  const setter = Object.getOwnPropertyDescriptor(
    window.HTMLInputElement.prototype,
    'value',
  )?.set;
  setter?.call(element, value);
  element.dispatchEvent(new Event('input', { bubbles: true }));
}

async function click(element: Element): Promise<void> {
  await act(async () => {
    element.dispatchEvent(new MouseEvent('click', { bubbles: true }));
  });
}

// Signing opens the envelope (PBKDF2 600k) — wait for the outcome
// text instead of assuming the click settled it.
async function waitForText(container: HTMLElement, text: string): Promise<void> {
  for (let i = 0; i < 100; i += 1) {
    if ((container.textContent ?? '').includes(text)) return;
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 50));
    });
  }
  throw new Error(`timed out waiting for: ${text}`);
}

function buttonByText(container: HTMLElement, text: string): HTMLButtonElement {
  const found = [...container.querySelectorAll('button')].find((button) =>
    button.textContent?.includes(text),
  );
  if (!found) throw new Error(`no button: ${text}`);
  return found;
}

beforeEach(() => {
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  window.localStorage.clear();
  broadcastSigned.mockClear();
});

afterEach(async () => {
  await act(async () => {
    root?.unmount();
  });
  div?.remove();
  root = null;
  div = null;
});

async function seedKey(): Promise<void> {
  const result = await sealImportedPrivateKey({
    family: 'evm',
    privateKey: TEST_KEY,
    password: PASSWORD,
    warningsAcknowledged: true,
  });
  if (result.status !== 'ok') throw new Error('seal failed in test setup');
  window.localStorage.setItem(
    IMPORTED_KEYS_STORAGE_KEY,
    JSON.stringify([result.sealed]),
  );
}

describe('SendImportedKeyScreen', () => {
  it('empty state when no key is imported', async () => {
    const container = await mount();
    expect(container.textContent).toContain('No imported key on this device');
  });

  it('form -> review shows from/to/amount/network/fee; sign broadcasts a real signed tx', async () => {
    await seedKey();
    const container = await mount();
    expect(container.textContent).toContain(TEST_KEY_ADDRESS);
    const recipient = container.querySelector('#pk-recipient') as HTMLInputElement;
    const amount = container.querySelector('#pk-amount') as HTMLInputElement;
    await act(async () => {
      setValue(recipient, RECIPIENT);
      setValue(amount, '0.001');
    });
    await click(buttonByText(container, 'Review send'));
    const text = container.textContent ?? '';
    expect(text).toContain('Review before signing');
    expect(text).toContain(TEST_KEY_ADDRESS);
    expect(text).toContain(RECIPIENT);
    expect(text).toContain('0.001 ETH');
    expect(text).toContain('Ethereum (chain id 1)');
    expect(text).toContain('Network fee (estimate)');
    const sign = buttonByText(container, 'Sign and send');
    expect(sign.disabled).toBe(true);
    const password = container.querySelector('#pk-password') as HTMLInputElement;
    await act(async () => setValue(password, PASSWORD));
    expect(buttonByText(container, 'Sign and send').disabled).toBe(false);
    await click(buttonByText(container, 'Sign and send'));
    await waitForText(container, 'Sent');
    expect(broadcastSigned).toHaveBeenCalledTimes(1);
    const signedHex = (broadcastSigned.mock.calls[0] as unknown[])[1] as string;
    expect(signedHex.startsWith('0x02')).toBe(true);
    expect(container.textContent).toContain('Sent');
    expect(container.textContent).toContain('0xabc');
  });

  // Row 2.18: a lookalike of the imported key's own address warns
  // and blocks Review until acknowledged.
  it('lookalike recipient warns and blocks review until checked', async () => {
    await seedKey();
    const container = await mount();
    const recipient = container.querySelector('#pk-recipient') as HTMLInputElement;
    const amount = container.querySelector('#pk-amount') as HTMLInputElement;
    const lookalike = `0x7e5f45${'a'.repeat(30)}5bdf`;
    await act(async () => {
      setValue(recipient, lookalike);
      setValue(amount, '0.001');
    });
    expect(container.textContent).toContain('lookalike address');
    expect(buttonByText(container, 'Review send').disabled).toBe(true);
    await click(buttonByText(container, 'I checked'));
    expect(buttonByText(container, 'Review send').disabled).toBe(false);
  });

  it('wrong password refuses at review and broadcasts nothing', async () => {
    await seedKey();
    const container = await mount();
    const recipient = container.querySelector('#pk-recipient') as HTMLInputElement;
    const amount = container.querySelector('#pk-amount') as HTMLInputElement;
    await act(async () => {
      setValue(recipient, RECIPIENT);
      setValue(amount, '0.001');
    });
    await click(buttonByText(container, 'Review send'));
    const password = container.querySelector('#pk-password') as HTMLInputElement;
    await act(async () => setValue(password, 'wrong-password'));
    await click(buttonByText(container, 'Sign and send'));
    await waitForText(container, 'Incorrect password');
    expect(broadcastSigned).not.toHaveBeenCalled();
    expect(container.textContent).toContain('Incorrect password');
    expect(container.textContent).toContain('Review before signing');
  });
});
