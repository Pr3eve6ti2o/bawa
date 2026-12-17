// @vitest-environment jsdom
import { describe, expect, it, vi, beforeEach } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import { AddressBookScreen } from './address-book';
import { validateRecipient } from '../wallet/send';
import {
  ADDRESS_BOOK_KEY,
  MAX_ADDRESS_BOOK_ENTRIES,
  newAddressBookId,
  readAddressBook,
  shortAddress,
  writeAddressBook,
  type AddressBookEntry,
} from '../wallet/address-book';

vi.mock('../wallet/send', () => ({
  validateRecipient: vi.fn(),
}));

// Launch-loop-again iter9: the screen reads vaultState for the
// locked gate; these tests run unlocked.
vi.mock('../state/wallet-context', async (importOriginal) => {
  const actual =
    await importOriginal<typeof import('../state/wallet-context')>();
  return {
    ...actual,
    useWallet: vi.fn(() => ({ vaultState: 'unlocked' })),
  };
});

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

function memoryStore(initial: Record<string, string> = {}) {
  const data: Record<string, string> = { ...initial };
  return {
    getItem: (key: string) => data[key] ?? null,
    setItem: (key: string, value: string) => {
      data[key] = value;
    },
  };
}

const MAYA: AddressBookEntry = {
  id: 'entry-1',
  label: 'Maya',
  address: '0x1111111111111111111111111111111111111111',
  chain: 'eth',
};

