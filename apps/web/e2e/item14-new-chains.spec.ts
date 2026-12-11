// UI/UX fixes, item 14 — the nine new Trust Wallet Core chains render
// and settle on the dashboard like the original thirteen.
//
// The dashboard now has 44 asset rows (22 native chains + 22 default
// tokens, UI/UX fixes item 18 + the 22nd default token, §76 Lane V). Each new chain's row must settle honestly — a real zero
// balance when its RPC answers, a failure state when it does not —
// never a fabricated value, never a missing row.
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


test('E2E-09 nine new chains settle on the dashboard', async ({ page }) => {
  test.setTimeout(300_000);
  await createTestWallet(page);
  await gotoInApp(page, 'Home');
  await unlockIfLocked(page);
  await showZeroBalances(page);

  // Lane D #49: a settled zero row shows the amount figure ('0 BTC')
  // + '$0.00', never the words 'Zero balance'.
  // §5.8 grouping: 44 underlying balances in 22 grouped rows.
  await expect
    .poll(
      async () => {
        const stats = await assetRowStats(page);
        return stats.underlying === 44 && stats.zero + stats.failed === 44;
      },
      { timeout: 120_000 },
    )
    .toBe(true);

  const retries = page.getByRole('button', { name: 'Retry' });
  const retryCount = await retries.count();
  for (let i = 0; i < retryCount; i++) {
    await retries.nth(0).click();
  }
  const stats = await assetRowStats(page);
  expect(stats.rows).toBe(22);
  expect(stats.underlying).toBe(44);
  expect(stats.zero + stats.failed).toBe(44);
  expect(stats.zero).toBeGreaterThanOrEqual(41);

  // The nine new chains settle: five are single rows, Linea /
  // Scroll / Aurora fold into the ETH group and opBNB into the
  // BNB group — the group members were counted above, and each
  // chain is named in its group detail.
  for (const chain of ['gnosis', 'celo', 'mantle', 'metis', 'fantom']) {
    const row = page.locator(`a[href="/assets/${chain}"]`).first();
    await expect(row).toContainText(
      /\b0 \S+|Could not load balance|Balance unavailable/,
    );
  }
  const memberChains = await groupedMemberChains(page);
  for (const name of ['Linea', 'Scroll', 'Aurora']) {
    expect(memberChains).toContain(name);
  }
  expect(
    memberChains.some((name) => /opbnb/i.test(name)),
  ).toBe(true);

  await gotoInApp(page, 'Home');
  await unlockIfLocked(page);
  await showZeroBalances(page);
  await page.screenshot({ path: 'test-results/lane-b/item14-dashboard-1919.png' });
  await page.setViewportSize({ width: 390, height: 844 });
  await page.waitForTimeout(500);
  await page.screenshot({ path: 'test-results/lane-b/item14-dashboard-390.png' });
});
