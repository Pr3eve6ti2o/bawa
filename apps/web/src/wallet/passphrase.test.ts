// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  isPassphraseUsed,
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
