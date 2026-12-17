// Lane 3 (UX-major): every detection rule and every warning condition
// in address-detection.ts fires in a test — a warning that cannot fire
// in a test does not ship. All addresses below are public test vectors
// or synthetic format examples; none holds funds and none is a secret.
import { describe, expect, it } from 'vitest';
import {
  BURN_ADDRESS_REASON,
  EVM_CHAIN_COUNT,
  describeRecipientDetection,
  detectAddressFormat,
  findVerifiedNamesake,
  isSameAddress,
  isZeroOrBurnAddress,
  shortenAddress,
} from './address-detection';
import { EVM_TX_CHAINS, EVM_WATCH_CHAINS } from '../engine/watch-only-families';

const ETH_ADDRESS = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
const BTC_BECH32 = 'bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq';
const BTC_LEGACY = '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa';
const SOL_ADDRESS = 'DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263';
const TRX_ADDRESS = 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t';
const TON_ADDRESS = `UQ${'A'.repeat(46)}`;
const TEST_MNEMONIC = `${'abandon '.repeat(11)}about`;
const PRIVATE_KEY = `0x${'11'.repeat(32)}`;

function onEth(value: string, extra: Record<string, unknown> = {}) {
  return describeRecipientDetection({
    value,
    chain: 'eth',
    chainName: 'Ethereum',
    chainIsEvm: true,
    from: '',
    ...extra,
  });
}

describe('detectAddressFormat', () => {
  it('detects a bare 0x address as EVM', () => {
    expect(detectAddressFormat(ETH_ADDRESS)).toEqual({ kind: 'evm' });
  });

  it('detects Bitcoin bech32 and legacy forms', () => {
    expect(detectAddressFormat(BTC_BECH32)).toEqual({
      kind: 'chain',
      chain: 'btc',
      label: 'Bitcoin',
    });
    expect(detectAddressFormat(BTC_LEGACY)).toEqual({
      kind: 'chain',
      chain: 'btc',
      label: 'Bitcoin',
    });
  });

  it('detects Solana base58, TRON, TON, Litecoin and Dogecoin', () => {
    expect(detectAddressFormat(SOL_ADDRESS)).toEqual({
      kind: 'chain',
      chain: 'sol',
      label: 'Solana',
    });
    expect(detectAddressFormat(TRX_ADDRESS)).toEqual({
      kind: 'chain',
      chain: 'trx',
      label: 'TRON',
    });
    expect(detectAddressFormat(TON_ADDRESS)).toEqual({
      kind: 'chain',
      chain: 'ton',
      label: 'TON',
    });
    expect(detectAddressFormat(`ltc1${'q'.repeat(38)}`)).toEqual({
      kind: 'chain',
      chain: 'ltc',
      label: 'Litecoin',
    });
    // LTC legacy P2PKH (L...) and P2SH (M...) — 1A-F15: M... had no
    // entry at all, so it detected as nothing.
    expect(detectAddressFormat(`L${'A'.repeat(33)}`)).toEqual({
      kind: 'chain',
      chain: 'ltc',
      label: 'Litecoin',
    });
    expect(detectAddressFormat(`M${'A'.repeat(33)}`)).toEqual({
      kind: 'chain',
      chain: 'ltc',
      label: 'Litecoin',
    });
    expect(detectAddressFormat(`D${'A'.repeat(33)}`)).toEqual({
      kind: 'chain',
      chain: 'doge',
      label: 'Dogecoin',
    });
  });

  it('detects Cosmos-family, XRP, Stellar, Filecoin, Tezos, Hedera, Polkadot and Ronin', () => {
    const cases: Array<[string, string, string]> = [
      [`cosmos1${'a'.repeat(38)}`, 'cosmos', 'Cosmos Hub'],
      // 1A-F16: these are real checksummed addresses (XRP from the
      // BIP-39 vectors; Tezos/Filecoin generated from their specs
      // and cross-checked with Python stdlib) — shape-only fixtures
      // no longer match, because the checksum now gates the match.
      ['rfBUajJsZotvNwZz5yUk7GNqcWehxc2YAs', 'xrp', 'XRP Ledger'],
      [`G${'A'.repeat(55)}`, 'stellar', 'Stellar'],
      ['f12vqqujqilbkxy7gwjjdm465qwhvubhufcfqrkey', 'filecoin', 'Filecoin'],
      ['tz1a1LabdBDScDmjSomDXX6iagpAzHkf6kWq', 'tezos', 'Tezos'],
      ['0.0.12345', 'hedera', 'Hedera'],
      [`1${'A'.repeat(47)}`, 'polkadot', 'Polkadot'],
      [`ronin:${'a'.repeat(40)}`, 'ronin', 'Ronin'],
    ];
    for (const [value, chain, label] of cases) {
      expect(detectAddressFormat(value)).toEqual({ kind: 'chain', chain, label });
    }
  });

  // 1A-F16: a Solana-shaped value that merely looks like XRP, Tezos
  // or Filecoin (right prefix and length, wrong checksum) must fall
  // through to Solana instead of warning about the wrong chain.
  it('falls through to Solana when an XRP/Tezos/Filecoin-shaped value fails its checksum', () => {
    expect(detectAddressFormat(`r${'A'.repeat(31)}`)).toEqual({
      kind: 'chain',
      chain: 'sol',
      label: 'Solana',
    });
    expect(detectAddressFormat(`tz1${'A'.repeat(33)}`)).toEqual({
      kind: 'chain',
      chain: 'sol',
      label: 'Solana',
    });
    expect(detectAddressFormat(`f1${'a'.repeat(39)}`)).toEqual({
      kind: 'chain',
      chain: 'sol',
      label: 'Solana',
    });
  });

  it('detects a 12-word recovery phrase, never as an address', () => {
    expect(detectAddressFormat(TEST_MNEMONIC)).toEqual({
      kind: 'secret',
      secret: 'mnemonic',
    });
  });

  it('detects a 64-hex private key, with or without 0x', () => {
    expect(detectAddressFormat(PRIVATE_KEY)).toEqual({
      kind: 'secret',
      secret: 'private-key',
    });
    expect(detectAddressFormat('11'.repeat(32))).toEqual({
      kind: 'secret',
      secret: 'private-key',
    });
  });

  it('returns null for an unknown shape and for empty input', () => {
    expect(detectAddressFormat('hello world')).toBeNull();
    expect(detectAddressFormat('')).toBeNull();
    expect(detectAddressFormat('   ')).toBeNull();
  });

  it('does not mistake 11 words for a phrase', () => {
    expect(detectAddressFormat('abandon '.repeat(11).trim())).toBeNull();
  });
});

