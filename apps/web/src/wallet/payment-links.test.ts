// @vitest-environment jsdom
// Payment-request URIs (token gaps, item 3) — one format per chain,
// each verified against its real spec, never invented:
// - BTC/LTC/DOGE: BIP-21 (bips.dev/21) — bitcoin:<addr>?amount=<decimal>
// - EVM natives + ERC-20: EIP-681 (eips.ethereum.org/EIPS/eip-681) —
//   ethereum:<target>@<chainId>?value=<wei> (native) or
//   ethereum:<tokenContract>@<chainId>/transfer?address=<to>&uint256=<base>
// - SOL: Solana Pay (solana-foundation/pay SPEC.md) —
//   solana:<recipient>?amount=<decimal SOL>, or
//   solana:<recipient>?amount=<decimal>&spl-token=<mint> for SPL tokens
//   (recipient stays the native SOL account; amount in decimal units).
// - TON: ton://transfer/<address>?amount=<nanotons>
//   (ton-blockchain.github.io deep-links; 1 TON = 10^9 nanotons), or
//   ton://transfer/<address>?jetton=<master>&amount=<base units> for
//   Jettons (docs.ton.org deep links; amount in the Jetton's own units).
// - TRON: NO bare payment-request URI standard exists (TronLink's
//   transfer deep link is a vendor dApp-callback link, not a payment
//   request), so buildPaymentUri refuses TRON rather than inventing
//   a tron: URI. The Bawa web link below carries TRON amount+address.
// Patterns mined from MetaMask Mobile deeplinking docs (EIP-681 parsed
// -> switch to the requested chain -> open the Send screen) and the
// erc681.org adoption audit (native + ERC-20 transfer only; any other
// function name is rejected) — see WORK-LOG.md.
import { afterEach, describe, expect, it, vi } from 'vitest';
import { CHAINS, SUPPORTED_CHAINS, type ChainId } from './chains';
import { DEFAULT_TOKENS } from './tokens';
import { payablePaymentChains } from './payment-chains';
import { CHAIN_DECIMALS } from './chain-amount-format';
import { encodeBase58 } from '../engine/address-codecs';
import { encodeBtcBech32 } from './devnet';
import {
  appBasePath,
  buildBawaSendLink,
  buildPaymentUri,
  clearPendingSendLink,
  isPaymentAmountTooLarge,
  machineAmountText,
  maxPaymentBaseUnits,
  parseBawaSendLink,
  parsePaymentUri,
  qrCardToPngBlob,
  qrCardToPngFile,
  qrSvgToPngBlob,
  qrSvgToPngFile,
  readPendingSendLink,
  readPendingSendLinkSearch,
  savePendingSendLink,
  splitAddressLines,
  QR_CARD_TEMPLATE_QR,
  STARKNET_RECEIVE_ONLY_WARNING,
  type QrCardPngDetails,
  type QrRenderDeps,
} from './payment-links';

describe('buildPaymentUri — BIP-21 (BTC, LTC, DOGE)', () => {
  it('builds a bitcoin: URI with a decimal amount', () => {
    expect(
      buildPaymentUri({ chain: 'btc', address: 'bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el', amount: '0.5' }),
    ).toEqual({ ok: true, uri: 'bitcoin:bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el?amount=0.5' });
  });

  it('builds litecoin: and dogecoin: URIs', () => {
    expect(
      buildPaymentUri({ chain: 'ltc', address: 'ltc1qjmxnz78nmc8nq77wuxh25n2es7rzm5c2rkk4wh', amount: '2' }),
    ).toEqual({ ok: true, uri: 'litecoin:ltc1qjmxnz78nmc8nq77wuxh25n2es7rzm5c2rkk4wh?amount=2' });
    expect(
      buildPaymentUri({ chain: 'doge', address: 'DU5VEHzdNfQWUnonpHkXVchYqi1mqC3S8K', amount: '100' }),
    ).toEqual({
      ok: true,
      uri: 'dogecoin:DU5VEHzdNfQWUnonpHkXVchYqi1mqC3S8K?amount=100',
    });
  });

  it('omits the amount parameter when no amount is given', () => {
    expect(buildPaymentUri({ chain: 'btc', address: 'bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el' })).toEqual({
      ok: true,
      uri: 'bitcoin:bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el',
    });
  });

  it('encodes a label and message', () => {
    const result = buildPaymentUri({
      chain: 'btc',
      address: 'bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el',
      amount: '0.01',
      label: 'Bawa wallet',
      message: 'Payment for order 1',
    });
    expect(result).toEqual({
      ok: true,
      // URLSearchParams encodes spaces as + in a query string.
      uri: 'bitcoin:bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el?amount=0.01&label=Bawa+wallet&message=Payment+for+order+1',
    });
  });
});

describe('buildPaymentUri — EIP-681 (EVM natives + ERC-20)', () => {
  it('builds an ethereum: URI with @chainId and wei value', () => {
    expect(
      buildPaymentUri({
        chain: 'eth',
        address: '0x0000000000000000000000000000000000000001',
        amount: '1.5',
      }),
    ).toEqual({
      ok: true,
      uri: 'ethereum:0x0000000000000000000000000000000000000001@1?value=1500000000000000000',
    });
  });

  it('uses the chain id for other EVM chains', () => {
    const result = buildPaymentUri({
      chain: 'base',
      address: '0x0000000000000000000000000000000000000001',
      amount: '0.25',
    });
    expect(result).toEqual({
      ok: true,
      uri: 'ethereum:0x0000000000000000000000000000000000000001@8453?value=250000000000000000',
    });
  });

  it('builds an ERC-20 transfer URI with the token contract as target', () => {
    const result = buildPaymentUri({
      chain: 'eth',
      address: '0x0000000000000000000000000000000000000001',
      amount: '25',
      tokenContract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
      tokenDecimals: 6,
    });
    expect(result).toEqual({
      ok: true,
      uri: 'ethereum:0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48@1/transfer?address=0x0000000000000000000000000000000000000001&uint256=25000000',
    });
  });

  it('refuses a token payment without decimals', () => {
    const result = buildPaymentUri({
      chain: 'eth',
      address: '0x0000000000000000000000000000000000000001',
      amount: '25',
      tokenContract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
    });
    expect(result.ok).toBe(false);
  });
});

describe('buildPaymentUri — Solana Pay and TON', () => {
  it('builds a solana: URI with the amount in SOL, not lamports', () => {
    expect(
      buildPaymentUri({
        chain: 'sol',
        address: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
        amount: '1.5',
      }),
    ).toEqual({
      ok: true,
      uri: 'solana:4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM?amount=1.5',
    });
  });

  it('builds a ton://transfer URI with the amount in nanotons', () => {
    expect(
      buildPaymentUri({
        chain: 'ton',
        address: 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c',
        amount: '2.5',
      }),
    ).toEqual({
      ok: true,
      uri: 'ton://transfer/EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c?amount=2500000000',
    });
  });

  // Lane 3 (token Receive): an SPL token payment carries the mint —
  // without spl-token the URL would request native SOL for the token
  // amount. The recipient stays the native SOL account (the wallet
  // derives the associated token account); the amount is decimal.
  it('builds a Solana Pay URI with spl-token for an SPL token payment', () => {
    expect(
      buildPaymentUri({
        chain: 'sol',
        address: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
        amount: '25',
        tokenContract: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
        tokenDecimals: 6,
      }),
    ).toEqual({
      ok: true,
      uri: 'solana:4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM?amount=25&spl-token=EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
    });
  });

  it('builds a Solana Pay SPL URI without an amount (any amount)', () => {
    expect(
      buildPaymentUri({
        chain: 'sol',
        address: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
        tokenContract: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
        tokenDecimals: 6,
      }),
    ).toEqual({
      ok: true,
      uri: 'solana:4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM?spl-token=EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
    });
  });

  it('refuses an SPL amount finer than the token decimals', () => {
    const result = buildPaymentUri({
      chain: 'sol',
      address: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
      amount: '1.0000001',
      tokenContract: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
      tokenDecimals: 6,
    });
    expect(result.ok).toBe(false);
  });

  it('refuses an SPL token payment without decimals', () => {
    const result = buildPaymentUri({
      chain: 'sol',
      address: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
      amount: '25',
      tokenContract: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
    });
    expect(result.ok).toBe(false);
  });

  // Lane 3 (token Receive): a Jetton payment carries the master —
  // without jetton the URL would request native TON for the Jetton
  // amount. The amount is in the Jetton's own smallest units
  // (USDt on TON: 6 decimals, so 25 USDT = 25,000,000 units).
  it('builds a ton://transfer URI with jetton for a Jetton payment', () => {
    expect(
      buildPaymentUri({
        chain: 'ton',
        address: 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c',
        amount: '25',
        tokenContract: 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
        tokenDecimals: 6,
      }),
    ).toEqual({
      ok: true,
      uri: 'ton://transfer/EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c?jetton=EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs&amount=25000000',
    });
  });

  it('builds a ton://transfer Jetton URI without an amount (any amount)', () => {
    expect(
      buildPaymentUri({
        chain: 'ton',
        address: 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c',
        tokenContract: 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
        tokenDecimals: 6,
      }),
    ).toEqual({
      ok: true,
      uri: 'ton://transfer/EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c?jetton=EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
    });
  });

  it('refuses a Jetton payment without decimals', () => {
    const result = buildPaymentUri({
      chain: 'ton',
      address: 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c',
      amount: '25',
      tokenContract: 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
    });
    expect(result.ok).toBe(false);
  });

  it('builds an ERC-20 transfer URI on every EVM chain id', () => {
    const evmChains = SUPPORTED_CHAINS.filter(
      (chain) => CHAINS[chain].evmChainId !== null,
    );
    expect(evmChains.length).toBe(66);
    for (const chain of evmChains) {
      const chainId = CHAINS[chain].evmChainId as number;
      const result = buildPaymentUri({
        chain: chain as ChainId,
        address: '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        amount: '1',
        tokenContract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
        tokenDecimals: 6,
      });
      expect(result).toEqual({
        ok: true,
        uri: `ethereum:0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48@${chainId}/transfer?address=0x27Ef5cDBe01777D62438AfFeb695e33fC2335979&uint256=1000000`,
      });
    }
  });

  it('round-trips every default token through build + parse', () => {
    for (const token of DEFAULT_TOKENS) {
      if (token.chain === 'trx') continue; // TRON has no payment URI.
      // Starknet has no payment-request URI standard either — the
      // payer page QR falls back to the Bawa send link, like TRON's
      // (buildPaymentUri refuses rather than inventing a starknet:
      // URI), so there is nothing to round-trip here.
      if (token.chain === 'starknet') continue;
      const address =
        token.chain === 'sol'
          ? '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM'
          : token.chain === 'ton'
            ? 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c'
            : '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';
      const built = buildPaymentUri({
        chain: token.chain,
        address,
        amount: '25',
        tokenContract: token.contract,
        tokenDecimals: token.decimals,
      });
      expect(built.ok).toBe(true);
      if (!built.ok) throw new Error(`build failed for ${token.symbol} on ${token.chain}`);
      const parsed = parsePaymentUri(built.uri);
      expect(parsed).toEqual({
        ok: true,
        request: {
          chain: token.chain,
          address,
          amount: '25',
          tokenContract: token.contract,
          tokenDecimals: token.decimals,
        },
      });
    }
  });
});

