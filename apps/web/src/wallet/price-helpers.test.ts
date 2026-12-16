// Tests for the provider price boundary (iter40).
import { describe, expect, it } from 'vitest';
import {
  fetchJsonWithTimeout,
  resetPriceFetchDisciplineForTests,
  validUsdPrice,
} from './price-helpers';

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

describe('Retry-After parsing (iter42)', () => {
  function limited(retryAfter: string): typeof fetch {
    return (async () =>
      new Response('{}', {
        status: 429,
        headers: { 'Retry-After': retryAfter },
      })) as unknown as typeof fetch;
  }

  it('refuses hex and scientific values, caps huge plain digits', async () => {
    resetPriceFetchDisciplineForTests();
    const hex = await fetchJsonWithTimeout(
      limited('0x10'),
      'https://retry-a.example.test/x',
    );
    expect(hex.status).toBe('error');
    if (hex.status === 'error') {
      expect(hex.error.retryAfterMs).toBeUndefined();
    }
    resetPriceFetchDisciplineForTests();
    const huge = await fetchJsonWithTimeout(
      limited('9'.repeat(50)),
      'https://retry-b.example.test/x',
    );
    expect(huge.status).toBe('error');
    if (huge.status === 'error') {
      expect(huge.error.retryAfterMs).toBe(300_000);
    }
    resetPriceFetchDisciplineForTests();
    const plain = await fetchJsonWithTimeout(
      limited('120'),
      'https://retry-c.example.test/x',
    );
    expect(plain.status).toBe('error');
    if (plain.status === 'error') {
      expect(plain.error.retryAfterMs).toBe(120_000);
    }
  });
});
