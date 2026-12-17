import { describe, expect, it } from 'vitest';
import { hasUnsafeUrlChars, isSafeHttpsUrl } from './safe-url';

describe('iter53 safe https URL', () => {
  it('requires https, a host and no credentials or unsafe characters', () => {
    expect(isSafeHttpsUrl('https://example.com/tx/1')).toBe(true);
    expect(isSafeHttpsUrl('https://trusted.example@evil.example/')).toBe(false);
    expect(isSafeHttpsUrl('http://example.com/')).toBe(false);
    expect(isSafeHttpsUrl('https://example.com\\@evil.example/')).toBe(false);
    expect(isSafeHttpsUrl('javascript:alert(1)')).toBe(false);
    expect(isSafeHttpsUrl('https://example.com/' + 'a'.repeat(3000))).toBe(false);
    expect(hasUnsafeUrlChars('/\\evil.example')).toBe(true);
    expect(hasUnsafeUrlChars('/transactions')).toBe(false);
  });
});
