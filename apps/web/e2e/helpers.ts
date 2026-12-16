import { expect, test, type Page, type TestInfo } from '@playwright/test';
import { installDeterministicNetwork } from './network-fixtures';

/** Disposable vault password used by every E2E test. Never a real password. */
export const TEST_PASSWORD = 'correct horse battery staple';

/**
 * Registers an afterEach hook that captures a failure screenshot with every
 * secret-bearing region masked. Playwright cannot mask regions in its
 * automatic failure screenshots, so the config sets screenshot 'off' and
 * this helper is the only failure evidence. Masked: the recovery-phrase
 * section (headed "Write down your recovery phrase"), the confirm-words
 * inputs (text inputs holding phrase words — DA-143: these were
 * unmasked), and every password input. A locator that matches nothing
 * is left out rather than failing the shot. If no secret-bearing region
 * can be located precisely on a create/backup screen, the whole main
 * element is masked instead — a useless screenshot beats a leaked
 * phrase (the manifest's rule).
 */
export function setupMaskedScreenshots(): void {
  // Deterministic network fixture (Batch 8 split): mocked mode is the
  // default and what CI runs; E2E_LIVE=1 opts into real networks and
  // installs nothing. Registered before the spec body, so a spec's
  // own routes (failover aborts, the G-02 mock) take precedence.
  test.beforeEach(async ({ page }) => {
    await installDeterministicNetwork(page);
  });
  test.afterEach(async ({ page }, testInfo: TestInfo) => {
    if (testInfo.status === 'passed') return;
    const candidates = [
      page.locator('section', { hasText: 'Write down your recovery phrase' }),
      page.locator('input[id^="confirm-word-"]'),
      page.locator('input[type=password]'),
    ];
    const mask = [];
    for (const locator of candidates) {
      if ((await locator.count()) > 0) mask.push(locator);
    }
    // DA-143: whole-<main> fallback — only on screens that can hold a
    // phrase (create/backup), and only when no secret region was
    // located precisely. Anywhere else a masked main would destroy
    // the failure evidence for no benefit.
    if (
      mask.length === 0 &&
      /create-wallet|mnemonic-backup/.test(page.url())
    ) {
      const main = page.locator('main');
      if ((await main.count()) > 0) mask.push(main);
    }
    await page.screenshot({ path: testInfo.outputPath('failure.png'), mask });
  });
}

/**
 * Navigates inside the SPA without a full page load. A full load
 * (page.goto) re-boots the app: a password vault boots LOCKED (owner
 * order 2026-11-28 — auto-lock OFF only means the vault does not lock
 * itself while open; a reload still locks it), so every navigation
 * after creation goes through the app's own nav: the five bottom tabs
 * (Home, Assets, Receive, Send, Activity) on small screens, or the
 * sidebar (Home, Assets, Receive, Send, Swap, Activity, Track, Price
 * alerts, Wallets, Address book, Security, Networks, Mnemonic backup)
 * on desktop widths. The More menu is gone (P1 Lane S1 removed it):
 * there is no 'More' button to open and no menuitem role anywhere.
 * A label with no visible nav link falls back to a full load via
 * NAV_ROUTES — the caller unlocks afterwards with unlockIfLocked.
 */
const NAV_ROUTES: Record<string, string> = {
  Home: '/',
  Assets: '/assets',
  Receive: '/receive',
  Send: '/send',
  Swap: '/swap',
  Activity: '/transactions',
  Track: '/track',
  'Price alerts': '/alerts',
  Wallets: '/wallets',
  'Address book': '/address-book',
  Security: '/security',
  Networks: '/networks',
  'Mnemonic backup': '/mnemonic-backup',
};

export async function gotoInApp(page: Page, label: string): Promise<void> {
  // Focused flows (/create-wallet, /send) hide the shell nav entirely,
  // so there is no navigation to click from the ready step. A full load
  // to Home lands on a shelled route where the nav renders; the vault
  // boots locked after a reload, so the caller unlocks with
  // unlockIfLocked before asserting on vault content.
  const nav = page.getByRole('navigation', { name: 'Main navigation' });
  if ((await nav.count()) === 0) {
    await page.goto('/');
  }
  // Both navs exist in the DOM at every width; exactly one is visible
  // (bottom nav below the desktop breakpoint, sidebar at and above it).
  // A hidden link still matches getByRole, and clicking it times out —
  // so only a VISIBLE link is a usable one.
  const links = page.getByRole('link', { name: label, exact: true });
  const count = await links.count();
  for (let i = 0; i < count; i++) {
    const link = links.nth(i);
    if (await link.isVisible()) {
      await link.click();
      return;
    }
  }
  const route = NAV_ROUTES[label];
  if (route !== undefined) {
    await page.goto(route);
    return;
  }
  throw new Error(`gotoInApp: no navigation link or route for "${label}"`);
}

