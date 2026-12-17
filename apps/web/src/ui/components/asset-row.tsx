import { cn } from '../lib/utils'
import { InlineCopyButton } from './inline-copy-button'
import { copyFullValue } from './patterns'
import type { MouseEvent as ReactMouseEvent, ReactNode } from 'react'

interface AssetRowProps extends React.ComponentProps<'div'> {
  avatar: ReactNode
  symbol: string
  amount: string
  /** Token-sort programme: click-to-sort — when set, the amount is a
      button that toggles amount-descending order (highest amount
      first) instead of navigating to the detail. The row itself stays
      a link; the button stops the navigation (the caller stops the
      event). amountSortActive shows the sort arrow while the list is
      amount-sorted. */
  onAmountClick?: (event: ReactMouseEvent<HTMLButtonElement>) => void
  amountSortActive?: boolean
  value?: string
  detail?: string
  /** P3-B (style B): the 24 h movement, coloured by direction
      (green up, red down) on its own line under the price — the sign
      (+/-) stays, so colour is never the only signal. F4 (I-20): the
      old single line ("$59,248.00 · 24h -0.85%") wrapped inside the
      7rem mobile cap and orphaned the change on a second line. */
  change24h?: { text: string; stale: boolean; direction: 'up' | 'down' | 'flat' }
  /** §5.2 (U2a): the ticker beside the name, e.g. USDC — the token
      reads as name + ticker + chain, in that order. */
  ticker?: string
  /** §5.2 (U2a): the chain beside the token — the chain name for a
      single-chain row, "N chains" for a grouped row (§5.8). Natives
      carry no chip: the row already is its chain. */
  chainChip?: string
  /** §5.2 (U2a): the token's short contract under the token, e.g.
      0xA0b8…eB48 — or the primary contract plus "· +N more" for a
      grouped row. */
  subline?: string
  /** §5.2 (U2a): the full contract behind the truncated subline —
      the Copy button beside it copies this, never the short form. */
  contractCopyValue?: string
}

function AssetRow({
  avatar,
  symbol,
  amount,
  onAmountClick,
  amountSortActive,
  value,
  detail,
  change24h,
  ticker,
  chainChip,
  subline,
  contractCopyValue,
  className,
  ...props
}: AssetRowProps) {
  return (
    <div
      data-slot="asset-row"
      // Lane 4: the two columns keep their own width on a narrow row —
      // the left (name + amount) flexes and shrinks, the right (value
      // + price detail) keeps a capped width below the desktop
      // breakpoint, so a long price line can no longer squeeze the
      // name into "BNB Smart / Chain" and "Zero / balance". The cap is
      // mobile-only: the desktop row keeps its old unconstrained shape.
      className={cn('flex min-h-[68px] items-center justify-between gap-3 rounded-flat-lg px-4 py-3', className)}
      {...props}
    >
      <div className="flex min-w-0 flex-1 items-center gap-3">
        {avatar}
        <div className="min-w-0">
          {/* DA-133: the symbol truncates instead of running unbounded
              (a long or bidi/lookalike symbol can no longer wreck the
              row or spoof a neighbouring label — dir="auto" isolates
              its direction). §5.2 (U2a): the title line is token,
              then ticker, then chain — the chain chip sits beside the
              token, never below it. §5.3 (U2a): no Verified mark
              anywhere on a wallet row — the mark lives only in the
              Add Token flow. */}
          <div className="flex min-w-0 items-center text-base font-semibold">
            <span dir="auto" className="min-w-0 truncate">{symbol}</span>
            {ticker !== undefined ? (
              <span className="ml-2 shrink-0 text-sm font-normal text-muted-foreground">{ticker}</span>
            ) : null}
            {chainChip !== undefined ? (
              // Deep Audit 2 (E-F2): the chip sat in the title flex
              // row beside a capped value column and overprinted it
              // at 390px (32px overlap). Below desktop it moves to
              // its own line under the subline, freeing the title
              // row for the name (also E-F15: mid-phrase wraps).
              <span className="ml-2 shrink-0 whitespace-nowrap rounded-flat-sm border border-ink px-1.5 py-0.5 text-xs font-semibold text-ink max-desktop:hidden">{chainChip}</span>
            ) : null}
          </div>
          {' '}
          {subline !== undefined && (
            <div dir="auto" title={contractCopyValue ?? subline} onCopy={contractCopyValue !== undefined ? copyFullValue(contractCopyValue) : undefined} className="flex min-w-0 items-center gap-1 text-sm text-ink">
              <span className="min-w-0 truncate">{subline}</span>
              {contractCopyValue !== undefined ? (
                <InlineCopyButton value={contractCopyValue} label={`Copy ${ticker ?? symbol} contract address`} />
              ) : null}
            </div>
          )}
          {chainChip !== undefined ? (
            <span className="mt-0.5 inline-flex w-fit shrink-0 whitespace-nowrap rounded-flat-sm border border-ink px-1.5 py-0.5 text-xs font-semibold text-ink desktop:hidden">{chainChip}</span>
          ) : null}
          {onAmountClick !== undefined ? (
            <button
              type="button"
              onClick={onAmountClick}
              aria-pressed={amountSortActive === true}
              aria-label={
                amountSortActive === true
                  ? amount + ' — sorted by amount, highest first. Activate to restore the default order'
                  : amount + ' — sort by amount, highest first'
              }
              title={
                amountSortActive === true
                  ? 'Sorted by amount, highest first — click to restore the default order'
                  : 'Sort by amount, highest first'
              }
              className="inline-flex min-h-11 items-center rounded-flat-sm text-base tabular-nums text-ink underline-offset-4 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ink"
            >
              {amount}
              {amountSortActive === true ? ' ↓' : ''}
            </button>
          ) : (
            <div className="text-base tabular-nums text-ink">{amount}</div>
          )}
        </div>
      </div>
      {' '}
      {(value || detail || change24h) && (
        <div className="max-desktop:max-w-[7rem] max-desktop:shrink-0 text-right">
          {value ? <div className="text-base font-semibold tabular-nums">{value}</div> : null}
          {' '}
          {detail || change24h !== undefined ? (
            <div className="text-xs tabular-nums text-ink">
              {detail !== undefined ? (
                // M-24: truncate, never nowrap — the right column is
                // capped at 7rem below the desktop breakpoint, and a
                // nowrap price line (~200 px) overflowed the card and
                // the page at 390 px. The full price lives on the
                // asset detail screen; the row keeps one line.
                <span className="block truncate">{detail}</span>
              ) : null}
              {change24h !== undefined ? (
                <span
                  className={cn(
                    // M-24: truncate, as the detail above — a nowrap
                    // change line overflowed the 7rem cap the same way.
                    'block truncate',
                    change24h.direction === 'up'
                      ? 'text-success'
                      : change24h.direction === 'down'
                        ? 'text-error'
                        : 'text-muted-foreground',
                  )}
                >
                  {/* S1: the direction glyph rides with the sign — the
                      change is sign + number + colour + glyph, never
                      colour alone. Aria-hidden: the +/- sign already
                      says the direction to assistive tech. */}
                  {change24h.direction === 'flat' ? null : (
                    <span aria-hidden="true">
                      {change24h.direction === 'up' ? '▲ ' : '▼ '}
                    </span>
                  )}
                  {change24h.text}
                  
                </span>
              ) : null}
            </div>
          ) : null}
        </div>
      )}
    </div>
  )
}

export { AssetRow }
