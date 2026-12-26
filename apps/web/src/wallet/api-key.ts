// apps/web/src/wallet/api-key.ts
/**
 * S5 (UI/UX next-phase): one API key per seed phrase.
 *
 * DESIGN (owner spec 2026-12-02): one key per seed phrase — all wallets
 * on one phrase share one key; a wallet created with a new phrase gets a
 * new, different key; no email setup. The key is shown on the Security
 * page with copy, alongside the phrase's xpub, and it is what the S6
 * payment page is generated with.
 *
 * DERIVATION, not storage (the lane decision): the key is derived
 * one-way from the BIP-39 seed with HKDF-SHA256, domain-separated per
 * generation. That gives the owner spec for free — a restored phrase
 * yields the same key, a different phrase yields a different key — and
 * the key can never be reversed into the phrase: HKDF output reveals
 * nothing about its input, and the key is never the phrase, the xpub,
 * or a substring of either. Nothing secret is persisted: the only
 * stored record is a per-phrase { generation, createdAt } pair, keyed
 * by the SHA-256 fingerprint of the seed (a hash, not the seed).
 *
 * ROTATION: Regenerate bumps the stored generation, so the app derives
 * a new key and the old one stops verifying — the recovery path if a
 * key leaks. Verification (the S6 seam) re-derives at the stored
 * generation and compares in constant time.
 *
 * SHOW-ONCE vs PERSISTENT-SHOW (lane decision): persistent, masked by
 * default with eye reveal. The owner said "show the key with copy",
 * and show-once is meaningless for a derived key — it can always be
 * re-derived from the unlocked vault, so hiding it after first view
 * adds no security, only friction when the merchant needs it again
 * for a payment page.
 *
 * SCOPES: none. One key, one job (generate payment pages, S6). There
 * is no server API to enforce scopes, so inventing a scopes system
 * would be fiction. No rate limit is stated either — none exists to
 * enforce.
 *
 * SECRECY: no key value is ever logged, put in a URL, or printed by a
 * test. Tests use test phrases only and assert properties
 * (determinism, distinctness, format, verification), never values.
 * Seed bytes are wiped (fill(0)) as soon as derivation returns.
 */
import { mnemonicToSeedSync } from '@scure/bip39';
import { normalizeMnemonic, normalizePassphrase } from './passphrase';
import { hkdf } from '@noble/hashes/hkdf.js';
import { sha256 } from '@noble/hashes/sha2.js';
import { bytesToHex, utf8ToBytes } from '@noble/hashes/utils.js';

/** Public prefix: every Bawa API key starts with this. */
export const API_KEY_PREFIX = 'bwk_';

/**
 * Domain separation for the derivation. Bumping the version string
 * derives a wholly different key family — the escape hatch if the
 * scheme itself ever needs replacing.
 */
export const API_KEY_DOMAIN = 'bawa/api-key/v1';

/** localStorage record: one { generation, createdAt } per phrase. */
export const API_KEY_RECORDS_KEY = 'bawa-api-key:v1';

/** HKDF output length: 32 bytes, rendered as 43 base64url chars. */
const API_KEY_BYTES = 32;

export interface ApiKeyRecord {
  generation: number;
  /** ISO timestamp of the first derivation (or last regeneration). */
  createdAt: string;
}

export interface ApiKeyIssue extends ApiKeyRecord {
  key: string;
  /** SHA-256 hex of the seed — the record key, never the seed itself. */
  fingerprint: string;
}

const BASE64URL_ALPHABET =
  'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_';

/** Base64url without padding (43 chars for 32 bytes). No Buffer: the browser build must not depend on Node globals. */
export function bytesToBase64Url(bytes: Uint8Array): string {
  let out = '';
  for (let i = 0; i < bytes.length; i += 3) {
    const b0 = bytes[i] ?? 0;
    const b1 = i + 1 < bytes.length ? (bytes[i + 1] ?? 0) : 0;
    const b2 = i + 2 < bytes.length ? (bytes[i + 2] ?? 0) : 0;
    out += BASE64URL_ALPHABET[b0 >> 2];
    out += BASE64URL_ALPHABET[((b0 & 0x03) << 4) | (b1 >> 4)];
    if (i + 1 < bytes.length) {
      out += BASE64URL_ALPHABET[((b1 & 0x0f) << 2) | (b2 >> 6)];
    }
    if (i + 2 < bytes.length) {
      out += BASE64URL_ALPHABET[b2 & 0x3f];
    }
  }
  return out;
}

