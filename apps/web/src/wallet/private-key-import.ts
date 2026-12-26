/**
 * Private-key import (optional-four Item 3 shell 2026-12-12;
 * enabled live 2026-12-13 on the owner's order, enable-all Batch 2,
 * hands-on Muse, 0 external-model calls). The import screen's
 * Private key mode wires a UI onto handling designed for a raw key,
 * instead of improvising around one. See docs/DECISIONS.md for the
 * enablement record and its honest limits.
 *
 * Gate: enabled by default; `VITE_BAWA_PRIVATE_KEY_IMPORT=0` is a
 * kill switch that makes every entry point refuse. Sealing
 * additionally requires the caller to pass an explicit
 * acknowledgement that the warnings below were shown and accepted.
 *
 * Sending from an imported key is wired (Batch 3, 2026-12-13):
 * wallet/private-key-send.ts signs native and ERC-20 transfers
 * offline on EVM chains, behind the same review intent and
 * post-sign verification as the phrase wallet, and the
 * send-from-imported-key screen broadcasts through the existing
 * guarded paths. The envelope opens only for one signing
 * operation (withImportedPrivateKey below).
 *
 * Handling rules, enforced by construction:
 * - Memory only. The plaintext key exists as bytes inside this
 *   module's call frame, is zeroed after use, and is never held in
 *   React state, refs, localStorage or logs. There is no console
 *   call in this module and error messages never echo key material.
 * - Same vault envelope. A sealed key is encrypted with the vault's
 *   own parameters — AES-GCM-256 under PBKDF2(password, salt,
 *   600,000 iterations, SHA-256), 16-byte salt, 12-byte IV — the
 *   envelope in wallet/vault.ts, so an imported key at rest is
 *   exactly as protected as the seed phrase, no weaker side format.
 *   Only the sealed envelope is stored (localStorage list below);
 *   plaintext is never persisted.
 * - No phrase, no recovery. An imported key has no seed phrase:
 *   Bawa cannot show backup words for it, Shamir shares do not
 *   cover it, and losing the password (or the original key) loses
 *   the funds. The warnings say so and sealing refuses without
 *   acknowledgement.
 * - Honest chain scope. Only EVM (secp256k1) keys are supported:
 *   one key, one address, valid on every EVM chain. Solana, TON,
 *   Bitcoin and every other family are refused by name rather than
 *   guessed at — their key formats and derivation differ, and a
 *   half-supported import that shows a wrong address is worse than
 *   no import.
 *
 * Tests use disposable keys only (the well-known secp256k1 test
 * scalar 1 and generated throwaway bytes). No real key was used
 * to build or verify this shell.
 */
import { secp256k1 } from '@noble/curves/secp256k1.js';
import { keccak_256 } from '@noble/hashes/sha3.js';

/** Kill-switch flag. Exactly '0' disables; anything else is ON. */
export const PRIVATE_KEY_IMPORT_FLAG_ENV = 'VITE_BAWA_PRIVATE_KEY_IMPORT';

/** Vault envelope parameters, mirrored from wallet/vault.ts. */
export const PRIVATE_KEY_PBKDF2_ITERATIONS = 600_000;
const SALT_BYTES = 16;
const IV_BYTES = 12;
const VAULT_CIPHER = 'AES-GCM';
const VAULT_KEY_BITS = 256;

/**
 * Warnings a UI must show verbatim in substance before sealing.
 * Sealing refuses unless the caller acknowledges them, so a UI
 * cannot quietly skip the scary part.
 */
export const PRIVATE_KEY_IMPORT_WARNINGS: readonly string[] = [
  'A private key controls one address on EVM chains only. It is not a seed phrase and does not back up any other account.',
  'There are no backup words for an imported key. If you lose the key and this device, the funds are gone — Bawa cannot recover them.',
  'Anyone who has seen this key can take the funds at any time, even after import. Only import a key nobody else has ever seen, and consider moving funds to a fresh wallet instead.',
  'Never paste a private key into a page that asked for it unexpectedly. Bawa will never ask for your key outside this import screen.',
  'The key is stored only encrypted under the password you set here, the same protection as your seed phrase. A weak or shared password weakens both.',
  'You can send from this key on EVM chains. Each send asks for the password set here and shows a review before anything is signed.',
];

