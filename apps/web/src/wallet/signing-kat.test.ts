/**
 * Signing known-answer tests + entropy fail-closed (audit B81).
 *
 * The fixture phrase is the published BIP-39 test vector already
 * used by lane-c-vectors.test.ts (public test data, never for
 * funds). Both curves here sign deterministically (secp256k1
 * RFC 6979, Ed25519 RFC 8032), so the exact signature bytes are
 * pinned: a wallet-core upgrade, a derivation-path change or a
 * curve mix-up changes these bytes and fails this file, instead
 * of silently producing different signatures in production.
 * The ETH signature is additionally recovered with viem, an
 * independent implementation, and must recover the fixture
 * address from lane-c-vectors.
 */
import { afterEach, describe, expect, it, vi } from 'vitest';
import { recoverAddress } from 'viem';
import { createPartialSigner, createWallet } from './core';
import { createTransactionIntent } from './signing-intent';

const MNEMONIC =
  'ripple scissors kick mammal hire column oak again sun offer wealth tomorrow wagon turn fatal';

// Digest bytes 0x00..0x1f.
const DIGEST = new Uint8Array(32);
for (let i = 0; i < 32; i += 1) DIGEST[i] = i;

function hex(bytes: Uint8Array): string {
  return [...bytes].map((b) => b.toString(16).padStart(2, '0')).join('');
}

describe('signing KATs (B81)', () => {
  it('secp256k1: ETH signature bytes are pinned and recover the fixture address', async () => {
    const signer = await createPartialSigner(MNEMONIC, '', 'eth');
    expect(signer.address).toBe(
      '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7',
    );
    const signature = await signer.signDigest(DIGEST, createTransactionIntent('eth', '0x1111111111111111111111111111111111111111', '1', '1'));
    expect(hex(signature)).toBe(
      'bab8bc7fbfaef74a479c2dd5dc2f70eed694b7e87424dc1a0c15d2fbf393ada0' +
        '2a6dd194aaffd74b4d632df107945cf965b2a1395214cebb279d9c01447882e601',
    );
    // Independent verification: viem recovers the signer from
    // r/s/v (v = recovery + 27) over the same digest.
    const v = (signature[64] ?? 0) + 27;
    const recovered = await recoverAddress({
      hash: `0x${hex(DIGEST)}`,
      signature: `0x${hex(signature.slice(0, 64))}${v
        .toString(16)
        .padStart(2, '0')}`,
    });
    expect(recovered).toBe(signer.address);
  }, 60_000);

  it('ed25519: TON signature bytes are pinned', async () => {
    const signer = await createPartialSigner(MNEMONIC, '', 'ton');
    expect(signer.address).toBe(
      'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn',
    );
    const signature = await signer.signDigest(DIGEST, createTransactionIntent('ton', '0x1111111111111111111111111111111111111111', '1', '1'));
    expect(signature).toHaveLength(64);
    expect(hex(signature)).toBe(
      '2ad37f713156cca7b454546e60d21a53c40e357807ecbca004bb863441b549f' +
        '78b61ad4d3a8ab3ea74468207093777e5c7a733a464371454e67f8c83601efb0a',
    );
  }, 60_000);

  it('a one-bit digest change changes the signature', async () => {
    const signer = await createPartialSigner(MNEMONIC, '', 'eth');
    const flipped = Uint8Array.from(DIGEST);
    flipped[0] = (flipped[0] ?? 0) ^ 1;
    const a = await signer.signDigest(DIGEST, createTransactionIntent('eth', '0x1111111111111111111111111111111111111111', '1', '1'));
    const b = await signer.signDigest(flipped, createTransactionIntent('eth', '0x1111111111111111111111111111111111111111', '1', '1'));
    expect(hex(a)).not.toBe(hex(b));
  }, 60_000);
});

describe('entropy fail-closed (B81)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('refuses to create a wallet when the RNG returns all-zero bytes', async () => {
    vi.stubGlobal('crypto', {
      getRandomValues: (bytes: Uint8Array) => bytes.fill(0),
    });
    await expect(createWallet()).rejects.toThrow(/constant bytes/);
  });

  it('refuses constant non-zero entropy', async () => {
    vi.stubGlobal('crypto', {
      getRandomValues: (bytes: Uint8Array) => bytes.fill(0xab),
    });
    await expect(createWallet()).rejects.toThrow(/constant bytes/);
  });

  it('refuses when secure random generation is unavailable', async () => {
    vi.stubGlobal('crypto', {});
    await expect(createWallet()).rejects.toThrow(
      /Secure random number generation is unavailable/,
    );
  });

  it('refuses when the RNG throws', async () => {
    vi.stubGlobal('crypto', {
      getRandomValues: () => {
        throw new Error('rng dead');
      },
    });
    await expect(createWallet()).rejects.toThrow('rng dead');
  });
});
