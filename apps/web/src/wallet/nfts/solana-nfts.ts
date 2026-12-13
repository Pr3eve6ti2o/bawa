/**
 * Solana NFT source (optional-four Item 2 shell 2026-12-12; wired
 * into the NFT lookup orchestrator 2026-12-13, enable-all Batch 2,
 * hands-on Muse, 0 external-model calls). Still key-gated: the
 * shipped build has no DAS key, so the live NFT tab reports the
 * labelled not-configured reason for Solana and Solana stays named
 * unchecked. Setting the flag plus a DAS key in the build (and the
 * CSP origin below) is now the only step left — no code change.
 *
 * Why no key yet (probed 2026-12-13, hard-stone + sandbox):
 * Helius signup requires an email, first/last name and payment
 * (Agent tier $10 one-time; dashboard free tier needs an account
 * identity) — none was provided and none was invented. Keyless
 * routes did not genuinely work from the verification egress:
 * api.mainnet-beta.solana.com DAS answers 403, PublicNode refuses
 * getTokenAccountsByOwner (-32602 indexed method), Ankr/BlockPI/
 * OnFinality/dRPC/RpcPool public endpoints 403/429/400, Alchemy
 * demo 429. Shipping an unverified endpoint would risk a false
 * "none held", so the honest not-configured state stands until a
 * DAS key is supplied. See the guide optional section
 * (docs/CREATE-THIS-SPEC.md section 33.3) for cost, needs and risks.
 *
 * Why a key: Solana collectibles (Metaplex metadata, programmable
 * NFTs, compressed NFTs in Merkle trees) cannot be enumerated from
 * a plain RPC node the way balances can — ownership of compressed
 * assets lives in an index, not in accounts a browser can scan.
 * The Digital Asset Standard (DAS) API is that index. There is no
 * keyless DAS endpoint suitable for a shipped static page, so this
 * shell is key-gated like the Buy rows: empty key, honest
 * not-configured state, no request ever made.
 *
 * Gate: a read refuses unless BOTH the master flag
 * `VITE_BAWA_SOLANA_NFT=1` and a DAS API key
 * (`VITE_HELIUS_API_KEY`) are set. The shipped build sets neither,
 * so the only state it can report is the labelled not-configured
 * reason below. No account was created for this shell and no key
 * is invented, logged or printed.
 *
 * CSP, deliberately unchanged: enabling this shell in a real build
 * needs `connect-src https://mainnet.helius-rpc.com` (or the
 * equivalent DAS origin) added to app/security-headers.ts and its
 * test, and NFT artwork hosts pinned in img-src /
 * ALLOWED_NFT_IMAGE_HOSTS before any non-placeholder image can
 * render. Adding those origins now would change the live headers
 * for a feature that is off, so they are documented in the guide
 * optional entry instead of shipped. Until then safeNftImageUrl
 * already does the right thing: unpinned artwork hosts become the
 * placeholder tile, never a fetch.
 *
 * Items map onto the same NftItem model and provenance rules as
 * the Ankr and TonAPI sources, so the existing grid, card and
 * detail components render them unchanged once wired. Metadata
 * text is sanitised, traits capped, spam heuristics applied, and
 * no metadata or token URI is ever fetched by the app.
 */
import { isRecord } from '../guards';
import type { FetchTransport } from '../adapters/types';
import { httpFetchTransport } from '../adapters/types';
import { safeNftImageUrl } from './image-url';
import {
  NFT_TEXT_CAPS,
  isSuspectedSpamNft,
  sanitizeNftText,
  sanitizeNftTraits,
  type NftItem,
} from './types';

/** Master opt-in flag. Anything other than exactly '1' is OFF. */
export const SOLANA_NFT_FLAG_ENV = 'VITE_BAWA_SOLANA_NFT';
/** DAS API key (Helius or an equivalent DAS provider). Empty = unset. */
export const SOLANA_NFT_KEY_ENV = 'VITE_HELIUS_API_KEY';
/**
 * Optional DAS endpoint override for an equivalent provider. When
 * unset the Helius mainnet endpoint is used. The override must be
 * an https URL; the key is still appended as the api-key query
 * parameter, so a provider with header auth needs a proxy instead.
 */