/** Chain families this shell honestly supports, and refuses. */
export const PRIVATE_KEY_IMPORT_SUPPORTED = ['evm'] as const;
export const PRIVATE_KEY_IMPORT_REFUSED: readonly string[] = [
  'solana',
  'ton',
  'bitcoin',
  'tron',
  'cosmos',
  'starknet',
];

export type PrivateKeyImportFamily = (typeof PRIVATE_KEY_IMPORT_SUPPORTED)[number];

/** Sealed imported key: vault-envelope shape, ciphertext only. */
export interface SealedPrivateKey {
  version: 1;
  kind: 'private-key-import';
  family: PrivateKeyImportFamily;
  /** Checksummed EVM address the key controls (public, safe to show). */
  address: string;
  kdf: {
    name: 'PBKDF2';
    hash: 'SHA-256';
    iterations: number;
    saltB64: string;
  };
  ivB64: string;
  ciphertextB64: string;
  hasPassword: boolean;
}

export type PrivateKeyImportResult =
  | { status: 'ok'; sealed: SealedPrivateKey }
  | { status: 'unavailable'; reason: string }
  | { status: 'error'; reason: string };

/** Build-time env reader — the buy-provider pattern: trimmed, empty = unset. */
function readEnv(name: string): string | null {
  const value = (import.meta.env as Record<string, unknown>)[name];
  if (typeof value !== 'string') return null;
  const trimmed = value.trim();
  return trimmed === '' ? null : trimmed;
}

/** True unless the kill switch is exactly '0'. Default ON. */
export function privateKeyImportFlagOn(): boolean {
  return readEnv(PRIVATE_KEY_IMPORT_FLAG_ENV) !== '0';
}

/**
 * Why private-key import cannot run right now, or null when it may.
 * Only the kill switch produces a reason.
 */
export function privateKeyImportNotConfiguredReason(): string | null {
  if (!privateKeyImportFlagOn()) {
    return `Private-key import is switched off in this build (${PRIVATE_KEY_IMPORT_FLAG_ENV}=0).`;
  }
  return null;
}

/** True when import may be attempted. */
export function privateKeyImportEnabled(): boolean {
  return privateKeyImportNotConfiguredReason() === null;
}

const SECP256K1_ORDER =
  0xfffffffffffffffffffffffffffffffebaaedce6af48a03bbfd25e8cd0364141n;

/**
 * Parse an EVM private key (64 hex chars, optional 0x) into bytes.
 * Returns null for anything else — wrong length, non-hex, zero, or
 * at/above the curve order. The input string is never echoed back.
 */
export function parseEvmPrivateKey(input: unknown): Uint8Array | null {
  if (typeof input !== 'string') return null;
  const hex = input.trim().replace(/^0[xX]/, '');
  if (!/^[0-9a-fA-F]{64}$/.test(hex)) return null;
  const bytes = new Uint8Array(32);
  for (let i = 0; i < 32; i += 1) {
    bytes[i] = Number.parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  }
  const scalar = BigInt(`0x${hex.toLowerCase()}`);
  if (scalar === 0n || scalar >= SECP256K1_ORDER) {
    bytes.fill(0);
    return null;
  }
  return bytes;
}

/** EIP-55 checksummed address for a parsed key. Public information. */
export function evmAddressForPrivateKey(keyBytes: Uint8Array): string {
  const publicKey = secp256k1.getPublicKey(keyBytes, false).slice(1);
  const hash = keccak_256(publicKey);
  const addressHex = Array.from(hash.slice(12), (b) =>
    b.toString(16).padStart(2, '0'),
  ).join('');
  const hashHex = Array.from(keccak_256(new TextEncoder().encode(addressHex)), (b) =>
    b.toString(16).padStart(2, '0'),
  ).join('');
  let checksummed = '0x';
  for (let i = 0; i < addressHex.length; i += 1) {
    const char = addressHex[i] as string;
    checksummed +=
      Number.parseInt(hashHex[i] as string, 16) >= 8
        ? char.toUpperCase()
        : char;
  }
  return checksummed;
}

function toBase64(bytes: Uint8Array): string {
  let binary = '';
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary);
}