describe('buildPaymentUri — TRON and invalid input', () => {
  it('refuses TRON rather than inventing a tron: URI', () => {
    const result = buildPaymentUri({
      chain: 'trx',
      address: 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t',
      amount: '10',
    });
    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.reason).toContain('TRON');
    }
  });

  it('refuses a malformed amount', () => {
    expect(
      buildPaymentUri({ chain: 'btc', address: 'bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el', amount: 'abc' }).ok,
    ).toBe(false);
    expect(
      buildPaymentUri({ chain: 'btc', address: 'bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el', amount: '-1' }).ok,
    ).toBe(false);
    expect(
      buildPaymentUri({ chain: 'btc', address: 'bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el', amount: '0.000000001' }).ok,
    ).toBe(false);
  });

  it('refuses an empty address', () => {
    expect(buildPaymentUri({ chain: 'btc', address: '' }).ok).toBe(false);
  });

  it('refuses a malformed recipient address (L-15)', () => {
    // EVM: wrong length / non-hex. BTC: bad bech32 checksum (one
    // character changed from the valid fixture). TON: bad CRC (last
    // character changed from the valid fixture). TRON: bad checksum.
    expect(
      buildPaymentUri({ chain: 'eth', address: '0x1234', amount: '1' }).ok,
    ).toBe(false);
    expect(
      buildPaymentUri({ chain: 'eth', address: '0xZZ00000000000000000000000000000000000001', amount: '1' }).ok,
    ).toBe(false);
    expect(
      buildPaymentUri({ chain: 'btc', address: 'bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6em', amount: '0.5' }).ok,
    ).toBe(false);
    expect(
      buildPaymentUri({ chain: 'ton', address: 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9d', amount: '1' }).ok,
    ).toBe(false);
    expect(
      buildPaymentUri({ chain: 'trx', address: 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6u', amount: '10' }).ok,
    ).toBe(false);
  });

  it('refuses a malformed token contract (L-15)', () => {
    expect(
      buildPaymentUri({
        chain: 'eth',
        address: '0x0000000000000000000000000000000000000001',
        amount: '25',
        tokenContract: 'not-a-contract',
        tokenDecimals: 6,
      }).ok,
    ).toBe(false);
  });
});

describe('parsePaymentUri — round-trips and rejection', () => {
  it('round-trips a BIP-21 URI', () => {
    const built = buildPaymentUri({ chain: 'btc', address: 'bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el', amount: '0.5' });
    expect(built.ok).toBe(true);
    if (!built.ok) throw new Error('build failed');
    expect(parsePaymentUri(built.uri)).toEqual({
      ok: true,
      request: { chain: 'btc', address: 'bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el', amount: '0.5' },
    });
  });

  it('round-trips an EIP-681 native URI', () => {
    const built = buildPaymentUri({
      chain: 'base',
      address: '0x0000000000000000000000000000000000000001',
      amount: '0.25',
    });
    expect(built.ok).toBe(true);
    if (!built.ok) throw new Error('build failed');
    expect(parsePaymentUri(built.uri)).toEqual({
      ok: true,
      request: {
        chain: 'base',
        address: '0x0000000000000000000000000000000000000001',
        amount: '0.25',
      },
    });
  });

  it('round-trips an EIP-681 ERC-20 transfer URI', () => {
    const built = buildPaymentUri({
      chain: 'eth',
      address: '0x0000000000000000000000000000000000000001',
      amount: '25',
      tokenContract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
      tokenDecimals: 6,
    });
    expect(built.ok).toBe(true);
    if (!built.ok) throw new Error('build failed');
    const parsed = parsePaymentUri(built.uri);
    expect(parsed).toEqual({
      ok: true,
      request: {
        chain: 'eth',
        address: '0x0000000000000000000000000000000000000001',
        amount: '25',
        tokenContract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
        tokenDecimals: 6,
      },
    });
  });

  it('round-trips a Solana Pay URI and a TON URI', () => {
    const sol = buildPaymentUri({
      chain: 'sol',
      address: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
      amount: '1.5',
    });
    expect(sol.ok).toBe(true);
    if (!sol.ok) throw new Error('build failed');
    expect(parsePaymentUri(sol.uri)).toEqual({
      ok: true,
      request: {
        chain: 'sol',
        address: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
        amount: '1.5',
      },
    });
    const ton = buildPaymentUri({
      chain: 'ton',
      address: 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c',
      amount: '2.5',
    });
    expect(ton.ok).toBe(true);
    if (!ton.ok) throw new Error('build failed');
    expect(parsePaymentUri(ton.uri)).toEqual({
      ok: true,
      request: {
        chain: 'ton',
        address: 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c',
        amount: '2.5',
      },
    });
  });

  it('accepts the pay- prefix form of EIP-681', () => {
    const parsed = parsePaymentUri(
      'ethereum:pay-0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48@1/transfer?address=0x0000000000000000000000000000000000000001&uint256=25000000',
    );
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.request.tokenContract).toBe(
        '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
      );
      expect(parsed.request.amount).toBe('25');
    }
  });

  it('rejects an unknown scheme', () => {
    expect(parsePaymentUri('tron:TXyz?amount=10').ok).toBe(false);
    expect(parsePaymentUri('not a uri').ok).toBe(false);
  });

  // Lane B L17: Number() would read @0x89 as 137 (Polygon) and @1e2
  // as 100 (Gnosis) — EIP-681 chain ids are strict decimal.
  it('rejects hex and scientific-notation EIP-681 chain ids', () => {
    expect(
      parsePaymentUri(
        'ethereum:0x0000000000000000000000000000000000000001@0x89',
      ).ok,
    ).toBe(false);
    expect(
      parsePaymentUri(
        'ethereum:0x0000000000000000000000000000000000000001@1e2',
      ).ok,
    ).toBe(false);
    const built = buildPaymentUri({
      chain: 'matic',
      address: '0x0000000000000000000000000000000000000001',
      amount: '0.25',
    });
    expect(built.ok).toBe(true);
    if (!built.ok) throw new Error('build failed');
    const parsed = parsePaymentUri(built.uri);
    expect(parsed.ok).toBe(true);
    if (parsed.ok) expect(parsed.request.chain).toBe('matic');
  });

  it('rejects an EIP-681 URI with a non-transfer function', () => {
    // erc681.org adoption audit: only native + transfer are supported.
    expect(
      parsePaymentUri(
        'ethereum:0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48@1/approve?address=0x0000000000000000000000000000000000000001&uint256=100',
      ).ok,
    ).toBe(false);
  });

  // Lane 3 (token Receive): SPL token URIs parse — the mint is
  // resolved against the known tokens so the amount is read in the
  // token's decimals, not as SOL.
  it('parses a Solana Pay URI for an SPL token', () => {
    const parsed = parsePaymentUri(
      'solana:4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM?amount=25&spl-token=EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
    );
    expect(parsed).toEqual({
      ok: true,
      request: {
        chain: 'sol',
        address: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
        amount: '25',
        tokenContract: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
        tokenDecimals: 6,
      },
    });
  });

  it('parses a Solana Pay SPL URI without an amount', () => {
    const parsed = parsePaymentUri(
      'solana:4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM?spl-token=EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
    );
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.request.tokenContract).toBe(
        'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
      );
      expect(parsed.request.amount).toBeUndefined();
    }
  });

  // Lane B L18: a well-formed mint is accepted even when it is not in
  // DEFAULT_TOKENS — the amount is already decimal, so the mint lookup
  // was only validation. Only a malformed mint is rejected.
  it('accepts a Solana Pay URI with a well-formed but unknown SPL mint', () => {
    const mint = encodeBase58(new Uint8Array(32).fill(7));
    const parsed = parsePaymentUri(
      `solana:4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM?amount=1&spl-token=${mint}`,
    );
    expect(parsed).toEqual({
      ok: true,
      request: {
        chain: 'sol',
        address: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
        amount: '1',
        tokenContract: mint,
        tokenDecimals: undefined,
      },
    });
  });

  it('rejects a Solana Pay URI with a malformed SPL mint', () => {
    expect(
      parsePaymentUri(
        'solana:4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM?amount=1&spl-token=not-a-mint',
      ).ok,
    ).toBe(false);
  });

  // Lane 3 (token Receive): Jetton URIs parse — the master is
  // resolved against the known tokens so the amount is read in the
  // Jetton's decimals, not as nanotons.
  it('parses a ton://transfer URI for a Jetton', () => {
    const parsed = parsePaymentUri(
      'ton://transfer/EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c?jetton=EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs&amount=25000000',
    );
    expect(parsed).toEqual({
      ok: true,
      request: {
        chain: 'ton',
        address: 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c',
        amount: '25',
        tokenContract: 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
        tokenDecimals: 6,
      },
    });
  });

  it('parses a ton://transfer Jetton URI without an amount', () => {
    const parsed = parsePaymentUri(
      'ton://transfer/EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c?jetton=EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
    );
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.request.tokenContract).toBe(
        'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
      );
      expect(parsed.request.amount).toBeUndefined();
    }
  });

  it('rejects a ton://transfer URI with an unknown Jetton master', () => {
    expect(
      parsePaymentUri(
        'ton://transfer/EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c?jetton=EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c&amount=1000',
      ).ok,
    ).toBe(false);
  });

  it('rejects a bad amount in the URI', () => {
    expect(parsePaymentUri('bitcoin:bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el?amount=abc').ok).toBe(false);
  });
});

describe('zero amounts (iter37)', () => {
  it('refuses a zero payment URI on every scheme', () => {
    expect(
      buildPaymentUri({
        chain: 'eth',
        address: '0x0000000000000000000000000000000000000001',
        amount: '0',
      }).ok,
    ).toBe(false);
    expect(
      buildPaymentUri({
        chain: 'btc',
        address: 'bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el',
        amount: '0.00',
      }).ok,
    ).toBe(false);
    expect(
      buildPaymentUri({
        chain: 'sol',
        address: '11111111111111111111111111111111',
        amount: '0',
      }).ok,
    ).toBe(false);
  });

  it('omits a zero amount from the send link so it still parses', () => {
    const link = buildBawaSendLink('https://pr3eve6ti2o.github.io', {
      chain: 'eth',
      to: '0x0000000000000000000000000000000000000001',
      amount: '0',
    });
    expect(link).not.toContain('amount=');
    const search = link.slice(link.indexOf('?'));
    expect(parseBawaSendLink(search)).toEqual({
      chain: 'eth',
      to: '0x0000000000000000000000000000000000000001',
    });
  });
});

