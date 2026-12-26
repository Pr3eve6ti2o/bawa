import { describe, expect, it } from 'vitest';
import { loadCore } from '../engine/boundary';
import {
  bytesToHex,
  hashMessage,
  hexToBytes,
  recoverAddress,
  sha256,
} from 'viem';
import {
  createPartialSigner,
  invalidatePartialSigners,
  createWallet,
  deriveAddressAt,
  deriveAddresses,
  deriveAddressesAt,
  deriveDevnetAddressAt,
  deriveDevnetAddressesAt,
  getAccountExtendedPublicKey,
  restoreWallet,
  withSigningKey,
  requireWalletCore,
} from './core';
import {
  assertIntentMatchesTransaction,
  createTransactionIntent,
} from './signing-intent';
import { decodeBtcBech32 } from './devnet';
import { decodeBase58 } from '../engine/address-codecs';
import { ripemd160 } from 'viem';

// Public fixtures already in the repo (apps/web/src/engine/boundary.test.ts).
const trxXpub =
  'xpub6BuGaD9QhYL3taLFfDBrnJJTd6NnLniCBKVJsRsev1Ct9ZUfwPTwqDZSfPhFkmWvM9CA8veqHQWeBMnUgxPEv41H1Bqb3QbkZ3zpCRzzaeF';
const ethXpub =
  'xpub6BsRBaXawwf5vGydzpBSDXrQJ5rZKrZQGPTWkXRTWXz1KZ11D8TixEwX3uBWHwZE1DzQJuyLT9hgZcp4bFKfYNCx5cYCYBQqP5jbxcVQumc';
const btcZpub =
  'zpub6rNUNtxSa9Gxvm4Bdxf1MPMwrvkzwDx6vP96Hkzw3jiQKdg3fhXBStxjn12YixQB8h88B3RMSRscRstf9AEVaYr3MAqVBEWBDuEJU4PGaT9';

// Wallet Core 4.9.3 probe fixtures (2026-11-20, BIP-39 test-vector
// mnemonic, empty passphrase, no funds): the Ltub/dgub extended keys and
// the addresses they derive at index 0.
const TEST_VECTOR_MNEMONIC = 'abandon '.repeat(11) + 'about';

// Lane C: Wallet Core serialisations of the ripple fixture's LTC/DOGE
// account keys (public test vector). The dpub is what
// getAccountExtendedPublicKey returns for DOGE. The dgub above is NOT the
// same key in another serialisation — it is the DOGE account key of the
// abandon test-vector mnemonic (TEST_VECTOR_MNEMONIC), verified against
// bip_utils: abandon derives DBus3bam…, ripple derives DTkd5Z…. (Lane D,
// 2026-11-23: the earlier comment claimed they were one key; both oracles
// prove they are two keys from two mnemonics.)
const rippleLtcLtub =
  'Ltub2YwB7k9sjn5JgCMHzxRYAWdTwJcaxjLSoaCpYjJZ2xN1bh9BdB1y3BXBiSobcrSnHj4WnopzaoK8J5L5nJzeqmJhkeDVCb52cb2WM3UaH4h';
const rippleDogeDpub =
  'dpubZG2yVAE9cxzbb951cYM2av1gxG46wXAdAKDDJEcTLC7cSFUvHbVo8mMYqZDAe2dPyigxSve76Kvi537CVzxjyhZnNPCRBCm6HJKTqYSjKSn';

// Published wallet-core HDWallet.test.ts vector (public test data, test-only,
// never for funds): the TREZOR BIP-39 vector with passphrase "TREZOR".
const ETH_VECTOR_MNEMONIC =
  'ripple scissors kick mammal hire column oak again sun offer wealth tomorrow wagon turn fatal';
const ETH_VECTOR_ADDRESS = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';
// BIP-39 seed of ETH_VECTOR_MNEMONIC with passphrase "TREZOR"
// (PBKDF2-HMAC-SHA512, 2048 rounds, salt "mnemonicTREZOR").
const ETH_VECTOR_SEED_HEX =
  '7ae6f661157bda6492f6162701e570097fc726b6235011ea5ad09bf04986731ed4d92bc43cbdee047b60ea0dd1b1fa4274377c9bf5bd14ab1982c272d8076f29';

