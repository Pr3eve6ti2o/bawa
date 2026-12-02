// 1A-F06: readAddressBook re-validates the address format against
// its chain and drops entries that cannot be that chain's address.
import { describe, expect, it } from 'vitest';
import {
  ADDRESS_BOOK_KEY,
  readAddressBook,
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

  it('validates the six chains detectAddressFormat has no pattern for', () => {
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
    ]);
    const kept = readAddressBook(store).map((entry) => entry.id);
    expect(kept).toEqual(['1', '3', '4', '6', '7', '8']);
  });
});
