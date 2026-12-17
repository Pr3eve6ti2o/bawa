// Blockscout NFT source (2026-12-14, owner NFT coverage order):
// keyless public Blockscout instances, one GET per chain:
// /api/v2/addresses/{address}/nft?type=ERC-721,ERC-1155.
// Every origin below was probed live from hard-stone on
// 2026-12-14 with a public holder address: HTTP 200, CORS *,
// items/next_page_params shape. Chains whose explorer answered
// without CORS, with HTML, or 401/403/404 are not listed; they
// stay unchecked rather than guessed at. No key, no account.
// Origins are the FINAL hosts: cronos/ronin/zetachain/flow
// *.blockscout.com aliases 301-redirect cross-origin, which
// browsers refuse under CORS (root-caused live 2026-12-14 in
// Chromium/Firefox/WebKit; the final hosts answer 200 CORS *).
// Hemi and Arbitrum Nova added same day (200, CORS *, items).
// Each chain is fetched on its own so one slow instance fails
// only its own chain, named in the coverage result.
import type { ChainId } from '../../engine/boundary';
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

export const BLOCKSCOUT_NFT_TIMEOUT_MS = 12_000;
export const BLOCKSCOUT_NFT_MAX_PAGES = 4;

interface BlockscoutNftChain {
  label: string;
  origin: string;
}

/** Bawa chain to its keyless Blockscout origin (probed 2026-12-14). */
export const BLOCKSCOUT_NFT_CHAINS: Partial<
  Record<ChainId, BlockscoutNftChain>
> = {
  celo: { label: 'Celo', origin: 'https://celo.blockscout.com' },
  aurora: { label: 'Aurora', origin: 'https://explorer.aurora.dev' },
  cronos: { label: 'Cronos', origin: 'https://blockscout.cronos.com' },
  filecoin: { label: 'Filecoin', origin: 'https://filecoin.blockscout.com' },
  unichain: { label: 'Unichain', origin: 'https://unichain.blockscout.com' },
  ink: { label: 'Ink', origin: 'https://explorer.inkonchain.com' },
  soneium: { label: 'Soneium', origin: 'https://soneium.blockscout.com' },
  apechain: { label: 'ApeChain', origin: 'https://apechain.blockscout.com' },
  ronin: { label: 'Ronin', origin: 'https://explorer.roninchain.com' },
  fuse: { label: 'Fuse', origin: 'https://explorer.fuse.io' },
  syscoin: { label: 'Syscoin', origin: 'https://explorer.syscoin.org' },
  astar: { label: 'Astar', origin: 'https://astar.blockscout.com' },
  songbird: {
    label: 'Songbird',
    origin: 'https://songbird-explorer.flare.network',
  },
  rootstock: {
    label: 'Rootstock',
    origin: 'https://rootstock.blockscout.com',
  },
  etc: { label: 'Ethereum Classic', origin: 'https://etc.blockscout.com' },
  zetachain: { label: 'ZetaChain', origin: 'https://zetascan.com' },
  flowevm: { label: 'Flow EVM', origin: 'https://evm.flow.com' },
  hemi: { label: 'Hemi', origin: 'https://explorer.hemi.xyz' },
  arbnova: {
    label: 'Arbitrum Nova',
    origin: 'https://arbitrum-nova.blockscout.com',
  },
};

export const BLOCKSCOUT_NFT_CHAIN_LABELS: string[] = Object.values(
  BLOCKSCOUT_NFT_CHAINS,
).map((info) => (info as BlockscoutNftChain).label);

const CONTRACT_PATTERN = /^0x[0-9a-fA-F]{40}$/;

export function blockscoutNftsUrl(
  origin: string,
  address: string,
  pageParams?: Record<string, string>,
): string {
  const query = new URLSearchParams({
    type: 'ERC-721,ERC-1155',
    ...(pageParams ?? {}),
  });
  return `${origin}/api/v2/addresses/${encodeURIComponent(address)}/nft?${query.toString()}`;
}

/** Parse one Blockscout page. Malformed rows are skipped; a
    malformed envelope returns null (an error for that chain). */