describe('wallet/core', () => {
  it('creates a fresh 24-word mnemonic from CSPRNG entropy', async () => {
    const mnemonic = await createWallet();
    expect(mnemonic.split(' ')).toHaveLength(24);
    const core = await loadCore();
    expect(core.Mnemonic.isValid(mnemonic)).toBe(true);
  });

  it('restores with identical derived addresses on all twenty-two chains', async () => {
    const mnemonic = await createWallet();
    const first = await deriveAddresses(mnemonic);
    const restored = await restoreWallet(mnemonic);
    expect(restored).toBe(mnemonic);
    const second = await deriveAddresses(restored);
    expect(second).toEqual(first);
    expect(first.btc.startsWith('bc1q')).toBe(true);
    expect(first.eth.startsWith('0x')).toBe(true);
    expect(first.trx.startsWith('T')).toBe(true);
    expect(first.ton.startsWith('UQ')).toBe(true);
    expect(first.ton).toHaveLength(48);
    // A 32-byte Solana public key base58-encodes to 43 or 44
    // characters depending on its leading bytes, so a random
    // mnemonic can validly derive a 43-character address.
    // Assert the decoded key instead of a fixed string length.
    expect(decodeBase58(first.sol)).toHaveLength(32);
    expect(first.bsc.startsWith('0x')).toBe(true);
    expect(first.matic.startsWith('0x')).toBe(true);
    expect(first.arb.startsWith('0x')).toBe(true);
    expect(first.op.startsWith('0x')).toBe(true);
    expect(first.base.startsWith('0x')).toBe(true);
    expect(first.avax.startsWith('0x')).toBe(true);
    expect(first.gnosis.startsWith('0x')).toBe(true);
    expect(first.celo.startsWith('0x')).toBe(true);
    expect(first.linea.startsWith('0x')).toBe(true);
    expect(first.mantle.startsWith('0x')).toBe(true);
    expect(first.scroll.startsWith('0x')).toBe(true);
    expect(first.opbnb.startsWith('0x')).toBe(true);
    expect(first.metis.startsWith('0x')).toBe(true);
    expect(first.aurora.startsWith('0x')).toBe(true);
    expect(first.fantom.startsWith('0x')).toBe(true);
    expect(first.ltc.startsWith('ltc1')).toBe(true);
    expect(first.doge.startsWith('D')).toBe(true);
  });

  it('derives the published ETH vector address', async () => {
    const addresses = await deriveAddresses(ETH_VECTOR_MNEMONIC, 'TREZOR');
    expect(addresses.eth).toBe(ETH_VECTOR_ADDRESS);
  });

  it('derives the Wallet Core probe test-vector addresses on the original chains plus Cardano, Kaspa and Starknet', async () => {
    const addresses = await deriveAddresses(TEST_VECTOR_MNEMONIC);
    expect(addresses.btc).toBe('bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu');
    expect(addresses.eth).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.trx).toBe('TUEZSdKsoDHQMeZwihtdoBiN46zxhGWYdH');
    expect(addresses.ton).toBe('UQAzWZa6nM5mJev91wGc7VCSfBoIsYRqKJpV78N8Add9-RKY');
    expect(addresses.sol).toBe('GjJyeC1r2RgkuoCWMyPYkCWSGSGLcz266EaAkLA27AhL');
    expect(addresses.bsc).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.matic).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.arb).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.op).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.base).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.avax).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.gnosis).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.celo).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.linea).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.mantle).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.scroll).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.opbnb).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.metis).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.aurora).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.fantom).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(addresses.ltc).toBe('ltc1qjmxnz78nmc8nq77wuxh25n2es7rzm5c2rkk4wh');
    expect(addresses.doge).toBe('DBus3bamQjgJULBJtYXpEzDWQRwF5iwxgC');
    // Lane B: Cardano via Wallet Core, Kaspa/Starknet via the in-app
    // modules (same test-vector mnemonic as the wiring test).
    expect(addresses.cardano).toBe('addr1qy8ac7qqy0vtulyl7wntmsxc6wex80gvcyjy33qffrhm7sh927ysx5sftuw0dlft05dz3c7revpf7jx0xnlcjz3g69mq4afdhv');
    expect(addresses.kaspa).toBe('kaspa:qqd6e65yefepe9wk0m9vuxdufxd80sphy67gwwd0vdaumzdt4tc9s3qt0lqeh');
    expect(addresses.starknet).toBe('0x036d5a79899430e71529a201899de2ba628fa576e7c56de933d9fda68dacfdb4');
  });

  it('deriveAddressesAt(0, 0) equals deriveAddresses() exactly', async () => {
    const mnemonic = await createWallet();
    const base = await deriveAddresses(mnemonic);
    const at = await deriveAddressesAt(mnemonic, '', 0, 0);
    expect(at).toEqual(base);
  });

  // L-42: the single-chain derivation agrees with the all-chain one
  // for the same chain, account and index — across the secp256k1,
  // Ed25519 and lazy-import (Kaspa) paths — and the devnet single
  // agrees with the devnet all-chain one (BTC testnet path, TON
  // testnet flag, everything else mainnet).
  it('deriveAddressAt agrees with deriveAddressesAt per chain', async () => {
    const mnemonic = TEST_VECTOR_MNEMONIC;
    const all = await deriveAddressesAt(mnemonic, '', 0, 2);
    for (const chain of ['eth', 'btc', 'trx', 'sol', 'ton', 'kaspa', 'cosmos'] as const) {
      expect(await deriveAddressAt(mnemonic, '', chain, 0, 2)).toBe(all[chain]);
    }
  });

  it('deriveDevnetAddressAt agrees with deriveDevnetAddressesAt per chain', async () => {
    const mnemonic = TEST_VECTOR_MNEMONIC;
    const all = await deriveDevnetAddressesAt(mnemonic, '', 0, 2);
    for (const chain of ['eth', 'btc', 'ton', 'sol'] as const) {
      expect(await deriveDevnetAddressAt(mnemonic, '', chain, 0, 2)).toBe(
        all[chain],
      );
    }
    expect(all.btc.startsWith('tb1')).toBe(true);
    expect(all.ton.startsWith('0Q')).toBe(true);
  });

  it('deriveAddressesAt honours the passphrase like deriveAddresses()', async () => {
    const withPassphrase = await deriveAddressesAt(
      ETH_VECTOR_MNEMONIC,
      'TREZOR',
      0,
      0,
    );
    expect(withPassphrase.eth).toBe(ETH_VECTOR_ADDRESS);
    const without = await deriveAddressesAt(ETH_VECTOR_MNEMONIC, '', 0, 0);
    expect(without.eth).not.toBe(ETH_VECTOR_ADDRESS);
  });

  it('Cardano ignores the BIP-39 passphrase (Icarus root key from entropy)', async () => {
    // Lane B: Wallet Core 4.9.3 derives the Cardano key from the
    // mnemonic entropy (Icarus-style), not the BIP-39 seed — so the
    // passphrase does not change the Cardano address (probe 2026-11-25:
    // identical private-key bytes for '' and 'TREZOR'). Kaspa and
    // Starknet do change. This is the bundled core's behaviour, pinned
    // here so a future core upgrade that changes it fails loudly
    // instead of silently moving Cardano funds — and so the passphrase
    // is never presented as protecting the Cardano address.
    const empty = await deriveAddresses(TEST_VECTOR_MNEMONIC, '');
    const trezor = await deriveAddresses(TEST_VECTOR_MNEMONIC, 'TREZOR');
    expect(trezor.cardano).toBe(empty.cardano);
    expect(trezor.kaspa).not.toBe(empty.kaspa);
    expect(trezor.starknet).not.toBe(empty.starknet);
  });

  it('deriveAddressesAt changes btc/eth/trx/ltc/doge at index 1 but not TON or SOL', async () => {
    const mnemonic = await createWallet();
    const base = await deriveAddressesAt(mnemonic, '', 0, 0);
    const next = await deriveAddressesAt(mnemonic, '', 0, 1);
    expect(next.btc).not.toBe(base.btc);
    expect(next.eth).not.toBe(base.eth);
    expect(next.trx).not.toBe(base.trx);
    expect(next.ltc).not.toBe(base.ltc);
    expect(next.doge).not.toBe(base.doge);
    expect(next.btc.startsWith('bc1q')).toBe(true);
    expect(next.eth.startsWith('0x')).toBe(true);
    expect(next.trx.startsWith('T')).toBe(true);
    expect(next.ltc.startsWith('ltc1')).toBe(true);
    expect(next.doge.startsWith('D')).toBe(true);
    // Lane A: TON and SOL rotate too — a new index gives a new address.
    expect(next.ton).not.toBe(base.ton);
    expect(next.sol).not.toBe(base.sol);
    expect(next.ton.startsWith('UQ')).toBe(true);
    expect(next.sol.length).toBeGreaterThan(30);
    const other = await deriveAddressesAt(mnemonic, '', 2, 3);
    expect(other.ton).not.toBe(base.ton);
    expect(other.sol).not.toBe(base.sol);
  });

  it('deriveAddressesAt rejects out-of-range account/index', async () => {
    const mnemonic = await createWallet();
    await expect(deriveAddressesAt(mnemonic, '', -1, 0)).rejects.toThrow(
      RangeError,
    );
    await expect(deriveAddressesAt(mnemonic, '', 0, -1)).rejects.toThrow(
      RangeError,
    );
    await expect(
      deriveAddressesAt(mnemonic, '', 0, 0x80000000),
    ).rejects.toThrow(RangeError);
    await expect(deriveAddressesAt(mnemonic, '', 1.5, 0)).rejects.toThrow(
      RangeError,
    );
  });


  it('rejects invalid mnemonics', async () => {
    await expect(restoreWallet('abandon '.repeat(11) + 'wrong')).rejects.toThrow(
      'Invalid mnemonic.',
    );
    await expect(restoreWallet('not a mnemonic')).rejects.toThrow(
      'Invalid mnemonic.',
    );
    await expect(deriveAddresses('abandon '.repeat(11) + 'wrong')).rejects.toThrow(
      'Invalid mnemonic.',
    );
  });


  it('exports the account extended public key for every secp256k1 chain (Lane C)', async () => {
    const mnemonic = ETH_VECTOR_MNEMONIC;
    expect(await getAccountExtendedPublicKey(mnemonic, '', 'btc', 0)).toBe(
      btcZpub,
    );
    expect(await getAccountExtendedPublicKey(mnemonic, '', 'eth', 0)).toBe(
      ethXpub,
    );
    expect(await getAccountExtendedPublicKey(mnemonic, '', 'trx', 0)).toBe(
      trxXpub,
    );
    expect(await getAccountExtendedPublicKey(mnemonic, '', 'ltc', 0)).toBe(
      rippleLtcLtub,
    );
    expect(await getAccountExtendedPublicKey(mnemonic, '', 'doge', 0)).toBe(
      rippleDogeDpub,
    );
    // Every EVM chain shares the m/44'/60'/0' account key.
    for (const chain of [
      'bsc',
      'matic',
      'arb',
      'op',
      'base',
      'avax',
      'gnosis',
      'celo',
      'linea',
      'mantle',
      'scroll',
      'opbnb',
      'metis',
      'aurora',
      'fantom',
    ] as const) {
      expect(await getAccountExtendedPublicKey(mnemonic, '', chain, 0)).toBe(
        ethXpub,
      );
    }
  });


  it('refuses to export an extended key for TON and SOL (Lane C)', async () => {
    const mnemonic = ETH_VECTOR_MNEMONIC;
    await expect(
      getAccountExtendedPublicKey(mnemonic, '', 'ton', 0),
    ).rejects.toThrow(
      'TON uses fully hardened Ed25519 derivation and cannot derive children from an xpub.',
    );
    await expect(
      getAccountExtendedPublicKey(mnemonic, '', 'sol', 0),
    ).rejects.toThrow(
      'SOL uses fully hardened Ed25519 derivation and cannot derive children from an xpub.',
    );
  });

  it('exports a different key for account 1 and rejects a negative account (Lane C)', async () => {
    const mnemonic = ETH_VECTOR_MNEMONIC;
    const account0 = await getAccountExtendedPublicKey(mnemonic, '', 'eth', 0);
    const account1 = await getAccountExtendedPublicKey(mnemonic, '', 'eth', 1);
    expect(account1).not.toBe(account0);
    await expect(
      getAccountExtendedPublicKey(mnemonic, '', 'eth', -1),
    ).rejects.toThrow(RangeError);
  });


  it('proves the TRX 33-byte abort and the 65-byte rule on raw WASM', async () => {
    const core = await loadCore();
    const mnemonic = await createWallet();
    const wallet = requireWalletCore(core.HDWallet.createWithMnemonic(mnemonic, ''), 'wallet');
    try {
      const key = requireWalletCore(wallet.getKey(core.CoinType.tron, "m/44'/195'/0'/0/0"), 'derived key');
      try {
        const pub33 = key.getPublicKeySecp256k1(true);
        try {
          expect(pub33.data()).toHaveLength(33);
          // The known 4.9.3 defect: a 33-byte compressed TRX pubkey aborts
          // the WASM runtime when passed to deriveAddressFromPublicKey.
          expect(() =>
            core.CoinTypeExt.deriveAddressFromPublicKey(
              core.CoinType.tron,
              pub33,
            ),
          ).toThrow();
          const pub65 = pub33.uncompressed();
          try {
            expect(pub65.data()).toHaveLength(65);
            const address = core.CoinTypeExt.deriveAddressFromPublicKey(
              core.CoinType.tron,
              pub65,
            );
            expect(
              core.CoinTypeExt.validate(core.CoinType.tron, address),
            ).toBe(true);
            expect(address).toBe(wallet.getAddressForCoin(core.CoinType.tron));
          } finally {
            pub65.delete();
          }
        } finally {
          pub33.delete();
        }
      } finally {
        key.delete();
      }
    } finally {
      wallet.delete();
    }
  });

  it('proves the BTC rule is the mirror image: 65-byte aborts, 33-byte works', async () => {
    const core = await loadCore();
    const mnemonic = await createWallet();
    const wallet = requireWalletCore(core.HDWallet.createWithMnemonic(mnemonic, ''), 'wallet');
    try {
      const key = requireWalletCore(wallet.getKey(core.CoinType.bitcoin, "m/84'/0'/0'/0/0"), 'derived key');
      try {
        const pub33 = key.getPublicKeySecp256k1(true);
        try {
          expect(pub33.data()).toHaveLength(33);
          const address = core.CoinTypeExt.deriveAddressFromPublicKey(
            core.CoinType.bitcoin,
            pub33,
          );
          expect(
            core.CoinTypeExt.validate(core.CoinType.bitcoin, address),
          ).toBe(true);
          expect(address).toBe(
            wallet.getAddressForCoin(core.CoinType.bitcoin),
          );
          const pub65 = pub33.uncompressed();
          try {
            expect(pub65.data()).toHaveLength(65);
            // Mirror image of the TRX defect: BTC derivation aborts on the
            // 65-byte uncompressed form. Never normalize unconditionally.
            expect(() =>
              core.CoinTypeExt.deriveAddressFromPublicKey(
                core.CoinType.bitcoin,
                pub65,
              ),
            ).toThrow();
          } finally {
            pub65.delete();
          }
        } finally {
          pub33.delete();
        }
      } finally {
        key.delete();
      }
    } finally {
      wallet.delete();
    }
  });

  it('hands transient signing keys to a callback and zeroes them', async () => {
    const mnemonic = await createWallet();
    const core = await loadCore();
    let captured: Uint8Array | undefined;
    const length = await withSigningKey(
      mnemonic,
      '',
      core.CoinType.ethereum,
      "m/44'/60'/0'/0/0",
      (bytes) => {
        captured = bytes;
        expect(bytes).toHaveLength(32);
        expect(bytes.some((value) => value !== 0)).toBe(true);
        return bytes.length;
      },
    );
    expect(length).toBe(32);
    expect(captured).toBeDefined();
    expect(captured!.every((value) => value === 0)).toBe(true);
  });
});

