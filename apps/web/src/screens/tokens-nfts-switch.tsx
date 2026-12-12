// tokens-nfts-switch.tsx — Tokens / NFTs (/ Activity on Home).
//
// Batch 5: one segmented control (the shared primitive, arrow-key
// pattern, 44px targets) instead of hand-rolled tabs. Home adds the
// Activity segment so recent activity is a tab of the asset section,
// not a second rail competing with the list; the Assets screen keeps
// Tokens/NFTs only. The NFTs view is the honest empty state until
// holdings can be listed — never a fake list.
import type { ReactNode } from 'react';
import { EmptyState, SegmentedControl } from '../ui/components/patterns';

/** Which asset view is showing. */
export type AssetTab = 'tokens' | 'nfts' | 'activity';

export function TokensNftsSwitch({
  value,
  onChange,
  showActivity = false,
}: {
  value: AssetTab;
  onChange: (tab: AssetTab) => void;
  /** Home only: add the Activity segment. */
  showActivity?: boolean;
}) {
  return (
    <SegmentedControl
      ariaLabel="Assets"
      value={value}
      onChange={onChange}
      className="flex w-full [&>button]:flex-1 sm:inline-flex sm:w-auto [&>button]:sm:flex-none"
      options={[
        { value: 'tokens', label: 'Tokens' },
        { value: 'nfts', label: 'NFTs' },
        ...(showActivity
          ? [{ value: 'activity' as const, label: 'Activity' }]
          : []),
      ]}
    />
  );
}

/** The NFTs view while none can be listed: one honest empty state. */
export function NftEmptyState(): ReactNode {
  return (
    <EmptyState
      title="No NFTs yet"
      description="NFTs this wallet holds will appear here."
    />
  );
}
