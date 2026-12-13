// NFT grid / card / detail / panel (Batch 6, DECISIONS §104;
// display remake enable-all Batch 3, §123). Marketplace tile
// pattern (OpenSea-style, pattern only — no branding, no trading
// actions): square 1:1 artwork bleeding to the card edge, hairline
// border, small radius, caption band under the image with
// collection then name, chain chip on the artwork, quantity chip
// when > 1. Two columns on mobile, auto-fill on desktop. No floor
// price or fiat value is ever shown (no sourced feed).
//
// Provenance drives honesty: owned items render plain; display
// items (real NFTs held by a public watch address) carry "You do
// not hold this NFT" on every card and in the detail, a remove
// control per item, and no Send/List actions. Owned real items
// replace display items outright. Metadata is text only, never
// linkified; artwork loads only from pinned origins
// (wallet/nfts/image-url.ts) through <img> with no-referrer and
// lazy loading, placeholder tile otherwise. Suspected spam is
// hidden behind a toggle.
//
// Batch B (16h programme, DECISIONS §130; marketplace lane):
// artwork is a state machine (loading → loaded | one alternate-
// source retry → designed placeholder) in a fixed 1:1 box, so
// load/error never shifts the grid and a blocked preview (live:
// ERR_BLOCKED_BY_ORB on cache.tonapi.io) no longer reads as a
// blank white tile. The remove cross is a 32px scrim disc anchored
// 8px inside the image box with a 44px hit area; skeletons share
// the final card geometry including the caption band.
import { useEffect, useState, type ReactNode } from 'react';
import { Button } from '../ui/components/button';
import { StatusChip } from '../ui/components/patterns';
import { useWallet } from '../state/wallet-context';
import {
  useDisplayNfts,
  useNfts,
  type NftPanelState,
} from '../state/use-nfts';
import {
  parseDisplayWatch,
  readDisplayPrefs,
  shortWatchAddress,
  writeDisplayPrefs,
  type NftDisplayPrefs,
} from '../wallet/nfts/display-items';
import type { NftItem, NftLookupResult } from '../wallet/nfts/types';

export const NFT_GRID_INITIAL_CAP = 24;

const GRID_CLASS =
  'grid grid-cols-2 gap-3 min-[640px]:grid-cols-[repeat(auto-fill,minmax(200px,1fr))] md:gap-4';

/** Desaturated placeholder tints; same item, same tint every render. */
const PLACEHOLDER_TINTS = [
  '#EFE9DC',
  '#E8EDE6',
  '#E9EAF0',
  '#F0E9E4',
  '#E6EDEA',
  '#EFE8EE',
] as const;

function placeholderTint(item: NftItem): string {
  const key = `${item.collectionName}|${item.name}|${item.id}`;
  let hash = 0;
  for (let index = 0; index < key.length; index += 1) {
    hash = (hash * 31 + key.charCodeAt(index)) >>> 0;
  }
  return PLACEHOLDER_TINTS[hash % PLACEHOLDER_TINTS.length] ?? '#EFE9DC';
}

function placeholderInitials(item: NftItem): string {
  const source = (item.collectionName || item.name).trim();
  const words = source.split(/\s+/).filter((word) => /[\p{L}\p{N}]/u.test(word));
  const initials = words
    .slice(0, 2)
    .map((word) => word.charAt(0).toUpperCase())
    .join('');
  return initials === '' ? '?' : initials;
}

function NftPlaceholder({ item, contain = false }: { item: NftItem; contain?: boolean }): ReactNode {
  return (
    <div
      aria-hidden="true"
      data-nft-placeholder=""
      style={{ backgroundColor: placeholderTint(item) }}
      className={
        contain
          ? 'flex aspect-square w-full flex-col items-center justify-center gap-1.5'
          : 'absolute inset-0 flex flex-col items-center justify-center gap-1.5'
      }
    >
      <span className="text-xl font-semibold text-muted-foreground">
        {placeholderInitials(item)}
      </span>
      <svg
        width="20"
        height="20"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.8"
        strokeLinecap="round"
        className="text-muted-foreground"
      >
        <rect x="3" y="5" width="18" height="14" rx="2" />
        <circle cx="9" cy="10" r="1.6" />
        <path d="m5 17 4.5-4.5 3 3L16 12l3 3" />
        <path d="m4 4 16 16" />
      </svg>
    </div>
  );
}