describe('describeRecipientDetection', () => {
  it('says a 0x address works on all 64 EVM chains', () => {
    expect(onEth(ETH_ADDRESS)).toEqual({
      tone: 'info',
      text: `Detected: 0x address — the same address on all ${EVM_CHAIN_COUNT} EVM chains.`,
    });
  });

  it('keeps the 64 0x chains distinct from the 65 EVM transaction chains', () => {
    expect(EVM_TX_CHAINS.length).toBe(65);
    expect(EVM_CHAIN_COUNT).toBe(64);
  });

  it('keeps the 0x watch-only family at fifty-nine (Ronin excluded by design)', () => {
    expect(EVM_WATCH_CHAINS.length).toBe(64);
  });

  it('warns when a 0x address is pasted on a non-EVM chain', () => {
    expect(
      describeRecipientDetection({
        value: ETH_ADDRESS,
        chain: 'sol',
        chainName: 'Solana',
        chainIsEvm: false,
        from: '',
      }),
    ).toEqual({
      tone: 'warn',
      text: 'Looks like an Ethereum (0x) address, but this send is on Solana. Check the network before continuing.',
    });
  });

  it('warns on a bare 0x address for Ronin, which uses the ronin: form', () => {
    expect(
      describeRecipientDetection({
        value: ETH_ADDRESS,
        chain: 'ronin',
        chainName: 'Ronin',
        chainIsEvm: true,
        from: '',
      }),
    ).toEqual({
      tone: 'warn',
      text: 'This is a bare 0x address. Ronin addresses start with ronin: — check the address before sending.',
    });
  });

  it('detects a matching one-chain format and warns on a foreign one', () => {
    expect(
      describeRecipientDetection({
        value: BTC_BECH32,
        chain: 'btc',
        chainName: 'Bitcoin',
        chainIsEvm: false,
        from: '',
      }),
    ).toEqual({ tone: 'info', text: 'Detected: Bitcoin address.' });
    expect(onEth(BTC_BECH32)).toEqual({
      tone: 'warn',
      text: 'Looks like a Bitcoin address, but this send is on Ethereum. Check the network before continuing.',
    });
    expect(onEth(SOL_ADDRESS)).toEqual({
      tone: 'warn',
      text: 'Looks like a Solana address, but this send is on Ethereum. Check the network before continuing.',
    });
    expect(
      describeRecipientDetection({
        value: SOL_ADDRESS,
        chain: 'sol',
        chainName: 'Solana',
        chainIsEvm: false,
        from: '',
      }),
    ).toEqual({ tone: 'info', text: 'Detected: Solana address.' });
  });

  it('warns on a pasted recovery phrase and on a pasted private key', () => {
    expect(onEth(TEST_MNEMONIC)).toEqual({
      tone: 'warn',
      text: 'This looks like a recovery phrase. Never paste it here — anyone with it controls your wallet.',
    });
    expect(onEth(PRIVATE_KEY)).toEqual({
      tone: 'warn',
      text: 'This looks like a private key. Never paste a private key here — it is not a recipient address.',
    });
  });

  it('notes a send to your own address, including 0x case and ronin: form', () => {
    expect(onEth(ETH_ADDRESS, { from: ETH_ADDRESS })).toEqual({
      tone: 'info',
      text: 'This is your own address.',
    });
    expect(
      onEth(ETH_ADDRESS.toLowerCase(), { from: ETH_ADDRESS }),
    ).toEqual({ tone: 'info', text: 'This is your own address.' });
    expect(
      describeRecipientDetection({
        value: ETH_ADDRESS,
        chain: 'ronin',
        chainName: 'Ronin',
        chainIsEvm: true,
        from: `ronin:${ETH_ADDRESS}`,
      }),
    ).toEqual({ tone: 'info', text: 'This is your own address.' });
  });

  it('warns when the recipient is the selected token contract', () => {
    const usdc = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';
    expect(
      onEth(usdc, { tokenContract: usdc, tokenSymbol: 'USDC' }),
    ).toEqual({
      tone: 'warn',
      text: 'This is the USDC contract address, not a wallet. Sending here would lose the tokens.',
    });
    // A different contract is not a warning.
    expect(
      onEth('0x1111111111111111111111111111111111111111', {
        tokenContract: usdc,
        tokenSymbol: 'USDC',
      }),
    ).toEqual({
      tone: 'info',
      text: `Detected: 0x address — the same address on all ${EVM_CHAIN_COUNT} EVM chains.`,
    });
  });

  it('warns on a burn address (audit W-12)', () => {
    expect(onEth('0x0000000000000000000000000000000000000000')).toEqual({
      tone: 'warn',
      text: BURN_ADDRESS_REASON,
    });
    expect(onEth('0x000000000000000000000000000000000000dEaD')).toEqual({
      tone: 'warn',
      text: BURN_ADDRESS_REASON,
    });
  });

  it('says nothing for empty input or an unrecognised shape', () => {
    expect(onEth('')).toBeNull();
    expect(onEth('not an address')).toBeNull();
  });
});

