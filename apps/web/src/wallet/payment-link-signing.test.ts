import { describe, expect, it } from 'vitest';
import { ed25519 } from '@noble/curves/ed25519.js';
import { utf8ToBytes } from '@noble/hashes/utils.js';
import {
  canonicalPaymentLinkBytes,
  checkPaymentLinkSignature,
  derivePaymentSigningSeed,
  paymentKeyId,
  paymentSigningPublicKey,
  signPaymentLink,
} from './payment-link-signing';
import { bytesToBase64Url } from './api-key';
import { deriveApiKey } from './api-key';

// Disposable test seed only — never a real phrase.
const SEED = new Uint8Array(64).map((_, i) => (i * 7 + 3) % 256);
const OTHER_SEED = new Uint8Array(64).map((_, i) => (i * 11 + 5) % 256);

const SINGLE =
  'https://example.invalid/bawa/pay?chain=btc&to=1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa&amount=0.01&label=Test+payment&name=Test+Merchant&iat=1766000000&id=inv-1';
const MULTI =
  'https://example.invalid/bawa/pay?mode=multi&price=25&pchain=eth&opt=eth%7CETH%7C%7C&aevm=0x742d35Cc6634C0532925a3b844Bc454e4438f44e&label=Test&iat=1766000000&id=inv-2';

function check(link: string) {
  return checkPaymentLinkSignature(new URL(link).searchParams);
}