/**
 * Artwork state machine: loading (neutral surface, fade in) →
 * loaded, or on error one alternate-source retry, then the
 * designed placeholder. Exactly one state, same box throughout;
 * the <img> is swapped out on failure so alt text and the
 * broken-image glyph never show.
 */
function NftArtwork({
  item,
  contain = false,
}: {
  item: NftItem;
  contain?: boolean;
}): ReactNode {
  const sources = [item.imageUrl, item.imageFallbackUrl ?? null].filter(
    (url, index, all): url is string =>
      url !== null && all.indexOf(url) === index,
  );
  const sourceKey = sources.join('|');
  const [attempt, setAttempt] = useState(0);
  const [loaded, setLoaded] = useState(false);
  useEffect(() => {
    setAttempt(0);
    setLoaded(false);
  }, [sourceKey]);
  const src = sources[attempt] ?? null;
  if (src === null) {
    return (
      <>
        <NftPlaceholder item={item} contain={contain} />
        {contain ? (
          <p className="px-3 py-2 text-center text-sm text-muted-foreground">
            Artwork could not be loaded.
          </p>
        ) : null}
      </>
    );
  }
  return (
    <img
      key={src}
      ref={(node) => {
        // Cached art can complete before onLoad attaches; never
        // leave a loaded image invisible.
        if (node !== null && node.complete && node.naturalWidth > 0) {
          setLoaded(true);
        }
      }}
      src={src}
      alt={item.name}
      loading="lazy"
      decoding="async"
      referrerPolicy="no-referrer"
      onLoad={() => setLoaded(true)}
      onError={() => {
        setLoaded(false);
        setAttempt((current) => current + 1);
      }}
      className={
        contain
          ? `bawa-nft-art mx-auto max-h-[60vh] w-full object-contain ${loaded ? 'opacity-100' : 'opacity-0'}`
          : `bawa-nft-art absolute inset-0 h-full w-full object-cover group-hover:scale-[1.03] motion-reduce:group-hover:scale-100 ${loaded ? 'opacity-100' : 'opacity-0'}`
      }
    />
  );
}

