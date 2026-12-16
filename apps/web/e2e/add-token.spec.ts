import { expect, test, type Page } from '@playwright/test';
import {
  createTestWallet,
  gotoInApp,
  setupMaskedScreenshots,
  showZeroBalances,
  unlockIfLocked,
} from './helpers';

setupMaskedScreenshots();

async function openAddToken(page: Page): Promise<void> {
  // The Assets page re-renders while its 44 rows settle, which can
  // detach the button between resolve and click; retry the open with
  // a freshly resolved locator until the dialog is visible (same
  // helper as the item13 / item-d specs — the single click this file
  // used before flaked on the re-render).
  for (let attempt = 0; attempt < 5; attempt += 1) {
    try {
      await page
        .getByRole('button', { name: 'Add token' })
        .first()
        .click({ timeout: 10_000 });
      await expect(page.getByRole('dialog')).toBeVisible({ timeout: 5_000 });
      return;
    } catch {
      // The button detached or the dialog did not appear yet; retry.
    }
  }
  throw new Error('Add Token dialog did not open after 5 attempts');
}

// Shiba Inu — a real ERC-20 on Ethereum mainnet, NOT one of the
// wallet's default tokens (WETH was the original token here, but item 18
// made it a default, so adding it reports "Already added"; SHIB is the
// listed non-default replacement, CoinGecko id 'shiba-inu'). The fresh
// wallet holds 0 SHIB; the balance the app shows comes from a live
// eth_call, never a fixture.
const SHIB = '0x95aD61b0a150d79219dCF64E1E6Cc01f0B64C4cE';

test('E2E-06 add token by contract adds SHIB with a real balance', async ({ page }) => {
  test.setTimeout(300_000);
  await createTestWallet(page);
  await gotoInApp(page, 'Assets');
  await unlockIfLocked(page);

  await openAddToken(page);
  // U1 smart detection: one field, the wallet finds the chain.
  await page.getByLabel('Token name, ticker, or contract address').fill(SHIB);
  await page.getByRole('button', { name: 'Add', exact: true }).click();

  // Live verification: eth_getCode + name/symbol/decimals + balanceOf
  // on the pinned Ethereum RPC, plus the CoinGecko contract lookup.
  // The Add Token dialog is a two-submit flow (Lane 4): the first
  // submit builds the pre-add preview; only the second submit — on
  // the button that then reads "Add {symbol}" — confirms the add.
  // A single click only ever builds the preview, so 'Token added'
  // never appears.
  await expect(
    page.getByRole('region', { name: 'Token preview' }),
  ).toBeVisible({ timeout: 120_000 });
  await page.getByRole('dialog').locator('button[type="submit"]').click();
  await expect(page.getByText('Token added')).toBeVisible({ timeout: 20_000 });

  // Close the dialog and see the new row with its real zero balance.
  await page.keyboard.press('Escape');
  await showZeroBalances(page);
  await expect(page.getByRole('link', { name: /SHIB/ }).first()).toBeVisible();
  await expect(
    page.getByRole('link', { name: /SHIB/ }).first(),
  ).toContainText('0 SHIB', { timeout: 60_000 });
});

test('E2E-06 a bad contract is rejected with an inline error', async ({ page }) => {
  // Same budget as its siblings: wallet creation plus the Assets
  // settle can pass the 30 s default on a slow runner (CI run
  // 48859146820 timed this test out at 30.1 s twice, before the
  // assertion was reached). The assertion is unchanged.
  test.setTimeout(180_000);
  await createTestWallet(page);
  await gotoInApp(page, 'Assets');
  await unlockIfLocked(page);

  await openAddToken(page);
  await page.getByLabel('Token name, ticker, or contract address').fill('0x1234');
  await page.getByRole('button', { name: 'Add', exact: true }).click();

  await expect(page.getByRole('alert')).toContainText(
    'Enter a 40-character contract address starting with 0x',
  );
  // Nothing added, nothing persisted: the dialog is still open.
  await expect(page.getByRole('dialog')).toBeVisible();
});

test('E2E-06 add chain re-enables a disabled chain', async ({ page }) => {
  test.setTimeout(180_000);
  await createTestWallet(page);
  await page.goto('/networks');
  await expect(page.getByRole('heading', { name: 'Networks' })).toBeVisible();
  // A full navigation re-locks the vault (memory-only key), and the
  // locked Networks page renders no chain list — unlock first.
  // Iteration 28: without this the Solana switch locator waited out
  // the full 180 s test timeout, twice in CI with the retry.
  await unlockIfLocked(page);
  // The combined alphabetical list holds 95 chains; search first so
  // the Solana row is rendered and actionable.
  await page.getByLabel('Search chains', { exact: true }).fill('Solana');

  // F36: the Mainnet row is logo + name + Switch only — the
  // Enable/Disable buttons and the ACTIVE/DISABLED pill are gone.
  // The Switch (aria-label = display name) is the control; off is
  // the unchecked state.
  const solanaRow = page.locator('li', { hasText: 'Solana' });
  await solanaRow.getByRole('switch', { name: 'Solana' }).click();
  await expect(
    solanaRow.getByRole('switch', { name: 'Solana' }),
  ).not.toBeChecked();

  await gotoInApp(page, 'Assets');

  await unlockIfLocked(page);
  await openAddToken(page);
  await page.getByRole('button', { name: 'Add chain' }).click();
  const dialogSolanaRow = page
    .getByRole('dialog')
    .locator('li', { hasText: 'Solana' });
  await dialogSolanaRow.getByRole('button', { name: 'Add' }).click();
  await expect(page.getByText('Solana added')).toBeVisible();

  await page.keyboard.press('Escape');
  await showZeroBalances(page);
  // The Solana row is back in the list. It is a link only once its
  // balance resolves — and Solana's publicnode RPCs can fail browser requests
  // (see balances.spec.ts), so the row may honestly be a failed row
  // with a Retry instead of a link. Assert the row, not the link.
  const solanaRowInAssets = page.locator('main li', { hasText: 'Solana' });
  await expect(solanaRowInAssets).toBeVisible();
});