export const SOLANA_NFT_ENDPOINT_ENV = 'VITE_SOLANA_DAS_ENDPOINT';

export const HELIUS_DAS_BASE = 'https://mainnet.helius-rpc.com';
export const SOLANA_NFT_PAGE_SIZE = 100;
export const SOLANA_NFT_MAX_PAGES = 5;
export const SOLANA_NFT_TIMEOUT_MS = 15_000;

/** Label for the not-configured state, shared by reason strings. */
export const SOLANA_NFT_NOT_CONFIGURED_LABEL =
  'Solana NFT lookup is not set up in this build';

/**
 * DAS interfaces that are collectibles. FungibleAsset /
 * FungibleToken are balances, not NFTs, and must never enter the
 * grid; Identity and Executable are not collectibles either;
 * MplCoreCollection is the collection account itself.
 */
export const SOLANA_NFT_INTERFACES: ReadonlySet<string> = new Set([
  'V1_NFT',
  'V1_PRINT',
  'LEGACY_NFT',
  'V2_NFT',
  'ProgrammableNFT',
  'MplCoreAsset',
  'MplBubblegumV2',
]);

const BASE58_PATTERN = /^[1-9A-HJ-NP-Za-km-z]{32,44}$/;

/** True for a base58 string of Solana address length. */
export function isSolanaAddress(value: unknown): value is string {
  return typeof value === 'string' && BASE58_PATTERN.test(value);
}

/** Build-time env reader — the buy-provider pattern: trimmed, empty = unset. */
function readEnv(name: string): string | null {
  const value = (import.meta.env as Record<string, unknown>)[name];
  if (typeof value !== 'string') return null;
  const trimmed = value.trim();
  return trimmed === '' ? null : trimmed;
}

/** True only when the master flag is exactly '1'. Default OFF. */
export function solanaNftFlagOn(): boolean {
  return readEnv(SOLANA_NFT_FLAG_ENV) === '1';
}

/**
 * The configured DAS key, or null. The shipped build has no key,
 * so this returns null there — the empty-key reader is the gate,
 * not a fallback credential.
 */
export function solanaNftApiKey(): string | null {
  return readEnv(SOLANA_NFT_KEY_ENV);
}

/**
 * Why Solana NFT lookup cannot read right now, or null when the
 * gate and key are both set. The shipped build always returns a
 * reason here — that is the honest, labelled not-configured state.
 */
export function solanaNftNotConfiguredReason(): string | null {
  // Plain words only (blockers+reverify Batch 2, 2026-12-13):
  // this reason is shown to users on the NFT tab, so it must
  // never name build-time env vars. The guide's optional entry
  // carries the setup details for builders.
  if (!solanaNftFlagOn()) {
    return `${SOLANA_NFT_NOT_CONFIGURED_LABEL}. Solana NFTs are an optional extra that is switched off in this build.`;
  }
  if (solanaNftApiKey() === null) {
    return `${SOLANA_NFT_NOT_CONFIGURED_LABEL}. Solana NFTs need an indexer key that this build does not have.`;
  }
  const endpoint = readEnv(SOLANA_NFT_ENDPOINT_ENV);
  if (endpoint !== null && !endpoint.startsWith('https://')) {
    return `${SOLANA_NFT_NOT_CONFIGURED_LABEL}. The Solana NFT indexer address in this build is not a secure web address.`;
  }
  return null;
}

/** True when a read may be attempted. Never true in the shipped build. */
export function solanaNftEnabled(): boolean {
  return solanaNftNotConfiguredReason() === null;
}

/**
 * DAS endpoint URL with the key as a query parameter. The result
 * contains the key: pass it to the transport only, never log it.
 */
