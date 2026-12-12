/**
 * Private-key import shell (optional-four Item 3, 2026-12-12,
 * hands-on Muse, 0 external-model calls). OPTIONAL and
 * config-gated OFF: this module is not imported by the app, the
 * import screen or any other screen, so the live import screen is
 * unchanged and shows no private-key entry. It exists so a builder
 * who decides to offer single-key import can wire a UI onto
 * handling that was designed for it, instead of improvising around
 * a raw key. See the guide optional section
 * (docs/CREATE-THIS-SPEC.md section 33.3) for cost, needs and
 * risks — read the risks before enabling anything.
 *
 * Gate: every entry point refuses unless the master flag
 * `VITE_BAWA_PRIVATE_KEY_IMPORT=1` is set, and sealing additionally
 * requires the caller to pass an explicit acknowledgement that the
 * warnings below were shown and accepted. The shipped build sets
 * no flag, so nothing here can run in the live preview.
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
 *   This module only returns the sealed envelope to its caller; it
 *   writes nothing to storage itself.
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
import { secp256k1 } from '@noble/curves/secp256k1';
import { keccak_256 } from '@noble/hashes/sha3';

/** Master opt-in flag. Anything other than exactly '1' is OFF. */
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
  'The key is stored only encrypted under your vault password, the same protection as your seed phrase. A weak or shared password weakens both.',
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

/** True only when the master flag is exactly '1'. Default OFF. */
export function privateKeyImportFlagOn(): boolean {
  return readEnv(PRIVATE_KEY_IMPORT_FLAG_ENV) === '1';
}

/**
 * Why private-key import cannot run right now, or null when the
 * flag is set. The shipped build always returns a reason — the
 * live import screen therefore has nothing to show.
 */
export function privateKeyImportNotConfiguredReason(): string | null {
  if (!privateKeyImportFlagOn()) {
    return `Private-key import is an optional extra and is switched off — set ${PRIVATE_KEY_IMPORT_FLAG_ENV}=1 only as its guide entry describes, after reading its risks.`;
  }
  return null;
}

/** True when import may be attempted. Never true in the shipped build. */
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
 * Refuses while the flag is OFF, without warning acknowledgement,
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
 * stored or logged. Refuses while the flag is OFF and on a wrong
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
