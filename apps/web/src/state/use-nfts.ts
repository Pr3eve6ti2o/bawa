// NFT panel state (Batch 6, DECISIONS §104). Fetch runs only when
// the NFTs tab is open (the panel mounts then), never on dashboard
// load. State machine:
// - loading: skeleton, never preview (no fake-holdings flash);
// - real: any on-chain item found — preview never mixes in;
// - preview: only after a lookup found none, was unavailable, or
//   failed, always labelled with the honest reason and the chains
//   that could not be checked;
// - stale real cache beats an error (last-checked stamp shown).
// Wallet switch or lock changes the cache key, aborts the in-flight
// lookup and resets to loading synchronously — the previous
// wallet's items can never render for the new one. A refresh keeps
// the current grid until the new result lands, then swaps whole.
import { useCallback, useEffect, useRef, useState } from 'react';
import {
  lookupNfts,
  type NftLookupAddresses,
  type NftLookupResult,
} from '../wallet/nfts/index';

export const NFT_CACHE_KEY = 'bawa:nfts-cache:v1';
export const NFT_CACHE_TTL_MS = 10 * 60 * 1000;
const NFT_CACHE_MAX_BYTES = 512 * 1024;

export type NftPreviewReason = 'empty' | 'unavailable' | 'error';

export type NftPanelState =
  | { kind: 'loading' }
  | { kind: 'real'; result: NftLookupResult; stale: boolean }
  | {
      kind: 'preview';
      reason: NftPreviewReason;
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
    return { kind: 'preview', reason: 'error', result };
  }
  if (result.checkedChains.length === 0) {
    return { kind: 'preview', reason: 'unavailable', result };
  }
  if (result.unavailableSources.length > 0) {
    // Some chains checked empty, another source not configured:
    // "none held" is only true for the checked chains.
    return { kind: 'preview', reason: 'unavailable', result };
  }
  return { kind: 'preview', reason: 'empty', result };
}

export function nftCacheKeyFor(addresses: NftLookupAddresses): string {
  return `${addresses.evmAddress ?? ''}|${addresses.tonAddress ?? ''}|${addresses.solanaAddress ?? ''}`;
}

interface NftCacheEntry {
  key: string;
  fetchedAt: number;
  result: NftLookupResult;
}

export function readNftCache(
  storage: Pick<Storage, 'getItem'> | null,
  key: string,
): NftCacheEntry | null {
  if (storage === null || key === '||') return null;
  try {
    const raw = storage.getItem(NFT_CACHE_KEY);
    if (raw === null) return null;
    const parsed = JSON.parse(raw) as Partial<NftCacheEntry>;
    if (
      parsed.key !== key ||
      typeof parsed.fetchedAt !== 'number' ||
      typeof parsed.result !== 'object' ||
      parsed.result === null ||
      !Array.isArray(parsed.result.items)
    ) {
      return null;
    }
    return parsed as NftCacheEntry;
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
          // Stale real grid while revalidating — never a preview flash.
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
