import { Buffer } from 'node:buffer';
import { createHash } from 'node:crypto';
import { describe, expect, it } from 'vitest';
import {
  deriveAddress,
  deriveAddresses,
  isEngineReady,
  validateAccountKey,
  validateExtendedKey,
  validateSolanaAddress,
  validateTonAddress,
} from './boundary';

const btcZpub =
  'zpub6rNUNtxSa9Gxvm4Bdxf1MPMwrvkzwDx6vP96Hkzw3jiQKdg3fhXBStxjn12YixQB8h88B3RMSRscRstf9AEVaYr3MAqVBEWBDuEJU4PGaT9';
// F-17: BIP-49 ypub, the BTC fixture zpub re-versioned to 049d7cb2. It is
// the same key, so the repo's bech32 derivation gives the same addresses;
// independently, bip-utils derives the BIP-49 P2SH address
// 34JdW53BKMNqjQXGU33G4N65VxbYdw6jFd at m/49'/0'/0'/0/0.
const btcYpub =
  'ypub6XYD5EHXRTjV5Ts4obsP9JGSgxcYzbxc1GcsWN73fjLXGXrpR3McpqJbko4xj3kFj41KRZpnymX4YbH6RTpUnKASUq94bKggxBAf5Wpvbv5';
const ethXpub =
  'xpub6BsRBaXawwf5vGydzpBSDXrQJ5rZKrZQGPTWkXRTWXz1KZ11D8TixEwX3uBWHwZE1DzQJuyLT9hgZcp4bFKfYNCx5cYCYBQqP5jbxcVQumc';
const trxXpub =
  'xpub6BuGaD9QhYL3taLFfDBrnJJTd6NnLniCBKVJsRsev1Ct9ZUfwPTwqDZSfPhFkmWvM9CA8veqHQWeBMnUgxPEv41H1Bqb3QbkZ3zpCRzzaeF';
const ltcLtub =
  'Ltub2ZANw57Fi4JfMGenngwfZMqDrsccTf2m3qEjvLuk8faGXB973sSqGttAdKBvGSCLG9DXh2yxaUB9qpwQUe2zCCtrZPhjxGuMAWqL6F7Xrpd';
const dogeDgub =
  'dgub8rUhDtD3YFGZTUphBfpBbzvFxSMKQXYLzg87Me2ta78r2SdVLmypBUkkxrrn9RTnchsyiJSkHZyLWxD13ibBiXtuFWktBoDaGaZjQUBLNLs';
// Lane C: Wallet Core serialises the DOGE account key as dpub (version
// 02fda926); the dgub above (02facafd) is the same key in the other
// serialisation. Both are DOGE-only versions. The wallet's own export
// is the dpub, so its own watch-only validation must accept it.
const dogeDpub =
  'dpubZG2yVAE9cxzbb951cYM2av1gxG46wXAdAKDDJEcTLC7cSFUvHbVo8mMYqZDAe2dPyigxSve76Kvi537CVzxjyhZnNPCRBCm6HJKTqYSjKSn';
// Lane A: the LTC account key above (ltcLtub) re-versioned to zpub
// (04b24746) — Trust Wallet lists zpub as Litecoin's segwit xpub, so
// other LTC wallets export it. Same 78 payload bytes, new checksum
// (Python oracle); the test below re-derives it in-test, so a typo in
// the fixture cannot hide.
const ltcZpub =
  'zpub6rPo5mF47z5coVm5rvWv7fv181awb7Vckn5Cf3xQXBVKu18kuBHDhNi1Jrb4br6vVD3ZbrnXemEsWJoR18mZwkUdzwD8TQnHDUCGxqZ6swA';

const fixtures = [
  {
    chain: 'btc',
    xpub: btcZpub,
    addresses: [
      'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd',
      'bc1qm7td3gmpsddct487a54wqylml0t8q6np64k8za',
    ],
  },
  {
    chain: 'eth',
    xpub: ethXpub,
    addresses: [
      '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7',
      '0xD6c3112a8Db4991a7359018F15e501dfEE316d59',
    ],
  },
  {
    chain: 'trx',
    xpub: trxXpub,
    addresses: [
      'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c',
      'TWuKAx5ibV2fa65UL4Rg4W4hke3LdE2G8B',
    ],
  },
] as const;