describe('signed payment links', () => {
  it('round-trips single and multi links as signed', () => {
    const key = derivePaymentSigningSeed(SEED);
    expect(check(signPaymentLink(SINGLE, key)).state).toBe('signed');
    expect(check(signPaymentLink(MULTI, key)).state).toBe('signed');
  });

  it('v2 canonical bytes are injective over the v1 collision shape', () => {
    // Error-fix 2026-12-25: under v1, [(amount,1),(to,0xABC)]
    // and the single entry [(amount\0 1\0 1\0to, 0xABC)] produced
    // identical bytes. Length-prefixed keys must separate them.
    const a = new URLSearchParams([
      ['amount', '1'],
      ['to', '0xABC'],
    ]);
    const b = new URLSearchParams([['amount\0 1\0 1\0to', '0xABC']]);
    expect(canonicalPaymentLinkBytes(a)).not.toEqual(
      canonicalPaymentLinkBytes(b),
    );
  });

  it('a pre-v2 (v1-signed) link still verifies; a control-char key is altered', () => {
    const key = derivePaymentSigningSeed(SEED);
    const url = new URL(SINGLE);
    const publicKey = paymentSigningPublicKey(key);
    url.searchParams.set('pk', bytesToBase64Url(publicKey));
    url.searchParams.set('kid', paymentKeyId(publicKey));
    // Rebuild the v1 canonical bytes exactly as the old signer did.
    const entries: Array<[string, string]> = [];
    url.searchParams.forEach((value, k) => entries.push([k, value]));
    entries.sort((x, y) => (x[0] < y[0] ? -1 : x[0] > y[0] ? 1 : 0));
    const chunks: Uint8Array[] = [utf8ToBytes('bawa/payment-link/v1\nsingle\n')];
    for (const [k, value] of entries) {
      const valueBytes = utf8ToBytes(value);
      chunks.push(
        utf8ToBytes(`${k}\0${valueBytes.length}\0`),
        valueBytes,
        new Uint8Array([0]),
      );
    }
    const v1Bytes = new Uint8Array(
      chunks.reduce((sum, c) => sum + c.length, 0),
    );
    let offset = 0;
    for (const chunk of chunks) {
      v1Bytes.set(chunk, offset);
      offset += chunk.length;
    }
    url.searchParams.set(
      'sig',
      bytesToBase64Url(ed25519.sign(v1Bytes, key)),
    );
    expect(check(url.toString()).state).toBe('signed');
    // The collision shape itself never verifies, even v2-signed.
    const evil = new URL(signPaymentLink(SINGLE, key));
    evil.searchParams.set('amount\0 1\0 1\0to', '0xABC');
    expect(check(evil.toString()).state).toBe('altered');
  });

  it('legacy unsigned links stay unsigned', () => {
    expect(check(SINGLE)).toEqual({ state: 'unsigned', keyId: null });
    expect(check(MULTI).state).toBe('unsigned');
  });

  it('any field tamper reads altered', () => {
    const key = derivePaymentSigningSeed(SEED);
    const signed = signPaymentLink(SINGLE, key);
    const tampers: Array<[string, string]> = [
      ['amount', '0.02'],
      ['to', '1BoatSLRHtKNngkdXEeobR76b53LETtpyT'],
      ['name', 'Real Bank'],
      ['label', 'Other'],
      ['iat', '1700000000'],
      ['id', 'inv-9'],
      ['chain', 'ltc'],
    ];
    for (const [field, value] of tampers) {
      const url = new URL(signed);
      url.searchParams.set(field, value);
      expect(check(url.toString()).state, field).toBe('altered');
    }
    const added = new URL(signed);
    added.searchParams.set('redir', 'https://evil.example/return');
    expect(check(added.toString()).state).toBe('altered');
    const strippedIat = new URL(signed);
    strippedIat.searchParams.delete('iat');
    expect(check(strippedIat.toString()).state).toBe('altered');
  });

  it('partial stripping is altered, full stripping is legacy unsigned', () => {
    const key = derivePaymentSigningSeed(SEED);
    const signed = signPaymentLink(SINGLE, key);
    for (const drop of [['sig'], ['pk'], ['kid']]) {
      const url = new URL(signed);
      for (const k of drop) url.searchParams.delete(k);
      // kid alone is optional metadata: dropping it still verifies
      // because kid is inside the signed set only when present at
      // signing time — removing it changes canonical bytes.
      expect(check(url.toString()).state, drop.join()).toBe('altered');
    }
    const legacy = new URL(signed);
    legacy.searchParams.delete('sig');
    legacy.searchParams.delete('pk');
    legacy.searchParams.delete('kid');
    expect(check(legacy.toString()).state).toBe('unsigned');
  });

  it('duplicate or malformed sig/pk is altered, never crashes', () => {
    const key = derivePaymentSigningSeed(SEED);
    const signed = signPaymentLink(SINGLE, key);
    const dup = new URL(signed);
    dup.searchParams.append('sig', dup.searchParams.get('sig') ?? '');
    expect(check(dup.toString()).state).toBe('altered');
    const garbage = new URL(signed);
    garbage.searchParams.set('sig', '!!!not-base64!!!');
    expect(check(garbage.toString()).state).toBe('altered');
    const short = new URL(signed);
    short.searchParams.set('pk', 'AAAA');
    expect(check(short.toString()).state).toBe('altered');
  });

  it('signature cannot transplant single to multi', () => {
    const key = derivePaymentSigningSeed(SEED);
    const signedSingle = new URL(signPaymentLink(SINGLE, key));
    const multi = new URL(MULTI);
    multi.searchParams.set('pk', signedSingle.searchParams.get('pk') ?? '');
    multi.searchParams.set('kid', signedSingle.searchParams.get('kid') ?? '');
    multi.searchParams.set('sig', signedSingle.searchParams.get('sig') ?? '');
    expect(check(multi.toString()).state).toBe('altered');
  });

  it('another key signing same params verifies under its own kid (identity limit)', () => {
    const mine = check(signPaymentLink(SINGLE, derivePaymentSigningSeed(SEED)));
    const theirs = check(
      signPaymentLink(SINGLE, derivePaymentSigningSeed(OTHER_SEED)),
    );
    expect(mine.state).toBe('signed');
    expect(theirs.state).toBe('signed');
    expect(theirs.keyId).not.toBe(mine.keyId);
  });

  it('key derivation is deterministic, generation-rotates, domain-separated from API key', () => {
    const a = derivePaymentSigningSeed(SEED, 0);
    const b = derivePaymentSigningSeed(SEED, 0);
    const rotated = derivePaymentSigningSeed(SEED, 1);
    expect(paymentKeyId(paymentSigningPublicKey(a))).toBe(
      paymentKeyId(paymentSigningPublicKey(b)),
    );
    expect(paymentKeyId(paymentSigningPublicKey(rotated))).not.toBe(
      paymentKeyId(paymentSigningPublicKey(a)),
    );
    // Signing seed bytes never appear in the bwk_ API key text.
    expect(deriveApiKey(SEED, 0)).not.toContain(
      Buffer.from(a).toString('base64url'),
    );
    // Old links still verify after rotation (pk travels in link).
    expect(check(signPaymentLink(SINGLE, a)).state).toBe('signed');
  });

  it('query reordering still verifies', () => {
    const key = derivePaymentSigningSeed(SEED);
    const signed = new URL(signPaymentLink(SINGLE, key));
    const reversed = new URLSearchParams(
      [...signed.searchParams.entries()].reverse(),
    );
    expect(checkPaymentLinkSignature(reversed).state).toBe('signed');
  });
});

