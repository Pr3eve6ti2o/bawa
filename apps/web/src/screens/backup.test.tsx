// @vitest-environment jsdom

import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { App } from '../app/app';
import { createVault, deleteVault } from '../wallet/vault';
import { checkBackupShares, createBackupShares } from '../wallet/backup-shares';
import { setPassphraseUsed } from '../wallet/passphrase';
import {
  ALL_CHAIN_PROFILE_IDS,
  TEST_VAULT_PROFILE_IDS,
} from '../state/test-helpers';

// S3-A (P1 item 8): one Backup screen — the Recovery phrase tab (the
// old /mnemonic-backup) and the Backup shares tab (the old
// /backup-shares) under /mnemonic-backup. /backup-shares redirects to
// /mnemonic-backup?tab=shares. The safety quiz is gone: the reveal is
// password-only. The shares engine is mocked (deterministic fake
// shares); the vault itself is real, so the password and key flows
// are exercised for real.
vi.mock('../wallet/backup-shares', () => ({
  BACKUP_SHARE_SCHEMES: [
    { total: 3, threshold: 2, label: '2 of 3' },
    { total: 5, threshold: 2, label: '2 of 5' },
    { total: 5, threshold: 3, label: '3 of 5' },
  ],
  checkBackupShares: vi.fn(),
  createBackupShares: vi.fn(),
}));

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

// Standard public BIP-39 test vector — disposable test data, never a real secret.
const TEST_MNEMONIC =
  'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about';
const TEST_PASSWORD = 'correct horse battery staple';

// A vault created with only the original four profiles (the
// layout-rebuild fixture): the screen must still list all seven
// profiles the wallet uses, marking the three missing ones as not
// stored with this vault.
const TEST_PROFILES = [
  'bawa-btc-bip84-v1',
  'bawa-evm-bip44-v1',
  'bawa-trx-bip44-v1',
  'bawa-ton-v4r2-v1',
];

// Every distinct derivation profile across all 84 supported chains —
// the same dedup the create and import flows store in the vault.
// 1C-F16: the full profile list lives in the shared helper now
// (registry-derived, so it cannot drift from the chain table) — the
// hand-kept 27-string copy is gone. The four-profile TEST_PROFILES
// fixture above stays: one test's whole point is a vault created
// with only the original four.

// Clearly fake test shares — never real secrets, never generated from a
// real key; the mocked create function returns them verbatim.
const FAKE_SHARES = [
  'bawa-share-v1:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=',
  'bawa-share-v1:BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=',
  'bawa-share-v1:CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC=',
];

async function mountApp(path: string) {
  const previousUrl = window.location.href;
  const previousState = window.history.state;
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  window.history.pushState({}, '', path);
  await act(async () => {
    root.render(<App />);
  });
  // The backup screen is lazy-loaded: wait for the Suspense fallback to
  // clear before the tests assert on its content.
  await act(async () => {
    for (let i = 0; i < 40 && div.textContent?.includes('Loading…'); i++) {
      await new Promise((resolve) => setTimeout(resolve, 50));
    }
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

function setInputValue(input: HTMLInputElement, value: string): void {
  const setter = Object.getOwnPropertyDescriptor(
    window.HTMLInputElement.prototype,
    'value',
  )?.set;
  if (!setter) throw new Error('no input value setter');
  setter.call(input, value);
  input.dispatchEvent(new Event('input', { bubbles: true }));
}

function setTextareaValue(textarea: HTMLTextAreaElement, value: string): void {
  const setter = Object.getOwnPropertyDescriptor(
    window.HTMLTextAreaElement.prototype,
    'value',
  )?.set;
  if (!setter) throw new Error('no textarea value setter');
  setter.call(textarea, value);
  textarea.dispatchEvent(new Event('input', { bubbles: true }));
}

function findButton(div: HTMLDivElement, text: string): HTMLButtonElement {
  const button = [...div.querySelectorAll('button')].find(
    (candidate) => candidate.textContent === text,
  );
  if (!button) throw new Error(`button not found: ${text}`);
  return button as HTMLButtonElement;
}

async function waitForText(
  div: HTMLDivElement,
  text: string,
  attempts = 160,
): Promise<void> {
  for (let i = 0; i < attempts; i += 1) {
    if (div.textContent?.includes(text)) return;
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 50));
    });
  }
  throw new Error(`timed out waiting for text: ${text}`);
}

