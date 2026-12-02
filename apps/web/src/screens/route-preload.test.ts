// Route-chunk preloading (Lane C, L-03): the detail paths need their
// detail loader, not the list loader the first segment maps to.
import { describe, expect, it, vi } from 'vitest';

const calls = vi.hoisted(() => ({ detail: 0, history: 0, assetDetail: 0 }));

vi.mock('./transaction-detail', () => {
  calls.detail += 1;
  return { TransactionDetailScreen: () => null };
});
vi.mock('./transaction-history', () => {
  calls.history += 1;
  return { TransactionHistoryScreen: () => null };
});
vi.mock('./asset-detail', () => {
  calls.assetDetail += 1;
  return { AssetDetailScreen: () => null };
});

import {
  isAssetDetailPath,
  isTransactionDetailPath,
  preloadRoute,
} from './route-preload';

describe('isTransactionDetailPath', () => {
  it('matches a transaction id, not the list or another route', () => {
    expect(isTransactionDetailPath('/transactions/abc123')).toBe(true);
    expect(isTransactionDetailPath('/transactions')).toBe(false);
    expect(isTransactionDetailPath('/transactions/')).toBe(false);
    expect(isTransactionDetailPath('/track/abc123')).toBe(false);
    expect(isAssetDetailPath('/assets/eth')).toBe(true);
    expect(isAssetDetailPath('/assets')).toBe(false);
  });
});

describe('preloadRoute', () => {
  it('preloads the detail chunk for a transaction id, not the history chunk', async () => {
    preloadRoute('/transactions/abc123');
    // A dynamic import resolves on a later microtask; the loader call
    // itself is synchronous, so the mock factory has run by now.
    await vi.waitFor(() => expect(calls.detail).toBe(1));
    expect(calls.history).toBe(0);
  });

  it('still preloads the history chunk for the list route', async () => {
    preloadRoute('/transactions');
    await vi.waitFor(() => expect(calls.history).toBe(1));
    expect(calls.detail).toBe(1);
  });

  it('still preloads the asset detail chunk for an asset path', async () => {
    preloadRoute('/assets/eth');
    await vi.waitFor(() => expect(calls.assetDetail).toBe(1));
  });
});