function fromBase64(value: string): Uint8Array {
  const binary = atob(value);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

async function deriveEnvelopeKey(
  password: string,
  salt: Uint8Array,
  iterations: number,
): Promise<CryptoKey> {
  const material = await globalThis.crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(password) as BufferSource,
    'PBKDF2',
    false,
    ['deriveKey'],
  );
  return globalThis.crypto.subtle.deriveKey(
    {
      name: 'PBKDF2',
      hash: 'SHA-256',
      salt: salt as BufferSource,
      iterations,
    },
    material,
    { name: VAULT_CIPHER, length: VAULT_KEY_BITS },
    false,
    ['encrypt', 'decrypt'],
  );
}

/**
 * Validate and seal one EVM private key under the vault envelope.
 * Refuses while the kill switch is set, without warning acknowledgement,
 * for unsupported families, and for malformed keys. The plaintext
 * bytes are zeroed before returning on every path; the caller
 * receives ciphertext only and decides where (if anywhere) to
 * store it. Nothing is persisted or logged here.
 */
export async function sealImportedPrivateKey(options: {
  family: string;
  privateKey: string;
  password: string;
  warningsAcknowledged: boolean;
}): Promise<PrivateKeyImportResult> {
  const reason = privateKeyImportNotConfiguredReason();
  if (reason !== null) return { status: 'unavailable', reason };
  if (options.family !== 'evm') {
    return {
      status: 'error',
      reason: `Private-key import supports EVM keys only. ${options.family} keys are not supported and are refused rather than guessed at.`,
    };
  }
  if (!options.warningsAcknowledged) {
    return {
      status: 'error',
      reason:
        'The private-key warnings must be shown and acknowledged before import.',
    };
  }
  const keyBytes = parseEvmPrivateKey(options.privateKey);
  if (keyBytes === null) {
    return {
      status: 'error',
      reason:
        'That is not a valid EVM private key (64 hex characters). Check it and try again.',
    };
  }
  try {
    const address = evmAddressForPrivateKey(keyBytes);
    const salt = globalThis.crypto.getRandomValues(new Uint8Array(SALT_BYTES));
    const iv = globalThis.crypto.getRandomValues(new Uint8Array(IV_BYTES));
    const envelopeKey = await deriveEnvelopeKey(
      options.password,
      salt,
      PRIVATE_KEY_PBKDF2_ITERATIONS,
    );
    const ciphertext = await globalThis.crypto.subtle.encrypt(
      { name: VAULT_CIPHER, iv: iv as BufferSource },
      envelopeKey,
      keyBytes as BufferSource,
    );
    return {
      status: 'ok',
      sealed: {
        version: 1,
        kind: 'private-key-import',
        family: 'evm',
        address,
        kdf: {
          name: 'PBKDF2',
          hash: 'SHA-256',
          iterations: PRIVATE_KEY_PBKDF2_ITERATIONS,
          saltB64: toBase64(salt),
        },
        ivB64: toBase64(iv),
        ciphertextB64: toBase64(new Uint8Array(ciphertext)),
        hasPassword: options.password !== '',
      },
    };
  } finally {
    keyBytes.fill(0);
  }
}

/**
 * Open a sealed imported key for one signing operation. The
 * plaintext bytes are passed to `use` and zeroed immediately
 * afterwards, whatever `use` does; they are never returned,
 * stored or logged. Refuses while the kill switch is set and on a wrong
 * password (AES-GCM authentication failure), without echoing any
 * key material in the error.
 */
export async function withImportedPrivateKey<T>(
  sealed: SealedPrivateKey,
  password: string,
  use: (keyBytes: Uint8Array) => T | Promise<T>,
): Promise<T> {
  const reason = privateKeyImportNotConfiguredReason();
  if (reason !== null) throw new Error(reason);
  if (
    sealed.version !== 1 ||
    sealed.kind !== 'private-key-import' ||
    sealed.family !== 'evm' ||
    sealed.kdf.iterations < 100_000 ||
    sealed.kdf.iterations > 2_000_000
  ) {
    throw new Error('That sealed private key is not readable.');
  }
  const envelopeKey = await deriveEnvelopeKey(
    password,
    fromBase64(sealed.kdf.saltB64),
    sealed.kdf.iterations,
  );
  let keyBytes: Uint8Array;
  try {
    const plaintext = await globalThis.crypto.subtle.decrypt(
      { name: VAULT_CIPHER, iv: fromBase64(sealed.ivB64) as BufferSource },
      envelopeKey,
      fromBase64(sealed.ciphertextB64) as BufferSource,
    );
    keyBytes = new Uint8Array(plaintext);
  } catch {
    throw new Error('Incorrect password for that imported key.');
  }
  try {
    return await use(keyBytes);
  } finally {
    keyBytes.fill(0);
  }
}

