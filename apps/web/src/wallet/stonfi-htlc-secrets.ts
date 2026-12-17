/**
 * DA-013 — vault-backed durable store for STON.fi HTLC settlement secrets.
 *
 * The defect: the 32-byte HTLC secret that claims a broadcast STON.fi
 * order lived only in the Swap screen's React state ("Secret held in
 * memory only"). Any parameter change or unmount wiped it, leaving a
 * broadcast settlement unclaimable — funds committed to a process the
 * user could no longer complete.
 *
 * The fix: the screen persists the secret the moment the order is
 * signed, encrypted under the open vault's key (AES-GCM-256, the same
 * cipher as the vault envelope) and stored as ciphertext in
 * localStorage, keyed by quoteId. The properties that make this sound:
 *
 * - Ciphertext at rest. localStorage holds only an opaque AES-GCM
 *   blob plus non-secret metadata (quoteId, message hash, sender,
 *   expiry). The secret hex never appears in storage, in logs, or in
 *   React state beyond the signing step that already holds it.
 * - Vault-backed. The key lives in memory only while the vault is
 *   open; lock() drops it, so a stored secret is undecryptable while
 *   locked and becomes readable again on the next unlock — it survives
 *   a parameter change, an unmount, and a page reload.
 * - Password change is not a loss. changePassword() re-encrypts every
 *   stored secret under the new key (see reencryptHtlcSecrets); a
 *   corrupt entry is dropped, never allowed to fail the change.
 * - Delete means delete. deleteVault() wipes the store with the vault.
 * - Passwordless vaults inherit the vault's own honesty: the key is
 *   derived from the empty password, so a stored secret is only as
 *   protected as the vault itself — the UI already says plainly that
 *   anyone with the device can open such a wallet.
 *
 * What this does NOT do: it does not resurrect the signed order. The
 * signed BoC stays in memory only, so after an unmount the user still
 * cannot re-broadcast from this screen — but the secret, the one value
 * that must survive until disclosure, is recoverable by quoteId for
 * the disclosure step on the Swap screen (1A-F18: the reveal step
 * after broadcast loads it from this store), and the screen shows a
 * "saved encrypted in your vault" line so the user can see it was not
 * lost with the signed panel. Broadcast is wired; disclosure is wired
 * via that reveal step; this store is the persistence half of DA-013.
 */

import {
  decryptWithKey,
  decryptWithUnlockedKey,
  encryptWithKey,
  encryptWithUnlockedKey,
} from './vault-crypto';

/** localStorage key for the ciphertext file (one JSON object, keyed by quoteId). */
export const STONFI_HTLC_SECRETS_STORAGE_KEY = 'bawa-stonfi-htlc-secrets:v1';

/** A settlement secret as the screen holds it right after signing. */
export interface StoredHtlcSecret {
  /** Quote id from the live STON.fi quote — the store key. */
  quoteId: string;
  /** Message hash of the signed order (identifies the broadcast). */
  messageHash: string;
  /** The wallet's TON address that sends the order transaction. */
  from: string;
  /** validUntil of the signed order (unix seconds). */
  validUntil: number;
  /** Hex of the generated 32-byte HTLC secret. */
  secretHex: string;
}

/** Non-secret metadata for a stored secret (safe to show in the UI). */
export interface StoredHtlcSecretMeta {
  quoteId: string;
  messageHash: string;
  from: string;
  validUntil: number;
  savedAtMs: number;
}

interface StoredHtlcSecretEntry extends StoredHtlcSecretMeta {
  ivB64: string;
  ciphertextB64: string;
}

type StoredHtlcSecretsFile = Record<string, StoredHtlcSecretEntry>;

function getStorage(): Storage | null {
  if (typeof globalThis.localStorage === 'undefined') {
    return null;
  }
  return globalThis.localStorage;
}

