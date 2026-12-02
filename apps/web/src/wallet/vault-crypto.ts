/**
 * Vault-key crypto leaf (fix-audit-2 Lane E, M-07, 2026-12-02, hands-on
 * Muse, 0 Sol calls).
 *
 * The AES-GCM-256 helpers the vault and the STON.fi HTLC secret store
 * both need live here, in a module that imports nothing from the wallet
 * layer except the shared error catalogue. Before this leaf existed,
 * `vault.ts` imported `clearHtlcSecrets` / `reencryptHtlcSecrets` from
 * `./stonfi-htlc-secrets` while that module imported
 * `encryptWithKey` / `decryptWithKey` / `encryptWithUnlockedKey` /
 * `decryptWithUnlockedKey` back from `./vault` — a real import cycle
 * (`wallet/vault.ts` -> `wallet/stonfi-htlc-secrets.ts` ->
 * `wallet/vault.ts`) that failed `scripts/check-wallet-cycles.mjs`
 * (DA-013 introduced it). The cycle was call-time only and runtime-safe
 * under ESM live bindings, but the gate cannot distinguish a safe cycle
 * from a harmful one, so the cycle is broken here instead of allowlisted:
 * both modules now import the shared helpers from this leaf, and the
 * only remaining edge between them runs one way (`vault.ts` ->
 * `stonfi-htlc-secrets.ts`).
 *
 * This leaf also holds the open vault's key (`unlockedKey`) in memory
 * only — the same holder `vault.ts` used to own, moved here so the
 * `*WithUnlockedKey` helpers need no vault import. The key is NEVER
 * written to storage; `vault.ts` sets it on create/unlock/password
 * change/restore and clears it on lock/delete, exactly as before.
 * `vault.ts` re-exports the four encrypt/decrypt helpers (and
 * `exportUnlockedKeyBytes`) so existing import sites keep working.
 */

import {
  createWalletError,
  WalletErrorCodes,
} from './errors';

/** AES-GCM with a fresh 12-byte IV per value; 256-bit keys. */
export const IV_BYTES = 12;
export const VAULT_CIPHER = 'AES-GCM';
export const VAULT_KEY_BITS = 256;

/**
 * The derived key for the open vault, held in memory only. This is what
 * `isLocked()` reads (via `getUnlockedKey()`). It is NEVER written to
 * storage: the removed auto-unlock mechanism used to persist it, and
 * that is gone (owner order 2026-11-28). Set by createVault, unlock,
 * changePassword and restoreVaultFromBackup; cleared by lock() and
 * deleteVault().
 */
let unlockedKey: CryptoKey | null = null;

/** The open vault's key, or null when the vault is locked. */
export function getUnlockedKey(): CryptoKey | null {
  return unlockedKey;
}

/**
 * Sets (or clears, with null) the open vault's key. Called only by
 * `vault.ts` lifecycle functions.
 */
export function setUnlockedKey(key: CryptoKey | null): void {
  unlockedKey = key;
}

export function toBase64(bytes: Uint8Array): string {
  let binary = '';
  for (const byte of bytes) {
    binary += String.fromCharCode(byte);
  }
  return btoa(binary);
}

export function fromBase64(value: string): Uint8Array {
  const binary = atob(value);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

/**
 * Exports the raw bytes of the open vault's key (32 bytes), or null when
 * the vault is locked or there is no vault. Only the backup-shares flow
 * calls this, while the vault is unlocked and only after the user asks
 * to create shares. The bytes are held in screen state only until the
 * shares are made, then dropped; they are never written to storage or
 * logs. (Export works because the key this module holds is extractable
 * in memory: deriveKey() creates extractable keys. Page JavaScript can
 * already read the mnemonic while the vault is unlocked, so
 * extractability grants no new power.)
 */
export async function exportUnlockedKeyBytes(): Promise<Uint8Array | null> {
  if (unlockedKey === null) {
    return null;
  }
  try {
    const raw = await globalThis.crypto.subtle.exportKey('raw', unlockedKey);
    return new Uint8Array(raw);
  } catch {
    return null;
  }
}

/**
 * DA-013: encrypt small secrets under the open vault's key (AES-GCM-256,
 * the same cipher as the vault envelope, fresh random IV per value).
 * The ciphertext may sit in localStorage — it is opaque without the key,
 * which lives in memory only while the vault is open. lock() drops the
 * key, so a stored secret is undecryptable while locked and readable
 * again on the next unlock. Throws the plain Error 'Vault is not
 * unlocked.' when locked (same throw as withMnemonic); a tampered
 * ciphertext throws VAULT_WRONG_PASSWORD, undecodable base64 throws
 * VAULT_CORRUPTED — the same mapping as the envelope paths.
 */
export async function encryptWithUnlockedKey(
  plaintext: Uint8Array,
): Promise<{ ivB64: string; ciphertextB64: string }> {
  if (unlockedKey === null) {
    throw new Error('Vault is not unlocked.');
  }
  return encryptWithKey(unlockedKey, plaintext);
}

export async function decryptWithUnlockedKey(
  ivB64: string,
  ciphertextB64: string,
): Promise<Uint8Array> {
  if (unlockedKey === null) {
    throw new Error('Vault is not unlocked.');
  }
  return decryptWithKey(unlockedKey, ivB64, ciphertextB64);
}

/**
 * DA-013: the explicit-key forms, for the HTLC store's password-change
 * rotation (changePassword holds both the old and the new key). They
 * take a key the caller already holds, so they grant no new power.
 */
export async function encryptWithKey(
  key: CryptoKey,
  plaintext: Uint8Array,
): Promise<{ ivB64: string; ciphertextB64: string }> {
  const iv = globalThis.crypto.getRandomValues(new Uint8Array(IV_BYTES));
  const ciphertext = await globalThis.crypto.subtle.encrypt(
    { name: VAULT_CIPHER, iv: iv as BufferSource },
    key,
    plaintext as BufferSource,
  );
  return {
    ivB64: toBase64(iv),
    ciphertextB64: toBase64(new Uint8Array(ciphertext)),
  };
}

export async function decryptWithKey(
  key: CryptoKey,
  ivB64: string,
  ciphertextB64: string,
): Promise<Uint8Array> {
  let iv: Uint8Array;
  let ciphertext: Uint8Array;
  try {
    iv = fromBase64(ivB64);
    ciphertext = fromBase64(ciphertextB64);
  } catch {
    throw createWalletError(WalletErrorCodes.VAULT_CORRUPTED);
  }
  // 1A-F07: a malformed IV length — or a ciphertext shorter than the
  // 16-byte GCM tag — is structural corruption, not a wrong password.
  // subtle.decrypt throws OperationError for both, and the catch below
  // used to map every failure to VAULT_WRONG_PASSWORD, so a tampered
  // or truncated stored secret reported "Incorrect password".
  if (iv.length !== IV_BYTES || ciphertext.length < 16) {
    throw createWalletError(WalletErrorCodes.VAULT_CORRUPTED);
  }
  try {
    const plaintext = await globalThis.crypto.subtle.decrypt(
      { name: VAULT_CIPHER, iv: iv as BufferSource },
      key,
      ciphertext as BufferSource,
    );
    return new Uint8Array(plaintext);
  } catch {
    throw createWalletError(WalletErrorCodes.VAULT_WRONG_PASSWORD);
  }
}
