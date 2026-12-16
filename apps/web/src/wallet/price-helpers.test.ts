// Tests for the provider price boundary (iter40).
import { describe, expect, it } from 'vitest';
import { validUsdPrice } from './price-helpers';

describe('validUsdPrice', () => {
  it('accepts a plain positive decimal, string or numeric', () => {
    expect(validUsdPrice('12.34')).toBe('12.34');
    expect(validUsdPrice('0.0001')).toBe('0.0001');
    expect(validUsdPrice(12.34)).toBe('12.34');
  });

  it('refuses hex, scientific, padded, zero and empty strings (iter40)', () => {
    expect(validUsdPrice('0x10')).toBeNull();
    expect(validUsdPrice('1e3')).toBeNull();
    expect(validUsdPrice(' 12 ')).toBeNull();
    expect(validUsdPrice('0')).toBeNull();
    expect(validUsdPrice('0.00')).toBeNull();
    expect(validUsdPrice('')).toBeNull();
    expect(validUsdPrice('9'.repeat(1_001))).toBeNull();
  });

  it('refuses numeric values that would render exponential (iter40)', () => {
    expect(validUsdPrice(1e21)).toBeNull();
    expect(validUsdPrice(1e-7)).toBeNull();
    expect(validUsdPrice(Number.NaN)).toBeNull();
    expect(validUsdPrice(-1)).toBeNull();
  });
});
