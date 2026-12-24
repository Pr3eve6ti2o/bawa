// Port of Kenning's 17 lookalike test cases
// (getkenning/kenning, MIT — tests/lookalikes/corpus.toml) plus the
// unit tests from crates/kenning-core/src/lookalike.rs, and Bawa-only
// tests for the dust check and the "This is mine" dismissal.
//
// Every corpus case builds the known list from its `book` plus the
// built-in public labels and an empty history, recognises `copied`,
// and checks the result. `same_prefix` / `same_suffix` are counted on
// the address body, after the fixed prefix (`0x`, `bc1q`, `T`…),
// ignoring letter case.

import { describe, expect, it } from 'vitest';
import {
  PUBLIC_LABELS,
  addressBody,
  buildKnownAddresses,
  compareAddresses,
  diffSpans,
  dismissLookalike,
  findPoisoningDust,
  fixedPrefixLength,
  groupAddress,
  isDismissedLookalike,
  isDustAmount,
  isLookalike,
  labelAfterYour,
  readDismissedLookalikes,
  looksLikeAddress,
  recogniseAddress,
  type KnownAddress,
  type LookalikeFamily,
} from './lookalike';
import type { AdapterTx } from './adapters/types';

interface CorpusBookEntry {
  chain: string;
  address: string;
  label: string;
  owner?: 'me' | 'team' | 'contact';
}

interface CorpusCase {
  name: string;
  family: LookalikeFamily;
  book?: CorpusBookEntry[];
  copied: string;
  state: string;
  samePrefix?: number;
  sameSuffix?: number;
}

const COLD_WALLET = '0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed';