/**
 * Picks a chain in a ChainSearchSelect combobox. The picker is NOT a
 * <select>: it is a text input (role="combobox", id `${pickerId}`) whose
 * options are <li role="option"> rows (id `${pickerId}-option-${chain}`).
 * Type the display name to filter, then click the option row.
 * Pass { assertValue: false } when picking advances the flow and the
 * picker unmounts (Receive's stepped flow: the chain step leaves the
 * DOM once a chain is chosen, so there is no input left to assert on).
 */
export async function pickChain(
  page: Page,
  pickerId: string,
  chain: string,
  displayName: string,
  opts: { assertValue?: boolean } = {},
): Promise<void> {
  const input = page.locator(`#${pickerId}`);
  await input.click();
  await input.fill(displayName);
  const option = page.locator(`#${pickerId}-option-${chain}`);
  await expect(option).toBeVisible({ timeout: 5_000 });
  await option.click();
  if (opts.assertValue !== false) {
    await expect(input).toHaveValue(displayName);
  }
}

/**
 * Opens the Networks screen's "RPC endpoints" disclosure. The RPC
 * manager (chain picker, custom-RPC form, endpoint rows) lives inside
 * a native <details> that starts closed; its content stays in the DOM
 * while closed, so locators resolve but clicks wait for visibility
 * until the test timeout. Clicking the <summary> opens it; the guard
 * keeps an already-open disclosure open.
 */
export async function openRpcEndpoints(page: Page): Promise<void> {
  const picker = page.locator('#rpc-chain');
  if (await picker.isVisible()) return;
  await page.locator('summary', { hasText: 'RPC endpoints' }).click();
  await expect(picker).toBeVisible({ timeout: 5_000 });
}

/**
 * Drives the create flow end to end and returns on the "Your wallet is
 * ready" step. The recovery phrase is read from the page only to answer
 * the confirm step: the words are never printed, logged, or asserted on.
 * The vault password is the disposable TEST_PASSWORD.
 *
 * Returns the 24 words, so a spec that needs the wallet's own addresses
 * (e.g. to build a lookalike of one) can derive them with viem's
 * mnemonicToAccount instead of driving the Receive screen. Callers that
 * do not need them ignore the return value.
 */
export async function createTestWallet(page: Page, password: string = TEST_PASSWORD): Promise<string[]> {
  await page.goto('/create-wallet');
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByLabel('Repeat password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Generate recovery phrase' }).click();
  // Batch 4 flow: risk check first, then the phrase step with the
  // phrase hidden until Reveal. (Batch 10: the old Step-N copy and
  // button names no longer exist; every spec timed out here.)
  await page
    .getByRole('heading', { name: 'Before you see your phrase' })
    .waitFor({ timeout: 60_000 });
  for (const id of ['#risk-check-0', '#risk-check-1', '#risk-check-2']) {
    await page.locator(id).click();
  }
  await page.getByRole('button', { name: 'Show phrase' }).click();
  await page.getByRole('button', { name: 'Reveal phrase' }).click();
  await page.locator('ol[aria-label="Recovery phrase"]').waitFor();

  const words: string[] = [];
  const items = page.locator('ol[aria-label="Recovery phrase"] li');
  const count = await items.count();
  expect(count).toBe(24);
  for (let i = 0; i < count; i++) {
    words.push((await items.nth(i).locator('span').last().innerText()).trim());
  }

  await page.getByRole('button', { name: 'Written down' }).click();
  await page.getByRole('heading', { name: 'Confirm phrase' }).waitFor();

  const inputs = page.locator('input[id^="confirm-word-"]');
  const inputCount = await inputs.count();
  expect(inputCount).toBe(3);
  for (let i = 0; i < inputCount; i++) {
    const id = (await inputs.nth(i).getAttribute('id')) ?? '';
    const position = Number(id.replace('confirm-word-', ''));
    await inputs.nth(i).fill(words[position] ?? '');
  }
  await page.getByRole('button', { name: 'Create wallet' }).click();
  // Merge fix: exact match — Lane 5's create-flow disclosure says
  // "…and your wallet is ready" inside its summary paragraph, which
  // a substring getByText also matches (strict-mode violation).
  await page.getByText('Your wallet is ready', { exact: true }).waitFor();
  return words;
}

/**
 * Unlocks the vault with the disposable test password, when the Send
 * screen says it is locked. Base 6d60fb53 (owner order 2026-11-28):
 * with auto-lock OFF the vault still locks on reload, and gotoInApp
 * reboots the app with a full page load — so a spec that navigates
 * after creating a wallet lands on the locked Send screen. The unlock
 * navigates in-app to "/" (no reload), so the vault stays unlocked
 * for in-app navigation afterwards. No-op when already unlocked.
 */
