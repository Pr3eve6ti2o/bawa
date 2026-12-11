import { expect, test } from '@playwright/test';
import {
  createTestWallet,
  gotoInApp,
  setupMaskedScreenshots,
  showZeroBalances,
  unlockIfLocked,
} from './helpers';

setupMaskedScreenshots();

// E2E-02 — REWRITTEN for password-only unlock (owner order 2026-11-28,
// base 6d60fb53). Auto-lock is OPTIONAL and OFF by default, but OFF does
// NOT mean the vault stays open: a password vault boots LOCKED, and a
// full page reload locks it — the vault re-opens only with the vault
// password. The previous version of this spec asserted auto-unlock on
// reload ("Auto-lock is off. Your wallet stays unlocked on this
// device.", no password prompt, /lock shows no unlock screen while
// unlocked) — every one of those assertions was the pre-order
// behaviour. What this spec asserts now: the vault is open after
// creation; the Security screen states the reload-needs-password
// position with no duration select and a "Lock now" button; a full
// reload locks the vault and the password re-opens it; "Lock now"
// locks it from the Security screen; /lock always shows the unlock
// form for a password vault (it is a route, not a state — the old
// "no unlock screen while unlocked" claim was false for the current
// LockScreen, which renders the form unconditionally). (The title is
// a CardTitle, which renders an <h2>, so a heading role matches
// it — getByText matches the real element.)
test('E2E-02 vault locks on reload and re-opens with the password (no auto-unlock)', async ({ page }) => {
  test.setTimeout(180_000);
  await createTestWallet(page);

  // The vault is open immediately after creation: balances load.
  // gotoInApp from the create "ready" step does a full load (no shell
  // nav there), which LOCKS the vault — unlock before asserting on
  // vault content.
  await gotoInApp(page, 'Home');
  await unlockIfLocked(page);
  await showZeroBalances(page);
  await expect(
    page.locator('main li a[href="/assets/token/eth"]').first(),
  ).toContainText('0 ETH', { timeout: 60_000 });

  // The Security screen states auto-lock is off in password-only terms:
  // unlocked until locked or reloaded, password needed after a reload.
  // The duration select only appears when auto-lock is on.
  await gotoInApp(page, 'Security');
  await expect(
    page.getByText(
      'Off — your wallet stays unlocked until you lock it or reload this page. After a reload you will need your vault password to unlock it.',
    ),
  ).toBeVisible();
  await expect(page.locator('#auto-lock')).toHaveCount(0);
  await expect(
    page.getByRole('button', { name: 'Lock now' }),
  ).toBeVisible();
  await expect(
    page.getByRole('button', { name: 'Lock vault' }),
  ).toHaveCount(0);

  // A full page reload LOCKS the vault: the Security screen shows its
  // locked state ("Vault locked." + Unlock link) and the password
  // re-opens it — no auto-unlock.
  await page.reload();
  await expect(page.getByText('Vault locked.')).toBeVisible();
  await expect(page.getByText(/^0( \S+)?$/).first()).toHaveCount(0);
  await unlockIfLocked(page);
  await gotoInApp(page, 'Home');
  await showZeroBalances(page);
  await expect(
    page.locator('main li a[href="/assets/token/eth"]').first(),
  ).toContainText('0 ETH', { timeout: 60_000 });

  // "Lock now" locks the vault from the Security screen; the app
  // navigates to the lock screen, and unlocking returns to Security.
  await gotoInApp(page, 'Security');
  await page.getByRole('button', { name: 'Lock now' }).click();
  await expect(page.getByText('Unlock your wallet')).toBeVisible();
  await unlockIfLocked(page);
  await expect(page.getByText('Unlock your wallet')).toHaveCount(0);

  // /lock is always reachable for a password vault and shows the
  // unlock form even while the vault is unlocked.
  await page.goto('/lock');
  await expect(page.getByText('Unlock your wallet')).toBeVisible();
  await expect(page.locator('#lock-password')).toHaveCount(1);
});