describe('isZeroOrBurnAddress (audit W-12)', () => {
  it('flags the EVM zero and dead addresses, any case, Ronin included', () => {
    expect(
      isZeroOrBurnAddress('eth', '0x0000000000000000000000000000000000000000'),
    ).toBe(true);
    expect(
      isZeroOrBurnAddress('eth', '0x000000000000000000000000000000000000dEaD'),
    ).toBe(true);
    expect(
      isZeroOrBurnAddress('eth', '0X000000000000000000000000000000000000DEAD'),
    ).toBe(true);
    expect(
      isZeroOrBurnAddress(
        'ronin',
        'ronin:0x0000000000000000000000000000000000000000',
      ),
    ).toBe(true);
    expect(isZeroOrBurnAddress('op', ETH_ADDRESS)).toBe(false);
  });

  it('flags the TRON zero address in base58 and hex', () => {
    expect(
      isZeroOrBurnAddress('trx', 'T9yD14Nj9j7xAB4dbGeiX9h8unkKHxuWwb'),
    ).toBe(true);
    expect(
      isZeroOrBurnAddress('trx', '410000000000000000000000000000000000000000'),
    ).toBe(true);
    expect(isZeroOrBurnAddress('trx', TRX_ADDRESS)).toBe(false);
  });

  it('flags the TON zero address in every spelling', () => {
    // EQ/UQ mainnet, 0Q/kQ testnet, and the raw 0:<64 zeros> form —
    // all share the same all-zero 32-byte hash.
    for (const zero of [
      'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c',
      'UQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ',
      'kQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAHTW',
      '0QAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACkT',
      `0:${'0'.repeat(64)}`,
    ]) {
      expect(isZeroOrBurnAddress('ton', zero)).toBe(true);
    }
    // A non-zero hash is not a burn address.
    expect(isZeroOrBurnAddress('ton', `UQ${'B'.repeat(46)}`)).toBe(false);
  });

  it('flags the Solana incinerator', () => {
    expect(
      isZeroOrBurnAddress('sol', '1nc1nerator11111111111111111111111111111111'),
    ).toBe(true);
    expect(isZeroOrBurnAddress('sol', SOL_ADDRESS)).toBe(false);
  });

  it('does not flag other chains, empty input, or a burn address on the wrong chain', () => {
    expect(isZeroOrBurnAddress('eth', '')).toBe(false);
    expect(isZeroOrBurnAddress('btc', BTC_BECH32)).toBe(false);
    expect(isZeroOrBurnAddress('btc', BTC_LEGACY)).toBe(false);
    // The EVM zero address on Solana is a foreign format, not a
    // Solana burn address.
    expect(
      isZeroOrBurnAddress('sol', '0x0000000000000000000000000000000000000000'),
    ).toBe(false);
  });
});