describe('seed-to-xprv: Bitcoin BIP-44 account keys, not master keys', () => {
  const vectors = [
    {
      // Public test vector: Trezor python-mnemonic, vectors.json, English[0] (MIT).
      // https://github.com/trezor/python-mnemonic/blob/master/vectors.json
      name: 'Trezor English[0]',
      mnemonic:
        'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about',
      seedHex:
        'c55257c360c07c72029aebc1b53c05ed0362ada38ead3e3e9efa3708e53495531f09a6987599d18264c1e1c92f2cf141630c7a3c4ab7c81b2f001698e7463b04',
      accountXprv:
        'xprv9z3rKW6EbJfnxwVmsXBRWABiT5Zfh37GsqTXrcdaMssUntP2wumTtqKxSkZsytaxQZknwAhb3U8UR5cc3cxoMxdo4871tPPCTmeqckJyrWL',
      masterXprv:
        'xprv9s21ZrQH143K3h3fDYiay8mocZ3afhfULfb5GX8kCBdno77K4HiA15Tg23wpbeF1pLfs1c5SPmYHrEpTuuRhxMwvKDwqdKiGJS9XFKzUsAF',
    },
    {
      name: 'existing public ETH vector',
      mnemonic: ETH_VECTOR_MNEMONIC,
      seedHex: ETH_VECTOR_SEED_HEX,
      accountXprv:
        'xprv9yxpr2jZR35N6RHqgKAv2HCg1FnBvnSEgTi6ywrQSXkpVdUC2PmDLUMyK8GcEK2ca6i9ujqmnh5coVg9Mu9in194c5KYsG1KJzspxBYTmds',
      masterXprv:
        'xprv9s21ZrQH143K3Z5LVjLkoHSa1bsnRiMAGwPBwcL45YuU98ku7wcsaq72fC15FHnZRuZm1QY6r3azFttpb2CZxwJZqS3fZz5TerqqT7DvnBv',
    },
  ] as const;

  for (const vector of vectors) {
    it(
      `${vector.name}: seed matches; account xprv at m/44'/0'/0' matches and is not the master xprv`,
      async () => {
        const core = await loadCore();
        const wallet = requireWalletCore(core.HDWallet.createWithMnemonic(
          vector.mnemonic,
          'TREZOR',
        ), 'wallet');

        try {
          expect(Buffer.from(wallet.seed()).toString('hex')).toBe(
            vector.seedHex,
          );

          // Wallet Core 4.9.3 returns the account key, not the master key.
          const accountXprv = wallet.getExtendedPrivateKey(
            core.Purpose.bip44,
            core.CoinType.bitcoin,
            core.HDVersion.xprv,
          );

          expect(accountXprv).toBe(vector.accountXprv);
          expect(accountXprv).not.toBe(vector.masterXprv);
        } finally {
          wallet.delete();
        }
      },
    );
  }
});

