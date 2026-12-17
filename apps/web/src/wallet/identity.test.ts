import { describe, expect, it } from 'vitest';
import {
  addressIdentity,
  contractIdentity,
  hashIdentity,
  sameAddress,
  sameContract,
  sameHash,
  tonIdentity,
  watchIdentity,
} from './identity';

const SOL_MINT = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
const SOL_MINT_CASE_VARIANT =
  'epjfwdd5aufqssqem2qn1xzybapc8g4weggkzwytdt1v';
const TON_ZERO_BOUNCEABLE =
  'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c';
const TON_ZERO_NON_BOUNCEABLE =
  'UQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ';
const TON_ZERO_RAW = `0:${'0'.repeat(64)}`;

describe('contractIdentity (iteration 54)', () => {
  it('keeps Solana mints exact: a case variant is another token', () => {
    expect(contractIdentity('sol', SOL_MINT)).toBe(SOL_MINT);
    expect(sameContract('sol', SOL_MINT, SOL_MINT_CASE_VARIANT)).toBe(
      false,
    );
  });

  it('lowercases 0x-hex contracts so checksum casing matches', () => {
    expect(
      sameContract(
        'eth',
        '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
        '0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48',
      ),
    ).toBe(true);
    expect(
      sameContract('starknet', '0x049D36570D4E46f48e99674bd3f3403d', '0x049d36570d4e46f48e99674bd3f3403d'),
    ).toBe(true);
  });

  it('keeps TRON base58check contracts exact', () => {
    expect(
      sameContract(
        'trx',
        'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t',
        'tr7nhqjekqxgtci8q8zy4pl8otszgjlj6t',
      ),
    ).toBe(false);
  });

  it('canonicalises TON Jetton raw and friendly forms together', () => {
    expect(contractIdentity('ton', TON_ZERO_BOUNCEABLE)).toBe(
      TON_ZERO_RAW,
    );
    expect(
      sameContract('ton', TON_ZERO_BOUNCEABLE, TON_ZERO_NON_BOUNCEABLE),
    ).toBe(true);
    expect(sameContract('ton', TON_ZERO_RAW, TON_ZERO_BOUNCEABLE)).toBe(
      true,
    );
  });

  it('does not merge a friendly TON form with a bad CRC', () => {
    const typo = `${TON_ZERO_BOUNCEABLE.slice(0, -1)}d`;
    expect(tonIdentity(typo)).toBeNull();
    expect(sameContract('ton', typo, TON_ZERO_RAW)).toBe(false);
  });
});

describe('addressIdentity (iteration 54)', () => {
  it('merges bech32 and hex spelling variants', () => {
    expect(
      sameAddress(
        'btc',
        'bc1qar0srrr7xfkvy5l643lydnwre59gtzzwf5mdq',
        'BC1QAR0SRRR7XFKVY5L643LYDNWRE59GTZZWF5MDQ',
      ),
    ).toBe(true);
    expect(
      sameAddress('aptos', `0x${'AB'.repeat(32)}`, `0x${'ab'.repeat(32)}`),
    ).toBe(true);
    expect(
      sameAddress('hyperliquid', `0x${'AB'.repeat(20)}`, `0x${'ab'.repeat(20)}`),
    ).toBe(true);
  });

  it('keeps base58 addresses exact', () => {
    expect(sameAddress('sol', SOL_MINT, SOL_MINT_CASE_VARIANT)).toBe(
      false,
    );
    expect(addressIdentity('sol', SOL_MINT)).toBe(SOL_MINT);
  });

  it('canonicalises TON address forms', () => {
    expect(
      sameAddress('ton', TON_ZERO_BOUNCEABLE, TON_ZERO_NON_BOUNCEABLE),
    ).toBe(true);
  });
});

describe('watchIdentity and hashIdentity (iteration 54)', () => {
  it('keys watched wallets by shape, not by blanket lowercase', () => {
    expect(watchIdentity(SOL_MINT)).toBe(SOL_MINT);
    expect(watchIdentity(SOL_MINT_CASE_VARIANT)).toBe(
      SOL_MINT_CASE_VARIANT,
    );
    expect(watchIdentity(`0x${'AB'.repeat(20)}`)).toBe(
      `0x${'ab'.repeat(20)}`,
    );
    expect(watchIdentity(TON_ZERO_BOUNCEABLE)).toBe(TON_ZERO_RAW);
  });

  it('lowercases only hex-shaped hashes', () => {
    expect(sameHash(`0x${'AB'.repeat(32)}`, `0x${'ab'.repeat(32)}`)).toBe(
      true,
    );
    expect(sameHash('AB'.repeat(32), 'ab'.repeat(32))).toBe(true);
    expect(hashIdentity(SOL_MINT)).toBe(SOL_MINT);
    expect(sameHash(SOL_MINT, SOL_MINT_CASE_VARIANT)).toBe(false);
  });
});