export function parseBlockscoutNftPage(
  chain: ChainId,
  info: BlockscoutNftChain,
  body: unknown,
  fetchedAt: number,
): { items: NftItem[]; nextPageParams: Record<string, string> | null } | null {
  // Iter47: pages were capped but rows per page were not, so
  // one page could return unbounded items into state/cache.
  if (!isRecord(body) || !Array.isArray(body.items) || body.items.length > 1_000) return null;
  const items: NftItem[] = [];
  for (const row of body.items) {
    if (!isRecord(row) || !isRecord(row.token)) continue;
    const contract =
      typeof row.token.address_hash === 'string' &&
      CONTRACT_PATTERN.test(row.token.address_hash)
        ? row.token.address_hash
        : null;
    const tokenId =
      typeof row.id === 'string' && row.id !== ''
        ? row.id.slice(0, 78)
        : typeof row.id === 'number' &&
            Number.isSafeInteger(row.id) &&
            row.id >= 0
          ? String(row.id)
          : null;
    if (contract === null || tokenId === null) continue;
    const metadata = isRecord(row.metadata) ? row.metadata : {};
    const collectionName = sanitizeNftText(
      row.token.name,
      NFT_TEXT_CAPS.collection,
    );
    const rawName = sanitizeNftText(metadata.name, NFT_TEXT_CAPS.name);
    const name =
      rawName !== ''
        ? rawName
        : collectionName !== ''
          ? `${collectionName} #${tokenId}`
          : `NFT #${tokenId}`;
    const description = sanitizeNftText(
      metadata.description,
      NFT_TEXT_CAPS.description,
    );
    const imageUrl = safeNftImageUrl(row.image_url ?? metadata.image);
    const tokenType =
      typeof row.token_type === 'string' ? row.token_type : '';
    const value =
      typeof row.value === 'string' &&
      row.value.length <= 78 &&
      /^[0-9]+$/.test(row.value)
        ? row.value
        : '1';
    items.push({
      id: `${chain}:${contract.toLowerCase()}:${tokenId}`,
      provenance: 'onchain',
      chain,
      chainLabel: info.label,
      networkId: chain,
      standard: tokenType.includes('1155') ? 'erc1155' : 'erc721',
      contractAddress: contract,
      tokenId,
      amount: value,
      name,
      collectionName,
      description,
      imageUrl,
      traits: sanitizeNftTraits(metadata.attributes),
      explorerUrl: `${info.origin}/token/${encodeURIComponent(contract)}/instance/${encodeURIComponent(tokenId)}`,
      suspectedSpam: isSuspectedSpamNft({
        name,
        collectionName,
        description,
        imageUrl,
      }),
      source: 'blockscout',
      fetchedAt,
    });
  }
  let nextPageParams: Record<string, string> | null = null;
  if (isRecord(body.next_page_params)) {
    // Iter47: pagination keys/values were unbounded and are
    // sent back as request parameters on the next page.
    const params: Record<string, string> = {};
    for (const [key, value] of Object.entries(body.next_page_params).slice(0, 16)) {
      if (key.length > 64) continue;
      if (typeof value === 'string' && value.length <= 512) {
        params[key] = value;
      } else if (
        typeof value === 'number' &&
        Number.isSafeInteger(value) &&
        value >= 0
      ) {
        params[key] = String(value);
      }
    }
    if (Object.keys(params).length > 0) nextPageParams = params;
  }
  return { items, nextPageParams };
}

export interface BlockscoutNftResult {
  items: NftItem[];
  checkedChains: string[];
  failedChains: string[];
  truncated: boolean;
}

/** Fetch every Blockscout chain in parallel for one EVM address.
    A chain counts as checked only when its instance answered. */
export async function fetchBlockscoutNfts(options: {
  address: string;
  transport: FetchTransport;
  signal?: AbortSignal;
  now?: () => number;
}): Promise<BlockscoutNftResult> {
  const now = options.now ?? Date.now;
  const entries = Object.entries(BLOCKSCOUT_NFT_CHAINS) as [
    ChainId,
    BlockscoutNftChain,
  ][];
  const perChain = await Promise.all(
    entries.map(async ([chain, info]) => {
      const items: NftItem[] = [];
      const seenIds = new Set<string>();
      const seenPageParams = new Set<string>();
      let pageParams: Record<string, string> | undefined;
      for (let page = 0; page < BLOCKSCOUT_NFT_MAX_PAGES; page += 1) {
        if (options.signal?.aborted) {
          return { info, items, ok: false, truncated: false, aborted: true };
        }
        let body: unknown;
        try {
          body = await options.transport.request(
            blockscoutNftsUrl(info.origin, options.address, pageParams),
            { method: 'GET', headers: { Accept: 'application/json' } },
            BLOCKSCOUT_NFT_TIMEOUT_MS,
          );
        } catch {
          // One bounded retry: instances under parallel load
          // drop first attempts; a second failure is reported.
          try {
            body = await options.transport.request(
              blockscoutNftsUrl(info.origin, options.address, pageParams),
              { method: 'GET', headers: { Accept: 'application/json' } },
              BLOCKSCOUT_NFT_TIMEOUT_MS,
            );
          } catch (retryError) {
            // Some instances (Hemi probed 2026-12-14) answer
            // 404 {"message":"Not found"} for an address the
            // indexer has never seen. That is none held on
            // that chain, not a failed source: a holder would
            // be indexed. Only the first page can mean this.
            const message =
              retryError instanceof Error ? retryError.message : '';
            if (page === 0 && /HTTP 404/.test(message)) {
              return { info, items, ok: true, truncated: false, aborted: false };
            }
            return { info, items, ok: false, truncated: false, aborted: false };
          }
        }
        const parsed = parseBlockscoutNftPage(chain, info, body, now());
        if (parsed === null) {
          return { info, items, ok: false, truncated: false, aborted: false };
        }
        for (const item of parsed.items) {
          if (seenIds.has(item.id)) continue;
          seenIds.add(item.id);
          items.push(item);
        }
        if (parsed.nextPageParams === null) {
          return { info, items, ok: true, truncated: false, aborted: false };
        }
        // Iteration 38: repeated page params (including an
        // A-B-A loop) stop the walk for this chain instead
        // of pushing duplicate pages until the cap;
        // truncated stays true.
        const pageKey = JSON.stringify(
          Object.entries(parsed.nextPageParams).sort(([a], [b]) =>
            a < b ? -1 : a > b ? 1 : 0,
          ),
        );
        if (seenPageParams.has(pageKey)) {
          return { info, items, ok: true, truncated: true, aborted: false };
        }
        seenPageParams.add(pageKey);
        pageParams = parsed.nextPageParams;
      }
      return { info, items, ok: true, truncated: true, aborted: false };
    }),
  );
  return {
    items: perChain.flatMap((entry) => entry.items),
    checkedChains: perChain
      .filter((entry) => entry.ok)
      .map((entry) => entry.info.label),
    failedChains: perChain
      .filter((entry) => !entry.ok && !entry.aborted)
      .map((entry) => entry.info.label),
    truncated: perChain.some((entry) => entry.truncated),
  };
}
