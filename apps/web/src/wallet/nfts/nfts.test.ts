// NFT model / image safety / Ankr + TON parsers / orchestrator
// (Batch 6). Fixtures are recorded shapes from the live probes of
// 2026-12-12 (counts only in the lane report); no network in tests.
import { afterEach, describe, expect, it, vi } from 'vitest';
import { safeNftImageUrl, ALLOWED_NFT_IMAGE_HOSTS } from './image-url';
import {
  DEFAULT_DISPLAY_WATCH,
  parseDisplayWatch,
  readDisplayPrefs,
  sortDisplayItems,
  toDisplayItems,
  writeDisplayPrefs,
} from './display-items';
import type { NftItem } from './types';
import {
  buildAnkrNftsBody,
  fetchAnkrNfts,
  parseAnkrNftPage,
} from './ankr-nfts';
import { fetchTonNfts, parseTonNftPage, tonNftsUrl } from './ton-nfts';
import { lookupNfts, NFT_UNCHECKED_CHAINS } from './index';
import {
  isSuspectedSpamNft,
  sanitizeNftText,
  sanitizeNftTraits,
} from './types';
import type { FetchTransport } from '../adapters/types';

const BAYC = '0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D';

describe('display items (watch address)', () => {
  const baseItem: NftItem = {
    id: 'ton:abc',
    provenance: 'onchain',
    chain: 'ton',
    chainLabel: 'TON',
    networkId: 'ton',
    standard: 'ton',
    contractAddress: 'abc',
    tokenId: '1',
    amount: '1',
    name: 'Item',
    collectionName: 'Collection',
    description: '',
    imageUrl: 'https://cache.tonapi.io/x.webp',
    traits: [],
    explorerUrl: 'https://tonviewer.com/abc',
    suspectedSpam: false,
    source: 'tonapi',
    fetchedAt: 0,
  };

  it('default watch is a public TON address; EVM and TON parse, junk does not', () => {
    expect(parseDisplayWatch(DEFAULT_DISPLAY_WATCH.address)).toEqual(
      DEFAULT_DISPLAY_WATCH,
    );
    expect(
      parseDisplayWatch('0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045'),
    ).toEqual({
      kind: 'evm',
      address: '0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045',
    });
    expect(parseDisplayWatch('vitalik.eth')).toBeNull();
    expect(parseDisplayWatch('0x123')).toBeNull();
    expect(parseDisplayWatch('')).toBeNull();
  });

  it('toDisplayItems re-tags provenance and prefixes ids', () => {
    const [item] = toDisplayItems([baseItem]);
    expect(item?.provenance).toBe('display');
    expect(item?.id).toBe('display:ton:abc');
  });

  it('sort puts spam and imageless last and round-robins collections', () => {
    const mk = (id: string, collection: string, extra: Partial<NftItem> = {}): NftItem => ({
      ...baseItem,
      id,
      collectionName: collection,
      ...extra,
    });
    const sorted = sortDisplayItems([
      mk('a1', 'Alpha'),
      mk('a2', 'Alpha'),
      mk('a3', 'Alpha'),
      mk('b1', 'Beta'),
      mk('spam', 'Alpha', { suspectedSpam: true }),
      mk('noimg', 'Beta', { imageUrl: null }),
    ]);
    expect(sorted.map((i) => i.id)).toEqual([
      'a1',
      'b1',
      'a2',
      'noimg',
      'a3',
      'spam',
    ]);
    const trusted = sortDisplayItems([
      mk('none1', 'Alpha'),
      mk('white1', 'Beta', { providerTrust: 'whitelist' }),
    ]);
    expect(trusted[0]?.id).toBe('white1');
  });

  it('prefs round-trip and malformed prefs fall back to defaults', () => {
    const map = new Map<string, string>();
    const storage = {
      getItem: (k: string) => map.get(k) ?? null,
      setItem: (k: string, v: string) => {
        map.set(k, v);
      },
    };
    expect(readDisplayPrefs(storage).watch).toEqual(DEFAULT_DISPLAY_WATCH);
    writeDisplayPrefs(storage, {
      watch: { kind: 'evm', address: '0x' + 'a'.repeat(40) },
      removedIds: ['display:x'],
      hidden: true,
    });
    const read = readDisplayPrefs(storage);
    expect(read.watch.kind).toBe('evm');
    expect(read.removedIds).toEqual(['display:x']);
    expect(read.hidden).toBe(true);
    map.set('bawa:nft-display:v1', 'not json');
    expect(readDisplayPrefs(storage).watch).toEqual(DEFAULT_DISPLAY_WATCH);
  });
});

