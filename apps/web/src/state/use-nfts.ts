// NFT panel state (Batch 6, DECISIONS §104; display §123). Fetch
// runs only when the NFTs tab is open (the panel mounts then),
// never on dashboard load. State machine:
// - loading: skeleton (no display flash before owned is known);
// - real: any owned on-chain item found — display items are
//   replaced outright and never mix in;
// - none: lookup found none, was unavailable, or failed, with the
//   honest reason and the chains that could not be checked; the
//   panel then shows display items from the watch address;
// - stale real cache beats an error (last-checked stamp shown).
// Wallet switch or lock changes the cache key, aborts the in-flight
// lookup and resets to loading synchronously — the previous
// wallet's items can never render for the new one. A refresh keeps
// the current grid until the new result lands, then swaps whole.
import { useCallback, useEffect, useRef, useState } from 'react';
import {
  lookupDisplayNfts,
  lookupNfts,
  type DisplayWatch,
  type NftLookupAddresses,
  type NftLookupResult,
} from '../wallet/nfts/index';
import { safeNftImageUrl } from '../wallet/nfts/image-url';
import { isSafeHttpsUrl } from '../wallet/guards';
import type { NftItem } from '../wallet/nfts/types';

export const NFT_CACHE_KEY = 'bawa:nfts-cache:v1';
export const NFT_CACHE_TTL_MS = 10 * 60 * 1000;
const NFT_CACHE_MAX_BYTES = 512 * 1024;

export type NftNoneReason = 'empty' | 'unavailable' | 'error';

export type NftPanelState =
  | { kind: 'loading' }
  | { kind: 'real'; result: NftLookupResult; stale: boolean }
  | {
      kind: 'none';
      reason: NftNoneReason;
      result: NftLookupResult | null;
    };

/** Pure decision: a settled lookup → panel state. */
export function decideNftPanelState(
  result: NftLookupResult,
): NftPanelState {
  if (result.items.length > 0) {
    return { kind: 'real', result, stale: false };
  }
  if (result.failedSources.length > 0) {
    return { kind: 'none', reason: 'error', result };
  }
  if (result.checkedChains.length === 0) {
    return { kind: 'none', reason: 'unavailable', result };
  }
  if (result.unavailableSources.length > 0) {
    // Some chains checked empty, another source not configured:
    // "none held" is only true for the checked chains.
    return { kind: 'none', reason: 'unavailable', result };
  }
  return { kind: 'none', reason: 'empty', result };
}

export function nftCacheKeyFor(addresses: NftLookupAddresses): string {
  const extra = addresses.extraAddresses ?? {};
  return `${addresses.evmAddress ?? ''}|${addresses.tonAddress ?? ''}|${addresses.solanaAddress ?? ''}|${extra.tezos ?? ''}|${extra.hedera ?? ''}|${extra.xrp ?? ''}|${extra.aptos ?? ''}|${extra.near ?? ''}`;
}

interface NftCacheEntry {
  key: string;
  fetchedAt: number;
  result: NftLookupResult;
}

const NFT_STANDARDS: readonly string[] = [
  'erc721', 'erc1155', 'ton', 'metaplex', 'fa2', 'hts',
  'xls20', 'aptos', 'nep171',
];

function isBoundedString(value: unknown, max: number): value is string {
  return typeof value === 'string' && value.length <= max;
}

function isNullableBoundedString(
  value: unknown,
  max: number,
): value is string | null {
  return value === null || isBoundedString(value, max);
}

function isPlausibleStamp(value: unknown): value is number {
  return (
    typeof value === 'number' &&
    Number.isFinite(value) &&
    value > 0 &&
    value <= Date.now() + 60_000
  );
}

