// @vitest-environment jsdom
// DA-013: the STON.fi HTLC settlement secret must survive a parameter
// change or unmount — it is persisted encrypted under the vault key.
// These tests use the real vault (create/unlock/lock/change/delete) with
// disposable test data, never a real secret.
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import {
  changePassword,
  createVault,
  deleteVault,
  isLocked,
  lock,
  unlock,
} from './vault';
import {
  STONFI_HTLC_SECRETS_STORAGE_KEY,
  clearHtlcSecrets,
  deleteHtlcSecret,
  listStoredHtlcSecrets,
  loadHtlcSecret,
  saveHtlcSecret,
} from './stonfi-htlc-secrets';
import { BTC_PROFILE_ID, EVM_PROFILE_ID } from '../state/test-helpers';

// Standard public BIP-39 test vector — disposable test data, never a real secret.
const TEST_MNEMONIC =
  'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about';
const TEST_PASSWORD = 'test-password-1';
const TEST_PROFILES = [EVM_PROFILE_ID, BTC_PROFILE_ID];

const SECRET_HEX = `0x${'ab'.repeat(32)}`;
const OTHER_SECRET_HEX = `0x${'cd'.repeat(32)}`;

function record(overrides: Partial<Parameters<typeof saveHtlcSecret>[0]> = {}) {
  return {
    quoteId: 'quote-test-1',
    messageHash: 'aabbccddeeff',
    from: 'UQAzWZa6nM5mJev91wGc7VCSfBoIsYRqKJpV78N8Add9-RKY',
    validUntil: 4102444800,
    secretHex: SECRET_HEX,
    ...overrides,
  };
}

beforeEach(() => {
  localStorage.clear();
  deleteVault();
});

afterEach(() => {
  localStorage.clear();
  deleteVault();
});

async function openTestVault(): Promise<void> {
  await createVault(TEST_MNEMONIC, TEST_PASSWORD, TEST_PROFILES);
  expect(isLocked()).toBe(false);
}