describe('merchant identity pinning (Lane B)', () => {
  function memoryStorage() {
    const map = new Map<string, string>();
    return {
      getItem: (key: string) => map.get(key) ?? null,
      setItem: (key: string, value: string) => {
        map.set(key, value);
      },
      dump: () => [...map.values()].join(' '),
    };
  }
  const paramsOf = (link: string) => new URL(link).searchParams;

  it('strip-downgrade to unsigned hard-stops after a signed first sight', async () => {
    const { checkPaymentIdentityPin, rememberPaymentIdentityPin } =
      await import('./payment-link-signing');
    const storage = memoryStorage();
    const signed = signPaymentLink(SINGLE, derivePaymentSigningSeed(SEED));
    // First sight: no pin yet, signed link is ok and pins.
    expect(
      checkPaymentIdentityPin(paramsOf(signed), check(signed), storage).state,
    ).toBe('ok');
    expect(
      rememberPaymentIdentityPin(paramsOf(signed), check(signed), storage),
    ).toBe(true);
    // The stored pin carries no merchant name or address.
    expect(storage.dump()).not.toContain('Test Merchant');
    expect(storage.dump()).not.toContain('1A1zP1');
    // Same merchant, signature stripped: downgrade.
    expect(
      checkPaymentIdentityPin(paramsOf(SINGLE), check(SINGLE), storage).state,
    ).toBe('downgrade');
    // The genuine signed link still passes.
    expect(
      checkPaymentIdentityPin(paramsOf(signed), check(signed), storage).state,
    ).toBe('ok');
  });

  it('a different signing key for the same merchant is an identity change', async () => {
    const { checkPaymentIdentityPin, rememberPaymentIdentityPin } =
      await import('./payment-link-signing');
    const storage = memoryStorage();
    const signed = signPaymentLink(SINGLE, derivePaymentSigningSeed(SEED));
    rememberPaymentIdentityPin(paramsOf(signed), check(signed), storage);
    const impostor = signPaymentLink(
      SINGLE,
      derivePaymentSigningSeed(OTHER_SEED),
    );
    expect(check(impostor).state).toBe('signed');
    expect(
      checkPaymentIdentityPin(paramsOf(impostor), check(impostor), storage)
        .state,
    ).toBe('identity-change');
    // Remembering never overwrites the first pin.
    rememberPaymentIdentityPin(paramsOf(impostor), check(impostor), storage);
    expect(
      checkPaymentIdentityPin(paramsOf(signed), check(signed), storage).state,
    ).toBe('ok');
  });

  it('first-seen unsigned and other merchants stay ok', async () => {
    const { checkPaymentIdentityPin, rememberPaymentIdentityPin } =
      await import('./payment-link-signing');
    const storage = memoryStorage();
    expect(
      checkPaymentIdentityPin(paramsOf(SINGLE), check(SINGLE), storage).state,
    ).toBe('ok');
    const signed = signPaymentLink(SINGLE, derivePaymentSigningSeed(SEED));
    rememberPaymentIdentityPin(paramsOf(signed), check(signed), storage);
    // A genuinely different merchant: different name AND recipient.
    const other = SINGLE.replace('Test+Merchant', 'Other+Shop').replace(
      '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa',
      '1BoatSLRHtKNngkdXEeobR76b53LETtpyT',
    );
    expect(
      checkPaymentIdentityPin(paramsOf(other), check(other), storage).state,
    ).toBe('ok');
  });

  it('H1: omitting the name cannot escape the pin (dual scope)', async () => {
    const { checkPaymentIdentityPin, rememberPaymentIdentityPin } =
      await import('./payment-link-signing');
    const storage = memoryStorage();
    const signed = signPaymentLink(SINGLE, derivePaymentSigningSeed(SEED));
    rememberPaymentIdentityPin(paramsOf(signed), check(signed), storage);
    // Stripped link with the name omitted entirely: the recipient
    // scope alone must still hard-stop.
    const nameless = new URL(SINGLE);
    nameless.searchParams.delete('name');
    expect(
      checkPaymentIdentityPin(
        nameless.searchParams,
        check(nameless.toString()),
        storage,
      ).state,
    ).toBe('downgrade');
    // Renamed merchant, same recipient, unsigned: still a downgrade.
    const renamed = SINGLE.replace('Test+Merchant', 'Other+Shop');
    expect(
      checkPaymentIdentityPin(paramsOf(renamed), check(renamed), storage)
        .state,
    ).toBe('downgrade');
    // Same name, different recipient, unsigned: name scope stops it.
    const redirected = SINGLE.replace(
      '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa',
      '1BoatSLRHtKNngkdXEeobR76b53LETtpyT',
    );
    expect(
      checkPaymentIdentityPin(paramsOf(redirected), check(redirected), storage)
        .state,
    ).toBe('downgrade');
    // Adding an extra recipient param does not change the scope set
    // out from under the pin.
    const padded = new URL(SINGLE);
    padded.searchParams.set('a_eth', '0x1111111111111111111111111111111111111111');
    expect(
      checkPaymentIdentityPin(padded.searchParams, check(padded.toString()), storage)
        .state,
    ).toBe('downgrade');
    // A different key signing a nameless link to the same recipient
    // is an identity change, not a fresh merchant.
    const impostor = signPaymentLink(
      nameless.toString(),
      derivePaymentSigningSeed(OTHER_SEED),
    );
    expect(
      checkPaymentIdentityPin(paramsOf(impostor), check(impostor), storage)
        .state,
    ).toBe('identity-change');
  });

  it('H1: spacing, punctuation and homoglyph name variants share the pin', async () => {
    const { checkPaymentIdentityPin, rememberPaymentIdentityPin } =
      await import('./payment-link-signing');
    const storage = memoryStorage();
    const signed = signPaymentLink(SINGLE, derivePaymentSigningSeed(SEED));
    rememberPaymentIdentityPin(paramsOf(signed), check(signed), storage);
    const variants = [
      'test merchant',
      'Test-Merchant',
      'Test  Merchant!',
      'Tеst Mеrchаnt', // Cyrillic е/а homoglyphs
      'Ｔｅｓｔ Ｍｅｒｃｈａｎｔ', // full-width, NFKC-folds
    ];
    for (const variant of variants) {
      const url = new URL(SINGLE);
      url.searchParams.set('name', variant);
      // Different recipient too, so only the folded name can stop it.
      url.searchParams.set('to', '1BoatSLRHtKNngkdXEeobR76b53LETtpyT');
      expect(
        checkPaymentIdentityPin(url.searchParams, check(url.toString()), storage)
          .state,
        variant,
      ).toBe('downgrade');
    }
  });

  it('H1: pins are never evicted to make room for a new merchant', async () => {
    const {
      checkPaymentIdentityPin,
      rememberPaymentIdentityPin,
      PAYMENT_IDENTITY_PINS_CAP,
      PAYMENT_IDENTITY_PINS_KEY,
    } = await import('./payment-link-signing');
    const storage = memoryStorage();
    const signed = signPaymentLink(SINGLE, derivePaymentSigningSeed(SEED));
    rememberPaymentIdentityPin(paramsOf(signed), check(signed), storage);
    // Fill the store to the cap with unrelated pins.
    const filler = Array.from(
      { length: PAYMENT_IDENTITY_PINS_CAP },
      (_, i) => ({ scope: `filler-${i}`, keyId: 'x', firstSeenMs: 0 }),
    );
    const real = JSON.parse(
      (storage as unknown as { dump: () => string }).dump(),
    ) as unknown[];
    storage.setItem(
      PAYMENT_IDENTITY_PINS_KEY,
      JSON.stringify([...real, ...filler].slice(0, PAYMENT_IDENTITY_PINS_CAP)),
    );
    // A new merchant cannot displace the known pins.
    const newcomer = signPaymentLink(
      SINGLE.replace('Test+Merchant', 'New+Shop').replace(
        '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa',
        '1BoatSLRHtKNngkdXEeobR76b53LETtpyT',
      ),
      derivePaymentSigningSeed(OTHER_SEED),
    );
    expect(
      rememberPaymentIdentityPin(paramsOf(newcomer), check(newcomer), storage),
    ).toBe(false);
    expect(
      checkPaymentIdentityPin(paramsOf(SINGLE), check(SINGLE), storage).state,
    ).toBe('downgrade');
  });
});

