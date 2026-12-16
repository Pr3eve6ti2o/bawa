import { describe, expect, it } from 'vitest';
import { draftStampMatches } from './draft-stamp';

describe('draftStampMatches', () => {
  it('matches the same mode and account', () => {
    expect(draftStampMatches({ devnet: true, account: 0 }, true, 0)).toBe(true);
    expect(draftStampMatches({ devnet: false, account: null }, false, null)).toBe(true);
  });
  it('rejects a mode flip or an account switch', () => {
    expect(draftStampMatches({ devnet: true, account: 0 }, false, 0)).toBe(false);
    expect(draftStampMatches({ devnet: false, account: 0 }, false, 1)).toBe(false);
  });
  it('rejects a legacy unstamped draft', () => {
    expect(draftStampMatches({ recipient: 'x', amount: '9' }, false, 0)).toBe(false);
    expect(draftStampMatches(null, false, 0)).toBe(false);
    expect(draftStampMatches('9', false, 0)).toBe(false);
  });
});
