// DA-116/DA-117: codec boundary contracts.
import { describe, expect, it } from 'vitest';
import { convertBits, decodeBase58, encodeBase58 } from './address-codecs';

describe('address codecs (DA-116/DA-117)', () => {
  it('DA-116: empty base58 input decodes to null, and the empty round-trip holds', () => {
    expect(decodeBase58('')).toBeNull();
    expect(encodeBase58(new Uint8Array(0))).toBe('');
    const bytes = new Uint8Array([0, 1, 2, 3]);
    expect(decodeBase58(encodeBase58(bytes))).toEqual(bytes);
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