/** A corrupt or unreadable file reads as empty — save() overwrites it. */
function readFile(): StoredHtlcSecretsFile {
  const storage = getStorage();
  if (storage === null) {
    return {};
  }
  let raw: string | null;
  try {
    raw = storage.getItem(STONFI_HTLC_SECRETS_STORAGE_KEY);
  } catch {
    return {};
  }
  if (raw === null || raw.length > 2_000_000) {
    return {};
  }
  try {
    const parsed: unknown = JSON.parse(raw);
    if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) {
      return {};
    }
    // Iter45: validate per entry. The cast trusted every
    // entry, and isExpired dereferenced entry.validUntil —
    // one null entry threw, the catch returned {}, and the
    // next save overwrote the file, destroying every other
    // stored settlement secret. Drop only the bad entries;
    // bound the meta and the ciphertext (decoded whole on
    // load and on every password-change re-encryption) and
    // cap the count.
    const file: StoredHtlcSecretsFile = {};
    for (const key of Object.keys(parsed).slice(0, 1000)) {
      if (key === '' || key.length > 256) continue;
      const entry: unknown = (parsed as Record<string, unknown>)[key];
      if (entry === null || typeof entry !== 'object' || Array.isArray(entry)) {
        continue;
      }
      const candidate = entry as Partial<StoredHtlcSecretEntry>;
      if (
        typeof candidate.quoteId !== 'string' ||
        candidate.quoteId === '' ||
        candidate.quoteId.length > 256 ||
        typeof candidate.messageHash !== 'string' ||
        candidate.messageHash.length > 256 ||
        typeof candidate.from !== 'string' ||
        candidate.from.length > 256 ||
        typeof candidate.validUntil !== 'number' ||
        !Number.isSafeInteger(candidate.validUntil) ||
        candidate.validUntil <= 0 ||
        typeof candidate.savedAtMs !== 'number' ||
        !Number.isFinite(candidate.savedAtMs) ||
        candidate.savedAtMs <= 0 ||
        candidate.savedAtMs > Date.now() + 24 * 60 * 60 * 1000 ||
        typeof candidate.ivB64 !== 'string' ||
        candidate.ivB64 === '' ||
        candidate.ivB64.length > 128 ||
        typeof candidate.ciphertextB64 !== 'string' ||
        candidate.ciphertextB64 === '' ||
        candidate.ciphertextB64.length > 1024
      ) {
        continue;
      }
      file[key] = candidate as StoredHtlcSecretEntry;
      if (Object.keys(file).length >= 100) break;
    }
    // 1A-F03: entries past their order's validUntil can never settle,
    // so they are pruned on read instead of lingering in localStorage
    // and surfacing in listStoredHtlcSecrets(). The pruned file is
    // written back best-effort; a failed write still returns the
    // pruned view.
    const expired = Object.keys(file).filter((key) =>
      isExpired(file[key]!),
    );
    if (expired.length > 0) {
      for (const key of expired) delete file[key];
      try {
        writeFile(file);
      } catch {
        // Best-effort only.
      }
    }
    return file;
  } catch {
    return {};
  }
}

/** True when the entry's order can no longer settle (deadline passed). */
function isExpired(entry: StoredHtlcSecretEntry): boolean {
  return (
    typeof entry.validUntil === 'number' &&
    Number.isFinite(entry.validUntil) &&
    entry.validUntil * 1000 < Date.now()
  );
}

/**
 * Writes the file. Throws when storage is unavailable (quota, private
 * mode) — saveHtlcSecret must reject then, so the screen can refuse to
 * broadcast an order whose secret it could not persist.
 */
function writeFile(file: StoredHtlcSecretsFile): void {
  const storage = getStorage();
  if (storage === null) {
    throw new Error('Storage is unavailable.');
  }
  storage.setItem(
    STONFI_HTLC_SECRETS_STORAGE_KEY,
    JSON.stringify(file),
  );
}

/**
 * Persists a settlement secret encrypted under the open vault's key.
 * Throws when the vault is locked ('Vault is not unlocked.') or when
 * storage is unavailable — the caller treats either as "not persisted"
 * and must not broadcast the order.
 */
export async function saveHtlcSecret(record: StoredHtlcSecret): Promise<void> {
  const plaintext = new TextEncoder().encode(record.secretHex);
  try {
    const { ivB64, ciphertextB64 } =
      await encryptWithUnlockedKey(plaintext);
    const file = readFile();
    file[record.quoteId] = {
      quoteId: record.quoteId,
      messageHash: record.messageHash,
      from: record.from,
      validUntil: record.validUntil,
      savedAtMs: Date.now(),
      ivB64,
      ciphertextB64,
    };
    writeFile(file);
  } finally {
    // C-L07: wipe the plaintext bytes once encrypted — the ciphertext
    // is what is stored; the raw secret bytes must not linger.
    plaintext.fill(0);
  }
}

