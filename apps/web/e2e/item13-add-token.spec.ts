// UI/UX fixes, item 13 — Add Token now offers every supported chain:
// SPL tokens on Solana (mint + Metaplex metadata + token accounts via
// the SOL RPC) and Jettons on TON (metadata + balance via TonAPI).
// Both add flows are proven live against the real networks with real
// canonical tokens — SPL RAY (Raydium) and Jetton NOT (Notcoin) — and the
// persisted record is read back from localStorage, so the name, symbol
// and decimals asserted here are the ones the network returned, not a
// fixture. SPL USDC and Jetton USDT were the original canonical tokens
// here, but item 18 made them defaults — Add Token correctly refuses
// them as 'Already added'. USDT on Solana joined them as a default
// on 2026-11-29 (polish lane F1 / Swap S15, tokens.ts
// DEFAULT_TOKENS), so this spec now uses the next canonical pair
// (RAY on Solana, NOT on TON) — RAY verified live 2026-12-01, NOT
// verified live 2026-11-23.
// BTC/LTC/DOGE stay unselectable: they have no token standard.
import { expect, test, type Page } from '@playwright/test';
import {
  createTestWallet,
  gotoInApp,
  setupMaskedScreenshots,
  unlockIfLocked,
} from './helpers';

setupMaskedScreenshots();

// Canonical tokens, NOT defaults (item 18 made SPL USDC and Jetton
// USDT defaults, so Add Token correctly refuses them as 'Already
// added' — these two are the next canonical pair). The fresh test
// wallet holds 0 of each; every name, symbol and decimals below comes
// from a live network read.
// SPL RAY: mint from the canonical Solana token list
// (solana-labs/token-list), verified live 2026-12-01 via Solana RPC
// getAccountInfo — decimals 6, owner Token program; Metaplex metadata
// name 'Raydium' / symbol 'RAY'; CoinGecko id 'raydium'.
// Jetton NOT (Notcoin): master verified live 2026-11-23 via TonAPI —
// metadata name 'Notcoin' / symbol 'NOT' / decimals 9; master address
// taken from the Ston.fi public assets list, confirmed by TonAPI.
const SOL_RAY_MINT = '4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R';
const TON_NOT_MASTER = 'EQAvlWFDxGF2lXm67y4yzC17wYKD9A0guwPkMs1gOsM__NOT';

interface StoredToken {
  chain: string;
  contract: string;
  name: string;
  symbol: string;
  decimals: number;
}

async function customTokens(page: Page): Promise<StoredToken[]> {
  // Stored as { version: 1, tokens: [...] } (see readCustomTokens).
  return page.evaluate(() => {
    const raw = window.localStorage.getItem('bawa:custom-tokens:v1');
    if (raw === null) return [];
    const parsed: unknown = JSON.parse(raw);
    if (
      typeof parsed !== 'object' ||
      parsed === null ||
      !('tokens' in parsed) ||
      !Array.isArray((parsed as { tokens: unknown }).tokens)
    ) {
      return [];
    }
    return (parsed as { tokens: StoredToken[] }).tokens;
  });
}

