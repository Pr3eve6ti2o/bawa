// Ankr NFT source (Batch 6, DECISIONS §104): ankr_getNFTsByOwner on
// the same pinned origin and the same build-time VITE_ANKR_API_KEY
// already shipped for Base history (adapters/ankr.ts). No new
// account, no new key, no new connect-src origin. The key is never
// logged or printed. One call spans every supported chain; pages of
// 50 walk with nextPageToken up to a hard cap, then the result is
// honestly marked truncated. Fetched only when the NFTs tab opens
// (state/use-nfts.ts), cached 10 minutes — the shared key's quota is
// also Base history's quota.
//
// Live probe (hard-stone, 2026-12-12, counts only): known public
// holder, 15 chains in one call, HTTP 200, CORS *, first page 50
// ERC-721 assets with a nextPageToken; image hosts ipfs.io (18),
// one ipfs:// CID URL, 31 with no image. Asset keys: blockchain,
// collectionName, contractAddress, contractType, imageUrl, name,
// symbol, tokenId, tokenUrl, traits. tokenUrl is never fetched.
import type { ChainId } from '../../engine/boundary';
import { isRecord } from '../guards';
import type { FetchTransport } from '../adapters/types';
import { ankrEndpoint } from '../adapters/ankr';
import { safeNftImageUrl } from './image-url';
import {
  NFT_TEXT_CAPS,
  isSuspectedSpamNft,
  sanitizeNftText,
  sanitizeNftTraits,
  type NftItem,
} from './types';

export const ANKR_NFT_PAGE_SIZE = 50;
export const ANKR_NFT_MAX_PAGES = 10;
export const ANKR_NFT_TIMEOUT_MS = 15_000;

interface AnkrNftChain {
  alias: string;
  label: string;
  explorerBase: string;
}

/** Bawa chain → Ankr blockchain alias. Intersection of Ankr's NFT
    coverage with Bawa's registry, probed live 2026-12-12. */
export const ANKR_NFT_CHAINS: Partial<Record<ChainId, AnkrNftChain>> = {
  eth: { alias: 'eth', label: 'Ethereum', explorerBase: 'https://etherscan.io' },
  bsc: { alias: 'bsc', label: 'BNB Smart Chain', explorerBase: 'https://bscscan.com' },
  matic: { alias: 'polygon', label: 'Polygon', explorerBase: 'https://polygonscan.com' },
  arb: { alias: 'arbitrum', label: 'Arbitrum One', explorerBase: 'https://arbiscan.io' },
  op: { alias: 'optimism', label: 'OP Mainnet', explorerBase: 'https://optimistic.etherscan.io' },
  base: { alias: 'base', label: 'Base', explorerBase: 'https://basescan.org' },
  avax: { alias: 'avalanche', label: 'Avalanche C-Chain', explorerBase: 'https://snowtrace.io' },
  gnosis: { alias: 'gnosis', label: 'Gnosis', explorerBase: 'https://gnosisscan.io' },
  linea: { alias: 'linea', label: 'Linea', explorerBase: 'https://lineascan.build' },
  scroll: { alias: 'scroll', label: 'Scroll', explorerBase: 'https://scrollscan.com' },
  fantom: { alias: 'fantom', label: 'Fantom', explorerBase: 'https://ftmscan.com' },
  flare: { alias: 'flare', label: 'Flare', explorerBase: 'https://flare-explorer.flare.network' },
  taiko: { alias: 'taiko', label: 'Taiko', explorerBase: 'https://taikoscan.io' },
  telos: { alias: 'telos', label: 'Telos', explorerBase: 'https://teloscan.io' },
  xlayer: { alias: 'xlayer', label: 'X Layer', explorerBase: 'https://www.oklink.com/xlayer' },
};

const CHAIN_BY_ALIAS: Record<string, { chain: ChainId; info: AnkrNftChain }> =
  Object.fromEntries(
    Object.entries(ANKR_NFT_CHAINS).map(([chain, info]) => [
      (info as AnkrNftChain).alias,
      { chain: chain as ChainId, info: info as AnkrNftChain },
    ]),
  );

export const ANKR_NFT_CHAIN_LABELS: string[] = Object.values(
  ANKR_NFT_CHAINS,
).map((info) => (info as AnkrNftChain).label);

const CONTRACT_PATTERN = /^0x[0-9a-fA-F]{40}$/;

export function buildAnkrNftsBody(
  address: string,
  pageToken?: string,
): Record<string, unknown> {
  return {
    jsonrpc: '2.0',
    id: 1,
    method: 'ankr_getNFTsByOwner',
    params: {
      walletAddress: address,
      blockchain: Object.values(ANKR_NFT_CHAINS).map(
        (info) => (info as AnkrNftChain).alias,
      ),
      pageSize: ANKR_NFT_PAGE_SIZE,
      ...(pageToken !== undefined ? { pageToken } : {}),
    },
  };
}

/** Parse one Ankr response page. Malformed rows are skipped, never
    guessed at; a malformed envelope returns null (an error). */
