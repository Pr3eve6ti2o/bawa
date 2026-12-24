// apps/web/src/wallet/payment-link-signing.ts
/**
 * Signed payment links (deep programme preview, 2026-12-24).
 *
 * A /pay link is plain query text: anyone holding it can rewrite
 * amount, recipient, merchant name, expiry, creation time and
 * return URL, and the payer page renders the rewritten invoice.
 * This module adds integrity: the merchant wallet signs the
 * parameter set with an Ed25519 key derived from the seed in a
 * domain separated from the bwk_ API key, and appends pk/kid/sig.
 * Old parsers ignore unknown keys, so signed links still pay in
 * old builds; links without sig/pk are legacy unsigned and keep
 * working exactly as before.
 *
 * Honest limit: a signature proves the params were not altered
 * after the holder of pk signed them. It does NOT prove the
 * merchant name belongs to that key — anyone can sign any name
 * with their own key. Identity needs the kid published out of
 * band where payers already trust the merchant. Stripping
 * sig+pk+kid downgrades to legacy unsigned; the identity pin
 * below makes that downgrade (and a key change) a hard stop on
 * any payer device that has seen the merchant signed before.
 * First-seen stripped links remain undetectable on that device.
 */
import { ed25519 } from '@noble/curves/ed25519';
import { hkdf } from '@noble/hashes/hkdf';
import { sha256 } from '@noble/hashes/sha256';
import { utf8ToBytes } from '@noble/hashes/utils';
import { mnemonicToSeedSync } from '@scure/bip39';
import { normalizeMnemonic, normalizePassphrase } from './passphrase';
import { bytesToBase64Url } from './api-key';

export const PAYMENT_SIGNING_DOMAIN = 'bawa/payment-link-signing/v1';

export type PaymentSignatureState = 'signed' | 'altered' | 'unsigned';

export interface PaymentSignatureCheck {
  state: PaymentSignatureState;
  /** Short key fingerprint when pk is present and well-formed. */
  keyId: string | null;
}

const BASE64URL_RE = /^[A-Za-z0-9_-]+$/;

export function base64UrlToBytes(text: string): Uint8Array | null {
  if (!BASE64URL_RE.test(text) || text.length % 4 === 1) return null;
  const alphabet =
    'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_';
  const out: number[] = [];
  let buffer = 0;
  let bits = 0;
  for (const ch of text) {
    const value = alphabet.indexOf(ch);
    if (value < 0) return null;
    buffer = (buffer << 6) | value;
    bits += 6;
    if (bits >= 8) {
      bits -= 8;
      out.push((buffer >> bits) & 0xff);
    }
  }
  return new Uint8Array(out);
}

/** Derive the Ed25519 signing seed for a wallet seed + generation. */
export function derivePaymentSigningSeed(
  seed: Uint8Array,
  generation = 0,
): Uint8Array {
  if (!Number.isInteger(generation) || generation < 0) {
    throw new Error('Invalid payment signing generation.');
  }
  const salt = sha256(utf8ToBytes(PAYMENT_SIGNING_DOMAIN));
  const info = utf8ToBytes(
    `${PAYMENT_SIGNING_DOMAIN}/generation:${generation}`,
  );
  return hkdf(sha256, seed, salt, info, 32);
}

export function paymentSigningPublicKey(signingSeed: Uint8Array): Uint8Array {
  return ed25519.getPublicKey(signingSeed);
}

/** Short fingerprint a merchant can publish out of band. */
export function paymentKeyId(publicKey: Uint8Array): string {
  return bytesToBase64Url(sha256(publicKey).slice(0, 8));
}

/**
 * Canonical bytes over the decoded parameter set, excluding sig.
 * Sorted keys, repeatables in issued order, length-prefixed
 * fields, form discriminator so single/multi signatures cannot
 * be transplanted. Values are the decoded query values exactly
 * as issued (builder emits canonical amounts/text already).
 */
