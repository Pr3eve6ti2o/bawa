import { describe, expect, it } from 'vitest';
import {
  identifierSearchMatches,
  identifierSearchPrefixMatches,
  normalizeSearchText,
  searchTextMatches,
} from './search';
import { filterChains } from './chains';
import { resolveTokenByTickerOrName, type TokenRecord } from './tokens';

const SOL_MINT = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
const EVM_CONTRACT = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';
const TON_FRIENDLY = 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c';
const TON_RAW = `0:${'0'.repeat(64)}`;

describe('search text normalisation (iteration 55)', () => {
  it('folds the tugrik sign, accents and sharp s', () => {
    expect(normalizeSearchText('USD₮')).toBe('usdt');
    expect(searchTextMatches('Café Token', 'cafe')).toBe(true);
    expect(searchTextMatches('Cafe\u0301 Token', 'café')).toBe(true);
    expect(searchTextMatches('Straße', 'strasse')).toBe(true);
  });

  it('compact matching removes spacing punctuation', () => {
    expect(searchTextMatches('Bitcoin', 'bit coin')).toBe(true);
    expect(searchTextMatches('BNB Smart Chain', 'bnb smart-chain')).toBe(true);
    expect(searchTextMatches('X Layer', 'x.layer')).toBe(true);
  });

  it('chain search uses the normalised rule', () => {
    expect(filterChains(['btc', 'eth'], 'bit coin')).toEqual(['btc']);
    expect(filterChains(['ton', 'eth'], 'toncoin')).toEqual(['ton']);
  });

  it('token ticker search finds a tugrik symbol by USDT', () => {
    const token: TokenRecord = {
      chain: 'ton',
      contract: TON_FRIENDLY,
      name: 'Tether USD',
      symbol: 'USD₮',
      decimals: 6,
      coingeckoId: null,
      addedAtMs: 0,
    };
    expect(resolveTokenByTickerOrName('usdt', [token])).toEqual([token]);
  });
});

describe('identifier search (iteration 55)', () => {
  it('keeps Solana identifiers exact', () => {
    expect(identifierSearchMatches(SOL_MINT, 'EPjFWdd5Aufq')).toBe(true);
    expect(identifierSearchMatches(SOL_MINT, 'epjfwdd5aufq')).toBe(false);
    expect(identifierSearchPrefixMatches(SOL_MINT, 'EPj')).toBe(true);
    expect(identifierSearchPrefixMatches(SOL_MINT, 'epj')).toBe(false);
    expect(identifierSearchPrefixMatches(SOL_MINT, 'FWdd')).toBe(false);
  });

  it('folds hex and bech32 identifier case', () => {
    expect(identifierSearchMatches(EVM_CONTRACT, '0xa0b86991')).toBe(true);
    expect(
      identifierSearchMatches(
        'bc1qar0srrr7xfkvy5l643lydnwre59gtzzwf5mdq',
        'BC1QAR0S',
      ),
    ).toBe(true);
    expect(
      identifierSearchMatches(
        'cosmos1hsk6jryyqjfhp5dhc55tc9jtckygx0eph6dd02',
        'COSMOS1HSK6',
      ),
    ).toBe(true);
  });

  it('matches TON spellings across raw and friendly forms', () => {
    expect(identifierSearchMatches(TON_FRIENDLY, TON_RAW)).toBe(true);
    expect(identifierSearchMatches(TON_RAW, TON_FRIENDLY)).toBe(true);
    expect(identifierSearchMatches(TON_FRIENDLY, 'EQAAAA')).toBe(true);
    expect(identifierSearchMatches(TON_FRIENDLY, 'eqaaaa')).toBe(false);
  });
});