describe('createPartialSigner facade', () => {
  const chains = [
    { chain: 'eth', signatureLength: 65 },
    { chain: 'btc', signatureLength: 65 },
    { chain: 'trx', signatureLength: 65 },
    { chain: 'ton', signatureLength: 64 },
  ] as const;

  // 30 s budget: deriveAddresses derives all 95 chains for two
  // mnemonics plus eight partial signers; measured 5269 ms on the CI
  // runner, over the 5 s default (run 48851317367). Assertions are
  // unchanged; only this test's budget moves.
  it('matches deriveAddresses on every chain for the ETH vector and a fresh mnemonic', async () => {
    const mnemonic = await createWallet();
    const fixtures = [
      { mnemonic: ETH_VECTOR_MNEMONIC, passphrase: 'TREZOR' },
      { mnemonic, passphrase: '' },
    ];

    for (const fixture of fixtures) {
      const addresses = await deriveAddresses(
        fixture.mnemonic,
        fixture.passphrase,
      );

      for (const { chain } of chains) {
        const signer = await createPartialSigner(
          fixture.mnemonic,
          fixture.passphrase,
          chain,
        );

        expect(signer.chain).toBe(chain);
        expect(signer.address).toBe(addresses[chain]);
      }
    }
  }, 30_000);

  it('rejects a 31-byte digest on every chain', async () => {
    const mnemonic = await createWallet();
    const digest = new Uint8Array(31);

    for (const { chain } of chains) {
      const signer = await createPartialSigner(mnemonic, '', chain);

      await expect(signer.signDigest(digest, createTransactionIntent(chain, '0x1111111111111111111111111111111111111111', '1', '1'))).rejects.toThrow(
        /^signDigest requires exactly 32 bytes$/,
      );
    }
  });

  it('B27 wave 2: signDigest refuses without a reviewed intent for its chain', async () => {
    const mnemonic = await createWallet();
    const signer = await createPartialSigner(mnemonic, '', 'eth');
    const digest = new Uint8Array(32).fill(0x42);
    await expect(
      signer.signDigest(digest, undefined as never),
    ).rejects.toThrow(/reviewed transaction intent/);
    await expect(
      signer.signDigest(
        digest,
        createTransactionIntent(
          'btc',
          '0x1111111111111111111111111111111111111111',
          '1',
          '1',
        ),
      ),
    ).rejects.toThrow(/does not match/);
  });

  it('returns 65-byte ETH/BTC/TRX signatures and 64-byte TON signatures', async () => {
    const mnemonic = await createWallet();
    const digest = new Uint8Array(32).fill(0x42);

    for (const { chain, signatureLength } of chains) {
      const signer = await createPartialSigner(mnemonic, '', chain);
      const signature = await signer.signDigest(digest, createTransactionIntent(chain, '0x1111111111111111111111111111111111111111', '1', '1'));

      expect(signature).toBeInstanceOf(Uint8Array);
      expect(signature).toHaveLength(signatureLength);
    }
  });

  // DA-011: a signer created before the vault locks (or is deleted) must
  // stop signing; a signer created after the invalidation signs normally.
  it('refuses to sign after invalidatePartialSigners, and a fresh signer still signs', async () => {
    const mnemonic = await createWallet();
    const digest = new Uint8Array(32).fill(0x42);
    const stale = await createPartialSigner(mnemonic, '', 'eth');
    const freshBefore = await createPartialSigner(mnemonic, '', 'eth');

    expect(await stale.signDigest(digest, createTransactionIntent('eth', '0x1111111111111111111111111111111111111111', '1', '1'))).toHaveLength(65);
    expect(await freshBefore.signDigest(digest, createTransactionIntent('eth', '0x1111111111111111111111111111111111111111', '1', '1'))).toHaveLength(65);

    invalidatePartialSigners();

    await expect(stale.signDigest(digest, createTransactionIntent('eth', '0x1111111111111111111111111111111111111111', '1', '1'))).rejects.toThrow(/Signer revoked/);
    await expect(stale.signMessage(new Uint8Array([1, 2, 3]))).rejects.toThrow(
      /Signer revoked/,
    );
    await expect(freshBefore.signDigest(digest, createTransactionIntent('eth', '0x1111111111111111111111111111111111111111', '1', '1'))).rejects.toThrow(
      /Signer revoked/,
    );

    const freshAfter = await createPartialSigner(mnemonic, '', 'eth');
    expect(await freshAfter.signDigest(digest, createTransactionIntent('eth', '0x1111111111111111111111111111111111111111', '1', '1'))).toHaveLength(65);
  });

  it('signs the same ETH digest deterministically', async () => {
    const mnemonic = await createWallet();
    const signer = await createPartialSigner(mnemonic, '', 'eth');
    const digest = new Uint8Array(32).fill(0x42);

    const first = (await signer.signDigest(digest, createTransactionIntent('eth', '0x1111111111111111111111111111111111111111', '1', '1'))).slice();
    const second = await signer.signDigest(digest, createTransactionIntent('eth', '0x1111111111111111111111111111111111111111', '1', '1'));

    expect(second).toEqual(first);
  });

  // 1A-F28: the signer keeps only this chain's key bytes, derived at
  // creation — two signers from the same phrase and path sign
  // identically, proving the bytes path reproduces the key without
  // re-opening the mnemonic on every sign.
  it('reproduces the same key across signer creations', async () => {
    const mnemonic = await createWallet();
    const digest = new Uint8Array(32).fill(0x42);
    const first = await createPartialSigner(mnemonic, '', 'eth');
    const second = await createPartialSigner(mnemonic, '', 'eth');

    expect(await second.signDigest(digest, createTransactionIntent('eth', '0x1111111111111111111111111111111111111111', '1', '1'))).toEqual(
      await first.signDigest(digest, createTransactionIntent('eth', '0x1111111111111111111111111111111111111111', '1', '1')),
    );
  });
});