function isCachedNftItem(value: unknown): value is NftItem {
  if (value === null || typeof value !== 'object' || Array.isArray(value)) {
    return false;
  }
  const item = value as Partial<NftItem>;
  return (
    isBoundedString(item.id, 256) &&
    item.id !== '' &&
    (item.provenance === 'onchain' || item.provenance === 'display') &&
    isBoundedString(item.chain, 32) &&
    isBoundedString(item.chainLabel, 64) &&
    isBoundedString(item.networkId, 128) &&
    typeof item.standard === 'string' &&
    NFT_STANDARDS.includes(item.standard) &&
    isNullableBoundedString(item.contractAddress, 256) &&
    isNullableBoundedString(item.tokenId, 256) &&
    typeof item.amount === 'string' &&
    /^\d{1,100}$/.test(item.amount) &&
    isBoundedString(item.name, 500) &&
    isBoundedString(item.collectionName, 500) &&
    isBoundedString(item.description, 2000) &&
    isNullableBoundedString(item.imageUrl, 2048) &&
    (item.imageFallbackUrl === undefined ||
      isNullableBoundedString(item.imageFallbackUrl, 2048)) &&
    Array.isArray(item.traits) &&
    item.traits.length <= 64 &&
    item.traits.every(
      (trait) =>
        trait !== null &&
        typeof trait === 'object' &&
        isBoundedString(trait.key, 200) &&
        isBoundedString(trait.value, 500),
    ) &&
    isNullableBoundedString(item.explorerUrl, 2048) &&
    typeof item.suspectedSpam === 'boolean' &&
    (item.providerTrust === undefined ||
      item.providerTrust === 'whitelist' ||
      item.providerTrust === 'none' ||
      item.providerTrust === 'graylist' ||
      item.providerTrust === 'blacklist') &&
    isBoundedString(item.source, 128) &&
    isPlausibleStamp(item.fetchedAt)
  );
}

function isBoundedStringList(value: unknown): value is string[] {
  return (
    Array.isArray(value) &&
    value.length <= 200 &&
    value.every((entry) => isBoundedString(entry, 200))
  );
}

export function readNftCache(
  storage: Pick<Storage, 'getItem'> | null,
  key: string,
): NftCacheEntry | null {
  if (storage === null || key === '||') return null;
  try {
    const raw = storage.getItem(NFT_CACHE_KEY);
    if (raw === null) return null;
    // Iter45: writes cap at NFT_CACHE_MAX_BYTES; reads took
    // any size, any fetchedAt (a future stamp stayed fresh
    // for ever and suppressed revalidation) and unvalidated
    // items whose imageUrl bypassed fetch-time safety
    // processing. Drop the cache on any doubt.
    if (raw.length > NFT_CACHE_MAX_BYTES) return null;
    const parsed = JSON.parse(raw) as Partial<NftCacheEntry>;
    if (
      parsed.key !== key ||
      !isPlausibleStamp(parsed.fetchedAt) ||
      typeof parsed.result !== 'object' ||
      parsed.result === null ||
      !Array.isArray(parsed.result.items) ||
      parsed.result.items.length > 2000 ||
      !parsed.result.items.every(isCachedNftItem) ||
      !isBoundedStringList(parsed.result.checkedChains) ||
      !isBoundedStringList(parsed.result.uncheckedChains) ||
      !isBoundedStringList(parsed.result.failedSources) ||
      !isBoundedStringList(parsed.result.unavailableSources) ||
      typeof parsed.result.truncated !== 'boolean' ||
      !isPlausibleStamp(parsed.result.fetchedAt)
    ) {
      return null;
    }
    const entry = parsed as NftCacheEntry;
    // Reprocess image URLs through the same safety gate the
    // fetch path uses; a stored URL is never trusted as-is.
    for (const item of entry.result.items) {
      item.imageUrl = safeNftImageUrl(item.imageUrl);
      if (item.imageFallbackUrl !== undefined) {
        item.imageFallbackUrl = safeNftImageUrl(item.imageFallbackUrl);
      }
      // Iter53: prefix-only https let a crafted cache keep a
      // credential-spoofed explorer href; parse and require
      // https with no credentials or unsafe characters.
      if (item.explorerUrl !== null && !isSafeHttpsUrl(item.explorerUrl)) {
        item.explorerUrl = null;
      }
    }
    return entry;
  } catch {
    return null;
  }
}

export function writeNftCache(
  storage: Pick<Storage, 'setItem'> | null,
  key: string,
  result: NftLookupResult,
): void {
  if (storage === null || key === '||') return;
  try {
    const raw = JSON.stringify({ key, fetchedAt: result.fetchedAt, result });
    if (raw.length > NFT_CACHE_MAX_BYTES) return;
    storage.setItem(NFT_CACHE_KEY, raw);
  } catch {
    // Quota or private mode: cache is best-effort only.
  }
}

function browserStorage(): Storage | null {
  try {
    return window.localStorage;
  } catch {
    return null;
  }
}