const addressCases = fixtures.flatMap(({ chain, xpub, addresses }) =>
  addresses.map((address, index) => ({ chain, xpub, index, address })),
);

const BASE58_ALPHABET =
  '123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz';

function decodeBase58(input: string): Buffer {
  let value = 0n;

  for (const character of input) {
    const digit = BASE58_ALPHABET.indexOf(character);
    if (digit < 0) {
      throw new Error('Invalid base58 character');
    }
    value = value * 58n + BigInt(digit);
  }

  const bytes: number[] = [];
  while (value > 0n) {
    bytes.push(Number(value % 256n));
    value /= 256n;
  }

  // Preserve the zero bytes represented by leading '1' characters.
  for (const character of input) {
    if (character !== '1') {
      break;
    }
    bytes.push(0);
  }

  return Buffer.from(bytes.reverse());
}

function encodeBase58(bytes: Uint8Array): string {
  let value = 0n;
  for (const byte of bytes) {
    value = value * 256n + BigInt(byte);
  }

  let encoded = '';
  while (value > 0n) {
    encoded = BASE58_ALPHABET.charAt(Number(value % 58n)) + encoded;
    value /= 58n;
  }

  for (const byte of bytes) {
    if (byte !== 0) {
      break;
    }
    encoded = '1' + encoded;
  }

  return encoded;
}

function checksum(payload: Uint8Array): Buffer {
  const firstHash = createHash('sha256').update(payload).digest();
  return createHash('sha256').update(firstHash).digest().subarray(0, 4);
}

function mutatePayload(
  publicKey: string,
  mutate: (payload: Buffer) => void,
): string {
  const payload = decodeBase58(publicKey).subarray(0, -4);
  mutate(payload);
  return encodeBase58(Buffer.concat([payload, checksum(payload)]));
}

