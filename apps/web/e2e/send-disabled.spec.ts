import { expect, test } from '@playwright/test';
import {
  createTestWallet,
  gotoInApp,
  setupMaskedScreenshots,
  unlockTestWallet,
} from './helpers';

setupMaskedScreenshots();

// E2E-04 — REWRITTEN for live Send (DECISIONS §73, single-tap broadcast,
// 2026-11-29). The previous version asserted Send was disabled
// ("Sending funds is switched off until it is separately approved.") —
// that copy survives only as BROADCAST_DISABLED_MESSAGE in
// wallet/adapters/types.ts (the adapter-level guard for non-EVM
// chains); it is NOT on the Send screen, and Send is live. What this
// spec asserts now: after unlock, the Send form is live (recipient
// field present, no disabled copy) — and the flow never gets past its
// first step in this test: nothing is filled, signed, built, or
// broadcast.
test('E2E-04 send is live after unlock (no disabled copy)', async ({ page }) => {
  test.setTimeout(180_000);
  await createTestWallet(page);
  await gotoInApp(page, 'Send');
  await unlockTestWallet(page);

  // The live Send form: the recipient field is the first step.
  await expect(page.locator('#send-recipient')).toBeVisible();
  // The disabled copy is gone from the screen.
  await expect(
    page.getByText('Sending funds is switched off until it is separately approved.'),
  ).toHaveCount(0);
  // Nothing is filled or submitted here, so nothing is signed, built,
  // or broadcast by this test.
});
