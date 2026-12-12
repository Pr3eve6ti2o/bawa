// Survey Lane 2 (Kenning) — address-poisoning warning, live in the browser.
//
// Creates a disposable test wallet, derives its own Ethereum address
// from the test phrase (standard BIP-44 m/44'/60'/0'/0/0 — the same path
// the vault derives), then pastes a poisoned lookalike of it on the Send
// screen (same first 6 and last 4 characters, a different middle — the
// classic poisoning pair) and proves the warning appears, names the known
// address, shows the full-address diff, and blocks Review until the user
// deals with it. Screenshots at 390 px and 1280 px.
//
// No funds move: the wallet is fresh and empty, nothing is signed, built
// or broadcast. The recovery phrase is never printed, logged or asserted
// on (see helpers.ts setupMaskedScreenshots); it lives only in this
// test's memory long enough to derive the address.
import { expect, test } from '@playwright/test';
import { mnemonicToAccount } from 'viem/accounts';
import { createTestWallet, gotoInApp, setupMaskedScreenshots, unlockTestWallet } from './helpers';

setupMaskedScreenshots();

/** A lookalike of `own`: same first 6 and last 4 hex chars, every middle char different. */
function poisonedLookalike(own: string): string {
  const body = own.slice(2);
  let middle = '';
  for (let i = 6; i < 36; i++) {
    // Case-insensitive: the app counts matches case-insensitively, so a
    // checksummed 'A' in the own address must not become a matching 'a'
    // here (that made the match count 7 + 4 and the spec flaky).
    middle += body[i].toLowerCase() === 'a' ? 'b' : 'a';
  }
  return '0x' + body.slice(0, 6) + middle + body.slice(-4);
}

test('E2E-17 lookalike of your own address warns and blocks Review', async ({
  page,
}) => {
  // Wallet creation (WASM derivation) plus the unlock plus the two
  // screenshots is slow on this machine — the 300 s default is tight.
  test.setTimeout(600_000);
  const words = await createTestWallet(page);
  const own = mnemonicToAccount(words.join(' ')).address;
  const poisoned = poisonedLookalike(own);
  expect(poisoned).not.toBe(own);

  // Paste the poisoned address on the Send screen. Creating the wallet
  // reboots the app on the way there, which locks the vault on this
  // base (owner order 2026-11-28) — unlock first. The unlock returns
  // in-app to /send (the stored return-to), so no second navigation
  // is needed; if the vault was already unlocked, the first gotoInApp
  // already landed there.
  await gotoInApp(page, 'Send');
  await unlockTestWallet(page);
  await expect(page.getByRole('heading', { name: 'Send' })).toBeVisible();
  // Send opens on the last-used chain's details step (Ethereum for
  // a fresh wallet, which is where the poisoned lookalike belongs);
  // step back to the network picker only when it opens elsewhere.
  for (let i = 0; i < 3; i++) {
    if (
      (await page.getByText('Address & amount · Ethereum').count()) > 0 ||
      (await page.getByRole('heading', { name: 'Choose a network' }).count()) > 0
    )
      break;
    await page
      .getByRole('button', { name: /Change (token|network)/ })
      .first()
      .click();
  }
  if (
    (await page.getByRole('heading', { name: 'Choose a network' }).count()) > 0
  ) {
    await page.getByPlaceholder('Search chains…').fill('Ethereum');
    await page.getByRole('option', { name: /Ethereum/ }).first().click();
    await expect(page.getByRole('heading', { name: 'Token · Ethereum' })).toBeVisible();
    await page.getByRole('button', { name: /Ethereum · ETH · Native coin/ }).click();
  }
  await expect(page.getByText('Address & amount · Ethereum')).toBeVisible();
  const recipient = page.locator('#send-recipient');
  await expect(recipient).toBeVisible({ timeout: 30_000 });
  await recipient.fill(poisoned);

  // The warning names the known address and counts what matches.
  // (Scoped by its text: other alerts can share the page.)
  const warning = page.locator('div[role="alert"]', {
    hasText: 'This is not your My wallet',
  });
  await expect(warning).toContainText('This is not your My wallet', { timeout: 15_000 });
  await expect(warning).toContainText('Matches 6 + 4 characters');
  await expect(warning).toContainText('You entered:');
  await expect(warning).toContainText(poisoned);

  // Review is blocked while the warning is unacknowledged.
  await page.getByRole('button', { name: 'Review', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Review your send' })).toHaveCount(0);

  // 390 px: the warning, the diff and the actions all fit.
  await page.setViewportSize({ width: 390, height: 844 });
  await warning.scrollIntoViewIfNeeded();
  await page.waitForTimeout(500);
  await page.screenshot({ path: 'test-results/lookalike/warning-390.png' });

  // 1280 px: same warning, desktop width.
  await page.setViewportSize({ width: 1280, height: 800 });
  await warning.scrollIntoViewIfNeeded();
  await page.waitForTimeout(500);
  await page.screenshot({ path: 'test-results/lookalike/warning-1280.png' });

  // Acknowledging lets the flow continue past the gate (the amount is
  // left empty, so Review then reports the missing amount, not the
  // lookalike — the gate itself is what this step proves).
  await page.getByRole('button', { name: 'I checked — continue anyway' }).click();
  await expect(
    page.getByText('Confirmed for this send — shown again on Review.'),
  ).toBeVisible();
});
