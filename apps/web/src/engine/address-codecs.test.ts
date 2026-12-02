// DA-116/DA-117: codec boundary contracts.
import { describe, expect, it } from 'vitest';
import {
  RIPPLE_BASE58_ALPHABET,
  convertBits,
  decodeBase58,
  encodeBase58,
} from './address-codecs';

describe('address codecs (DA-116/DA-117)', () => {
  it('DA-116: empty base58 input decodes to null, and the empty round-trip holds', () => {
    expect(decodeBase58('')).toBeNull();
    expect(encodeBase58(new Uint8Array(0))).toBe('');
    const bytes = new Uint8Array([0, 1, 2, 3]);
    expect(decodeBase58(encodeBase58(bytes))).toEqual(bytes);
  });

  it('1A-F16: decodeBase58 accepts a custom alphabet (XRP Ledger)', () => {
    // A real checksummed XRP address (BIP-39 vectors): 25 bytes,
    // version byte 0x00, in the Ripple alphabet.
    const decoded = decodeBase58(
      'rfBUajJsZotvNwZz5yUk7GNqcWehxc2YAs',
      RIPPLE_BASE58_ALPHABET,
    );
    expect(decoded).not.toBeNull();
    expect(decoded?.length).toBe(25);
    expect(decoded?.[0]).toBe(0);
    // The Bitcoin alphabet decodes the same string to different
    // bytes — the alphabet is not interchangeable.
    expect(
      decodeBase58('rfBUajJsZotvNwZz5yUk7GNqcWehxc2YAs'),
    ).not.toEqual(decoded);
  });

  it('DA-117: convertBits rejects out-of-range input values instead of corrupting output', () => {
    expect(convertBits([256], 8, 5)).toBeNull();
    expect(convertBits([-1], 8, 5)).toBeNull();
    expect(convertBits([32], 5, 8)).toBeNull();
    // Strict convertBits also rejects non-zero padding bits, so the
    // passing cases below are chosen with zero leftover bits.
    expect(convertBits([0], 8, 5)).toEqual([0]);
    expect(convertBits([8, 0], 8, 5)).toEqual([1, 0, 0]);
  });
});
