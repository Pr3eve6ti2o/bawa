import { describe, expect, it } from 'vitest';
import { isUnknownBroadcastOutcome } from './broadcast-outcome';

describe('isUnknownBroadcastOutcome (P1.1)', () => {
  it.each([
    // Transport loss: the acknowledgement was lost.
    'The request timed out',
    'timeout of 10000ms exceeded',
    'Network error',
    'Failed to fetch',
    'fetch failed',
    'The operation was aborted',
    'read ECONNRESET',
    'socket hang up',
    // The node already has this exact transaction (failover landed).
    'already known',
    'Already Known',
    'err: already imported',
    'transaction already in mempool',
    'txn-already-known',
    'txn-already-in-mempool',
    'known transaction: 0xabc',
    'already processed',
    // Nonce already spent: landed, or consumed by another tx (D8).
    'nonce too low',
    'Nonce Too Low: next nonce 7, tx nonce 6',
  ])('classifies %j as unknown (check first, never blind retry)', (reason) => {
    expect(isUnknownBroadcastOutcome(reason)).toBe(true);
  });

  it.each([
    'insufficient funds for gas * price + value',
    'invalid transaction: v, r, s values are invalid',
    'transaction underpriced',
    'replacement transaction underpriced',
    'gas required exceeds allowance (200000)',
    'intrinsic gas too low',
    'nonce too high',
    'invalid sender',
    'Broadcast failed.',
    '',
  ])('classifies %j as a clear refusal', (reason) => {
    expect(isUnknownBroadcastOutcome(reason)).toBe(false);
  });
});
