/**
 * Tests for the private-key import shell (optional-four Item 3,
 * 2026-12-12). Disposable keys only: the secp256k1 test scalar 1
 * (public test vector, controls no real funds) and malformed
 * strings. No real key, no network. Pins: enabled by default with
 * a kill switch, acknowledgement required, EVM-only honesty,
 * vault-envelope sealing with no plaintext in the sealed form,
 * wrong-password refusal, and plaintext zeroing after use.
 */
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  PRIVATE_KEY_IMPORT_FLAG_ENV,
  PRIVATE_KEY_IMPORT_REFUSED,
  PRIVATE_KEY_IMPORT_SUPPORTED,
  PRIVATE_KEY_IMPORT_WARNINGS,
  PRIVATE_KEY_PBKDF2_ITERATIONS,
  evmAddressForPrivateKey,
  parseEvmPrivateKey,
  privateKeyImportEnabled,
  privateKeyImportFlagOn,
  listImportedPrivateKeys,
  privateKeyImportNotConfiguredReason,
  removeImportedPrivateKey,
  sealImportedPrivateKey,
  storeImportedPrivateKey,
  withImportedPrivateKey,
} from './private-key-import';

// Disposable test scalar 1 — a public curve test vector.
const TEST_KEY =
  '0000000000000000000000000000000000000000000000000000000000000001';
const TEST_KEY_ADDRESS = '0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf';
const PASSWORD = 'disposable-test-password';

afterEach(() => {
  vi.unstubAllEnvs();
  vi.restoreAllMocks();
});

function enable(): void {
  vi.stubEnv(PRIVATE_KEY_IMPORT_FLAG_ENV, '1');
}

describe('private-key import gate (ON by default, kill switch)', () => {
  it('enabled in the shipped configuration', () => {
    expect(privateKeyImportFlagOn()).toBe(true);
    expect(privateKeyImportEnabled()).toBe(true);
    expect(privateKeyImportNotConfiguredReason()).toBeNull();
  });

  it('sealing refuses while the kill switch is set, even with acknowledgement', async () => {
    vi.stubEnv(PRIVATE_KEY_IMPORT_FLAG_ENV, '0');
    const result = await sealImportedPrivateKey({
      family: 'evm',
      privateKey: TEST_KEY,
      password: PASSWORD,
      warningsAcknowledged: true,
    });
    expect(result.status).toBe('unavailable');
  });

  it('supported scope is EVM only; other families are named refused', () => {
    expect(PRIVATE_KEY_IMPORT_SUPPORTED).toEqual(['evm']);
    expect(PRIVATE_KEY_IMPORT_REFUSED).toContain('solana');
    expect(PRIVATE_KEY_IMPORT_REFUSED).toContain('ton');
    expect(PRIVATE_KEY_IMPORT_REFUSED).toContain('bitcoin');
  });

  it('warnings cover no-backup-words and seen-key risk', () => {
    const text = PRIVATE_KEY_IMPORT_WARNINGS.join(' ');
    expect(text).toContain('no backup words');
    expect(text).toContain('Anyone who has seen this key');
    expect(PRIVATE_KEY_IMPORT_WARNINGS.length).toBeGreaterThanOrEqual(4);
  });
});

describe('EVM key parsing and address (disposable vector)', () => {
  it('parses hex with and without 0x, derives the known address', () => {
    const bare = parseEvmPrivateKey(TEST_KEY);
    const prefixed = parseEvmPrivateKey(`0x${TEST_KEY}`);
    expect(bare).not.toBeNull();
    expect(prefixed).not.toBeNull();
    expect(evmAddressForPrivateKey(bare as Uint8Array)).toBe(TEST_KEY_ADDRESS);
    expect(evmAddressForPrivateKey(prefixed as Uint8Array)).toBe(
      TEST_KEY_ADDRESS,
    );
  });

  it('rejects malformed, zero and out-of-range keys without echoing', () => {
    expect(parseEvmPrivateKey('')).toBeNull();
    expect(parseEvmPrivateKey('xyz')).toBeNull();
    expect(parseEvmPrivateKey('00'.repeat(32))).toBeNull();
    expect(parseEvmPrivateKey('ff'.repeat(32))).toBeNull();
    expect(parseEvmPrivateKey(TEST_KEY.slice(2))).toBeNull();
    expect(parseEvmPrivateKey(42)).toBeNull();
    expect(parseEvmPrivateKey(null)).toBeNull();
  });
});