export async function unlockTestWallet(page: Page, password: string = TEST_PASSWORD): Promise<void> {
  // The locked state renders a beat after navigation (the vault state
  // loads async) — wait for the screen to settle into locked or
  // unlocked before deciding, or the count below reads 0 too early
  // and the helper no-ops on a locked vault.
  await page.waitForFunction(
    () =>
      document.querySelector('#send-recipient') !== null ||
      document.body.innerText.includes('Locked.'),
    undefined,
    { timeout: 30_000 },
  );
  const locked = page.getByText('Locked.', { exact: true });
  if ((await locked.count()) === 0) return;
  await page.getByRole('link', { name: 'Unlock your wallet' }).click();
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Unlock', exact: true }).click();
  // 30 s, not the 5 s default: the unlock runs the vault KDF plus
  // address re-derivation, which takes past 5 s under a loaded sandbox
  // (2026-11-30: the 5 s wait expired while the unlock was still in
  // flight — the app unlocked a moment later).
  await expect(page.getByText('Locked.', { exact: true })).toHaveCount(0, {
    timeout: 30_000,
  });
}

/**
 * Unlocks the vault with the disposable test password. Base 6d60fb53
 * (owner order 2026-11-28): with auto-lock OFF the vault still locks
 * on reload — a password vault boots locked — so any spec that does a
 * full page load (page.goto / page.reload) must call this before
 * touching vault content. It ALWAYS round-trips through /lock: there
 * is no screen-independent locked check, and some screens have no
 * locked marker at all — Receive step 1 (the chain picker) renders
 * with no Unlock link while locked, so a probe for one expires and
 * no-ops on a locked vault, stranding the caller (item2's btcAddress
 * burned its whole 180 s budget that way, 2026-11-30). The /lock form
 * renders unconditionally for a password vault, and unlocking an
 * already-unlocked vault is a harmless re-unlock (vault.unlock just
 * re-decrypts), so the round-trip is correct in both states; the app
 * returns to the route it left via sessionStorage
 * 'bawa-lock-return-to' — but only if that route's boot had time to
 * record it, so the helper waits for the stored value to match the
 * current route before leaving for /lock (see the wait below).
 * Costs one KDF per call even when unlocked —
 * every current caller follows a full load, so the vault is locked
 * anyway. Password vaults only (all E2E vaults use TEST_PASSWORD);
 * Send has its own locked state — use unlockTestWallet there.
 */
export async function unlockIfLocked(page: Page, password: string = TEST_PASSWORD): Promise<void> {
  // Wait for the app to finish booting on the current route and record
  // it as the lock return-to FIRST. AppLayout writes
  // sessionStorage['bawa-lock-return-to'] on every location change
  // except /lock — but page.goto resolves on load, before React
  // mounts, so navigating to /lock immediately aborts the boot and
  // leaves a STALE return-to behind: item2 run 4 (2026-11-30)
  // unlocked back to /create-wallet (the create flow's route) instead
  // of /receive, and the spec then waited its whole 180 s budget for
  // a Receive combobox on the create screen. Skip the wait on /lock
  // itself (the effect never records there) and tolerate a timeout —
  // the lock screen falls back to '/'.
  if (!page.url().endsWith('/lock')) {
    await page
      .waitForFunction(
        () =>
          window.sessionStorage.getItem('bawa-lock-return-to') ===
          `${window.location.pathname}${window.location.search}`,
        undefined,
        { timeout: 30_000 },
      )
      .catch(() => undefined);
  }
  await page.goto('/lock');
  await page.locator('#lock-password').waitFor({ timeout: 30_000 });
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Unlock', exact: true }).click();
  // 30 s, not the 5 s default: the unlock runs the vault KDF plus
  // address re-derivation, which takes past 5 s under a loaded
  // sandbox (see unlockTestWallet above).
  await expect(page.locator('#lock-password')).toHaveCount(0, {
    timeout: 30_000,
  });
  // The app returns to the route it locked from; wait for the
  // navigation so the caller does not race it.
  await page.waitForURL((url) => !url.pathname.endsWith('/lock'), {
    timeout: 30_000,
  });
}

/**
 * Shows zero-balance rows. Hide-zero defaults ON (Deep Audit 2), so
 * a fresh wallet's 44 zero rows are not in the DOM until the toggle
 * is pressed — specs that count or read zero rows must press it
 * first, exactly as a user would. No-op when zeros already show or
 * the toggle is not on this screen.
 */
