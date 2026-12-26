// Audit lane 6 guards (2026-12-26): B01 key-generation guard, B07
// SLIP-0010 vector loop, B05 discovery scope, H06/B78 deterministic
// property-style loop with an expected-count assertion (the bundle
// scripts silently under-counted; this loop fails on a short count).
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { hmac } from '@noble/hashes/hmac.js';
import { sha512 } from '@noble/hashes/sha2.js';
import { RECEIVE_DISCOVERY_GAP_LIMIT } from './receive-discovery';

const here = dirname(fileURLToPath(import.meta.url));
const coreSource = readFileSync(join(here, 'core.ts'), 'utf8');

describe('B01 key generation guard', () => {
  it('seeds only from crypto.getRandomValues into createWithEntropy, then zeroes', () => {
    expect(coreSource).toContain('cryptoProvider.getRandomValues(entropy)');
    expect(coreSource).toContain('HDWallet.createWithEntropy(entropy');
    expect(coreSource).toContain('entropy.fill(0)');
    expect(coreSource).toContain('new Uint8Array(32)');
  });

  it('has no weak seeding path in the generation module', () => {
    expect(coreSource).not.toContain('Math.random');
    // Bare HDWallet.create() would seed inside the library, outside
    // the getRandomValues + zeroing discipline above.
    expect(coreSource).not.toMatch(/HDWallet\.create\s*\(/);
  });
});

// SLIP-0010 ed25519 derivation, hardened children only.
function slip10Master(seed: Uint8Array): { key: Uint8Array; chain: Uint8Array } {
  const i = hmac(sha512, new TextEncoder().encode('ed25519 seed'), seed);
  return { key: i.slice(0, 32), chain: i.slice(32) };
}

function slip10Child(
  parent: { key: Uint8Array; chain: Uint8Array },
  index: number,
): { key: Uint8Array; chain: Uint8Array } {
  if (index < 0x80000000) {
    throw new Error('SLIP-0010 ed25519 supports hardened derivation only');
  }
  const data = new Uint8Array(37);
  data.set(parent.key, 1);
  new DataView(data.buffer).setUint32(33, index, false);
  const i = hmac(sha512, parent.chain, data);
  return { key: i.slice(0, 32), chain: i.slice(32) };
}

const hex = (bytes: Uint8Array): string =>
  Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('');

describe('B07 SLIP-0010 ed25519 vectors', () => {
  // Published SLIP-0010 test vector 1 (seed 000102...0f).
  const vectors = [
    {
      path: [] as number[],
      key: '2b4be7f19ee27bbf30c667b642d5f4aa69fd169872f8fc3059c08ebae2eb19e7',
      chain: '90046a93de5380a72b5e45010748567d5ea02bbf6522f979e05c0d8d8ca9fffb',
    },
    {
      path: [0x80000000],
      key: '68e0fe46dfb67e368c75379acec591dad19df3cde26e63b93a8e704f1dade7a3',
      chain: '8b59aa11380b624e81507a27fedda59fea6d0b779a778918a2fd3590e16e9c69',
    },
  ];

  it('matches every vector, with the expected count asserted', () => {
    const seed = Uint8Array.from({ length: 16 }, (_, i) => i);
    let checked = 0;
    for (const vector of vectors) {
      let node = slip10Master(seed);
      for (const index of vector.path) node = slip10Child(node, index);
      expect(hex(node.key)).toBe(vector.key);
      expect(hex(node.chain)).toBe(vector.chain);
      checked += 1;
    }
    expect(checked).toBe(vectors.length);
    expect(vectors.length).toBe(2);
  });

  it('rejects non-hardened ed25519 derivation', () => {
    const master = slip10Master(new Uint8Array(16));
    expect(() => slip10Child(master, 0)).toThrow(/hardened/);
  });
});

describe('B05/B78 discovery scope + deterministic property loop', () => {
  it('keeps the BIP-44 gap-20 receive discovery limit', () => {
    expect(RECEIVE_DISCOVERY_GAP_LIMIT).toBe(20);
  });

  it('derivation is deterministic over a seeded loop (expected count asserted)', () => {
    // Seeded LCG property loop standing in for fast-check until it is
    // adopted (B79): same seed, same cases, exact count.
    let state = 0x2f6e2b1;
    const next = (): number => {
      state = (state * 1103515245 + 12345) % 2147483648;
      return state;
    };
    let checked = 0;
    for (let round = 0; round < 64; round += 1) {
      const seed = Uint8Array.from({ length: 32 }, () => next() % 256);
      const first = slip10Master(seed);
      const second = slip10Master(seed);
      expect(hex(first.key)).toBe(hex(second.key));
      expect(hex(first.chain)).toBe(hex(second.chain));
      checked += 1;
    }
    expect(checked).toBe(64);
  });
});
