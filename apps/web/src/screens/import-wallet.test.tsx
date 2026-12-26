// @vitest-environment jsdom

import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { App } from '../app/app';
import { toast } from '../ui/components/toast';
import { expandUniquePrefix, normalisePhrasePaste } from './import-wallet';
import { deriveAddresses } from '../wallet/core';
import { deleteVault, hasVault, vaultProvenance } from '../wallet/vault';
import {
  templateAllowsChain,
  templateExpectedChains,
} from '../wallet/template-test';
import { SUPPORTED_CHAINS } from '../wallet/chains';
import type { ChainId } from '../engine/boundary';

// jsdom has no matchMedia; the vendored theme toggle reads it on mount.
if (typeof window.matchMedia !== 'function') {
  window.matchMedia = () =>
    ({
      matches: false,
      addEventListener: () => {},
      removeEventListener: () => {},
      addListener: () => {},
      removeListener: () => {},
    }) as unknown as MediaQueryList;
}

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

// Published BIP-39 test mnemonic ("abandon" x23 + "art") — a test vector
// only, never for funds. Pasted here by mistake by a user, it must be
// rejected AND cleared from the field (T41).
const TEST_MNEMONIC = [...Array(23).fill('abandon'), 'art'].join(' ');

function setInputValue(input: HTMLInputElement, value: string): void {
  const setter = Object.getOwnPropertyDescriptor(
    window.HTMLInputElement.prototype,
    'value',
  )?.set;
  if (!setter) throw new Error('no input value setter');
  setter.call(input, value);
  input.dispatchEvent(new Event('input', { bubbles: true }));
}

// The import screen is lazy-loaded (route code-splitting): after mount,
// wait for it to appear before the tests touch its controls.
async function waitForImportScreen(div: HTMLDivElement): Promise<void> {
  await act(async () => {
    for (let i = 0; i < 40 && !div.querySelector('#recovery-phrase') && !div.querySelector('#wallet-xpub'); i++) {
      await new Promise((resolve) => setTimeout(resolve, 50));
    }
  });
}