async function openAddToken(page: Page): Promise<void> {
  // The Assets page re-renders while its 44 rows settle, which can
  // detach the button between resolve and click; retry the open with
  // a freshly resolved locator until the dialog is visible.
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

test('E2E-08 add SPL token by mint adds RAY with real Metaplex metadata', async ({
  page,
}) => {
  test.setTimeout(300_000);
  await createTestWallet(page);
  await gotoInApp(page, 'Assets');
  await unlockIfLocked(page);

  await openAddToken(page);
  // U1 smart detection: the mint shape says Solana.
  await page.getByLabel('Token name, ticker, or contract address').fill(SOL_RAY_MINT);
  await page.getByRole('button', { name: 'Add', exact: true }).click();

  // Live: getAccountInfo (mint + decimals) + getProgramAccounts
  // (Metaplex name/symbol) + getTokenAccountsByOwner (balance), over
  // the SOL endpoints with fallback to the next healthy endpoint.
  // The Add Token dialog is a two-submit flow (Lane 4): the first
  // submit builds the pre-add preview; only the second submit — on
  // the button that then reads "Add {symbol}" — confirms the add.
  // A single click only ever builds the preview, so 'Token added'
  // never appears.
  await expect(
    page.getByRole('region', { name: 'Token preview' }),
  ).toBeVisible({ timeout: 120_000 });
  await page.getByRole('dialog').locator('button[type="submit"]').click();
  await expect(page.getByText('Token added')).toBeVisible({ timeout: 120_000 });

  const tokens = await customTokens(page);
  const added = tokens.find((token) => token.contract === SOL_RAY_MINT);
  expect(added).toMatchObject({
    chain: 'sol',
    name: 'Raydium',
    symbol: 'RAY',
    decimals: 6,
  });

  await page.screenshot({ path: 'test-results/lane-b/item13-spl-1919.png' });
  await page.setViewportSize({ width: 390, height: 844 });
  await page.waitForTimeout(500);
  await page.screenshot({ path: 'test-results/lane-b/item13-spl-390.png' });
});

test('E2E-08 add Jetton token by master adds NOT with real TonAPI metadata', async ({
  page,
}) => {
  test.setTimeout(300_000);
  await createTestWallet(page);
  await gotoInApp(page, 'Assets');
  await unlockIfLocked(page);

  await openAddToken(page);
  // U1 smart detection: the master shape says TON.
  await page.getByLabel('Token name, ticker, or contract address').fill(TON_NOT_MASTER);
  await page.getByRole('button', { name: 'Add', exact: true }).click();

  // Live: TonAPI /v2/jettons/{master} (metadata) + /v2/accounts/
  // {owner}/jettons/{master} (balance).
  // The Add Token dialog is a two-submit flow (Lane 4): the first
  // submit builds the pre-add preview; only the second submit — on
  // the button that then reads "Add {symbol}" — confirms the add.
  // A single click only ever builds the preview, so 'Token added'
  // never appears.
  await expect(
    page.getByRole('region', { name: 'Token preview' }),
  ).toBeVisible({ timeout: 120_000 });
  await page.getByRole('dialog').locator('button[type="submit"]').click();
  await expect(page.getByText('Token added')).toBeVisible({ timeout: 120_000 });

  const tokens = await customTokens(page);
  const added = tokens.find((token) => token.contract === TON_NOT_MASTER);
  expect(added).toMatchObject({
    chain: 'ton',
    name: 'Notcoin',
    symbol: 'NOT',
    decimals: 9,
  });

  await page.screenshot({ path: 'test-results/lane-b/item13-jetton-1919.png' });
  await page.setViewportSize({ width: 390, height: 844 });
  await page.waitForTimeout(500);
  await page.screenshot({ path: 'test-results/lane-b/item13-jetton-390.png' });
});

test('E2E-08 native-coin-only chains stay unselectable, SPL and Jetton are selectable', async ({
  page,
}) => {
  // Wallet creation plus the Assets settle can pass the 30 s default
  // on a slow runner; same budget class as the other specs.
  test.setTimeout(180_000);
  await createTestWallet(page);
  await gotoInApp(page, 'Assets');
  await unlockIfLocked(page);

  await openAddToken(page);
  // U1 smart detection replaced the chain picker: there is no chain
  // to select, so a native-coin address is refused by shape with
  // the reason, and SPL/Jetton addresses are accepted by shape
  // (proved end to end by the two tests above). A Bitcoin address
  // must never preview as an addable token.
  await expect(page.locator('#add-token-chain')).toHaveCount(0);
  await page
    .getByLabel('Token name, ticker, or contract address')
    .fill('bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq');
  await page.getByRole('button', { name: 'Add', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText(
    'Bitcoin, Litecoin and Dogecoin are native coins',
  );
  await expect(page.getByRole('dialog')).toBeVisible();
});