export function canonicalPaymentLinkBytes(
  params: URLSearchParams,
): Uint8Array {
  const form = params.get('mode') === 'multi' ? 'multi' : 'single';
  const entries: Array<[string, string]> = [];
  params.forEach((value, key) => {
    if (key !== 'sig') entries.push([key, value]);
  });
  entries.sort((a, b) => (a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : 0));
  const chunks: Uint8Array[] = [
    utf8ToBytes(`bawa/payment-link/v1\n${form}\n`),
  ];
  for (const [key, value] of entries) {
    const valueBytes = utf8ToBytes(value);
    chunks.push(
      utf8ToBytes(`${key}\0${valueBytes.length}\0`),
      valueBytes,
      new Uint8Array([0]),
    );
  }
  const total = chunks.reduce((sum, c) => sum + c.length, 0);
  const out = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    out.set(chunk, offset);
    offset += chunk.length;
  }
  return out;
}

/**
 * Append pk/kid/sig to a built payment link. The input link is
 * not modified; the returned link carries the signature.
 */
export function signPaymentLink(link: string, signingSeed: Uint8Array): string {
  const url = new URL(link);
  const publicKey = paymentSigningPublicKey(signingSeed);
  url.searchParams.set('pk', bytesToBase64Url(publicKey));
  url.searchParams.set('kid', paymentKeyId(publicKey));
  const signature = ed25519.sign(
    canonicalPaymentLinkBytes(url.searchParams),
    signingSeed,
  );
  url.searchParams.set('sig', bytesToBase64Url(signature));
  return url.toString();
}

/**
 * Three-state check. No sig and no pk: legacy unsigned.
 * Anything partial, malformed, duplicated or failing verify:
 * altered — the payer page must hard-stop, never downgrade.
 */
export function checkPaymentLinkSignature(
  params: URLSearchParams,
): PaymentSignatureCheck {
  const sigs = params.getAll('sig');
  const pks = params.getAll('pk');
  const kids = params.getAll('kid');
  if (sigs.length === 0 && pks.length === 0 && kids.length === 0) {
    return { state: 'unsigned', keyId: null };
  }
  if (sigs.length !== 1 || pks.length !== 1 || kids.length > 1) {
    return { state: 'altered', keyId: null };
  }
  const publicKey = base64UrlToBytes(pks[0] ?? '');
  const signature = base64UrlToBytes(sigs[0] ?? '');
  if (
    publicKey === null ||
    publicKey.length !== 32 ||
    signature === null ||
    signature.length !== 64
  ) {
    return { state: 'altered', keyId: null };
  }
  const keyId = paymentKeyId(publicKey);
  if (kids.length === 1 && kids[0] !== keyId) {
    return { state: 'altered', keyId };
  }
  let valid = false;
  try {
    valid = ed25519.verify(
      signature,
      canonicalPaymentLinkBytes(params),
      publicKey,
    );
  } catch {
    valid = false;
  }
  return { state: valid ? 'signed' : 'altered', keyId };
}

/** Sign a built link with the unlocked vault phrase's key. */
export async function signPaymentLinkForVault(
  link: string,
  generation = 0,
): Promise<string> {
  const vault = await import('./vault');
  return vault.withMnemonicAsync(async (mnemonic) => {
    const seed = mnemonicToSeedSync(
      normalizeMnemonic(mnemonic),
      normalizePassphrase(vault.getSessionPassphrase()),
    );
    try {
      const signingSeed = derivePaymentSigningSeed(seed, generation);
      try {
        return signPaymentLink(link, signingSeed);
      } finally {
        signingSeed.fill(0);
      }
    } finally {
      seed.fill(0);
    }
  });
}

// --- Merchant identity pinning (Lane B, 2026-12-24) -------------------
//
// A signature alone does not bind a merchant name to a key, and
// stripping sig+pk+kid downgrades a signed link to legacy unsigned
// with nothing to tell the two apart. The payer device therefore
// pins the first verified kid it sees for a merchant identity
// (trust on first use, like SSH host keys):
//   - a later UNSIGNED link claiming that identity is a strip
//     downgrade and hard-stops;
//   - a later link signed by a DIFFERENT kid for that identity is
//     an identity change and hard-stops (key rotation must be
//     re-established out of band, never silently accepted);
//   - first-seen links (signed or legacy unsigned with no pin)
//     behave exactly as before — the honest limit is that a
//     first-seen stripped link cannot be detected on that device.
// Identity scope is the merchant name when the link carries one
// (the name is what the payer is asked to trust), otherwise the
// recipient address set. Only a hash of the scope is stored, with
// the kid and first-seen time; no name or address is persisted.

export const PAYMENT_IDENTITY_PINS_KEY = 'bawa-payment-identity-pins:v1';
export const PAYMENT_IDENTITY_PINS_CAP = 200;

