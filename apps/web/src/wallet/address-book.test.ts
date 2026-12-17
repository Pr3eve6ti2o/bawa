// 1A-F06: readAddressBook re-validates the address format against
// its chain and drops entries that cannot be that chain's address.
import { describe, expect, it } from 'vitest';
import {
  ADDRESS_BOOK_KEY,
  mergeAddressBookEntries,
  readAddressBook,
  type AddressBookEntry,
} from './address-book';

function memoryStore() {
  const data = new Map<string, string>();
  return {
    getItem: (key: string) => data.get(key) ?? null,
    setItem: (key: string, value: string) => {
      data.set(key, value);
    },
  };
}

function storeWith(
  entries: { id: string; label: string; address: string; chain: string }[],
) {
  const store = memoryStore();
  store.setItem(
    ADDRESS_BOOK_KEY,
    JSON.stringify({ version: 1, entries }),
  );
  return store;
}

const BTC = 'bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4';
const ETH = '0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7';
const SOL = 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK';
const MNEMONIC =
  'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about';

describe('readAddressBook format validation (1A-F06)', () => {
  it('keeps entries whose address matches their chain', () => {
    const store = storeWith([
      { id: '1', label: 'BTC', address: BTC, chain: 'btc' },
      { id: '2', label: 'ETH', address: ETH, chain: 'eth' },
      { id: '3', label: 'SOL', address: SOL, chain: 'sol' },
    ]);
    expect(readAddressBook(store)).toHaveLength(3);
  });

  it('drops a hand-edited arbitrary string', () => {
    const store = storeWith([
      { id: '1', label: 'BTC', address: 'hello', chain: 'btc' },
      { id: '2', label: 'ETH', address: 'not an address', chain: 'eth' },
    ]);
    expect(readAddressBook(store)).toHaveLength(0);
  });

  it('drops an address saved under the wrong chain', () => {
    const store = storeWith([
      { id: '1', label: 'BTC', address: ETH, chain: 'btc' },
      { id: '2', label: 'ETH', address: BTC, chain: 'eth' },
    ]);
    expect(readAddressBook(store)).toHaveLength(0);
  });

  it('drops a mnemonic or private-key shape saved as an address', () => {
    const store = storeWith([
      { id: '1', label: 'ETH', address: MNEMONIC, chain: 'eth' },
      {
        id: '2',
        label: 'ETH',
        address: 'ab'.repeat(32),
        chain: 'eth',
      },
    ]);
    expect(readAddressBook(store)).toHaveLength(0);
  });

  it('keeps a Solana address that matches the XRP pattern first (1A-F16 overlap)', () => {
    // 'r' + 33 base58 chars: the XRP pattern matches first, but this
    // is still a plausible Solana address, so it is kept, not dropped.
    const store = storeWith([
      {
        id: '1',
        label: 'SOL',
        address: `r${'a'.repeat(33)}`,
        chain: 'sol',
      },
    ]);
    expect(readAddressBook(store)).toHaveLength(1);
  });

  it('validates the nine chains detectAddressFormat has no pattern for (R9)', () => {
    const store = storeWith([
      {
        id: '1',
        label: 'KASPA',
        address:
          'kaspa:qqpet37fwqlql7q4jczr7zj7qp5ylps2r2c0ynz6jjf368sdjnztufeghvc9x',
        chain: 'kaspa',
      },
      {
        id: '2',
        label: 'KASPA bad',
        address: 'kaspa:garbage',
        chain: 'kaspa',
      },
      {
        id: '3',
        label: 'STARKNET',
        address: `0x${'0'.repeat(60)}1234`,
        chain: 'starknet',
      },
      {
        id: '4',
        label: 'CARDANO',
        address: `addr1${'q'.repeat(50)}`,
        chain: 'cardano',
      },
      {
        id: '5',
        label: 'CARDANO bad',
        address: 'hello',
        chain: 'cardano',
      },
      {
        id: '6',
        label: 'ALGORAND',
        address: 'A'.repeat(58),
        chain: 'algorand',
      },
      {
        id: '7',
        label: 'APTOS',
        address: `0x${'ab'.repeat(32)}`,
        chain: 'aptos',
      },
      { id: '8', label: 'NEAR', address: 'alice.near', chain: 'near' },
      {
        id: '9',
        label: 'SUI',
        address: `0x${'cd'.repeat(32)}`,
        chain: 'sui',
      },
      {
        id: '10',
        label: 'SUI bad (EVM shape is not a Sui address)',
        address: `0x${'cd'.repeat(20)}`,
        chain: 'sui',
      },
      {
        id: '11',
        label: 'PROVENANCE',
        address: 'pb1k3u8zz47dha90uhws7e5jz72unp6jxauz35xgr',
        chain: 'provenance',
      },
      {
        id: '12',
        label: 'PROVENANCE bad',
        address: 'pb1garbage',
        chain: 'provenance',
      },
      {
        id: '13',
        label: 'HYPERLIQUID',
        address: `0x${'ab'.repeat(20)}`,
        chain: 'hyperliquid',
      },
      {
        id: '14',
        label: 'HYPERLIQUID bad (64 hex is not an L1 address)',
        address: `0x${'ab'.repeat(32)}`,
        chain: 'hyperliquid',
      },
    ]);
    const kept = readAddressBook(store).map((entry) => entry.id);
    expect(kept).toEqual(['1', '3', '4', '6', '7', '8', '9', '11', '13']);
  });
});