describe.sequential('watch-only engine boundary', () => {
  it('is uninitialised before any derivation', () => {
    expect(isEngineReady()).toBe(false);
  });

  it.each(fixtures)(
    'recognises the public $chain fixture on its own chain',
    async ({ chain, xpub }) => {
      await expect(validateExtendedKey(xpub, chain)).resolves.toMatchObject({
        ok: true,
      });
    },
  );

  it('rejects an extended key with a corrupted checksum', async () => {
    const replacement = ethXpub.endsWith('1') ? '2' : '1';
    const corrupted = ethXpub.slice(0, -1) + replacement;

    await expect(validateExtendedKey(corrupted, 'eth')).resolves.toMatchObject({
      ok: false,
      reason: 'invalid-checksum',
    });
  });

  it('rejects a BTC version when validating for ETH', async () => {
    await expect(validateExtendedKey(btcZpub, 'eth')).resolves.toMatchObject({
      ok: false,
      reason: 'version-not-allowed',
    });
  });

  it('recognises the LTC fixture on its own chain', async () => {
    await expect(validateExtendedKey(ltcLtub, 'ltc')).resolves.toMatchObject({
      ok: true,
    });
  });

  it('recognises the DOGE fixture on its own chain', async () => {
    await expect(validateExtendedKey(dogeDgub, 'doge')).resolves.toMatchObject({
      ok: true,
    });
  });

  it('recognises the Wallet Core DOGE dpub serialisation on its own chain (Lane C)', async () => {
    await expect(validateExtendedKey(dogeDpub, 'doge')).resolves.toMatchObject({
      ok: true,
    });
    await expect(validateAccountKey(dogeDpub, 'doge')).resolves.toMatchObject({
      ok: true,
    });
  });

  it('derives DOGE addresses from the dpub exactly like from the dgub (Lane C)', async () => {
    expect(await deriveAddress('doge', dogeDpub, 0)).toBe(
      'DTkd5ZVxsernAkEVuvyp7bAW3oMYz9nH5H',
    );
    expect(await deriveAddress('doge', dogeDpub, 1)).toBe(
      'DTZz4xP4sUGxfRrzkRapvXjN335EtPKsED',
    );
  });

  it('still rejects a BTC version when validating for DOGE (Lane C)', async () => {
    await expect(validateExtendedKey(btcZpub, 'doge')).resolves.toMatchObject({
      ok: false,
      reason: 'version-not-allowed',
    });
  });

  it('rejects an LTC version when validating for BTC', async () => {
    await expect(validateExtendedKey(ltcLtub, 'btc')).resolves.toMatchObject({
      ok: false,
      reason: 'version-not-allowed',
    });
  });

  it('accepts a BTC-version zpub when validating for LTC (Lane A)', async () => {
    // Lane A: zpub (04b24746) is BTC's version too, and LTC accepts it —
    // the version alone cannot tell a BTC zpub from an LTC zpub, so the
    // chain chosen at import is the disambiguator. The same key derives
    // LTC addresses when imported as LTC (see the Lane A LTC zpub tests)
    // and BTC addresses when imported as BTC. This supersedes the old
    // rejection recorded in docs/DECISIONS.md (deep audit, Lane C).
    await expect(validateExtendedKey(btcZpub, 'ltc')).resolves.toMatchObject({
      ok: true,
    });
  });

  it('rejects a private-key marker constructed from a public fixture', async () => {
    const privateKeyVector = mutatePayload(ethXpub, (payload) => {
      payload[45] = 0x00;
    });

    await expect(
      validateExtendedKey(privateKeyVector, 'eth'),
    ).resolves.toMatchObject({
      ok: false,
      reason: 'private-key',
    });
  });

  it('rejects an invalid compressed public point', async () => {
    const invalidPoint = mutatePayload(btcZpub, (payload) => {
      payload[45] = 0x02;
      payload.fill(0xff, 46, 78);
    });

    await expect(validateExtendedKey(invalidPoint, 'btc')).resolves.toMatchObject({
      ok: false,
      reason: 'invalid-point',
    });
  });

  it('rejects a small-x non-residue point (Legendre branch, T42)', async () => {
    const nonResidue = mutatePayload(btcZpub, (payload) => {
      payload[45] = 0x02;
      payload.fill(0, 46, 78);
      payload[77] = 5;
    });

    await expect(validateExtendedKey(nonResidue, 'btc')).resolves.toMatchObject({
      ok: false,
      reason: 'invalid-point',
    });
  });

  it('accepts the small-x valid point x=1 (Legendre branch, T42)', async () => {
    const validSmall = mutatePayload(btcZpub, (payload) => {
      payload[45] = 0x02;
      payload.fill(0, 46, 78);
      payload[77] = 1;
    });

    await expect(validateExtendedKey(validSmall, 'btc')).resolves.toMatchObject({
      ok: true,
    });
  });

  it('rejects over-long input without scanning it (T42)', async () => {
    await expect(validateExtendedKey('1'.repeat(200), 'btc')).resolves.toMatchObject({
      ok: false,
      reason: 'invalid-length',
    });
    await expect(validateExtendedKey('z'.repeat(113), 'btc')).resolves.toMatchObject({
      ok: false,
      reason: 'invalid-length',
    });
    await expect(validateExtendedKey('z'.repeat(1000000), 'btc')).resolves.toMatchObject({
      ok: false,
      reason: 'invalid-length',
    });
  });

  it('rejects the two further private versions with the private-key reason (T40-F2)', async () => {
    // 0295b005 and 02aa7a99 are in the documented 8-version private set
    // (docs/05-watch-only/README.md) and in the shared Node validator;
    // the web validator previously reported them as version-not-allowed.
    for (const version of [
      [0x02, 0x95, 0xb0, 0x05],
      [0x02, 0xaa, 0x7a, 0x99],
    ] as const) {
      const privateVersion = mutatePayload(ethXpub, (payload) => {
        payload[0] = version[0];
        payload[1] = version[1];
        payload[2] = version[2];
        payload[3] = version[3];
      });

      await expect(
        validateExtendedKey(privateVersion, 'eth'),
      ).resolves.toMatchObject({
        ok: false,
        reason: 'private-key',
      });
    }
  });

  it('rejects depth-0 keys with nonzero fingerprint or child number (T40-F1)', async () => {
    // Same vectors as the shared Node validator's DEPTH0_* regressions
    // (test/smoke.test.js): depth 0 with fingerprint 00000001 / child 00000001.
    const depth0Fingerprint =
      'xpub661MyMwTWkfYbGsHSkBPfK8hV3UhGjbN4hYBHFNRsZRFaUa3Eg5jKNwq1HMHBXDCDy9zSQTnhJgVAJY3gs8sTpDdrNWrHzwdEoY7Lf6dzxA';
    const depth0Child =
      'xpub661MyMwAqRbcHG7iAofhFTywCv8fdScxFvDJvpPZrQfnYjTChfcdCM7UWu179f4DmYcB4d3xuhXR1fFqeykXjsYQFQ9WHho2G6GX5dSHoAV';

    for (const key of [depth0Fingerprint, depth0Child]) {
      await expect(validateExtendedKey(key, 'btc')).resolves.toMatchObject({
        ok: false,
        reason: 'invalid-depth-metadata',
      });
    }
  });

  it.each(fixtures)(
    'accepts the account-0 fixtures with validateAccountKey (R02-F01)',
    async ({ chain, xpub }) => {
      await expect(validateAccountKey(xpub, chain)).resolves.toMatchObject({
        ok: true,
      });
    },
  );

  it('rejects non-account depths with validateAccountKey (R02-F01)', async () => {
    for (const depth of [0, 1, 2, 4, 5]) {
      const mutated = mutatePayload(btcZpub, (payload) => {
        payload[4] = depth;
        if (depth === 0) {
          payload.fill(0, 5, 13);
        }
      });

      await expect(validateExtendedKey(mutated, 'btc')).resolves.toMatchObject({
        ok: true,
      });
      await expect(validateAccountKey(mutated, 'btc')).resolves.toMatchObject({
        ok: false,
        reason: 'not-account-key',
      });
    }
  });

  it('rejects depth-3 non-account-0 child numbers with validateAccountKey (R02-F01)', async () => {
    for (const childNumber of [0x80000001, 0x00000000]) {
      const mutated = mutatePayload(btcZpub, (payload) => {
        payload[9] = (childNumber >>> 24) & 0xff;
        payload[10] = (childNumber >>> 16) & 0xff;
        payload[11] = (childNumber >>> 8) & 0xff;
        payload[12] = childNumber & 0xff;
      });

      await expect(validateExtendedKey(mutated, 'btc')).resolves.toMatchObject({
        ok: true,
      });
      await expect(validateAccountKey(mutated, 'btc')).resolves.toMatchObject({
        ok: false,
        reason: 'not-account-key',
      });
    }
  });

  it('deriveAddress rejects a depth-2 key before core invocation (R02-F01)', async () => {
    const depth2 = mutatePayload(btcZpub, (payload) => {
      payload[4] = 2;
    });

    await expect(deriveAddress('btc', depth2, 0)).rejects.toThrow(
      'extended key must be an account-level key (depth 3, account 0)',
    );
    await expect(deriveAddress('btc', btcZpub, 0)).resolves.toBe(
      'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd',
    );
  });

  it('rejects a character outside the base58 alphabet', async () => {
    const invalidBase58 = ethXpub.slice(0, 10) + '0' + ethXpub.slice(10);

    await expect(
      validateExtendedKey(invalidBase58, 'eth'),
    ).resolves.toMatchObject({
      ok: false,
      reason: 'invalid-base58',
    });
  });

  it('rejects an extended key with an invalid decoded length', async () => {
    const truncated = ethXpub.slice(0, 50);

    await expect(validateExtendedKey(truncated, 'eth')).resolves.toMatchObject({
      ok: false,
      reason: 'invalid-length',
    });
  });

  it('recognises the BIP-49 ypub for BTC (F-17)', async () => {
    await expect(validateExtendedKey(btcYpub, 'btc')).resolves.toMatchObject({
      ok: true,
    });
  });

  it('derives the ypub key to the verified BTC address at index 0 (F-17)', async () => {
    await expect(deriveAddress('btc', btcYpub, 0)).resolves.toBe(
      'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd',
    );
  });

  it('recognises the zpub serialisation for LTC (Lane A)', async () => {
    await expect(validateAccountKey(ltcZpub, 'ltc')).resolves.toMatchObject({
      ok: true,
    });
    // The fixture is the Ltub re-versioned: same payload, zpub version.
    const decoded = decodeBase58(ltcLtub);
    expect(decoded.subarray(0, 4).toString('hex')).toBe('019da462');
    const reversion = Buffer.concat([
      Buffer.from('04b24746', 'hex'),
      decoded.subarray(4, 78),
    ]);
    const checksum = createHash('sha256')
      .update(createHash('sha256').update(reversion).digest())
      .digest()
      .subarray(0, 4);
    expect(encodeBase58(Buffer.concat([reversion, checksum]))).toBe(ltcZpub);
  });

  it('derives the zpub key to the verified LTC address at index 0 (Lane A)', async () => {
    await expect(deriveAddress('ltc', ltcZpub, 0)).resolves.toBe(
      'ltc1qjmxnz78nmc8nq77wuxh25n2es7rzm5c2rkk4wh',
    );
    await expect(deriveAddress('ltc', ltcZpub, 1)).resolves.toBe(
      await deriveAddress('ltc', ltcLtub, 1),
    );
  });

  it.each(addressCases)(
    'derives the verified $chain address at index $index',
    async ({ chain, xpub, index, address }) => {
      await expect(deriveAddress(chain, xpub, index)).resolves.toBe(address);
    },
  );

  it('derives three BTC addresses in index order', async () => {
    const addresses = await deriveAddresses('btc', btcZpub, 3);

    expect(Array.isArray(addresses)).toBe(true);
    expect(addresses).toHaveLength(3);
    expect(addresses.slice(0, 2)).toEqual(fixtures[0].addresses);
    expect(addresses[2]).toMatch(/^bc1q/);
  });

  it.each([2147483648, -1, 1.5, NaN])(
    'rejects the invalid derivation index %s with an Error',
    async (index) => {
      await expect(
        deriveAddress('btc', btcZpub, index),
      ).rejects.toBeInstanceOf(Error);
    },
  );

  it('is initialised after a successful derivation', async () => {
    await deriveAddress('btc', btcZpub, 0);
    expect(isEngineReady()).toBe(true);
  });
});