describe('safeNftImageUrl', () => {
  it('allows pinned provider/gateway hosts only', () => {
    expect(safeNftImageUrl('https://cache.tonapi.io/imgproxy/x.webp')).toContain(
      'cache.tonapi.io',
    );
    expect(safeNftImageUrl('https://ipfs.io/ipfs/bafy123/1.png')).toContain(
      'ipfs.io',
    );
    expect(safeNftImageUrl('https://evil.example/track.png')).toBeNull();
    expect(safeNftImageUrl('https://ipfs.io.evil.example/x.png')).toBeNull();
  });

  it('rewrites ipfs:// and ar:// onto pinned gateways', () => {
    expect(safeNftImageUrl('ipfs://bafybeigdyr/42.png')).toBe(
      'https://ipfs.io/ipfs/bafybeigdyr/42.png',
    );
    expect(safeNftImageUrl('ipfs://ipfs/bafybeigdyr/42.png')).toBe(
      'https://ipfs.io/ipfs/bafybeigdyr/42.png',
    );
    expect(safeNftImageUrl('ar://abcDEF123')).toBe(
      'https://arweave.net/abcDEF123',
    );
  });

  it('rejects unsafe schemes, credentials, ports and oversized data', () => {
    expect(safeNftImageUrl('http://ipfs.io/ipfs/x')).toBeNull();
    expect(safeNftImageUrl('javascript:alert(1)')).toBeNull();
    expect(safeNftImageUrl('blob:https://ipfs.io/x')).toBeNull();
    expect(safeNftImageUrl('https://user:pass@ipfs.io/x.png')).toBeNull();
    expect(safeNftImageUrl('https://ipfs.io:8443/x.png')).toBeNull();
    expect(safeNftImageUrl('data:text/html;base64,PHNjcmlwdD4=')).toBeNull();
    expect(safeNftImageUrl('data:image/png;base64,iVBORw0KGgo=')).toBeNull();
    expect(
      safeNftImageUrl('data:image/svg+xml;charset=utf-8,%3Csvg%3E'),
    ).toBeNull();
    expect(safeNftImageUrl('')).toBeNull();
    expect(safeNftImageUrl(null)).toBeNull();
    expect(safeNftImageUrl(42)).toBeNull();
  });

  it('pins exactly the hosts the CSP allows for NFT art', () => {
    expect(ALLOWED_NFT_IMAGE_HOSTS).toContain('cache.tonapi.io');
    expect(ALLOWED_NFT_IMAGE_HOSTS).toContain('ipfs.io');
    expect(ALLOWED_NFT_IMAGE_HOSTS).toContain('arweave.net');
    expect(ALLOWED_NFT_IMAGE_HOSTS).toHaveLength(8);
  });
});

describe('metadata sanitising and spam', () => {
  it('strips control and bidi characters and caps length', () => {
    expect(sanitizeNftText('A\u202eB\u0007C  D', 120)).toBe('A B C D');
    expect(sanitizeNftText('x'.repeat(200), 120)).toHaveLength(120);
    expect(sanitizeNftText(42, 120)).toBe('');
  });

  it('caps traits and drops malformed rows', () => {
    const traits = sanitizeNftTraits([
      { trait_type: 'Background', value: 'Blue' },
      { trait_type: '', value: 'x' },
      'junk',
      { key: 'Level', value: 7 },
    ]);
    expect(traits).toEqual([
      { key: 'Background', value: 'Blue' },
      { key: 'Level', value: '7' },
    ]);
  });

  it('flags claim/URL lures and imageless collectionless items', () => {
    expect(
      isSuspectedSpamNft({
        name: 'Claim your reward at evil.com',
        collectionName: 'Gift',
        description: '',
        imageUrl: 'https://ipfs.io/ipfs/x',
      }),
    ).toBe(true);
    expect(
      isSuspectedSpamNft({
        name: 'Mystery',
        collectionName: '',
        description: '',
        imageUrl: null,
      }),
    ).toBe(true);
    expect(
      isSuspectedSpamNft({
        name: 'Ape #1',
        collectionName: 'Apes',
        description: 'A collectible.',
        imageUrl: 'https://ipfs.io/ipfs/x',
      }),
    ).toBe(false);
  });
});

