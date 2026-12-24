// @vitest-environment jsdom
// S6 (UI/UX REDO 2): payable chains — the merchant picker gate.
// The payable set is the history-verified set (mainnet) and the four
// devnet chains (devnet). Fixture chains only; no network calls.
import { describe, expect, it } from 'vitest';
import { availableFor } from './chains';
import { DEVNET_CHAINS } from './devnet-endpoints';
import { getAdapter, registerAllAdapters } from './adapters/index';
import {
  DEVNET_PAYMENT_CHAINS,
  isPayablePaymentChain,
  payablePaymentChains,
  payableSpendability,
  paymentTokenWatch,
} from './payment-chains';

describe('payablePaymentChains (mainnet)', () => {
  it('is the history-verified set minus Arc: payable chains can be checked', () => {
    // Arc history verified 2026-12-13 on a testnet explorer;
    // testnet USDC must never settle a payment page.
    expect(payablePaymentChains(false)).toEqual(
      availableFor('history').filter((chain) => chain !== 'arc'),
    );
    expect(payablePaymentChains(false)).not.toContain('arc');
    expect(availableFor('history')).toContain('arc');
  });

  it('includes the chains the payer page already watches, and excludes the unpayable ones', () => {
    const payable = payablePaymentChains(false);
    for (const chain of ['btc', 'eth', 'sol', 'trx', 'ton', 'ltc', 'doge', 'bsc', 'base', 'starknet', 'aptos']) {
      expect(payable).toContain(chain);
    }
    // Payment-chain allowlist expansion, Lane B2 (2026-12-04): Aptos
    // joined via the Aptos Labs indexer adapter, so it is payable
    // (native APT only — no Aptos tokens are registered).
    expect(payable).toContain('aptos');
    expect(isPayablePaymentChain('aptos' as never, false)).toBe(true);
    // BSC and Base joined the payable set 2026-12-04
    // (payment-chain allowlist lane: NodeReal for BSC, Ankr
    // Advanced API for Base).
    // No probed indexer (cosmos, xrp): a page on these could never
    // confirm, so they are never listed.
    for (const chain of ['cosmos', 'xrp']) {
      expect(payable).not.toContain(chain);
      expect(isPayablePaymentChain(chain as never, false)).toBe(false);
    }
  });

  it('every payable chain has a history adapter', () => {
    registerAllAdapters();
    for (const chain of payablePaymentChains(false)) {
      expect(getAdapter(chain)).not.toBeUndefined();
    }
  });

  it('reports how a token payment is watched per chain', () => {
    expect(paymentTokenWatch('eth', false)).toBe('history');
    expect(paymentTokenWatch('arb', false)).toBe('history');
    expect(paymentTokenWatch('starknet', false)).toBe('history');
    expect(paymentTokenWatch('sol', false)).toBe('balance');
    expect(paymentTokenWatch('ton', false)).toBe('balance');
    expect(paymentTokenWatch('trx', false)).toBe('balance');
    expect(paymentTokenWatch('btc', false)).toBe('native-only');
    expect(paymentTokenWatch('ltc', false)).toBe('native-only');
    // Aptos is payable but has no token watch (no Aptos tokens are
    // registered): only native APT can be taken.
    expect(paymentTokenWatch('aptos', false)).toBe('native-only');
    // Unpayable chains fail closed to native-only.
    expect(paymentTokenWatch('starknet', false)).toBe('history');
    // BSC and Base are payable with token history (EVM).
    expect(paymentTokenWatch('bsc', false)).toBe('history');
    expect(paymentTokenWatch('base', false)).toBe('history');
  });
});

describe('payablePaymentChains (devnet)', () => {
  it('is exactly the four E1/history-covered chains — NOT the full devnet set', () => {
    // 2026-12-08: devnet grew to 56 chains, but payment needs a
    // history the payer page can poll for the transfer, and the new
    // chains carry no verified testnet history base — so they are not
    // payable in devnet. The equality with DEVNET_CHAINS that held
    // when devnet was four chains no longer holds by design.
    expect([...DEVNET_PAYMENT_CHAINS]).toEqual(['btc', 'eth', 'trx', 'ton']);
    expect([...payablePaymentChains(true)]).toEqual(['btc', 'eth', 'trx', 'ton']);
    expect(DEVNET_CHAINS.length).toBe(56);
    for (const chain of ['sol', 'starknet', 'aptos', 'bsc', 'base', 'arb']) {
      expect(isPayablePaymentChain(chain as never, true)).toBe(false);
    }
  });

  it('watches Sepolia tokens through history; TRX/TON are native-only in devnet', () => {
    // The SPL/Jetton/TRC-20 balance watch reads mainnet RPCs, so it
    // cannot check a devnet token balance.
    expect(paymentTokenWatch('eth', true)).toBe('history');
    expect(paymentTokenWatch('btc', true)).toBe('native-only');
    expect(paymentTokenWatch('trx', true)).toBe('native-only');
    expect(paymentTokenWatch('ton', true)).toBe('native-only');
  });
});

describe('payableSpendability (deep programme pin)', () => {
  it('33 payable = 23 sign+broadcast + 4 sign-only + 6 no-signing', () => {
    const payable = payablePaymentChains(false);
    const byClass = (cls: string) =>
      payable.filter((chain) => payableSpendability(chain) === cls).sort();
    expect(payable).toHaveLength(33);
    expect(byClass('sign-broadcast')).toEqual([
      'arb', 'aurora', 'avax', 'base', 'bsc', 'celo', 'etc', 'eth',
      'flare', 'fuse', 'gnosis', 'linea', 'manta', 'mantle', 'matic',
      'op', 'pulsechain', 'ronin', 'scroll', 'songbird', 'syscoin',
      'velas', 'zetachain',
    ]);
    expect(byClass('sign-only')).toEqual(['btc', 'sol', 'ton', 'trx']);
    expect(byClass('no-signing')).toEqual([
      'aptos', 'doge', 'ltc', 'provenance', 'starknet', 'sui',
    ]);
  });
});