describe('TON watch-only address validation (R01)', () => {
  const address = 'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn';

  it.each([
    [
      'non-bounceable',
      address,
      { ok: true, form: 'non-bounceable', workchain: 0 },
    ],
    [
      'bounceable',
      'EQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wDyEi',
      { ok: true, form: 'bounceable', workchain: 0 },
    ],
    [
      'raw',
      '0:bb819bc655d0b16613c06b3663e376da80171261f36fc1066899e8de98ce700f',
      { ok: true, form: 'raw', workchain: 0 },
    ],
    [
      'workchain -1',
      'Ef-7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD95q',
      { ok: true, form: 'bounceable', workchain: -1 },
    ],
  ] as const)('accepts %s', (_name, input, expected) => {
    expect(validateTonAddress(input)).toMatchObject(expected);
  });

  it.each([
    [
      'invalid checksum',
      'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zm',
      'invalid-checksum',
    ],
    [
      'testnet address',
      'kQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD5qo',
      'wrong-network',
    ],
    [
      'unsupported tag',
      'IQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD9Sp',
      'unsupported-version',
    ],
    ['12-word mnemonic', 'abandon '.repeat(11) + 'about', 'secret-like'],
    [
      'bare 64-hex address',
      'bb819bc655d0b16613c06b3663e376da80171261f36fc1066899e8de98ce700f',
      'invalid-format',
    ],
    [
      '47-character address',
      'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3z',
      'invalid-length',
    ],
    ['empty input', '', 'empty'],
    ['whitespace input', ' \t\n ', 'empty'],
  ] as const)('rejects %s', (_name, input, reason) => {
    expect(validateTonAddress(input)).toMatchObject({ ok: false, reason });
  });

  it('returns exactly the supplied address when five addresses are requested', async () => {
    await expect(deriveAddresses('ton', address, 5)).resolves.toEqual([address]);
  });

  it('rejects derivation at index 1', async () => {
    await expect(deriveAddress('ton', address, 1)).rejects.toThrow();
  });
});