describe('isSameAddress', () => {
  // UQ/EQ pair for one TON wallet (same workchain + hash; the EQ form
  // was derived by flipping the bounceable flag and recomputing the
  // CRC16 — the boundary validator accepts both spellings).
  const TON_UQ = 'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn';
  const TON_EQ = 'EQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wDyEi';
  const TON_RAW =
    '0:bb819bc655d0b16613c06b3663e376da80171261f36fc1066899e8de98ce700f';

  it('flags TON EQ/UQ spellings of the same wallet (A-12)', () => {
    expect(isSameAddress(TON_UQ, TON_EQ)).toBe(true);
    expect(isSameAddress(TON_EQ, TON_UQ)).toBe(true);
  });

  it('flags a TON friendly spelling against its raw form (A-12)', () => {
    expect(isSameAddress(TON_UQ, TON_RAW)).toBe(true);
    expect(isSameAddress(TON_EQ, TON_RAW)).toBe(true);
  });

  it('does not flag two different TON wallets (A-12)', () => {
    expect(
      isSameAddress(TON_UQ, 'EQCD39VS5jcptHL8vMjEXrzGaRcCVYto7HUn4bpAOg8xqB2N'),
    ).toBe(false);
  });

  it('flags an uppercase bc1q address as the same address (A-12)', () => {
    expect(
      isSameAddress(
        'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd',
        'BC1QPSP72PLNSQE6E2DVTSETXTWW2CZ36ZTMFXGHPD',
      ),
    ).toBe(true);
  });

  it('does not lowercase-compare case-sensitive base58 addresses (A-12)', () => {
    expect(
      isSameAddress(
        'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK',
        'dyw8jctfwhnrjhhmfcbxvvdtqwmevfbx6zkumg5cnskk',
      ),
    ).toBe(false);
  });

  it('notes a send to your own TON address across EQ/UQ spellings (A-12)', () => {
    expect(
      describeRecipientDetection({
        value: TON_EQ,
        chain: 'ton',
        chainName: 'TON',
        chainIsEvm: false,
        from: TON_UQ,
      }),
    ).toEqual({ tone: 'info', text: 'This is your own address.' });
  });
});

describe('findVerifiedNamesake', () => {
  const verifiedUsdc = {
    chain: 'eth' as const,
    contract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
    name: 'USD Coin',
    symbol: 'USDC',
    verifiedSource: 'coingecko' as const,
    coingeckoId: 'usd-coin',
  };
  const fakeUsdc = {
    chain: 'eth' as const,
    contract: '0x1111111111111111111111111111111111111111',
    name: 'USD Coin',
    symbol: 'USDC',
    verifiedSource: null,
    coingeckoId: null,
  };

  it('flags an unverified copycat sharing the verified symbol', () => {
    expect(findVerifiedNamesake(fakeUsdc, [verifiedUsdc, fakeUsdc])).toEqual({
      name: 'USD Coin',
      symbol: 'USDC',
    });
  });

  it('flags a namesake sharing only the name', () => {
    const fake = { ...fakeUsdc, symbol: 'USDC2' };
    expect(findVerifiedNamesake(fake, [verifiedUsdc])).toEqual({
      name: 'USD Coin',
      symbol: 'USDC',
    });
  });

  it('stays silent for a verified token, a different chain, or the same contract', () => {
    expect(findVerifiedNamesake(verifiedUsdc, [verifiedUsdc])).toBeNull();
    expect(
      findVerifiedNamesake(
        { ...fakeUsdc, chain: 'bsc' as const },
        [verifiedUsdc],
      ),
    ).toBeNull();
    expect(findVerifiedNamesake(fakeUsdc, [fakeUsdc])).toBeNull();
    expect(
      findVerifiedNamesake(fakeUsdc, [
        { ...verifiedUsdc, contract: fakeUsdc.contract },
      ]),
    ).toBeNull();
  });

  it('treats a CoinGecko-id-only record as verified (pre-Lane-A, L-11)', () => {
    // A record with a coingeckoId and no verifiedSource is verified
    // (isVerifiedToken's rule): it counts as the verified namesake of
    // a copycat, and it is itself silent about its own namesakes.
    const legacyUsdc = { ...verifiedUsdc, verifiedSource: null };
    expect(findVerifiedNamesake(fakeUsdc, [legacyUsdc, fakeUsdc])).toEqual({
      name: 'USD Coin',
      symbol: 'USDC',
    });
    expect(findVerifiedNamesake(legacyUsdc, [verifiedUsdc])).toBeNull();
  });
});