describe('wallet core message signing, signer guards, and intents', () => {
  const message = new Uint8Array([0x00, 0x01, 0x7f, 0x80, 0xff]);
  const to = '0x1111111111111111111111111111111111111111';
  const otherTo = '0x2222222222222222222222222222222222222222';
  const amountBaseUnits = '1000';
  const sequence = '1';

  const signerFor = async (chain: 'eth' | 'btc' | 'trx' | 'ton') =>
    createPartialSigner(await createWallet(), '', chain);

  it('ETH signs the EIP-191 message hash and recovers its address', async () => {
    const signer = await signerFor('eth');
    const hash = hashMessage({ raw: message });
    const signature = await signer.signMessage(message);

    expect(signature).toEqual(await signer.signDigest(hexToBytes(hash), createTransactionIntent('eth', '0x1111111111111111111111111111111111111111', '1', '1')));

    const recovered = await recoverAddress({
      hash,
      signature: bytesToHex(signature),
    });

    expect(recovered.toLowerCase()).toBe(signer.address.toLowerCase());
  });

  it.each(['btc', 'trx'] as const)(
    '%s signs the domain-separated message hash (B27)',
    async (chain) => {
      const signer = await signerFor(chain);
      const signature = await signer.signMessage(message);

      // B27: never the plain SHA-256 of the message, so a
      // signature cannot be replayed as a raw digest.
      expect(signature).not.toEqual(
        await signer.signDigest(hexToBytes(sha256(message)), createTransactionIntent(chain, '0x1111111111111111111111111111111111111111', '1', '1')),
      );
      expect(signature).toEqual(await signer.signMessage(message));
    },
  );

  it('TON returns 64 deterministic message-signature bytes', async () => {
    const signer = await signerFor('ton');
    const first = await signer.signMessage(message);
    const second = await signer.signMessage(message);

    expect(first).toBeInstanceOf(Uint8Array);
    expect(first).toHaveLength(64);
    expect(second).toHaveLength(64);
    expect(second).toEqual(first);
  });


  it('rejects an empty recipient and a non-numeric amount', () => {
    expect(() =>
      createTransactionIntent('eth', '', amountBaseUnits, sequence),
    ).toThrow(Error);

    expect(() =>
      createTransactionIntent('eth', to, 'not-a-number', sequence),
    ).toThrow(Error);
  });


  it('names to when only the transaction recipient differs', () => {
    const intent = createTransactionIntent(
      'eth',
      to,
      amountBaseUnits,
      sequence,
    );
    const transaction = {
      chain: "eth" as const,
      to,
      amountBaseUnits,
      sequence,
    };

    expect(() =>
      assertIntentMatchesTransaction(intent, transaction),
    ).not.toThrow();

    expect(() =>
      assertIntentMatchesTransaction(intent, {
        ...transaction,
        to: otherTo,
      }),
    ).toThrow(new Error('Signing intent mismatch: to.'));
  });
});

