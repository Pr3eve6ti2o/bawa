// UI/UX fixes, item 19 — RPC backup/failover, proved live in the
// browser by killing the primary endpoint at the network layer.
//
// Two real defects were found and fixed while proving this (2026-11-23):
// (1) The app's own CSP connect-src allowlist did not include the new
//     backup origins — the browser refused those fetches before any
//     request was sent, so every backup silently failed. The fix added
//     all 24 missing origins (see security-headers.ts) plus a
//     drift-guard test that pins every registry origin in the CSP.
// (2) The first ETH backup, blastapi.io, is unreachable from this
//     browser even with the CSP fixed (still TypeError on every fetch,
//     plain GET included; intermittent 403 from curl) — so the ETH
//     backup is now https://1rpc.io/eth, which answers HTTP 200 from
//     this browser. Blast was dropped from the registry and the CSP.
//
// Proofs in this spec: ETH falls back to 1rpc, Solana falls back to
// solana.publicnode.com, blocking both of a pair fails honestly while Bitcoin
// is unaffected, and the RPC manager adds/removes a custom RPC.
// Correction 2026-11-24 (FIX-ALL Lane A + merge lane): the ETH backup
// is now https://eth.drpc.org — 1rpc.io answers -32001 "usage limit"
// from this egress (twice). The assertions below now expect dRPC.
import { expect, test, type Page } from '@playwright/test';
import {
  createTestWallet,
  gotoInApp,
  openRpcEndpoints,
  pickChain,
  setupMaskedScreenshots,
  showZeroBalances,
  unlockIfLocked,
} from './helpers';

setupMaskedScreenshots();

const SOL_PRIMARY = '**solana-rpc.publicnode.com**';
const SOL_BACKUP = '**solana.publicnode.com**';
const ETH_PRIMARY = '**ethereum-rpc.publicnode.com**';
const ETH_BACKUP_HOST = 'eth.drpc.org';

// §5.8 grouping: SOL and BTC are single rows (/assets/sol,
// /assets/btc); ETH folds into the grouped row (/assets/token/eth).
// Rows are located by their asset link, not by display-name text
// (the grouped row text runs name and symbol together).
const ROW_HREFS: Record<string, string> = {
  SOL: '/assets/sol',
  ETH: '/assets/token/eth',
  BTC: '/assets/btc',
};
function row(page: Page, symbol: string) {
  return page.locator(`main li a[href="${ROW_HREFS[symbol]}"]`).first();
}

test('E2E-11 Solana falls back to the backup RPC', async ({ page }) => {
  test.setTimeout(300_000);
  // Iteration 31: the network block is registered before wallet
  // creation. Registering it after creation let a balance
  // fetched during creation settle and cache, so the row could
  // show a settled-looking zero with both RPCs down (the
  // recurring E2E-11 flake) or pass the fallback test without
  // ever touching the backup.
  const requestedHosts: string[] = [];
  page.on('request', (request) => {
    requestedHosts.push(new URL(request.url()).host);
  });
  await page.route(SOL_PRIMARY, (route) => route.abort());
  await createTestWallet(page);

  await gotoInApp(page, 'Home');

  await unlockIfLocked(page);
  await showZeroBalances(page);
  await expect(row(page, 'SOL')).toContainText('0 SOL', {
    timeout: 90_000,
  });
  expect(requestedHosts).toContain('solana.publicnode.com');

  await page.screenshot({ path: 'test-results/lane-b/item19-failover-1919.png' });
  await page.setViewportSize({ width: 390, height: 844 });
  await page.waitForTimeout(500);
  await page.screenshot({ path: 'test-results/lane-b/item19-failover-390.png' });
});

test('E2E-11 Solana fails honestly when both RPCs are down', async ({ page }) => {
  test.setTimeout(300_000);
  await page.route(SOL_PRIMARY, (route) => route.abort());
  await page.route(SOL_BACKUP, (route) => route.abort());
  await createTestWallet(page);

  await gotoInApp(page, 'Home');

  await unlockIfLocked(page);
  await showZeroBalances(page);
  // A failed row shows the display name first ("Solana SOL Could
  // not load balance ..."), unlike a settled row, which starts
  // with the symbol — so the failed row is located by name.
  const solFailed = page
    .locator('main li', { hasText: 'Solana' })
    .first();
  await expect(solFailed).toContainText(
    /Could not load balance|Balance unavailable|Unavailable/,
    { timeout: 120_000 },
  );

  // The failure is contained: Bitcoin (a different adapter, different
  // hosts) still settles to zero.
  await expect(row(page, 'BTC')).toContainText('0 BTC', {
    timeout: 90_000,
  });
});

test('E2E-11 Ethereum falls back to the backup RPC, and the RPC manager adds/removes one', async ({
  page,
}) => {
  // 420 s: the bounded waits in this flow sum past 300 s (wallet
  // creation + two unlock round-trips + a 120 s ETH-row wait + the
  // RPC-manager refresh) — the budget fits the waits, it is not
  // tolerance for a hang.
  test.setTimeout(420_000);
  const requestedHosts: string[] = [];
  page.on('request', (request) => {
    requestedHosts.push(new URL(request.url()).host);
  });
  await page.route(ETH_PRIMARY, (route) => route.abort());
  await createTestWallet(page);

  await gotoInApp(page, 'Home');

  await unlockIfLocked(page);
  await showZeroBalances(page);
  await expect(row(page, 'ETH')).toContainText('0 ETH', {
    timeout: 120_000,
  });
  // The balance came through the backup, not the dead primary.
  expect(requestedHosts).toContain(ETH_BACKUP_HOST);

  // The RPC manager: add a custom ETH endpoint, see it listed as
  // Custom, then remove it again.
  await gotoInApp(page, 'Networks');
  await unlockIfLocked(page);
  await openRpcEndpoints(page);
  // The RPC manager's chain picker is a ChainSearchSelect combobox
  // (id rpc-chain), not a <select>.
  await pickChain(page, 'rpc-chain', 'eth', 'Ethereum');
  // Add a genuinely custom endpoint: Flashbots is on the wallet's
  // allowed-connection list and is not in the ETH registry, so the
  // manager stores and lists it. (The old choice here, ankr, is no
  // longer addable: Lane F's manager rejects origins outside the
  // allowlist with "the browser would block it" — correctly, since
  // the CSP would refuse those fetches. The manager only stores and
  // lists the custom endpoint here — no network call is made to it.)
  await page
    .getByLabel('Add a custom RPC')
    .fill('https://rpc.flashbots.net');
  await page.getByRole('button', { name: 'Add RPC' }).click();
  const customRow = page.locator('text=rpc.flashbots.net').first();
  await expect(customRow).toBeVisible({ timeout: 15_000 });
  await expect(
    page.getByText('Custom', { exact: true }).first(),
  ).toBeVisible();
  await page
    .getByRole('button', { name: 'Remove', exact: true })
    .last()
    .click();
  // The status message still names the host ("Removed rpc.flashbots.net
  // from Ethereum."), so the removal is asserted on the Custom badge
  // disappearing, not on the host text vanishing.
  await expect(page.getByText('Removed rpc.flashbots.net from Ethereum.')).toBeVisible();
  await expect(page.getByText('Custom', { exact: true })).toHaveCount(0);
});