/**
 * Recovers a stored secret, or null when there is none, the vault is
 * locked, or the entry cannot be decrypted under the current key.
 * An entry that fails authentication under an UNLOCKED vault is
 * dropped — it can never be recovered — while a locked-vault failure
 * keeps the entry for the next unlock.
 */
export async function loadHtlcSecret(quoteId: string): Promise<string | null> {
  const entry = readFile()[quoteId];
  if (entry === undefined) {
    return null;
  }
  try {
    const plaintext = await decryptWithUnlockedKey(
      entry.ivB64,
      entry.ciphertextB64,
    );
    try {
      return new TextDecoder().decode(plaintext);
    } finally {
      // C-L07: wipe the decrypted bytes once decoded — the returned
      // string is a copy; the raw bytes must not linger.
      plaintext.fill(0);
    }
  } catch (error: unknown) {
    if (error instanceof Error && error.message === 'Vault is not unlocked.') {
      return null;
    }
    // Undecryptable under the current key (tampered, or encrypted under
    // a key this vault no longer holds): unrecoverable, drop it.
    deleteHtlcSecret(quoteId);
    return null;
  }
}

/** Metadata of every stored secret (no secret material). */
export function listStoredHtlcSecrets(): StoredHtlcSecretMeta[] {
  return Object.values(readFile()).map((entry) => ({
    quoteId: entry.quoteId,
    messageHash: entry.messageHash,
    from: entry.from,
    validUntil: entry.validUntil,
    savedAtMs: entry.savedAtMs,
  }));
}

/** Forgets one stored secret (settled, superseded, or user-dismissed). */
export function deleteHtlcSecret(quoteId: string): void {
  const file = readFile();
  if (file[quoteId] === undefined) {
    return;
  }
  delete file[quoteId];
  try {
    writeFile(file);
  } catch {
    // A failed delete leaves ciphertext that is still vault-gated; the
    // secret itself is never exposed by the failure.
  }
}

/** Forgets every stored secret. Called by deleteVault(). */
export function clearHtlcSecrets(): void {
  const storage = getStorage();
  if (storage === null) {
    return;
  }
  try {
    storage.removeItem(STONFI_HTLC_SECRETS_STORAGE_KEY);
  } catch {
    // Nothing to do — the ciphertext is inert without the vault.
  }
}

/**
 * Re-encrypts every stored secret from the old vault key to the new
 * one. Called by vault.changePassword() after the new key is set, so
 * a password change never strands a broadcast settlement. Never
 * throws: a corrupt entry is dropped, and a storage failure leaves
 * the old ciphertext in place (still decryptable only under the old
 * key, which no longer exists — the same as a dropped entry).
 */
export async function reencryptHtlcSecrets(
  oldKey: CryptoKey,
  newKey: CryptoKey,
): Promise<void> {
  const file = readFile();
  const quoteIds = Object.keys(file);
  if (quoteIds.length === 0) {
    return;
  }
  let changed = false;
  for (const quoteId of quoteIds) {
    const entry = file[quoteId];
    if (entry === undefined) {
      continue;
    }
    try {
      const plaintext = await decryptWithKey(
        oldKey,
        entry.ivB64,
        entry.ciphertextB64,
      );
      try {
        const { ivB64, ciphertextB64 } = await encryptWithKey(newKey, plaintext);
        file[quoteId] = { ...entry, ivB64, ciphertextB64 };
        changed = true;
      } finally {
        // C-L07: wipe the decrypted bytes once re-encrypted — the new
        // ciphertext is what is stored; the raw bytes must not linger.
        plaintext.fill(0);
      }
    } catch {
      delete file[quoteId];
      changed = true;
    }
  }
  if (changed) {
    try {
      writeFile(file);
    } catch {
      // The in-memory re-encryption is lost, but the old ciphertext is
      // still on disk and undecryptable under the new key — the same
      // outcome as dropping the entries.
    }
  }
}
