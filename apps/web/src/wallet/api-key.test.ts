// @vitest-environment jsdom
// S5 (UI/UX next-phase): API key derivation properties.
// Test phrases only (public BIP-39 test vectors). No key value is ever
// logged or printed — assertions compare equality/inequality and shape.
import { describe, expect, it, beforeEach, vi } from 'vitest';
import { mnemonicToSeedSync } from '@scure/bip39';
import {
  API_KEY_PREFIX,
  API_KEY_RECORDS_KEY,
  apiKeyFingerprint,
  bytesToBase64Url,
  deriveApiKey,
  issueApiKeyForSeed,
  maskApiKey,
  regenerateApiKeyForSeed,
  verifyApiKey,
  verifyApiKeyAgainstSeed,
} from './api-key';

// Public BIP-39 test vectors — never a real wallet.
const PHRASE_A =
  'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about';
const PHRASE_B =
  'legal winner thank year wave sausage worth useful legal winner thank yellow';

function seedFor(phrase: string, passphrase = ''): Uint8Array {
  return mnemonicToSeedSync(phrase, passphrase);
}

describe('api-key derivation', () => {
  beforeEach(() => {
    globalThis.localStorage?.removeItem(API_KEY_RECORDS_KEY);
  });

  it('derives a prefixed 47-char key', () => {
    const key = deriveApiKey(seedFor(PHRASE_A));
    expect(key.startsWith(API_KEY_PREFIX)).toBe(true);
    expect(key).toHaveLength(API_KEY_PREFIX.length + 43);
    expect(key).toMatch(/^bwk_[A-Za-z0-9_-]{43}$/);
  });

  it('is deterministic for the same phrase', () => {
    expect(deriveApiKey(seedFor(PHRASE_A))).toBe(deriveApiKey(seedFor(PHRASE_A)));
  });

  it('is distinct per phrase', () => {
    expect(deriveApiKey(seedFor(PHRASE_A))).not.toBe(deriveApiKey(seedFor(PHRASE_B)));
  });

  it('is distinct per passphrase on the same phrase', () => {
    expect(deriveApiKey(seedFor(PHRASE_A))).not.toBe(
      deriveApiKey(seedFor(PHRASE_A, 'TREZOR')),
    );
  });

  it('is distinct per generation', () => {
    const seed = seedFor(PHRASE_A);
    expect(deriveApiKey(seed, 0)).not.toBe(deriveApiKey(seed, 1));
    expect(deriveApiKey(seed, 1)).not.toBe(deriveApiKey(seed, 2));
  });

  it('rejects invalid generations', () => {
    const seed = seedFor(PHRASE_A);
    expect(() => deriveApiKey(seed, -1)).toThrow('Invalid API key generation.');
    expect(() => deriveApiKey(seed, 1.5)).toThrow('Invalid API key generation.');
  });

  it('never embeds the phrase, seed or xpub in the key', () => {
    const seed = seedFor(PHRASE_A);
    const key = deriveApiKey(seed);
    const seedHex = Array.from(seed, (byte) =>
      byte.toString(16).padStart(2, '0'),
    ).join('');
    expect(key).not.toContain('abandon');
    expect(key).not.toContain('about');
    expect(key).not.toContain(seedHex);
    expect(key).not.toContain(seedHex.slice(0, 16));
    // A substring of the seed hex is not a substring of the key either.
    expect(key).not.toContain('xpub');
  });

  it('masks with prefix + dots + last 4, hiding the middle', () => {
    const key = deriveApiKey(seedFor(PHRASE_A));
    const masked = maskApiKey(key);
    expect(masked.startsWith(API_KEY_PREFIX)).toBe(true);
    expect(masked.endsWith(key.slice(-4))).toBe(true);
    expect(masked).not.toContain(key.slice(4, -4));
    expect(masked).not.toBe(key);
  });

  it('masks a too-short value as dots only', () => {
    expect(maskApiKey('short')).toBe('•'.repeat(8));
    expect(maskApiKey('')).toBe('•'.repeat(8));
  });

  it('fingerprints deterministically as 64 hex chars, distinct per phrase', () => {
    const a = apiKeyFingerprint(seedFor(PHRASE_A));
    expect(a).toMatch(/^[0-9a-f]{64}$/);
    expect(a).toBe(apiKeyFingerprint(seedFor(PHRASE_A)));
    expect(a).not.toBe(apiKeyFingerprint(seedFor(PHRASE_B)));
  });

  it('verifies the derived key at its generation and nothing else', () => {
    const seed = seedFor(PHRASE_A);
    const key = deriveApiKey(seed, 0);
    expect(verifyApiKeyAgainstSeed(key, seed, 0)).toBe(true);
    expect(verifyApiKeyAgainstSeed(key, seed, 1)).toBe(false);
    expect(verifyApiKeyAgainstSeed(key, seedFor(PHRASE_B), 0)).toBe(false);
    expect(verifyApiKeyAgainstSeed('', seed, 0)).toBe(false);
    expect(verifyApiKeyAgainstSeed(key.slice(0, -1), seed, 0)).toBe(false);
    expect(verifyApiKeyAgainstSeed(key + 'A', seed, 0)).toBe(false);
  });

  it('issues once and re-issues the same key and date', () => {
    const seed = seedFor(PHRASE_A);
    const first = issueApiKeyForSeed(seed);
    const second = issueApiKeyForSeed(seed);
    expect(second.key).toBe(first.key);
    expect(second.generation).toBe(0);
    expect(second.createdAt).toBe(first.createdAt);
    expect(second.fingerprint).toBe(first.fingerprint);
  });

  it('regeneration revokes the old key: only the new key verifies', () => {
    const seed = seedFor(PHRASE_A);
    const old = issueApiKeyForSeed(seed);
    expect(verifyApiKey(old.key, seed)).toBe(true);
    const rotated = regenerateApiKeyForSeed(seed);
    expect(rotated.generation).toBe(1);
    expect(rotated.key).not.toBe(old.key);
    expect(verifyApiKey(old.key, seed)).toBe(false);
    expect(verifyApiKey(rotated.key, seed)).toBe(true);
  });

  it('a key with no stored record does not verify (L-21)', () => {
    // The key is derivable from the seed alone, but verification is
    // against the stored generation: with no record (never issued,
    // or the record lost with storage) nothing verifies — the old
    // generation-0 default let a revoked key verify again after the
    // record was lost.
    const seed = seedFor(PHRASE_A);
    const key = deriveApiKey(seed, 0);
    expect(verifyApiKey(key, seed)).toBe(false);
    expect(issueApiKeyForSeed(seed).key).toBe(key);
    expect(verifyApiKey(key, seed)).toBe(true);
  });

  it('records are per phrase: rotating one phrase leaves the other alone', () => {
    const seedA = seedFor(PHRASE_A);
    const seedB = seedFor(PHRASE_B);
    const keyB = issueApiKeyForSeed(seedB).key;
    regenerateApiKeyForSeed(seedA);
    expect(verifyApiKey(keyB, seedB)).toBe(true);
    expect(issueApiKeyForSeed(seedB).key).toBe(keyB);
  });
});