export function useNfts(
  addresses: NftLookupAddresses,
  enabled: boolean,
): {
  state: NftPanelState;
  refresh: () => void;
  refreshing: boolean;
} {
  const key = enabled ? nftCacheKeyFor(addresses) : 'disabled';
  const [entry, setEntry] = useState<{ key: string; state: NftPanelState }>({
    key: '',
    state: { kind: 'loading' },
  });
  const [refreshing, setRefreshing] = useState(false);
  const abortRef = useRef<AbortController | null>(null);
  const addressesRef = useRef(addresses);
  addressesRef.current = addresses;

  const run = useCallback(
    async (force: boolean): Promise<void> => {
      if (!enabled) return;
      const currentKey = nftCacheKeyFor(addressesRef.current);
      const cached = readNftCache(browserStorage(), currentKey);
      if (!force && cached !== null) {
        const age = Date.now() - cached.fetchedAt;
        if (age < NFT_CACHE_TTL_MS) {
          const decided = decideNftPanelState(cached.result);
          setEntry({ key: currentKey, state: decided });
          return;
        }
        if (cached.result.items.length > 0) {
          // Stale real grid while revalidating — never a display flash.
          setEntry({
            key: currentKey,
            state: { kind: 'real', result: cached.result, stale: true },
          });
        }
      }
      abortRef.current?.abort();
      const controller = new AbortController();
      abortRef.current = controller;
      setRefreshing(true);
      try {
        const result = await lookupNfts(addressesRef.current, {
          signal: controller.signal,
        });
        if (controller.signal.aborted) return;
        // A total failure with a stale real cache keeps the stale
        // grid (honest last-checked stamp), never an empty claim.
        if (
          result.items.length === 0 &&
          result.checkedChains.length === 0 &&
          cached !== null &&
          cached.result.items.length > 0
        ) {
          setEntry({
            key: currentKey,
            state: { kind: 'real', result: cached.result, stale: true },
          });
          return;
        }
        writeNftCache(browserStorage(), currentKey, result);
        setEntry({ key: currentKey, state: decideNftPanelState(result) });
      } finally {
        if (!controller.signal.aborted) setRefreshing(false);
      }
    },
    [enabled],
  );

  useEffect(() => {
    if (!enabled) {
      abortRef.current?.abort();
      return;
    }
    void run(false);
    return () => abortRef.current?.abort();
    // Re-run when the wallet identity (addresses) changes.
  }, [enabled, key]);

  const refresh = useCallback(() => {
    void run(true);
  }, [run]);

  // Synchronous isolation: a state recorded for another wallet key
  // renders as loading, never as that wallet's items.
  const state: NftPanelState =
    enabled && entry.key === key ? entry.state : { kind: 'loading' };

  return { state, refresh, refreshing };
}

export type DisplayNftState =
  | { kind: 'loading' }
  | { kind: 'ready'; result: NftLookupResult }
  | { kind: 'error'; reason: string };

/**
 * Display-item fetch for the watch address. Runs only while the
 * panel is showing the display section (owned lookup found none,
 * or owned lookup is not available); aborting on watch change or
 * unmount so a previous watch address's items never render.
 */
export function useDisplayNfts(
  watch: DisplayWatch,
  enabled: boolean,
): { state: DisplayNftState; refresh: () => void } {
  const key = enabled ? `${watch.kind}:${watch.address}` : 'disabled';
  const [entry, setEntry] = useState<{
    key: string;
    state: DisplayNftState;
  }>({ key: '', state: { kind: 'loading' } });
  const abortRef = useRef<AbortController | null>(null);
  const watchRef = useRef(watch);
  watchRef.current = watch;

  const run = useCallback(async (): Promise<void> => {
    if (!enabled) return;
    const current = watchRef.current;
    const currentKey = `${current.kind}:${current.address}`;
    abortRef.current?.abort();
    const controller = new AbortController();
    abortRef.current = controller;
    try {
      const result = await lookupDisplayNfts(current, {
        signal: controller.signal,
      });
      if (controller.signal.aborted) return;
      if (
        result.items.length === 0 &&
        result.checkedChains.length === 0 &&
        (result.failedSources.length > 0 ||
          result.unavailableSources.length > 0)
      ) {
        setEntry({
          key: currentKey,
          state: {
            kind: 'error',
            reason: [...result.failedSources, ...result.unavailableSources]
              .join(' '),
          },
        });
        return;
      }
      setEntry({ key: currentKey, state: { kind: 'ready', result } });
    } catch {
      if (!controller.signal.aborted) {
        setEntry({
          key: currentKey,
          state: {
            kind: 'error',
            reason: 'Display NFT lookup failed — try again shortly.',
          },
        });
      }
    }
  }, [enabled]);

  useEffect(() => {
    if (!enabled) {
      abortRef.current?.abort();
      return;
    }
    void run();
    return () => abortRef.current?.abort();
  }, [enabled, key, run]);

  const refresh = useCallback(() => {
    void run();
  }, [run]);

  const state: DisplayNftState =
    enabled && entry.key === key ? entry.state : { kind: 'loading' };
  return { state, refresh };
}
