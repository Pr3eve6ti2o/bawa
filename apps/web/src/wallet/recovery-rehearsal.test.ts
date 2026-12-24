// @vitest-environment jsdom
//
// Lane C clean-install recovery rehearsal (2026-12-24).
//
// End-to-end rehearsal of the recovery procedure in docs/RECOVERY.md
// against a disposable wallet generated fresh in each test: create,
// record public addresses, store the vault, lock, wipe ALL storage
// (simulating a clean install), restore from the backed-up phrase
// alone, and verify the restored addresses match the originals.
//
// Variants cover the password x BIP-39 passphrase matrix. Negative
// cases pin the failure behaviour a user relies on:
// - a wrong vault password is rejected and the vault stays locked;
// - an invalid recovery phrase is rejected;
// - a wrong BIP-39 passphrase does NOT error (BIP-39 has no such
//   check) — it silently derives a different wallet, which is why
//   the address comparison in the procedure is the real gate.
//
// No real funds, no recorded secrets: the phrase exists only in
// memory inside each test, is never logged, and is compared by
// boolean equality only so a failure diff can never print it.
// Addresses are public and safe to compare directly.

import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import {
  createWallet,
  deriveAddressAt,
  deriveAddresses,
  restoreWallet,
  type ChainId,
} from './core';
import { SUPPORTED_CHAINS } from './chains';
import {
  createVault,
  deleteVault,
  getSessionPassphrase,
  hasVault,
  isLocked,
  lock,
  openVaultIfPasswordless,
  restoreVaultFromBackup,
  unlock,
  VAULT_BACKUP_STORAGE_KEY,
  VAULT_STORAGE_KEY,
  vaultHasPassword,
  verifyVaultPassword,
  withMnemonic,
  writeVaultBackup,
} from './vault';

// Disposable rehearsal credentials (test-only, never for funds).
const REHEARSAL_PASSWORD = 'rehearsal-password-not-for-funds';
const REHEARSAL_PASSPHRASE = 'rehearsal-passphrase-not-for-funds';

// Representative families: BTC (segwit), EVM, Solana, TON, Cosmos, XRP.
const SAMPLE_CHAINS: readonly ChainId[] = [
  'btc',
  'eth',
  'sol',
  'ton',
  'cosmos',
  'xrp',
];

async function sampleAddresses(
  mnemonic: string,
  passphrase: string,
): Promise<Record<string, string>> {
  const out: Record<string, string> = {};
  for (const chain of SAMPLE_CHAINS) {
    out[chain] = await deriveAddressAt(mnemonic, passphrase, chain, 0, 0);
  }
  return out;
}

function storedValues(): string {
  const parts: string[] = [];
  for (let i = 0; i < localStorage.length; i += 1) {
    const key = localStorage.key(i);
    if (key !== null) parts.push(localStorage.getItem(key) ?? '');
  }
  return parts.join('\n');
}

/** Wipe every trace of the wallet, as on a clean install. */
function wipeStorage(): void {
  deleteVault();
  localStorage.clear();
  expect(hasVault()).toBe(false);
  expect(localStorage.getItem(VAULT_STORAGE_KEY)).toBeNull();
  expect(localStorage.getItem(VAULT_BACKUP_STORAGE_KEY)).toBeNull();
  expect(isLocked()).toBe(true);
  expect(() => withMnemonic((m) => m.length)).toThrow();
}

beforeEach(() => {
  wipeStorage();
});

afterEach(() => {
  wipeStorage();
});

interface Variant {
  name: string;
  password: string;
  passphrase: string;
}

const VARIANTS: readonly Variant[] = [
  { name: 'no password, no passphrase', password: '', passphrase: '' },
  {
    name: 'password only',
    password: REHEARSAL_PASSWORD,
    passphrase: '',
  },
  {
    name: 'passphrase only',
    password: '',
    passphrase: REHEARSAL_PASSPHRASE,
  },
  {
    name: 'password and passphrase',
    password: REHEARSAL_PASSWORD,
    passphrase: REHEARSAL_PASSPHRASE,
  },
];