describe('DA-013 stonfi-htlc-secrets', () => {
  it('saves and loads the same secret while the vault is open', async () => {
    await openTestVault();
    await saveHtlcSecret(record());
    expect(await loadHtlcSecret('quote-test-1')).toBe(SECRET_HEX);
  });

  it('stores ciphertext only — the secret hex never appears in localStorage', async () => {
    await openTestVault();
    await saveHtlcSecret(record());
    const raw = localStorage.getItem(STONFI_HTLC_SECRETS_STORAGE_KEY);
    expect(raw).not.toBeNull();
    expect(raw).not.toContain(SECRET_HEX);
    expect(raw).not.toContain('abab');
    // The non-secret metadata is present (it identifies the order).
    expect(raw).toContain('quote-test-1');
    expect(raw).toContain('aabbccddeeff');
  });

  it('returns null for an unknown quote id', async () => {
    await openTestVault();
    await saveHtlcSecret(record());
    expect(await loadHtlcSecret('quote-nope')).toBeNull();
  });

  it('refuses to save while the vault is locked', async () => {
    await openTestVault();
    lock();
    expect(isLocked()).toBe(true);
    await expect(saveHtlcSecret(record())).rejects.toThrow(
      'Vault is not unlocked.',
    );
  });

  it('returns null while locked, keeps the entry, and recovers it on unlock', async () => {
    await openTestVault();
    await saveHtlcSecret(record());
    lock();
    expect(await loadHtlcSecret('quote-test-1')).toBeNull();
    // The entry was not dropped by the locked load.
    expect(listStoredHtlcSecrets()).toHaveLength(1);
    await unlock(TEST_PASSWORD);
    expect(await loadHtlcSecret('quote-test-1')).toBe(SECRET_HEX);
  });

  it('a re-sign overwrites the secret for the same quote', async () => {
    await openTestVault();
    await saveHtlcSecret(record());
    await saveHtlcSecret(record({ secretHex: OTHER_SECRET_HEX }));
    expect(await loadHtlcSecret('quote-test-1')).toBe(OTHER_SECRET_HEX);
    expect(listStoredHtlcSecrets()).toHaveLength(1);
  });

  it('lists metadata without secret material', async () => {
    await openTestVault();
    await saveHtlcSecret(record());
    const listed = listStoredHtlcSecrets();
    expect(listed).toHaveLength(1);
    expect(listed[0]).toMatchObject({
      quoteId: 'quote-test-1',
      messageHash: 'aabbccddeeff',
      validUntil: 4102444800,
    });
    expect(JSON.stringify(listed)).not.toContain(SECRET_HEX);
  });

  it('deletes one secret and clears all of them', async () => {
    await openTestVault();
    await saveHtlcSecret(record());
    await saveHtlcSecret(record({ quoteId: 'quote-test-2' }));
    expect(listStoredHtlcSecrets()).toHaveLength(2);
    deleteHtlcSecret('quote-test-1');
    expect(await loadHtlcSecret('quote-test-1')).toBeNull();
    expect(await loadHtlcSecret('quote-test-2')).toBe(SECRET_HEX);
    clearHtlcSecrets();
    expect(listStoredHtlcSecrets()).toHaveLength(0);
    expect(localStorage.getItem(STONFI_HTLC_SECRETS_STORAGE_KEY)).toBeNull();
  });

  // 1A-F03: an entry past its order's validUntil is pruned on read —
  // never listed, never loaded, and dropped from storage.
  it('prunes expired entries on read', async () => {
    await openTestVault();
    await saveHtlcSecret(record());
    await saveHtlcSecret(record({ quoteId: 'quote-expired', validUntil: 1 }));
    const listed = listStoredHtlcSecrets();
    expect(listed).toHaveLength(1);
    expect(listed[0]?.quoteId).toBe('quote-test-1');
    expect(await loadHtlcSecret('quote-expired')).toBeNull();
    expect(localStorage.getItem(STONFI_HTLC_SECRETS_STORAGE_KEY)).not.toContain(
      'quote-expired',
    );
  });

  it('survives a password change — the secret stays recoverable', async () => {
    await openTestVault();
    await saveHtlcSecret(record());
    await changePassword('test-password-2');
    expect(await loadHtlcSecret('quote-test-1')).toBe(SECRET_HEX);
  });

  it('survives a password removal — the secret stays recoverable', async () => {
    await openTestVault();
    await saveHtlcSecret(record());
    await changePassword('');
    expect(await loadHtlcSecret('quote-test-1')).toBe(SECRET_HEX);
  });

  it('deleteVault wipes the store with the vault', async () => {
    await openTestVault();
    await saveHtlcSecret(record());
    deleteVault();
    expect(localStorage.getItem(STONFI_HTLC_SECRETS_STORAGE_KEY)).toBeNull();
    expect(listStoredHtlcSecrets()).toHaveLength(0);
  });

  it('a tampered entry loads as null and is dropped, not thrown', async () => {
    await openTestVault();
    await saveHtlcSecret(record());
    const raw = localStorage.getItem(STONFI_HTLC_SECRETS_STORAGE_KEY);
    expect(raw).not.toBeNull();
    const parsed = JSON.parse(raw as string) as Record<
      string,
      { ciphertextB64: string }
    >;
    // Flip one base64 character of the ciphertext: GCM authentication
    // must fail rather than return a wrong secret.
    const entry = parsed['quote-test-1'];
    expect(entry).toBeDefined();
    if (entry === undefined) throw new Error('fixture entry missing');
    const first = entry.ciphertextB64[0];
    entry.ciphertextB64 = `${first === 'A' ? 'B' : 'A'}${entry.ciphertextB64.slice(1)}`;
    localStorage.setItem(
      STONFI_HTLC_SECRETS_STORAGE_KEY,
      JSON.stringify(parsed),
    );
    expect(await loadHtlcSecret('quote-test-1')).toBeNull();
    expect(listStoredHtlcSecrets()).toHaveLength(0);
  });

  it('a password change drops a corrupt stored secret and keeps the good one', async () => {
    await openTestVault();
    await saveHtlcSecret(record());
    await saveHtlcSecret(record({ quoteId: 'quote-corrupt' }));
    // Corrupt the second entry in storage, then rotate with a fresh key
    // derived from a different password (simulating changePassword).
    const raw = localStorage.getItem(STONFI_HTLC_SECRETS_STORAGE_KEY);
    const parsed = JSON.parse(raw as string) as Record<
      string,
      { ciphertextB64: string }
    >;
    const corruptEntry = parsed['quote-corrupt'];
    expect(corruptEntry).toBeDefined();
    if (corruptEntry === undefined) throw new Error('fixture entry missing');
    corruptEntry.ciphertextB64 =
      corruptEntry.ciphertextB64[0] === 'A'
        ? `B${corruptEntry.ciphertextB64.slice(1)}`
        : `A${corruptEntry.ciphertextB64.slice(1)}`;
    localStorage.setItem(
      STONFI_HTLC_SECRETS_STORAGE_KEY,
      JSON.stringify(parsed),
    );
    // The rotation inside changePassword must keep the good secret and
    // drop the corrupt entry, never fail the password change.
    await changePassword('test-password-2');
    expect(await loadHtlcSecret('quote-test-1')).toBe(SECRET_HEX);
    expect(await loadHtlcSecret('quote-corrupt')).toBeNull();
    expect(listStoredHtlcSecrets()).toHaveLength(1);
  });

  it('one corrupt entry does not lose the others (iter45)', async () => {
    await openTestVault();
    await saveHtlcSecret(record());
    const raw = localStorage.getItem(STONFI_HTLC_SECRETS_STORAGE_KEY);
    const parsed = JSON.parse(raw as string) as Record<string, unknown>;
    parsed['quote-null'] = null;
    parsed['quote-huge'] = {
      quoteId: 'quote-huge',
      messageHash: 'aabb',
      from: 'UQAz',
      validUntil: 4102444800,
      savedAtMs: Date.now(),
      ivB64: 'AAAA',
      ciphertextB64: 'x'.repeat(100000),
    };
    localStorage.setItem(
      STONFI_HTLC_SECRETS_STORAGE_KEY,
      JSON.stringify(parsed),
    );
    expect(await loadHtlcSecret('quote-test-1')).toBe(SECRET_HEX);
    expect(listStoredHtlcSecrets()).toHaveLength(1);
    // A later save must not destroy the surviving secret.
    await saveHtlcSecret(
      record({ quoteId: 'quote-test-2', secretHex: OTHER_SECRET_HEX }),
    );
    expect(await loadHtlcSecret('quote-test-1')).toBe(SECRET_HEX);
    expect(await loadHtlcSecret('quote-test-2')).toBe(OTHER_SECRET_HEX);
  });
});