// ---------------------------------------------------------------------------
// Sealed-envelope storage. Only ciphertext envelopes are persisted, in
// one localStorage list; plaintext never reaches storage. Reads are
// shape-checked row by row — a malformed row is dropped, never
// guessed at, and a malformed list reads as empty rather than
// throwing into the import screen.
// ---------------------------------------------------------------------------

export const IMPORTED_KEYS_STORAGE_KEY = 'bawa-imported-keys:v1';

function isSealedPrivateKey(value: unknown): value is SealedPrivateKey {
  if (typeof value !== 'object' || value === null) return false;
  const row = value as Record<string, unknown>;
  const kdf = row.kdf as Record<string, unknown> | null;
  return (
    row.version === 1 &&
    row.kind === 'private-key-import' &&
    row.family === 'evm' &&
    typeof row.address === 'string' &&
    /^0x[0-9a-fA-F]{40}$/.test(row.address) &&
    typeof kdf === 'object' &&
    kdf !== null &&
    kdf.name === 'PBKDF2' &&
    kdf.hash === 'SHA-256' &&
    typeof kdf.iterations === 'number' &&
    // Iter44: same envelope bounds as the vault — salt, IV
    // and ciphertext were unbounded base64 decoded whole on
    // every open attempt.
    typeof kdf.saltB64 === 'string' &&
    kdf.saltB64.length <= 128 &&
    typeof row.ivB64 === 'string' &&
    row.ivB64.length <= 128 &&
    typeof row.ciphertextB64 === 'string' &&
    row.ciphertextB64.length <= 8192 &&
    typeof row.hasPassword === 'boolean'
  );
}

/** Every stored sealed imported key. Empty when none or unreadable. */
export function listImportedPrivateKeys(): SealedPrivateKey[] {
  try {
    const raw = globalThis.localStorage?.getItem(IMPORTED_KEYS_STORAGE_KEY);
    if (!raw || raw.length > 524_288) return [];
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    // Iter44: the stored list was unbounded and duplicate
    // addresses could read back although storing refuses a
    // duplicate. Refuse an absurd array, dedupe by address
    // (first wins) and cap the list.
    if (parsed.length > 10_000) return [];
    const seen = new Set<string>();
    return parsed
      .filter(isSealedPrivateKey)
      .filter((row) => {
        const key = row.address.toLowerCase();
        if (seen.has(key)) return false;
        seen.add(key);
        return true;
      })
      .slice(0, 100);
  } catch {
    return [];
  }
}

/**
 * Store one sealed envelope. Refuses a duplicate address (the same
 * key imported twice) instead of silently keeping two copies.
 */
export function storeImportedPrivateKey(
  sealed: SealedPrivateKey,
): { status: 'ok' } | { status: 'error'; reason: string } {
  const existing = listImportedPrivateKeys();
  if (
    existing.some(
      (row) => row.address.toLowerCase() === sealed.address.toLowerCase(),
    )
  ) {
    return {
      status: 'error',
      reason: 'That key is already imported. Nothing changed.',
    };
  }
  try {
    globalThis.localStorage?.setItem(
      IMPORTED_KEYS_STORAGE_KEY,
      JSON.stringify([...existing, sealed]),
    );
  } catch {
    return {
      status: 'error',
      reason: 'The imported key could not be stored on this device.',
    };
  }
  return { status: 'ok' };
}

/** Remove the sealed envelope for one address. True when one went. */
export function removeImportedPrivateKey(address: string): boolean {
  const existing = listImportedPrivateKeys();
  const kept = existing.filter(
    (row) => row.address.toLowerCase() !== address.toLowerCase(),
  );
  if (kept.length === existing.length) return false;
  try {
    globalThis.localStorage?.setItem(
      IMPORTED_KEYS_STORAGE_KEY,
      JSON.stringify(kept),
    );
  } catch {
    return false;
  }
  return true;
}
