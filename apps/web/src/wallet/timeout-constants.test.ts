// @vitest-environment node
import { describe, expect, it } from 'vitest';
import { FIRST_PASS_BALANCE_TIMEOUT_MS } from '../state/wallet-context';
import { PRICE_FETCH_TIMEOUT_MS } from './price-helpers';

// DECISIONS section 91 (G12 closed unchanged): pin both timeout
// constants so silent drift is caught. Revisit only with p95
// price-fetch or balance latency data, or a reproduced
// healthy-feed abort.
describe('timeout constants (G12)', () => {
  it('balance first-pass race stays 5 s', () => {
    expect(FIRST_PASS_BALANCE_TIMEOUT_MS).toBe(5000);
  });

  it('price fetch abort stays 10 s', () => {
    expect(PRICE_FETCH_TIMEOUT_MS).toBe(10_000);
  });
});
