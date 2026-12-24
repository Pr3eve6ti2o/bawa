// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  isPassphraseUsed,
  normalizeMnemonic,
  normalizePassphrase,
  PASSPHRASE_NFKD_MIGRATION_WARNING,
  setPassphraseUsed,
} from './passphrase';

beforeEach(() => {
  localStorage.clear();
});

afterEach(() => {
  vi.restoreAllMocks();
});

describe('passphrase flag', () => {
  it('defaults to false', () => {
    expect(isPassphraseUsed()).toBe(false);
  });

  it('round-trips true and false without storing the passphrase', () => {
    setPassphraseUsed(true);
    expect(isPassphraseUsed()).toBe(true);
    expect(localStorage.getItem('bawa-vault-passphrase-used')).toBe('1');
    setPassphraseUsed(false);
    expect(isPassphraseUsed()).toBe(false);
    expect(localStorage.getItem('bawa-vault-passphrase-used')).toBe('0');
  });

  it('fails open on read and ignores a failed write (Lane B L12)', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('denied');
    });
    expect(isPassphraseUsed()).toBe(false);
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('denied');
    });
    expect(() => setPassphraseUsed(true)).not.toThrow();
  });
});


describe('normalizePassphrase (P1.4)', () => {
  it('composed and decomposed café normalise identically', () => {
    const composed = 'caf\u00e9';
    const decomposed = 'cafe\u0301';
    expect(composed).not.toBe(decomposed);
    expect(normalizePassphrase(composed)).toBe(normalizePassphrase(decomposed));
    expect(normalizePassphrase(composed)).toBe(decomposed);
  });

  it('is idempotent and leaves ASCII untouched', () => {
    expect(normalizePassphrase('TREZOR')).toBe('TREZOR');
    expect(normalizePassphrase('')).toBe('');
    const once = normalizePassphrase('caf\u00e9');
    expect(normalizePassphrase(once)).toBe(once);
  });

  it('migration warning names the composed form (D7)', () => {
    expect(PASSPHRASE_NFKD_MIGRATION_WARNING).toContain('composed-form');
    expect(PASSPHRASE_NFKD_MIGRATION_WARNING).toContain('looks empty');
    expect(PASSPHRASE_NFKD_MIGRATION_WARNING).toContain('not lost');
  });
});

describe('normalizeMnemonic', () => {
  const canonical = `${'abandon '.repeat(11)}about`;
  it('is a no-op on a canonical English phrase', () => {
    expect(normalizeMnemonic(canonical)).toBe(canonical);
  });
  it('folds ideographic, non-breaking and repeated spaces to one space', () => {
    expect(normalizeMnemonic(canonical.split(' ').join('\u3000'))).toBe(canonical);
    expect(normalizeMnemonic(canonical.split(' ').join('\u00a0'))).toBe(canonical);
    expect(normalizeMnemonic(`  ${canonical.split(' ').join('  ')} `)).toBe(canonical);
  });
  it('NFKD-folds fullwidth letters to ASCII', () => {
    const fullwidth = canonical.replace(/[a-z]/g, (c) =>
      String.fromCharCode(c.charCodeAt(0) + 0xfee0),
    );
    expect(normalizeMnemonic(fullwidth)).toBe(canonical);
  });
  it('is idempotent and does not fold case', () => {
    const once = normalizeMnemonic(canonical.split(' ').join('\u3000'));
    expect(normalizeMnemonic(once)).toBe(once);
    expect(normalizeMnemonic('Abandon about')).toBe('Abandon about');
  });
});