export function NftCard({
  item,
  selected,
  onSelect,
  onRemove,
}: {
  item: NftItem;
  selected: boolean;
  onSelect: (item: NftItem) => void;
  /** Display items only: remove from display (never on-chain). */
  onRemove?: (item: NftItem) => void;
}): ReactNode {
  const display = item.provenance === 'display';
  return (
    <article className="bawa-nft-card group relative w-full max-w-[240px] overflow-hidden rounded-xl border border-border bg-paper hover:-translate-y-0.5 hover:border-ink/50 motion-reduce:hover:translate-y-0">
      {/* Image box: every overlay anchors here, never to the card
          or caption. Neutral surface + inset ring so white or
          transparent artwork still reads as a tile. */}
      <div
        data-nft-image-box=""
        className="relative aspect-square w-full overflow-hidden border-b border-border/20" style={{ backgroundColor: '#EFE9DC' }}
      >
        <NftArtwork item={item} />
        <span className="absolute top-2 left-2 max-w-[55%] truncate rounded-full border border-paper/40 bg-ink/80 px-2 py-0.5 text-[11px] font-semibold text-white">
          {item.chainLabel}
        </span>
        {item.suspectedSpam ? (
          <span className="absolute bottom-2 left-2 rounded-full border border-ink bg-paper px-2 py-0.5 text-[11px] font-semibold text-ink">
            Suspected spam
          </span>
        ) : null}
        {item.amount !== '1' ? (
          <span className="absolute right-2 bottom-2 rounded-full border border-paper/40 bg-ink/80 px-2 py-0.5 text-[11px] font-semibold text-white tabular-nums">
            ×{item.amount}
          </span>
        ) : null}
        {display && onRemove !== undefined ? (
          <button
            type="button"
            onClick={() => onRemove(item)}
            aria-label={`Remove ${item.name} from display`}
            title="Remove from display"
            className="absolute top-2 right-2 z-10 grid size-8 place-items-center rounded-full border border-paper/40 bg-ink/80 text-white shadow-sm after:absolute after:-inset-1.5 after:content-[''] hover:bg-ink/90 focus-visible:outline-2 focus-visible:outline-offset-2 active:scale-[0.96] motion-reduce:active:scale-100"
          >
            <svg
              aria-hidden="true"
              width="16"
              height="16"
              viewBox="0 0 16 16"
              fill="none"
              stroke="currentColor"
              strokeWidth="2"
              strokeLinecap="round"
            >
              <path d="m4 4 8 8M12 4l-8 8" />
            </svg>
          </button>
        ) : null}
      </div>
      <div className="space-y-0.5 px-3 py-2.5">
        <span className="block h-4 truncate text-xs leading-4 text-muted-foreground">
          {item.collectionName !== '' &&
          item.collectionName !== item.chainLabel
            ? item.collectionName
            : item.chainLabel}
        </span>
        <span className="block h-5 truncate text-sm leading-5 font-medium text-ink">
          {item.name}
        </span>
        {display ? (
          <span className="block h-4 truncate text-xs leading-4 font-semibold whitespace-nowrap text-link">
            You do not hold this NFT
          </span>
        ) : null}
      </div>
      {/* Whole-card detail target; the remove cross sits above it
          as a sibling control, never nested in this button. */}
      <button
        type="button"
        onClick={() => onSelect(item)}
        aria-expanded={selected}
        aria-label={
          display
            ? `${item.name}, ${item.collectionName || item.chainLabel}, display only. You do not hold this NFT.`
            : `${item.name}, ${item.collectionName || item.chainLabel}`
        }
        className="absolute inset-0 z-[1] rounded-xl focus-visible:shadow-[inset_0_0_0_2px_var(--bawa-ink)] focus-visible:outline-none"
      >
        <span className="sr-only">{item.name}</span>
      </button>
    </article>
  );
}

