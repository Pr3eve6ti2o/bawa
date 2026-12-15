// UI/UX fixes, item 2 — the header pill toggles mainnet <-> devnet in
// place, and the wallet follows: addresses switch to the testnet
// derivations, token balances/prices go off in devnet, and toggling
// back restores mainnet with no mainnet leakage.
//
// Bitcoin is the discriminator: mainnet derives bc1q… (m/44'/0'),
// devnet testnet4 derives tb1q… (m/44'/1'). Ethereum cannot
// discriminate — its devnet address equals its mainnet address by
// design (same m/44'/60' path).
import { expect, test, type Page } from '@playwright/test';
import { createTestWallet, gotoInApp, setupMaskedScreenshots, showZeroBalances, unlockIfLocked } from './helpers';

setupMaskedScreenshots();

async function btcAddress(page: Page): Promise<string> {
  // Batch 3 Receive is one screen: network combobox on top, plain
  // QR card below, full address as sr-only text (the visible form
  // is middle-truncated). Full load locks the vault; unlock first.
  await page.goto('/receive');
  await unlockIfLocked(page);
  const combobox = page.getByRole('combobox', { name: 'Network' });
  await combobox.click();
  await combobox.fill('Bitcoin');
  await page.getByRole('option', { name: 'Bitcoin BTC' }).click();
  const address = page.locator('p.sr-only', { hasText: /^(bc1q|tb1q)/ }).first();
  await expect(address).toHaveText(/^(bc1q|tb1q)/, { timeout: 30_000 });
  return (await address.innerText()).trim();
}

test('E2E-12 header pill toggles mainnet to devnet and back', async ({ page }) => {
  test.setTimeout(180_000);
  await createTestWallet(page);

  const mainnetAddress = await btcAddress(page);
  expect(mainnetAddress.startsWith('bc1q')).toBe(true);

  // Launch-loop-again iter12: leaving mainnet takes two taps.
  await page.getByRole('button', { name: 'Switch to devnet' }).click();
  await page.getByRole('button', { name: 'Tap again to switch to devnet' }).click();
  await expect(
    page.getByRole('button', { name: 'Switch to mainnet' }),
  ).toBeVisible({ timeout: 15_000 });

  const devnetAddress = await btcAddress(page);
  expect(devnetAddress.startsWith('tb1q')).toBe(true);
  expect(devnetAddress).not.toBe(mainnetAddress);

  // Devnet mode says so on the dashboard, and token balances are off.
  // The pill renders in both the mobile and desktop headers, so the
  // text matches twice — .first() picks the visible one.
  await gotoInApp(page, 'Home');
  await expect(page.getByText(/Devnet — test tokens, no value\./)).toBeVisible();
  // 1C-F13: the header's claim, proven — in devnet every token
  // balance resolves unavailable with reason devnet-no-tokens
  // (token reads are mainnet reads, so test mode never shows real
  // mainnet token balances), and a vault token row renders that as
  // 'Balance unavailable'. WETH is a default token row; the native
  // rows still settle over the testnet RPCs, so this is the token
  // state, not a dead list.
  await gotoInApp(page, 'Assets');
  await showZeroBalances(page);
  await expect(
    page.getByRole('link', { name: /WETH/ }).first(),
  ).toContainText('Unavailable', { timeout: 60_000 });
  await page.screenshot({ path: 'test-results/lane-b/item2-devnet-1919.png' });
  await page.setViewportSize({ width: 390, height: 844 });
  await page.waitForTimeout(500);
  await page.screenshot({ path: 'test-results/lane-b/item2-devnet-390.png' });

  // Back to mainnet: the pill flips and the original address returns.
  await page.setViewportSize({ width: 1280, height: 720 });
  await page.getByRole('button', { name: 'Switch to mainnet' }).click();
  await expect(
    page.getByRole('button', { name: 'Switch to devnet' }),
  ).toBeVisible({ timeout: 15_000 });
  await expect(page.getByText(/Devnet — test tokens, no value\./)).toHaveCount(0);

  const restoredAddress = await btcAddress(page);
  expect(restoredAddress).toBe(mainnetAddress);
});