describe.sequential('ImportWalletScreen TON (R01)', () => {
  const TON_ADDRESS = 'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn';

  async function mountImportScreen() {
    // Fresh recents per mount: the picker reads them from localStorage.
    window.localStorage.clear();
    const previousUrl = window.location.href;
    const previousState = window.history.state;
    const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
    const div = document.createElement('div');
    document.body.appendChild(div);
    const root = createRoot(div);
    testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
    window.history.pushState({}, '', '/import-wallet');
    await act(async () => {
      root.render(<App />);
    });
    await waitForImportScreen(div);
    return {
      div,
      cleanup: async () => {
        try {
          await act(async () => {
            root.unmount();
          });
        } finally {
          div.remove();
          window.history.replaceState(previousState, '', previousUrl);
          if (previousActEnvironment === undefined) {
            delete testGlobal.IS_REACT_ACT_ENVIRONMENT;
          } else {
            testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
          }
        }
      },
    };
  }

  async function clickButton(div: HTMLDivElement, text: string) {
    const button = [...div.querySelectorAll('button')].find(
      (candidate) => candidate.textContent === text,
    );
    expect(button).not.toBeUndefined();
    await act(async () => {
      button!.click();
    });
  }

  // Radix Tabs activates its triggers on mousedown, not click — a plain
  // .click() never switches the tab in jsdom. Dispatch both, as a real press does.
  async function clickTabTrigger(div: HTMLDivElement, text: string) {
    const trigger = [...div.querySelectorAll('button')].find(
      (candidate) => candidate.textContent === text,
    );
    expect(trigger).not.toBeUndefined();
    await act(async () => {
      trigger!.dispatchEvent(
        new MouseEvent('mousedown', { bubbles: true, button: 0 }),
      );
      trigger!.click();
    });
  }

  // UI/UX Round 2, item 3: the chain picker is a search bar now, not a
  // row of pills. Focus (or click) the search to open the full list,
  // then pick the chain by its name.
  async function selectChain(div: HTMLDivElement, name: string) {
    const search = div.querySelector<HTMLInputElement>(
      '#watch-only-chain-search',
    );
    expect(search).not.toBeNull();
    await act(async () => {
      search!.focus();
      search!.click();
    });
    await act(async () => {
      for (let i = 0; i < 20 && !div.querySelector('[role="listbox"]'); i++) {
        await new Promise((resolve) => setTimeout(resolve, 50));
      }
    });
    const option = [...div.querySelectorAll('[role="option"]')].find(
      (candidate) => candidate.textContent?.includes(name),
    );
    expect(option, `watch-only picker offers ${name}`).not.toBeUndefined();
    await act(async () => {
      option!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
      (option as HTMLElement).click();
    });
  }

  it('puts the address field before the chain search on the Watch-only tab', async () => {
    // Watch-only display programme (audit F7): the chain search used
    // to sit above the address field, so a pasted address landed in
    // it and dead-ended at "No chains match…". The address field is
    // first now, with the chain picker below it for the cases
    // detection cannot settle.
    const { div, cleanup } = await mountImportScreen();
    try {
      await clickTabTrigger(div, 'Watch-only');
      const addressInput = div.querySelector('#wallet-xpub');
      const chainSearch = div.querySelector('#watch-only-chain-search');
      expect(addressInput).not.toBeNull();
      expect(chainSearch).not.toBeNull();
      const position = (node: Element | null) =>
        node === null
          ? -1
          : [...div.querySelectorAll('*')].indexOf(node);
      expect(position(addressInput)).toBeLessThan(position(chainSearch));
      expect(div.textContent).toContain('Mainnet only.');
    } finally {
      await cleanup();
    }
  });

  it('gives the watch-only warning disclosures 44px touch targets (Lane G2)', async () => {
    // Both summaries were 20px tall at 390px — the outer one
    // (324x20) and the nested "Which key?" one once its parent is
    // open. jsdom does no layout, so the test asserts the Lane 4B
    // expansion classes on both.
    const { div, cleanup } = await mountImportScreen();
    try {
      await clickTabTrigger(div, 'Watch-only');
      for (const text of [
        'Watch-only limits',
        'Which key?',
      ]) {
        const summary = [...div.querySelectorAll('summary')].find((s) =>
          s.textContent?.includes(text),
        );
        expect(summary).not.toBeUndefined();
        expect(summary?.classList.contains('py-3.5')).toBe(true);
        expect(summary?.classList.contains('-my-3.5')).toBe(true);
      }
    } finally {
      await cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('ton'))('switches the label to TON public address when TON is clicked', async () => {
    const { div, cleanup } = await mountImportScreen();
    try {
      // Lane C: restore-first is the default tab — switch to Watch-only first.
      await clickTabTrigger(div, 'Watch-only');
      await selectChain(div, 'TON');
      expect(
        div.querySelector('label[for="wallet-xpub"]')?.textContent?.trim(),
      ).toBe('Address');
      expect(div.querySelector('#wallet-xpub')?.getAttribute('aria-label')).toBe(
        'TON public address',
      );
      // Lane X (Lane D #37): "TON: this address only. No sending."
      expect(div.textContent).toContain('TON: this address only.');
      expect(div.textContent).not.toContain('No sending');
    } finally {
      await cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('ton'))('shows a valid TON wallet in the imported list', async () => {
    const { div, cleanup } = await mountImportScreen();
    try {
      // Lane C: restore-first is the default tab — switch to Watch-only first.
      await clickTabTrigger(div, 'Watch-only');
      await selectChain(div, 'TON');
      const input = div.querySelector<HTMLInputElement>('#wallet-xpub');
      expect(input).not.toBeNull();
      await act(async () => {
        setInputValue(input!, TON_ADDRESS);
      });
      await clickButton(div, 'Add');
      // The imported list truncates the address (first 12 + last 8
      // chars); the full address never appears in the DOM.
      await act(async () => {
        for (let i = 0; i < 20 && !div.textContent?.includes('UQC7gZvGVdCx'); i++) {
          await new Promise((resolve) => setTimeout(resolve, 50));
        }
      });
      expect(div.textContent).toContain('UQC7gZvGVdCx');
      expect(div.textContent).toContain('mM5wD3zn');
    } finally {
      await cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('ton'))('clears a rejected mnemonic on the TON tab and shows a secret-free error', async () => {
    const { div, cleanup } = await mountImportScreen();
    try {
      // Lane C: restore-first is the default tab — switch to Watch-only first.
      await clickTabTrigger(div, 'Watch-only');
      await selectChain(div, 'TON');
      const input = div.querySelector<HTMLInputElement>('#wallet-xpub');
      expect(input).not.toBeNull();
      await act(async () => {
        setInputValue(input!, TEST_MNEMONIC);
      });
      expect(input!.value).toBe(TEST_MNEMONIC);
      await clickButton(div, 'Add');
      await act(async () => {
        for (let i = 0; i < 20 && input!.value !== ''; i++) {
          await new Promise((resolve) => setTimeout(resolve, 50));
        }
      });
      expect(input!.value).toBe('');
      expect(div.textContent).toContain('input was cleared');
      expect(div.textContent).not.toContain(TEST_MNEMONIC);
      expect(div.innerHTML).not.toContain(TEST_MNEMONIC);
    } finally {
      await cleanup();
    }
  });
  it('stacks the intro above the import form in one column (S1)', async () => {
    // S1 (single-column stacked): the intro card sits above the
    // mode-specific form in one column at every width - no 5fr/7fr
    // split, no centred 720px column.
    const { div, cleanup } = await mountImportScreen();
    try {
      const main = div.querySelector('main');
      expect(main).not.toBeNull();
      const outlet = main?.children[0] as Element | undefined;
      const root = outlet?.children[0] as Element | undefined;
      expect(root?.className).toContain('space-y-6');
      expect(root?.className).not.toContain('lg:grid');
      expect(root?.className).not.toContain('lg:grid-cols-[5fr_7fr]');
      expect(root?.className).not.toMatch(
        /(^|\s)grid-cols-\[5fr_7fr\](\s|$)/,
      );
      expect(root?.textContent).toContain('Import a wallet');
    } finally {
      await cleanup();
    }
  });

  it('offers all 95 chains in the watch-only search, including SOL', async () => {
    // Token gaps, item 6 + item 8: the watch-only picker offered only
    // BTC/ETH/TRX/TON even though validation, derivation and the label
    // map already cover all 84 registry chains — a SOL address could not
    // be watched at all. UI/UX Round 2, item 3: the picker is a search
    // bar now, so the test opens it and checks every chain is an option.
    const { div, cleanup } = await mountImportScreen();
    try {
      await clickTabTrigger(div, 'Watch-only');
      const search = div.querySelector<HTMLInputElement>(
        '#watch-only-chain-search',
      );
      expect(search).not.toBeNull();
      await act(async () => {
        search!.focus();
        search!.click();
      });
      await act(async () => {
        for (let i = 0; i < 20 && !div.querySelector('[role="listbox"]'); i++) {
          await new Promise((resolve) => setTimeout(resolve, 50));
        }
      });
      const options = [...div.querySelectorAll('[role="option"]')];
      // Phase 11, Lane F: the picker offers the template's share of
      // the registry — all 95 in-repo, only Ethereum under minimal.
      expect(options).toHaveLength(templateExpectedChains(SUPPORTED_CHAINS).length);
      for (const [name, chain] of [
        ['Bitcoin', 'btc'],
        ['Ethereum', 'eth'],
        ['TRON', 'trx'],
        ['TON', 'ton'],
        ['Solana', 'sol'],
        ['BNB Smart Chain', 'bsc'],
        ['Polygon', 'matic'],
        ['Arbitrum One', 'arb'],
        ['OP Mainnet', 'op'],
        ['Base', 'base'],
        ['Avalanche C-Chain', 'avax'],
        ['Litecoin', 'ltc'],
        ['Dogecoin', 'doge'],
        ['Gnosis', 'gnosis'],
        ['Celo', 'celo'],
        ['Linea', 'linea'],
        ['Mantle', 'mantle'],
        ['Scroll', 'scroll'],
        ['opBNB', 'opbnb'],
        ['Metis', 'metis'],
        ['Aurora', 'aurora'],
        ['Fantom', 'fantom'],
        ['ZKsync Era', 'zksync'],
        ['Cosmos Hub', 'cosmos'],
        ['Ronin', 'ronin'],
      ] as [string, ChainId][]) {
        expect(
          options.some((option) => option.textContent?.includes(name)),
          `watch-only picker offers ${name}`,
        ).toBe(templateAllowsChain(chain));
      }
      // Selecting a chain changes the label — Solana where offered,
      // Ethereum under the single-chain template.
      if (templateAllowsChain('sol')) {
        await selectChain(div, 'SOL');
        expect(
          div.querySelector('label[for="wallet-xpub"]')?.textContent?.trim(),
        ).toBe('Address');
        expect(div.querySelector('#wallet-xpub')?.getAttribute('aria-label')).toBe(
          'Solana public address',
        );
      } else {
        await selectChain(div, 'Ethereum');
        expect(
          div.querySelector('label[for="wallet-xpub"]')?.textContent?.trim(),
        ).toBe('Address or xpub');
        expect(div.querySelector('#wallet-xpub')?.getAttribute('aria-label')).toBe(
          'Ethereum address (0x…) or account public key (xpub)',
        );
      }
    } finally {
      await cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('sol'))('adds a watch-only Solana address and lists it', async () => {
    // Token gaps, item 6: end-to-end watch-only for SOL, with the
    // public Lane 1 address (known live balance 0.00236821 SOL).
    const SOL_ADDRESS = '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM';
    const { div, cleanup } = await mountImportScreen();
    try {
      await clickTabTrigger(div, 'Watch-only');
      await selectChain(div, 'SOL');
      const input = div.querySelector<HTMLInputElement>('#wallet-xpub');
      expect(input).not.toBeNull();
      await act(async () => {
        setInputValue(input!, SOL_ADDRESS);
      });
      await clickButton(div, 'Add');
      // The imported list truncates the address (first 12 + last 8
      // chars); the full address never appears in the DOM.
      await act(async () => {
        for (let i = 0; i < 20 && !div.textContent?.includes('4uQeVj5tqViQ'); i++) {
          await new Promise((resolve) => setTimeout(resolve, 50));
        }
      });
      expect(div.textContent).toContain('4uQeVj5tqViQ');
      expect(div.textContent).toContain('WCJziofM');
    } finally {
      await cleanup();
    }
  });
});

describe.sequential('ImportWalletScreen (T41)', () => {
  it('clears a pasted mnemonic from the field when validation rejects it', async () => {
    const previousUrl = window.location.href;
    const previousState = window.history.state;
    const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;

    const div = document.createElement('div');
    document.body.appendChild(div);
    const root = createRoot(div);
    testGlobal.IS_REACT_ACT_ENVIRONMENT = true;

    try {
      window.history.pushState({}, '', '/import-wallet');
      await act(async () => {
        root.render(<App />);
      });
      await waitForImportScreen(div);

      // Lane C: restore-first is the default tab — switch to Watch-only first.
      // (Radix Tabs activates on mousedown, not click.)
      const watchOnlyTab = [...div.querySelectorAll('button')].find(
        (button) => button.textContent === 'Watch-only',
      );
      expect(watchOnlyTab).not.toBeUndefined();
      await act(async () => {
        watchOnlyTab!.dispatchEvent(
          new MouseEvent('mousedown', { bubbles: true, button: 0 }),
        );
        watchOnlyTab!.click();
      });

      const input = div.querySelector<HTMLInputElement>('#wallet-xpub');
      expect(input).not.toBeNull();
      await act(async () => {
        setInputValue(input!, TEST_MNEMONIC);
      });
      expect(input!.value).toBe(TEST_MNEMONIC);

      const addButton = [...div.querySelectorAll('button')].find(
        (button) => button.textContent === 'Add',
      );
      expect(addButton).not.toBeUndefined();
      await act(async () => {
        addButton!.click();
        // Flush the async extended-key validation and the re-render.
        for (let i = 0; i < 20 && input!.value !== ''; i++) {
          await new Promise((resolve) => setTimeout(resolve, 50));
        }
      });

      expect(input!.value).toBe('');
      expect(div.textContent).toContain('input was cleared');
      expect(div.textContent).not.toContain(TEST_MNEMONIC);
    } finally {
      try {
        await act(async () => {
          root.unmount();
        });
      } finally {
        div.remove();
        window.history.replaceState(previousState, '', previousUrl);
        if (previousActEnvironment === undefined) {
          delete testGlobal.IS_REACT_ACT_ENVIRONMENT;
        } else {
          testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
        }
      }
    }
  });

  it('reports garbage watch-only input in plain language, never validator jargon (Deep Audit 2, D-F2)', async () => {
    const previousUrl = window.location.href;
    const previousState = window.history.state;
    const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;

    const div = document.createElement('div');
    document.body.appendChild(div);
    const root = createRoot(div);
    testGlobal.IS_REACT_ACT_ENVIRONMENT = true;

    try {
      window.history.pushState({}, '', '/import-wallet');
      await act(async () => {
        root.render(<App />);
      });
      await waitForImportScreen(div);

      const watchOnlyTab = [...div.querySelectorAll('button')].find(
        (button) => button.textContent === 'Watch-only',
      );
      expect(watchOnlyTab).not.toBeUndefined();
      await act(async () => {
        watchOnlyTab!.dispatchEvent(
          new MouseEvent('mousedown', { bubbles: true, button: 0 }),
        );
        watchOnlyTab!.click();
      });

      const input = div.querySelector<HTMLInputElement>('#wallet-xpub');
      expect(input).not.toBeNull();
      await act(async () => {
        setInputValue(input!, 'hello-not-an-address');
      });
      const addButton = [...div.querySelectorAll('button')].find(
        (button) => button.textContent === 'Add',
      );
      expect(addButton).not.toBeUndefined();
      await act(async () => {
        addButton!.click();
        for (let i = 0; i < 20 && input!.value !== ''; i++) {
          await new Promise((resolve) => setTimeout(resolve, 50));
        }
      });

      expect(input!.value).toBe('');
      const error = div.querySelector('[role="alert"]');
      expect(error?.textContent).toContain(
        "That doesn't look like a wallet address or public key. The input was cleared; never paste a mnemonic, seed or private key here.",
      );
      // The error itself carries no validator jargon (the page's
      // disclosure elsewhere may still name extended keys).
      expect(error?.textContent).not.toContain('base58');
      expect(error?.textContent).not.toContain('extended key');
    } finally {
      try {
        await act(async () => {
          root.unmount();
        });
      } finally {
        div.remove();
        window.history.replaceState(previousState, '', previousUrl);
        if (previousActEnvironment === undefined) {
          delete testGlobal.IS_REACT_ACT_ENVIRONMENT;
        } else {
          testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
        }
      }
    }
  });

  it('shows the do-not-enter-secrets label guidance (R02-F09)', async () => {
    const previousUrl = window.location.href;
    const previousState = window.history.state;
    const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
    const div = document.createElement('div');
    document.body.appendChild(div);
    const root = createRoot(div);
    testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
    try {
      window.history.pushState({}, '', '/import-wallet');
      await act(async () => {
        root.render(<App />);
      });
      await waitForImportScreen(div);
      // Lane C: the label guidance lives in the Watch-only form.
      // (Radix Tabs activates on mousedown, not click.)
      const watchOnlyTab = [...div.querySelectorAll('button')].find(
        (button) => button.textContent === 'Watch-only',
      );
      expect(watchOnlyTab).not.toBeUndefined();
      await act(async () => {
        watchOnlyTab!.dispatchEvent(
          new MouseEvent('mousedown', { bubbles: true, button: 0 }),
        );
        watchOnlyTab!.click();
      });
      // Lane X (Lane D #42): "Labels are plain text. No secrets."
      expect(div.textContent).toContain('Never paste a private key or phrase.');
      expect(div.textContent).toContain('Mainnet only.');
    } finally {
      try {
        await act(async () => {
          root.unmount();
        });
      } finally {
        div.remove();
        window.history.replaceState(previousState, '', previousUrl);
        if (previousActEnvironment === undefined) {
          delete testGlobal.IS_REACT_ACT_ENVIRONMENT;
        } else {
          testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
        }
      }
    }
  });
});

describe.sequential('ImportWalletScreen recovery phrase (Phase 1.3)', () => {
  // Standard public BIP-39 test vector — disposable test data, never a real secret.
  const VALID_MNEMONIC =
    'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about';
  const TEST_PASSWORD = 'correct horse battery staple';

  beforeEach(() => {
    localStorage.clear();
    deleteVault();
  });

  afterEach(() => {
    localStorage.clear();
    deleteVault();
  });

  async function mountImportScreen() {
    const previousUrl = window.location.href;
    const previousState = window.history.state;
    const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
    const div = document.createElement('div');
    document.body.appendChild(div);
    const root = createRoot(div);
    testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
    window.history.pushState({}, '', '/import-wallet');
    await act(async () => {
      root.render(<App />);
    });
    await waitForImportScreen(div);
    return {
      div,
      cleanup: async () => {
        try {
          await act(async () => {
            root.unmount();
          });
        } finally {
          div.remove();
          window.history.replaceState(previousState, '', previousUrl);
          if (previousActEnvironment === undefined) {
            delete testGlobal.IS_REACT_ACT_ENVIRONMENT;
          } else {
            testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
          }
        }
      },
    };
  }

  async function clickButton(div: HTMLDivElement, text: string) {
    const button = [...div.querySelectorAll('button')].find(
      (candidate) => candidate.textContent === text,
    );
    expect(button).not.toBeUndefined();
    await act(async () => {
      button!.click();
    });
  }

  async function waitFor(
    div: HTMLDivElement,
    predicate: () => boolean,
    attempts = 60,
  ) {
    await act(async () => {
      for (let i = 0; i < attempts && !predicate(); i++) {
        await new Promise((resolve) => setTimeout(resolve, 50));
      }
    });
    expect(predicate()).toBe(true);
  }

  async function openPhraseMode(div: HTMLDivElement) {
    // Batch 4 segmented control: Phrase is the default segment.
    await clickButton(div, 'Phrase');
    expect(div.querySelector('#recovery-phrase')).not.toBeNull();
  }

  async function restorePhrase(div: HTMLDivElement, phrase: string) {
    const input = div.querySelector<HTMLInputElement>('#recovery-phrase');
    expect(input).not.toBeNull();
    await act(async () => {
      setInputValue(input!, phrase);
    });
    // B11: ambiguous word counts list scheme candidates and ask for
    // an explicit BIP-39 confirmation before restoring.
    const confirm = div.querySelector<HTMLInputElement>(
      '#import-bip39-confirmation',
    );
    if (confirm !== null && !confirm.checked) {
      await act(async () => {
        confirm.click();
      });
    }
    await clickButton(div, 'Restore wallet');
  }

  it('normalises pasted phrase whitespace without altering words', () => {
    expect(normalisePhrasePaste('  abandon\n abandon\t about  ')).toBe(
      'abandon abandon about',
    );
  });

  it('segmented control offers Phrase, Private key and Watch-only; private key imports a disposable EVM key', async () => {
    localStorage.clear();
    const { div, cleanup } = await mountImportScreen();
    try {
      const group = div.querySelector('[role="group"][aria-label="Import mode"]');
      expect(group).not.toBeNull();
      const labels = [...(group?.querySelectorAll('button') ?? [])].map(
        (button) => button.textContent,
      );
      expect(labels).toEqual(['Phrase', 'Private key', 'Watch-only']);
      await clickButton(div, 'Private key');
      expect(div.textContent).toContain('Import a private key');
      expect(div.textContent).toContain('no backup words');
      expect(div.textContent).toContain('You can send from this key on EVM chains');
      expect(div.querySelector('#recovery-phrase')).toBeNull();
      expect(div.querySelector('#wallet-xpub')).toBeNull();
      // Disposable secp256k1 test scalar 1 — controls no real funds.
      const keyInput = div.querySelector<HTMLInputElement>('#private-key-input');
      const pwInput = div.querySelector<HTMLInputElement>('#private-key-password');
      const pwConfirm = div.querySelector<HTMLInputElement>('#private-key-password-confirm');
      expect(keyInput).not.toBeNull();
      setInputValue(keyInput!, '0000000000000000000000000000000000000000000000000000000000000001');
      setInputValue(pwInput!, 'disposable-test-password');
      setInputValue(pwConfirm!, 'disposable-test-password');
      const ack = div.querySelector<HTMLInputElement>('input[type="checkbox"]');
      expect(ack).not.toBeNull();
      await act(async () => { ack!.click(); });
      await clickButton(div, 'Import key');
      // Sealing runs PBKDF2 600k — wait for the stored list to render.
      for (let i = 0; i < 50 && !div.textContent?.includes('Imported keys on this device'); i += 1) {
        await act(async () => { await new Promise((r) => setTimeout(r, 200)); });
      }
      expect(div.textContent).toContain('0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf');
      expect(div.querySelector<HTMLInputElement>('#private-key-input')?.value).toBe('');
      const stored = localStorage.getItem('bawa-imported-keys:v1') ?? '';
      expect(stored).not.toContain('0000000000000000000000000000000000000000000000000000000000000001');
      await clickButton(div, 'Remove');
      expect(div.textContent).not.toContain('Imported keys on this device');
      await clickButton(div, 'Phrase');
      expect(div.querySelector('#recovery-phrase')).not.toBeNull();
      // Passphrase guidance sits behind Advanced, closed by default.
      const advanced = [...div.querySelectorAll('details')].find((d) =>
        d.querySelector('summary')?.textContent?.includes('Advanced'),
      );
      expect(advanced).not.toBeUndefined();
      expect(advanced?.open).toBe(false);
      expect(advanced?.textContent).toContain('a different passphrase = a different');
    } finally {
      await cleanup();
    }
  });

  it('rejects an invalid recovery phrase and clears the input', async () => {
    const { div, cleanup } = await mountImportScreen();
    try {
      await openPhraseMode(div);
      await restorePhrase(div, 'hello world');
      await waitFor(div, () =>
        (div.textContent ?? '').includes('Enter a 12-, 15-, 18-, 21- or 24-word recovery phrase.'),
      );
      const input = div.querySelector<HTMLInputElement>('#recovery-phrase');
      expect(input?.value).toBe('');
      expect(div.textContent).not.toContain('hello world');
    } finally {
      await cleanup();
    }
  });

  it('restores a valid phrase and shows Ethereum-first addresses', async () => {
    const { div, cleanup } = await mountImportScreen();
    try {
      await openPhraseMode(div);
      await restorePhrase(div, VALID_MNEMONIC);
      await waitFor(div, () =>
        (div.textContent ?? '').includes('Check addresses'),
      );
      // The phrase input is cleared immediately after use.
      expect(div.querySelector('#recovery-phrase')).toBeNull();
      expect(div.textContent).not.toContain(VALID_MNEMONIC);
      const expected = await deriveAddresses(VALID_MNEMONIC);
      // The same addresses creation derives (core.test.ts round-trip).
      expect(div.textContent).toContain(expected.eth);
      expect(div.textContent).toContain(expected.btc);
      expect(div.textContent).toContain(expected.trx);
      expect(div.textContent).toContain(expected.ton);
      const text = div.textContent as string;
      expect(text.indexOf('Ethereum')).toBeLessThan(text.indexOf('Bitcoin'));
      expect(text.indexOf('Bitcoin')).toBeLessThan(text.indexOf('TRON'));
      expect(text.indexOf('TRON')).toBeLessThan(text.indexOf('TON'));
    } finally {
      await cleanup();
    }
  }, 30_000);

  it('restores a valid 15-word phrase (BIP-39 allows 12/15/18/21/24)', async () => {
    // Token gaps, item 10: the repo's own published test vector is 15
    // words (docs/mainnet/MAINNET-VECTORS.md), but the submit gate
    // only accepted 12 or 24, so the vector could not be imported at
    // all — the preview step never appeared. BIP-39 word counts are
    // 12/15/18/21/24; all of them must reach the preview.
    const VEC =
      'ripple scissors kick mammal hire column oak again sun offer wealth tomorrow wagon turn fatal';
    const { div, cleanup } = await mountImportScreen();
    try {
      await openPhraseMode(div);
      await restorePhrase(div, VEC);
      await waitFor(div, () =>
        (div.textContent ?? '').includes('Check addresses'),
      );
      const expected = await deriveAddresses(VEC);
      expect(div.textContent).toContain(expected.eth);
      expect(div.textContent).toContain(expected.btc);
      expect(div.textContent).toContain(expected.trx);
      expect(div.textContent).toContain(expected.ton);
    } finally {
      await cleanup();
    }
  }, 30_000);

  it('restores a valid 18-word phrase (BIP-39 allows 12/15/18/21/24)', async () => {
    // Lane D, gap 17: only 12/15/24 had tests — 18 and 21 were
    // accepted by the gate but never proven to reach the preview.
    // All-zero-entropy BIP-39 vector (public, deterministic, never
    // funded): 17× 'abandon' + 'agent'.
    const VEC =
      'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon agent';
    const { div, cleanup } = await mountImportScreen();
    try {
      await openPhraseMode(div);
      await restorePhrase(div, VEC);
      await waitFor(div, () =>
        (div.textContent ?? '').includes('Check addresses'),
      );
      const expected = await deriveAddresses(VEC);
      expect(div.textContent).toContain(expected.eth);
      expect(div.textContent).toContain(expected.btc);
      expect(div.textContent).toContain(expected.trx);
      expect(div.textContent).toContain(expected.ton);
    } finally {
      await cleanup();
    }
  }, 30_000);

  it('restores a valid 21-word phrase (BIP-39 allows 12/15/18/21/24)', async () => {
    // Lane D, gap 17: same as the 18-word test — all-zero-entropy
    // BIP-39 vector: 20× 'abandon' + 'admit'.
    const VEC =
      'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon admit';
    const { div, cleanup } = await mountImportScreen();
    try {
      await openPhraseMode(div);
      await restorePhrase(div, VEC);
      await waitFor(div, () =>
        (div.textContent ?? '').includes('Check addresses'),
      );
      const expected = await deriveAddresses(VEC);
      expect(div.textContent).toContain(expected.eth);
      expect(div.textContent).toContain(expected.btc);
      expect(div.textContent).toContain(expected.trx);
      expect(div.textContent).toContain(expected.ton);
    } finally {
      await cleanup();
    }
  }, 30_000);

  it('derives the preview with the passphrase when one is entered', async () => {
    // Lane C, item 5: the 25-word form lives in the SAME field as the
    // 24-word form — there is no second section. Pasting 25 words uses
    // the 25th word as the BIP-39 passphrase.
    const { div, cleanup } = await mountImportScreen();
    try {
      await openPhraseMode(div);
      // B03: a separate byte-exact passphrase field is offered in
      // Advanced; the legacy 25-word single-field form still works.
      expect(div.querySelector('#import-passphrase')).not.toBeNull();
      await restorePhrase(div, `${VALID_MNEMONIC} TREZOR`);
      await waitFor(div, () =>
        (div.textContent ?? '').includes('Check addresses'),
      );
      const withPassphrase = await deriveAddresses(VALID_MNEMONIC, 'TREZOR');
      const withoutPassphrase = await deriveAddresses(VALID_MNEMONIC);
      expect(div.textContent).toContain(withPassphrase.eth);
      expect(div.textContent).not.toContain(withoutPassphrase.eth);
      expect(div.textContent).toContain('Extra word = BIP-39 passphrase');
    } finally {
      await cleanup();
    }
  }, 30_000);

  it('counts 25 words as ready to restore and names the 25-word form (1B-F21)', async () => {
    const { div, cleanup } = await mountImportScreen();
    try {
      await openPhraseMode(div);
      const input = div.querySelector<HTMLInputElement>('#recovery-phrase');
      expect(input).not.toBeNull();
      await act(async () => {
        // TEST_MNEMONIC is 24 words; the extra word makes 25.
        setInputValue(input!, `${TEST_MNEMONIC} TREZOR`);
      });
      expect(div.textContent).toContain('25 words — 24 plus passphrase');
      await act(async () => {
        setInputValue(input!, 'abandon '.repeat(12).trim() + ' extra');
      });
      expect(div.textContent).toContain(
        '13 words — a phrase has 12, 15, 18, 21 or 24 words (25 with a passphrase).',
      );
    } finally {
      await cleanup();
    }
  });

  it('offers to add a new account when the same phrase is imported again', async () => {
    // Lane C, item 6: importing the SAME phrase twice used to hit the
    // "delete your vault first" wall. Now it offers a new account from
    // the same phrase — Account 2 — with no deletion.
    const { readVaultAccounts } = await import('../wallet/vault');
    const first = await mountImportScreen();
    try {
      await openPhraseMode(first.div);
      await restorePhrase(first.div, VALID_MNEMONIC);
      await waitFor(first.div, () =>
        (first.div.textContent ?? '').includes('Check addresses'),
      );
      const password = first.div.querySelector<HTMLInputElement>(
        '#import-vault-password',
      );
      const confirm = first.div.querySelector<HTMLInputElement>(
        '#import-vault-password-confirm',
      );
      await act(async () => {
        setInputValue(password!, TEST_PASSWORD);
        setInputValue(confirm!, TEST_PASSWORD);
      });
      await clickButton(first.div, 'Save wallet');
      await waitFor(first.div, () =>
        (first.div.textContent ?? '').includes('Wallet restored'),
      );
      expect(readVaultAccounts()).toEqual([0]);
    } finally {
      await first.cleanup();
    }
    const second = await mountImportScreen();
    try {
      await openPhraseMode(second.div);
      await restorePhrase(second.div, VALID_MNEMONIC);
      await waitFor(second.div, () =>
        (second.div.textContent ?? '').includes('Same phrase'),
      );
      expect(second.div.textContent).not.toContain('delete the existing vault');
      await clickButton(second.div, 'Add as Account 2');
      await waitFor(second.div, () =>
        (second.div.textContent ?? '').includes('Account 2 added'),
      );
      expect(readVaultAccounts()).toEqual([0, 1]);
    } finally {
      await second.cleanup();
    }
  }, 60_000);

  it('offers a confirmed replace when a different phrase is imported', async () => {
    // Lane C, item 6: a DIFFERENT phrase still needs a vault replace —
    // one vault holds one phrase — but the screen now says so after
    // comparing, instead of blocking before the phrase is even read.
    // Deep Audit 2 (D-F6): the replace is offered here, behind a
    // two-step confirm, and lands back in the normal save flow with
    // the entered phrase still loaded — no detour via Security.
    const { generateBip39Mnemonic } = await import('../wallet/bip39-validation');
    const other = generateBip39Mnemonic(
      256,
      Uint8Array.from({ length: 32 }, (_, i) => 255 - i),
    );
    expect(other).not.toBe(VALID_MNEMONIC);
    const first = await mountImportScreen();
    try {
      await openPhraseMode(first.div);
      await restorePhrase(first.div, VALID_MNEMONIC);
      await waitFor(first.div, () =>
        (first.div.textContent ?? '').includes('Check addresses'),
      );
      const password = first.div.querySelector<HTMLInputElement>(
        '#import-vault-password',
      );
      const confirm = first.div.querySelector<HTMLInputElement>(
        '#import-vault-password-confirm',
      );
      await act(async () => {
        setInputValue(password!, TEST_PASSWORD);
        setInputValue(confirm!, TEST_PASSWORD);
      });
      await clickButton(first.div, 'Save wallet');
      await waitFor(first.div, () =>
        (first.div.textContent ?? '').includes('Wallet restored'),
      );
    } finally {
      await first.cleanup();
    }
    const second = await mountImportScreen();
    try {
      await openPhraseMode(second.div);
      await restorePhrase(second.div, other);
      await waitFor(second.div, () =>
        (second.div.textContent ?? '').includes('Different phrase'),
      );
      expect(second.div.textContent).toContain('Replace wallet');
      expect(second.div.textContent).toContain('Add account instead');
      await clickButton(second.div, 'Replace wallet');
      await waitFor(second.div, () =>
        (second.div.textContent ?? '').includes('stays on the device until the new wallet'),
      );
      await clickButton(second.div, 'Yes, replace');
      // Back in the normal save flow, phrase still loaded. The old
      // vault must still exist: confirmation alone deletes nothing.
      await waitFor(second.div, () =>
        (second.div.textContent ?? '').includes('Check addresses'),
      );
      expect(hasVault()).toBe(true);
      expect(second.div.textContent).toContain('current wallet stays saved');
      const password = second.div.querySelector<HTMLInputElement>(
        '#import-vault-password',
      );
      const confirm = second.div.querySelector<HTMLInputElement>(
        '#import-vault-password-confirm',
      );
      await act(async () => {
        setInputValue(password!, TEST_PASSWORD);
        setInputValue(confirm!, TEST_PASSWORD);
      });
      await clickButton(second.div, 'Replace and save');
      await waitFor(second.div, () =>
        (second.div.textContent ?? '').includes('Wallet restored'),
      );
      expect(hasVault()).toBe(true);
    } finally {
      await second.cleanup();
    }
  }, 60_000);

  it('saves the restored wallet to the vault', async () => {
    const { div, cleanup } = await mountImportScreen();
    try {
      await openPhraseMode(div);
      await restorePhrase(div, VALID_MNEMONIC);
      await waitFor(div, () =>
        (div.textContent ?? '').includes('Check addresses'),
      );
      const password = div.querySelector<HTMLInputElement>(
        '#import-vault-password',
      );
      const confirm = div.querySelector<HTMLInputElement>(
        '#import-vault-password-confirm',
      );
      expect(password).not.toBeNull();
      expect(confirm).not.toBeNull();
      await act(async () => {
        setInputValue(password!, TEST_PASSWORD);
        setInputValue(confirm!, TEST_PASSWORD);
      });
      await clickButton(div, 'Save wallet');
      await waitFor(div, () =>
        (div.textContent ?? '').includes('Wallet restored'),
      );
      expect(hasVault()).toBe(true);
      // Merge 1 (Lane B): an imported mnemonic is recorded as
      // 'imported', not 'created'.
      expect(vaultProvenance()).toEqual({
        source: 'imported',
        isTesting: false,
      });
      expect(div.textContent).not.toContain(VALID_MNEMONIC);
    } finally {
      await cleanup();
    }
  }, 30_000);

  it('offers to continue to a pending send link after restoring', async () => {
    // Reverify lane 1 (UI/UX round 2, item 2): the wallet was imported
    // from a shared payment link — the restored screen must offer to
    // continue to Send with that payment filled in, like the
    // create-wallet ready screen does, not drop the link. The
    // create flow had this; the import flow never got it.
    sessionStorage.setItem(
      'bawa-pending-send-link',
      'chain=eth&to=0x742d35Cc6634C0532925a3b844Bc454e4438f44e&amount=0.5',
    );
    const { div, cleanup } = await mountImportScreen();
    try {
      await openPhraseMode(div);
      await restorePhrase(div, VALID_MNEMONIC);
      await waitFor(div, () =>
        (div.textContent ?? '').includes('Check addresses'),
      );
      const password = div.querySelector<HTMLInputElement>(
        '#import-vault-password',
      );
      const confirm = div.querySelector<HTMLInputElement>(
        '#import-vault-password-confirm',
      );
      expect(password).not.toBeNull();
      expect(confirm).not.toBeNull();
      await act(async () => {
        setInputValue(password!, TEST_PASSWORD);
        setInputValue(confirm!, TEST_PASSWORD);
      });
      await clickButton(div, 'Save wallet');
      await waitFor(div, () =>
        (div.textContent ?? '').includes('Wallet restored'),
      );
      const link = div.querySelector(
        'a[href="/send?chain=eth&to=0x742d35Cc6634C0532925a3b844Bc454e4438f44e&amount=0.5"]',
      );
      expect(link).not.toBeNull();
      expect(link?.textContent).toContain('Continue to send');
    } finally {
      sessionStorage.removeItem('bawa-pending-send-link');
      await cleanup();
    }
  }, 30_000);

  it('shows no continue-to-send link after restoring without a pending send link', async () => {
    sessionStorage.removeItem('bawa-pending-send-link');
    const { div, cleanup } = await mountImportScreen();
    try {
      await openPhraseMode(div);
      await restorePhrase(div, VALID_MNEMONIC);
      await waitFor(div, () =>
        (div.textContent ?? '').includes('Check addresses'),
      );
      const password = div.querySelector<HTMLInputElement>(
        '#import-vault-password',
      );
      const confirm = div.querySelector<HTMLInputElement>(
        '#import-vault-password-confirm',
      );
      expect(password).not.toBeNull();
      expect(confirm).not.toBeNull();
      await act(async () => {
        setInputValue(password!, TEST_PASSWORD);
        setInputValue(confirm!, TEST_PASSWORD);
      });
      await clickButton(div, 'Save wallet');
      await waitFor(div, () =>
        (div.textContent ?? '').includes('Wallet restored'),
      );
      expect(div.textContent).not.toContain('Continue to send');
    } finally {
      await cleanup();
    }
  }, 30_000);

  it('warns before leaving while the restored wallet is being saved, and stops warning once it is saved', async () => {
    // Q3 (DECISIONS §61 follow-up): the restore path creates a vault
    // with the same async KDF as the create path, so it has the same
    // silently-aborted window. This test uses the real vault (like
    // the other save tests here): the poll samples the guard every
    // 25 ms while the save is in flight, so it observes the guard
    // armed at least once before 'Wallet restored' appears.
    const dispatchBeforeUnload = () =>
      window.dispatchEvent(new Event('beforeunload', { cancelable: true }));
    const { div, cleanup } = await mountImportScreen();
    try {
      await openPhraseMode(div);
      await restorePhrase(div, VALID_MNEMONIC);
      await waitFor(div, () =>
        (div.textContent ?? '').includes('Check addresses'),
      );
      const password = div.querySelector<HTMLInputElement>(
        '#import-vault-password',
      );
      const confirm = div.querySelector<HTMLInputElement>(
        '#import-vault-password-confirm',
      );
      await act(async () => {
        setInputValue(password!, TEST_PASSWORD);
        setInputValue(confirm!, TEST_PASSWORD);
      });
      // No guard before saving.
      expect(dispatchBeforeUnload()).toBe(true);
      await clickButton(div, 'Save wallet');
      let warned = false;
      await act(async () => {
        for (
          let i = 0;
          i < 80 &&
          !warned &&
          !(div.textContent ?? '').includes('Wallet restored');
          i++
        ) {
          warned = dispatchBeforeUnload() === false;
          if (!warned) {
            await new Promise((resolve) => setTimeout(resolve, 25));
          }
        }
      });
      expect(warned).toBe(true);
      await waitFor(div, () =>
        (div.textContent ?? '').includes('Wallet restored'),
      );
      // Vault persisted: the guard is gone.
      expect(dispatchBeforeUnload()).toBe(true);
      expect(hasVault()).toBe(true);
    } finally {
      await cleanup();
    }
  }, 30_000);

});

describe('expandUniquePrefix', () => {
  it.each([
    ['aban', 'abandon '],
    ['ab', 'ab'],
    ['abandon', 'abandon'],
    ['abandon aban', 'abandon abandon '],
    ['aban ', 'aban '],
    ['', ''],
    ['ABAN', 'abandon '],
  ])('expandUniquePrefix(%j) returns %j', (input, expected) => {
    expect(expandUniquePrefix(input)).toBe(expected);
  });
});

// Watch-only address fan-out screen tests (Finish the Product, Lane B,
// 2026-11-23). One 0x address must watch all 59 0x EVM chains: the screen
// reports the fan-out and lists the import once, with all its chain
// badges. (Appended to this file: setInputValue, waitForImportScreen
// and testGlobal come from the module scope above; the mount/click
// helpers are scoped to this describe, mirroring the TON describe.)
describe.sequential('ImportWalletScreen watch-only address fan-out (Lane B)', () => {
  // BIP-39 test-vector EVM address (wallet/core.test.ts).
  const EVM_ADDRESS = '0x9858EfFD232B4033E47d90003D41EC34EcaEda94';

  async function mountImportScreen() {
    window.localStorage.clear();
    const previousUrl = window.location.href;
    const previousState = window.history.state;
    const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
    const div = document.createElement('div');
    document.body.appendChild(div);
    const root = createRoot(div);
    testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
    window.history.pushState({}, '', '/import-wallet');
    await act(async () => {
      root.render(<App />);
    });
    await waitForImportScreen(div);
    return {
      div,
      cleanup: async () => {
        try {
          await act(async () => {
            root.unmount();
          });
        } finally {
          div.remove();
          window.history.replaceState(previousState, '', previousUrl);
          if (previousActEnvironment === undefined) {
            delete testGlobal.IS_REACT_ACT_ENVIRONMENT;
          } else {
            testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
          }
        }
      },
    };
  }

  async function clickButton(div: HTMLDivElement, text: string) {
    const button = [...div.querySelectorAll('button')].find(
      (candidate) => candidate.textContent === text,
    );
    expect(button).not.toBeUndefined();
    await act(async () => {
      button!.click();
    });
  }

  async function clickTabTrigger(div: HTMLDivElement, text: string) {
    const trigger = [...div.querySelectorAll('button')].find(
      (candidate) => candidate.textContent === text,
    );
    expect(trigger).not.toBeUndefined();
    await act(async () => {
      trigger!.dispatchEvent(
        new MouseEvent('mousedown', { bubbles: true, button: 0 }),
      );
      trigger!.click();
    });
  }

  async function selectChain(div: HTMLDivElement, name: string) {
    const search = div.querySelector<HTMLInputElement>(
      '#watch-only-chain-search',
    );
    expect(search).not.toBeNull();
    await act(async () => {
      search!.focus();
      search!.click();
    });
    await act(async () => {
      for (let i = 0; i < 20 && !div.querySelector('[role="listbox"]'); i++) {
        await new Promise((resolve) => setTimeout(resolve, 50));
      }
    });
    const options = [...div.querySelectorAll('[role="option"]')];
    const option = options.find((candidate) =>
      candidate.textContent?.includes(name),
    );
    expect(option, `watch-only picker offers ${name}`).not.toBeUndefined();
    await act(async () => {
      (option as HTMLElement).click();
    });
  }

  it('labels the ETH field as address-or-xpub', async () => {
    const { div, cleanup } = await mountImportScreen();
    try {
      await clickTabTrigger(div, 'Watch-only');
      await selectChain(div, 'Ethereum');
      expect(
        div.querySelector('label[for="wallet-xpub"]')?.textContent?.trim(),
      ).toBe('Address or xpub');
      expect(div.querySelector('#wallet-xpub')?.getAttribute('aria-label')).toBe(
        'Ethereum address (0x…) or account public key (xpub)',
      );
    } finally {
      await cleanup();
    }
  });

  it('fans one EVM address out to 64 chains and reports it', async () => {
    const { div, cleanup } = await mountImportScreen();
    try {
      await clickTabTrigger(div, 'Watch-only');
      await selectChain(div, 'Ethereum');
      const input = div.querySelector<HTMLInputElement>('#wallet-xpub');
      expect(input).not.toBeNull();
      await act(async () => {
        setInputValue(input!, EVM_ADDRESS);
      });
      await clickButton(div, 'Add');
      await act(async () => {
        for (
          let i = 0;
          i < 40 && !div.textContent?.includes('Watching this address on 64 chains');
          i++
        ) {
          await new Promise((resolve) => setTimeout(resolve, 50));
        }
      });
      expect(div.textContent).toContain('Watching this address on 64 chains.');
      // One grouped row: the truncated address once, with the family badges.
      expect(div.textContent).toContain('0x9858EfFD23');
      expect(div.textContent).toContain('EcaEda94');
      // Phase 11, Lane F: the imported row carries the family badges
      // of the chains the template offers — all five in-repo, only
      // Ethereum under minimal.
      for (const [badge, chain] of [
        ['ETH', 'eth'],
        ['BSC', 'bsc'],
        ['MATIC', 'matic'],
        ['ARB', 'arb'],
        ['FANTOM', 'fantom'],
      ] as const) {
        if (templateAllowsChain(chain)) {
          expect(div.textContent).toContain(badge);
        }
      }
      // Lane G1: 59 badges over eleven rows dominated the row — the
      // first eight show and the rest sit behind a disclosure. The
      // badges above stay in the DOM (inside the disclosure), so the
      // assertions above still hold; this pins the disclosure itself.
      expect(div.textContent).toContain('64 chains');
      expect(div.textContent).toContain('Show chains');
      expect(div.textContent).not.toContain('more chains');
      // The full address never appears in the DOM.
      expect(div.textContent).not.toContain(EVM_ADDRESS);
    } finally {
      await cleanup();
    }
  });

  it('says nothing changed when the same address is added twice', async () => {
    // Hero-switcher fix (D6): the second add must not fire the
    // "Watch-only wallet added." success toast above the "Nothing
    // changed." notice — the two contradicted each other in one view.
    const toastSpy = vi.spyOn(toast, 'success');
    const { div, cleanup } = await mountImportScreen();
    try {
      await clickTabTrigger(div, 'Watch-only');
      await selectChain(div, 'Ethereum');
      const input = div.querySelector<HTMLInputElement>('#wallet-xpub');
      expect(input).not.toBeNull();
      await act(async () => {
        setInputValue(input!, EVM_ADDRESS);
      });
      await clickButton(div, 'Add');
      await act(async () => {
        for (
          let i = 0;
          i < 40 && !div.textContent?.includes('Watching this address on 64 chains');
          i++
        ) {
          await new Promise((resolve) => setTimeout(resolve, 50));
        }
      });
      expect(toastSpy).toHaveBeenCalledTimes(1);
      expect(toastSpy).toHaveBeenCalledWith('Watch-only wallet added.');
      await act(async () => {
        setInputValue(input!, EVM_ADDRESS);
      });
      await clickButton(div, 'Add');
      await act(async () => {
        for (
          let i = 0;
          i < 40 && !div.textContent?.includes('already watched');
          i++
        ) {
          await new Promise((resolve) => setTimeout(resolve, 50));
        }
      });
      expect(div.textContent).toContain('already watched on all 64 chains');
      expect(toastSpy).toHaveBeenCalledTimes(1);
    } finally {
      toastSpy.mockRestore();
      await cleanup();
    }
  });
});

describe('iter51 paste bounds', () => {
  it('does not apply an overlong phrase paste', () => {
    expect(normalisePhrasePaste('word '.repeat(2_000))).toBe('');
    expect(normalisePhrasePaste('  abandon   ability ')).toBe('abandon ability');
  });
  it('only completes word-sized prefixes', () => {
    const long = 'abandon ' + 'x'.repeat(500);
    expect(expandUniquePrefix(long)).toBe(long);
  });
});