describe('SOL watch-only address validation', () => {
  const address = 'GjJyeC1r2RgkuoCWMyPYkCWSGSGLcz266EaAkLA27AhL';

  it('accepts the probe address', () => {
    expect(validateSolanaAddress(address)).toEqual({ ok: true });
  });

  it.each([
    [
      'invalid base58 character',
      'GjJyeC1r2RgkuoCWMyPYkCWSGSGLcz266EaAkLA27Ah0',
      'invalid-length',
    ],
    [
      'short address',
      'GjJyeC1r2RgkuoCWMyPYkCWSGSGLcz266EaAkLA27',
      'invalid-length',
    ],
    ['64-byte key', '1'.repeat(64), 'secret-like'],
    ['12-word mnemonic', 'abandon '.repeat(11) + 'about', 'secret-like'],
    ['empty input', '', 'empty'],
    ['whitespace input', ' \t\n ', 'empty'],
  ] as const)('rejects %s', (_name, input, reason) => {
    expect(validateSolanaAddress(input)).toMatchObject({ ok: false, reason });
  });

  it('returns exactly the supplied address when five addresses are requested', async () => {
    await expect(deriveAddresses('sol', address, 5)).resolves.toEqual([address]);
  });

  it('rejects derivation at index 1', async () => {
    await expect(deriveAddress('sol', address, 1)).rejects.toThrow();
  });
});

