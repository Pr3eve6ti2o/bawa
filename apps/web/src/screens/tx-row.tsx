import { Link } from 'react-router';
import { useHideBalance } from './use-hide-balance';
import type { ChainId } from '../engine/boundary';
import { chainConfig } from '../wallet/chains';
import { CHAIN_DECIMALS, formatListAmountWithSymbol } from '../wallet/chain-amount-format';
import type { AdapterTx } from '../wallet/adapters/types';

/** Shared "4 Dec 2026" date — Track reuses it so one transaction
 *  never reads "04/12/2026" on one screen and "4 Dec 2026" on
 *  another (Deep Audit 2, U-TRACKDATE). */
export function formatDate(timestamp: number): string {
  // Iter41: a non-finite provider timestamp rendered as
  // "Invalid Date" in the row; name it unknown instead.
  if (!Number.isFinite(timestamp)) return 'Unknown';
  const date = new Date(timestamp);
  if (Number.isNaN(date.getTime())) return 'Unknown';
  return date.toLocaleDateString('en-GB', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  });
}

/** Shared "5 Dec 2026, 22:20" date + time — the Activity detail
 *  "Date" field and the Track result detail "Time" field render the
 *  same instant the same way (Deep Audit 4, C-N1): spelled-out month,
 *  no seconds, never numeric "05/12/2026, 22:20:47". */