/**
 * Derive the API key for a seed at a generation. Deterministic: the
 * same seed + generation always yields the same key. Distinct seeds
 * yield distinct keys; bumping the generation yields a new key.
 * One-way: HKDF-SHA256 output cannot be reversed into the seed.
 */
export function deriveApiKey(seed: Uint8Array, generation = 0): string {
  if (!Number.isInteger(generation) || generation < 0) {
    throw new Error('Invalid API key generation.');
  }
  const salt = sha256(utf8ToBytes(API_KEY_DOMAIN));
  const info = utf8ToBytes(`${API_KEY_DOMAIN}/generation:${generation}`);
  const bytes = hkdf(sha256, seed, salt, info, API_KEY_BYTES);
  return `${API_KEY_PREFIX}${bytesToBase64Url(bytes)}`;
}

/** One-way fingerprint of a seed: the storage key for its record. */
export function apiKeyFingerprint(seed: Uint8Array): string {
  return bytesToHex(sha256(seed));
}

/** Masked display: prefix + dots + last 4 chars, so keys stay distinguishable without exposure. */
export function maskApiKey(key: string): string {
  if (key.length < API_KEY_PREFIX.length + 4) return '•'.repeat(8);
  return `${API_KEY_PREFIX}${'•'.repeat(8)}${key.slice(-4)}`;
}

/**
 * Constant-time verification against an explicit generation: the
 * candidate matches iff it is the key derived from this seed at this
 * generation. Lengths are compared first (a length leak is harmless —
 * every real key is the same length).
 */
export function verifyApiKeyAgainstSeed(
  candidate: string,
  seed: Uint8Array,
  generation = 0,
): boolean {
  const expected = deriveApiKey(seed, generation);
  const a = utf8ToBytes(candidate);
  const b = utf8ToBytes(expected);
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= (a[i] ?? 0) ^ (b[i] ?? 0);
  }
  return diff === 0;
}

// --- Generation records (localStorage, public metadata only) ---

// Iter27: no in-memory fallback for writes. A rotation that cannot
// persist must refuse, not claim the old key is dead while a reload
// resurrects it. memoryRecords stays empty and read-only legacy.
const memoryRecords: Record<string, ApiKeyRecord> = {};

// Iter46: records were trusted by type only — generation any
// non-negative integer, createdAt any string, and the map
// unbounded in keys with every write re-persisting the whole
// crafted map. Only well-formed records survive a read: a
// SHA-256 hex fingerprint key, a sane generation, and a
// bounded parseable creation date.
const MAX_API_KEY_GENERATION = 1_000_000;
const MAX_API_KEY_RECORDS = 256;

function isValidApiKeyRecord(value: unknown): value is ApiKeyRecord {
  if (value === null || typeof value !== 'object' || Array.isArray(value)) {
    return false;
  }
  const record = value as Record<string, unknown>;
  if (
    typeof record.generation !== 'number' ||
    !Number.isSafeInteger(record.generation) ||
    record.generation < 0 ||
    record.generation > MAX_API_KEY_GENERATION
  ) {
    return false;
  }
  if (typeof record.createdAt !== 'string' || record.createdAt.length > 64) {
    return false;
  }
  const createdMs = Date.parse(record.createdAt);
  return (
    Number.isFinite(createdMs) &&
    createdMs > 0 &&
    createdMs <= Date.now() + 24 * 60 * 60 * 1000
  );
}

function readAllRecords(): Record<string, ApiKeyRecord> {
  try {
    const raw = globalThis.localStorage?.getItem(API_KEY_RECORDS_KEY);
    if (raw === null || raw === undefined || raw.length > 262_144) {
      return { ...memoryRecords };
    }
    const parsed: unknown = JSON.parse(raw);
    if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) {
      return { ...memoryRecords };
    }
    const out: Record<string, ApiKeyRecord> = {};
    for (const [fingerprint, record] of Object.entries(
      parsed as Record<string, unknown>,
    ).slice(0, 10_000)) {
      if (!/^[0-9a-f]{64}$/.test(fingerprint)) continue;
      if (!isValidApiKeyRecord(record)) continue;
      out[fingerprint] = {
        generation: record.generation,
        createdAt: record.createdAt,
      };
      if (Object.keys(out).length >= MAX_API_KEY_RECORDS) break;
    }
    return { ...out, ...memoryRecords };
  } catch {
    return { ...memoryRecords };
  }
}

function writeAllRecords(records: Record<string, ApiKeyRecord>): boolean {
  try {
    if (globalThis.localStorage === undefined) return false;
    globalThis.localStorage.setItem(
      API_KEY_RECORDS_KEY,
      JSON.stringify(records),
    );
    return true;
  } catch {
    return false;
  }
}