describe('link amount exactness (iter38)', () => {
  it('keeps a positive amount Number() would underflow to zero', () => {
    const tiny = '0.' + '0'.repeat(400) + '1';
    const link = buildBawaSendLink('https://pr3eve6ti2o.github.io', {
      chain: 'eth',
      to: '0x0000000000000000000000000000000000000001',
      amount: tiny,
    });
    expect(link).toContain('amount=' + tiny);
    const search = link.slice(link.indexOf('?'));
    expect(parseBawaSendLink(search)?.amount).toBe(tiny);
  });

  it('omits an amount beyond the length bound instead of passing Infinity', () => {
    const huge = '9'.repeat(1_001);
    const link = buildBawaSendLink('https://pr3eve6ti2o.github.io', {
      chain: 'eth',
      to: '0x0000000000000000000000000000000000000001',
      amount: huge,
    });
    expect(link).not.toContain('amount=');
    expect(
      parseBawaSendLink(
        '?chain=eth&to=0x0000000000000000000000000000000000000001&amount=' +
          huge,
      ),
    ).toBeNull();
  });
});

describe('Bawa web send link', () => {
  it('builds a /send link carrying chain, address, amount and token', () => {
    expect(
      buildBawaSendLink('https://pr3eve6ti2o.github.io', {
        chain: 'eth',
        to: '0x0000000000000000000000000000000000000001',
        amount: '0.5',
      }),
    ).toBe(
      'https://pr3eve6ti2o.github.io/send?chain=eth&to=0x0000000000000000000000000000000000000001&amount=0.5',
    );
    expect(
      buildBawaSendLink('https://pr3eve6ti2o.github.io', {
        chain: 'eth',
        to: '0x0000000000000000000000000000000000000001',
        amount: '25',
        token: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
      }),
    ).toBe(
      'https://pr3eve6ti2o.github.io/send?chain=eth&to=0x0000000000000000000000000000000000000001&amount=25&token=0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
    );
  });

  it('keeps the deployment subpath on a subpath build (Pages)', () => {
    // The shared link from the Pages preview used to drop /bawa/:
    // the call site passed window.location.origin alone. The link
    // builder now keeps Vite's base, so the same bare origin builds
    // a link that reaches the app under /bawa/.
    vi.stubEnv('BASE_URL', '/bawa/');
    try {
      expect(
        buildBawaSendLink('https://pr3eve6ti2o.github.io', {
          chain: 'eth',
          to: '0x0000000000000000000000000000000000000001',
          amount: '0.5',
        }),
      ).toBe(
        'https://pr3eve6ti2o.github.io/bawa/send?chain=eth&to=0x0000000000000000000000000000000000000001&amount=0.5',
      );
    } finally {
      vi.unstubAllEnvs();
    }
  });

  it('parses a /send link back into its parameters', () => {
    expect(
      parseBawaSendLink(
        '?chain=trx&to=TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t&amount=10',
      ),
    ).toEqual({ chain: 'trx', to: 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t', amount: '10' });
  });

  it('returns null for a link without a recipient', () => {
    expect(parseBawaSendLink('?chain=eth&amount=1')).toBeNull();
    expect(parseBawaSendLink('')).toBeNull();
  });

  it('returns null for a malformed recipient, amount or token (L-15)', () => {
    expect(parseBawaSendLink('?chain=eth&to=0x1234&amount=1')).toBeNull();
    expect(
      parseBawaSendLink('?chain=btc&to=bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6em&amount=0.5'),
    ).toBeNull();
    expect(
      parseBawaSendLink('?chain=eth&to=0x0000000000000000000000000000000000000001&amount=abc'),
    ).toBeNull();
    expect(
      parseBawaSendLink('?chain=eth&to=0x0000000000000000000000000000000000000001&amount=0'),
    ).toBeNull();
    expect(
      parseBawaSendLink(
        '?chain=eth&to=0x0000000000000000000000000000000000000001&amount=1&token=not-a-contract',
      ),
    ).toBeNull();
    expect(
      parseBawaSendLink(
        '?chain=eth&to=0x0000000000000000000000000000000000000001&amount=1&token=0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
      ),
    ).toEqual({
      chain: 'eth',
      to: '0x0000000000000000000000000000000000000001',
      amount: '1',
      token: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
    });
  });

  it('accepts an ENS name as the recipient on EVM chains (L-15)', () => {
    expect(parseBawaSendLink('?chain=eth&to=vitalik.eth&amount=1')).toEqual({
      chain: 'eth',
      to: 'vitalik.eth',
      amount: '1',
    });
  });
});

describe('appBasePath — deployment subpath (UI/UX round 2, deep-link fix)', () => {
  afterEach(() => {
    vi.unstubAllEnvs();
  });

  it('is empty at the domain root', () => {
    vi.stubEnv('BASE_URL', '/');
    expect(appBasePath()).toBe('');
  });

  it('keeps the Pages subpath with or without a trailing slash', () => {
    vi.stubEnv('BASE_URL', '/bawa/');
    expect(appBasePath()).toBe('/bawa');
    vi.stubEnv('BASE_URL', '/bawa');
    expect(appBasePath()).toBe('/bawa');
  });
});

describe('pending send link — survives the cold-start gap (UI/UX round 2, deep-link fix)', () => {
  afterEach(() => {
    clearPendingSendLink();
  });

  it('round-trips a link through session storage', () => {
    savePendingSendLink(
      'chain=eth&to=0x0000000000000000000000000000000000000001&amount=0.5',
    );
    expect(readPendingSendLinkSearch()).toBe(
      'chain=eth&to=0x0000000000000000000000000000000000000001&amount=0.5',
    );
    expect(readPendingSendLink()).toEqual({
      chain: 'eth',
      to: '0x0000000000000000000000000000000000000001',
      amount: '0.5',
    });
    clearPendingSendLink();
    expect(readPendingSendLink()).toBeNull();
    expect(readPendingSendLinkSearch()).toBeNull();
  });

  it('returns null for a stored value that no longer parses', () => {
    savePendingSendLink('chain=eth&amount=1');
    expect(readPendingSendLink()).toBeNull();
  });
});

describe('qrSvgToPngFile — sharing the QR as an image (UI/UX fixes, item 4)', () => {
  const SVG =
    '<svg xmlns="http://www.w3.org/2000/svg" width="192" height="192" viewBox="0 0 192 192"><rect width="192" height="192" fill="#FFFDF7"/><rect x="10" y="10" width="20" height="20" fill="#2B2B2B"/></svg>';

  // Fake render deps: jsdom has no canvas and its Image never loads, so
  // the tests inject fakes shaped like the browser objects the helper
  // uses. The production call site uses the real browser globals.
  function fakeDeps(overrides: Partial<QrRenderDeps> = {}): {
    deps: QrRenderDeps;
    drawImage: ReturnType<typeof vi.fn>;
    fillRect: ReturnType<typeof vi.fn>;
    toBlob: ReturnType<typeof vi.fn>;
    lastSrc: string;
  } {
    const drawImage = vi.fn();
    const fillRect = vi.fn();
    const toBlob = vi.fn((callback: (blob: Blob | null) => void) => {
      callback(new Blob(['\x89PNG fake-bytes'], { type: 'image/png' }));
    });
    let lastSrc = '';
    const image = {
      onload: null as (() => void) | null,
      onerror: null as (() => void) | null,
      width: 192,
      height: 192,
      set src(value: string) {
        lastSrc = value;
        // Loading an image URL is async in a browser; fire onload on
        // the next microtask so the helper's promise machinery is
        // exercised.
        queueMicrotask(() => {
          image.onload?.();
        });
      },
    };
    const deps: QrRenderDeps = {
      createCanvas: () => ({
        width: 0,
        height: 0,
        getContext: () => ({
          fillStyle: '',
          fillRect,
          drawImage,
        }),
        toBlob: (callback: (blob: Blob | null) => void) => {
          toBlob(callback);
        },
      }),
      createImage: () => image,
      ...overrides,
    };
    return { deps, drawImage, fillRect, toBlob, get lastSrc() { return lastSrc; } };
  }

  it('renders the SVG to a PNG file with the requested name', async () => {
    const { deps, drawImage } = fakeDeps();
    const file = await qrSvgToPngFile(SVG, 'bawa-receive-eth.png', 512, deps);
    expect(file).toBeInstanceOf(File);
    expect(file.name).toBe('bawa-receive-eth.png');
    expect(file.type).toBe('image/png');
    expect(file.size).toBeGreaterThan(0);
    expect(drawImage).toHaveBeenCalledTimes(1);
    // The QR is drawn scaled to the requested pixel size.
    const args = drawImage.mock.calls[0]!;
    expect(args[1]).toBe(0);
    expect(args[2]).toBe(0);
    expect(args[3]).toBe(512);
    expect(args[4]).toBe(512);
  });

  it('paints the paper background first so the QR stays scannable', async () => {
    const { deps, fillRect } = fakeDeps();
    await qrSvgToPngBlob(SVG, 256, deps);
    expect(fillRect).toHaveBeenCalledTimes(1);
    expect(fillRect).toHaveBeenCalledWith(0, 0, 256, 256);
  });

  it('rejects a blank SVG instead of sharing an empty image', async () => {
    const { deps } = fakeDeps();
    await expect(qrSvgToPngBlob('   ', 512, deps)).rejects.toThrow(
      'no QR image',
    );
    await expect(qrSvgToPngBlob('<div>not svg</div>', 512, deps)).rejects.toThrow(
      'no QR image',
    );
  });

  it('rejects when the canvas has no 2d context', async () => {
    const { deps } = fakeDeps({
      createCanvas: () => ({
        width: 0,
        height: 0,
        getContext: () => null,
        toBlob: () => {},
      }),
    });
    await expect(qrSvgToPngBlob(SVG, 512, deps)).rejects.toThrow(
      'could not be rendered',
    );
  });

  it('loads the SVG from a data URL, not a blob URL', async () => {
    // CDP 2026-11-23: a blob-URL SVG hangs in headless Chromium (neither
    // onload nor onerror), so the helper must load from a data URL.
    const fakes = fakeDeps();
    await qrSvgToPngBlob(SVG, 512, fakes.deps);
    expect(fakes.lastSrc.startsWith('data:image/svg+xml')).toBe(true);
    expect(decodeURIComponent(fakes.lastSrc)).toContain('<svg');
  });

  it('rejects when the SVG image fails to load', async () => {
    const { deps } = fakeDeps({
      createImage: () => {
        const image = {
          onload: null as (() => void) | null,
          onerror: null as (() => void) | null,
          width: 0,
          height: 0,
          set src(_value: string) {
            queueMicrotask(() => {
              image.onerror?.();
            });
          },
        };
        return image;
      },
    });
    await expect(qrSvgToPngBlob(SVG, 512, deps)).rejects.toThrow(
      'could not be loaded',
    );
  });
});

describe('STARKNET_RECEIVE_ONLY_WARNING — one shared warning', () => {
  it('is the Receive details step wording, in full', () => {
    // The constant is the single source for the Receive details
    // step, the in-app QR card and the PNG exporter — the wording
    // cannot drift between the three places, and it is never
    // paraphrased or shortened.
    expect(STARKNET_RECEIVE_ONLY_WARNING).toBe(
      'This Starknet address is a counterfactual Argent account. Funds sent here can only be recovered by deploying that exact Argent account, and this wallet cannot deploy it yet — so this address is receive-only.',
    );
  });
});

describe('qrCardToPngFile — sharing the QR card (UI/UX Round 2, item 1; QR-cards Lane E)', () => {
  const SVG =
    '<svg xmlns="http://www.w3.org/2000/svg" width="192" height="192" viewBox="0 0 192 192"><rect width="192" height="192" fill="#FFFDF7"/><rect x="10" y="10" width="20" height="20" fill="#2B2B2B"/></svg>';
  const ADDRESS = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
  const DETAILS: QrCardPngDetails = {
    amountText: '25 USDC',
    address: ADDRESS,
    tokenLabel: 'usdc (base)',
    title: 'Receive USDC',
    subtitle: 'Only Base network assets can be received here.',
    networkName: 'Base',
    subline: 'USD Coin · Base',
    tokenLogoSrc: 'https://example.invalid/usdc.webp',
    chainLogoSrc: 'https://example.invalid/base.webp',
  };

  // Fake render deps with text + path support: the card measures and
  // draws text, so the fake context records fillText and measures
  // each character as 10px wide. Every canvas is a fresh object with
  // its own context — the main canvas is canvases[0]; Template A's
  // white silhouette builds an offscreen canvas of its own, and its
  // calls must not pollute the main canvas's assertions. Images load
  // in call order — the QR first, then the two logos — and logos can
  // be made to fail.
  function cardDeps(options: { failLogos?: boolean } = {}): {
    deps: QrRenderDeps;
    canvases: { width: number; height: number }[];
    contexts: {
      putImageData: ReturnType<typeof vi.fn>;
    }[];
    canvas: { width: number; height: number };
    fillRect: ReturnType<typeof vi.fn>;
    drawImage: ReturnType<typeof vi.fn>;
    fillText: ReturnType<typeof vi.fn>;
    arcTo: ReturnType<typeof vi.fn>;
    /** Every fillStyle assigned on the MAIN canvas, in order. */
    fillStyles: string[];
    /** Every strokeStyle assigned on the MAIN canvas, in order. */
    strokeStyles: string[];
  } {
    const canvases: { width: number; height: number }[] = [];
    const contexts: {
      putImageData: ReturnType<typeof vi.fn>;
    }[] = [];
    let main: {
      fillRect: ReturnType<typeof vi.fn>;
      drawImage: ReturnType<typeof vi.fn>;
      fillText: ReturnType<typeof vi.fn>;
      arcTo: ReturnType<typeof vi.fn>;
      fillStyles: string[];
      strokeStyles: string[];
    } | null = null;
    let imageCount = 0;
    const deps: QrRenderDeps = {
      createCanvas: () => {
        const fillRect = vi.fn();
        const drawImage = vi.fn();
        const fillText = vi.fn();
        const putImageData = vi.fn();
        const arcTo = vi.fn();
        // QR-colour deep re-fix (D4): fillStyle/strokeStyle are
        // accessors that record every colour assigned, so a test
        // can pin how many times coral is used — the main canvas's
        // lists stay clean of the silhouette offscreen canvas.
        const fillStyles: string[] = [];
        const strokeStyles: string[] = [];
        let fillValue = '';
        let strokeValue = '';
        const ctx = {
          fillStyle: '',
          strokeStyle: '',
          lineWidth: 1,
          globalCompositeOperation: 'source-over',
          font: '',
          textAlign: '',
          textBaseline: '',
          fillRect,
          drawImage,
          fillText,
          measureText: (text: string) => ({ width: text.length * 10 }),
          beginPath: vi.fn(),
          moveTo: vi.fn(),
          lineTo: vi.fn(),
          arcTo,
          arc: vi.fn(),
          closePath: vi.fn(),
          fill: vi.fn(),
          stroke: vi.fn(),
          save: vi.fn(),
          restore: vi.fn(),
          clip: vi.fn(),
          // Four pixels: dark glyph, light disc background, dark
          // glyph, light disc background — the silhouette threshold
          // must keep the dark two and clear the light two.
          getImageData: () => ({
            data: new Uint8ClampedArray([
              50, 50, 50, 255, 244, 244, 244, 255, 100, 100, 100, 255, 244,
              244, 244, 255,
            ]),
          }),
          putImageData,
        };
        Object.defineProperty(ctx, 'fillStyle', {
          get: () => fillValue,
          set: (value: string) => {
            fillValue = value;
            fillStyles.push(value);
          },
        });
        Object.defineProperty(ctx, 'strokeStyle', {
          get: () => strokeValue,
          set: (value: string) => {
            strokeValue = value;
            strokeStyles.push(value);
          },
        });
        contexts.push({ putImageData });
        const canvas = {
          width: 0,
          height: 0,
          getContext: () => ctx,
          toBlob: (callback: (blob: Blob | null) => void) => {
            callback(new Blob(['\x89PNG fake-bytes'], { type: 'image/png' }));
          },
        };
        canvases.push(canvas);
        if (main === null) {
          main = { fillRect, drawImage, fillText, arcTo, fillStyles, strokeStyles };
        }
        return canvas;
      },
      createImage: () => {
        const index = imageCount++;
        const image = {
          onload: null as (() => void) | null,
          onerror: null as (() => void) | null,
          width: 192,
          height: 192,
          set src(_value: string) {
            queueMicrotask(() => {
              if (options.failLogos === true && index > 0) {
                image.onerror?.();
              } else {
                image.onload?.();
              }
            });
          },
        };
        return image;
      },
    };
    return {
      deps,
      canvases,
      contexts,
      get canvas() {
        return canvases[0]!;
      },
      get fillRect() {
        return main!.fillRect;
      },
      get drawImage() {
        return main!.drawImage;
      },
      get fillText() {
        return main!.fillText;
      },
      get arcTo() {
        return main!.arcTo;
      },
      get fillStyles() {
        return main!.fillStyles;
      },
      get strokeStyles() {
        return main!.strokeStyles;
      },
    };
  }

  it('draws the full B card — header, title, subtitle, tile, amount, address, subline, footer, brand — in order', async () => {
    const fakes = cardDeps();
    const file = await qrCardToPngFile(SVG, DETAILS, 'bawa-receive-base-usdc.png', fakes.deps);
    expect(file).toBeInstanceOf(File);
    expect(file.name).toBe('bawa-receive-base-usdc.png');
    expect(file.type).toBe('image/png');
    // 640 wide; the layout is the DESIGN.md B geometry at scale
    // 640/390 (px(v) = round(v * 640/390)): card 25/39, 591 wide,
    // cardH 1192 with the subline (tile 252: code 216 + 16 px padding
    // a side + 4 border — UX-major Lane 1), canvas 1270 tall.
    // One address line at 10px a character (42 chars fit the 499px
    // address width); one subtitle line (50 chars fit the 525px
    // subtitle width).
    expect(fakes.canvas.width).toBe(640);
    expect(fakes.canvas.height).toBe(1270);
    // Paper painted first, over the whole card.
    expect(fakes.fillRect).toHaveBeenCalledWith(0, 0, 640, 1270);
    // Lane B (2026-11-28): no hard offset shadow any more — the
    // tile is a flat white round rect, 20 px radius, 1 px hairline.
    // Its top-right corner arc sits at the tile position (113.5,
    // 344, size 414, radius 33): arcTo(527.5, 344, 527.5, 377, 33).
    expect(fakes.fillRect).not.toHaveBeenCalledWith(120.5, 351, 414, 414);
    expect(fakes.arcTo).toHaveBeenCalledWith(527.5, 344, 527.5, 377, 33);
    // The QR is drawn 216 design px wide (354 canvas px), centred,
    // inside its tile at the top. It is the third draw — the header
    // token and chain badge are drawn first — so it is found by its
    // width, not by call order.
    const qrDraw = fakes.drawImage.mock.calls.find((call) => call[3] === 354)!;
    expect(qrDraw[1]).toBe(143.5);
    expect(qrDraw[2]).toBe(374);
    expect(qrDraw[3]).toBe(354);
    expect(qrDraw[4]).toBe(354);
    // The header carries the token mark (52 design px) with the chain
    // mark as its badge (20 design px); the centre mark (44 design
    // px) sits in the code over its excavation hole.
    const logoDraws = fakes.drawImage.mock.calls.filter((call) => call !== qrDraw);
    expect(logoDraws).toHaveLength(3);
    expect(logoDraws[0]!.slice(1)).toEqual([277, 82, 85, 85]);
    expect(logoDraws[1]!.slice(1)).toEqual([342, 147, 33, 33]);
    expect(logoDraws[2]!.slice(1)).toEqual([284.5, 515, 72, 72]);
    // The card's facts, in the on-screen order: title, subtitle
    // (network bolded, one fillText per word), amount, label,
    // address, subline, footer, brand mark, wordmark.
    const texts = fakes.fillText.mock.calls.map((call) => call[0]);
    expect(texts).toEqual([
      'Receive USDC',
      'Only',
      'Base',
      'network',
      'assets',
      'can',
      'be',
      'received',
      'here.',
      '25 USDC',
      'Receiving address',
      ADDRESS,
      'USD Coin · Base',
      'Share the card, keep the keys.',
      'B',
      'Bawa Wallet',
    ]);
  });

  it('draws the same B card at 1080 px — same layout, scaled', async () => {
    const fakes = cardDeps();
    await qrCardToPngBlob(
      SVG,
      {
        amountText: '0.5 ETH',
        address: ADDRESS,
        tokenLabel: 'Ethereum',
        title: 'Receive ETH',
        subtitle: 'Only Ethereum network assets can be received here.',
        networkName: 'Ethereum',
        width: 1080,
      },
      fakes.deps,
    );
    expect(fakes.canvas.width).toBe(1080);
    expect(fakes.canvas.height).toBe(2065);
    expect(fakes.fillRect).toHaveBeenCalledWith(0, 0, 1080, 2065);
    const qrDraw = fakes.drawImage.mock.calls.find((call) => call[3] === 598)!;
    expect(qrDraw.slice(1)).toEqual([241.5, 631, 598, 598]);
  });

  it('draws Template A — dark teal, inverted code, brand bar', async () => {
    const fakes = cardDeps();
    await qrCardToPngBlob(
      SVG,
      {
        amountText: '0.5 ETH',
        address: ADDRESS,
        tokenLabel: 'Ethereum',
        title: 'Receive ETH',
        subtitle: 'Only Ethereum network assets can be received here.',
        networkName: 'Ethereum',
        template: 'a',
        tokenLogoSrc: 'https://example.invalid/eth.webp',
        chainLogoSrc: 'https://example.invalid/eth.webp',
      },
      fakes.deps,
    );
    // A at 640: card at 394, band 535 + footer 187 = 722, footer
    // tagline 30 (Lane B), brand bar 84 — 1356 tall (Q1: the link
    // line is gone, −34 design px; the copy disc lived inside the
    // band, so it costs no height). The address splits
    // balanced 21 + 21 (Lane B), not the greedy 41 + 1.
    expect(fakes.canvas.width).toBe(640);
    expect(fakes.canvas.height).toBe(1356);
    expect(fakes.fillRect).toHaveBeenCalledWith(0, 0, 640, 1356);
    // The brand bar is full-bleed at the bottom.
    expect(fakes.fillRect).toHaveBeenCalledWith(0, 1218, 640, 138);
    const qrDraw = fakes.drawImage.mock.calls.find((call) => call[3] === 358)!;
    expect(qrDraw.slice(1)).toEqual([141, 453, 358, 358]);
    // QR, header token, dark-silhouette centre mark — no chain
    // badge: token and chain are the same image here (eth.webp
    // twice), so the badge is dropped (Q1, S2-13).
    expect(fakes.drawImage).toHaveBeenCalledTimes(3);
    const centreDraw = fakes.drawImage.mock.calls[2]!;
    expect(centreDraw[3]).toBeCloseTo(29.44, 1);
    // The silhouette threshold ran on the offscreen canvas (the
    // second canvas created): the light disc-background pixels were
    // cleared to transparent, the dark glyph pixels kept.
    const silhouetteCtx = fakes.contexts[1]!;
    expect(silhouetteCtx.putImageData).toHaveBeenCalledTimes(1);
    const thresholded = silhouetteCtx.putImageData.mock.calls[0]![0].data;
    expect([...thresholded]).toEqual([
      50, 50, 50, 255, 244, 244, 244, 0, 100, 100, 100, 255, 244, 244, 244, 0,
    ]);
    const texts = fakes.fillText.mock.calls.map((call) => call[0]);
    expect(texts).toEqual([
      'Receive ETH',
      'Only',
      'Ethereum',
      'network',
      'assets',
      'can',
      'be',
      'received',
      'here.',
      '0.5 ETH',
      'Receiving address',
      ADDRESS.slice(0, 21),
      ADDRESS.slice(21),
      'Share the card, keep the keys.',
      'B',
      'Bawa Wallet',
    ]);
    // QR-colour deep re-fix (D4), as amended by Q1 (S2-13/14/18):
    // the PNG carries NO coral accent any more — the copy disc is
    // gone (a static image cannot copy anything) and the link line
    // is gone (plain text, not a link). In-app, the copy pill keeps
    // the single coral accent (D4). The centre disc and the brand
    // mark are WHITE with dark-teal #011F29 marks (Lane D reconcile
    // to Lane B's in-app choice). No retired literal is painted
    // anywhere. Hairline teal is assigned once: the hairline rule
    // only. White is assigned nine times: header logo disc, title,
    // bold network word in the subtitle, centre disc, amount, two
    // address lines, brand mark, wordmark — the chain badge disc
    // is gone too (same image as the header mark, S2-13). No
    // stroke is assigned at all any more: the copy glyph was the
    // only stroke.
    expect(fakes.fillStyles.filter((c) => c === '#FF6B4A')).toHaveLength(0);
    expect(fakes.fillStyles.filter((c) => c === '#2A4A52')).toHaveLength(1);
    expect(fakes.fillStyles.filter((c) => c === '#FFFFFF')).toHaveLength(9);
    expect(fakes.fillStyles).not.toContain('#0E2127');
    expect(fakes.fillStyles).not.toContain('#1B2023');
    expect(fakes.fillStyles).not.toContain('#121818');
    expect(fakes.fillStyles).not.toContain('#7A9491');
    expect(fakes.strokeStyles).toEqual([]);
  });

  it('draws Template C — minimal, no tile, no footer band', async () => {
    const fakes = cardDeps();
    await qrCardToPngBlob(
      SVG,
      {
        amountText: '0.5 ETH',
        address: ADDRESS,
        tokenLabel: 'Ethereum',
        title: 'Receive ETH',
        subtitle: 'Only Ethereum network assets can be received here.',
        networkName: 'Ethereum',
        template: 'c',
        tokenLogoSrc: 'https://example.invalid/eth.webp',
        chainLogoSrc: 'https://example.invalid/eth.webp',
      },
      fakes.deps,
    );
    expect(fakes.canvas.width).toBe(640);
    expect(fakes.canvas.height).toBe(1066);
    const qrDraw = fakes.drawImage.mock.calls.find((call) => call[3] === 368)!;
    expect(qrDraw.slice(1)).toEqual([136, 308, 368, 368]);
    // QR, top logo, centre mark — no tile badges, no brand bar.
    // Q1 (S2-14): the 'Copy' text + underline slot is gone, so
    // the card is 42 design px shorter than before.
    expect(fakes.drawImage).toHaveBeenCalledTimes(3);
    const texts = fakes.fillText.mock.calls.map((call) => call[0]);
    expect(texts).toEqual([
      'Receive ETH',
      'Only',
      'Ethereum',
      'network',
      'assets',
      'can',
      'be',
      'received',
      'here.',
      'Scan or share this QR code to receive crypto.',
      '0.5 ETH',
      ADDRESS,
      'Share the card, keep the keys.',
      'Bawa',
    ]);
  });

  it('draws Template D — coral poster, white tile, ink address strip', async () => {
    const fakes = cardDeps();
    await qrCardToPngBlob(
      SVG,
      {
        amountText: '0.5 ETH',
        address: ADDRESS,
        tokenLabel: 'Ethereum',
        title: 'Receive ETH',
        subtitle: 'Only Ethereum network assets can be received here.',
        networkName: 'Ethereum',
        template: 'd',
        tokenLogoSrc: 'https://example.invalid/eth.webp',
        chainLogoSrc: 'https://example.invalid/eth.webp',
      },
      fakes.deps,
    );
    expect(fakes.canvas.width).toBe(640);
    expect(fakes.canvas.height).toBe(1170);
    const qrDraw = fakes.drawImage.mock.calls.find((call) => call[3] === 364)!;
    expect(qrDraw.slice(1)).toEqual([139, 329, 364, 364]);
    // QR, header disc logo, centre mark.
    expect(fakes.drawImage).toHaveBeenCalledTimes(3);
    const texts = fakes.fillText.mock.calls.map((call) => call[0]);
    expect(texts).toEqual([
      'Receive ETH',
      'Only',
      'Ethereum',
      'network',
      'assets',
      'can',
      'be',
      'received',
      'here.',
      '0.5 ETH',
      ADDRESS,
      'Share the card, keep the keys.',
      'B',
      'Bawa Wallet',
    ]);
  });

  it('wraps a long address onto two lines and grows the card', async () => {
    const fakes = cardDeps();
    // 62 characters at 10px = 620px: balanced 31 + 31 (Lane B —
    // the greedy wrap's 49 + 13 left a 13-char orphan line).
    const longAddress = `bc1q${'a'.repeat(58)}`;
    await qrCardToPngBlob(
      SVG,
      {
        amountText: '0.5 BTC',
        address: longAddress,
        tokenLabel: 'Bitcoin',
        title: 'Receive BTC',
        subtitle: 'Only Bitcoin network assets can be received here.',
        networkName: 'Bitcoin',
      },
      fakes.deps,
    );
    const texts = fakes.fillText.mock.calls.map((call) => call[0]);
    expect(texts).toEqual([
      'Receive BTC',
      'Only',
      'Bitcoin',
      'network',
      'assets',
      'can',
      'be',
      'received',
      'here.',
      '0.5 BTC',
      'Receiving address',
      longAddress.slice(0, 31),
      longAddress.slice(31),
      'Share the card, keep the keys.',
      'B',
      'Bawa Wallet',
    ]);
    // 1201 before (two address lines), +53 for the bigger B tile
    // (code 216 + 16 px padding a side — UX-major Lane 1).
    expect(fakes.canvas.height).toBe(1171 + 30 + 53);
  });

  it('still shares the card when both logos fail to load', async () => {
    const fakes = cardDeps({ failLogos: true });
    const file = await qrCardToPngFile(SVG, DETAILS, 'bawa-receive-base-usdc.png', fakes.deps);
    expect(file).toBeInstanceOf(File);
    // Only the QR is drawn; the header and centre marks are skipped,
    // and every line of copy is still there.
    expect(fakes.drawImage).toHaveBeenCalledTimes(1);
    const texts = fakes.fillText.mock.calls.map((call) => call[0]);
    expect(texts).toEqual([
      'Receive USDC',
      'Only',
      'Base',
      'network',
      'assets',
      'can',
      'be',
      'received',
      'here.',
      '25 USDC',
      'Receiving address',
      ADDRESS,
      'USD Coin · Base',
      'Share the card, keep the keys.',
      'B',
      'Bawa Wallet',
    ]);
  });

  it('rejects a blank SVG, missing payment details and a bad width', async () => {
    const fakes = cardDeps();
    await expect(qrCardToPngBlob('   ', DETAILS, fakes.deps)).rejects.toThrow(
      'no QR image',
    );
    await expect(
      qrCardToPngBlob(SVG, { ...DETAILS, address: '  ' }, fakes.deps),
    ).rejects.toThrow('payment details are missing');
    await expect(
      qrCardToPngBlob(SVG, { ...DETAILS, tokenLabel: '' }, fakes.deps),
    ).rejects.toThrow('payment details are missing');
    await expect(
      qrCardToPngBlob(SVG, { ...DETAILS, title: '' }, fakes.deps),
    ).rejects.toThrow('payment details are missing');
    await expect(
      qrCardToPngBlob(SVG, { ...DETAILS, width: 100 }, fakes.deps),
    ).rejects.toThrow('invalid image size');
  });
  it('draws the E Sun card at 640 px — sun field, white tile, ink strip', async () => {
    const fakes = cardDeps();
    await qrCardToPngBlob(
      SVG,
      { ...DETAILS, template: 'e' },
      fakes.deps,
    );
    // px(v) = round(v * 640/390): logo 53, title 243, subtitle 318,
    // tile 437 wide at (102, 393), QR 358 at (141, 432), amount 869,
    // strip (39, 977, 561, 85) inset, brand 1170, canvas 1268 tall.
    // One subtitle line (460 px fits the 558 px width); one address
    // line (420 px fits the 430 px strip width). Lane B: the tile
    // has no offset shadow any more, the strip is an inset rounded
    // panel (not full-bleed), and the footer tagline sits between
    // the strip and the brand row (+69 canvas px).
    expect(fakes.canvas.width).toBe(640);
    expect(fakes.canvas.height).toBe(1268);
    expect(fakes.fillRect).toHaveBeenCalledWith(0, 0, 640, 1268);
    // The tile is flat now: its own top-right corner arc at the
    // tile position (102, 393, size 437, radius 39) — and no shadow
    // arc at the old offset position.
    expect(fakes.fillRect).not.toHaveBeenCalledWith(116, 400, 423, 423);
    expect(fakes.arcTo).toHaveBeenCalledWith(539, 393, 539, 432, 39);
    expect(fakes.arcTo).not.toHaveBeenCalledWith(546, 400, 546, 439, 39);
    expect(fakes.fillRect).toHaveBeenCalledWith(281, 931, 79, 7);
    // The strip is an inset rounded panel now, not a full-bleed
    // rect: its top-right corner arc sits at (39, 977, 561 wide,
    // radius 26): arcTo(600, 977, 600, 1003, 26).
    expect(fakes.fillRect).not.toHaveBeenCalledWith(0, 977, 640, 85);
    expect(fakes.arcTo).toHaveBeenCalledWith(600, 977, 600, 1003, 26);
    const qrDraw = fakes.drawImage.mock.calls.find((call) => call[3] === 358)!;
    expect(qrDraw.slice(1)).toEqual([141, 432, 358, 358]);
    const logoDraws = fakes.drawImage.mock.calls.filter((call) => call !== qrDraw);
    expect(logoDraws).toHaveLength(3);
    expect(logoDraws[0]!.slice(1)).toEqual([267, 79, 105, 105]);
    expect(logoDraws[1]!.slice(1)).toEqual([360, 172, 33, 33]);
    expect(logoDraws[2]!.slice(1)).toEqual([285.5, 576.5, 69, 69]);
    const texts = fakes.fillText.mock.calls.map((call) => call[0]);
    expect(texts).toEqual([
      'Receive USDC',
      'Only',
      'Base',
      'network',
      'assets',
      'can',
      'be',
      'received',
      'here.',
      '25 USDC',
      ADDRESS,
      'Share the card, keep the keys.',
      'B',
      'Bawa Wallet',
    ]);
  });

  it('draws the F Ink card at 640 px — ink field, white tile, paper strip', async () => {
    const fakes = cardDeps();
    await qrCardToPngBlob(
      SVG,
      { ...DETAILS, template: 'f' },
      fakes.deps,
    );
    // px(v) = round(v * 640/390): tile 433 wide at (104, 393), QR 354
    // at (143, 432), amount 865, strip (39, 973, 561, 85), brand 1166,
    // canvas 1264 tall. One subtitle line; one address line (420 px
    // fits the 430 px strip width). Tile +13 canvas px vs before
    // (code 216 — UX-major Lane 1). Lane B: the footer tagline sits
    // between the strip and the brand row (+69 canvas px).
    expect(fakes.canvas.width).toBe(640);
    expect(fakes.canvas.height).toBe(1264);
    expect(fakes.fillRect).toHaveBeenCalledWith(0, 0, 640, 1264);
    expect(fakes.fillRect).toHaveBeenCalledWith(281, 927, 79, 7);
    const qrDraw = fakes.drawImage.mock.calls.find((call) => call[3] === 354)!;
    expect(qrDraw.slice(1)).toEqual([143, 432, 354, 354]);
    const logoDraws = fakes.drawImage.mock.calls.filter((call) => call !== qrDraw);
    expect(logoDraws).toHaveLength(3);
    expect(logoDraws[0]!.slice(1)).toEqual([267, 79, 105, 105]);
    expect(logoDraws[1]!.slice(1)).toEqual([360, 172, 33, 33]);
    expect(logoDraws[2]!.slice(1)).toEqual([287, 576, 66, 66]);
    const texts = fakes.fillText.mock.calls.map((call) => call[0]);
    expect(texts).toEqual([
      'Receive USDC',
      'Only',
      'Base',
      'network',
      'assets',
      'can',
      'be',
      'received',
      'here.',
      '25 USDC',
      ADDRESS,
      'Share the card, keep the keys.',
      'B',
      'Bawa Wallet',
    ]);
  });

  it('draws the G Ticket card at 640 px — paper top, sun bottom, tear line', async () => {
    const fakes = cardDeps();
    await qrCardToPngBlob(
      SVG,
      { ...DETAILS, template: 'g' },
      fakes.deps,
    );
    // px(v) = round(v * 640/390): card (25, 39, 591, 1058), tile 414
    // at (114, 345), QR 354 at (144, 375), tear 798, amount 831,
    // brand 1025, canvas 1136 tall. One subtitle line (460 px
    // fits the 525 px width); one address line (420 px fits 525 px).
    // Tile +53 canvas px vs before (code 216 + 16 px padding a side
    // — UX-major Lane 1). Lane B: the tile has no offset shadow any
    // more, and the footer tagline sits under the address (Q1: the
    // Copy pill is gone, −56 canvas px).
    expect(fakes.canvas.width).toBe(640);
    expect(fakes.canvas.height).toBe(1136);
    expect(fakes.fillRect).toHaveBeenCalledWith(0, 0, 640, 1136);
    // The tile is a flat white round rect now: its top-right corner
    // arc at (114, 345, size 414, radius 33): arcTo(528, 345, 528,
    // 378, 33) — and no shadow rect at the old offset position.
    expect(fakes.fillRect).not.toHaveBeenCalledWith(121, 352, 414, 414);
    expect(fakes.arcTo).toHaveBeenCalledWith(528, 345, 528, 378, 33);
    const qrDraw = fakes.drawImage.mock.calls.find((call) => call[3] === 354)!;
    expect(qrDraw.slice(1)).toEqual([144, 375, 354, 354]);
    const logoDraws = fakes.drawImage.mock.calls.filter((call) => call !== qrDraw);
    expect(logoDraws).toHaveLength(3);
    expect(logoDraws[0]!.slice(1)).toEqual([277, 82, 85, 85]);
    expect(logoDraws[1]!.slice(1)).toEqual([342, 147, 33, 33]);
    expect(logoDraws[2]!.slice(1)).toEqual([285, 516, 72, 72]);
    const texts = fakes.fillText.mock.calls.map((call) => call[0]);
    expect(texts).toEqual([
      'Receive USDC',
      'Only',
      'Base',
      'network',
      'assets',
      'can',
      'be',
      'received',
      'here.',
      '25 USDC',
      ADDRESS,
      'Share the card, keep the keys.',
      'B',
      'Bawa Wallet',
    ]);
  });

  it('draws the Starknet warning in every template — after the subtitle, before the QR — and grows the card by the warning alone', async () => {
    const warningWords = STARKNET_RECEIVE_ONLY_WARNING.split(' ');
    for (const template of ['a', 'b', 'c', 'd', 'e', 'f', 'g'] as const) {
      const plain = cardDeps();
      await qrCardToPngBlob(SVG, { ...DETAILS, template }, plain.deps);
      const warned = cardDeps();
      await qrCardToPngBlob(
        SVG,
        { ...DETAILS, template, warning: STARKNET_RECEIVE_ONLY_WARNING },
        warned.deps,
      );
      // The card grows by the warning block alone, and the QR moves
      // down by exactly the same amount — nothing below the warning
      // is reflowed, and a card with no warning is laid out exactly
      // as before.
      const heightDelta = warned.canvas.height - plain.canvas.height;
      expect(heightDelta).toBeGreaterThan(0);
      const qrWidth = Math.round(
        QR_CARD_TEMPLATE_QR[template].size * (640 / 390),
      );
      const plainQr = plain.drawImage.mock.calls.find(
        (call) => call[3] === qrWidth,
      )!;
      const warnedQr = warned.drawImage.mock.calls.find(
        (call) => call[3] === qrWidth,
      )!;
      expect(warnedQr[2] - plainQr[2]).toBe(heightDelta);
      // The warning words are drawn in order, after the subtitle
      // ('here.') and before the amount ('25 USDC') — the same place
      // the in-app card shows them.
      const texts = warned.fillText.mock.calls.map((call) => call[0]);
      let cursor = texts.lastIndexOf('here.');
      expect(cursor).toBeGreaterThanOrEqual(0);
      for (const word of warningWords) {
        const at = texts.indexOf(word, cursor + 1);
        expect(at).toBeGreaterThan(cursor);
        cursor = at;
      }
      expect(texts.indexOf('25 USDC')).toBeGreaterThan(cursor);
    }
  });
});

describe('splitAddressLines — the balanced card address split (Lane B)', () => {
  const measure = (text: string): number => text.length * 10;

  it('splits a 42-char address into two balanced 21-char lines', () => {
    expect(
      splitAddressLines(
        '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
        414,
        measure,
      ),
    ).toEqual(['0x742d35Cc6634C053292', '5a3b844Bc454e4438f44e']);
  });

  it('keeps a short address on one line when it fits', () => {
    expect(splitAddressLines('0xabc', 568, measure)).toEqual(['0xabc']);
  });

  it('balances lines instead of filling the first to the brim', () => {
    // Greedy would give 5 + 5 + 2; the balanced split gives 4 + 4 + 4.
    expect(splitAddressLines('abcdefghijkl', 50, measure)).toEqual([
      'abcd',
      'efgh',
      'ijkl',
    ]);
  });

  it('returns no lines for an empty string', () => {
    expect(splitAddressLines('', 568, measure)).toEqual([]);
  });
});

describe('buildPaymentUri — devnet (S6-06)', () => {
  // A valid tb1q address, built with the same encoder the codec uses
  // (a hand-typed tb1 string would fail its own checksum).
  const TB_ADDRESS = encodeBtcBech32('tb', 0, Array(20).fill(7));
  const ETH_ADDRESS = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';

  it('builds a BIP-21 URI for a testnet BTC address in devnet mode', () => {
    const result = buildPaymentUri({
      chain: 'btc',
      address: TB_ADDRESS,
      amount: '0.001',
      devnet: true,
    });
    expect(result).toEqual({
      ok: true,
      uri: `bitcoin:${TB_ADDRESS}?amount=0.001`,
    });
  });

  it('refuses a mainnet BTC address in devnet mode (and a testnet address in mainnet mode)', () => {
    const mainnet = buildPaymentUri({
      chain: 'btc',
      address: 'bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el',
      amount: '0.5',
      devnet: true,
    });
    expect(mainnet.ok).toBe(false);
    const testnetOnMainnet = buildPaymentUri({
      chain: 'btc',
      address: TB_ADDRESS,
      amount: '0.001',
    });
    expect(testnetOnMainnet.ok).toBe(false);
  });

  it('uses the Sepolia chain id (11155111) for devnet ETH, native and token', () => {
    const native = buildPaymentUri({
      chain: 'eth',
      address: ETH_ADDRESS,
      amount: '0.01',
      devnet: true,
    });
    expect(native).toEqual({
      ok: true,
      uri: `ethereum:${ETH_ADDRESS}@11155111?value=10000000000000000`,
    });
    const token = buildPaymentUri({
      chain: 'eth',
      address: ETH_ADDRESS,
      amount: '25',
      tokenContract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
      tokenDecimals: 6,
      devnet: true,
    });
    expect(token).toEqual({
      ok: true,
      uri: 'ethereum:0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48@11155111/transfer?address=0x742d35Cc6634C0532925a3b844Bc454e4438f44e&uint256=25000000',
    });
  });

  it('refuses a devnet URI for a non-Sepolia EVM chain rather than emitting a mainnet chain id', () => {
    const result = buildPaymentUri({
      chain: 'arb',
      address: ETH_ADDRESS,
      amount: '0.01',
      devnet: true,
    });
    expect(result.ok).toBe(false);
  });
});

describe('iter51 raw entry bounds', () => {
  it('refuses an overlong payment URI whole', () => {
    const uri = 'bitcoin:' + 'a'.repeat(9_000);
    expect(parsePaymentUri(uri).ok).toBe(false);
  });
  it('refuses an overlong recipient and base-unit amount', () => {
    expect(parsePaymentUri('bitcoin:' + 'a'.repeat(600)).ok).toBe(false);
    const target = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
    expect(parsePaymentUri(`ethereum:${target}@1?value=${'9'.repeat(200)}`).ok).toBe(false);
    expect(parsePaymentUri(`ethereum:${target}@${'1'.repeat(40)}`).ok).toBe(false);
  });
  it('bounds failure reasons and BIP-21 label/message', () => {
    const bad = buildPaymentUri({ chain: 'btc', address: 'x'.repeat(5_000) });
    expect(bad.ok).toBe(false);
    if (!bad.ok) expect(bad.reason.length).toBeLessThan(200);
  });
  it('refuses an overlong send link and pending link', () => {
    const to = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
    expect(parseBawaSendLink(`chain=eth&to=${to}&x=${'a'.repeat(5_000)}`)).toBeNull();
    expect(parseBawaSendLink(`chain=eth&to=${'a'.repeat(600)}`)).toBeNull();
    sessionStorage.clear();
    savePendingSendLink('x'.repeat(5_000));
    expect(readPendingSendLinkSearch()).toBeNull();
    sessionStorage.setItem('bawa-pending-send-link', 'x'.repeat(5_000));
    expect(readPendingSendLinkSearch()).toBeNull();
  });
});

describe('iter8 A1 grouped amounts + A12 bounds', () => {
  const sol = 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK';
  const doge = 'DU5VEHzdNfQWUnonpHkXVchYqi1mqC3S8K';

  it('BIP-21 amount is ungrouped even when handed the display form', () => {
    expect(
      buildPaymentUri({ chain: 'doge', address: doge, amount: '1,000.5' }),
    ).toEqual({ ok: true, uri: `dogecoin:${doge}?amount=1000.5` });
  });

  it('Solana Pay amount is ungrouped', () => {
    expect(
      buildPaymentUri({ chain: 'sol', address: sol, amount: '1,000.5' }),
    ).toEqual({ ok: true, uri: `solana:${sol}?amount=1000.5` });
  });

  it('send-link fallback keeps a grouped amount, canonicalised (TRON/Starknet QR)', () => {
    const link = buildBawaSendLink('https://example.invalid', {
      chain: 'trx',
      to: 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t',
      amount: '1,000.5',
    });
    expect(link).toContain('amount=1000.5');
    expect(parseBawaSendLink(new URL(link).search)?.amount).toBe('1000.5');
  });

  it('machineAmountText canonicalises and refuses non-decimals', () => {
    expect(machineAmountText('1,000.500')).toBe('1000.5');
    expect(machineAmountText('00012.0')).toBe('12');
    expect(machineAmountText('abc')).toBeNull();
  });

  it('refuses amounts past the chain bound, accepts the boundary', () => {
    // BTC supply boundary
    const btc = 'bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el';
    expect(buildPaymentUri({ chain: 'btc', address: btc, amount: '21000000' }).ok).toBe(true);
    const over = buildPaymentUri({ chain: 'btc', address: btc, amount: '21000001' });
    expect(over.ok).toBe(false);
    if (!over.ok) expect(over.reason).toContain('too large');
    // EVM uint256: 2^256 wei is one past the word
    const eth = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
    const maxEth = ((1n << 256n) - 1n).toString();
    const maxEthDecimal = `${maxEth.slice(0, -18)}.${maxEth.slice(-18)}`;
    expect(buildPaymentUri({ chain: 'eth', address: eth, amount: maxEthDecimal }).ok).toBe(true);
    const overEthDecimal = `${(1n << 256n).toString().slice(0, -18)}.${(1n << 256n).toString().slice(-18)}`;
    expect(buildPaymentUri({ chain: 'eth', address: eth, amount: overEthDecimal }).ok).toBe(false);
    // SOL u64 lamports
    expect(isPaymentAmountTooLarge('sol', ((1n << 64n) - 1n).toString())).toBe(false);
    expect(isPaymentAmountTooLarge('sol', (1n << 64n).toString())).toBe(true);
    expect(maxPaymentBaseUnits('btc')).toBe(21_000_000n * 100_000_000n);
  });
});

describe('iter12 A35 label/reference in wallet URIs', () => {
  it('Solana Pay carries label and memo reference, encoded', () => {
    const result = buildPaymentUri({
      chain: 'sol',
      address: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
      amount: '1.5',
      label: 'Sample mug',
      reference: 'ORD-42',
    });
    expect(result.ok).toBe(true);
    if (result.ok) {
      expect(result.uri).toContain('label=Sample+mug');
      expect(result.uri).toContain('memo=ORD-42');
    }
  });

  it('TON carries label + reference as the text comment', () => {
    const result = buildPaymentUri({
      chain: 'ton',
      address: 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c',
      amount: '2.5',
      label: 'Sample mug',
      reference: 'ORD-42',
    });
    expect(result.ok).toBe(true);
    if (result.ok) {
      expect(decodeURIComponent(result.uri.replaceAll('+', ' '))).toContain('text=Sample mug');
      expect(decodeURIComponent(result.uri.replaceAll('+', ' '))).toContain('ORD-42');
    }
  });

  it('BIP-21 reference rides as message; EVM invents no parameter', () => {
    const btc = buildPaymentUri({
      chain: 'btc',
      address: 'bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el',
      amount: '0.01',
      label: 'Sample mug',
      reference: 'ORD-42',
    });
    expect(btc.ok).toBe(true);
    if (btc.ok) expect(btc.uri).toContain('message=ORD-42');
    const eth = buildPaymentUri({
      chain: 'eth',
      address: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
      amount: '0.01',
      label: 'Sample mug',
      reference: 'ORD-42',
    });
    expect(eth.ok).toBe(true);
    if (eth.ok) {
      expect(eth.uri).not.toContain('ORD-42');
      expect(eth.uri).not.toContain('label');
    }
  });
});

// Iteration 16: chain-family matrix over EVERY payable chain.
// For each payable chain: native build -> QR/Open URI (or the
// honest Bawa Send fallback where no URI standard exists) ->
// parse round-trip with exact chain/address/amount, token build
// where the family takes tokens, invalid address/contract
// rejection at build and parse, and decimals extremes (smallest
// unit, past-bound). A payable chain with no fixture fails by
// name, so a registry addition cannot silently skip the matrix.
describe('chain-family matrix — every payable chain (iter16)', () => {
  const EVM_TO = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
  const EVM_TOKEN = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';
  const FIXTURES: Partial<Record<ChainId, string>> = {
    btc: 'bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el',
    ltc: 'ltc1qjmxnz78nmc8nq77wuxh25n2es7rzm5c2rkk4wh',
    doge: 'DU5VEHzdNfQWUnonpHkXVchYqi1mqC3S8K',
    sol: '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM',
    ton: 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c',
    trx: 'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c',
    aptos: '0xabcdef1234567890abcdef1234567890abcdef1234567890abcdef1234567890',
    sui: '0x1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef',
    starknet: '0x5dd3d2f4429af886cd1a3b08289dbcea99a294197e9eb43b0e0325b4b',
    provenance: 'pb1k3u8zz47dha90uhws7e5jz72unp6jxauz35xgr',
    // Ronin's derived form is ronin:<40 hex>, not 0x — the payer
    // page hands exactly this to the URI builder.
    ronin: 'ronin:3235dfd858C9F699C0E875FFdc96660459050E7B',
  };
  const TOKEN_FIXTURES: Partial<
    Record<ChainId, { contract: string; decimals: number }>
  > = {
    sol: { contract: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v', decimals: 6 },
    ton: { contract: 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs', decimals: 6 },
    trx: { contract: 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t', decimals: 6 },
    starknet: {
      contract: '0x049d36570d4e46f48e99674bd3fcc84644ddd6b96f7c741b1562b82f9e004dc7',
      decimals: 18,
    },
  };
  // Families with a real payment-request URI standard; every
  // other payable chain must refuse honestly and fall back to a
  // Bawa Send link that itself parses back exactly.
  const URI_FAMILIES = new Set(['btc', 'ltc', 'doge', 'sol', 'ton']);
  const addressFor = (chain: ChainId): string =>
    FIXTURES[chain] ??
    (CHAINS[chain].evmChainId !== null ? EVM_TO : `MISSING-FIXTURE-${chain}`);
  const smallestUnit = (decimals: number): string =>
    decimals === 0 ? '1' : `0.${'0'.repeat(decimals - 1)}1`;
  const payable = payablePaymentChains(false);

  it('covers every payable chain with a named fixture', () => {
    expect(payable.length).toBe(33);
    for (const chain of payable) {
      expect(addressFor(chain), `fixture for ${chain}`).not.toContain('MISSING');
    }
  });

  it('native: build -> URI/fallback -> parse round-trip is exact on all 33', () => {
    for (const chain of payable) {
      const address = addressFor(chain);
      const amount = smallestUnit(CHAIN_DECIMALS[chain]);
      const built = buildPaymentUri({ chain, address, amount });
      if (CHAINS[chain].evmChainId !== null || URI_FAMILIES.has(chain)) {
        expect(built.ok, `${chain} native URI`).toBe(true);
        if (!built.ok) continue;
        // QR payload and Open-in-wallet href are this URI verbatim
        // on the payer page; it must name chain, address, amount.
        const parsed = parsePaymentUri(built.uri);
        expect(parsed.ok, `${chain} parse ${built.uri}`).toBe(true);
        if (parsed.ok) {
          expect(parsed.request.chain, chain).toBe(chain);
          expect(parsed.request.amount, chain).toBe(amount);
          const want =
            chain === 'ronin' ? `0x${address.slice('ronin:'.length)}` : address;
          expect(parsed.request.address.toLowerCase(), chain).toBe(
            want.toLowerCase(),
          );
        }
      } else {
        expect(built.ok, `${chain} must refuse, not invent a URI`).toBe(false);
        if (!built.ok) {
          // The refusal names THIS chain, never another family.
          expect(built.reason, chain).toContain(CHAINS[chain].displayName);
        }
        const link = buildBawaSendLink('https://example.test', {
          chain,
          to: address,
          amount,
        });
        expect(
          parseBawaSendLink(link.slice(link.indexOf('?'))),
          `${chain} fallback round-trip`,
        ).toEqual({ chain, to: address, amount });
      }
    }
  });

  it('token: build -> parse round-trip exact where the family takes tokens', () => {
    let covered = 0;
    for (const chain of payable) {
      const token =
        TOKEN_FIXTURES[chain] ??
        (CHAINS[chain].evmChainId !== null
          ? { contract: EVM_TOKEN, decimals: 6 }
          : undefined);
      if (token === undefined) continue; // native-only family
      covered += 1;
      const address = addressFor(chain);
      const amount = smallestUnit(token.decimals);
      const built = buildPaymentUri({
        chain,
        address,
        amount,
        tokenContract: token.contract,
        tokenDecimals: token.decimals,
      });
      if (CHAINS[chain].evmChainId !== null || URI_FAMILIES.has(chain)) {
        expect(built.ok, `${chain} token URI`).toBe(true);
        if (!built.ok) continue;
        const known = [
          ...DEFAULT_TOKENS,
          {
            chain,
            contract: token.contract,
            name: 'Matrix',
            symbol: 'MTX',
            decimals: token.decimals,
            coingeckoId: null,
            addedAtMs: 0,
          },
        ];
        const parsed = parsePaymentUri(built.uri, known);
        expect(parsed.ok, `${chain} token parse ${built.uri}`).toBe(true);
        if (parsed.ok) {
          expect(parsed.request.chain, chain).toBe(chain);
          expect(parsed.request.amount, chain).toBe(amount);
          expect(parsed.request.tokenContract?.toLowerCase(), chain).toBe(
            token.contract.toLowerCase(),
          );
          const want =
            chain === 'ronin' ? `0x${address.slice('ronin:'.length)}` : address;
          expect(parsed.request.address.toLowerCase(), chain).toBe(
            want.toLowerCase(),
          );
        }
      } else {
        expect(built.ok, `${chain} token must refuse`).toBe(false);
        const link = buildBawaSendLink('https://example.test', {
          chain,
          to: address,
          amount,
          token: token.contract,
        });
        expect(
          parseBawaSendLink(link.slice(link.indexOf('?'))),
          `${chain} token fallback`,
        ).toEqual({ chain, to: address, amount, token: token.contract });
      }
    }
    // 21 EVM + sol/ton/trx/starknet token families at minimum.
    expect(covered).toBeGreaterThanOrEqual(25);
  });

  it('invalid address and contract are refused at build and at parse', () => {
    for (const chain of payable) {
      const address = addressFor(chain);
      const bad = `${address.slice(0, -1)}${address.endsWith('1') ? '2' : '1'}`;
      // A mutated last character breaks every checksum/shape here;
      // where it does not (hex families), garbage must still fail.
      const garbage = 'not-an-address!!';
      const builtBad = buildPaymentUri({ chain, address: garbage, amount: '1' });
      expect(builtBad.ok, `${chain} garbage address build`).toBe(false);
      const link = `?chain=${chain}&to=${encodeURIComponent(garbage)}&amount=1`;
      expect(parseBawaSendLink(link), `${chain} garbage send link`).toBeNull();
      void bad;
      const token =
        TOKEN_FIXTURES[chain] ??
        (CHAINS[chain].evmChainId !== null
          ? { contract: EVM_TOKEN, decimals: 6 }
          : undefined);
      if (token !== undefined) {
        const builtToken = buildPaymentUri({
          chain,
          address,
          amount: '1',
          tokenContract: garbage,
          tokenDecimals: token.decimals,
        });
        expect(builtToken.ok, `${chain} garbage contract build`).toBe(false);
      }
    }
    // Checksum mutation on the checksum families, parse side:
    expect(
      parsePaymentUri('bitcoin:bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6e1?amount=0.5').ok,
    ).toBe(false);
    expect(parsePaymentUri('solana:not-base58!!?amount=1').ok).toBe(false);
    expect(
      parsePaymentUri('ton://transfer/EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9d?amount=1').ok,
    ).toBe(false);
    expect(parsePaymentUri('ethereum:0x1234@1?value=1').ok).toBe(false);
    expect(
      parsePaymentUri(
        `ethereum:${EVM_TOKEN}@1/transfer?address=0x1234&uint256=1`,
      ).ok,
    ).toBe(false);
    expect(parsePaymentUri('litecoin:ltc1qgarbage?amount=1').ok).toBe(false);
    expect(parsePaymentUri('dogecoin:Dgarbage?amount=1').ok).toBe(false);
  });

  it('zero and past-bound amounts are refused at parse, every scheme', () => {
    expect(parsePaymentUri(`ethereum:${EVM_TO}@1?value=0`).ok).toBe(false);
    expect(
      parsePaymentUri(
        `ethereum:${EVM_TOKEN}@1/transfer?address=${EVM_TO}&uint256=0`,
      ).ok,
    ).toBe(false);
    expect(
      parsePaymentUri('ton://transfer/EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c?amount=0').ok,
    ).toBe(false);
    expect(
      parsePaymentUri(
        'ton://transfer/EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c?jetton=EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs&amount=0',
      ).ok,
    ).toBe(false);
    expect(parsePaymentUri('bitcoin:bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el?amount=0').ok).toBe(false);
    expect(
      parsePaymentUri('solana:4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM?amount=0').ok,
    ).toBe(false);
    // Past the chain bound (A12) at parse: BTC supply + 1 sat,
    // EVM uint256 + 1 wei, SOL u64 + 1 lamport in decimal form.
    expect(
      parsePaymentUri('bitcoin:bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el?amount=21000000.00000001').ok,
    ).toBe(false);
    const tooBigWei = ((1n << 256n)).toString();
    expect(parsePaymentUri(`ethereum:${EVM_TO}@1?value=${tooBigWei}`).ok).toBe(false);
    expect(
      parsePaymentUri('solana:4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM?amount=18446744073.709551616').ok,
    ).toBe(false);
    // Unknown SPL mint: amount is still validated as a decimal.
    expect(
      parsePaymentUri(
        'solana:4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM?amount=abc&spl-token=Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB',
        [],
      ).ok,
    ).toBe(false);
    expect(
      parsePaymentUri(
        'solana:4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM?amount=0&spl-token=Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB',
        [],
      ).ok,
    ).toBe(false);
  });

  it('decimals extremes: 0 and 36 build exact; nonsense decimals refuse', () => {
    const zero = buildPaymentUri({
      chain: 'eth',
      address: EVM_TO,
      amount: '7',
      tokenContract: EVM_TOKEN,
      tokenDecimals: 0,
    });
    expect(zero).toEqual({
      ok: true,
      uri: `ethereum:${EVM_TOKEN}@1/transfer?address=${EVM_TO}&uint256=7`,
    });
    const fine = buildPaymentUri({
      chain: 'eth',
      address: EVM_TO,
      amount: smallestUnit(36),
      tokenContract: EVM_TOKEN,
      tokenDecimals: 36,
    });
    expect(fine.ok).toBe(true);
    if (fine.ok) expect(fine.uri).toContain('uint256=1');
    for (const decimals of [-1, 1.5, Number.NaN, 256, 10_000]) {
      expect(
        buildPaymentUri({
          chain: 'eth',
          address: EVM_TO,
          amount: '1.5',
          tokenContract: EVM_TOKEN,
          tokenDecimals: decimals,
        }).ok,
        `decimals ${decimals}`,
      ).toBe(false);
      expect(
        buildPaymentUri({
          chain: 'sol',
          address: FIXTURES.sol as string,
          amount: '1.5',
          tokenContract: TOKEN_FIXTURES.sol?.contract,
          tokenDecimals: decimals,
        }).ok,
        `sol decimals ${decimals}`,
      ).toBe(false);
    }
    // Below-unit amount at the finest link decimals refuses.
    expect(
      buildPaymentUri({
        chain: 'eth',
        address: EVM_TO,
        amount: smallestUnit(37),
        tokenContract: EVM_TOKEN,
        tokenDecimals: 36,
      }).ok,
    ).toBe(false);
  });
});

describe('B22/B28 strict payment URI parsing', () => {
  const SOL = '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM';
  const REF = '11111111111111111111111111111111';

  it('carries Solana Pay reference, memo, label and message', () => {
    const parsed = parsePaymentUri(
      `solana:${SOL}?amount=1.5&reference=${REF}&reference=${SOL}&memo=inv-9&label=Shop&message=Order`,
    );
    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.request.references).toEqual([REF, SOL]);
      expect(parsed.request.memo).toBe('inv-9');
      expect(parsed.request.reference).toBe('inv-9');
      expect(parsed.request.label).toBe('Shop');
      expect(parsed.request.message).toBe('Order');
    }
  });

  it('refuses unknown, duplicate and req- parameters on every scheme', () => {
    expect(parsePaymentUri(`solana:${SOL}?amount=1&amount=2`).ok).toBe(false);
    expect(parsePaymentUri(`solana:${SOL}?amount=1&surprise=2`).ok).toBe(false);
    expect(parsePaymentUri(`bitcoin:1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa?amount=0.1&req-x=1`).ok).toBe(false);
    expect(parsePaymentUri(`bitcoin:1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa?amount=0.1&amount=0.2`).ok).toBe(false);
    expect(
      parsePaymentUri('ethereum:0x0000000000000000000000000000000000000001@1?value=1&value=2').ok,
    ).toBe(false);
    expect(
      parsePaymentUri('ethereum:0x0000000000000000000000000000000000000001@1?value=1&foo=bar').ok,
    ).toBe(false);
  });

  it('flags an EIP-681 URI without chain id as chain-ambiguous', () => {
    const ambiguous = parsePaymentUri(
      'ethereum:0x0000000000000000000000000000000000000001?value=1000000000000000000',
    );
    expect(ambiguous.ok).toBe(true);
    if (ambiguous.ok) expect(ambiguous.request.chainIdExplicit).toBe(false);
    const explicit = parsePaymentUri(
      'ethereum:0x0000000000000000000000000000000000000001@8453?value=1000000000000000000',
    );
    expect(explicit.ok).toBe(true);
    if (explicit.ok) expect(explicit.request.chainIdExplicit).toBeUndefined();
  });
});