export async function showZeroBalances(page: Page): Promise<void> {
  const toggle = page.getByRole('button', { name: 'Hide zero balances' }).first();
  if ((await toggle.count()) > 0) {
    if ((await toggle.getAttribute('aria-pressed')) === 'true') {
      await toggle.click();
    }
    return;
  }
  // Batch 1 button sweep: Home no longer carries the Hide zero
  // toggle (it lives on Assets). Home's empty state offers
  // Show all, which resets hide-zero/hide-small the same way.
  // The empty state renders only once balances settle, so wait
  // for the button instead of checking once on arrival.
  const showAll = page.getByRole('button', { name: 'Show all' }).first();
  try {
    // Iteration 29: race the empty-state button against asset
    // rows already being visible. When zeros already show, Show
    // all never appears and the old unconditional 60 s wait was
    // pure dead time in every spec that called this twice.
    await page.waitForFunction(
      () => {
        const buttons = [...document.querySelectorAll('button')];
        const hasShowAll = buttons.some(
          (button) => button.textContent?.trim() === 'Show all',
        );
        // Rows alone are not enough: they render while balances
        // still load and while zeros are hidden. A settled zero
        // row proves zeros are already showing.
        const hasZeroRow = [
          ...document.querySelectorAll('main li a[href^="/assets/"]'),
        ].some((row) => /\b0 \S+/.test(row.textContent ?? ''));
        return hasShowAll || hasZeroRow;
      },
      undefined,
      { timeout: 60_000 },
    );
    if ((await showAll.count()) > 0 && (await showAll.isVisible())) {
      await showAll.click();
    }
  } catch {
    // Neither appeared: the caller's own assertions decide.
  }
}

export interface AssetRowStats {
  /** Grouped rows displayed (22 for the default wallet). */
  rows: number;
  /** Underlying per-chain balances the rows fold (44 by default). */
  underlying: number;
  /** Underlying balances settled at an honest zero. */
  zero: number;
  /** Underlying balances settled unavailable/failed. */
  failed: number;
}

/**
 * Counts settled balances through the grouped asset list (§5.8:
 * 44 underlying balances fold into 22 grouped rows — ETH across
 * 7 chains, USDT across 10, and so on). A grouped row names its
 * failed members ("N balances unavailable"); the rest of its
 * members are the zero amount it shows. Zero rows must already be
 * shown (showZeroBalances) or they are not in the DOM. List-only:
 * navigating into groups and back can re-lock/reload the vault
 * and turn settled rows unavailable, so counting never navigates.
 */
export async function assetRowStats(page: Page): Promise<AssetRowStats> {
  const rowLinks = page.locator('main li a[href^="/assets/"]');
  const count = await rowLinks.count();
  let underlying = 0;
  let zero = 0;
  let failed = 0;
  for (let i = 0; i < count; i += 1) {
    const text = (await rowLinks.nth(i).innerText()).replace(/\s+/g, ' ');
    const chip = /(\d+) chains/.exec(text);
    const chains = chip ? Number(chip[1]) : 1;
    underlying += chains;
    const failedNote = /(\d+) balances? unavailable/.exec(text);
    if (chains > 1) {
      const groupFailed = failedNote ? Number(failedNote[1]) : 0;
      failed += groupFailed;
      if (/\b0 \S+/.test(text)) zero += chains - groupFailed;
    } else if (/Could not load balance|Balance unavailable/.test(text)) {
      failed += 1;
    } else if (/\b0 \S+/.test(text)) {
      zero += 1;
    }
  }
  return { rows: count, underlying, zero, failed };
}

/**
 * Member chain display names inside the grouped rows, read from
 * each group detail page. Navigates away from the list (a full
 * load per group; the detail names its chains even while locked),
 * so call it after list assertions are done.
 */
export async function groupedMemberChains(page: Page): Promise<string[]> {
  const rowLinks = page.locator('main li a[href^="/assets/token/"]');
  const count = await rowLinks.count();
  const hrefs: string[] = [];
  for (let i = 0; i < count; i += 1) {
    const href = await rowLinks.nth(i).getAttribute('href');
    if (href !== null) hrefs.push(href);
  }
  const names: string[] = [];
  for (const href of hrefs) {
    await page.goto(href);
    // Iteration 29: the grouped detail no longer renders the
    // words "holdings across", so waiting for them burned the
    // full 30 s timeout per group (the item14/item18 slowness:
    // 3.1 + 2.1 minutes for two specs). Member names come from
    // the chain registry and render with the list; wait for a
    // member row instead.
    await page
      .locator('main li')
      .first()
      .waitFor({ timeout: 30_000 })
      .catch(() => undefined);
    const mainText = await page.locator('main').innerText();
    for (const name of [
      'Ethereum', 'Arbitrum One', 'OP Mainnet', 'Base', 'Linea',
      'Scroll', 'Aurora', 'BNB Smart Chain', 'opBNB', 'Polygon',
      'Avalanche C-Chain', 'TRON', 'Solana', 'TON',
    ]) {
      if (mainText.includes(name) && !names.includes(name)) names.push(name);
    }
  }
  return names;
}