export function readApiKeyRecord(fingerprint: string): ApiKeyRecord | null {
  const record = readAllRecords()[fingerprint];
  return record === undefined ? null : record;
}

export function writeApiKeyRecord(
  fingerprint: string,
  record: ApiKeyRecord,
): boolean {
  const records = readAllRecords();
  records[fingerprint] = record;
  return writeAllRecords(records);
}

/**
 * Issue (first derive) the key for a seed: generation 0, created now,
 * recorded so a later call returns the same key and date.
 */
export function issueApiKeyForSeed(seed: Uint8Array): ApiKeyIssue {
  const fingerprint = apiKeyFingerprint(seed);
  const existing = readApiKeyRecord(fingerprint);
  const record: ApiKeyRecord =
    existing ?? { generation: 0, createdAt: new Date().toISOString() };
  if (existing === null && !writeApiKeyRecord(fingerprint, record)) {
    throw new Error(
      'API key not saved — storage is full or blocked on this device.',
    );
  }
  return {
    ...record,
    key: deriveApiKey(seed, record.generation),
    fingerprint,
  };
}

/** Rotate the key for a seed: bump the generation, stamp a new date. The old key stops verifying. */
export function regenerateApiKeyForSeed(seed: Uint8Array): ApiKeyIssue {
  const fingerprint = apiKeyFingerprint(seed);
  const existing = readApiKeyRecord(fingerprint);
  const record: ApiKeyRecord = {
    generation: (existing?.generation ?? 0) + 1,
    createdAt: new Date().toISOString(),
  };
  if (!writeApiKeyRecord(fingerprint, record)) {
    throw new Error(
      'New key not saved — storage is full or blocked on this device. Your current key still works.',
    );
  }
  return {
    ...record,
    key: deriveApiKey(seed, record.generation),
    fingerprint,
  };
}

/**
 * S6 seam — verify a candidate key against a seed at the generation
 * currently stored for that seed. A key from an older generation does
 * not verify after regeneration. L-21: a key for a seed with NO stored
 * record does NOT verify — the old generation-0 default let a
 * revoked (pre-regeneration) key verify again after the record was
 * lost (storage cleared, fresh device), because the derivation itself
 * is deterministic. Fail closed: the record is created by
 * issueApiKeyForSeed when the key is first shown (Security page,
 * payment-create), so a never-issued key has nothing to verify
 * against; after storage loss the merchant re-issues and the current
 * key verifies again.
 */
export function verifyApiKey(candidate: string, seed: Uint8Array): boolean {
  const record = readApiKeyRecord(apiKeyFingerprint(seed));
  if (record === null) return false;
  return verifyApiKeyAgainstSeed(candidate, seed, record.generation);
}

// --- Vault bridging (the mnemonic never leaves the vault closure) ---

/**
 * Derive the vault phrase's key. The vault must be unlocked; the
 * mnemonic is borrowed inside the vault closure and the seed bytes
 * are wiped before this returns. The vault module is imported lazily
 * so unit tests of the pure functions above never load the vault (or
 * the WASM core behind it).
 */
export async function deriveApiKeyForVault(): Promise<ApiKeyIssue> {
  const vault = await import('./vault');
  return vault.withMnemonicAsync(async (mnemonic) => {
    const seed = mnemonicToSeedSync(normalizeMnemonic(mnemonic), normalizePassphrase(vault.getSessionPassphrase()));
    try {
      return issueApiKeyForSeed(seed);
    } finally {
      seed.fill(0);
    }
  });
}

/** Regenerate the vault phrase's key (revokes the old one). See deriveApiKeyForVault for the borrowing rules. */
export async function regenerateApiKeyForVault(): Promise<ApiKeyIssue> {
  const vault = await import('./vault');
  return vault.withMnemonicAsync(async (mnemonic) => {
    const seed = mnemonicToSeedSync(normalizeMnemonic(mnemonic), normalizePassphrase(vault.getSessionPassphrase()));
    try {
      return regenerateApiKeyForSeed(seed);
    } finally {
      seed.fill(0);
    }
  });
}

/**
 * S6 seam — verify a candidate key against the vault phrase, without
 * exposing the key or the phrase. Throws when the vault is locked.
 */
export async function verifyApiKeyForVault(candidate: string): Promise<boolean> {
  const vault = await import('./vault');
  return vault.withMnemonicAsync(async (mnemonic) => {
    const seed = mnemonicToSeedSync(normalizeMnemonic(mnemonic), normalizePassphrase(vault.getSessionPassphrase()));
    try {
      return verifyApiKey(candidate, seed);
    } finally {
      seed.fill(0);
    }
  });
}