describe('validateTonAddress devnet (temporary devnet mode)', () => {
  it('accepts testnet-flagged addresses in devnet mode', () => {
    expect(
      validateTonAddress('kQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD5qo', {
        devnet: true,
      }),
    ).toMatchObject({ ok: true, form: 'bounceable', workchain: 0 });
    expect(
      validateTonAddress('0QAzWZa6nM5mJev91wGc7VCSfBoIsYRqKJpV78N8Add9-akS', {
        devnet: true,
      }),
    ).toMatchObject({ ok: true, form: 'non-bounceable', workchain: 0 });
  });

  it('rejects mainnet addresses in devnet mode', () => {
    expect(
      validateTonAddress('UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn', {
        devnet: true,
      }),
    ).toMatchObject({ ok: false, reason: 'wrong-network' });
  });

  it('still rejects testnet addresses without the devnet flag', () => {
    expect(
      validateTonAddress('kQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD5qo'),
    ).toMatchObject({ ok: false, reason: 'wrong-network' });
  });

  it('rejects mainnet raw 0: addresses in devnet mode (1C-F04)', () => {
    expect(
      validateTonAddress(
        '0:2626cf30b702bdded845efc883efa45029ff59defdacc4ce7b8b0a5966d75002',
        { devnet: true },
      ),
    ).toMatchObject({ ok: false, reason: 'wrong-network' });
  });

  it('accepts testnet raw -1: addresses in devnet mode (1C-F04)', () => {
    expect(
      validateTonAddress(
        '-1:2626cf30b702bdded845efc883efa45029ff59defdacc4ce7b8b0a5966d75002',
        { devnet: true },
      ),
    ).toMatchObject({ ok: true, form: 'raw', workchain: -1 });
  });

  it('still accepts raw -1: addresses without the devnet flag (1C-F04)', () => {
    expect(
      validateTonAddress(
        '-1:2626cf30b702bdded845efc883efa45029ff59defdacc4ce7b8b0a5966d75002',
      ),
    ).toMatchObject({ ok: true, form: 'raw', workchain: -1 });
  });
});
