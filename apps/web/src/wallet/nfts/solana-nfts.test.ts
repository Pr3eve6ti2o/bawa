/**
 * Tests for the Solana NFT DAS shell (optional-four Item 2,
 * 2026-12-12). Fixtures only — no network, no real key, no account.
 * Pins: gate OFF by default with a labelled not-configured reason,
 * transport untouched while off, request shaping, strict parsing
 * onto the shared NftItem model (fungibles, burnt and other-owner
 * assets excluded), and unpinned artwork becoming a placeholder.
 */
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  SOLANA_NFT_FLAG_ENV,
  SOLANA_NFT_KEY_ENV,
  SOLANA_NFT_NOT_CONFIGURED_LABEL,
  SOLANA_NFT_PAGE_SIZE,
  buildSolanaDasBody,
  buildSolanaDasUrl,
  fetchSolanaNfts,
  isSolanaAddress,
  parseSolanaDasPage,
  solanaNftApiKey,
  solanaNftEnabled,
  solanaNftFlagOn,
  solanaNftNotConfiguredReason,
} from './solana-nfts';
import type { FetchTransport } from '../adapters/types';

// Well-known public Solana addresses used as fixture strings only.
const OWNER = '11111111111111111111111111111111';
const MINT = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
const MINT2 = 'So11111111111111111111111111111111111111112';
const OTHER = 'TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA';
const NOW = 1_700_000_000_000;

afterEach(() => {
  vi.unstubAllEnvs();
  vi.restoreAllMocks();
});

function asset(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    interface: 'V1_NFT',
    id: MINT,
    burnt: false,
    ownership: { owner: OWNER },
    content: {
      metadata: {
        name: 'Fixture Cat #1',
        symbol: 'FCAT',
        description: 'A fixture collectible.',
        attributes: [{ trait_type: 'Fur', value: 'Grey' }],
      },
      links: { image: 'ipfs://bafyfixturecat' },
      files: [],
    },
    grouping: [{ group_key: 'collection', group_value: MINT2 }],
    ...overrides,
  };
}

function page(items: unknown[], total?: number): Record<string, unknown> {
  return {
    jsonrpc: '2.0',
    id: 'bawa-solana-nfts',
    result: { total: total ?? items.length, limit: SOLANA_NFT_PAGE_SIZE, page: 1, items },
  };
}

describe('Solana NFT gate (OFF by default)', () => {
  it('flag off and key empty in the shipped configuration', () => {
    expect(solanaNftFlagOn()).toBe(false);
    expect(solanaNftApiKey()).toBeNull();
    expect(solanaNftEnabled()).toBe(false);
    expect(solanaNftNotConfiguredReason()).toBe(
      'Solana NFTs are not checked in this build.',
    );
    expect(solanaNftNotConfiguredReason()).not.toContain('VITE_');
  });

  it('flag alone still refuses, naming the missing key', () => {
    vi.stubEnv(SOLANA_NFT_FLAG_ENV, '1');
    expect(solanaNftEnabled()).toBe(false);
    expect(solanaNftNotConfiguredReason()).toContain('not checked');
    expect(solanaNftNotConfiguredReason()).not.toContain('VITE_');
  });

  it('key alone still refuses while the flag is off', () => {
    vi.stubEnv(SOLANA_NFT_KEY_ENV, 'fixture-key');
    expect(solanaNftEnabled()).toBe(false);
    expect(solanaNftNotConfiguredReason()).toContain('not checked');
  });

  it('blank and whitespace keys count as unset', () => {
    vi.stubEnv(SOLANA_NFT_FLAG_ENV, '1');
    vi.stubEnv(SOLANA_NFT_KEY_ENV, '   ');
    expect(solanaNftApiKey()).toBeNull();
    expect(solanaNftEnabled()).toBe(false);
  });

  it('a non-https endpoint override refuses', () => {
    vi.stubEnv(SOLANA_NFT_FLAG_ENV, '1');
    vi.stubEnv(SOLANA_NFT_KEY_ENV, 'fixture-key');
    vi.stubEnv('VITE_SOLANA_DAS_ENDPOINT', 'http://example.invalid');
    expect(solanaNftEnabled()).toBe(false);
    expect(solanaNftNotConfiguredReason()).toContain('not checked');
  });

  it('fetch while off never touches the transport', async () => {
    const request = vi.fn(async () => page([]));
    const transport: FetchTransport = { request };
    const result = await fetchSolanaNfts({ address: OWNER, transport });
    expect(result.status).toBe('unavailable');
    if (result.status === 'unavailable') {
      expect(result.reason).toContain(SOLANA_NFT_NOT_CONFIGURED_LABEL);
    }
    expect(request).not.toHaveBeenCalled();
  });
});