export function NftDetail({
  item,
  onClose,
  onRemove,
  watchAddress,
}: {
  item: NftItem;
  onClose: () => void;
  onRemove?: (item: NftItem) => void;
  /** Display items: the watch address holding the item. */
  watchAddress?: string;
}): ReactNode {
  const display = item.provenance === 'display';
  return (
    <section
      aria-label={item.name}
      className="bawa-detail-in rounded-flat-lg border border-border bg-paper p-4"
    >
      <div className="flex flex-wrap items-start gap-4">
        <div className="w-full max-w-64 shrink-0 overflow-hidden rounded-xl border border-border" style={{ backgroundColor: '#EFE9DC' }}>
          <NftArtwork item={item} contain />
        </div>
        <div className="min-w-56 flex-1 space-y-2">
          <div className="flex flex-wrap items-center gap-2">
            <h3 className="text-base font-semibold text-ink">{item.name}</h3>
            {item.suspectedSpam ? (
              <StatusChip tone="warning">Suspected spam</StatusChip>
            ) : null}
          </div>
          <p className="text-sm text-muted-foreground">
            {item.collectionName === '' ||
            item.collectionName === item.chainLabel
              ? item.chainLabel
              : `${item.collectionName} · ${item.chainLabel}`}
          </p>
          {display ? (
            <p
              role="note"
              className="rounded-flat-sm border border-ink bg-sun px-3 py-2 text-sm font-semibold text-ink"
            >
              You do not hold this NFT. It is shown from the watch
              address for display only.
            </p>
          ) : null}
          {item.description !== '' ? (
            <p className="text-sm leading-5 text-ink">{item.description}</p>
          ) : null}
          <dl className="space-y-1 text-sm">
            {item.tokenId !== null ? (
              <div className="flex gap-2">
                <dt className="text-muted-foreground">Token</dt>
                <dd className="break-all text-ink tabular-nums">
                  {item.tokenId}
                </dd>
              </div>
            ) : null}
            <div className="flex gap-2">
              <dt className="text-muted-foreground">Chain</dt>
              <dd className="text-ink">{item.chainLabel}</dd>
            </div>
            {item.contractAddress !== null ? (
              <div className="flex gap-2">
                <dt className="shrink-0 text-muted-foreground">Contract</dt>
                <dd className="break-all text-ink">
                  {item.contractAddress}
                </dd>
              </div>
            ) : null}
            {display && watchAddress !== undefined ? (
              <div className="flex gap-2">
                <dt className="shrink-0 text-muted-foreground">
                  Watch address
                </dt>
                <dd className="break-all text-ink">{watchAddress}</dd>
              </div>
            ) : null}
            {item.amount !== '1' ? (
              <div className="flex gap-2">
                <dt className="text-muted-foreground">Quantity</dt>
                <dd className="text-ink tabular-nums">×{item.amount}</dd>
              </div>
            ) : null}
          </dl>
          {item.traits.length > 0 ? (
            <dl className="grid grid-cols-2 gap-2 sm:grid-cols-3">
              {item.traits.slice(0, 12).map((trait) => (
                <div
                  key={`${trait.key}:${trait.value}`}
                  className="rounded-flat-sm border border-border p-2"
                >
                  <dt className="truncate text-sm font-semibold text-muted-foreground">
                    {trait.key}
                  </dt>
                  <dd className="truncate text-sm text-ink">{trait.value}</dd>
                </div>
              ))}
            </dl>
          ) : null}
          {item.suspectedSpam ? (
            <p className="text-sm leading-5 text-ink">
              Anyone can send an NFT to a public address. Never follow
              links in names or descriptions.
            </p>
          ) : null}
          <div className="flex flex-wrap gap-2 pt-1">
            {item.explorerUrl !== null ? (
              <Button type="button" variant="secondary" size="sm" asChild>
                <a
                  href={item.explorerUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                >
                  View on explorer
                </a>
              </Button>
            ) : null}
            {display && onRemove !== undefined ? (
              <Button
                type="button"
                variant="secondary"
                size="sm"
                onClick={() => onRemove(item)}
              >
                Remove from display
              </Button>
            ) : null}
            <Button type="button" variant="ghost" size="sm" onClick={onClose}>
              Close
            </Button>
          </div>
        </div>
      </div>
    </section>
  );
}

export function NftGrid({
  items,
  onRemove,
  watchAddress,
}: {
  items: readonly NftItem[];
  onRemove?: (item: NftItem) => void;
  watchAddress?: string;
}): ReactNode {
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [showHidden, setShowHidden] = useState(false);
  const [cap, setCap] = useState(NFT_GRID_INITIAL_CAP);
  const nonSpam = items.filter((item) => !item.suspectedSpam);
  const hiddenCount = items.length - nonSpam.length;
  const pool = showHidden ? items : nonSpam;
  const visible = pool.slice(0, cap);
  const selected = pool.find((item) => item.id === selectedId) ?? null;
  return (
    <div className="space-y-3">
      {visible.length > 0 ? (
        <div className={GRID_CLASS}>
          {visible.map((item) => (
            <NftCard
              key={item.id}
              item={item}
              selected={selectedId === item.id}
              onSelect={(next) =>
                setSelectedId((current) =>
                  current === next.id ? null : next.id,
                )
              }
              onRemove={onRemove}
            />
          ))}
        </div>
      ) : (
        <p className="text-sm text-muted-foreground">
          All found NFTs look like spam — hidden.
        </p>
      )}
      {selected !== null ? (
        <NftDetail
          item={selected}
          onClose={() => setSelectedId(null)}
          onRemove={onRemove}
          watchAddress={watchAddress}
        />
      ) : null}
      <div className="flex flex-wrap gap-2">
        {pool.length > cap ? (
          <Button
            type="button"
            variant="ghost"
            size="sm"
            onClick={() => setCap((current) => current + NFT_GRID_INITIAL_CAP)}
          >
            {`Show more (${pool.length - cap} more)`}
          </Button>
        ) : null}
        {hiddenCount > 0 ? (
          <Button
            type="button"
            variant="ghost"
            size="sm"
            aria-pressed={showHidden}
            onClick={() => setShowHidden((current) => !current)}
          >
            {showHidden
              ? 'Hide suspected spam'
              : `Show hidden (${hiddenCount})`}
          </Button>
        ) : null}
      </div>
    </div>
  );
}

/** Loading skeleton sharing the final card geometry exactly:
    1:1 image box + caption band at final line heights, so rows
    never shift when artwork lands. */
function NftSkeletonGrid({ display = false }: { display?: boolean }): ReactNode {
  return (
    <div className={GRID_CLASS} data-nft-skeleton="">
      {Array.from({ length: 8 }, (_, index) => (
        <div
          key={index}
          aria-hidden="true"
          className="w-full max-w-[240px] overflow-hidden rounded-xl border border-border bg-paper"
        >
          <div className="aspect-square w-full animate-pulse" style={{ backgroundColor: '#EFE9DC' }} />
          <div className="space-y-0.5 px-3 py-2.5">
            <div className="flex h-4 items-center">
              <div className="h-2.5 w-1/2 animate-pulse rounded" style={{ backgroundColor: '#EFE9DC' }} />
            </div>
            <div className="flex h-5 items-center">
              <div className="h-3 w-3/4 animate-pulse rounded" style={{ backgroundColor: '#EFE9DC' }} />
            </div>
            {display ? (
              <div className="flex h-4 items-center">
                <div className="h-2.5 w-2/3 animate-pulse rounded" style={{ backgroundColor: '#EFE9DC' }} />
              </div>
            ) : null}
          </div>
        </div>
      ))}
    </div>
  );
}

function CoverageLine({ result }: { result: NftLookupResult }): ReactNode {
  return (
    <details className="text-sm text-muted-foreground">
      <summary className="min-h-11 cursor-pointer py-2">
        {`Checked ${result.checkedChains.length} · Not checked ${result.uncheckedChains.length}`}
      </summary>
      <p className="pb-2 leading-5">
        {result.uncheckedChains.length > 0
          ? `Not checked: ${result.uncheckedChains.join(', ')}.`
          : `Checked: ${result.checkedChains.join(', ')}.`}
      </p>
    </details>
  );
}

function lastCheckedLabel(fetchedAt: number): string {
  return new Date(fetchedAt).toLocaleTimeString([], {
    hour: '2-digit',
    minute: '2-digit',
  });
}

function browserStorage(): Storage | null {
  try {
    return window.localStorage;
  } catch {
    return null;
  }
}

/**
 * Display section: real NFTs from the watch address, labelled,
 * removable per item and as a whole, watch address changeable.
 * Prefs persist locally (display prefs only, never vault material).
 */
export function NftDisplaySection({
  prefs: controlledPrefs,
  onPrefsChange,
}: {
  /** Test seam: controlled prefs; uncontrolled reads localStorage. */
  prefs?: NftDisplayPrefs;
  onPrefsChange?: (prefs: NftDisplayPrefs) => void;
} = {}): ReactNode {
  const [internalPrefs, setInternalPrefs] = useState<NftDisplayPrefs>(() =>
    readDisplayPrefs(browserStorage()),
  );
  const prefs = controlledPrefs ?? internalPrefs;
  const [changing, setChanging] = useState(false);
  const [draft, setDraft] = useState('');
  const [draftError, setDraftError] = useState<string | null>(null);
  const [lastRemoved, setLastRemoved] = useState<NftItem | null>(null);

  const update = (next: NftDisplayPrefs): void => {
    writeDisplayPrefs(browserStorage(), next);
    if (controlledPrefs === undefined) setInternalPrefs(next);
    onPrefsChange?.(next);
  };

  const { state, refresh } = useDisplayNfts(prefs.watch, !prefs.hidden);

  if (prefs.hidden) {
    return (
      <div className="space-y-2">
        <p className="text-sm text-muted-foreground">
          Display items removed.
        </p>
        <Button
          type="button"
          variant="ghost"
          size="sm"
          onClick={() => update({ ...prefs, hidden: false })}
        >
          Restore display items
        </Button>
      </div>
    );
  }

  const removed = new Set(prefs.removedIds);
  const items =
    state.kind === 'ready'
      ? state.result.items.filter((item) => !removed.has(item.id))
      : [];

  const removeItem = (item: NftItem): void => {
    setLastRemoved(item);
    update({ ...prefs, removedIds: [...prefs.removedIds, item.id] });
  };
  const undoRemove = (): void => {
    if (lastRemoved === null) return;
    update({
      ...prefs,
      removedIds: prefs.removedIds.filter((id) => id !== lastRemoved.id),
    });
    setLastRemoved(null);
  };

  return (
    <section aria-label="Display NFTs" className="space-y-3">
      <div className="space-y-1">
        <h3 className="text-base font-semibold text-ink">Display</h3>
        <p className="text-sm leading-5 text-muted-foreground">
          You do not hold these NFTs — shown from a watch address{' '}
          <span className="font-mono" title={prefs.watch.address}>
            {shortWatchAddress(prefs.watch.address)}
          </span>
          .
        </p>
        <div className="flex flex-wrap gap-2">
          <Button
            type="button"
            variant="ghost"
            size="sm"
            onClick={() => {
              setDraft(prefs.watch.address);
              setDraftError(null);
              setChanging((current) => !current);
            }}
          >
            Change watch address
          </Button>
          <Button
            type="button"
            variant="ghost"
            size="sm"
            onClick={() => update({ ...prefs, hidden: true })}
          >
            Remove display items
          </Button>
          {prefs.removedIds.length > 0 ? (
            <Button
              type="button"
              variant="ghost"
              size="sm"
              onClick={() => {
                setLastRemoved(null);
                update({ ...prefs, removedIds: [] });
              }}
            >
              {`Restore removed items (${prefs.removedIds.length})`}
            </Button>
          ) : null}
        </div>
        {changing ? (
          <form
            className="space-y-2 pt-1"
            onSubmit={(event) => {
              event.preventDefault();
              const watch = parseDisplayWatch(draft);
              if (watch === null) {
                setDraftError(
                  'Enter an EVM (0x…) or TON (UQ…/EQ…) address.',
                );
                return;
              }
              setChanging(false);
              setLastRemoved(null);
              update({ watch, removedIds: [], hidden: false });
            }}
          >
            <label
              htmlFor="nft-watch-address"
              className="block text-sm font-semibold text-ink"
            >
              Watch address
            </label>
            <input
              id="nft-watch-address"
              value={draft}
              onChange={(event) => setDraft(event.target.value)}
              autoCapitalize="off"
              autoCorrect="off"
              spellCheck={false}
              aria-invalid={draftError !== null}
              className="min-h-11 w-full rounded-flat-sm border border-border bg-paper px-3 font-mono text-base text-ink"
            />
            {draftError !== null ? (
              <p role="alert" className="text-sm text-link">
                {draftError}
              </p>
            ) : null}
            <div className="flex gap-2">
              <Button type="submit" variant="secondary" size="sm">
                Use this address
              </Button>
              <Button
                type="button"
                variant="ghost"
                size="sm"
                onClick={() => setChanging(false)}
              >
                Cancel
              </Button>
            </div>
          </form>
        ) : null}
      </div>

      {lastRemoved !== null ? (
        <p
          role="status"
          className="flex flex-wrap items-center gap-2 text-sm text-ink"
        >
          {`Removed “${lastRemoved.name}” from display.`}
          <Button type="button" variant="ghost" size="sm" onClick={undoRemove}>
            Undo
          </Button>
        </p>
      ) : null}

      {state.kind === 'loading' ? (
        <div aria-busy="true" className="space-y-3">
          <p className="text-sm text-muted-foreground" role="status">
            Loading display NFTs…
          </p>
          <NftSkeletonGrid display />
        </div>
      ) : state.kind === 'error' ? (
        <div className="space-y-2">
          <p className="text-sm text-ink">{state.reason}</p>
          <Button
            type="button"
            variant="secondary"
            size="sm"
            onClick={refresh}
          >
            Retry
          </Button>
        </div>
      ) : items.length === 0 ? (
        <p className="text-sm text-muted-foreground">
          {prefs.removedIds.length > 0
            ? 'All display items removed. Restore them above.'
            : 'No NFTs found for this watch address.'}
        </p>
      ) : (
        <NftGrid
          items={items}
          onRemove={removeItem}
          watchAddress={prefs.watch.address}
        />
      )}
    </section>
  );
}

/** Pure panel view for every owned-lookup state (tested directly). */
export function NftPanelView({
  state,
  onRefresh,
  refreshing = false,
  unavailableNote,
  displaySection,
}: {
  state: NftPanelState;
  onRefresh?: () => void;
  refreshing?: boolean;
  /** Overrides the none reason line (locked / devnet / no wallet). */
  unavailableNote?: string;
  /** Test seam: replaces the live display section. */
  displaySection?: ReactNode;
}): ReactNode {
  if (state.kind === 'loading') {
    return (
      <div aria-busy="true" className="space-y-3">
        <p className="text-sm text-muted-foreground" role="status">
          Loading NFTs…
        </p>
        <NftSkeletonGrid />
      </div>
    );
  }

  if (state.kind === 'real') {
    const { result, stale } = state;
    return (
      <div className="space-y-3">
        <div className="flex flex-wrap items-center gap-2">
          <p className="text-sm text-muted-foreground">
            {stale
              ? `Last checked ${lastCheckedLabel(result.fetchedAt)}.`
              : `Checked ${lastCheckedLabel(result.fetchedAt)}.`}
            {result.truncated ? ' First results only.' : ''}
          </p>
          {onRefresh !== undefined ? (
            <Button
              type="button"
              variant="ghost"
              size="sm"
              onClick={onRefresh}
              disabled={refreshing}
            >
              {refreshing ? 'Loading…' : 'Refresh'}
            </Button>
          ) : null}
        </div>
        {result.failedSources.map((reason) => (
          <p key={reason} className="text-sm text-ink">
            {reason}
          </p>
        ))}
        {/* Owned real NFTs replace display items outright. */}
        <NftGrid items={result.items} />
        <CoverageLine result={result} />
      </div>
    );
  }

  // None owned (or lookup unavailable): honest reason, then real
  // display items from the watch address — never placeholders.
  const { reason, result } = state;
  const reasonLine =
    unavailableNote ??
    (reason === 'empty' && result !== null
      ? 'No NFTs found in your wallet.'
      : reason === 'error' && result !== null
        ? result.failedSources.join(' ')
        : result !== null && result.unavailableSources.length > 0
          ? result.unavailableSources.join(' ')
          : "NFT lookup isn't available yet.");
  return (
    <div className="space-y-4">
      <div className="space-y-2">
        <p className="text-sm leading-5 text-muted-foreground">
          {reasonLine}
        </p>
        {reason === 'error' && onRefresh !== undefined ? (
          <Button
            type="button"
            variant="secondary"
            size="sm"
            onClick={onRefresh}
            disabled={refreshing}
          >
            {refreshing ? 'Loading…' : 'Retry'}
          </Button>
        ) : null}
        {result !== null ? <CoverageLine result={result} /> : null}
      </div>
      {displaySection ?? <NftDisplaySection />}
    </div>
  );
}

/** Wallet-connected panel; mounts only when the NFTs tab opens. */
export function NftPanel(): ReactNode {
  const { vaultState, vaultAddresses, addresses, devnetEnabled } = useWallet();
  const evmAddress =
    vaultAddresses?.eth?.[0] ?? addresses?.eth?.[0]?.address ?? null;
  const tonAddress =
    vaultAddresses?.ton?.[0] ?? addresses?.ton?.[0]?.address ?? null;
  const solanaAddress =
    vaultAddresses?.sol?.[0] ?? addresses?.sol?.[0]?.address ?? null;
  const hasAddress =
    evmAddress !== null || tonAddress !== null || solanaAddress !== null;
  const enabled = !devnetEnabled && vaultState !== 'locked' && hasAddress;
  const { state, refresh, refreshing } = useNfts(
    { evmAddress, tonAddress, solanaAddress },
    enabled,
  );

  if (!enabled) {
    const note = devnetEnabled
      ? 'Mainnet only — nothing checked in devnet.'
      : vaultState === 'locked'
        ? 'Unlock to check your NFTs. Nothing checked.'
        : 'No wallet — nothing checked.';
    return (
      <NftPanelView
        state={{ kind: 'none', reason: 'unavailable', result: null }}
        unavailableNote={note}
      />
    );
  }
  return (
    <NftPanelView state={state} onRefresh={refresh} refreshing={refreshing} />
  );
}
