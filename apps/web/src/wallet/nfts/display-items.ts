// Display NFTs from a public watch address (enable-all Batch 3,
// 2026-12-13, DECISIONS §123). Replaces the bundled preview
// placeholders: when the wallet itself holds no NFT, the section
// shows real on-chain items held by a watch address, every card
// labelled "You do not hold this NFT", each removable, the whole
// section removable and restorable, and the watch address
// changeable. Owned real NFTs replace display items outright —
// they never mix, and display items never enter totals, counts,
// search or activity (those surfaces never read this model).
//
// Default watch address: a public TON wallet labelled on its
// explorer, chosen because TonAPI is keyless and its previews are
// pinned (probed first-hand 2026-12-13: 100/100 first-page items
// with cache.tonapi.io previews, majority whitelist trust, no
// blacklist in the first page). The EVM candidate from the research
// lane (vitalik.eth) was probed the same day and rejected as the
// default: its first Ankr page is mostly spam/airdrop junk with
// offensive names and only 29/50 images. It remains enterable as a
// custom EVM watch address. The default is display-only, labelled
// on every card, and removable — that labelling is what makes
// shipping a public address acceptable.
import type { NftItem } from './types';

export type DisplayWatchKind = 'evm' | 'ton';

export interface DisplayWatch {
  kind: DisplayWatchKind;
  address: string;
}

export const DEFAULT_DISPLAY_WATCH: DisplayWatch = {
  kind: 'ton',
  address: 'UQDYzZmfsrGzhObKJUw4gzdeIxEai3jAFbiGKGwxvxHinf4K',
};

export const NFT_DISPLAY_PREFS_KEY = 'bawa:nft-display:v1';

export interface NftDisplayPrefs {
  watch: DisplayWatch;
  /** Item ids the user removed from display (persisted). */
  removedIds: string[];
  /** Whole display section removed by the user. */
  hidden: boolean;
}

export const DEFAULT_DISPLAY_PREFS: NftDisplayPrefs = {
  watch: DEFAULT_DISPLAY_WATCH,
  removedIds: [],
  hidden: false,
};

const EVM_ADDRESS = /^0x[0-9a-fA-F]{40}$/;
// User-friendly TON address: 48 chars, base64url, UQ/EQ prefix.
const TON_ADDRESS = /^[UE]Q[A-Za-z0-9_-]{46}$/;

/** Parse a user-entered watch address. Null = not EVM or TON. */
export function parseDisplayWatch(raw: string): DisplayWatch | null {
  const value = raw.trim();
  if (EVM_ADDRESS.test(value)) return { kind: 'evm', address: value };
  if (TON_ADDRESS.test(value)) return { kind: 'ton', address: value };
  return null;
}

export function shortWatchAddress(address: string): string {
  return address.length > 14
    ? `${address.slice(0, 6)}…${address.slice(-4)}`
    : address;
}

/** Re-tag lookup items as display items (never holdings). */
export function toDisplayItems(items: readonly NftItem[]): NftItem[] {
  return items.map((item) => ({
    ...item,
    id: `display:${item.id}`,
    provenance: 'display' as const,
  }));
}

/**
 * Display ordering: provider-whitelisted first, suspected spam
 * last, artwork and a named collection preferred, then
 * round-robin across collections so one
 * huge collection cannot fill the first screen. Stable within a
 * collection. Pure; the grid caps the initial render separately.
 */
export function sortDisplayItems(items: readonly NftItem[]): NftItem[] {
  const trustRank = (item: NftItem): number =>
    item.providerTrust === 'whitelist'
      ? 0
      : item.providerTrust === 'graylist'
        ? 6
        : item.providerTrust === 'blacklist'
          ? 8
          : 3;
  const rank = (item: NftItem): number =>
    (item.suspectedSpam ? 16 : 0) +
    trustRank(item) +
    (item.imageUrl === null ? 2 : 0) +
    (item.collectionName.trim() === '' ? 1 : 0);
  const sorted = [...items].sort((a, b) => rank(a) - rank(b));
  const byCollection = new Map<string, NftItem[]>();
  for (const item of sorted) {
    const key = item.collectionName.trim().toLowerCase() || item.id;
    const bucket = byCollection.get(key);
    if (bucket === undefined) byCollection.set(key, [item]);
    else bucket.push(item);
  }
  const buckets = [...byCollection.values()];
  const out: NftItem[] = [];
  let round = 0;
  while (out.length < sorted.length) {
    for (const bucket of buckets) {
      const item = bucket[round];
      if (item !== undefined) out.push(item);
    }
    round += 1;
  }
  return out;
}

const MAX_REMOVED_IDS = 1_000;

function sanitiseRemovedIds(value: unknown): string[] {
  if (!Array.isArray(value)) return [];
  const seen = new Set<string>();
  const out: string[] = [];
  for (const id of value.slice(0, 10_000)) {
    if (typeof id !== 'string' || id === '' || id.length > 512) continue;
    if (seen.has(id)) continue;
    seen.add(id);
    out.push(id);
    if (out.length >= MAX_REMOVED_IDS) break;
  }
  return out;
}

export function readDisplayPrefs(
  storage: Pick<Storage, 'getItem'> | null,
): NftDisplayPrefs {
  if (storage === null) return DEFAULT_DISPLAY_PREFS;
  try {
    const raw = storage.getItem(NFT_DISPLAY_PREFS_KEY);
    if (raw === null || raw.length > 1_000_000) return DEFAULT_DISPLAY_PREFS;
    const parsed = JSON.parse(raw) as Partial<NftDisplayPrefs>;
    const watch =
      parsed.watch !== undefined &&
      typeof parsed.watch.address === 'string'
        ? parseDisplayWatch(parsed.watch.address)
        : null;
    return {
      watch: watch ?? DEFAULT_DISPLAY_WATCH,
      // Iter46: removedIds was unbounded in count, length and
      // duplicates; the grid Sets it, renders its count and
      // re-persists it whole on every toggle.
      removedIds: sanitiseRemovedIds(parsed.removedIds),
      hidden: parsed.hidden === true,
    };
  } catch {
    return DEFAULT_DISPLAY_PREFS;
  }
}

export function writeDisplayPrefs(
  storage: Pick<Storage, 'setItem'> | null,
  prefs: NftDisplayPrefs,
): void {
  if (storage === null) return;
  try {
    storage.setItem(
      NFT_DISPLAY_PREFS_KEY,
      JSON.stringify({ ...prefs, removedIds: sanitiseRemovedIds(prefs.removedIds) }),
    );
  } catch {
    // Quota or private mode: prefs are best-effort only.
  }
}