describe('Solana DAS request shaping', () => {
  it('builds the Helius endpoint with the key as a query parameter', () => {
    expect(buildSolanaDasUrl('fixture-key')).toBe(
      'https://mainnet.helius-rpc.com/?api-key=fixture-key',
    );
  });

  it('honours an https endpoint override for an equivalent DAS provider', () => {
    vi.stubEnv('VITE_SOLANA_DAS_ENDPOINT', 'https://das.example.invalid/rpc/');
    expect(buildSolanaDasUrl('fixture-key')).toBe(
      'https://das.example.invalid/rpc?api-key=fixture-key',
    );
  });

  it('shapes getAssetsByOwner without fungibles or native balance', () => {
    const body = buildSolanaDasBody(OWNER, 2);
    expect(body.method).toBe('getAssetsByOwner');
    const params = body.params as Record<string, unknown>;
    expect(params.ownerAddress).toBe(OWNER);
    expect(params.page).toBe(2);
    expect(params.limit).toBe(SOLANA_NFT_PAGE_SIZE);
    expect(params.displayOptions).toEqual({
      showFungible: false,
      showNativeBalance: false,
      showInscription: false,
    });
  });

  it('validates base58 address shape', () => {
    expect(isSolanaAddress(OWNER)).toBe(true);
    expect(isSolanaAddress(MINT)).toBe(true);
    expect(isSolanaAddress('0OIl-not-base58')).toBe(false);
    expect(isSolanaAddress('short')).toBe(false);
    expect(isSolanaAddress(42)).toBe(false);
  });
});

describe('Solana DAS parsing onto NftItem', () => {
  it('maps a collectible with provenance, explorer and pinned image', () => {
    const parsed = parseSolanaDasPage(page([asset()]), OWNER, NOW);
    expect(parsed).not.toBeNull();
    expect(parsed?.items).toHaveLength(1);
    const item = parsed?.items[0];
    expect(item?.id).toBe(`sol:${MINT}`);
    expect(item?.provenance).toBe('onchain');
    expect(item?.chain).toBe('sol');
    expect(item?.chainLabel).toBe('Solana');
    expect(item?.standard).toBe('metaplex');
    expect(item?.contractAddress).toBe(MINT);
    expect(item?.tokenId).toBeNull();
    expect(item?.amount).toBe('1');
    expect(item?.name).toBe('Fixture Cat #1');
    expect(item?.imageUrl).toBe('https://ipfs.io/ipfs/bafyfixturecat');
    expect(item?.traits).toEqual([{ key: 'Fur', value: 'Grey' }]);
    expect(item?.explorerUrl).toBe(
      `https://explorer.solana.com/address/${MINT}`,
    );
    expect(item?.source).toBe('helius-das');
    expect(item?.fetchedAt).toBe(NOW);
  });

  it('excludes fungibles, burnt, collections and other owners', () => {
    const parsed = parseSolanaDasPage(
      page([
        asset({ interface: 'FungibleToken', id: MINT }),
        asset({ interface: 'FungibleAsset', id: MINT }),
        asset({ burnt: true, id: MINT }),
        asset({ interface: 'MplCoreCollection', id: MINT }),
        asset({ ownership: { owner: OTHER }, id: MINT }),
        asset({ id: 'not-an-address' }),
        'garbage',
      ]),
      OWNER,
      NOW,
    );
    expect(parsed?.items).toEqual([]);
    expect(parsed?.rawCount).toBe(7);
  });

  it('accepts programmable and compressed assets, labelling compression', () => {
    const parsed = parseSolanaDasPage(
      page([
        asset({ interface: 'ProgrammableNFT' }),
        asset({
          interface: 'MplBubblegumV2',
          id: MINT2,
          compression: { compressed: true },
        }),
      ]),
      OWNER,
      NOW,
    );
    expect(parsed?.items).toHaveLength(2);
    expect(parsed?.items[1]?.traits).toContainEqual({
      key: 'Compressed',
      value: 'Yes',
    });
  });

  it('unpinned artwork hosts become a placeholder, never a fetch', () => {
    const parsed = parseSolanaDasPage(
      page([
        asset({
          content: {
            metadata: { name: 'Fixture Cat #2', attributes: [] },
            links: { image: 'https://artwork.example.invalid/cat.png' },
            files: [{ uri: 'https://cdn.example.invalid/cat.png' }],
          },
        }),
      ]),
      OWNER,
      NOW,
    );
    expect(parsed?.items[0]?.imageUrl).toBeNull();
  });

  it('sanitises untrusted metadata and flags claim-lure spam', () => {
    const parsed = parseSolanaDasPage(
      page([
        asset({
          content: {
            metadata: {
              name: 'Claim your reward at example.com',
              description: 'visit now',
              attributes: [],
            },
            links: {},
            files: [],
          },
        }),
      ]),
      OWNER,
      NOW,
    );
    expect(parsed?.items[0]?.suspectedSpam).toBe(true);
  });

  it('malformed envelopes return null', () => {
    expect(parseSolanaDasPage(null, OWNER, NOW)).toBeNull();
    expect(parseSolanaDasPage({ result: {} }, OWNER, NOW)).toBeNull();
    expect(parseSolanaDasPage({ error: { code: -1 } }, OWNER, NOW)).toBeNull();
  });
});