const ankrFixture = {
  jsonrpc: '2.0',
  id: 1,
  result: {
    assets: [
      {
        blockchain: 'eth',
        name: 'Bored Ape #1',
        tokenId: '1',
        tokenUrl: 'ipfs://metadata-must-never-be-fetched',
        imageUrl: 'https://ipfs.io/ipfs/bafy123/1.png',
        collectionName: 'Bored Ape Yacht Club',
        symbol: 'BAYC',
        contractType: 'ERC721',
        contractAddress: BAYC,
        traits: [{ trait_type: 'Fur', value: 'Brown' }],
      },
      {
        blockchain: 'base',
        name: '',
        tokenId: '7',
        imageUrl: 'https://arbitrary.example/art.png',
        collectionName: 'Base Things',
        contractType: 'ERC1155',
        contractAddress: '0x495f947276749ce646f68ac8c248420045cb7b5e',
        quantity: '3',
      },
      {
        blockchain: 'solana',
        name: 'Wrong chain row',
        tokenId: '9',
        contractType: 'ERC721',
        contractAddress: BAYC,
      },
      { blockchain: 'eth', name: 'No contract', tokenId: '2' },
      'junk',
    ],
    nextPageToken: 'page-2',
  },
};

describe('Ankr parser', () => {
  it('parses 721/1155, drops malformed rows, placeholders unsafe art', () => {
    const parsed = parseAnkrNftPage(ankrFixture, 1000);
    expect(parsed?.nextPageToken).toBe('page-2');
    expect(parsed?.items).toHaveLength(2);
    const [ape, base] = parsed?.items ?? [];
    expect(ape?.provenance).toBe('onchain');
    expect(ape?.chainLabel).toBe('Ethereum');
    expect(ape?.explorerUrl).toContain('etherscan.io/token/');
    expect(ape?.traits).toEqual([{ key: 'Fur', value: 'Brown' }]);
    expect(base?.standard).toBe('erc1155');
    expect(base?.amount).toBe('3');
    expect(base?.name).toBe('Base Things #7');
    expect(base?.imageUrl).toBeNull(); // arbitrary host → placeholder
  });

  it('rejects a malformed envelope', () => {
    expect(parseAnkrNftPage({ result: {} }, 0)).toBeNull();
    expect(parseAnkrNftPage(null, 0)).toBeNull();
  });

  it('builds one multichain request over the 15 wired chains', () => {
    const body = buildAnkrNftsBody('0xabc') as {
      method: string;
      params: { blockchain: string[]; pageSize: number };
    };
    expect(body.method).toBe('ankr_getNFTsByOwner');
    expect(body.params.blockchain).toHaveLength(15);
    expect(body.params.blockchain).toContain('polygon');
    expect(body.params.pageSize).toBe(50);
  });
});

function fakeTransport(pages: unknown[]): {
  transport: FetchTransport;
  urls: string[];
} {
  const urls: string[] = [];
  let call = 0;
  return {
    urls,
    transport: {
      request: async (url: string) => {
        urls.push(url);
        const page = pages[Math.min(call, pages.length - 1)];
        call += 1;
        if (page instanceof Error) throw page;
        return page;
      },
    },
  };
}

describe('Ankr fetch', () => {
  it('walks pages and stops at the cap, marked truncated', async () => {
    const page = {
      result: { assets: [], nextPageToken: 'more' },
    };
    const { transport } = fakeTransport([page]);
    const result = await fetchAnkrNfts({
      apiKey: 'test-key',
      address: '0xabc',
      transport,
    });
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.truncated).toBe(true);
  });

  it('stops on a repeated page token and dedupes items (iteration 38)', async () => {
    const page = {
      result: {
        assets: [
          {
            blockchain: 'eth',
            name: 'Bored Ape #1',
            tokenId: '1',
            contractType: 'ERC721',
            contractAddress: BAYC,
          },
        ],
        nextPageToken: 'same',
      },
    };
    const { transport, urls } = fakeTransport([page]);
    const result = await fetchAnkrNfts({
      apiKey: 'test-key',
      address: '0xabc',
      transport,
    });
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.truncated).toBe(true);
      expect(result.items).toHaveLength(1);
    }
    expect(urls).toHaveLength(2);
  });

  it('maps 429 to a rate-limit reason and never leaks the key', async () => {
    const { transport } = fakeTransport([new Error('HTTP 429')]);
    const result = await fetchAnkrNfts({
      apiKey: 'secret-test-key',
      address: '0xabc',
      transport,
    });
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toContain('rate limit');
      expect(result.reason).not.toContain('secret-test-key');
    }
  });
});

