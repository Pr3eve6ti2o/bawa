// tokens-nfts-switch.tsx — Tokens / NFTs (/ Activity on Home).
//
// Batch 5: one segmented control (the shared primitive, arrow-key
// pattern, 44px targets) instead of hand-rolled tabs. Home adds the
// Activity segment so recent activity is a tab of the asset section,
// not a second rail competing with the list; the Assets screen keeps
// Tokens/NFTs only. Batch 6: the NFTs view is screens/nft-grid.tsx —
// real holdings when found, labelled display items otherwise,
// never a fake list.
import { SegmentedControl } from '../ui/components/patterns';

/** Which asset view is showing. */
export type AssetTab = 'tokens' | 'nfts' | 'activity';

export function TokensNftsSwitch({
  value,
  onChange,
  showActivity = false,
  disabled = false,
}: {
  value: AssetTab;
  onChange: (tab: AssetTab) => void;
  /** Home only: add the Activity segment. */
  showActivity?: boolean;
  /** Launch-loop-again iter12: locked wallet, tabs are read-only. */
  disabled?: boolean;
}) {
  return (
    <SegmentedControl
      ariaLabel="Assets"
      value={value}
      onChange={onChange}
      className="flex w-full [&>button]:flex-1 sm:inline-flex sm:w-auto [&>button]:sm:flex-none"
      options={[
        { value: 'tokens', label: 'Tokens', disabled },
        { value: 'nfts', label: 'NFTs', disabled },
        ...(showActivity
          ? [{ value: 'activity' as const, label: 'Activity', disabled }]
          : []),
      ]}
    />
  );
}