export function parseAnkrNftPage(
  body: unknown,
  fetchedAt: number,
): { items: NftItem[]; nextPageToken: string | null } | null {
  if (!isRecord(body) || !isRecord(body.result)) return null;
  const assets = body.result.assets;
  // Iter47: rows per page were unbounded (see Blockscout).
  if (!Array.isArray(assets) || assets.length > 1_000) return null;
  const items: NftItem[] = [];
  for (const asset of assets) {
    if (!isRecord(asset)) continue;
    const mapped =
      typeof asset.blockchain === 'string'
        ? CHAIN_BY_ALIAS[asset.blockchain]
        : undefined;
    if (mapped === undefined) continue;
    const contract =
      typeof asset.contractAddress === 'string' &&
      CONTRACT_PATTERN.test(asset.contractAddress)
        ? asset.contractAddress
        : null;
    if (contract === null) continue;
    const tokenId =
      typeof asset.tokenId === 'string' && asset.tokenId !== ''
        ? asset.tokenId.slice(0, 78)
        : typeof asset.tokenId === 'number' &&
            Number.isSafeInteger(asset.tokenId) &&
            asset.tokenId >= 0
          ? String(asset.tokenId)
          : null;
    if (tokenId === null) continue;
    const contractType =
      typeof asset.contractType === 'string'
        ? asset.contractType.toUpperCase()
        : '';
    const standard = contractType.includes('1155') ? 'erc1155' : 'erc721';
    const quantity = asset.quantity ?? asset.balance ?? asset.amount;
    const amount =
      typeof quantity === 'string' &&
      quantity.length <= 78 &&
      /^[0-9]+$/.test(quantity)
        ? quantity
        : typeof quantity === 'number' &&
            Number.isSafeInteger(quantity) &&
            quantity > 0
          ? String(quantity)
          : '1';
    const collectionName = sanitizeNftText(
      asset.collectionName,
      NFT_TEXT_CAPS.collection,
    );
    const rawName = sanitizeNftText(asset.name, NFT_TEXT_CAPS.name);
    const name =
      rawName !== ''
        ? rawName
        : collectionName !== ''
          ? `${collectionName} #${tokenId}`
          : `NFT #${tokenId}`;
    const description = sanitizeNftText(
      asset.description,
      NFT_TEXT_CAPS.description,
    );
    const imageUrl = safeNftImageUrl(asset.imageUrl);
    items.push({
      id: `${mapped.chain}:${contract.toLowerCase()}:${tokenId}`,
      provenance: 'onchain',
      chain: mapped.chain,
      chainLabel: mapped.info.label,
      networkId: mapped.info.alias,
      standard,
      contractAddress: contract,
      tokenId,
      amount,
      name,
      collectionName,
      description,
      imageUrl,
      traits: sanitizeNftTraits(asset.traits),
      explorerUrl: `${mapped.info.explorerBase}/token/${encodeURIComponent(contract)}?a=${encodeURIComponent(tokenId)}`,
      suspectedSpam: isSuspectedSpamNft({
        name,
        collectionName,
        description,
        imageUrl,
      }),
      source: 'ankr',
      fetchedAt,
    });
  }
  const token = body.result.nextPageToken;
  return {
    items,
    // Iter47: the page token was unbounded and is sent back
    // in the next request body.
    nextPageToken:
      typeof token === 'string' && token !== '' && token.length <= 2_048
        ? token
        : null,
  };
}

export type AnkrNftFetchResult =
  | { status: 'ok'; items: NftItem[]; truncated: boolean }
  | { status: 'error'; reason: string };

/**
 * Fetch every page (capped) for one EVM address. `signal` stops the
 * page walk and discards the result on wallet switch/lock; each
 * request also carries its own timeout through the transport.
 */
export async function fetchAnkrNfts(options: {
  apiKey: string;
  address: string;
  transport: FetchTransport;
  signal?: AbortSignal;
  now?: () => number;
}): Promise<AnkrNftFetchResult> {
  const now = options.now ?? Date.now;
  const items: NftItem[] = [];
  const seenIds = new Set<string>();
  const seenTokens = new Set<string>();
  let pageToken: string | undefined;
  for (let page = 0; page < ANKR_NFT_MAX_PAGES; page += 1) {
    if (options.signal?.aborted) {
      return { status: 'error', reason: 'aborted' };
    }
    let body: unknown;
    try {
      body = await options.transport.request(
        ankrEndpoint(options.apiKey),
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify(buildAnkrNftsBody(options.address, pageToken)),
        },
        ANKR_NFT_TIMEOUT_MS,
      );
    } catch (error) {
      const message = error instanceof Error ? error.message : String(error);
      return {
        status: 'error',
        reason: /429/.test(message)
          ? 'Ankr rate limit reached — try again shortly.'
          : 'Ankr NFT lookup failed — try again shortly.',
      };
    }
    if (isRecord(body) && isRecord(body.error)) {
      return { status: 'error', reason: 'Ankr NFT lookup failed — try again shortly.' };
    }
    const parsed = parseAnkrNftPage(body, now());
    if (parsed === null) {
      return { status: 'error', reason: 'Ankr returned malformed NFT data.' };
    }
    for (const item of parsed.items) {
      if (seenIds.has(item.id)) continue;
      seenIds.add(item.id);
      items.push(item);
    }
    if (parsed.nextPageToken === null) {
      return { status: 'ok', items, truncated: false };
    }
    // Iteration 38: a repeated page token (including an
    // A-B-A loop) is a broken source; stop instead of
    // pushing duplicate pages until the cap. Truncated
    // stays true: more may exist beyond the break.
    if (seenTokens.has(parsed.nextPageToken)) {
      return { status: 'ok', items, truncated: true };
    }
    seenTokens.add(parsed.nextPageToken);
    pageToken = parsed.nextPageToken;
  }
  return { status: 'ok', items, truncated: true };
}