const tonFixture = {
  nft_items: [
    {
      address: '0:abc123',
      index: 58,
      trust: 'whitelist',
      verified: true,
      metadata: {
        name: 'TON Diamond #58',
        description: 'A diamond.',
        image: 'https://arbitrary.example/d.png',
        attributes: [{ trait_type: 'Cut', value: 'Round' }],
      },
      collection: { address: '0:def', name: 'TON Diamonds' },
      previews: [
        { resolution: '100x100', url: 'https://cache.tonapi.io/small.webp' },
        { resolution: '500x500', url: 'https://cache.tonapi.io/big.webp' },
      ],
    },
    {
      address: '0:gray1',
      index: 3,
      trust: 'graylist',
      metadata: { name: 'Grey Item', description: '' },
      collection: { name: 'Grey' },
      previews: [],
    },
    {
      address: '0:spam1',
      index: 1,
      trust: 'blacklist',
      metadata: { name: 'Free TON', description: '' },
      collection: { name: 'Scam' },
      previews: [],
    },
    { index: 2 },
  ],
};

describe('TON parser', () => {
  it('prefers the pinned 500x500 preview and honours trust (graylist/blacklist = spam)', () => {
    const parsed = parseTonNftPage(tonFixture, 2000);
    expect(parsed?.items).toHaveLength(3);
    const [diamond, grey, spam] = parsed?.items ?? [];
    expect(diamond?.providerTrust).toBe('whitelist');
    expect(grey?.suspectedSpam).toBe(true);
    expect(diamond?.imageUrl).toBe('https://cache.tonapi.io/big.webp');
    expect(diamond?.chainLabel).toBe('TON');
    expect(diamond?.suspectedSpam).toBe(false);
    expect(spam?.suspectedSpam).toBe(true);
    expect(spam?.imageUrl).toBeNull();
  });

  it('builds the keyless TonAPI URL and paginates by offset', async () => {
    expect(tonNftsUrl('UQabc', 100)).toBe(
      'https://tonapi.io/v2/accounts/UQabc/nfts?limit=100&offset=100',
    );
    const { transport, urls } = fakeTransport([tonFixture]);
    const result = await fetchTonNfts({ address: 'UQabc', transport });
    expect(result.status).toBe('ok');
    expect(urls).toHaveLength(1);
  });
});

describe('lookupNfts coverage', () => {
  it('names checked and unchecked chains honestly', async () => {
    const transport: FetchTransport = {
      request: async (url: string) => {
        if (url.includes('tonapi.io')) return { nft_items: [] };
        if (url.includes('/api/v2/addresses/')) return { items: [] };
        return { result: { assets: [] } };
      },
    };
    const result = await lookupNfts(
      { evmAddress: '0xabc', tonAddress: 'UQabc' },
      { transport, apiKey: 'test-key' },
    );
    expect(result.items).toHaveLength(0);
    expect(result.checkedChains).toContain('Ethereum');
    expect(result.checkedChains).toContain('TON');
    expect(result.checkedChains).toHaveLength(35);
    expect(result.uncheckedChains).toContain('Solana');
    expect(result.uncheckedChains).toContain('Sui');
    expect(result.uncheckedChains).toHaveLength(55);
    expect(NFT_UNCHECKED_CHAINS).toHaveLength(55);
    expect(result.checkedChains).toContain('Celo');
    expect(result.uncheckedChains).not.toContain('Celo');
  });

  it('reports unavailable when no Ankr key is configured', async () => {
    const transport: FetchTransport = {
      request: async (url: string) => {
        if (url.includes('/api/v2/addresses/')) return { items: [] };
        return { nft_items: [] };
      },
    };
    const result = await lookupNfts(
      { evmAddress: '0xabc', tonAddress: null },
      { transport, apiKey: null },
    );
    // Ankr chains are unavailable; keyless Blockscout chains still check.
    expect(result.checkedChains).toHaveLength(19);
    expect(result.unavailableSources).toHaveLength(1);
  });

  it('keeps real items from one source when the other fails', async () => {
    const transport: FetchTransport = {
      request: async (url: string) => {
        if (url.includes('tonapi.io')) return tonFixture;
        throw new Error('HTTP 500');
      },
    };
    const result = await lookupNfts(
      { evmAddress: '0xabc', tonAddress: 'UQabc' },
      { transport, apiKey: 'test-key' },
    );
    expect(result.items.length).toBeGreaterThan(0);
    // Ankr plus each failed Blockscout chain is named.
    expect(result.failedSources).toHaveLength(20);
    expect(result.checkedChains).toEqual(['TON']);
  });

  it('settles honestly at the overall deadline when a source hangs', async () => {
    const transport: FetchTransport = {
      request: async (url: string) => {
        if (url.includes('tonapi.io')) return { nft_items: [] };
        return new Promise(() => {});
      },
    };
    const result = await lookupNfts(
      { evmAddress: '0xabc', tonAddress: 'UQabc' },
      { transport, apiKey: 'test-key', timeoutMs: 30 },
    );
    expect(result.checkedChains).toContain('TON');
    expect(result.failedSources.join(' ')).toMatch(/timed out/);
  });
});