export function buildSolanaDasUrl(apiKey: string): string {
  const base = (readEnv(SOLANA_NFT_ENDPOINT_ENV) ?? HELIUS_DAS_BASE).replace(
    /\/$/,
    '',
  );
  const url = new URL(base);
  url.searchParams.set('api-key', apiKey);
  return url.toString();
}

/** DAS getAssetsByOwner request body for one page. */
export function buildSolanaDasBody(
  ownerAddress: string,
  page: number,
): Record<string, unknown> {
  return {
    jsonrpc: '2.0',
    id: 'bawa-solana-nfts',
    method: 'getAssetsByOwner',
    params: {
      ownerAddress,
      page: Math.max(1, Math.floor(page)),
      limit: SOLANA_NFT_PAGE_SIZE,
      displayOptions: {
        showFungible: false,
        showNativeBalance: false,
        showInscription: false,
      },
    },
  };
}

function collectionNameOf(asset: Record<string, unknown>): string {
  // DAS grouping carries the collection mint address, not a name.
  // A name is only claimed when metadata itself carries one; the
  // collection address is never dressed up as a name.
  const content = isRecord(asset.content) ? asset.content : {};
  const metadata = isRecord(content.metadata) ? content.metadata : {};
  return sanitizeNftText(metadata.collection, NFT_TEXT_CAPS.collection);
}

function imageUrlOf(asset: Record<string, unknown>): string | null {
  const content = isRecord(asset.content) ? asset.content : {};
  const links = isRecord(content.links) ? content.links : {};
  const fromLinks = safeNftImageUrl(links.image);
  if (fromLinks !== null) return fromLinks;
  if (Array.isArray(content.files)) {
    for (const file of content.files) {
      if (!isRecord(file)) continue;
      // cdn_uri first (provider thumbnail), then the raw uri. Both
      // still have to land on a pinned host to render.
      const candidate = safeNftImageUrl(file.cdn_uri) ?? safeNftImageUrl(file.uri);
      if (candidate !== null) return candidate;
    }
  }
  return null;
}

/**
 * Parse one DAS getAssetsByOwner page into NftItems for `owner`.
 * Malformed rows are skipped, never guessed at; a malformed
 * envelope returns null (an error). Burnt assets, fungible
 * interfaces and assets owned by someone else are excluded.
 */
export function parseSolanaDasPage(
  body: unknown,
  owner: string,
  fetchedAt: number,
): { items: NftItem[]; rawCount: number; total: number | null } | null {
  if (!isRecord(body) || !isRecord(body.result)) return null;
  const assets = body.result.items;
  if (!Array.isArray(assets)) return null;
  const total =
    typeof body.result.total === 'number' &&
    Number.isFinite(body.result.total) &&
    body.result.total >= 0
      ? Math.floor(body.result.total)
      : null;
  const items: NftItem[] = [];
  for (const asset of assets) {
    if (!isRecord(asset)) continue;
    if (asset.burnt === true) continue;
    const iface = typeof asset.interface === 'string' ? asset.interface : '';
    if (!SOLANA_NFT_INTERFACES.has(iface)) continue;
    const mint = isSolanaAddress(asset.id) ? asset.id : null;
    if (mint === null) continue;
    const ownership = isRecord(asset.ownership) ? asset.ownership : {};
    if (
      typeof ownership.owner === 'string' &&
      ownership.owner !== '' &&
      ownership.owner !== owner
    ) {
      continue;
    }
    const content = isRecord(asset.content) ? asset.content : {};
    const metadata = isRecord(content.metadata) ? content.metadata : {};
    const collectionName = collectionNameOf(asset);
    const rawName = sanitizeNftText(metadata.name, NFT_TEXT_CAPS.name);
    const symbol = sanitizeNftText(metadata.symbol, NFT_TEXT_CAPS.name);
    const name =
      rawName !== ''
        ? rawName
        : collectionName !== ''
          ? collectionName
          : symbol !== ''
            ? symbol
            : 'Solana NFT';
    const description = sanitizeNftText(
      metadata.description,
      NFT_TEXT_CAPS.description,
    );
    const imageUrl = imageUrlOf(asset);
    const traits = sanitizeNftTraits(metadata.attributes);
    const compression = isRecord(asset.compression) ? asset.compression : {};
    if (compression.compressed === true && traits.length < NFT_TEXT_CAPS.traits) {
      traits.push({ key: 'Compressed', value: 'Yes' });
    }
    items.push({
      id: `sol:${mint}`,
      provenance: 'onchain',
      chain: 'sol',
      chainLabel: 'Solana',
      networkId: 'solana:mainnet',
      standard: 'metaplex',
      contractAddress: mint,
      tokenId: null,
      amount: '1',
      name,
      collectionName,
      description,
      imageUrl,
      traits,
      explorerUrl: `https://explorer.solana.com/address/${encodeURIComponent(mint)}`,
      suspectedSpam: isSuspectedSpamNft({
        name,
        collectionName,
        description,
        imageUrl,
      }),
      source: 'helius-das',
      fetchedAt,
    });
  }
  return { items, rawCount: assets.length, total };
}

