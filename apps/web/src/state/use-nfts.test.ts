// NFT panel state machine + cache isolation (Batch 6).
import { describe, expect, it } from 'vitest';
import {
  decideNftPanelState,
  nftCacheKeyFor,
  readNftCache,
  writeNftCache,
  NFT_CACHE_KEY,
} from './use-nfts';
import type { NftItem, NftLookupResult } from '../wallet/nfts/types';

function result(partial: Partial<NftLookupResult>): NftLookupResult {
  return {
    items: [],
    checkedChains: [],
    uncheckedChains: ['Solana'],
    failedSources: [],
    unavailableSources: [],
    truncated: false,
    fetchedAt: 1000,
    ...partial,
  };
}

const realItem: NftItem = {
  id: 'eth:0xabc:1',
  provenance: 'onchain',
  chain: 'eth',
  chainLabel: 'Ethereum',
  networkId: 'eth',
  standard: 'erc721',
  contractAddress: '0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D',
  tokenId: '1',
  amount: '1',
  name: 'Real NFT',
  collectionName: 'Real Collection',
  description: '',
  imageUrl: 'https://ipfs.io/ipfs/bafy/1.png',
  traits: [],
  explorerUrl: 'https://etherscan.io/token/x?a=1',
  suspectedSpam: false,
  source: 'ankr',
  fetchedAt: 1000,
};

describe('decideNftPanelState', () => {
  it('real items win outright — display never mixes in', () => {
    const state = decideNftPanelState(
      result({ items: [realItem], checkedChains: ['Ethereum'] }),
    );
    expect(state.kind).toBe('real');
  });

  it('checked-empty is none/empty, naming only checked chains', () => {
    const state = decideNftPanelState(
      result({ checkedChains: ['Ethereum', 'TON'] }),
    );
    expect(state).toMatchObject({ kind: 'none', reason: 'empty' });
  });

  it('no checked chain is unavailable, never "none held"', () => {
    const state = decideNftPanelState(
      result({ unavailableSources: ['not set up'] }),
    );
    expect(state).toMatchObject({ kind: 'none', reason: 'unavailable' });
  });

  it('a failed source is error, not empty', () => {
    const state = decideNftPanelState(
      result({ checkedChains: ['TON'], failedSources: ['Ankr failed'] }),
    );
    expect(state).toMatchObject({ kind: 'none', reason: 'error' });
  });

  it('partial coverage with an unconfigured source is unavailable', () => {
    const state = decideNftPanelState(
      result({
        checkedChains: ['TON'],
        unavailableSources: ['EVM not set up'],
      }),
    );
    expect(state).toMatchObject({ kind: 'none', reason: 'unavailable' });
  });
});

describe('NFT cache isolation', () => {
  function memoryStorage(): Storage {
    const map = new Map<string, string>();
    return {
      getItem: (key: string) => map.get(key) ?? null,
      setItem: (key: string, value: string) => {
        map.set(key, value);
      },
      removeItem: (key: string) => {
        map.delete(key);
      },
      clear: () => map.clear(),
      key: () => null,
      length: 0,
    } as Storage;
  }

  it('a cache entry only reads back for the same wallet key', () => {
    const storage = memoryStorage();
    const walletA = nftCacheKeyFor({ evmAddress: '0xaaa', tonAddress: null });
    const walletB = nftCacheKeyFor({ evmAddress: '0xbbb', tonAddress: null });
    writeNftCache(
      storage,
      walletA,
      result({ items: [realItem], checkedChains: ['Ethereum'] }),
    );
    expect(readNftCache(storage, walletA)?.result.items).toHaveLength(1);
    expect(readNftCache(storage, walletB)).toBeNull();
    expect(readNftCache(storage, '|')).toBeNull();
  });

  it('malformed cache reads as no cache', () => {
    const storage = memoryStorage();
    storage.setItem(NFT_CACHE_KEY, 'not json');
    expect(readNftCache(storage, '0xaaa|')).toBeNull();
  });

  it('future stamps and unvalidated items drop the cache (iter45)', () => {
    const storage = memoryStorage();
    const key = nftCacheKeyFor({ evmAddress: '0xaaa', tonAddress: null });
    const future = Date.now() + 365 * 24 * 60 * 60 * 1000;
    writeNftCache(
      storage,
      key,
      result({ items: [realItem], fetchedAt: future }),
    );
    expect(readNftCache(storage, key)).toBeNull();
    storage.setItem(
      NFT_CACHE_KEY,
      JSON.stringify({
        key,
        fetchedAt: Date.now(),
        result: { items: [{ id: 'x' }], fetchedAt: Date.now() },
      }),
    );
    expect(readNftCache(storage, key)).toBeNull();
  });

  it('stored image URLs are reprocessed through the safety gate (iter45)', () => {
    const storage = memoryStorage();
    const key = nftCacheKeyFor({ evmAddress: '0xaaa', tonAddress: null });
    writeNftCache(
      storage,
      key,
      result({
        items: [
          { ...realItem, imageUrl: 'https://evil.example.com/x.png' },
        ],
        checkedChains: ['Ethereum'],
        fetchedAt: Date.now(),
      }),
    );
    const read = readNftCache(storage, key);
    expect(read?.result.items[0]?.imageUrl).toBeNull();
  });
});

describe('iter53 cached explorer URL integrity', () => {
  it('drops a credential-spoofed cached explorerUrl', () => {
    const store = new Map<string, string>();
    const storage = {
      getItem: (k: string) => store.get(k) ?? null,
      setItem: (k: string, v: string) => { store.set(k, v); },
    };
    const key = 'wallet-a';
    writeNftCache(storage, key, result({
      items: [{ ...realItem, explorerUrl: 'https://etherscan.io@evil.example/token/x' }],
      checkedChains: ['Ethereum'],
      fetchedAt: Date.now(),
    }));
    const read = readNftCache(storage, key);
    expect(read?.result.items[0]?.explorerUrl).toBeNull();
  });
});