describe('lookupNfts Solana DAS wiring (2026-12-13)', () => {
  const SOL = '11111111111111111111111111111111';
  afterEach(() => {
    vi.unstubAllEnvs();
  });

  it('without a DAS key Solana is unavailable and stays unchecked', async () => {
    const { transport, urls } = fakeTransport([{ nft_items: [] }]);
    const result = await lookupNfts(
      { evmAddress: null, tonAddress: 'UQabc', solanaAddress: SOL },
      { transport, apiKey: null },
    );
    expect(result.checkedChains).toEqual(['TON']);
    expect(result.uncheckedChains).toContain('Solana');
    expect(result.unavailableSources.join(' ')).toContain(
      'Solana NFTs are not checked in this build.',
    );
    // No DAS request was made while gated off.
    expect(urls.join(' ')).not.toContain('helius');
  });

  it('with flag and DAS key Solana is checked and leaves the unchecked list', async () => {
    vi.stubEnv('VITE_BAWA_SOLANA_NFT', '1');
    vi.stubEnv('VITE_HELIUS_API_KEY', 'test-das-key');
    const dasPage = {
      result: {
        total: 1,
        items: [
          {
            interface: 'V1_NFT',
            id: 'So11111111111111111111111111111111111111112',
            ownership: { owner: SOL },
            content: {
              metadata: { name: 'Fixture NFT', symbol: 'FIX' },
              links: {},
              files: [],
            },
            compression: { compressed: false },
          },
        ],
      },
    };
    const { transport } = fakeTransport([dasPage]);
    const result = await lookupNfts(
      { evmAddress: null, tonAddress: null, solanaAddress: SOL },
      { transport, apiKey: null },
    );
    expect(result.checkedChains).toEqual(['Solana']);
    expect(result.uncheckedChains).not.toContain('Solana');
    expect(result.items).toHaveLength(1);
    expect(result.items[0]?.name).toBe('Fixture NFT');
    expect(result.items[0]?.chain).toBe('sol');
  });
});

describe('display prefs removedIds (Iter46)', () => {
  it('bounds, dedupes and caps stored removed ids', () => {
    const store = {
      value: '',
      getItem: () =>
        JSON.stringify({
          watch: DEFAULT_DISPLAY_WATCH,
          removedIds: [
            'display:a',
            'display:a',
            'x'.repeat(600),
            ...Array.from({ length: 5000 }, (_, i) => 'display:' + i),
          ],
          hidden: false,
        }),
      setItem: (_key: string, value: string) => {
        store.value = value;
      },
    };
    const prefs = readDisplayPrefs(store);
    expect(prefs.removedIds).toHaveLength(1000);
    expect(prefs.removedIds[0]).toBe('display:a');
    expect(prefs.removedIds.some((id) => id.length > 512)).toBe(false);
    writeDisplayPrefs(store, { ...prefs, removedIds: prefs.removedIds });
    const written = JSON.parse(store.value) as { removedIds: string[] };
    expect(written.removedIds).toHaveLength(1000);
  });
});

describe('NFT page parser bounds (iter47)', () => {
  it('refuses oversized pages and bounds pagination fields', () => {
    expect(
      parseAnkrNftPage(
        { result: { assets: Array.from({ length: 1001 }, () => ({})) } },
        0,
      ),
    ).toBeNull();
    const ankr = parseAnkrNftPage(
      { result: { assets: [], nextPageToken: 'x'.repeat(3000) } },
      0,
    );
    expect(ankr?.nextPageToken).toBeNull();
    expect(
      parseTonNftPage(
        { nft_items: Array.from({ length: 1001 }, () => ({})) },
        0,
      ),
    ).toBeNull();
    expect(sanitizeNftText('x'.repeat(100000), 120)).toHaveLength(120);
    expect(
      sanitizeNftTraits(
        Array.from({ length: 5000 }, () => ({ trait_type: '', value: '' })),
      ),
    ).toEqual([]);
  });
});
