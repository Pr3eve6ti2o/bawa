// @vitest-environment jsdom
// 1A-F08 regression pin: concurrent regenerateApiKeyForVault calls
// must never lose an increment. The read-increment-write sits inside
// one synchronous stretch, so JS run-to-completion serialises the two
// calls — probed first-hand 2026-12-02 (generations come out 1 and 2).
// If a future refactor adds an await between the read and the write,
// this test fails and the serialisation the finding asked for becomes
// necessary. Test phrases only; no key value is ever logged.
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { mnemonicToSeedSync } from '@scure/bip39';
import { createVault, deleteVault, getSessionPassphrase } from './vault';
import {
  apiKeyFingerprint,
  deriveApiKeyForVault,
  readApiKeyRecord,
  regenerateApiKeyForVault,
} from './api-key';
import { BTC_PROFILE_ID, EVM_PROFILE_ID } from '../state/test-helpers';

const PHRASE =
  'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about';

beforeEach(() => {
  localStorage.clear();
  deleteVault();
});

afterEach(() => {
  localStorage.clear();
  deleteVault();
});

describe('1A-F08 scratch probe', () => {
  it('concurrent regenerations do not lose an increment', async () => {
    await createVault(PHRASE, 'test-password', [EVM_PROFILE_ID, BTC_PROFILE_ID]);
    const first = await deriveApiKeyForVault();
    expect(first.generation).toBe(0);
    const [a, b] = await Promise.all([
      regenerateApiKeyForVault(),
      regenerateApiKeyForVault(),
    ]);
    expect([a.generation, b.generation].sort()).toEqual([1, 2]);
    const seed = mnemonicToSeedSync(PHRASE, getSessionPassphrase());
    expect(readApiKeyRecord(apiKeyFingerprint(seed))?.generation).toBe(2);
  });
});
