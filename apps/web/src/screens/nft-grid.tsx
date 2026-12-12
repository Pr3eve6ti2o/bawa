// NFT grid / card / detail / panel (Batch 6, DECISIONS §104).
// One component tree renders preview examples and on-chain items;
// provenance drives only the Preview banner/badge and the absence of
// contract, explorer, marketplace and Send affordances on preview
// items. No floor price or fiat value is ever shown. Metadata is
// rendered as text only, never linkified; artwork loads only from
// pinned origins (wallet/nfts/image-url.ts) through <img> with
// no-referrer and lazy loading, placeholder tile otherwise.
import { useState, type ReactNode } from 'react';
import { Button } from '../ui/components/button';
import { StatusChip } from '../ui/components/patterns';
import { useWallet } from '../state/wallet-context';
import { useNfts, type NftPanelState } from '../state/use-nfts';
import { PREVIEW_NFT_ITEMS } from '../wallet/nfts/preview-items';
import type { NftItem, NftLookupResult } from '../wallet/nfts/types';

function NftArtwork({ item }: { item: NftItem }): ReactNode {
  const [failed, setFailed] = useState(false);
  if (item.imageUrl === null || failed) {
    return (
      <div
        aria-hidden="true"
        className="flex aspect-square w-full items-center justify-center bg-paper text-4xl font-bold text-muted-foreground"
      >
        {(item.collectionName || item.name).trim().charAt(0).toUpperCase() || '?'}
      </div>
    );
  }
  return (
    <img
      src={item.imageUrl}
      alt={item.name}
      loading="lazy"
      decoding="async"
      referrerPolicy="no-referrer"
      onError={() => setFailed(true)}
      className="aspect-square w-full object-cover"
    />
  );
}

export function NftCard({
  item,
  selected,
  onSelect,
}: {
  item: NftItem;
  selected: boolean;
  onSelect: (item: NftItem) => void;
}): ReactNode {
  return (
    <button
      type="button"
      onClick={() => onSelect(item)}
      aria-expanded={selected}
      className="overflow-hidden rounded-flat-lg border border-border bg-paper text-left focus-visible:outline-2 focus-visible:outline-offset-2"
    >
      <span className="relative block">
        <NftArtwork item={item} />
        {item.provenance === 'preview' ? (
          <span className="absolute top-2 left-2 rounded-full border border-ink bg-sun px-2 py-0.5 text-xs font-semibold text-ink">
            Preview
          </span>
        ) : null}
        {item.suspectedSpam ? (
          <span className="absolute top-2 right-2 rounded-full border border-ink bg-paper px-2 py-0.5 text-xs font-semibold text-ink">
            Suspected spam
          </span>
        ) : null}
      </span>
      <span className="block space-y-0.5 p-3">
        <span className="block truncate text-sm font-semibold text-ink">
          {item.name}
        </span>
        <span className="block truncate text-sm text-muted-foreground">
          {item.provenance === 'preview' ||
          item.collectionName === '' ||
          item.collectionName === item.chainLabel
            ? item.provenance === 'preview'
              ? item.collectionName
              : item.chainLabel
            : `${item.collectionName} · ${item.chainLabel}`}
        </span>
        {item.amount !== '1' ? (
          <span className="block text-sm text-muted-foreground tabular-nums">
            ×{item.amount}
          </span>
        ) : null}
      </span>
    </button>
  );
}

