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
import { createTestWallet, gotoInApp, setupMaskedScreenshots, unlockIfLocked } from './helpers';

setupMaskedScreenshots();

async function btcAddress(page: Page): Promise<string> {
  // Full load: a reload locks the vault (password-only, owner order
  // 2026-11-28: a password vault boots locked even with auto-lock
  // off), so unlock before touching the chain picker. The devnet flag
  // persists across the reload.
  await page.goto('/receive');
  await unlockIfLocked(page);
  // Entry state depends on the last-used chain (P1, Lane S4 item 11):
  // Receive opens on the QR (details step) for the last-used chain
  // when the wallet has an address on it, and the picker records BTC
  // as last-used on the first selection — so the second and third
  // calls land straight on step 3 for BTC with the address already
  // showing, and the step-1 combobox never renders. The old
  // assumption ("a reload resets the stepped flow to step 1") is
  // wrong for a repeat visit: run 5 (2026-11-30) failed exactly this
  // way, waiting 180 s for a combobox on the details step — while
  // the devnet tb1q address was already displayed. Only drive the
  // picker when the screen actually opens on step 1.
  const combobox = page.getByRole('combobox', { name: 'Search chains' });
  await page.waitForFunction(
    () =>
      document.querySelector('[role="combobox"]') !== null ||
      Array.from(document.querySelectorAll('h2')).some(
        (heading) => heading.textContent?.trim() === 'Receive BTC',
      ),
    undefined,
    { timeout: 30_000 },
  );
  if ((await combobox.count()) > 0) {
    // Step 1: the network picker is the shared searchable
    // ChainSearchSelect (combobox + listbox options), not the old
    // chain buttons: the list opens on focus/click and each row is
    // role="option" named "<display name> <TICKER>" — "Bitcoin BTC"
    // for Bitcoin. The old getByRole('button', /Bitcoin BTC/) could
    // never match it.
    await combobox.click();
    await page.getByRole('option', { name: 'Bitcoin BTC' }).click();
    // Item 20 stepped flow: the chain button lands on the token step;
    // the native coin opens the details step where the QR address shows.
    // The token-step button carries the dot: "Bitcoin · BTC · Native coin".
    await page.getByRole('button', { name: /Bitcoin · BTC · Native coin/ }).click();
  }
  // Else: already on the details step for Bitcoin — the address is
  // showing; read it directly.
  // The QR card shows the selected chain's address as a mono paragraph.
  // Lane D (2026-11-23): 30 s, not 15 s — under full-suite load the
  // address can take past 15 s to appear (E2E-02 failed at the 15 s
  // wait in 2 of 3 full runs while passing alone in 3.4 s). BUT the
  // 30 s wait did NOT fix it: run 3 failed with the Receive details
  // step settled on "No receiving address available for this chain"
  // in devnet mode (failure screenshot viewed) — the devnet BTC
  // address was never derived, not merely slow. FOUND BUG (Lane D,
  // recorded in GAP-ANALYSIS gap 4, not fixed here — devnet
  // toggle/derivation path): after toggle + full reload, the devnet
  // vault addresses can stay empty (no retry after a failed
  // re-derivation; `refreshReceiveAddresses` only runs on rotation).
  // Run 4 failed earlier, at the combobox: unlockIfLocked navigated
  // to /lock before the /receive boot recorded its return-to, so the
  // unlock returned to /create-wallet instead — fixed in helpers.ts
  // (wait for the stored return-to to match the current route).
  // Run 5: the devnet address DID derive and display
  // (tb1qm2p35nwpfynzadclw8qq9v8fpjhgrk0gctrur5 on the details step)
  // once the vault was actually unlocked — gap 4 did NOT reproduce
  // there, so the run-3 "No receiving address" stays on file as
  // unreproduced rather than confirmed. The assertion is unchanged —
  // the address must still appear.
  // Phase 11 Lane C (2026-12-01): still not reproduced — E2E-02 passed
  // 6/6 on the p9-merged base (root-base build:e2e, Chromium), each run
  // toggling to devnet, reloading via /receive, unlocking and showing
  // the tb1q address, then restoring bc1q on toggle back; the Phase 4
  // boot re-derivation (wallet-provider.test.tsx, "re-derives devnet
  // vault addresses on boot when the record is missing") passes 7/7.
  // Recorded NOT-A-FLAW; no code change.
  const address = page.locator('p.font-mono', { hasText: /^(bc1q|tb1q)/ }).first();
  await expect(address).toBeVisible({ timeout: 30_000 });
  return (await address.innerText()).trim();
}

test('E2E-12 header pill toggles mainnet to devnet and back', async ({ page }) => {
  test.setTimeout(180_000);
  await createTestWallet(page);

  const mainnetAddress = await btcAddress(page);
  expect(mainnetAddress.startsWith('bc1q')).toBe(true);

  await page.getByRole('button', { name: 'Switch to devnet' }).click();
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
  await expect(page.getByText('Devnet test mode').first()).toBeVisible();
  // 1C-F13: the header's claim, proven — in devnet every token
  // balance resolves unavailable with reason devnet-no-tokens
  // (token reads are mainnet reads, so test mode never shows real
  // mainnet token balances), and a vault token row renders that as
  // 'Balance unavailable'. WETH is a default token row; the native
  // rows still settle over the testnet RPCs, so this is the token
  // state, not a dead list.
  await gotoInApp(page, 'Assets');
  await expect(
    page.getByRole('link', { name: /WETH/ }).first(),
  ).toContainText('Balance unavailable');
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
  await expect(page.getByText('Devnet test mode')).toHaveCount(0);

  const restoredAddress = await btcAddress(page);
  expect(restoredAddress).toBe(mainnetAddress);
});
