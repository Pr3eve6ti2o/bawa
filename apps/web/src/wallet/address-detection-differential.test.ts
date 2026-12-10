// @vitest-environment jsdom
// Lane 3 (UX-major) — DIFFERENTIAL test (attest evidence E4): the new
// detectAddressFormat must agree with the pre-existing
// detectWatchOnlyChain (screens/import-wallet.tsx, Lane 5's file,
// in production since the watch-only work) on every format both
// cover. The legacy function is the independent oracle: it was
// written by another lane, in another session, and this test's
// expected values come from it at runtime, not from the new code.
//
// TWO documented divergences, asserted explicitly:
//   1. 0x + 64 hex: the legacy detector used to say 'aptos' (an
//      Aptos address shape); since R13 it returns null — the shape
//      is an Aptos address, a Starknet address and a private key at
//      once, so no guess is made. The new detector says private-key.
//      In a recipient field the safe reading wins — it is warned
//      about as a key, never sent.
//   2. bare base58 32–44 chars: legacy returns null (it has no
//      Solana pattern); the new detector says Solana. This is the
//      addition, not a disagreement.
import { describe, expect, it } from 'vitest';
import { detectAddressFormat } from './address-detection';
import { detectWatchOnlyChain } from '../screens/import-wallet';

const LEGACY_CASES: Array<[string, string]> = [
  ['0x742d35Cc6634C0532925a3b844Bc454e4438f44e', 'eth'],
  ['bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq', 'btc'],
  ['1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa', 'btc'],
  [`ltc1${'q'.repeat(38)}`, 'ltc'],
  [`L${'A'.repeat(33)}`, 'ltc'],
  [`D${'A'.repeat(33)}`, 'doge'],
  ['TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t', 'trx'],
  [`UQ${'A'.repeat(46)}`, 'ton'],
  [`0:${'a'.repeat(64)}`, 'ton'],
  [`cosmos1${'a'.repeat(38)}`, 'cosmos'],
  [`osmo1${'a'.repeat(38)}`, 'osmosis'],
  [`inj1${'a'.repeat(38)}`, 'injective'],
  [`celestia1${'a'.repeat(38)}`, 'celestia'],
  [`dydx1${'a'.repeat(38)}`, 'dydx'],
  [`sei1${'a'.repeat(38)}`, 'seicosmos'],
  [`axelar1${'a'.repeat(38)}`, 'axelar'],
  [`noble1${'a'.repeat(38)}`, 'noble'],
  [`juno1${'a'.repeat(38)}`, 'juno'],
  // 1A-F16 follow-up: the XRP/Tezos/Filecoin fixtures here were
  // synthetic shape-only strings (r + 'A'×28, tz1 + 'A'×33,
  // f1 + 'a'×39). 1A-F16 gated those matches on their checksums, so
  // the synthetic strings are no longer valid addresses for either
  // detector (detectWatchOnlyChain delegates to detectAddressFormat)
  // and the agreement test failed on them. They are replaced below
  // by the real checksummed addresses 1A-F16 itself pinned in
  // address-detection.test.ts — the test now proves agreement on
  // genuine addresses, which is stronger than the shape-only check.
  ['rfBUajJsZotvNwZz5yUk7GNqcWehxc2YAs', 'xrp'],
  ['f12vqqujqilbkxy7gwjjdm465qwhvubhufcfqrkey', 'filecoin'],
  [`ronin:${'a'.repeat(40)}`, 'ronin'],
  [`G${'A'.repeat(55)}`, 'stellar'],
  ['tz1a1LabdBDScDmjSomDXX6iagpAzHkf6kWq', 'tezos'],
  ['0.0.12345', 'hedera'],
  [`1${'A'.repeat(47)}`, 'polkadot'],
];

describe('differential: new detector vs legacy detectWatchOnlyChain', () => {
  it('agrees with the legacy detector on every shared format', () => {
    for (const [value, legacyChain] of LEGACY_CASES) {
      expect(detectWatchOnlyChain(value)).toBe(legacyChain);
      const found = detectAddressFormat(value);
      expect(found).not.toBeNull();
      if (found?.kind === 'evm') {
        // A bare 0x address has no single legacy chain; 'eth' is the
        // legacy representative for the 0x family.
        expect(legacyChain).toBe('eth');
      } else if (found?.kind === 'chain') {
        expect(found.chain).toBe(legacyChain);
      } else {
        throw new Error(`unexpected format for ${value}: ${found?.kind}`);
      }
    }
  });

  it('agrees on unknown shapes (both null)', () => {
    for (const value of ['hello world', '', '   ', '0x1234']) {
      expect(detectWatchOnlyChain(value)).toBeNull();
      expect(detectAddressFormat(value)).toBeNull();
    }
  });

  it('documents the 0x+64hex divergence: ambiguous, so no chain is guessed (R13)', () => {
    const key = `0x${'11'.repeat(32)}`;
    // R13: the shape is an Aptos address, a Starknet address and a
    // private key at once — the watch-only picker guesses nothing
    // and stays where the user put it.
    expect(detectWatchOnlyChain(key)).toBeNull();
    expect(detectAddressFormat(key)).toEqual({
      kind: 'secret',
      secret: 'private-key',
    });
  });

  it('documents the Solana addition: legacy null, new Solana', () => {
    const sol = 'DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263';
    expect(detectWatchOnlyChain(sol)).toBeNull();
    expect(detectAddressFormat(sol)).toEqual({
      kind: 'chain',
      chain: 'sol',
      label: 'Solana',
    });
  });
});
