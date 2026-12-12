import { expect, test } from '@playwright/test';
import { createTestWallet, setupMaskedScreenshots } from './helpers';

setupMaskedScreenshots();

test('E2E-01 create a wallet end to end', async ({ page }) => {
  // Wallet creation (vault KDF + derivation) can pass the 30 s
  // default on a slow runner; same budget class as the other specs.
  test.setTimeout(180_000);
  await createTestWallet(page);

  await expect(page.getByText('Your wallet is ready')).toBeVisible();
  // Text diet ready step: no chains-ready line; Go to wallet /
  // Receive, not the old four-address list.
  await expect(page.getByText(/chains ready/)).toHaveCount(0);
  await expect(page.getByRole('link', { name: 'Go to wallet' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Receive' })).toBeVisible();
  // The phrase is gone from the screen afterwards.
  await expect(page.locator('ol[aria-label="Recovery phrase"]')).toHaveCount(0);
});