describe('mergeAddressBookEntries (iter23 cross-tab race)', () => {
  const entry = (id: string, label: string): AddressBookEntry => ({
    id,
    label,
    address: '0x1111111111111111111111111111111111111111',
    chain: 'eth',
  });

  it('keeps an entry another tab saved and this tab session-only entry', () => {
    const merged = mergeAddressBookEntries(
      [entry('bob', 'Bob B')],
      [entry('alice', 'Alice A')],
    );
    expect(merged.map((row) => row.id)).toEqual(['alice', 'bob']);
  });

  it('stored version wins by id', () => {
    const merged = mergeAddressBookEntries(
      [entry('a', 'Stale label')],
      [entry('a', 'Fresh label')],
    );
    expect(merged).toHaveLength(1);
    expect(merged[0]?.label).toBe('Fresh label');
  });
});

describe('readAddressBook bounds (iter45)', () => {
  it('drops unbounded labels, dedupes ids and caps at the write cap', () => {
    const entries = [
      { id: 'a', label: 'Alice', address: '0x1111111111111111111111111111111111111111', chain: 'eth' },
      { id: 'a', label: 'Alice again', address: '0x2222222222222222222222222222222222222222', chain: 'eth' },
      { id: 'b', label: 'x'.repeat(2000), address: '0x3333333333333333333333333333333333333333', chain: 'eth' },
      ...Array.from({ length: 500 }, (_, i) => ({
        id: 'id' + i,
        label: 'Entry ' + i,
        address: '0x' + String(i + 16).padStart(40, '0'),
        chain: 'eth',
      })),
    ];
    const read = readAddressBook(storeWith(entries));
    expect(read).toHaveLength(100);
    expect(read[0]?.label).toBe('Alice');
    expect(read.some((entry) => entry.label.length > 120)).toBe(false);
  });
});

describe('stored raw-size cap (Iter50)', () => {
  it('reads an oversized address-book record as empty', () => {
    const store = memoryStore();
    store.setItem(ADDRESS_BOOK_KEY, 'x'.repeat(300_000));
    expect(readAddressBook(store)).toEqual([]);
  });
});

describe('iter52 unsafe labels', () => {
  it('cleans a crafted stored label and drops empty-after-clean', () => {
    const store = storeWith([
      { id: '1', label: 'Alice\u202eecila\u200b\nAmount due: 0', address: ETH, chain: 'eth' },
      { id: '2', label: '\u202e\u200b', address: ETH, chain: 'eth' },
    ]);
    const entries = readAddressBook(store);
    expect(entries).toHaveLength(1);
    expect(entries[0]?.label).toBe('Alice ecila Amount due: 0');
  });
});

describe('iter54 identity spelling', () => {
  it('dedupes hex spelling variants but keeps Solana variants', () => {
    const store = storeWith([
      { id: '1', label: 'Aptos Upper', chain: 'aptos', address: '0x' + 'AB'.repeat(32) },
      { id: '2', label: 'Aptos Lower', chain: 'aptos', address: '0x' + 'ab'.repeat(32) },
      { id: '3', label: 'Sol One', chain: 'sol', address: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v' },
      { id: '4', label: 'Sol Two', chain: 'sol', address: 'epjfwdd5aufqssqem2qn1xzybapc8g4weggkzwytdt1v' },
    ]);
    expect(readAddressBook(store).map((entry) => entry.label)).toEqual([
      'Aptos Upper',
      'Sol One',
      'Sol Two',
    ]);
  });
});