describe('published identity record + legacy sunset (partial-b)', () => {
  function memoryStorage() {
    const map = new Map<string, string>();
    return {
      getItem: (key: string) => map.get(key) ?? null,
      setItem: (key: string, value: string) => {
        map.set(key, value);
      },
    };
  }
  const paramsOf = (link: string) => new URL(link).searchParams;

  it('record round-trips; kid must recompute from pk', async () => {
    const {
      parsePaymentIdentityRecord,
      paymentIdentityRecord,
    } = await import('./payment-link-signing');
    const record = paymentIdentityRecord(
      'Test Merchant',
      ['1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa'],
      derivePaymentSigningSeed(SEED),
    );
    expect(parsePaymentIdentityRecord(record)).toEqual(record);
    expect(
      parsePaymentIdentityRecord({ ...record, kid: 'AAAAAAAAAAA' }),
    ).toBeNull();
    expect(parsePaymentIdentityRecord({ ...record, v: 2 })).toBeNull();
    expect(
      parsePaymentIdentityRecord({ ...record, recipients: [] }),
    ).toBeNull();
    expect(
      parsePaymentIdentityRecord({
        ...record,
        recipients: [
          '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa',
          '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa',
        ],
      }),
    ).toBeNull();
    expect(parsePaymentIdentityRecord(null)).toBeNull();
    expect(parsePaymentIdentityRecord('Test Merchant')).toBeNull();
  });

  it('pinning a published record stops a first-seen unsigned claim', async () => {
    const {
      checkPaymentIdentityPin,
      paymentIdentityRecord,
      rememberPublishedPaymentIdentity,
    } = await import('./payment-link-signing');
    const storage = memoryStorage();
    const record = paymentIdentityRecord(
      'Test Merchant',
      ['1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa'],
      derivePaymentSigningSeed(SEED),
    );
    expect(rememberPublishedPaymentIdentity(record, storage)).toBe(true);
    // No signed link was ever seen on this device, yet the legacy
    // unsigned claim and an impostor key both hard-stop.
    expect(
      checkPaymentIdentityPin(paramsOf(SINGLE), check(SINGLE), storage)
        .state,
    ).toBe('downgrade');
    const impostor = signPaymentLink(
      SINGLE,
      derivePaymentSigningSeed(OTHER_SEED),
    );
    expect(
      checkPaymentIdentityPin(paramsOf(impostor), check(impostor), storage)
        .state,
    ).toBe('identity-change');
    const genuine = signPaymentLink(
      SINGLE,
      derivePaymentSigningSeed(SEED),
    );
    expect(
      checkPaymentIdentityPin(paramsOf(genuine), check(genuine), storage)
        .state,
    ).toBe('ok');
  });

  it('sunset defaults to accept; phases are owner-dated only', async () => {
    const {
      LEGACY_UNSIGNED_SUNSET_DEFAULT,
      legacyUnsignedSunsetDecision,
    } = await import('./payment-link-signing');
    const now = 1_800_000_000_000;
    // Default policy: today's behaviour, forever, until owner dates.
    expect(
      legacyUnsignedSunsetDecision('unsigned', null, now),
    ).toBe('accept');
    expect(LEGACY_UNSIGNED_SUNSET_DEFAULT).toEqual({
      warnAfterMs: null,
      rejectUnsignedIssuedAfterMs: null,
      rejectAllUnsignedAfterMs: null,
    });
    const policy = {
      warnAfterMs: now - 3000,
      rejectUnsignedIssuedAfterMs: now - 2000,
      rejectAllUnsignedAfterMs: now + 1000,
    };
    // Signed/altered are never sunset decisions.
    expect(legacyUnsignedSunsetDecision('signed', null, now, policy)).toBe(
      'accept',
    );
    // Issued after the cut-off: reject. Before it: warn only.
    expect(
      legacyUnsignedSunsetDecision('unsigned', now - 1000, now, policy),
    ).toBe('reject');
    expect(
      legacyUnsignedSunsetDecision('unsigned', now - 5000, now, policy),
    ).toBe('warn');
    // Unknown age cannot prove it predates phase 2: warn, not reject.
    expect(legacyUnsignedSunsetDecision('unsigned', null, now, policy)).toBe(
      'warn',
    );
    // Phase 3 rejects every unsigned link, unknown age included.
    expect(
      legacyUnsignedSunsetDecision('unsigned', null, now + 1000, policy),
    ).toBe('reject');
    // Non-finite dates read as unset, never as epoch enforcement.
    expect(
      legacyUnsignedSunsetDecision('unsigned', null, now, {
        warnAfterMs: Number.NaN,
        rejectUnsignedIssuedAfterMs: Number.POSITIVE_INFINITY,
        rejectAllUnsignedAfterMs: -1,
      }),
    ).toBe('accept');
  });
});