export type PaymentIdentityPinState =
  | 'ok'
  | 'downgrade'
  | 'identity-change';

export interface PaymentIdentityPinCheck {
  state: PaymentIdentityPinState;
  pinnedKeyId: string | null;
}

interface PaymentIdentityPin {
  scope: string;
  keyId: string;
  firstSeenMs: number;
}

export interface PaymentIdentityPinStorage {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
}

function defaultPinStorage(): PaymentIdentityPinStorage | null {
  try {
    return globalThis.localStorage ?? null;
  } catch {
    return null;
  }
}

/** Hashed identity scope for a link, or null when it names neither merchant nor recipient. */
export function paymentIdentityScope(
  params: URLSearchParams,
): string | null {
  const name = (params.get('name') ?? '').trim().toLowerCase();
  let scope: string;
  if (name !== '') {
    scope = `name:${name}`;
  } else {
    const recipients: string[] = [];
    params.forEach((value, key) => {
      if (key === 'to' || key === 'aevm' || key.startsWith('a_')) {
        recipients.push(`${key}=${value.trim().toLowerCase()}`);
      }
    });
    if (recipients.length === 0) return null;
    recipients.sort();
    scope = `to:${recipients.join('|')}`;
  }
  return bytesToBase64Url(sha256(utf8ToBytes(scope)));
}

function readPins(
  storage: PaymentIdentityPinStorage | null,
): PaymentIdentityPin[] {
  if (storage === null) return [];
  try {
    const raw = storage.getItem(PAYMENT_IDENTITY_PINS_KEY);
    if (raw === null || raw.length > 200_000) return [];
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .slice(0, PAYMENT_IDENTITY_PINS_CAP)
      .filter(
        (pin): pin is PaymentIdentityPin =>
          pin !== null &&
          typeof pin === 'object' &&
          typeof (pin as PaymentIdentityPin).scope === 'string' &&
          typeof (pin as PaymentIdentityPin).keyId === 'string' &&
          typeof (pin as PaymentIdentityPin).firstSeenMs === 'number',
      );
  } catch {
    return [];
  }
}

/**
 * Check a link against the pinned kid for its merchant identity.
 * Altered signatures are the caller's hard-stop already; this
 * covers the two cases a signature check alone cannot see:
 * strip-downgrade to unsigned, and a different signing key.
 */
export function checkPaymentIdentityPin(
  params: URLSearchParams,
  signature: PaymentSignatureCheck,
  storage: PaymentIdentityPinStorage | null = defaultPinStorage(),
): PaymentIdentityPinCheck {
  const scope = paymentIdentityScope(params);
  if (scope === null) return { state: 'ok', pinnedKeyId: null };
  const pin = readPins(storage).find((entry) => entry.scope === scope);
  if (pin === undefined) return { state: 'ok', pinnedKeyId: null };
  if (signature.state === 'unsigned') {
    return { state: 'downgrade', pinnedKeyId: pin.keyId };
  }
  if (signature.state === 'signed' && signature.keyId !== pin.keyId) {
    return { state: 'identity-change', pinnedKeyId: pin.keyId };
  }
  return { state: 'ok', pinnedKeyId: pin.keyId };
}

/**
 * Pin the verified kid for a signed link's merchant identity.
 * First pin wins: an existing pin is never overwritten here, so a
 * later different key surfaces as identity-change instead of
 * silently re-pinning. Returns true when a pin is stored for the
 * scope after the call.
 */
export function rememberPaymentIdentityPin(
  params: URLSearchParams,
  signature: PaymentSignatureCheck,
  storage: PaymentIdentityPinStorage | null = defaultPinStorage(),
  nowMs: number = Date.now(),
): boolean {
  if (signature.state !== 'signed' || signature.keyId === null) {
    return false;
  }
  const scope = paymentIdentityScope(params);
  if (scope === null || storage === null) return false;
  const pins = readPins(storage);
  if (pins.some((entry) => entry.scope === scope)) return true;
  pins.push({ scope, keyId: signature.keyId, firstSeenMs: nowMs });
  try {
    storage.setItem(
      PAYMENT_IDENTITY_PINS_KEY,
      JSON.stringify(pins.slice(-PAYMENT_IDENTITY_PINS_CAP)),
    );
    return true;
  } catch {
    return false;
  }
}