export type SolanaNftFetchResult =
  | { status: 'ok'; items: NftItem[]; truncated: boolean }
  | { status: 'unavailable'; reason: string }
  | { status: 'error'; reason: string };

/**
 * Fetch every page (capped) for one Solana address. Refuses with
 * the labelled not-configured reason while the gate is OFF — the
 * transport is never touched in that state, which the tests pin.
 * `signal` stops the page walk on wallet switch/lock; each request
 * also carries its own timeout through the transport. Never called
 * by the shipped app.
 */
export async function fetchSolanaNfts(options: {
  address: string;
  transport?: FetchTransport;
  signal?: AbortSignal;
  now?: () => number;
}): Promise<SolanaNftFetchResult> {
  const reason = solanaNftNotConfiguredReason();
  if (reason !== null) return { status: 'unavailable', reason };
  if (!isSolanaAddress(options.address)) {
    return { status: 'error', reason: 'That is not a Solana address.' };
  }
  const apiKey = solanaNftApiKey() ?? '';
  const transport = options.transport ?? httpFetchTransport;
  const now = options.now ?? Date.now;
  const items: NftItem[] = [];
  for (let page = 1; page <= SOLANA_NFT_MAX_PAGES; page += 1) {
    if (options.signal?.aborted) return { status: 'error', reason: 'aborted' };
    let body: unknown;
    try {
      body = await transport.request(
        buildSolanaDasUrl(apiKey),
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify(buildSolanaDasBody(options.address, page)),
        },
        SOLANA_NFT_TIMEOUT_MS,
      );
    } catch (error) {
      const message = error instanceof Error ? error.message : String(error);
      return {
        status: 'error',
        reason: /429/.test(message)
          ? 'Solana NFT lookup rate limit reached — try again shortly.'
          : 'Solana NFT lookup failed — try again shortly.',
      };
    }
    if (isRecord(body) && isRecord(body.error)) {
      return {
        status: 'error',
        reason: 'Solana NFT lookup failed — try again shortly.',
      };
    }
    const parsed = parseSolanaDasPage(body, options.address, now());
    if (parsed === null) {
      return {
        status: 'error',
        reason: 'The Solana NFT source returned malformed data.',
      };
    }
    items.push(...parsed.items);
    const seen = page * SOLANA_NFT_PAGE_SIZE;
    if (parsed.rawCount < SOLANA_NFT_PAGE_SIZE) {
      return { status: 'ok', items, truncated: false };
    }
    if (parsed.total !== null && seen >= parsed.total) {
      return { status: 'ok', items, truncated: false };
    }
  }
  return { status: 'ok', items, truncated: true };
}