describe('deriveDevnetAddressesAt (temporary devnet mode)', () => {
  it('derives tb1q BTC at the testnet coin-type path with the same witness program as the key', async () => {
    const core = await loadCore();
    const wallet = requireWalletCore(core.HDWallet.createWithMnemonic(TEST_VECTOR_MNEMONIC, ''), 'wallet');
    // Independent route to the key at m/84'/1'/0'/0/0 (coin type 1):
    // hash160 of its compressed public key must equal the tb1q program.
    const key = requireWalletCore(wallet.getKey(core.CoinType.bitcoin, "m/84'/1'/0'/0/0"), 'derived key');
    let expectedProgram: number[];
    try {
      const pubkey = key.getPublicKeySecp256k1(true);
      try {
        const compressed = new Uint8Array(pubkey.data());
        const hash = ripemd160(sha256(compressed));
        expectedProgram = Array.from(hexToBytes(hash));
      } finally {
        pubkey.delete();
      }
    } finally {
      key.delete();
      wallet.delete();
    }

    const devnet = await deriveDevnetAddressesAt(TEST_VECTOR_MNEMONIC, '', 0, 0);
    expect(devnet.btc.startsWith('tb1q')).toBe(true);
    const decoded = decodeBtcBech32(devnet.btc);
    expect(decoded).not.toBeNull();
    expect(decoded?.hrp).toBe('tb');
    expect(decoded?.witnessVersion).toBe(0);
    expect(decoded?.program).toEqual(expectedProgram);
  });

  it('reuses the mainnet address for ETH and TRX, and derives TON from its separate devnet key (S4)', async () => {
    const mainnet = await deriveAddresses(TEST_VECTOR_MNEMONIC);
    const devnet = await deriveDevnetAddressesAt(TEST_VECTOR_MNEMONIC, '', 0, 0);
    expect(devnet.eth).toBe(mainnet.eth);
    expect(devnet.eth).toBe('0x9858EfFD232B4033E47d90003D41EC34EcaEda94');
    expect(devnet.trx).toBe(mainnet.trx);
    expect(devnet.trx).toBe('TUEZSdKsoDHQMeZwihtdoBiN46zxhGWYdH');
    // S4: a separate devnet key (m/44'/1'/0'/0'), testnet-flagged
    // (0Q) — a different account hash from the mainnet UQ address,
    // so a devnet signature cannot replay on the mainnet wallet.
    expect(devnet.ton.startsWith('0Q')).toBe(true);
    expect(devnet.ton).toBe('0QAtgnVBVhhR69tcJE1MiFHEzZrM2JomYIbPrXJ3tMSz3gNM');
    expect(devnet.ton).not.toBe('0QAzWZa6nM5mJev91wGc7VCSfBoIsYRqKJpV78N8Add9-akS');
    // The other nine chains stay mainnet-only.
    expect(devnet.sol).toBe(mainnet.sol);
    expect(devnet.bsc).toBe(mainnet.bsc);
    expect(devnet.ltc).toBe(mainnet.ltc);
    expect(devnet.doge).toBe(mainnet.doge);
  });

  it('changes BTC and TON at index 1 (Lane A: TON rotates too)', async () => {
    const base = await deriveDevnetAddressesAt(TEST_VECTOR_MNEMONIC, '', 0, 0);
    const next = await deriveDevnetAddressesAt(TEST_VECTOR_MNEMONIC, '', 0, 1);
    expect(next.btc).not.toBe(base.btc);
    expect(next.btc.startsWith('tb1q')).toBe(true);
    expect(next.ton).not.toBe(base.ton);
    expect(next.ton.startsWith('0Q')).toBe(true);
    expect(next.eth).not.toBe(base.eth);
  });

  it('rejects an invalid mnemonic', async () => {
    await expect(
      deriveDevnetAddressesAt('abandon abandon', '', 0, 0),
    ).rejects.toThrow('Invalid mnemonic.');
  });

  it('rejects a negative account and an out-of-range index', async () => {
    await expect(
      deriveDevnetAddressesAt(TEST_VECTOR_MNEMONIC, '', -1, 0),
    ).rejects.toThrow(RangeError);
    await expect(
      deriveDevnetAddressesAt(TEST_VECTOR_MNEMONIC, '', 0, 0x80000000),
    ).rejects.toThrow(RangeError);
  });
});


describe('NFKD passphrase derivation (P1.4)', () => {
  it('composed and decomposed café derive identical addresses', async () => {
    const composed = await deriveAddresses(TEST_VECTOR_MNEMONIC, 'caf\u00e9');
    const decomposed = await deriveAddresses(TEST_VECTOR_MNEMONIC, 'cafe\u0301');
    expect(composed).toEqual(decomposed);
    const plain = await deriveAddresses(TEST_VECTOR_MNEMONIC, '');
    expect(composed.eth).not.toBe(plain.eth);
  });

  it('deriveAddressesAt and deriveAddressAt agree under composed form', async () => {
    const at = await deriveAddressesAt(TEST_VECTOR_MNEMONIC, 'caf\u00e9', 0, 1);
    const one = await deriveAddressAt(TEST_VECTOR_MNEMONIC, 'cafe\u0301', 'eth', 0, 1);
    expect(at.eth).toBe(one);
  });
});
