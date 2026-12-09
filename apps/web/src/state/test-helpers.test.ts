import { describe, expect, it } from 'vitest';
import {
  ALL_CHAIN_PROFILE_IDS,
  TEST_VAULT_PROFILE_IDS,
} from './test-helpers';

describe('test-helpers (1C-F16)', () => {
  it('derives every distinct registry profile, not just the original four', () => {
    expect(ALL_CHAIN_PROFILE_IDS).toHaveLength(30);
    expect(ALL_CHAIN_PROFILE_IDS.slice(0, 4)).toEqual(
      TEST_VAULT_PROFILE_IDS,
    );
    for (const profileId of [
      'bawa-sol-bip44-v1',
      'bawa-starknet-bip44-v1',
      'bawa-cosmos-bip44-v1',
      'bawa-kaspa-bip44-v1',
      'bawa-cardano-cip1852-v1',
    ]) {
      expect(ALL_CHAIN_PROFILE_IDS).toContain(profileId);
    }
    // No duplicates: the 61 chains with an EVM chain id share one profile.
    expect(new Set(ALL_CHAIN_PROFILE_IDS).size).toBe(
      ALL_CHAIN_PROFILE_IDS.length,
    );
    // The unsupported Phantom profile is not a chain profile.
    expect(ALL_CHAIN_PROFILE_IDS).not.toContain(
      'solana-phantom-bip44change-v1',
    );
  });
});
