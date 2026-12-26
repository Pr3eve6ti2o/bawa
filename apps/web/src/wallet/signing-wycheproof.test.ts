/**
 * Wycheproof-style invalid-signature cases + seeded property loops
 * (audit B81/B78/H06, 2026-12-26 wave 2).
 *
 * The required test matrix in docs/TESTING.md named Wycheproof /
 * fuzz / property as the open slice. This file closes the in-tree
 * part without a new dependency: deterministic invalid cases in the
 * Wycheproof spirit (malleated, out-of-range, small-order and
 * tampered signatures must never verify) plus seeded property loops
 * with expected-count assertions, so a loop that silently runs zero
 * cases fails instead of passing vacuously. The seed is fixed: a
 * failure reproduces byte for byte.
 */
import { describe, expect, it } from 'vitest';
import { ed25519 } from '@noble/curves/ed25519';
import { secp256k1 } from '@noble/curves/secp256k1';
import { sha256 } from '@noble/hashes/sha256';
import { bytesToHex, utf8ToBytes } from '@noble/hashes/utils';
import { validateMnemonic } from '@scure/bip39';
import { wordlist } from '@scure/bip39/wordlists/english.js';

/** Deterministic PRNG (mulberry32) so property cases reproduce. */
function rng(seed: number): () => number {
  let state = seed >>> 0;
  return () => {
    state = (state + 0x6d2b79f5) >>> 0;
    let t = state;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

function randomBytes(next: () => number, length: number): Uint8Array {
  const bytes = new Uint8Array(length);
  for (let i = 0; i < length; i += 1) bytes[i] = Math.floor(next() * 256);
  return bytes;
}

const SECP_N =
  0xfffffffffffffffffffffffffffffffebaaedce6af48a03bbfd25e8cd0364141n;
const ED_L =
  0x1000000000000000000000000000000014def9dea2f79cd65812631a5cf5d3edn;

function bigintToBytes32(value: bigint): Uint8Array {
  const hex = value.toString(16).padStart(64, '0');
  const bytes = new Uint8Array(32);
  for (let i = 0; i < 32; i += 1) {
    bytes[i] = Number.parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  }
  return bytes;
}

describe('secp256k1 invalid signatures (B81 Wycheproof-style)', () => {
  const privateKey = new Uint8Array(32).fill(0);
  privateKey[31] = 1;
  const publicKey = secp256k1.getPublicKey(privateKey, true);
  const messageHash = sha256(utf8ToBytes('bawa wycheproof-style case'));
  const signature = secp256k1.sign(messageHash, privateKey);
  const compact = signature.toCompactRawBytes();

  it('the untampered signature verifies (control)', () => {
    expect(secp256k1.verify(compact, messageHash, publicKey)).toBe(true);
  });

  it('rejects zero r, zero s and out-of-range r/s', () => {
    const cases: Uint8Array[] = [];
    const zeroR = Uint8Array.from(compact);
    zeroR.fill(0, 0, 32);
    cases.push(zeroR);
    const zeroS = Uint8Array.from(compact);
    zeroS.fill(0, 32, 64);
    cases.push(zeroS);
    const rangeR = Uint8Array.from(compact);
    rangeR.set(bigintToBytes32(SECP_N), 0);
    cases.push(rangeR);
    const rangeS = Uint8Array.from(compact);
    rangeS.set(bigintToBytes32(SECP_N), 32);
    cases.push(rangeS);
    expect(cases).toHaveLength(4);
    for (const candidate of cases) {
      let verified = false;
      try {
        verified = secp256k1.verify(candidate, messageHash, publicKey);
      } catch {
        verified = false;
      }
      expect(verified).toBe(false);
    }
  });

  it('rejects the high-s malleation of a valid signature', () => {
    const malleated = Uint8Array.from(compact);
    malleated.set(bigintToBytes32(SECP_N - signature.s), 32);
    let verified = false;
    try {
      verified = secp256k1.verify(malleated, messageHash, publicKey);
    } catch {
      verified = false;
    }
    expect(verified).toBe(false);
  });

  it('rejects every single-bit flip in signature and message', () => {
    let checked = 0;
    for (let byte = 0; byte < 64; byte += 1) {
      const flipped = Uint8Array.from(compact);
      flipped[byte] = (flipped[byte] ?? 0) ^ 0x01;
      let verified = false;
      try {
        verified = secp256k1.verify(flipped, messageHash, publicKey);
      } catch {
        verified = false;
      }
      expect(verified).toBe(false);
      checked += 1;
    }
    const flippedMessage = Uint8Array.from(messageHash);
    flippedMessage[0] = (flippedMessage[0] ?? 0) ^ 0x01;
    expect(secp256k1.verify(compact, flippedMessage, publicKey)).toBe(false);
    expect(checked).toBe(64);
  });
});

describe('ed25519 invalid signatures (B81 Wycheproof-style)', () => {
  const secret = sha256(utf8ToBytes('bawa ed25519 fixture secret'));
  const publicKey = ed25519.getPublicKey(secret);
  const message = utf8ToBytes('bawa wycheproof-style case');
  const signature = ed25519.sign(message, secret);

  it('the untampered signature verifies (control)', () => {
    expect(ed25519.verify(signature, message, publicKey)).toBe(true);
    expect(bytesToHex(publicKey)).toHaveLength(64);
  });

  it('rejects S at and above the group order (malleability)', () => {
    // S is the little-endian second half; adding L to a valid S is
    // the classic Ed25519 malleation Wycheproof flags.
    const sBytes = signature.slice(32, 64);
    let s = 0n;
    for (let i = 31; i >= 0; i -= 1) s = (s << 8n) | BigInt(sBytes[i] ?? 0);
    for (const candidate of [ED_L, s + ED_L]) {
      const forged = Uint8Array.from(signature);
      let value = candidate;
      for (let i = 0; i < 32; i += 1) {
        forged[32 + i] = Number(value & 0xffn);
        value >>= 8n;
      }
      let verified = false;
      try {
        verified = ed25519.verify(forged, message, publicKey);
      } catch {
        verified = false;
      }
      expect(verified).toBe(false);
    }
  });

  it('rejects small-order public keys and tampered bytes', () => {
    const identity = new Uint8Array(32);
    identity[0] = 1;
    let verifiedIdentity = false;
    try {
      verifiedIdentity = ed25519.verify(signature, message, identity);
    } catch {
      verifiedIdentity = false;
    }
    expect(verifiedIdentity).toBe(false);

    let checked = 0;
    for (let byte = 0; byte < 64; byte += 1) {
      const flipped = Uint8Array.from(signature);
      flipped[byte] = (flipped[byte] ?? 0) ^ 0x01;
      let verified = false;
      try {
        verified = ed25519.verify(flipped, message, publicKey);
      } catch {
        verified = false;
      }
      expect(verified).toBe(false);
      checked += 1;
    }
    expect(checked).toBe(64);
    expect(ed25519.verify(signature, utf8ToBytes('other'), publicKey)).toBe(
      false,
    );
  });
});

describe('seeded property loops (B78/H06)', () => {
  it('secp256k1 sign/verify round-trips and tampering fails, 200 cases', () => {
    const next = rng(0xb81);
    let roundTrips = 0;
    let tamperRejected = 0;
    for (let i = 0; i < 200; i += 1) {
      const privateKey = randomBytes(next, 32);
      privateKey[0] = (privateKey[0] ?? 0) & 0x7f;
      if (privateKey.every((b) => b === 0)) privateKey[31] = 1;
      const hash = sha256(randomBytes(next, 48));
      const pub = secp256k1.getPublicKey(privateKey, true);
      const sig = secp256k1.sign(hash, privateKey).toCompactRawBytes();
      if (secp256k1.verify(sig, hash, pub)) roundTrips += 1;
      const tampered = Uint8Array.from(hash);
      tampered[0] = (tampered[0] ?? 0) ^ 0x40;
      if (!secp256k1.verify(sig, tampered, pub)) tamperRejected += 1;
    }
    expect(roundTrips).toBe(200);
    expect(tamperRejected).toBe(200);
  });

  it('ed25519 sign/verify round-trips and tampering fails, 200 cases', () => {
    const next = rng(0xb78);
    let roundTrips = 0;
    let tamperRejected = 0;
    for (let i = 0; i < 200; i += 1) {
      const secret = randomBytes(next, 32);
      const message = randomBytes(next, 33);
      const pub = ed25519.getPublicKey(secret);
      const sig = ed25519.sign(message, secret);
      if (ed25519.verify(sig, message, pub)) roundTrips += 1;
      const tampered = Uint8Array.from(message);
      tampered[0] = (tampered[0] ?? 0) ^ 0x40;
      if (!ed25519.verify(sig, tampered, pub)) tamperRejected += 1;
    }
    expect(roundTrips).toBe(200);
    expect(tamperRejected).toBe(200);
  });

  it('single-word BIP-39 mutations overwhelmingly fail checksum, 240 cases', () => {
    const phrase =
      'ripple scissors kick mammal hire column oak again sun offer wealth tomorrow wagon turn fatal';
    expect(validateMnemonic(phrase, wordlist)).toBe(true);
    const words = phrase.split(' ');
    const next = rng(0x406);
    let invalid = 0;
    let checked = 0;
    for (let i = 0; i < 240; i += 1) {
      const mutated = [...words];
      const position = Math.floor(next() * mutated.length);
      const replacement = wordlist[Math.floor(next() * wordlist.length)];
      if (replacement === undefined || replacement === mutated[position]) {
        continue;
      }
      mutated[position] = replacement;
      checked += 1;
      if (!validateMnemonic(mutated.join(' '), wordlist)) invalid += 1;
    }
    expect(checked).toBeGreaterThan(200);
    // A random single-word change keeps a valid checksum with
    // probability about 1/16 for a 15-word phrase; the seeded run
    // must land far below half valid or the validator is not
    // checking the checksum at all.
    expect(invalid / checked).toBeGreaterThan(0.8);
  });
});
