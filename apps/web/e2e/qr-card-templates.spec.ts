// UI upgrade Batch 3 — Receive shows one plain high-contrast QR
// card: no card-style picker, no tabs, no wizard. The shared PNG
// still decodes to the same payment URI the on-screen QR encodes.
//
// Headless Chromium has no navigator.share, so Share takes the
// download fallback — which is exactly what this spec proves: the
// downloaded artifact is a genuine PNG whose QR payload is the
// payment URI.
import { expect, test } from '@playwright/test';
import { readFile } from 'node:fs/promises';
import jsQR from 'jsqr';
import {
  createTestWallet,
  gotoInApp,
  pickChain,
  setupMaskedScreenshots,
  unlockIfLocked,
} from './helpers';
import { decodePng } from './png-decode';

setupMaskedScreenshots();

test('E2E-18 plain QR card shares a PNG decoding to the payment URI', async ({
  page,
}) => {
  test.setTimeout(240_000);
  await createTestWallet(page);
  await gotoInApp(page, 'Receive');
  await unlockIfLocked(page);
  await pickChain(page, 'receive-chain', 'eth', 'Ethereum', {
    assertValue: false,
  });

  // Iteration 28: the QR svg accessible name is descriptive
  // ("QR code for receiving ETH on Ethereum"); the payment URI is
  // the svg <title> text.
  const qrCode = page
    .getByRole('img', { name: /^QR code for receiving/ })
    .first();
  await expect(qrCode).toBeAttached({ timeout: 15_000 });
  const expectedUri = (
    (await qrCode.locator('title').textContent()) ?? ''
  ).trim();
  expect(expectedUri.startsWith('ethereum:0x')).toBe(true);

  // One plain card; the seven style variants and Manage tab are gone.
  await expect(page.locator('[data-testid="qr-card"]')).toBeVisible();
  await expect(page.getByText('Customise card')).toHaveCount(0);
  await expect(page.getByRole('tab', { name: 'Manage' })).toHaveCount(0);
  await expect(
    page.getByText("Ethereum only."),
  ).toBeVisible();

  const shareDownload = page.waitForEvent('download', { timeout: 30_000 });
  await page.getByRole('button', { name: 'Share', exact: true }).click();
  const shared = await shareDownload;
  expect(shared.suggestedFilename()).toMatch(/\.png$/);
  await expect(
    page.getByRole('status').filter({ hasText: 'downloaded' }),
  ).toBeVisible();
  const sharedPath = 'test-results/qr-cards/plain.png';
  await shared.saveAs(sharedPath);

  const sharedBytes = await readFile(sharedPath);
  expect(sharedBytes.subarray(0, 8).toString('hex')).toBe('89504e470d0a1a0a');
  const sharedPixels = decodePng(sharedBytes);
  const sharedCode = jsQR(sharedPixels.data, sharedPixels.width, sharedPixels.height, {
    inversionAttempts: 'attemptBoth',
  });
  expect(sharedCode, 'shared PNG must decode as a QR code').not.toBeNull();
  expect(sharedCode!.data).toBe(expectedUri);

  await page.setViewportSize({ width: 390, height: 844 });
  await page.waitForTimeout(500);
  await page.screenshot({ path: 'test-results/qr-cards/receive-390.png' });
  await page.setViewportSize({ width: 412, height: 915 });
  await page.waitForTimeout(300);
  await page.screenshot({ path: 'test-results/qr-cards/receive-412.png' });
  await page.setViewportSize({ width: 1280, height: 900 });
  await page.waitForTimeout(500);
  await page.screenshot({ path: 'test-results/qr-cards/receive-1280.png' });
});