describe('Solana DAS fetch (configured, fixture transport)', () => {
  function enable(): void {
    vi.stubEnv(SOLANA_NFT_FLAG_ENV, '1');
    vi.stubEnv(SOLANA_NFT_KEY_ENV, 'fixture-key');
  }

  it('reads one page and stops', async () => {
    enable();
    const request = vi.fn(
      async (_url: string, _init?: RequestInit, _timeoutMs?: number) =>
        page([asset()]),
    );
    const result = await fetchSolanaNfts({
      address: OWNER,
      transport: { request },
      now: () => NOW,
    });
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.items).toHaveLength(1);
      expect(result.truncated).toBe(false);
    }
    expect(request).toHaveBeenCalledTimes(1);
    const url = String(request.mock.calls[0]?.[0]);
    expect(url).toContain('mainnet.helius-rpc.com');
  });

  it('marks truncation at the page cap', async () => {
    enable();
    const full = Array.from({ length: SOLANA_NFT_PAGE_SIZE }, () => asset());
    const request = vi.fn(async () => page(full, 10_000));
    const result = await fetchSolanaNfts({
      address: OWNER,
      transport: { request },
      now: () => NOW,
    });
    expect(result.status).toBe('ok');
    if (result.status === 'ok') expect(result.truncated).toBe(true);
    expect(request).toHaveBeenCalledTimes(5);
  });

  it('rate limit and malformed data are honest errors', async () => {
    enable();
    const limited: FetchTransport = {
      request: async () => {
        throw new Error('HTTP 429');
      },
    };
    const limitedResult = await fetchSolanaNfts({
      address: OWNER,
      transport: limited,
    });
    expect(limitedResult.status).toBe('error');
    if (limitedResult.status === 'error') {
      expect(limitedResult.reason).toContain('rate limit');
    }
    const malformed: FetchTransport = { request: async () => ({ nope: true }) };
    const malformedResult = await fetchSolanaNfts({
      address: OWNER,
      transport: malformed,
    });
    expect(malformedResult.status).toBe('error');
  });

  it('rejects a non-Solana address before any request', async () => {
    enable();
    const request = vi.fn(async () => page([]));
    const result = await fetchSolanaNfts({
      address: '0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045',
      transport: { request },
    });
    expect(result.status).toBe('error');
    expect(request).not.toHaveBeenCalled();
  });
});