describe('address-book storage', () => {
  it('starts empty when nothing is stored', () => {
    expect(readAddressBook(memoryStore())).toEqual([]);
  });

  it('round-trips entries through the versioned key', () => {
    const store = memoryStore();
    writeAddressBook([MAYA], store);
    expect(readAddressBook(store)).toEqual([MAYA]);
    const raw = store.getItem(ADDRESS_BOOK_KEY);
    expect(raw).not.toBeNull();
    expect((JSON.parse(raw as string) as { version: number }).version).toBe(1);
  });

  it('falls back to empty on corrupt JSON, a wrong version, or an unknown chain', () => {
    expect(
      readAddressBook(memoryStore({ [ADDRESS_BOOK_KEY]: 'not json' })),
    ).toEqual([]);
    expect(
      readAddressBook(
        memoryStore({
          [ADDRESS_BOOK_KEY]: JSON.stringify({ version: 2, entries: [MAYA] }),
        }),
      ),
    ).toEqual([]);
    expect(
      readAddressBook(
        memoryStore({
          [ADDRESS_BOOK_KEY]: JSON.stringify({
            version: 1,
            entries: [{ ...MAYA, chain: 'no-such-chain' }],
          }),
        }),
      ),
    ).toEqual([]);
  });

  it('never throws when the store itself throws', () => {
    const broken = {
      getItem: () => {
        throw new Error('no storage');
      },
      setItem: () => {
        throw new Error('no storage');
      },
    };
    expect(readAddressBook(broken)).toEqual([]);
    expect(() => writeAddressBook([MAYA], broken)).not.toThrow();
  });

  it('shortens long addresses and leaves short ones alone', () => {
    expect(shortAddress(MAYA.address)).toBe('0x111111…111111');
    expect(shortAddress('bc1qxy')).toBe('bc1qxy');
  });

  it('mints distinct ids', () => {
    expect(newAddressBookId()).not.toBe(newAddressBookId());
  });

  it('exposes a sane cap', () => {
    expect(MAX_ADDRESS_BOOK_ENTRIES).toBeGreaterThan(0);
  });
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

function findButton(div: HTMLDivElement, text: string): HTMLButtonElement {
  const button = [...div.querySelectorAll('button')].find(
    (candidate) => candidate.textContent === text,
  );
  if (!button) throw new Error('button not found: ' + text);
  return button as HTMLButtonElement;
}

async function mountScreen() {
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter initialEntries={['/address-book']}>
        <AddressBookScreen />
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

describe('AddressBookScreen', () => {
  beforeEach(() => {
    // Launch-loop-again iter10: drafts live in sessionStorage.
    sessionStorage.clear();
    window.localStorage.clear();
    vi.mocked(validateRecipient).mockReset();
    vi.mocked(validateRecipient).mockResolvedValue({ ok: true });
  });

  it('shows the empty state and saves a valid address', async () => {
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('No addresses yet');
      // Polish F2 (S3 A1, S4 I-28): short placeholders that fit a
      // phone field; (S3 A2) the empty state says what a saved
      // address unlocks.
      const labelInput = mounted.div.querySelector(
        '#address-book-label',
      ) as HTMLInputElement;
      const addressInput = mounted.div.querySelector(
        '#address-book-address',
      ) as HTMLInputElement;
      expect(labelInput.getAttribute('placeholder')).toBe('Label');
      expect(addressInput.getAttribute('placeholder')).toBe(
        'Address or .eth name',
      );
      expect(mounted.div.textContent).not.toContain(
        'Save addresses you send to often',
      );
      expect(mounted.div.textContent).not.toContain('Validated before saving.');
      const label = mounted.div.querySelector(
        '#address-book-label',
      ) as HTMLInputElement;
      const address = mounted.div.querySelector(
        '#address-book-address',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(label, 'Maya');
        setInputValue(address, MAYA.address);
      });
      await act(async () => {
        findButton(mounted.div, 'Save address').click();
      });
      expect(mounted.div.textContent).toContain('Maya saved.');
      expect(mounted.div.textContent).toContain('Maya');
      // Iter72: the full address is sr-only text and a title, not
      // an aria-label on <code> (not reliably announced).
      expect(mounted.div.textContent).toContain(`Address: ${MAYA.address}`);
      expect(mounted.div.querySelector('code')?.getAttribute('title')).toBe(MAYA.address);
      // Lane G6 (F2): the status note wraps whole words — the sibling
      // alerts note split "told" mid-word at 390px under break-all.
      const note = mounted.div.querySelector(
        '[role="status"]',
      ) as HTMLElement;
      expect(note.className).toContain('break-words');
      expect(note.className).not.toContain('break-all');
      expect(readAddressBook()).toEqual([
        expect.objectContaining({ label: 'Maya', address: MAYA.address, chain: 'eth' }),
      ]);
      expect(vi.mocked(validateRecipient)).toHaveBeenCalledWith('eth', MAYA.address);
      // Lane P2-C (M6): the saved entry pairs its address with the
      // identicon — one per entry, beside the address.
      const identicons = mounted.div.querySelectorAll(
        'svg[data-testid="address-identicon"]',
      );
      expect(identicons).toHaveLength(1);
    } finally {
      await mounted.cleanup();
    }
  });

  // P2-A, M1: the book shares Send's recipient field — a `.eth`
  // name validates to its address, and the book saves the resolved
  // address, never the name.
  it('saves the resolved address when an ENS name is entered', async () => {
    vi.mocked(validateRecipient).mockResolvedValue({
      ok: true,
      resolvedAddress: '0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045',
    });
    const mounted = await mountScreen();
    try {
      const label = mounted.div.querySelector(
        '#address-book-label',
      ) as HTMLInputElement;
      const address = mounted.div.querySelector(
        '#address-book-address',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(label, 'Vitalik');
        setInputValue(address, 'vitalik.eth');
      });
      await act(async () => {
        findButton(mounted.div, 'Save address').click();
      });
      expect(mounted.div.textContent).toContain(
        'Vitalik saved as 0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045.',
      );
      expect(readAddressBook()).toEqual([
        expect.objectContaining({
          label: 'Vitalik',
          address: '0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045',
          chain: 'eth',
        }),
      ]);
      expect(mounted.div.textContent).not.toContain('vitalik.eth');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the validation error inline, saves nothing, and keeps the typed values', async () => {
    vi.mocked(validateRecipient).mockResolvedValue({
      ok: false,
      reason: 'Invalid Ethereum address.',
    });
    const mounted = await mountScreen();
    try {
      const label = mounted.div.querySelector(
        '#address-book-label',
      ) as HTMLInputElement;
      const address = mounted.div.querySelector(
        '#address-book-address',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(label, 'Maya');
        setInputValue(address, 'not-an-address');
      });
      await act(async () => {
        findButton(mounted.div, 'Save address').click();
      });
      expect(mounted.div.textContent).toContain('Invalid Ethereum address.');
      expect(readAddressBook()).toEqual([]);
      expect(label.value).toBe('Maya');
      expect(address.value).toBe('not-an-address');
    } finally {
      await mounted.cleanup();
    }
  });

  it('requires a label before saving', async () => {
    const mounted = await mountScreen();
    try {
      const address = mounted.div.querySelector(
        '#address-book-address',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(address, MAYA.address);
      });
      await act(async () => {
        findButton(mounted.div, 'Save address').click();
      });
      expect(mounted.div.textContent).toContain('Add a label.');
      expect(vi.mocked(validateRecipient)).not.toHaveBeenCalled();
      expect(readAddressBook()).toEqual([]);
    } finally {
      await mounted.cleanup();
    }
  });

  it('removes an entry only on the second tap, then shows the empty state', async () => {
    writeAddressBook([MAYA]);
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Maya');
      await act(async () => {
        findButton(mounted.div, 'Remove').click();
      });
      expect(readAddressBook()).toEqual([MAYA]);
      expect(mounted.div.textContent).toContain('Tap again to remove');
      await act(async () => {
        findButton(mounted.div, 'Tap again to remove').click();
      });
      expect(readAddressBook()).toEqual([]);
      expect(mounted.div.textContent).toContain('No addresses yet');
    } finally {
      await mounted.cleanup();
    }
  });

  it('a double-tap does not confirm the remove it armed (iter75)', async () => {
    writeAddressBook([MAYA]);
    const mounted = await mountScreen();
    try {
      await act(async () => {
        findButton(mounted.div, 'Remove').click();
      });
      expect(mounted.div.textContent).toContain('Tap again to remove');
      // The second tap of one double-tap gesture (detail 2).
      await act(async () => {
        findButton(mounted.div, 'Tap again to remove').dispatchEvent(
          new MouseEvent('click', { bubbles: true, detail: 2 }),
        );
      });
      expect(readAddressBook()).toEqual([MAYA]);
      // A deliberate separate tap still removes.
      await act(async () => {
        findButton(mounted.div, 'Tap again to remove').click();
      });
      expect(readAddressBook()).toEqual([]);
    } finally {
      await mounted.cleanup();
    }
  });

  it('edits a saved entry in place', async () => {
    writeAddressBook([MAYA]);
    const mounted = await mountScreen();
    try {
      await act(async () => {
        findButton(mounted.div, 'Edit').click();
      });
      const label = mounted.div.querySelector(
        '#address-book-label',
      ) as HTMLInputElement;
      expect(label.value).toBe('Maya');
      await act(async () => {
        setInputValue(label, 'Maya (new)');
      });
      await act(async () => {
        findButton(mounted.div, 'Save changes').click();
      });
      expect(readAddressBook()).toEqual([
        expect.objectContaining({ id: 'entry-1', label: 'Maya (new)' }),
      ]);
    } finally {
      await mounted.cleanup();
    }
  });

  it('rejects a duplicate chain + address, naming the existing entry (L-2)', async () => {
    // EVM addresses compare case-insensitively: the same address in
    // different casing is the same saved entry.
    const seeded: AddressBookEntry = {
      ...MAYA,
      address: '0xabc1230000000000000000000000000000000000',
    };
    writeAddressBook([seeded]);
    const mounted = await mountScreen();
    try {
      const label = mounted.div.querySelector(
        '#address-book-label',
      ) as HTMLInputElement;
      const address = mounted.div.querySelector(
        '#address-book-address',
      ) as HTMLInputElement;
      await act(async () => {
        setInputValue(label, 'Maya again');
        setInputValue(address, '0xABC1230000000000000000000000000000000000');
      });
      await act(async () => {
        findButton(mounted.div, 'Save address').click();
      });
      expect(mounted.div.textContent).toContain(
        'That address is already saved as "Maya".',
      );
      expect(readAddressBook()).toEqual([seeded]);
    } finally {
      await mounted.cleanup();
    }
  });

  it('marks only the field the error is about (L-1)', async () => {
    const mounted = await mountScreen();
    try {
      const label = mounted.div.querySelector(
        '#address-book-label',
      ) as HTMLInputElement;
      const address = mounted.div.querySelector(
        '#address-book-address',
      ) as HTMLInputElement;
      // An empty label is a label error: the address field stays valid.
      await act(async () => {
        setInputValue(address, MAYA.address);
      });
      await act(async () => {
        findButton(mounted.div, 'Save address').click();
      });
      expect(label.getAttribute('aria-invalid')).toBe('true');
      expect(address.getAttribute('aria-invalid')).toBe('false');
      // An invalid address is an address error: the label stays valid.
      await act(async () => {
        setInputValue(label, 'Maya');
      });
      vi.mocked(validateRecipient).mockResolvedValue({
        ok: false,
        reason: 'Invalid Ethereum address.',
      });
      await act(async () => {
        findButton(mounted.div, 'Save address').click();
      });
      expect(label.getAttribute('aria-invalid')).toBe('false');
      expect(address.getAttribute('aria-invalid')).toBe('true');
    } finally {
      await mounted.cleanup();
    }
  });

  // Repo-survey follow-through Lane 3: search — label, address
  // fragment, no-match state with a clear action.
  it('filters by label and by address fragment, and clears', async () => {
    const EXCHANGE: AddressBookEntry = {
      id: 'entry-2',
      label: 'Exchange',
      address: '0x2222222222222222222222222222222222222222',
      chain: 'eth',
    };
    writeAddressBook([MAYA, EXCHANGE]);
    const mounted = await mountScreen();
    try {
      const search = mounted.div.querySelector(
        'input[aria-label="Search saved addresses"]',
      ) as HTMLInputElement;
      expect(search).not.toBeNull();
      await act(async () => {
        setInputValue(search, 'maya');
      });
      expect(mounted.div.textContent).toContain('Maya');
      expect(mounted.div.textContent).not.toContain('Exchange');
      await act(async () => {
        setInputValue(search, '2222');
      });
      expect(mounted.div.textContent).toContain('Exchange');
      expect(mounted.div.textContent).not.toContain('Maya');
      await act(async () => {
        setInputValue(search, 'nobody');
      });
      expect(mounted.div.textContent).toContain('No match');
      await act(async () => {
        findButton(mounted.div, 'Clear search').click();
      });
      expect(mounted.div.textContent).toContain('Maya');
      expect(mounted.div.textContent).toContain('Exchange');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no search box when the book is empty', async () => {
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('No addresses yet');
      expect(
        mounted.div.querySelector('input[aria-label="Search saved addresses"]'),
      ).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });
});