describe('clean-install recovery rehearsal', () => {
  for (const variant of VARIANTS) {
    it(
      `restores identical addresses after wipe (${variant.name})`,
      async () => {
        // 1. Create the disposable wallet and record public outputs
        //    BEFORE any restore is attempted (procedure step 1).
        const phrase = await createWallet(variant.passphrase);
        expect(phrase.split(' ')).toHaveLength(24);
        const original = await sampleAddresses(phrase, variant.passphrase);
        for (const chain of SAMPLE_CHAINS) {
          expect((original[chain] ?? '').length).toBeGreaterThan(0);
        }

        // 2. Store it in the vault as the app does at creation.
        await createVault(phrase, variant.password, [], variant.passphrase);
        expect(hasVault()).toBe(true);
        expect(vaultHasPassword()).toBe(variant.password !== '');

        // The stored envelope must not contain the phrase, the
        // password or the passphrase in plaintext.
        const stored = storedValues();
        expect(stored.includes(phrase)).toBe(false);
        if (variant.password !== '') {
          expect(stored.includes(variant.password)).toBe(false);
        }
        if (variant.passphrase !== '') {
          expect(stored.includes(variant.passphrase)).toBe(false);
        }

        // 3. Lock, then reopen the way a returning user does.
        lock();
        expect(isLocked()).toBe(true);
        if (variant.password === '') {
          expect(await openVaultIfPasswordless()).toBe(true);
          // The passphrase is never persisted: a passwordless reopen
          // has no session passphrase, so a passphrase wallet must
          // re-supply it before deriving (see wallet-context guard).
          expect(getSessionPassphrase() === '').toBe(true);
          lock();
          await unlock('', variant.passphrase);
        } else {
          // A password vault must not open without the password.
          expect(await openVaultIfPasswordless()).toBe(false);
          expect(isLocked()).toBe(true);
          // Wrong password: rejected, still locked.
          expect(await verifyVaultPassword('wrong-password')).toBe(false);
          await expect(
            unlock('wrong-password', variant.passphrase),
          ).rejects.toThrow();
          expect(isLocked()).toBe(true);
          await unlock(variant.password, variant.passphrase);
        }
        expect(isLocked()).toBe(false);
        expect(withMnemonic((m) => m === phrase)).toBe(true);
        expect(getSessionPassphrase() === variant.passphrase).toBe(true);

        // 4. Clean install: wipe all storage. Nothing may survive
        //    that could resurrect the wallet without the backup.
        wipeStorage();
        await expect(
          unlock(variant.password, variant.passphrase),
        ).rejects.toThrow();

        // 5. Restore from the backed-up phrase alone (the backup
        //    the user wrote down), with the recorded passphrase.
        const restoredPhrase = await restoreWallet(
          phrase,
          variant.passphrase,
        );
        expect(restoredPhrase === phrase).toBe(true);
        const restored = await sampleAddresses(
          restoredPhrase,
          variant.passphrase,
        );
        expect(restored).toEqual(original);

        // 6. Re-store on the clean install and reopen once more.
        await createVault(
          restoredPhrase,
          variant.password,
          [],
          variant.passphrase,
        );
        lock();
        await unlock(variant.password, variant.passphrase);
        expect(withMnemonic((m) => m === phrase)).toBe(true);
        const reopened = await sampleAddresses(
          withMnemonic((m) => m),
          getSessionPassphrase(),
        );
        expect(reopened).toEqual(original);
      },
      60_000,
    );
  }

  it(
    'restores every supported chain address after wipe (password and passphrase)',
    async () => {
      const phrase = await createWallet(REHEARSAL_PASSPHRASE);
      const original = await deriveAddresses(phrase, REHEARSAL_PASSPHRASE);
      expect(Object.keys(original)).toHaveLength(SUPPORTED_CHAINS.length);

      await createVault(
        phrase,
        REHEARSAL_PASSWORD,
        [],
        REHEARSAL_PASSPHRASE,
      );
      wipeStorage();

      const restoredPhrase = await restoreWallet(
        phrase,
        REHEARSAL_PASSPHRASE,
      );
      const restored = await deriveAddresses(
        restoredPhrase,
        REHEARSAL_PASSPHRASE,
      );
      expect(restored).toEqual(original);
    },
    60_000,
  );

  it(
    'rejects a wrong recovery phrase',
    async () => {
      const phrase = await createWallet('');
      const words = phrase.split(' ');

      // A word outside the BIP-39 list.
      const badWord = [...words];
      badWord[3] = 'notaword';
      await expect(restoreWallet(badWord.join(' '), '')).rejects.toThrow();
      await expect(
        deriveAddresses(badWord.join(' '), ''),
      ).rejects.toThrow();

      // A truncated phrase (23 of 24 words).
      const truncated = words.slice(0, 23).join(' ');
      await expect(restoreWallet(truncated, '')).rejects.toThrow();

      // Empty input.
      await expect(restoreWallet('', '')).rejects.toThrow();
    },
    60_000,
  );

  it(
    'a wrong passphrase silently derives a different wallet (address check is the gate)',
    async () => {
      const phrase = await createWallet(REHEARSAL_PASSPHRASE);
      const original = await sampleAddresses(phrase, REHEARSAL_PASSPHRASE);

      // BIP-39 has no passphrase check: restore succeeds and returns
      // the same phrase, but every address differs. This is why
      // docs/RECOVERY.md requires comparing restored addresses with
      // the recorded originals before funding.
      const restoredPhrase = await restoreWallet(phrase, 'wrong-passphrase');
      expect(restoredPhrase === phrase).toBe(true);
      const wrong = await sampleAddresses(restoredPhrase, 'wrong-passphrase');
      for (const chain of SAMPLE_CHAINS) {
        expect(wrong[chain]).not.toBe(original[chain]);
      }

      // Omitting the passphrase is equally a different wallet.
      const omitted = await sampleAddresses(phrase, '');
      for (const chain of SAMPLE_CHAINS) {
        expect(omitted[chain]).not.toBe(original[chain]);
      }
    },
    60_000,
  );

  it(
    'vault backup envelope restores after primary loss; passphrase must be re-supplied',
    async () => {
      const phrase = await createWallet(REHEARSAL_PASSPHRASE);
      const original = await sampleAddresses(phrase, REHEARSAL_PASSPHRASE);
      await createVault(
        phrase,
        REHEARSAL_PASSWORD,
        [],
        REHEARSAL_PASSPHRASE,
      );
      writeVaultBackup();
      lock();

      // Lose the primary envelope only; the backup copy survives.
      localStorage.removeItem(VAULT_STORAGE_KEY);
      expect(hasVault()).toBe(false);

      // Wrong password cannot restore from the backup either.
      await expect(restoreVaultFromBackup('wrong-password')).rejects.toThrow();
      expect(hasVault()).toBe(false);

      await restoreVaultFromBackup(REHEARSAL_PASSWORD);
      expect(hasVault()).toBe(true);
      expect(withMnemonic((m) => m === phrase)).toBe(true);
      // The passphrase is never persisted, so the backup restore
      // cannot recover it: the session starts without one and the
      // user must re-enter it (lock + unlock with passphrase).
      expect(getSessionPassphrase() === '').toBe(true);
      lock();
      await unlock(REHEARSAL_PASSWORD, REHEARSAL_PASSPHRASE);
      const restored = await sampleAddresses(
        withMnemonic((m) => m),
        getSessionPassphrase(),
      );
      expect(restored).toEqual(original);
    },
    60_000,
  );
});
