import { cn } from '../lib/utils'
import { Badge } from "./badge";
import { BawaIcon } from "./icons";
import type { ReactNode } from 'react'

interface AssetRowProps extends React.ComponentProps<'div'> {
  avatar: ReactNode
  symbol: string
  amount: string
  value?: string
  detail?: string
  /** P3-B (style B): the 24 h movement, coloured by direction
      (green up, red down) on its own line under the price — the sign
      (+/-) stays, so colour is never the only signal. F4 (I-20): the
      old single line ("$59,248.00 · 24h -0.85%") wrapped inside the
      7rem mobile cap and orphaned the change on a second line. */
  change24h?: { text: string; stale: boolean; direction: 'up' | 'down' | 'flat' }
  /** Token gaps, item 2: show the VERIFIED tick beside an official token. */
  verified?: boolean
  /** Token gaps, item 2: short contract under the token, e.g. 0xA0b8…eB48. */
  subline?: string
}

function AssetRow({
  avatar,
  symbol,
  amount,
  value,
  detail,
  change24h,
  verified,
  subline,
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
              its direction), and the verified mark stays beside it.
              The aria-labels on the Badge and the Unverified span are
              gone: aria-label on a role-less element is ignored by
              assistive tech, so they were dead attributes — the
              visible "Verified"/"Unverified" text is what announces
              the state. */}
          <div className="flex min-w-0 items-center text-base font-semibold">
            <span dir="auto" className="min-w-0 truncate">{symbol}</span>
            {verified === true && (
              // Lane 4: the tick never splits from its label.
              <Badge size="sm" className="ml-2 shrink-0 whitespace-nowrap" icon={<BawaIcon name="check" aria-hidden="true" />}>Verified</Badge>
            )}
            {/* Lane 1: an unverified token says so — the mark shows
                whether the token is verified or not, never silence. */}
            {verified === false && (
              <span className="ml-2 shrink-0 text-sm font-normal">Unverified</span>
            )}
          </div>
          {' '}
          {subline !== undefined && (
            <div dir="auto" title={subline} className="truncate text-xs text-ink">{subline}</div>
          )}
          <div className="text-base tabular-nums text-ink">{amount}</div>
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
                  {change24h.stale ? ' · stale' : ''}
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