async function openPasswordStage(
  div: HTMLDivElement,
): Promise<HTMLInputElement> {
  await act(async () => {
    findButton(div, 'Reveal phrase').click();
  });
  const password = div.querySelector(
    '#reveal-password',
  ) as HTMLInputElement;
  expect(password).not.toBeNull();
  return password;
}

async function verifyPassword(
  div: HTMLDivElement,
  value: string,
): Promise<void> {
  const password = div.querySelector(
    '#reveal-password',
  ) as HTMLInputElement;
  await act(async () => {
    setInputValue(password, value);
  });
  await act(async () => {
    findButton(div, 'Verify').click();
  });
}

async function enterSharePassword(div: HTMLDivElement): Promise<void> {
  const password = div.querySelector(
    '#backup-shares-password',
  ) as HTMLInputElement | null;
  expect(password).not.toBeNull();
  await act(async () => {
    setInputValue(password!, TEST_PASSWORD);
  });
}

function phrasePanel(div: HTMLDivElement): Element {
  const panel = div.querySelector('[role="tabpanel"]');
  expect(panel).not.toBeNull();
  return panel?.firstElementChild as Element;
}

describe.sequential('BackupScreen (S3-A: one screen, two tabs)', () => {
  beforeEach(() => {
    localStorage.clear();
    deleteVault();
    vi.mocked(createBackupShares).mockReset();
    vi.mocked(checkBackupShares).mockReset();
  });

  afterEach(() => {
    localStorage.clear();
    deleteVault();
  });

  it('shares one empty state without a vault, with no tabs', async () => {
    const { div, cleanup } = await mountApp('/mnemonic-backup');
    try {
      expect(div.textContent).toContain('Nothing to back up yet.');
      expect(div.textContent).toContain('Create wallet');
      expect(div.querySelector('[role="tablist"]')).toBeNull();
      expect(div.textContent).not.toContain('Recovery profiles');
      expect(div.textContent).not.toContain('Reveal phrase');
    } finally {
      await cleanup();
    }
  });

  it('lists the stored recovery profiles with a vault', async () => {
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup');
    try {
      expect(div.textContent).toContain('Recovery profiles');
      for (const profileId of TEST_VAULT_PROFILE_IDS) {
        expect(div.textContent).toContain(profileId);
      }
      // The per-row note (Lane D row 153 shortened the disclosure
      // intro to one line, so the old intro clause is gone by design).
      expect(div.textContent).toContain(
        'Not stored — different addresses on restore',
      );
      expect(div.textContent).toContain('Back up the profile names with the words.');
      expect(div.textContent).toContain('On paper');
      expect(div.textContent).toContain('Never photographed');
      // UX-major Lane 5: the backup reads as one ordered path, with a
      // testable recovery step (restore in a fresh profile).
      expect(div.textContent).toContain('Write them down, in order, on paper.');
      expect(div.textContent).not.toContain('Reveal the words below.');
      // S3-A: the quiz step is gone.
      expect(div.textContent).not.toContain('Answer three safety questions.');
      expect(div.textContent).toContain('Test recovery in a fresh browser profile');
    } finally {
      await cleanup();
    }
  });

  it('warns that the recovery words alone are not the backup when a BIP-39 passphrase is used', async () => {
    // W-07 (audit fix): the card used to say "Your 24 words are the
    // only backup" even for a wallet created with a BIP-39 passphrase —
    // but the same words without the exact passphrase restore a
    // different wallet. The card must say so.
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    setPassphraseUsed(true);
    const { div, cleanup } = await mountApp('/mnemonic-backup');
    try {
      expect(div.textContent).toContain(
        'Your words plus passphrase are the backup.',
      );
      expect(div.textContent).toContain(
        'words alone restore a different wallet',
      );
    } finally {
      await cleanup();
    }
  });

  it('keeps the backup guidance as one compact list, not the same facts twice', async () => {
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup');
    try {
      const text = div.textContent ?? '';
      expect(text).toContain('On paper');
      expect(text).toContain('Never photographed');
      expect(text).toContain(
        "Reminders, not proof — the app can't verify them.",
      );
      // F3 (polish, I-09): the en-dash markers are gone — they read as
      // unchecked boxes on a list the app cannot verify.
      const guidance = div.querySelector('[aria-label="Backup guidance"]');
      expect(guidance?.textContent).not.toContain('–');
      // The long bulleted list said the same four facts as the compact
      // list; it is deleted, not shortened.
      expect(text).not.toContain(
        'The 24 words you wrote down when the wallet was created',
      );
      expect(text).not.toContain('Guidance. Not verified by this app.');
    } finally {
      await cleanup();
    }
  });

  it('lays the phrase tab in one column on desktop widths, keeping profiles and guidance as single-column stacks (S1)', async () => {
    // S1 (single-column stacked): the phrase tab is one column at every
    // width. The recovery profiles and guidance checklist stay
    // single-column divide-y stacks - gridding them would break their
    // dividers.
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup');
    try {
      const root = phrasePanel(div);
      expect(root?.className).toContain('space-y-4');
      expect(root?.className).not.toContain('lg:grid');
      expect(root?.className).not.toContain('lg:grid-cols-2');
      expect(root?.className).not.toMatch(/(^|\s)grid-cols-2(\s|$)/);
      const intro = [...root?.querySelectorAll('div[data-slot="card"]') ?? []].find((el) =>
        el.textContent?.includes('only backup'),
      ) as HTMLElement | undefined;
      expect(intro).not.toBeUndefined();
      expect(intro?.className).not.toContain('lg:col-span-2');
      const profiles = div.querySelector('[aria-labelledby="backup-profiles"]');
      const list = profiles?.querySelector('ul');
      expect(list).not.toBeNull();
      expect(list?.className).toContain('divide-y');
      expect(list?.className).not.toContain('lg:grid');
      const guidance = div.querySelector('[aria-label="Backup guidance"]');
      const guideList = [...(guidance?.querySelectorAll('ul') ?? [])].find((el) =>
        el.className.includes('divide-y'),
      );
      expect(guideList).not.toBeUndefined();
      expect(guideList?.className).toContain('divide-y');
      expect(guideList?.className).not.toContain('lg:grid-cols-2');
    } finally {
      await cleanup();
    }
  });

  it('hides the reveal section without a vault', async () => {
    const { div, cleanup } = await mountApp('/mnemonic-backup');
    try {
      expect(div.textContent).not.toContain('Reveal phrase');
    } finally {
      await cleanup();
    }
  });

  it('shows every distinct recovery profile, with the EVM chains collapsed to one Ethereum row', async () => {
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_PROFILES);
    const { div, cleanup } = await mountApp('/mnemonic-backup');
    try {
      const text = div.textContent ?? '';
      // The sixty chains with an EVM chain id share one profile, so Ethereum appears once.
      expect((text.match(/Ethereum/g) ?? []).length).toBe(1);
      // Solana, Litecoin and Dogecoin have their own profiles: they get
      // their own rows. A vault created with only the original four
      // profiles honestly marks them as not stored with this vault.
      expect(text).toContain('Solana');
      expect(text).toContain('Litecoin');
      expect(text).toContain('Dogecoin');
      expect(text).toContain('bawa-sol-bip44-v1');
      expect(text).toContain('bawa-ltc-bip84-v1');
      expect(text).toContain('bawa-doge-bip44-v1');
      const profiles = div.querySelector('[aria-labelledby="backup-profiles"]');
      expect(profiles?.querySelectorAll('li').length).toBe(30);
    } finally {
      await cleanup();
    }
  });

  it('names every recovery profile in plain words, not bare internal IDs', async () => {
    // F3 (polish, I-07): 20 of 30 rows used to show only an internal
    // ID ("bawa-cosmos-bip44-v1") while the screen tells the user to
    // "back up the profile names". Every row now leads with a human
    // name; the ID stays as small secondary text.
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, ALL_CHAIN_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup');
    try {
      const text = div.textContent ?? '';
      for (const name of [
        'Bitcoin',
        'Ethereum',
        'TRON',
        'TON',
        'Solana',
        'Litecoin',
        'Dogecoin',
        'Cosmos Hub',
        'Osmosis',
        'XRP Ledger',
        'Stellar',
        'Polkadot',
        'NEAR Protocol',
        'Aptos',
        'Tezos',
        'Algorand',
        'Hedera',
        'Injective',
        'Celestia',
        'dYdX',
        'Sei (Cosmos)',
        'Axelar',
        'Noble',
        'Juno',
        'Cardano',
        'Kaspa',
        'Starknet',
      ]) {
        expect(text).toContain(name);
      }
      // The IDs are still in the DOM as secondary text (restore logs
      // show them), but no row is a bare ID any more: each list item
      // carries a human name first.
      const profiles = div.querySelector('[aria-labelledby="backup-profiles"]');
      const items = [...(profiles?.querySelectorAll('li') ?? [])];
      expect(items).toHaveLength(30);
      for (const item of items) {
        const name = item.querySelector('span > span')?.textContent ?? '';
        expect(name).not.toMatch(/^bawa-/);
      }
    } finally {
      await cleanup();
    }
  });

  it('states the stored-profiles note once, above the list', async () => {
    // F3 (polish, I-08): "Stored with this vault." used to repeat on
    // all 30 rows. One line above the list says it; rows only carry a
    // note when they are NOT stored.
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, ALL_CHAIN_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup');
    try {
      const text = div.textContent ?? '';
      expect(text).toContain('30 of 30 stored.');
      expect((text.match(/Stored with this vault\./g) ?? []).length).toBe(0);
    } finally {
      await cleanup();
    }
  });

  it('marks all thirty profiles stored for a vault created with them', async () => {
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, ALL_CHAIN_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup');
    try {
      const text = div.textContent ?? '';
      for (const profileId of ALL_CHAIN_PROFILE_IDS) {
        expect(text).toContain(profileId);
      }
      expect(text).not.toContain('Not stored with this vault');
      const profiles = div.querySelector('[aria-labelledby="backup-profiles"]');
      expect(profiles?.querySelectorAll('li').length).toBe(30);
    } finally {
      await cleanup();
    }
  });

  it('requires the password before the phrase, and has no quiz', async () => {
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup');
    try {
      expect(div.textContent).toContain('Reveal phrase');
      expect(div.querySelector('#reveal-password')).toBeNull();
      await openPasswordStage(div);
      expect(div.querySelector('label[for="reveal-password"]')?.textContent).toBe('Password');
      expect(div.textContent).not.toContain('abandon');
      await verifyPassword(div, 'wrong password');
      await waitForText(div, 'Incorrect password.');
      expect(div.textContent).not.toContain('abandon');
      // The quiz is gone entirely: no question, no Show button gating.
      expect(div.textContent).not.toContain('Answer all three questions');
      expect(div.textContent).not.toContain('Show recovery phrase');
      expect(div.textContent).not.toContain('If someone else learns your 24 words');
    } finally {
      await cleanup();
    }
  });

  // Password verification runs a 600k-iteration PBKDF2 trial decrypt,
  // which can take several seconds while the full suite runs in parallel
  // workers.
  it('reveals on the password alone, marks the wallet backed up, and hides cleanly', async () => {
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup');
    try {
      expect(div.textContent).not.toContain('Backup step done');
      await openPasswordStage(div);
      await verifyPassword(div, TEST_PASSWORD);
      await waitForText(div, 'Hide phrase');
      expect(div.textContent).toContain('abandon');
      expect(div.textContent).toContain('about');
      // Revealing marks the wallet backed up.
      expect(div.textContent).toContain('Backup step done');
      // The revealed phrase can be copied whole (same CopyButton as
      // the create flow).
      const writeText = vi.fn(async () => {});
      Object.defineProperty(navigator, 'clipboard', {
        value: { writeText },
        configurable: true,
      });
      // P3-A (style B): the Copy-all button reads "Copy all 12 words"
      // for this 12-word test vault (R15: the count is the vault's own
      // word count, not a hardcoded 24).
      await act(async () => {
        [...div.querySelectorAll('button')].find((b) => b.getAttribute('aria-label') === 'Copy all 12 words')!.click();
      });
      await waitForText(div, 'All 12 words copied');
      expect(writeText).toHaveBeenCalledWith(TEST_MNEMONIC);
      // DA-124: the warning sits on the copy action itself.
      expect(div.textContent).toContain('All 12 words copied — clears in 60 s');
      expect(div.textContent).toContain('Paste only somewhere safe.');

      // Hiding clears the phrase from the screen.
      await act(async () => {
        findButton(div, 'Hide phrase').click();
      });
      expect(div.textContent).not.toContain('abandon');
      expect(div.textContent).toContain('Reveal phrase');
      // The backed-up state stays: hiding is not un-backing-up.
      expect(div.textContent).toContain('Backup step done');
    } finally {
      await cleanup();
    }
  }, 30000);

  // Password verification runs a 600k-iteration PBKDF2 trial decrypt,
  // which can take several seconds while the full suite runs in parallel
  // workers.
  it('shows the revealed words three across on desktop widths', async () => {
    // P3-A (style B): the revealed 24-word grid is three across at
    // desktop, not four. Four across squeezed 8-letter words to an
    // ellipsis in this half-width column ("indica…", CDP-verified at
    // 1280px) — a recovery word must never be visually cut. Below lg
    // it stays two across, then three at sm.
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup');
    try {
      await openPasswordStage(div);
      await verifyPassword(div, TEST_PASSWORD);
      await waitForText(div, 'Hide phrase');
      const words = [...div.querySelectorAll('ol')].find((el) =>
        el.textContent?.includes('abandon'),
      );
      expect(words?.className).not.toContain('lg:grid-cols-4');
      expect(words?.className).toContain('sm:grid-cols-3');
      expect(words?.className).toContain('grid-cols-2');
    } finally {
      await cleanup();
    }
  }, 30000);

  it('switches tabs, keeps the choice in the URL, and lands deep links on the right tab', async () => {
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup');
    try {
      const phraseTab = div.querySelector(
        '#backup-phrase-tab',
      ) as HTMLButtonElement;
      const sharesTab = div.querySelector(
        '#backup-shares-tab',
      ) as HTMLButtonElement;
      expect(phraseTab?.getAttribute('aria-selected')).toBe('true');
      expect(sharesTab?.getAttribute('aria-selected')).toBe('false');
      expect(div.textContent).toContain('Reveal phrase');
      expect(div.textContent).not.toContain('Create shares');
      await act(async () => {
        sharesTab.click();
      });
      expect(sharesTab.getAttribute('aria-selected')).toBe('true');
      expect(phraseTab.getAttribute('aria-selected')).toBe('false');
      expect(div.textContent).toContain('Create shares');
      expect(div.textContent).toContain('Check shares');
      expect(div.textContent).not.toContain('Reveal phrase');
      expect(window.location.search).toBe('?tab=shares');
      await act(async () => {
        phraseTab.click();
      });
      expect(div.textContent).toContain('Reveal phrase');
      expect(window.location.search).toBe('');
    } finally {
      await cleanup();
    }
  });

  it('opens the shares tab from ?tab=shares', async () => {
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup?tab=shares');
    try {
      const sharesTab = div.querySelector(
        '#backup-shares-tab',
      ) as HTMLButtonElement;
      expect(sharesTab?.getAttribute('aria-selected')).toBe('true');
      expect(div.textContent).toContain('Create shares');
      expect(div.textContent).toContain('Check shares');
    } finally {
      await cleanup();
    }
  });

  it('redirects the old /backup-shares route to the shares tab', async () => {
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/backup-shares');
    try {
      await waitForText(div, 'Create shares');
      expect(window.location.pathname).toBe('/mnemonic-backup');
      expect(window.location.search).toBe('?tab=shares');
      const sharesTab = div.querySelector(
        '#backup-shares-tab',
      ) as HTMLButtonElement;
      expect(sharesTab?.getAttribute('aria-selected')).toBe('true');
    } finally {
      await cleanup();
    }
  });

  it('shares tab: the password-change warning is its own callout, and check boxes have no placeholder', async () => {
    // F3 (polish, I-12/I-13): the check placeholder used to break the
    // example token across lines at mobile ("bawa-shar / e-v1:"), and
    // the sentence voiding every share sat as a footnote. The
    // placeholder is short now, and the password-change consequence is
    // a callout of its own.
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup?tab=shares');
    try {
      const firstBox = div.querySelector(
        '#check-share-0',
      ) as HTMLTextAreaElement | null;
      expect(firstBox?.getAttribute('placeholder')).toBeNull();
      const note = div.querySelector('[role="note"]');
      expect(note).not.toBeNull();
      expect(note?.textContent).toContain(
        'Password change cancels all sets',
      );
      expect(div.textContent).toContain("new sets don't cancel old");
    } finally {
      await cleanup();
    }
  });

  it('shares tab states the chosen scheme in the header, not always 2 of 3', async () => {
    // UX-major Lane 5: the intro used to stay on 'Any 2 of 3 shares'
    // even after the user picked 3 of 5. The header now follows the
    // selected scheme.
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup?tab=shares');
    try {
      expect(div.textContent).toContain('any 2 of 3 shares verify this backup; one alone cannot');
      const radio = div.querySelector(
        'input[value="3 of 5"]',
      ) as HTMLInputElement | null;
      expect(radio).not.toBeNull();
      await act(async () => {
        radio!.click();
      });
      expect(div.textContent).toContain('any 3 of 5 shares verify this backup; one alone cannot');
      expect(div.textContent).not.toContain('any 2 of 3 shares verify this backup');
    } finally {
      await cleanup();
    }
  });

  it('scheme radio rows are at least 44px tall', async () => {
    // Bug-hunt v2 (E F3 / H C2): the scheme radio rows were one text
    // line tall (~24px), under the 44px tap target. Each row label
    // now carries min-h-11. jsdom does no layout, so the test asserts
    // the class that sets the height — the same min-h-11 the Security
    // rows and Backup tabs use.
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup?tab=shares');
    try {
      const radios = div.querySelectorAll('input[name="backup-share-scheme"]');
      expect(radios.length).toBe(3);
      for (const radio of radios) {
        const row = radio.closest('label');
        expect(row).not.toBeNull();
        expect(row?.className).toContain('min-h-11');
      }
    } finally {
      await cleanup();
    }
  });

  it('gives the words-tab links and disclosures 44px touch targets (Lane 4B, mobile shell)', async () => {
    // jsdom does no layout, so the test asserts the classes that set
    // the height: summaries take min-h-11 + py-3.5, inline links take
    // py-3.5 with -my-3.5, the footer link takes min-h-11.
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup');
    try {
      const importLink = div.querySelector('a[href="/import-wallet"]');
      expect(importLink?.textContent).toContain('Import wallet');
      expect(importLink?.className).toContain('py-3.5');
      expect(importLink?.className).toContain('-my-3.5');
      const profiles = [...div.querySelectorAll('summary')].find((s) =>
        s.textContent?.includes('Show profiles'),
      );
      expect(profiles).not.toBeUndefined();
      expect(profiles?.className).toContain('min-h-11');
      expect(profiles?.className).toContain('py-3.5');
      const back = [...div.querySelectorAll('a[href="/"]')].find((a) =>
        a.textContent?.trim() === 'Back',
      );
      expect(back).not.toBeUndefined();
      expect(back?.className).toContain('min-h-11');
    } finally {
      await cleanup();
    }
  });

  it('shares tab: check-share paste boxes are 16px text so iOS does not zoom on focus (Lane G2)', async () => {
    // The editable check-share textareas were text-xs (12px) — below
    // 16px iOS Safari zooms on focus. The read-only backup-share-*
    // display boxes stay text-xs: they never summon the keyboard.
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    const { div, cleanup } = await mountApp('/mnemonic-backup?tab=shares');
    try {
      const checkBoxes = [...div.querySelectorAll('textarea')].filter(
        (area) => area.id.startsWith('check-share-'),
      );
      expect(checkBoxes.length).toBeGreaterThan(0);
      for (const box of checkBoxes) {
        expect(box.className).toContain('text-base');
        expect(box.className).not.toContain('text-xs');
      }
    } finally {
      await cleanup();
    }
  });

  it('shares tab: creates shares, shows each with a QR and a copy button, and defaults the check to the created scheme', async () => {
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    vi.mocked(createBackupShares).mockResolvedValue([...FAKE_SHARES]);
    const writeText = vi.fn(async () => {});
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true,
    });
    const { div, cleanup } = await mountApp('/mnemonic-backup?tab=shares');
    try {
      expect(div.textContent).toContain('2 of 3');
      // Create a 3-of-5 set, so the check form must default to 3.
      const radio = div.querySelector(
        'input[value="3 of 5"]',
      ) as HTMLInputElement | null;
      expect(radio).not.toBeNull();
      await act(async () => {
        radio!.click();
      });
      await enterSharePassword(div);
      await act(async () => {
        findButton(div, 'Create shares').click();
      });
      await waitForText(div, 'Share 1/3');
      expect(div.textContent).toContain('Share 3 of 3');
      // One QR svg per share (counted inside the shares list only —
      // the app header and bottom nav carry their own icons).
      const sharesList = [...div.querySelectorAll('ol')].find((el) =>
        el.textContent?.includes('Share 1/3'),
      );
      expect(sharesList?.querySelectorAll('svg').length).toBe(3);
      const shown = [...div.querySelectorAll('textarea')]
        .filter((area) => area.id.startsWith('backup-share-'))
        .map((area) => (area as HTMLTextAreaElement).value);
      expect(shown).toEqual(FAKE_SHARES);
      // Creating a set marks the wallet backed up.
      expect(div.textContent).toContain('Backup step done');
      // The check form follows the created scheme: 3 shares needed,
      // 3 paste boxes.
      const threshold = div.querySelector(
        '#check-threshold',
      ) as HTMLSelectElement;
      expect(threshold?.value).toBe('3');
      const checkBoxes = [...div.querySelectorAll('textarea')].filter(
        (area) => area.id.startsWith('check-share-'),
      );
      expect(checkBoxes).toHaveLength(3);

      await act(async () => {
        [...div.querySelectorAll('button')].find((b) => b.getAttribute('aria-label') === 'Copy share 1')!.click();
      });
      await waitForText(div, 'Share 1 copied');
      expect(writeText).toHaveBeenCalledWith(FAKE_SHARES[0]);
      // M-06: a share copies through the sensitive CopyButton, so the
      // button says the clipboard clears after 60 seconds.
      expect(div.textContent).toContain('Share 1 copied — clears in 60 s');

      // Batch 13: creating again would replace the shown shares, so
      // it asks first; cancelling keeps them.
      await act(async () => {
        findButton(div, 'Create shares').click();
      });
      expect(div.textContent).toContain('Replace the shares shown below?');
      await act(async () => {
        findButton(div, 'Cancel').click();
      });
      expect(div.textContent).toContain('Share 1/3');

      await act(async () => {
        findButton(div, 'Hide shares').click();
      });
      expect(div.textContent).not.toContain('Share 1/3');
    } finally {
      await cleanup();
    }
  });

  it('shares tab: a failed creation shows the error', async () => {
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    vi.mocked(createBackupShares).mockRejectedValue(
      new Error('Share creation failed.'),
    );
    const { div, cleanup } = await mountApp('/mnemonic-backup?tab=shares');
    try {
      await waitForText(div, 'Create shares');
      await enterSharePassword(div);
      await act(async () => {
        findButton(div, 'Create shares').click();
      });
      await waitForText(div, 'Share creation failed.');
    } finally {
      await cleanup();
    }
  });

  it('shares tab: check flow reports success and failure plainly', async () => {
    await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_VAULT_PROFILE_IDS);
    vi.mocked(checkBackupShares).mockResolvedValue({ ok: true });
    const { div, cleanup } = await mountApp('/mnemonic-backup?tab=shares');
    try {
      await waitForText(div, 'Check shares');
      const boxes = [...div.querySelectorAll('textarea')].filter(
        (area) => area.id.startsWith('check-share-'),
      ) as HTMLTextAreaElement[];
      expect(boxes).toHaveLength(2);
      await act(async () => {
        setTextareaValue(boxes[0] as HTMLTextAreaElement, FAKE_SHARES[0] as string);
        setTextareaValue(boxes[1] as HTMLTextAreaElement, FAKE_SHARES[1] as string);
      });
      await act(async () => {
        findButton(div, 'Check shares').click();
      });
      await waitForText(div, 'Shares match this vault.');
      expect(vi.mocked(checkBackupShares)).toHaveBeenCalledWith(
        [FAKE_SHARES[0], FAKE_SHARES[1]],
        2,
      );

      vi.mocked(checkBackupShares).mockResolvedValue({
        ok: false,
        reason: 'These shares did not match this vault.',
      });
      await act(async () => {
        findButton(div, 'Check shares').click();
      });
      await waitForText(
        div,
        'These shares did not match this vault.',
      );
    } finally {
      await cleanup();
    }
  });
});
