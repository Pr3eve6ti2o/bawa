// NFT data model (UI-upgrade Batch 6, 2026-12-12; DECISIONS §104,
// display items §123). One model for owned and display items: the
// same grid/card/detail components render both, and `provenance` is
// mandatory so no code path can mistake a display item (real NFT
// held by a public watch address) for a holding. Display items
// never enter totals, counts, search or activity — those surfaces
// read balances/history, never this model — and owned real items
// replace display items outright in the panel (screens/nft-grid.tsx).
// The bundled preview placeholders were removed 2026-12-13.
import type { ChainId } from '../../engine/boundary';

export type NftProvenance = 'onchain' | 'display';

export type NftStandard =
  | 'erc721'
  | 'erc1155'
  | 'ton'
  | 'metaplex'
  | 'fa2'
  | 'hts'
  | 'xls20'
  | 'aptos'
  | 'nep171';

export interface NftTrait {
  key: string;
  value: string;
}

export interface NftItem {
  /** Stable id: chain:contract:tokenId or ton:address; display items are prefixed display:. */
  id: string;
  provenance: NftProvenance;
  chain: ChainId;
  /** Human chain label for the card ("Ethereum", "TON"). */
  chainLabel: string;
  networkId: string;
  standard: NftStandard;
  /** Contract / item address where the source provides one. */
  contractAddress: string | null;
  tokenId: string | null;
  /** Quantity as a decimal string (ERC-1155); never a float. */
  amount: string;
  name: string;
  collectionName: string;
  /** Plain text only, length-capped, never linkified. */
  description: string;
  /** Already safety-processed (image-url.ts), or null = placeholder. */
  imageUrl: string | null;
  /** One alternate safety-processed source, tried once if imageUrl
      fails to load (Batch B image state machine); null/absent =
      straight to the designed placeholder. */
  imageFallbackUrl?: string | null;
  traits: NftTrait[];
  /** Constructed by us from pinned explorer bases. */
  explorerUrl: string | null;
  suspectedSpam: boolean;
  /** Provider trust where supplied (TonAPI): ordering/spam only,
      never rendered as a verification claim. */
  providerTrust?: 'whitelist' | 'none' | 'graylist' | 'blacklist';
  source: string;
  fetchedAt: number;
}

/** Coverage outcome of one NFT lookup across every source. */
export interface NftLookupResult {
  items: NftItem[];
  /** Display names of chains a source actually answered for. */
  checkedChains: string[];
  /** Chains with no NFT source wired (never claimed as checked). */
  uncheckedChains: string[];
  /** Sources that were configured but failed (named, retryable). */
  failedSources: string[];
  /** Sources not configured (e.g. no Ankr key in this build). */
  unavailableSources: string[];
  /** True when a page cap stopped the walk with more items behind it. */
  truncated: boolean;
  fetchedAt: number;
}

export const NFT_TEXT_CAPS = {
  name: 120,
  collection: 120,
  description: 500,
  traitKey: 60,
  traitValue: 120,
  traits: 24,
} as const;

// Control characters, DEL, bidi overrides/isolates and zero-width
// marks: metadata is untrusted, and a bidi override can visually
// reorder a name into a different claim (spoofing). Strip them all.
const UNSAFE_TEXT_CHARS =
  // eslint-disable-next-line no-control-regex
  /[\u0000-\u001f\u007f\u200b-\u200f\u202a-\u202e\u2060-\u2069\ufeff]/g;

/** Sanitise untrusted metadata text: strip control/bidi, collapse
    whitespace, cap length. Returns '' for non-strings. */
export function sanitizeNftText(value: unknown, maxLength: number): string {
  if (typeof value !== 'string') return '';
  // Iter47: metadata text was regex-cleaned whole before the
  // length cap, so a provider string of any size was scanned
  // on every parse. Pre-bound generously above the cap.
  const bounded = value.length > 4096 ? value.slice(0, 4096) : value;
  const cleaned = bounded.replace(UNSAFE_TEXT_CHARS, ' ').replace(/\s+/g, ' ').trim();
  return cleaned.length > maxLength ? cleaned.slice(0, maxLength).trimEnd() : cleaned;
}

/** Sanitise a traits array from an indexer response (capped). */
export function sanitizeNftTraits(value: unknown): NftTrait[] {
  if (!Array.isArray(value)) return [];
  const traits: NftTrait[] = [];
  // Iter47: the walk was unbounded when every entry was
  // invalid (the cap only counted kept traits).
  for (const entry of value.slice(0, 256)) {
    if (traits.length >= NFT_TEXT_CAPS.traits) break;
    if (typeof entry !== 'object' || entry === null) continue;
    const record = entry as Record<string, unknown>;
    const key = sanitizeNftText(
      record.trait_type ?? record.key ?? record.name,
      NFT_TEXT_CAPS.traitKey,
    );
    const rawValue = record.value;
    const text =
      typeof rawValue === 'number' || typeof rawValue === 'boolean'
        ? String(rawValue)
        : sanitizeNftText(rawValue, NFT_TEXT_CAPS.traitValue);
    if (key === '' || text === '') continue;
    traits.push({ key, value: text.slice(0, NFT_TEXT_CAPS.traitValue) });
  }
  return traits;
}

const SPAM_PATTERNS: RegExp[] = [
  /https?:\/\//i,
  /\bwww\./i,
  /\b[a-z0-9-]+\.(com|io|xyz|net|org|app|site|online|claim|gift)\b/i,
  /\b(claim|visit|redeem|airdrop|free mint|mint now|you won|winner|reward|bonus|voucher|giveaway)\b/i,
];

/**
 * Spam heuristic for airdropped scam NFTs: a URL or a claim/visit
 * lure in the name, collection or description, or no image and no
 * collection at all. Suspected items are hidden behind a toggle,
 * never deleted and never linked.
 */
export function isSuspectedSpamNft(item: {
  name: string;
  collectionName: string;
  description: string;
  imageUrl: string | null;
}): boolean {
  const haystack = `${item.name} ${item.collectionName} ${item.description}`;
  if (SPAM_PATTERNS.some((pattern) => pattern.test(haystack))) return true;
  return item.imageUrl === null && item.collectionName.trim() === '';
}