describe('bytesToBase64Url', () => {
  it('encodes known vectors without padding or + /', () => {
    expect(bytesToBase64Url(new Uint8Array([]))).toBe('');
    expect(bytesToBase64Url(new Uint8Array([0]))).toBe('AA');
    expect(bytesToBase64Url(new Uint8Array([255, 255, 255]))).toBe('____');
    expect(bytesToBase64Url(new Uint8Array([0xfb, 0xff]))).toBe('-_8');
  });

  it('encodes 32 bytes as 43 chars with only the url-safe alphabet', () => {
    const bytes = new Uint8Array(32);
    for (let i = 0; i < 32; i++) bytes[i] = i * 8;
    expect(bytesToBase64Url(bytes)).toMatch(/^[A-Za-z0-9_-]{43}$/);
  });
});

describe('api-key storage failure (iter27)', () => {
  beforeEach(() => {
    globalThis.localStorage?.removeItem(API_KEY_RECORDS_KEY);
  });
  it('refuses rotation when the record cannot be stored', () => {
    const seed = seedFor(PHRASE_A);
    const issued = issueApiKeyForSeed(seed);
    const spy = vi
      .spyOn(Storage.prototype, 'setItem')
      .mockImplementation(() => {
        throw new Error('quota');
      });
    try {
      expect(() => regenerateApiKeyForSeed(seed)).toThrow(
        'Your current key still works',
      );
    } finally {
      spy.mockRestore();
    }
    expect(verifyApiKey(issued.key, seed)).toBe(true);
    expect(issueApiKeyForSeed(seed).key).toBe(issued.key);
  });
});

describe('stored records (Iter46)', () => {
  it('drops crafted generation, date and fingerprint records', () => {
    const seed = mnemonicToSeedSync(PHRASE_A);
    const fingerprint = apiKeyFingerprint(seed);
    const good = { generation: 2, createdAt: '2026-01-01T00:00:00.000Z' };
    localStorage.setItem(
      API_KEY_RECORDS_KEY,
      JSON.stringify({
        [fingerprint]: { generation: 10 ** 12, createdAt: 'x'.repeat(5000) },
        bogus: good,
        ['a'.repeat(64)]: good,
      }),
    );
    const issued = issueApiKeyForSeed(seed);
    expect(issued.generation).toBe(0);
    const stored = JSON.parse(
      localStorage.getItem(API_KEY_RECORDS_KEY) ?? '{}',
    ) as Record<string, unknown>;
    expect(Object.keys(stored).sort()).toEqual(
      [fingerprint, 'a'.repeat(64)].sort(),
    );
  });
});