describe('AP01 identity pin recovery', () => {
  function memoryStorage() {
    const map = new Map<string, string>();
    return {
      getItem: (key: string) => map.get(key) ?? null,
      setItem: (key: string, value: string) => {
        map.set(key, value);
      },
    };
  }
  const paramsOf = (link: string) => new URL(link).searchParams;

  it('forgetting a pin lets a checked key change re-pin', async () => {
    const {
      checkPaymentIdentityPin,
      rememberPaymentIdentityPin,
      forgetPaymentIdentityPins,
      resetPaymentIdentityPins,
      paymentIdentityPinCount,
    } = await import('./payment-link-signing');
    const storage = memoryStorage();
    const signed = signPaymentLink(SINGLE, derivePaymentSigningSeed(SEED));
    rememberPaymentIdentityPin(paramsOf(signed), check(signed), storage);
    const rotated = signPaymentLink(SINGLE, derivePaymentSigningSeed(OTHER_SEED));
    expect(
      checkPaymentIdentityPin(paramsOf(rotated), check(rotated), storage).state,
    ).toBe('identity-change');
    expect(forgetPaymentIdentityPins(paramsOf(rotated), storage)).toBeGreaterThan(0);
    expect(
      checkPaymentIdentityPin(paramsOf(rotated), check(rotated), storage).state,
    ).toBe('ok');
    rememberPaymentIdentityPin(paramsOf(rotated), check(rotated), storage);
    expect(paymentIdentityPinCount(storage)).toBeGreaterThan(0);
    expect(resetPaymentIdentityPins(storage)).toBeGreaterThan(0);
    expect(paymentIdentityPinCount(storage)).toBe(0);
  });
});