export function formatDateTime(timestamp: number): string {
  if (!Number.isFinite(timestamp)) return 'Unknown';
  const date = new Date(timestamp);
  if (Number.isNaN(date.getTime())) return 'Unknown';
  return date.toLocaleString('en-GB', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}

/**
 * Iter63: a clock time on its own ("08:18") reads as today
 * however old the stamp is — a check, quote or deadline from
 * another day named only its time, where the transaction
 * detail's CheckedAt already names the date when it is not
 * today. Same day: the time alone. Another day: the shared
 * date + time. Null for a malformed stamp, so each caller
 * keeps its own unknown wording.
 */
export function formatClockTime(
  timestamp: number,
  nowMs: number = Date.now(),
): string | null {
  if (!Number.isFinite(timestamp)) return null;
  const date = new Date(timestamp);
  if (Number.isNaN(date.getTime())) return null;
  const sameDay = date.toDateString() === new Date(nowMs).toDateString();
  return date.toLocaleString('en-GB', {
    ...(sameDay
      ? {}
      : { day: 'numeric', month: 'short', year: 'numeric' }),
    hour: '2-digit',
    minute: '2-digit',
  });
}

/**
 * Lane 2: shorten a hash or address for the row. Short values (the
 * test hashes, a short counterparty) render whole; a real 66-char
 * hash renders as its recognisable head + tail ("0x3f9a21c4…8d2e91").
 * The full hash is never lost: the row links to the detail screen,
 * which shows it whole with a Copy button.
 */
function shorten(value: string): string {
  return value.length <= 13 ? value : `${value.slice(0, 8)}…${value.slice(-6)}`;
}

function statusWord(tx: AdapterTx): string | null {
  if (tx.status === 'failed') return 'Failed';
  if (tx.status === 'pending') return 'Pending';
  // Text diet: a settled row's date alone says it; the status word
  // shows only when it is not the default (Pending/Failed).
  return null;
}

/**
 * One transaction row (Fix-all Lane H, item 12: jscpd family A). The
 * asset-detail history list and the transaction-history list rendered
 * the same <li> — direction, amount, hash, date/status — and differed
 * only in which chain the amount/symbol came from, whether the chain
 * symbol showed beside the direction, and how the date was formatted
 * (asset-detail formatted inline; transaction-history had formatDate —
 * the same en-GB format, now shared here).
 *
 * Lane 2 (redesign): progressive disclosure, Bitget pattern — the row
 * shows what a user scans for (direction, counterparty, amount,
 * status, time) and the technical identifier stays one tap away. The
 * old row led with the FULL hash in break-all mono, 2–3 lines tall,
 * so the row was mostly hash. Now: a direction tile, then direction +
 * counterparty (shortened; the short hash when there is no
 * counterparty) on the left, amount + date/status on the right. No
 * fiat per tx: there is no historical-price source, and valuing a past
 * transaction at today's price would invent its value (recorded in
 * LANE2-AUDIT.md as a deviation from DESIGN-SYSTEM §6).
 */

/**
 * R17 (Lane B): the React key for a history row. Hashed rows key by
 * hash; hash-less rows (Aptos: the adapter returns no hash) key by
 * hash + timestamp + amount, so multiple Aptos transfers do not
 * collide on the empty string — React would log duplicate-key
 * warnings and could reuse the wrong row's state on updates. (The
 * same composite as the R5 merge key.)
 */
export function txRowKey(tx: AdapterTx): string {
  return `${tx.hash}:${tx.timestamp ?? ''}:${tx.amountBaseUnits}`;
}

export function TxRow({
  tx,
  chain,
  showChainSymbol = false,
  className,
  hideBalance: hideBalanceProp,
}: {
  tx: AdapterTx;
  chain: ChainId;
  showChainSymbol?: boolean;
  /**
   * Lane 2: the row's outer shape. Default is the standalone bordered
   * row (asset detail + transaction history). RecentActivity passes
   * its own padding and no border — its list already provides the
   * card + dividers.
   */
  className?: string;
  /**
   * Lane C (H-02): hide the amount when the eye toggle is on — the
   * hero and the asset rows masked while the activity rail still
   * printed real amounts. The dashboard passes its live toggle
   * state; every other caller falls back to the stored value (the
   * same key the dashboard and AssetRows read), so a masked
   * dashboard stays masked on /transactions and the chain detail
   * without a remount-time prop thread.
   */
  hideBalance?: boolean;
}) {
  // Iter23: shared hook — follows the eye toggle across tabs.
  const [storedHideBalance] = useHideBalance();
  const hideBalance = hideBalanceProp ?? storedHideBalance;
  const symbol = chainConfig(chain).symbol;
  // Watch-only display programme: a token transfer's amount is in
  // the token's smallest units — format it with the token's decimals
  // + symbol, not the chain's native ones.
  const amountSymbol = tx.token?.symbol ?? symbol;
  const amountDecimals = tx.token?.decimals ?? CHAIN_DECIMALS[chain];
  const directionLabel =
    tx.direction === 'in'
      ? 'Received'
      : tx.direction === 'out'
        ? 'Sent'
        : 'Self transfer';
  // Deep Audit 2 (U-HASH): a bare shortened hash reads exactly
  // like a counterparty address on the next row — label it.
  const secondLine =
    tx.counterparty !== null && tx.counterparty !== ''
      ? `${tx.direction === 'in' ? 'From ' : tx.direction === 'out' ? 'To ' : ''}${shorten(tx.counterparty)}`
      : `Tx ${shorten(tx.hash)}`;
  const status = statusWord(tx);
  const dateLine =
    tx.timestamp === null
      ? 'Pending'
      : status === null
        ? formatDate(tx.timestamp)
        : `${formatDate(tx.timestamp)} · ${status}`;
  // Detail+proportion programme: a zero-amount transfer is worth
  // exactly $0.00 at any price — 0 × any price is 0 — so its fiat
  // value is stated, not invented. Non-zero rows keep no fiat: there
  // is no historical-price source, and valuing a past transaction at
  // today's price would invent its value (recorded in LANE2-AUDIT.md
  // as a deviation from DESIGN-SYSTEM §6).
  const isZeroAmount = tx.amountBaseUnits === '0';

  return (
    // UX-major Lane 2: the standalone row uses the same flat 1 px
    // hairline border + uniform radius as every other card since
    // P3-B (the old rounded-lg + 1 px border was the odd one out,
    // then the wobble was). Lane G3 (T02): the link itself is the
    // tap target, and its two-line content is only 42 px tall — the
    // min-h-11 below, not the li's p-2, is what holds the 44 px bar.
    // Detail+proportion programme: py-2, not py-3 — the rows read
    // tall and airy with 12 px padding on a two-line row.
    <li className={className ?? 'rounded-flat-lg border border-ink bg-paper px-4 py-2'}>
      <Link
        to={`/transactions/${tx.hash}`}
        state={{ tx, chain }}
        className="flex min-h-11 items-center gap-3 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ink"
      >
        {/* Text/icon diet: no direction tile — the Received/Sent
            word already says it (the tile was decorative). */}
        <span className="min-w-0 flex-1">
          <span className="block text-base font-medium">
            {directionLabel}
            {showChainSymbol ? (
              <>
                {' · '}
                {symbol}
              </>
            ) : null}
          </span>
          <span className="mt-0.5 block truncate font-mono text-sm text-muted-foreground">
            {secondLine}
          </span>
        </span>
        <span className="shrink-0 text-right">
          {/* Deep Audit 2 (U-AMT): list rows cap at 6 decimals
              (formatListAmountWithSymbol, dust-safe) — the exact
              formatter wrapped mid-number at 390px and squeezed the
              counterparty to "Fr…". Full precision stays on the
              transaction-detail screen. */}
          <span className="block text-base font-semibold whitespace-nowrap tabular-nums">
            {hideBalance
              ? '••••••'
              : formatListAmountWithSymbol(tx.amountBaseUnits, amountDecimals, amountSymbol)}
            {!hideBalance && isZeroAmount ? ' · $0.00' : null}
          </span>
          <span className="mt-0.5 block text-sm text-muted-foreground">
            {dateLine}
          </span>
        </span>
      </Link>
    </li>
  );
}
