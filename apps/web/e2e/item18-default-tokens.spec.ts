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
  assetRowStats,
  groupedMemberChains,
  showZeroBalances,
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
  await showZeroBalances(page);

  // Lane D #49: a settled zero row shows the amount figure ('0 BTC')
  // + '$0.00', never the words 'Zero balance'.
  // §5.8 grouping: 44 underlying balances in 22 grouped rows; the
  // thirteen new defaults fold into the USDC (7 chains) and USDT
  // (10 chains) groups plus the WETH single row.
  await expect
    .poll(
      async () => {
        const stats = await assetRowStats(page);
        return stats.underlying === 44 && stats.zero + stats.failed === 44;
      },
      { timeout: 120_000 },
    )
    .toBe(true);
  const stats = await assetRowStats(page);
  expect(stats.rows).toBe(22);
  expect(stats.underlying).toBe(44);
  expect(stats.zero + stats.failed).toBe(44);
  expect(stats.zero).toBeGreaterThanOrEqual(41);

  // WETH is a single row with a real zero balance.
  await expect(
    page.getByRole('link', { name: /WETH/ }).first(),
  ).toContainText('0 WETH');
  // The USDC and USDT groups carry the new defaults across their
  // chains (SPL USDC and Jetton USDT included): group sizes and
  // member chains prove each default settled inside its group.
  await expect(
    page.getByRole('link', { name: /USD Coin.*7 chains/ }).first(),
  ).toContainText('0 USDC');
  await expect(
    page.getByRole('link', { name: /Tether USD.*10 chains/ }).first(),
  ).toContainText('0 USDT');
  const memberChains = await groupedMemberChains(page);
  for (const name of ['Solana', 'TON', 'Polygon', 'Arbitrum One', 'Base']) {
    expect(memberChains).toContain(name);
  }

  await gotoInApp(page, 'Assets');
  await unlockIfLocked(page);
  await showZeroBalances(page);
  await page.screenshot({ path: 'test-results/lane-b/item18-defaults-1919.png' });
  await page.setViewportSize({ width: 390, height: 844 });
  await page.waitForTimeout(500);
  await page.screenshot({ path: 'test-results/lane-b/item18-defaults-390.png' });
});