export function NftDetail({
  item,
  onClose,
}: {
  item: NftItem;
  onClose: () => void;
}): ReactNode {
  const preview = item.provenance === 'preview';
  return (
    <section
      aria-label={item.name}
      className="rounded-flat-lg border border-border bg-paper p-4"
    >
      <div className="flex flex-wrap items-start gap-4">
        <div className="w-40 shrink-0 overflow-hidden rounded-flat-lg border border-border">
          <NftArtwork item={item} />
        </div>
        <div className="min-w-56 flex-1 space-y-2">
          <div className="flex flex-wrap items-center gap-2">
            <h3 className="text-base font-semibold text-ink">{item.name}</h3>
            {preview ? <StatusChip tone="warning">Preview</StatusChip> : null}
            {item.suspectedSpam ? (
              <StatusChip tone="warning">Suspected spam</StatusChip>
            ) : null}
          </div>
          {!preview && (
            <p className="text-sm text-muted-foreground">
              {item.collectionName === '' ||
              item.collectionName === item.chainLabel
                ? item.chainLabel
                : `${item.collectionName} · ${item.chainLabel}`}
            </p>
          )}
          {item.description !== '' ? (
            <p className="text-sm leading-5 text-ink">{item.description}</p>
          ) : null}
          {!preview && item.amount !== '1' ? (
            <p className="text-sm text-ink tabular-nums">
              ×{item.amount}
            </p>
          ) : null}
          {!preview && item.contractAddress !== null ? (
            <p className="text-sm break-all text-muted-foreground">
              Contract: {item.contractAddress}
              {item.tokenId !== null ? ` · Token ${item.tokenId}` : ''}
            </p>
          ) : null}
          {item.traits.length > 0 ? (
            <dl className="grid grid-cols-2 gap-2 sm:grid-cols-3">
              {item.traits.map((trait) => (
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
              Anyone can send you an NFT. Never follow links in names or
              descriptions.
            </p>
          ) : null}
          <div className="flex flex-wrap gap-2 pt-1">
            {!preview && item.explorerUrl !== null ? (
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
            <Button type="button" variant="ghost" size="sm" onClick={onClose}>
              Close
            </Button>
          </div>
        </div>
      </div>
    </section>
  );
}

export function NftGrid({ items }: { items: readonly NftItem[] }): ReactNode {
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [showHidden, setShowHidden] = useState(false);
  const visible = items.filter((item) => showHidden || !item.suspectedSpam);
  const hiddenCount = items.length - items.filter((i) => !i.suspectedSpam).length;
  const selected = visible.find((item) => item.id === selectedId) ?? null;
  return (
    <div className="space-y-3">
      {visible.length > 0 ? (
        <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5">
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
            />
          ))}
        </div>
      ) : (
        <p className="text-sm text-muted-foreground">
          All found NFTs look like spam — hidden.
        </p>
      )}
      {selected !== null ? (
        <NftDetail item={selected} onClose={() => setSelectedId(null)} />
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

/** Pure panel view for every state (tested directly). */
export function NftPanelView({
  state,
  onRefresh,
  refreshing = false,
  unavailableNote,
}: {
  state: NftPanelState;
  onRefresh?: () => void;
  refreshing?: boolean;
  /** Overrides the preview reason line (locked / devnet / no wallet). */
  unavailableNote?: string;
}): ReactNode {
  if (state.kind === 'loading') {
    return (
      <div aria-busy="true" className="space-y-3">
        {/* Visible, not sr-only: blank pulsing cards alone read as a
            broken section on mobile (owner report 2026-12-12). */}
        <p className="text-sm text-muted-foreground" role="status">
          Loading NFTs…
        </p>
        <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5">
          {Array.from({ length: 8 }, (_, index) => (
            <div
              key={index}
              aria-hidden="true"
              className="aspect-square animate-pulse rounded-flat-lg border border-border bg-paper"
            />
          ))}
        </div>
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
        <NftGrid items={result.items} />
        <CoverageLine result={result} />
      </div>
    );
  }

  // Preview: banner + honest reason, then the example grid. The
  // examples are never counted, searched or totalled anywhere.
  const { reason, result } = state;
  const reasonLine =
    unavailableNote ??
    (reason === 'empty' && result !== null
      ? 'No NFTs found.'
      : reason === 'error' && result !== null
        ? result.failedSources.join(' ')
        : result !== null && result.unavailableSources.length > 0
          ? result.unavailableSources.join(' ')
          : "NFT lookup isn't available yet.");
  return (
    <div className="space-y-3">
      <div
        role="note"
        className="rounded-flat-lg border border-ink bg-sun p-4 text-ink"
      >
        <p className="text-base font-semibold">
          Preview — example only, not in your wallet.
        </p>
        <p className="pt-1 text-sm leading-5">{reasonLine}</p>
        {reason === 'error' && onRefresh !== undefined ? (
          <div className="pt-2">
            <Button
              type="button"
              variant="secondary"
              size="sm"
              onClick={onRefresh}
              disabled={refreshing}
            >
              {refreshing ? 'Loading…' : 'Retry'}
            </Button>
          </div>
        ) : null}
      </div>
      <NftGrid items={PREVIEW_NFT_ITEMS} />
      {result !== null ? <CoverageLine result={result} /> : null}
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
        ? 'Unlock to check. Nothing checked.'
        : 'No wallet — nothing checked.';
    return (
      <NftPanelView
        state={{ kind: 'preview', reason: 'unavailable', result: null }}
        unavailableNote={note}
      />
    );
  }
  return (
    <NftPanelView state={state} onRefresh={refresh} refreshing={refreshing} />
  );
}
