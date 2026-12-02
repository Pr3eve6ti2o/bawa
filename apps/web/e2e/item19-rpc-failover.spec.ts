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
  unlockIfLocked,
} from './helpers';

setupMaskedScreenshots();

const SOL_PRIMARY = '**solana-rpc.publicnode.com**';
const SOL_BACKUP = '**solana.publicnode.com**';
const ETH_PRIMARY = '**ethereum-rpc.publicnode.com**';
const ETH_BACKUP_HOST = 'eth.drpc.org';

// Asset rows show the display name first ("Solana", not "SOL") since
// Lane A item 12, with the symbol underneath. A settled row is a link
// to /assets/<chain>; a failed row is a plain <li> with no link — so
// rows are located inside the Assets region by the display name at the
// start of the row text. (The region scope is what makes the locator
// measure the row: without it, any list item elsewhere on the page
// starting with the same display name would match first.)
const DISPLAY_NAMES: Record<string, string> = {
  SOL: 'Solana',
  ETH: 'Ethereum',
  BTC: 'Bitcoin',
};
function row(page: Page, symbol: string) {
  const name = DISPLAY_NAMES[symbol] ?? symbol;
  return page
    .getByRole('region', { name: 'Assets' })
    .locator('li', { hasText: new RegExp(`^${name}\\b`) })
    .first();
}

test('E2E-11 Solana falls back to the backup RPC', async ({ page }) => {
  test.setTimeout(300_000);
  await createTestWallet(page);

  const requestedHosts: string[] = [];
  page.on('request', (request) => {
    requestedHosts.push(new URL(request.url()).host);
  });
  await page.route(SOL_PRIMARY, (route) => route.abort());

  await gotoInApp(page, 'Home');

  await unlockIfLocked(page);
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
  await createTestWallet(page);

  await page.route(SOL_PRIMARY, (route) => route.abort());
  await page.route(SOL_BACKUP, (route) => route.abort());

  await gotoInApp(page, 'Home');

  await unlockIfLocked(page);
  // A failed row shows the display name first ("Solana SOL Could
  // not load balance ..."), unlike a settled row, which starts
  // with the symbol — so the failed row is located by name.
  const solFailed = page
    .getByRole('region', { name: 'Assets' })
    .locator('li', { hasText: 'Solana' })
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
  await createTestWallet(page);

  const requestedHosts: string[] = [];
  page.on('request', (request) => {
    requestedHosts.push(new URL(request.url()).host);
  });
  await page.route(ETH_PRIMARY, (route) => route.abort());

  await gotoInApp(page, 'Home');

  await unlockIfLocked(page);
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
    .getByLabel('Custom RPC URL')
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