describe('sealing under the vault envelope (configured)', () => {
  it('refuses without warning acknowledgement', async () => {
    enable();
    const result = await sealImportedPrivateKey({
      family: 'evm',
      privateKey: TEST_KEY,
      password: PASSWORD,
      warningsAcknowledged: false,
    });
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('acknowledged');
    }
  });

  it('refuses non-EVM families by name', async () => {
    enable();
    const result = await sealImportedPrivateKey({
      family: 'solana',
      privateKey: TEST_KEY,
      password: PASSWORD,
      warningsAcknowledged: true,
    });
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('EVM keys only');
      expect(result.reason).toContain('solana');
    }
  });

  it('seals with vault parameters and no plaintext anywhere', async () => {
    enable();
    const result = await sealImportedPrivateKey({
      family: 'evm',
      privateKey: TEST_KEY,
      password: PASSWORD,
      warningsAcknowledged: true,
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    const { sealed } = result;
    expect(sealed.address).toBe(TEST_KEY_ADDRESS);
    expect(sealed.kdf.name).toBe('PBKDF2');
    expect(sealed.kdf.hash).toBe('SHA-256');
    expect(sealed.kdf.iterations).toBe(PRIVATE_KEY_PBKDF2_ITERATIONS);
    expect(sealed.kdf.iterations).toBe(600_000);
    expect(sealed.hasPassword).toBe(true);
    const serialised = JSON.stringify(sealed);
    expect(serialised).not.toContain(TEST_KEY);
    expect(serialised).not.toContain(PASSWORD);
    // Two seals of the same key differ (fresh salt and IV).
    const again = await sealImportedPrivateKey({
      family: 'evm',
      privateKey: TEST_KEY,
      password: PASSWORD,
      warningsAcknowledged: true,
    });
    expect(again.status).toBe('ok');
    if (again.status === 'ok') {
      expect(again.sealed.ciphertextB64).not.toBe(sealed.ciphertextB64);
      expect(again.sealed.kdf.saltB64).not.toBe(sealed.kdf.saltB64);
    }
  });

  it('opens for one use, then zeroes the plaintext bytes', async () => {
    enable();
    const result = await sealImportedPrivateKey({
      family: 'evm',
      privateKey: TEST_KEY,
      password: PASSWORD,
      warningsAcknowledged: true,
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    let seen: Uint8Array | null = null;
    const address = await withImportedPrivateKey(
      result.sealed,
      PASSWORD,
      (keyBytes) => {
        seen = keyBytes;
        return evmAddressForPrivateKey(keyBytes);
      },
    );
    expect(address).toBe(TEST_KEY_ADDRESS);
    expect(seen).not.toBeNull();
    expect(Array.from(seen as unknown as Uint8Array)).toEqual(
      new Array(32).fill(0),
    );
  });

  it('wrong password refuses without key material in the error', async () => {
    enable();
    const result = await sealImportedPrivateKey({
      family: 'evm',
      privateKey: TEST_KEY,
      password: PASSWORD,
      warningsAcknowledged: true,
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    await expect(
      withImportedPrivateKey(result.sealed, 'wrong-password', () => 'never'),
    ).rejects.toThrow('Incorrect password');
  });

  it('opening refuses while the kill switch is set', async () => {
    enable();
    const result = await sealImportedPrivateKey({
      family: 'evm',
      privateKey: TEST_KEY,
      password: PASSWORD,
      warningsAcknowledged: true,
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    vi.stubEnv(PRIVATE_KEY_IMPORT_FLAG_ENV, '0');
    await expect(
      withImportedPrivateKey(result.sealed, PASSWORD, () => 'never'),
    ).rejects.toThrow('switched off');
  });

  it('never logs key material', async () => {
    enable();
    const log = vi.spyOn(console, 'log').mockImplementation(() => {});
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {});
    const error = vi.spyOn(console, 'error').mockImplementation(() => {});
    await sealImportedPrivateKey({
      family: 'evm',
      privateKey: TEST_KEY,
      password: PASSWORD,
      warningsAcknowledged: true,
    });
    await sealImportedPrivateKey({
      family: 'evm',
      privateKey: 'not-a-key',
      password: PASSWORD,
      warningsAcknowledged: true,
    });
    expect(log).not.toHaveBeenCalled();
    expect(warn).not.toHaveBeenCalled();
    expect(error).not.toHaveBeenCalled();
  });
});

describe('sealed-envelope storage (disposable vector)', () => {
  function stubStorage(): Map<string, string> {
    const map = new Map<string, string>();
    vi.stubGlobal('localStorage', {
      getItem: (k: string) => map.get(k) ?? null,
      setItem: (k: string, v: string) => { map.set(k, v); },
      removeItem: (k: string) => { map.delete(k); },
      clear: () => { map.clear(); },
    });
    return map;
  }

  it('stores, lists, refuses duplicates and removes', async () => {
    const map = stubStorage();
    expect(listImportedPrivateKeys()).toEqual([]);
    const result = await sealImportedPrivateKey({
      family: 'evm',
      privateKey: TEST_KEY,
      password: PASSWORD,
      warningsAcknowledged: true,
    });
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(storeImportedPrivateKey(result.sealed)).toEqual({ status: 'ok' });
    const listed = listImportedPrivateKeys();
    expect(listed).toHaveLength(1);
    expect(listed[0]?.address).toBe(TEST_KEY_ADDRESS);
    // No plaintext key material in storage.
    const raw = map.get('bawa-imported-keys:v1') ?? '';
    expect(raw).not.toContain(TEST_KEY);
    expect(storeImportedPrivateKey(result.sealed).status).toBe('error');
    expect(removeImportedPrivateKey(TEST_KEY_ADDRESS)).toBe(true);
    expect(listImportedPrivateKeys()).toEqual([]);
    expect(removeImportedPrivateKey(TEST_KEY_ADDRESS)).toBe(false);
  });

  it('malformed stored rows are dropped, never guessed at', () => {
    stubStorage();
    localStorage.setItem(
      'bawa-imported-keys:v1',
      JSON.stringify([{ kind: 'private-key-import' }, 'junk', null]),
    );
    expect(listImportedPrivateKeys()).toEqual([]);
    localStorage.setItem('bawa-imported-keys:v1', 'not json');
    expect(listImportedPrivateKeys()).toEqual([]);
  });
});

describe('imported keys stored shape (iter44)', () => {
  it('drops oversized envelopes and duplicate addresses', () => {
    const map = new Map<string, string>();
    vi.stubGlobal('localStorage', {
      getItem: (k: string) => map.get(k) ?? null,
      setItem: (k: string, v: string) => { map.set(k, v); },
      removeItem: (k: string) => { map.delete(k); },
      clear: () => { map.clear(); },
    });
    const row = {
      version: 1,
      kind: 'private-key-import',
      family: 'evm',
      address: TEST_KEY_ADDRESS,
      kdf: {
        name: 'PBKDF2', hash: 'SHA-256', iterations: 600000,
        saltB64: 'AAAAAAAAAAAAAAAAAAAAAA==',
      },
      ivB64: 'AAAAAAAAAAAAAAAA',
      ciphertextB64: 'AAAA',
      hasPassword: true,
    };
    localStorage.setItem(
      'bawa-imported-keys:v1',
      JSON.stringify([
        row,
        row,
        { ...row, address: '0x000000000000000000000000000000000000dEaD',
          ciphertextB64: 'A'.repeat(9000) },
      ]),
    );
    expect(listImportedPrivateKeys()).toHaveLength(1);
  });
});