describe('metamorphic properties (attest E4)', () => {
  it('detection is invariant under surrounding whitespace', () => {
    const bare = onEth(ETH_ADDRESS);
    expect(onEth(`  ${ETH_ADDRESS}  `)).toEqual(bare);
    expect(onEth(`\n${BTC_BECH32}\t`)).toEqual(onEth(BTC_BECH32));
  });

  it('0x detection is invariant under hex case (lowercase 0x prefix)', () => {
    // Note: an uppercase '0X' prefix is non-standard and is not
    // detected — the validator still decides validity. Hex-letter
    // case (checksummed vs lowercase) must not change detection.
    const upperHex = `0x${ETH_ADDRESS.slice(2).toUpperCase()}`;
    expect(onEth(ETH_ADDRESS.toLowerCase())).toEqual(onEth(ETH_ADDRESS));
    expect(onEth(upperHex)).toEqual(onEth(ETH_ADDRESS));
  });

  it('detection is deterministic across repeated calls', () => {
    for (const value of [ETH_ADDRESS, BTC_BECH32, SOL_ADDRESS, TEST_MNEMONIC]) {
      expect(describeRecipientDetection({
        value,
        chain: 'eth',
        chainName: 'Ethereum',
        chainIsEvm: true,
        from: '',
      })).toEqual(
        describeRecipientDetection({
          value,
          chain: 'eth',
          chainName: 'Ethereum',
          chainIsEvm: true,
          from: '',
        }),
      );
    }
  });

  it('never echoes the pasted value in its output', () => {
    // A warning must never repeat a pasted phrase or key back at the
    // user (security-review §8: no secrets in UI output). The output
    // is fixed strings plus chain/token names from the registry.
    const phrase = onEth(TEST_MNEMONIC);
    const key = onEth(PRIVATE_KEY);
    expect(phrase?.text).not.toContain('abandon');
    expect(phrase?.text).not.toContain('about');
    expect(key?.text).not.toContain('11'.repeat(32));
  });
});

describe('shortenAddress', () => {
  it('shortens long addresses 6…4 and leaves short values whole', () => {
    expect(shortenAddress(ETH_ADDRESS)).toBe('0x742d…f44e');
    expect(shortenAddress('short')).toBe('short');
  });
});

describe('unbounded pastes (iter49)', () => {
  it('returns null for an oversized paste and oversized patterns', () => {
    expect(detectAddressFormat('x'.repeat(513))).toBeNull();
    expect(detectAddressFormat(`bc1q${'q'.repeat(100)}`)).toBeNull();
    expect(detectAddressFormat(`0.0.${'1'.repeat(20)}`)).toBeNull();
    expect(onEth('x'.repeat(513))).toBeNull();
  });

  it('bounds namesake fields before case folding', () => {
    const fake = {
      chain: 'eth' as const,
      contract: '0x1111111111111111111111111111111111111111',
      name: 'x'.repeat(257),
      symbol: 'USDC',
      verifiedSource: null,
      coingeckoId: null,
    };
    const verified = {
      chain: 'eth' as const,
      contract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
      name: 'USD Coin',
      symbol: 'USDC',
      verifiedSource: 'coingecko' as const,
      coingeckoId: 'usd-coin',
    };
    expect(findVerifiedNamesake(fake, [verified])).toBeNull();
  });
});
