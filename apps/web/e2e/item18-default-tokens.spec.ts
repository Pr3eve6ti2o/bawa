// UI/UX fixes, item 18 — the 13 new primary defaults render on the
// Assets list and settle honestly: SPL USDC + Jetton USDT (item 13),
// WETH on Ethereum, USDC/USDT(0) on Polygon/Arbitrum/Optimism/Base/
// Avalanche and USDT on BNB Smart Chain. The fresh test wallet holds
// 0 of each; every row below is a real zero from a live balance read,
// never a fabricated value. The dashboard now has 44 rows (22 native
// chains + 22 default tokens).
import { expect, test } from '@playwright/test';
import {
  createTestWallet,
  gotoInApp,
  setupMaskedScreenshots,
  unlockIfLocked,
} from './helpers';

setupMaskedScreenshots();

test('E2E-10 thirteen new primary defaults settle on the Assets list', async ({
  page,
}) => {
  test.setTimeout(300_000);
  await createTestWallet(page);
  await gotoInApp(page, 'Assets');
  await unlockIfLocked(page);

  // Lane D #49: a settled zero row shows the amount figure ('0 BTC')
  // + '$0.00', never the words 'Zero balance'.
  const zeroText = page.getByText(/^0( \S+)?$/);
  const failedText = page.locator(
    'text=/^(Balance unavailable|Could not load balance)$/',
  );
  const settled = async () =>
    (await zeroText.count()) + (await failedText.count());

  await expect.poll(settled, { timeout: 60_000 }).toBeGreaterThanOrEqual(1);
  await expect.poll(settled, { timeout: 60_000 }).toBe(44);

  const zero = await zeroText.count();
  const failed = await failedText.count();
  expect(zero + failed).toBe(44);
  expect(zero).toBeGreaterThanOrEqual(41);

  // Each new primary is a real row with a real zero balance. Rows are
  // located by their asset link (the WETH E2E-06 pattern): the title
  // text sits beside the VERIFIED tick in one element, so an exact
  // getByText match does not resolve, but the link's accessible name
  // carries the symbol.
  await expect(
    page.getByRole('link', { name: /WETH/ }).first(),
  ).toContainText('0 WETH');
  // USDT0 on Polygon reports the on-chain symbol USDT0; on Arbitrum
  // the same token's on-chain symbol is USD₮0 (verified live
  // 2026-11-23) — one row each, not two of the same symbol.
  await expect(page.getByRole('link', { name: /USDT0/ })).toHaveCount(1);
  // Avalanche USDT reports its on-chain symbol USDt; Arbitrum USDT0
  // reports USD₮0; TON USDT reports USD₮.
  await expect(
    page.getByRole('link', { name: /USDt/ }).first(),
  ).toContainText('0 USDt');
  await expect(
    page.getByRole('link', { name: /USD₮0/ }).first(),
  ).toContainText('0 USD₮0');
  // TON USDT reports USD₮ — and only TON does. The negative
  // lookahead excludes the Arbitrum USD₮0 row, whose name and amount
  // text both contain 'USD₮0' (1C-F11: the old /USD₮/ regex matched
  // that row too, and '0 USD₮0' contains '0 USD₮', so the check
  // passed without ever touching the TON row). The count pins that
  // exactly one bare-USD₮ row exists.
  await expect(
    page.getByRole('link', { name: /USD₮(?!0)/ }),
  ).toHaveCount(1);
  await expect(
    page.getByRole('link', { name: /USD₮(?!0)/ }).first(),
  ).toContainText('0 USD₮');
  // SPL USDC on Solana (one of seven USDC rows).
  await expect(
    page.getByRole('link', { name: /USDC/ }).first(),
  ).toContainText('0 USDC');

  await page.screenshot({ path: 'test-results/lane-b/item18-defaults-1919.png' });
  await page.setViewportSize({ width: 390, height: 844 });
  await page.waitForTimeout(500);
  await page.screenshot({ path: 'test-results/lane-b/item18-defaults-390.png' });
});
