// tokens-nfts-switch.tsx — Tokens and NFTs side by side (§5.6, U2a).
//
// Two buttons, Tokens and NFTs, same row, same level; tapping one
// switches the view. No NFT section buried below the list or on
// another screen. There is no NFT indexer yet, so the NFTs view is
// the honest empty state — not a fake list, not a dead link. Both the
// dashboard Assets section and the Assets screen render this same
// switch, so the two surfaces can never drift apart again.
import type { ReactNode } from 'react';

/** Which asset view is showing. */
export type AssetTab = 'tokens' | 'nfts';

export function TokensNftsSwitch({
  value,
  onChange,
}: {
  value: AssetTab;
  onChange: (tab: AssetTab) => void;
}) {
  const tabClass = (tab: AssetTab) =>
    value === tab
      ? 'min-h-11 flex-1 rounded-flat-sm bg-sun px-4 text-base font-semibold text-ink sm:flex-none'
      : 'min-h-11 flex-1 rounded-flat-sm px-4 text-base font-medium text-ink hover:bg-sun/50 sm:flex-none';
  return (
    <div role="tablist" aria-label="Assets" className="flex gap-1 rounded-flat-sm border border-ink bg-paper p-1">
      <button
        type="button"
        role="tab"
        aria-selected={value === 'tokens'}
        onClick={() => onChange('tokens')}
        className={tabClass('tokens')}
      >
        Tokens
      </button>
      <button
        type="button"
        role="tab"
        aria-selected={value === 'nfts'}
        onClick={() => onChange('nfts')}
        className={tabClass('nfts')}
      >
        NFTs
      </button>
    </div>
  );
}

/**
 * The NFTs view, until an indexer exists. One plain line saying so —
 * the old line linked back to "See assets", which makes no sense
 * inside a tab that already is the assets screen.
 */
export function NftEmptyState(): ReactNode {
  return (
    <div className="rounded-flat-lg border border-ink bg-paper p-4">
      <p className="text-base font-semibold text-panel-text">No NFTs yet</p>
      <p className="mt-1 text-sm text-panel-text-soft">
        NFTs aren&apos;t listed yet — no indexer connected.
      </p>
    </div>
  );
}