const CORPUS: CorpusCase[] = [
  {
    name: 'EVM: classic 6 + 4 lookalike of your own address',
    family: 'evm',
    book: [{ chain: 'evm', address: COLD_WALLET, label: 'Cold wallet' }],
    copied: '0x5aaeb6aaaaaaaaaaaaaaaaaaaaaaaaaaaa1beaed',
    state: 'lookalike',
    samePrefix: 6,
    sameSuffix: 6,
  },
  {
    name: 'EVM: 4 + 4 lookalike of your own address',
    family: 'evm',
    book: [{ chain: 'evm', address: COLD_WALLET, label: 'Cold wallet' }],
    copied: '0x5aae00000000000000000000000000000000eaed',
    state: 'lookalike',
    samePrefix: 4,
    sameSuffix: 4,
  },
  {
    name: 'EVM: 3 + 4 is enough against your own book',
    family: 'evm',
    book: [{ chain: 'evm', address: COLD_WALLET, label: 'Cold wallet' }],
    copied: '0x5aa000000000000000000000000000000000eaed',
    state: 'lookalike',
    samePrefix: 3,
    sameSuffix: 4,
  },
  {
    name: 'EVM: 3 + 4 is not enough against a public label (USDT)',
    family: 'evm',
    copied: '0xdac0000000000000000000000000000000001ec7',
    state: 'new',
  },
  {
    name: 'EVM: 4 + 4 lookalike of a public label (USDT)',
    family: 'evm',
    copied: '0xdac1000000000000000000000000000000001ec7',
    state: 'lookalike',
    samePrefix: 4,
    sameSuffix: 4,
  },
  {
    name: 'EVM: matching only the end is not a lookalike',
    family: 'evm',
    book: [{ chain: 'evm', address: COLD_WALLET, label: 'Cold wallet' }],
    copied: '0x11000000000000000000000000000000001beaed',
    state: 'new',
  },
  {
    name: 'EVM: your own address in lowercase is still yours',
    family: 'evm',
    book: [{ chain: 'evm', address: COLD_WALLET, label: 'Cold wallet' }],
    copied: '0x5aaeb6053f3e94c9b9a09f33669435e7ef1beaed',
    state: 'mine',
  },
  {
    name: 'EVM: a lookalike you marked as yours stays yours',
    family: 'evm',
    book: [
      { chain: 'evm', address: COLD_WALLET, label: 'Cold wallet' },
      { chain: 'evm', address: '0x5aaeb6aaaaaaaaaaaaaaaaaaaaaaaaaaaa1beaed', label: 'Vanity' },
    ],
    copied: '0x5aaeb6aaaaaaaaaaaaaaaaaaaaaaaaaaaa1beaed',
    state: 'mine',
  },
  {
    name: 'EVM: team book entries are references too',
    family: 'evm',
    book: [{ chain: 'evm', address: COLD_WALLET, label: 'Payroll', owner: 'team' }],
    copied: '0x5aaeb6aaaaaaaaaaaaaaaaaaaaaaaaaaaa1beaed',
    state: 'lookalike',
    samePrefix: 6,
    sameSuffix: 6,
  },
  {
    name: 'Bitcoin: bech32 5 + 4 lookalike (valid checksum, ground)',
    family: 'bitcoin',
    book: [{ chain: 'bitcoin', address: 'bc1q85xw6lu0q98jxuql5deskkcy49jjafnp2sdtp8', label: 'Savings' }],
    copied: 'bc1q85xw6meaxupaadn4yeecnjuqf3aur8p2u9dtp8',
    state: 'lookalike',
    samePrefix: 5,
    sameSuffix: 4,
  },
  {
    name: 'Solana: 5 + 5 lookalike of your own address',
    family: 'solana',
    book: [{ chain: 'solana', address: '89jP93FuB5Ca11gMYDh63Fba1bbFNo4hTnKYA22iMXWS', label: 'Phantom main' }],
    copied: '89jP9ZJKY8aso8dtL5kkHhXHGdk5vtSyTMQPyhsiMXWS',
    state: 'lookalike',
    samePrefix: 5,
    sameSuffix: 5,
  },
  {
    name: 'Solana: case-flipped start still counts as matching',
    family: 'solana',
    book: [{ chain: 'solana', address: '89jP93FuB5Ca11gMYDh63Fba1bbFNo4hTnKYA22iMXWS', label: 'Phantom main' }],
    copied: '89JpwodJh1iyeKYLfYNvDai4P4L9weCmFxKgQWMsMXWS',
    state: 'lookalike',
    samePrefix: 4,
    sameSuffix: 4,
  },
  {
    name: 'Solana: 5 + 4 lookalike of the USDC mint',
    family: 'solana',
    copied: 'EPjFWukopdBu2yZyUZhbFU6PtQ6DWc85SV4725LvDt1v',
    state: 'lookalike',
    samePrefix: 5,
    sameSuffix: 4,
  },
  {
    name: 'Solana: 3 + 3 against a public label is coincidence',
    family: 'solana',
    copied: 'EPjwZeFhBzy8GZtVrcV6D6FodK7ikK8KPLtcgkjfkt1v',
    state: 'new',
  },
  {
    name: 'Solana: the USDC mint itself',
    family: 'solana',
    copied: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
    state: 'public',
  },
  {
    name: 'Tron: the USDT contract itself',
    family: 'tron',
    copied: 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t',
    state: 'public',
  },
  {
    name: 'Tron: your own label on a public address wins',
    family: 'tron',
    book: [{ chain: 'tron', address: 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t', label: 'USDT', owner: 'contact' }],
    copied: 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t',
    state: 'contact',
  },
];

function knownForCase(c: CorpusCase): KnownAddress[] {
  const known: KnownAddress[] = [];
  for (const entry of c.book ?? []) {
    known.push({
      address: entry.address,
      // Kenning's book owner is `me`; Bawa's KnownKind calls it `mine`.
      kind: entry.owner === 'team' ? 'team' : entry.owner === 'contact' ? 'contact' : 'mine',
      label: entry.label,
    });
  }
  for (const label of PUBLIC_LABELS) {
    if (label.family !== c.family) continue;
    known.push({ address: label.address, kind: 'public', label: label.name });
  }
  return known;
}

describe('Kenning corpus (17 cases)', () => {
  it.each(CORPUS)('$name', (c) => {
    const result = recogniseAddress(c.copied, knownForCase(c), c.family);
    expect(result.state).toBe(c.state);
    if (c.samePrefix !== undefined && c.sameSuffix !== undefined) {
      expect(result.lookalike).toBeDefined();
      expect(result.lookalike?.similarity.samePrefix).toBe(c.samePrefix);
      expect(result.lookalike?.similarity.sameSuffix).toBe(c.sameSuffix);
    }
    if (c.state !== 'lookalike') {
      expect(result.lookalike).toBeUndefined();
    }
  });

  it('classic case names the known address and counts the differing characters', () => {
    const result = recogniseAddress(
      '0x5aaeb6aaaaaaaaaaaaaaaaaaaaaaaaaaaa1beaed',
      knownForCase(CORPUS[0] as CorpusCase),
      'evm',
    );
    expect(result.headline).toBe('This is not your Cold wallet');
    expect(result.detail).toBe('Matches 6 + 6 characters, 27 differ.');
  });

  it('own-wallet label reads "your wallet", never "your My wallet"', () => {
    const result = recogniseAddress(
      '0x5aaeb6aaaaaaaaaaaaaaaaaaaaaaaaaaaa1beaed',
      [{ address: COLD_WALLET, kind: 'mine', label: 'My wallet' }],
      'evm',
    );
    expect(result.state).toBe('lookalike');
    expect(result.headline).toBe('This is not your wallet');
    expect(labelAfterYour('My wallet')).toBe('wallet');
    expect(labelAfterYour('Cold wallet')).toBe('Cold wallet');
  });
});

// Kenning lookalike.rs unit tests, ported.
describe('compare / isLookalike (Kenning lookalike.rs tests)', () => {
  const BINANCE_14 = '0x28C6c06298d514Db089934071355E5743bf21d60';
  const evm = (prefix: string, fill: string, suffix: string): string =>
    '0x' + prefix + fill.repeat(40 - prefix.length - suffix.length) + suffix;

  it('classic poisoning pair', () => {
    const sim = compareAddresses(evm('28c6c0', 'a', '1d60'), BINANCE_14, 'evm');
    expect([sim.samePrefix, sim.sameSuffix]).toEqual([6, 4]);
    expect(sim.differing).toBeGreaterThanOrEqual(28);
    expect(isLookalike(sim, false)).toBe(true);
    expect(isLookalike(sim, true)).toBe(true);
  });

  it('identical is not a lookalike', () => {
    const sim = compareAddresses(BINANCE_14, BINANCE_14, 'evm');
    expect(sim.differing).toBe(0);
    expect(isLookalike(sim, false)).toBe(false);
  });

  it('short match is not enough', () => {
    const sim = compareAddresses(evm('28c', '0', '1d61'), BINANCE_14, 'evm');
    expect([sim.samePrefix, sim.sameSuffix]).toEqual([3, 0]);
    expect(isLookalike(sim, false)).toBe(false);
  });

  it('public labels need a longer match', () => {
    const sim = compareAddresses(evm('28c', '0', '1d60'), BINANCE_14, 'evm');
    expect([sim.samePrefix, sim.sameSuffix]).toEqual([3, 4]);
    expect(isLookalike(sim, false)).toBe(true);
    expect(isLookalike(sim, true)).toBe(false);
  });

  it('solana ignores case and handles length', () => {
    const known = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
    const fake = 'EPJfWdcjkx7z1C6oZz4fG2D4tq8Lr9kyLY9WTDt1v';
    const sim = compareAddresses(fake, known, 'solana');
    expect(sim.samePrefix).toBe(6);
    expect(sim.sameSuffix).toBe(5);
    expect(sim.differing).toBe(fake.length - 11);
    expect(isLookalike(sim, false)).toBe(true);
  });
});

describe('Litecoin segwit prefix (R4)', () => {
  it('strips 5 chars from ltc1q/ltc1p, 4 from bc1q/tb1q', () => {
    expect(fixedPrefixLength('ltc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh', 'bitcoin')).toBe(5);
    expect(fixedPrefixLength('ltc1pabcdefghijkmnpqrstuvwxyz0123456789abcde', 'bitcoin')).toBe(5);
    expect(fixedPrefixLength('bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh', 'bitcoin')).toBe(4);
    expect(fixedPrefixLength('tb1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh', 'bitcoin')).toBe(4);
  });

  it('starts the LTC body after the version character', () => {
    expect(addressBody('ltc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh', 'bitcoin')).toBe(
      'xy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh',
    );
  });

  it('does not count the shared version character in samePrefix', () => {
    // Both addresses share 'ltc1q' + the first 2 body characters; the
    // old 4-char strip left the shared 'q' in the body and counted
    // samePrefix 3 for a pair that genuinely matches only 2.
    const a = 'ltc1q' + 'a'.repeat(38);
    const b = 'ltc1q' + 'aa' + 'q'.repeat(36);
    expect(compareAddresses(a, b, 'bitcoin').samePrefix).toBe(2);
  });
});

describe('diff spans and grouping (Kenning diff.rs)', () => {
  it('spans cover the whole address', () => {
    const known = '0x28C6c06298d514Db089934071355E5743bf21d60';
    const fake = '0x28c6c0' + 'a'.repeat(30) + '1d60';
    const sim = compareAddresses(fake, known, 'evm');
    const spans = diffSpans(fake, known, sim, 'evm');
    expect(spans.map((s) => s.text).join('')).toBe(fake);
    expect(spans[0]?.same).toBe(true);
    expect(spans[spans.length - 1]?.same).toBe(true);
    expect(spans.some((s) => !s.same)).toBe(true);
  });

  it('groups an EVM address in fours after 0x', () => {
    expect(groupAddress('0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed', 'evm')).toBe(
      '0x 5aAe b605 3F3E 94C9 b9A0 9f33 6694 35E7 Ef1B eAed',
    );
  });

  it('groups a Tron address with T in the first group', () => {
    expect(groupAddress('TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t', 'tron')).toBe(
      'TR7N Hqje KQxG TCi8 q8ZY 4pL8 otSz gjLj 6t',
    );
  });
});

describe('looksLikeAddress', () => {
  it('accepts real shapes and rejects names and fragments', () => {
    expect(looksLikeAddress('0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed', 'evm')).toBe(true);
    expect(looksLikeAddress('vitalik.eth', 'evm')).toBe(false);
    expect(looksLikeAddress('0x5aAeb6', 'evm')).toBe(false);
    expect(looksLikeAddress('TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t', 'tron')).toBe(true);
    expect(looksLikeAddress('bc1q85xw6lu0q98jxuql5deskkcy49jjafnp2sdtp8', 'bitcoin')).toBe(true);
    expect(looksLikeAddress('D39VS5jcptHL8vMjEXrzGaRcCVYto7HUn4', 'bitcoin')).toBe(true);
    // LTC legacy P2PKH (L...) and P2SH (M...) — 1A-F15: both were
    // rejected, so a pasted LTC legacy address got no lookalike
    // warning at all.
    expect(looksLikeAddress('LVg2kJoFNg45Nbpy53h7Fe1wKyeXVRhZq', 'bitcoin')).toBe(true);
    expect(looksLikeAddress(`M${'A'.repeat(33)}`, 'bitcoin')).toBe(true);
    expect(looksLikeAddress('89jP93FuB5Ca11gMYDh63Fba1bbFNo4hTnKYA22iMXWS', 'solana')).toBe(true);
  });
});

describe('history as a reference (seen)', () => {
  it('an exact history match is seen, and a lookalike of it still warns', () => {
    const counterparty = '0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed';
    const known: KnownAddress[] = [{ address: counterparty, kind: 'history' }];
    expect(recogniseAddress(counterparty, known, 'evm').state).toBe('seen');
    expect(
      recogniseAddress('0x5aaeb6aaaaaaaaaaaaaaaaaaaaaaaaaaaa1beaed', known, 'evm').state,
    ).toBe('lookalike');
  });

  // P1.2: the poisoning attack plants the lookalike in history with a
  // dust transfer. Being in history must not silence the warning.
  it('a dust-planted lookalike in history still warns (P1.2)', () => {
    const own = '0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed';
    const poisoned = '0x5aaeb6aaaaaaaaaaaaaaaaaaaaaaaaaaaa1beaed';
    const known = buildKnownAddresses([own], [], [poisoned], 'evm');
    const result = recogniseAddress(poisoned, known, 'evm');
    expect(result.state).toBe('lookalike');
    expect(result.lookalike?.known.address).toBe(own);
  });

  it('a history address resembling another history address warns (D9)', () => {
    const counterparty = '0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed';
    const similar = '0x5aaeb6aaaaaaaaaaaaaaaaaaaaaaaaaaaa1beaed';
    const known: KnownAddress[] = [
      { address: counterparty, kind: 'history' },
      { address: similar, kind: 'history' },
    ];
    expect(recogniseAddress(similar, known, 'evm').state).toBe('lookalike');
  });

  it('trusted exact matches still silence the warning', () => {
    const own = '0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed';
    const contact = '0x5aaeb6aaaaaaaaaaaaaaaaaaaaaaaaaaaa1beaed';
    const known = buildKnownAddresses(
      [own],
      [{ address: contact, label: 'Similar contact' }],
      [contact],
      'evm',
    );
    expect(recogniseAddress(contact, known, 'evm').state).toBe('contact');
    expect(recogniseAddress(own, known, 'evm').state).toBe('mine');
  });

  it('a dismissed lookalike already in history stays dismissed (P1.2)', () => {
    const own = '0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed';
    const poisoned = '0x5aaeb6aaaaaaaaaaaaaaaaaaaaaaaaaaaa1beaed';
    const known = buildKnownAddresses(
      [own],
      [],
      [poisoned],
      'evm',
      new Set([poisoned]),
    );
    expect(recogniseAddress(poisoned, known, 'evm').state).toBe('mine');
  });

  it('a public label already in history keeps its label (P1.2)', () => {
    const usdt = '0xdAC17F958D2ee523a2206206994597C13D831ec7';
    const known = buildKnownAddresses([], [], [usdt], 'evm');
    const result = recogniseAddress(usdt, known, 'evm');
    expect(result.state).toBe('public');
    expect(result.label).toBe('USDT');
  });
});

describe('poisoning dust (Bawa extension)', () => {
  const own = '0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed';
  const poisoned = '0x5aaeb6aaaaaaaaaaaaaaaaaaaaaaaaaaaa1beaed';
  const known: KnownAddress[] = [{ address: own, kind: 'mine', label: 'Cold wallet' }];

  const tx = (overrides: Partial<AdapterTx>): AdapterTx => ({
    hash: '0xhash',
    chain: 'eth',
    networkId: '1',
    direction: 'in',
    amountBaseUnits: '0',
    counterparty: poisoned,
    timestamp: null,
    status: 'confirmed',
    explorerUrl: null,
    ...overrides,
  });

  it('zero-value incoming from the entered address is dust', () => {
    expect(isDustAmount('0', 18)).toBe(true);
    expect(isDustAmount('100', 18)).toBe(true); // < 1e12 base units = < 0.000001 ETH
    expect(isDustAmount('1000000000000000000', 18)).toBe(false);
    const dust = findPoisoningDust(poisoned, known, [tx({})], own, 18, 'evm');
    expect(dust.fromCandidate?.hash).toBe('0xhash');
  });

  it('a genuine incoming payment is not dust', () => {
    const dust = findPoisoningDust(
      poisoned,
      known,
      [tx({ amountBaseUnits: '1000000000000000000' })],
      own,
      18,
      'evm',
    );
    expect(dust.fromCandidate).toBeUndefined();
  });

  it('outgoing transactions never count', () => {
    const dust = findPoisoningDust(
      poisoned,
      known,
      [tx({ direction: 'out' })],
      own,
      18,
      'evm',
    );
    expect(dust.fromCandidate).toBeUndefined();
  });

  it('dust from a lookalike of a known address is flagged too', () => {
    const dust = findPoisoningDust(
      '0x0000000000000000000000000000000000000000',
      known,
      [tx({ counterparty: poisoned })],
      own,
      18,
      'evm',
    );
    expect(dust.fromLookalike?.address).toBe(poisoned);
  });
});

describe('dismissal ("This is mine", Bawa extension)', () => {
  it('a dismissed lookalike is recognised as mine afterwards', () => {
    const store = new Map<string, string>();
    const memoryStore = {
      getItem: (key: string): string | null => store.get(key) ?? null,
      setItem: (key: string, value: string): void => {
        store.set(key, value);
      },
    };
    const poisoned = '0x5aaeb6aaaaaaaaaaaaaaaaaaaaaaaaaaaa1beaed';
    const known = buildKnownAddresses([COLD_WALLET], [], [], 'evm');
    expect(recogniseAddress(poisoned, known, 'evm').state).toBe('lookalike');
    dismissLookalike(poisoned, 'evm', memoryStore);
    expect(isDismissedLookalike(poisoned, 'evm', memoryStore)).toBe(true);
    const dismissed = new Set<string>();
    for (const entry of JSON.parse(store.get('bawa:lookalike-dismissed:v1') as string) as string[]) {
      dismissed.add(entry);
    }
    const knownAfter = buildKnownAddresses([COLD_WALLET], [], [], 'evm', dismissed);
    expect(recogniseAddress(poisoned, knownAfter, 'evm').state).toBe('mine');
  });

  // L-48: a dismissed address that is also a public label keeps the
  // 'mine' entry — before the fix the public label claimed it first,
  // the dismissal did not stick, and the warning returned.
  it('a dismissed address that is also a public label is recognised as mine', () => {
    const store = new Map<string, string>();
    const memoryStore = {
      getItem: (key: string): string | null => store.get(key) ?? null,
      setItem: (key: string, value: string): void => {
        store.set(key, value);
      },
    };
    const usdt = '0xdAC17F958D2ee523a2206206994597C13D831ec7';
    const known = buildKnownAddresses([], [], [], 'evm');
    expect(recogniseAddress(usdt, known, 'evm').state).toBe('public');
    dismissLookalike(usdt, 'evm', memoryStore);
    const dismissed = new Set<string>();
    for (const entry of JSON.parse(store.get('bawa:lookalike-dismissed:v1') as string) as string[]) {
      dismissed.add(entry);
    }
    const knownAfter = buildKnownAddresses([], [], [], 'evm', dismissed);
    expect(recogniseAddress(usdt, knownAfter, 'evm').state).toBe('mine');
  });

  it('buildKnownAddresses dedupes own, book, history and labels', () => {
    const known = buildKnownAddresses(
      [COLD_WALLET],
      [{ address: COLD_WALLET, label: 'Cold wallet' }],
      [COLD_WALLET, '0xdAC17F958D2ee523a2206206994597C13D831ec7'],
      'evm',
    );
    // Own wins; the book and history copies of it drop out; the USDT
    // contract drops out too (it is already a public label).
    expect(known).toHaveLength(1 + PUBLIC_LABELS.filter((l) => l.family === 'evm').length);
    expect(known[0]?.kind).toBe('mine');
  });
});

describe('readDismissedLookalikes bounds (iter45)', () => {
  it('drops unbounded entries and caps the set', () => {
    const data = new Map<string, string>();
    data.set(
      'bawa:lookalike-dismissed:v1',
      JSON.stringify([
        '0x1111111111111111111111111111111111111111',
        'x'.repeat(5000),
        42,
        ...Array.from({ length: 2000 }, (_, i) => 'addr-' + i),
      ]),
    );
    const store = {
      getItem: (key: string) => data.get(key) ?? null,
      setItem: (key: string, value: string) => {
        data.set(key, value);
      },
    };
    const read = readDismissedLookalikes(store);
    expect(read.size).toBe(1000);
    expect(read.has('0x1111111111111111111111111111111111111111')).toBe(true);
  });
});

describe('unbounded lookalike inputs (iter49)', () => {
  it('does not walk or fold an unbounded address', () => {
    const sim = compareAddresses('x'.repeat(600), COLD_WALLET, 'evm');
    expect(sim.samePrefix).toBe(0);
    expect(diffSpans('x'.repeat(600), COLD_WALLET, sim, 'evm')).toEqual([
      { text: 'x'.repeat(512), same: false },
    ]);
    expect(groupAddress('x'.repeat(600), 'evm')).toBe('x'.repeat(512));
  });

  it('bounds dust amount and decimals', () => {
    expect(isDustAmount('9'.repeat(1_001), 18)).toBe(false);
    expect(isDustAmount('1', 1_000_000)).toBe(false);
    expect(isDustAmount('1', 18)).toBe(true);
  });

  it('bounds the raw dismissed list before parsing', () => {
    const store = {
      getItem: () => 'x'.repeat(300_001),
      setItem: () => undefined,
    };
    expect(readDismissedLookalikes(store).size).toBe(0);
  });

  it('caps known-address walks and labels', () => {
    const known = buildKnownAddresses(
      Array.from({ length: 10_001 }, (_, i) => `0x${String(i).padStart(40, '0')}`),
      [{ address: COLD_WALLET, label: 'y'.repeat(300) }],
      [],
      'evm',
    );
    const contact = known.find((entry) => entry.kind === 'contact');
    expect(contact?.label).toHaveLength(256);
  });
});
