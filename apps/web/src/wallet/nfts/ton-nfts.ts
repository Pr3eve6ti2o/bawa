// TON NFT source (Batch 6, DECISIONS §104): TonAPI keyless
// GET /v2/accounts/{account}/nfts on the already-pinned tonapi.io
// origin (adapters/ton.ts uses it for balance fallback). No account,
// no key. Previews are provider thumbnails on cache.tonapi.io,
// pinned in img-src. The provider's trust field is honoured:
// blacklist and graylist = suspected spam (hidden behind the
// toggle; live display probe 2026-12-13 showed graylist/none junk
// collections filling the first screen), whitelist sorts first
// in display ordering, and
// metadata text is sanitised like every other source. No floor
// price is read or shown.
//
// Live probe (hard-stone, 2026-12-12, counts only): docs-example
// holder, keyless, HTTP 200, CORS echoes the Pages origin, 24
// nft_items, every preview host cache.tonapi.io, trust values
// whitelist/graylist/none/blacklist all present.
import { isRecord } from '../guards';
import type { FetchTransport } from '../adapters/types';
import { safeNftImageUrl } from './image-url';
import {
  NFT_TEXT_CAPS,
  isSuspectedSpamNft,
  sanitizeNftText,
  sanitizeNftTraits,
  type NftItem,
} from './types';

export const TONAPI_BASE = 'https://tonapi.io';
export const TON_NFT_PAGE_SIZE = 100;
export const TON_NFT_MAX_PAGES = 5;
export const TON_NFT_TIMEOUT_MS = 15_000;

export function tonNftsUrl(address: string, offset: number): string {
  return `${TONAPI_BASE}/v2/accounts/${encodeURIComponent(address)}/nfts?limit=${TON_NFT_PAGE_SIZE}&offset=${offset}`;
}

/** Parse one TonAPI page. Malformed rows skipped; bad envelope null. */
export function parseTonNftPage(
  body: unknown,
  fetchedAt: number,
): { items: NftItem[]; rawCount: number } | null {
  // Iter47: rows per page were unbounded (see Blockscout).
  if (!isRecord(body) || !Array.isArray(body.nft_items) || body.nft_items.length > 1_000) return null;
  const items: NftItem[] = [];
  for (const entry of body.nft_items) {
    if (!isRecord(entry)) continue;
    const address =
      typeof entry.address === 'string' &&
      entry.address !== '' &&
      entry.address.length <= 120
        ? entry.address
        : null;
    if (address === null) continue;
    const metadata = isRecord(entry.metadata) ? entry.metadata : {};
    const collection = isRecord(entry.collection) ? entry.collection : {};
    const collectionName = sanitizeNftText(
      collection.name,
      NFT_TEXT_CAPS.collection,
    );
    const rawName = sanitizeNftText(metadata.name, NFT_TEXT_CAPS.name);
    const index =
      typeof entry.index === 'number' &&
      Number.isSafeInteger(entry.index) &&
      entry.index >= 0
        ? String(entry.index)
        : null;
    const name =
      rawName !== ''
        ? rawName
        : collectionName !== '' && index !== null
          ? `${collectionName} #${index}`
          : 'TON NFT';
    const description = sanitizeNftText(
      metadata.description,
      NFT_TEXT_CAPS.description,
    );
    // Provider thumbnail first (pinned host); metadata image only if
    // it also lands on a pinned origin (image-url.ts decides).
    // Batch B: keep one alternate source (next preview size, else
    // the metadata image) so a single blocked preview — live-probed
    // ERR_BLOCKED_BY_ORB on cache.tonapi.io — retries once instead
    // of dropping straight to the placeholder.
    const candidates: string[] = [];
    if (Array.isArray(entry.previews)) {
      // Iter47: previews were walked whole per item.
      const previews = entry.previews.slice(0, 32).filter(isRecord);
      const ordered = [
        previews.find((preview) => preview.resolution === '500x500'),
        previews.find((preview) => preview.resolution === '100x100'),
        ...previews,
      ];
      for (const preview of ordered) {
        const url = safeNftImageUrl(preview?.url);
        if (url !== null && !candidates.includes(url)) candidates.push(url);
      }
    }
    const metadataImage = safeNftImageUrl(metadata.image);
    if (metadataImage !== null && !candidates.includes(metadataImage)) {
      candidates.push(metadataImage);
    }
    const imageUrl = candidates[0] ?? null;
    const imageFallbackUrl = candidates[1] ?? null;
    const trust =
      entry.trust === 'whitelist' ||
      entry.trust === 'graylist' ||
      entry.trust === 'blacklist'
        ? entry.trust
        : 'none';
    items.push({
      id: `ton:${address}`,
      provenance: 'onchain',
      chain: 'ton',
      chainLabel: 'TON',
      networkId: 'ton:mainnet',
      standard: 'ton',
      contractAddress: address,
      tokenId: index,
      amount: '1',
      name,
      collectionName,
      description,
      imageUrl,
      imageFallbackUrl,
      traits: sanitizeNftTraits(metadata.attributes),
      explorerUrl: `https://tonviewer.com/${encodeURIComponent(address)}`,
      suspectedSpam:
        trust === 'blacklist' ||
        trust === 'graylist' ||
        isSuspectedSpamNft({ name, collectionName, description, imageUrl }),
      providerTrust: trust,
      source: 'tonapi',
      fetchedAt,
    });
  }
  return { items, rawCount: body.nft_items.length };
}

export type TonNftFetchResult =
  | { status: 'ok'; items: NftItem[]; truncated: boolean }
  | { status: 'error'; reason: string };

export async function fetchTonNfts(options: {
  address: string;
  transport: FetchTransport;
  signal?: AbortSignal;
  now?: () => number;
}): Promise<TonNftFetchResult> {
  const now = options.now ?? Date.now;
  const items: NftItem[] = [];
  for (let page = 0; page < TON_NFT_MAX_PAGES; page += 1) {
    if (options.signal?.aborted) return { status: 'error', reason: 'aborted' };
    let body: unknown;
    try {
      body = await options.transport.request(
        tonNftsUrl(options.address, page * TON_NFT_PAGE_SIZE),
        { method: 'GET' },
        TON_NFT_TIMEOUT_MS,
      );
    } catch (error) {
      const message = error instanceof Error ? error.message : String(error);
      return {
        status: 'error',
        reason: /429/.test(message)
          ? 'TonAPI rate limit reached — try again shortly.'
          : 'TON NFT lookup failed — try again shortly.',
      };
    }
    const parsed = parseTonNftPage(body, now());
    if (parsed === null) {
      return { status: 'error', reason: 'TonAPI returned malformed NFT data.' };
    }
    items.push(...parsed.items);
    if (parsed.rawCount < TON_NFT_PAGE_SIZE) {
      return { status: 'ok', items, truncated: false };
    }
  }
  return { status: 'ok', items, truncated: true };
}
