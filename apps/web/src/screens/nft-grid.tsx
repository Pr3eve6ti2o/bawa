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
//
// Detail layout (owner order 2026-12-14, DECISIONS §135): tapping
// a card opens a marketplace-style detail dialog immediately —
// artwork left, collection/name/provenance, properties, details
// and activity right on desktop; artwork top, details directly
// under it in a scrolling sheet on mobile. The detail never sits
// below the grid at the page bottom. No floor/last-sale/owner
// history is shown: the model carries no such sourced data, so
// activity is an honest empty state and the explorer link (owned
// items only, never display items) is the history route.
import { useEffect, useState, type ReactNode } from 'react';
import { Button } from '../ui/components/button';
import { copyTextToClipboard } from '../ui/components/copy-text';
import { firstDisplayCharacters } from '../ui/components/display-text';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogTitle,
} from '../ui/components/dialog';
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
import { normalizeSearchText, searchTextMatches } from '../wallet/search';
import { formatClockTime } from './tx-row';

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
    .map((word) => firstDisplayCharacters(word, 1).toUpperCase())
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
      draggable={false}
      decoding="async"
      referrerPolicy="no-referrer"
      onLoad={() => setLoaded(true)}
      onError={() => {
        setLoaded(false);
        setAttempt((current) => current + 1);
      }}
      className={
        contain
          ? `bawa-nft-art mx-auto max-h-[45dvh] md:max-h-[calc(100dvh-2rem)] w-full object-contain ${loaded ? 'opacity-100' : 'opacity-0'}`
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
    <article
      className={`bawa-nft-card group relative w-full max-w-[240px] overflow-hidden rounded-xl border bg-paper hover:-translate-y-0.5 hover:border-ink/50 motion-reduce:hover:translate-y-0 ${selected ? 'border-ink ring-2 ring-ink/70' : 'border-border'}`}
    >
      {/* Image box: every overlay anchors here, never to the card
          or caption. Neutral surface + inset ring so white or
          transparent artwork still reads as a tile. */}
      <div
        data-nft-image-box=""
        className="relative aspect-square w-full overflow-hidden border-b border-border/20" style={{ backgroundColor: '#EFE9DC' }}
      >
        <NftArtwork item={item} />
        <span className="absolute top-2 left-2 max-w-[55%] truncate rounded-full border border-paper/40 bg-ink/80 px-2 py-0.5 text-xs font-semibold text-white">
          {item.chainLabel}
        </span>
        {item.suspectedSpam ? (
          <span className="absolute bottom-2 left-2 rounded-full border border-ink bg-paper px-2 py-0.5 text-xs font-semibold text-ink">
            Suspected spam
          </span>
        ) : null}
        {item.amount !== '1' ? (
          <span className="absolute right-2 bottom-2 rounded-full border border-paper/40 bg-ink/80 px-2 py-0.5 text-xs font-semibold text-white tabular-nums">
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
        aria-haspopup="dialog"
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

const STANDARD_LABELS: Record<NftItem['standard'], string> = {
  erc721: 'ERC-721',
  erc1155: 'ERC-1155',
  ton: 'TON NFT',
  metaplex: 'Metaplex',
  fa2: 'FA2',
  hts: 'HTS',
  xls20: 'XLS-20',
  aptos: 'Aptos NFT',
  nep171: 'NEP-171',
};

/** Middle-truncate a long identifier for display; copy keeps it whole. */
function truncateMiddle(value: string): string {
  return value.length <= 20
    ? value
    : `${value.slice(0, 10)}…${value.slice(-8)}`;
}

/** Truncated identifier with a 44px copy control (marketplace pattern). */
function CopyableValue({
  label,
  value,
}: {
  label: string;
  value: string;
}): ReactNode {
  const [copyState, setCopyState] = useState<'idle' | 'copied' | 'failed'>('idle');
  useEffect(() => {
    if (copyState === 'idle') return;
    const timer = window.setTimeout(() => setCopyState('idle'), 2000);
    return () => window.clearTimeout(timer);
  }, [copyState]);
  return (
    <span className="flex min-w-0 items-center gap-1">
      <span className="min-w-0 truncate font-mono text-sm text-ink" title={value}>
        {truncateMiddle(value)}
      </span>
      <button
        type="button"
        // Iter56: the accessible name follows the visible label
        // (WCAG 2.5.3), and a failed copy is named, not silent.
        aria-label={
          copyState === 'copied'
            ? 'Copied'
            : copyState === 'failed'
              ? 'Copy failed'
              : `Copy ${label}`
        }
        onClick={() => {
          // Iter77: shared copy path with fallback — where
          // navigator.clipboard is absent (insecure context)
          // this copy used to do nothing at all, silently.
          void copyTextToClipboard(value).then((copied) =>
            setCopyState(copied ? 'copied' : 'failed'),
          );
        }}
        className="grid min-h-11 min-w-11 shrink-0 place-items-center rounded-flat-sm px-2 text-sm font-semibold text-link hover:bg-sun focus-visible:outline-2 focus-visible:outline-offset-2"
      >
        {copyState === 'copied' ? 'Copied' : copyState === 'failed' ? 'Copy failed' : 'Copy'}
      </button>
    </span>
  );
}

function DetailRow({
  term,
  children,
}: {
  term: string;
  children: ReactNode;
}): ReactNode {
  return (
    <div className="flex min-h-11 items-center justify-between gap-3 border-b border-border/60 py-1 last:border-b-0">
      <dt className="shrink-0 text-sm text-muted-foreground">{term}</dt>
      <dd className="min-w-0 text-right text-sm text-ink">{children}</dd>
    </div>
  );
}

export function NftDetail({
  item,
  onClose,
  onRemove,
  watchAddress,
  onPrevious,
  onNext,
}: {
  item: NftItem;
  onClose: () => void;
  onRemove?: (item: NftItem) => void;
  /** Display items: the watch address holding the item. */
  watchAddress?: string;
  /** Browse the grid without closing (marketplace pattern). */
  onPrevious?: () => void;
  onNext?: () => void;
}): ReactNode {
  const display = item.provenance === 'display';
  // Explorer history is for real on-chain holdings only; a display
  // item never gets an outbound marketplace/explorer link.
  const explorerUrl = display ? null : item.explorerUrl;

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent): void => {
      if (event.key === 'ArrowLeft') onPrevious?.();
      if (event.key === 'ArrowRight') onNext?.();
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [onPrevious, onNext]);

  return (
    <Dialog
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
    >
      <DialogContent
        showCloseButton={false}
        data-nft-detail=""
        className="max-h-[calc(100dvh-1rem)] max-w-[calc(100%-1rem)] gap-0 overflow-y-auto p-0 sm:max-w-3xl md:overflow-hidden lg:max-w-4xl"
      >
        <div className="grid min-w-0 md:max-h-[calc(100dvh-2rem)] md:grid-cols-2">
          {/* Artwork column: left on desktop, top on mobile, always
              beside (never below the grid from) the details. */}
          <div
            className="relative flex items-center justify-center border-b border-border md:border-r md:border-b-0"
            style={{ backgroundColor: '#EFE9DC' }}
          >
            <div className="w-full max-w-md md:max-w-none">
              <NftArtwork item={item} contain />
            </div>
            <span className="absolute top-3 left-3 max-w-[55%] truncate rounded-full border border-paper/40 bg-ink/80 px-2.5 py-1 text-sm font-semibold text-white">
              {item.chainLabel}
            </span>
            {item.amount !== '1' ? (
              <span className="absolute bottom-3 left-3 rounded-full border border-paper/40 bg-ink/80 px-2.5 py-1 text-sm font-semibold text-white tabular-nums">
                ×{item.amount}
              </span>
            ) : null}
          </div>

          {/* Details column: right on desktop (own scroll), directly
              under the artwork on mobile. */}
          <div className="min-w-0 space-y-4 p-5 md:overflow-y-auto">
            <div className="space-y-1 pr-11">
              <p className="truncate text-sm font-semibold text-link">
                {item.collectionName === '' ||
                item.collectionName === item.chainLabel
                  ? item.chainLabel
                  : item.collectionName}
              </p>
              <DialogTitle className="text-xl leading-7 break-words">
                {item.name}
              </DialogTitle>
              <DialogDescription className="text-sm text-muted-foreground">
                {display
                  ? `${item.chainLabel} · Display only`
                  : `${item.chainLabel} · In your wallet`}
              </DialogDescription>
            </div>

            {display ? (
              <p
                role="note"
                className="rounded-flat-sm border border-ink bg-sun px-3 py-2 text-sm font-semibold text-ink"
              >
                You do not hold this NFT. It is shown from the watch
                address for display only.
              </p>
            ) : null}
            {item.suspectedSpam ? (
              <div className="space-y-2">
                <StatusChip tone="warning">Suspected spam</StatusChip>
                <p className="text-sm leading-5 text-ink">
                  Anyone can send an NFT to a public address. Never
                  follow links in names or descriptions.
                </p>
              </div>
            ) : null}
            {item.description !== '' ? (
              <p className="text-sm leading-5 break-words text-ink">
                {item.description}
              </p>
            ) : null}

            {item.traits.length > 0 ? (
              <section aria-label="Properties" className="space-y-2">
                <h3 className="text-sm font-semibold text-ink">
                  Properties
                </h3>
                <dl className="grid grid-cols-2 gap-2 sm:grid-cols-3">
                  {item.traits.slice(0, 12).map((trait) => (
                    <div
                      key={`${trait.key}:${trait.value}`}
                      className="min-w-0 rounded-flat-sm border border-border bg-sun/40 p-2.5"
                    >
                      {/* Iter64: truncated trait text was
                          unreachable in full anywhere. */}
                      <dt
                        title={trait.key}
                        className="truncate text-sm font-semibold text-muted-foreground"
                      >
                        {trait.key}
                      </dt>
                      <dd
                        title={trait.value}
                        className="truncate text-sm font-medium text-ink"
                      >
                        {trait.value}
                      </dd>
                    </div>
                  ))}
                </dl>
                {/* Iter64: the 12-trait cap cut silently; a
                    20-trait item read as having 12. */}
                {item.traits.length > 12 ? (
                  <p className="text-sm text-muted-foreground">
                    +{item.traits.length - 12} more properties
                  </p>
                ) : null}
              </section>
            ) : null}

            <section aria-label="Details" className="space-y-1">
              <h3 className="text-sm font-semibold text-ink">Details</h3>
              <dl>
                <DetailRow term="Chain">{item.chainLabel}</DetailRow>
                <DetailRow term="Standard">
                  {STANDARD_LABELS[item.standard]}
                </DetailRow>
                {item.contractAddress !== null ? (
                  <DetailRow term="Contract">
                    <CopyableValue
                      label="contract address"
                      value={item.contractAddress}
                    />
                  </DetailRow>
                ) : null}
                {item.tokenId !== null ? (
                  <DetailRow term="Token ID">
                    <CopyableValue label="token ID" value={item.tokenId} />
                  </DetailRow>
                ) : null}
                <DetailRow term="Owner">
                  {display && watchAddress !== undefined ? (
                    <CopyableValue
                      label="watch address"
                      value={watchAddress}
                    />
                  ) : display ? (
                    'Watch address'
                  ) : (
                    'Your wallet'
                  )}
                </DetailRow>
                {item.amount !== '1' ? (
                  <DetailRow term="Quantity">
                    <span className="tabular-nums">×{item.amount}</span>
                  </DetailRow>
                ) : null}
              </dl>
            </section>

            <section aria-label="Activity" className="space-y-2">
              <h3 className="text-sm font-semibold text-ink">Activity</h3>
              <p className="text-sm leading-5 text-muted-foreground">
                No activity history is available for this NFT yet.
              </p>
              {explorerUrl !== null ? (
                <Button type="button" variant="secondary" size="sm" asChild>
                  <a
                    href={explorerUrl}
                    target="_blank"
                    rel="noopener noreferrer"
                  >
                    View history on explorer
                  {/* Iter65: a new-tab link did not say so. */}
                  <span className="sr-only"> (opens in a new tab)</span>
                  </a>
                </Button>
              ) : null}
            </section>

            <div className="flex flex-wrap items-center gap-2 pt-1">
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
              {onPrevious !== undefined || onNext !== undefined ? (
                <span className="ml-auto flex gap-1">
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    aria-label="Previous NFT"
                    disabled={onPrevious === undefined}
                    onClick={onPrevious}
                  >
                    ← Prev
                  </Button>
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    aria-label="Next NFT"
                    disabled={onNext === undefined}
                    onClick={onNext}
                  >
                    Next →
                  </Button>
                </span>
              ) : null}
            </div>
          </div>
        </div>

        <button
          type="button"
          aria-label="Close NFT details"
          onClick={onClose}
          className="absolute top-3 right-3 z-10 grid size-11 place-items-center rounded-full border border-border bg-paper text-ink shadow-sm hover:bg-sun focus-visible:outline-2 focus-visible:outline-offset-2"
        >
          <svg
            aria-hidden="true"
            width="18"
            height="18"
            viewBox="0 0 16 16"
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
          >
            <path d="m4 4 8 8M12 4l-8 8" />
          </svg>
        </button>
      </DialogContent>
    </Dialog>
  );
}

/** Search filter for the NFTs tab (iteration 6): the Assets search
 * box stays above both tabs, so on the NFTs tab it must filter the
 * cards in front of the user — name, collection or chain — instead
 * of the token rows hidden behind the tab. */
export function filterNftItems(
  items: readonly NftItem[],
  query: string,
): readonly NftItem[] {
  if (normalizeSearchText(query) === '') return items;
  return items.filter((item) =>
    searchTextMatches(
      [item.name, item.collectionName, item.chainLabel].join(' '),
      query,
    ),
  );
}

export function NftGrid({
  items,
  onRemove,
  watchAddress,
  emptyLabel,
}: {
  items: readonly NftItem[];
  onRemove?: (item: NftItem) => void;
  watchAddress?: string;
  /** Shown instead of the spam line when a search matches nothing. */
  emptyLabel?: string;
}): ReactNode {
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [showHidden, setShowHidden] = useState(false);
  const [cap, setCap] = useState(NFT_GRID_INITIAL_CAP);
  const nonSpam = items.filter((item) => !item.suspectedSpam);
  const hiddenCount = items.length - nonSpam.length;
  const pool = showHidden ? items : nonSpam;
  const visible = pool.slice(0, cap);
  const selectedIndex = pool.findIndex((item) => item.id === selectedId);
  const selected = selectedIndex >= 0 ? (pool[selectedIndex] ?? null) : null;
  const step = (delta: number): void => {
    const next = pool[selectedIndex + delta];
    if (next === undefined) return;
    if (selectedIndex + delta >= cap) {
      setCap(selectedIndex + delta + 1);
    }
    setSelectedId(next.id);
  };
  return (
    <div className="space-y-3">
      {visible.length > 0 ? (
        <div className={GRID_CLASS}>
          {visible.map((item) => (
            <NftCard
              key={item.id}
              item={item}
              selected={selectedId === item.id}
              onSelect={(next) => setSelectedId(next.id)}
              onRemove={onRemove}
            />
          ))}
        </div>
      ) : (
        <p className="text-sm text-muted-foreground">
          {emptyLabel ?? 'All found NFTs look like spam — hidden.'}
        </p>
      )}
      {selected !== null ? (
        <NftDetail
          item={selected}
          onClose={() => setSelectedId(null)}
          onRemove={
            onRemove === undefined
              ? undefined
              : (item) => {
                  setSelectedId(null);
                  onRemove(item);
                }
          }
          watchAddress={watchAddress}
          onPrevious={selectedIndex > 0 ? () => step(-1) : undefined}
          onNext={
            selectedIndex < pool.length - 1 ? () => step(1) : undefined
          }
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
      <p className="max-h-24 overflow-y-auto pb-2 leading-5">
        {result.uncheckedChains.length > 0
          ? `Not checked: ${result.uncheckedChains.join(', ')}.`
          : `Checked: ${result.checkedChains.join(', ')}.`}
      </p>
    </details>
  );
}

function lastCheckedLabel(fetchedAt: number): string {
  // Iter59: a malformed stamp rendered "Invalid Date".
  // Iter63: a check from another day named only its clock
  // time and read as today; the date shows when not today.
  return formatClockTime(fetchedAt) ?? 'at an unknown time';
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
  query = '',
}: {
  /** Test seam: controlled prefs; uncontrolled reads localStorage. */
  prefs?: NftDisplayPrefs;
  onPrefsChange?: (prefs: NftDisplayPrefs) => void;
  /** Assets search text; filters display cards on the NFTs tab. */
  query?: string;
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
              onChange={(event) => { setDraft(event.target.value); setDraftError(null); }}
              autoComplete="off"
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
            {query.trim() === ''
              ? 'Loading display NFTs…'
              : 'Loading display NFTs… Search applies to loaded NFTs.'}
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
          items={filterNftItems(items, query)}
          onRemove={removeItem}
          watchAddress={prefs.watch.address}
          emptyLabel={
            query.trim() === ''
              ? undefined
              : 'No display NFTs match your search.'
          }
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
  query = '',
}: {
  state: NftPanelState;
  onRefresh?: () => void;
  refreshing?: boolean;
  /** Assets search text; filters owned and display cards. */
  query?: string;
  /** Overrides the none reason line (locked / devnet / no wallet). */
  unavailableNote?: string;
  /** Test seam: replaces the live display section. */
  displaySection?: ReactNode;
}): ReactNode {
  if (state.kind === 'loading') {
    return (
      <div aria-busy="true" className="space-y-3">
        <p className="text-sm text-muted-foreground" role="status">
          {query.trim() === ''
            ? 'Loading NFTs…'
            : 'Loading NFTs… Search applies to loaded NFTs.'}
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
        {result.failedSources.length > 0 ? (
          <details className="text-sm text-muted-foreground">
            <summary className="min-h-11 cursor-pointer py-2">
              {`Show failed sources (${result.failedSources.length})`}
            </summary>
            <p className="max-h-24 overflow-y-auto pb-2 leading-5">
              {result.failedSources.join(' ')}
            </p>
          </details>
        ) : null}
        {/* Owned real NFTs replace display items outright. */}
        <NftGrid
          items={filterNftItems(result.items, query)}
          emptyLabel={
            query.trim() === '' ? undefined : 'No NFTs match your search.'
          }
        />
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
        ? `${result.failedSources.length} NFT source${result.failedSources.length === 1 ? '' : 's'} did not answer. Retry.`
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
        {result !== null && result.failedSources.length > 0 ? (
          <details className="text-sm text-muted-foreground">
            <summary className="min-h-11 cursor-pointer py-2">
              {`Show failed sources (${result.failedSources.length})`}
            </summary>
            <p className="max-h-24 overflow-y-auto pb-2 leading-5">
              {result.failedSources.join(' ')}
            </p>
          </details>
        ) : null}
        {result !== null ? <CoverageLine result={result} /> : null}
      </div>
      {displaySection ?? <NftDisplaySection query={query} />}
    </div>
  );
}

/** Wallet-connected panel; mounts only when the NFTs tab opens. */
export function NftPanel({ query = '' }: { query?: string } = {}): ReactNode {
  const { vaultState, vaultAddresses, addresses, devnetEnabled } = useWallet();
  const evmAddress =
    vaultAddresses?.eth?.[0] ?? addresses?.eth?.[0]?.address ?? null;
  const tonAddress =
    vaultAddresses?.ton?.[0] ?? addresses?.ton?.[0]?.address ?? null;
  const solanaAddress =
    vaultAddresses?.sol?.[0] ?? addresses?.sol?.[0]?.address ?? null;
  const extraAddresses = {
    tezos: vaultAddresses?.tezos?.[0] ?? addresses?.tezos?.[0]?.address ?? null,
    hedera:
      vaultAddresses?.hedera?.[0] ?? addresses?.hedera?.[0]?.address ?? null,
    xrp: vaultAddresses?.xrp?.[0] ?? addresses?.xrp?.[0]?.address ?? null,
    aptos: vaultAddresses?.aptos?.[0] ?? addresses?.aptos?.[0]?.address ?? null,
    near: vaultAddresses?.near?.[0] ?? addresses?.near?.[0]?.address ?? null,
  };
  const hasAddress =
    evmAddress !== null || tonAddress !== null || solanaAddress !== null;
  const enabled = !devnetEnabled && vaultState !== 'locked' && hasAddress;
  const { state, refresh, refreshing } = useNfts(
    { evmAddress, tonAddress, solanaAddress, extraAddresses },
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
        query={query}
        // Launch-loop-again iter10: while locked the display items,
        // their watch address and the remove/change controls stay
        // hidden, like saved addresses. They used to list and
        // remove successfully under the lock.
        displaySection={vaultState === 'locked' ? <></> : undefined}
      />
    );
  }
  return (
    <NftPanelView state={state} onRefresh={refresh} refreshing={refreshing} query={query} />
  );
}
