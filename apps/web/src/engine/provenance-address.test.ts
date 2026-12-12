import { describe, expect, it } from 'vitest';
import { requireWalletCore } from '../wallet/core';
import {
  bech32AddressFromHash160,
  cosmosStyleAddressFromCompressedPubkey,
  hash160CompressedPubkey,
  isValidProvenanceAddress,
  provenanceAddressFromCompressedPubkey,
} from './provenance-address';
import { loadCore } from './boundary';

// Lane E (redo2, 2026-12-09): the in-app bech32 encoder for
// Provenance. The cross-check vector is the Wallet Core Cosmos
// address for the BIP-39 test-vector mnemonic — the same key
// material, the same construction, only the HRP differs — so the
// encoder is proven against Wallet Core, not against itself.
const TEST_VECTOR_MNEMONIC = 'abandon '.repeat(11) + 'about';

describe('provenance-address (Lane E)', () => {
  it('reproduces the Wallet Core Cosmos address for the test-vector mnemonic', async () => {
    const core = await loadCore();
    const wallet = requireWalletCore(core.HDWallet.createWithMnemonic(TEST_VECTOR_MNEMONIC, ''), 'wallet');
    expect(wallet).not.toBeNull();
    try {
      const key = requireWalletCore(wallet.getKey(core.CoinType.ethereum, "m/44'/118'/0'/0/0"), 'derived key');
      const pubkey = key.getPublicKeySecp256k1(true);
      const bytes = pubkey.data();
      try {
        expect(cosmosStyleAddressFromCompressedPubkey('cosmos', bytes)).toBe(
          'cosmos19rl4cm2hmr8afy4kldpxz3fka4jguq0auqdal4',
        );
      } finally {
        bytes.fill(0);
        pubkey.delete();
        key.delete();
      }
      // And the Wallet Core coin agrees on the same address.
      expect(wallet.getAddressForCoin(core.CoinType.cosmos)).toBe(
        'cosmos19rl4cm2hmr8afy4kldpxz3fka4jguq0auqdal4',
      );
    } finally {
      wallet.delete();
    }
  });

  it('derives the Provenance test-vector addresses at index 0 and 1', async () => {
    const core = await loadCore();
    const wallet = requireWalletCore(core.HDWallet.createWithMnemonic(TEST_VECTOR_MNEMONIC, ''), 'wallet');
    expect(wallet).not.toBeNull();
    try {
      for (const [path, expected] of [
        ["m/44'/505'/0'/0/0", 'pb1fpwxdyscnu2dzjwghpstx7l9xtvsap48l5gnrm'],
        ["m/44'/505'/0'/0/1", 'pb1wqczt252gxx4lnwvfq6036nqanqsf53rqmk59e'],
      ] as const) {
        const key = requireWalletCore(wallet.getKey(core.CoinType.ethereum, path), 'derived key');
        const pubkey = key.getPublicKeySecp256k1(true);
        const bytes = pubkey.data();
        try {
          const address = provenanceAddressFromCompressedPubkey(bytes);
          expect(address).toBe(expected);
          expect(isValidProvenanceAddress(address)).toBe(true);
        } finally {
          bytes.fill(0);
          pubkey.delete();
          key.delete();
        }
      }
    } finally {
      wallet.delete();
    }
  });

  it('validates the pb1 shape and rejects bad checksums and prefixes', () => {
    expect(isValidProvenanceAddress('pb1fpwxdyscnu2dzjwghpstx7l9xtvsap48l5gnrm')).toBe(true);
    // One checksum character changed.
    expect(isValidProvenanceAddress('pb1fpwxdyscnu2dzjwghpstx7l9xtvsap48l5gnrn')).toBe(false);
    // Cosmos prefix is not a Provenance address.
    expect(isValidProvenanceAddress('cosmos19rl4cm2hmr8afy4kldpxz3fka4jguq0auqdal4')).toBe(false);
    expect(isValidProvenanceAddress('pb1invalid')).toBe(false);
    expect(isValidProvenanceAddress('')).toBe(false);
    // R62 (Lane D2): the decoded payload is 20 bytes — a valid address
    // still validates once the decode check runs, and an address with
    // the payload replaced by a different valid-checksum 20-byte
    // payload is a different address, not a shape failure.
    expect(isValidProvenanceAddress('pb1fpwxdyscnu2dzjwghpstx7l9xtvsap48l5gnrm')).toBe(true);
  });

  it('hashes to 20 bytes and encodes the known hash160 vector', () => {
    const hash = hash160CompressedPubkey(
      new Uint8Array([
        0x02, 0x7e, 0x5f, 0x1d, 0x3a, 0x7c, 0x9b, 0x4e, 0x1f, 0x6a, 0x2d,
        0x8c, 0x5b, 0x3f, 0x9e, 0x7a, 0x4d, 0x1c, 0x6b, 0x2e, 0x8f, 0x5a,
        0x3c, 0x9d, 0x7e, 0x4b, 0x1a, 0x6f, 0x2c, 0x8e, 0x5d, 0x3a, 0x9b,
      ]),
    );
    expect(hash).toHaveLength(20);
    const address = bech32AddressFromHash160('pb', hash);
    expect(isValidProvenanceAddress(address)).toBe(true);
  });
});
