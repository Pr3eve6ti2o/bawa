// Send review/confirm screen (Phase 4, Sol p3, landed 2026-11-19 in 64.8s).
// Verbatim: matches the prompt exactly, no corrections needed. Shows the
// recipient, amount, network fee and total — all real, from the adapter —
// and the one-tap sending note (tapping Send signs and broadcasts in
// one tap; there is no signed-not-sent step).
// The only action here is "Send"; there is no separate sign or
// broadcast button.
// Phase 2, Lane D: Rabby-style risk rows (catalogue STYLE-03) — the review
// now states the network and the sending account explicitly, before the
// recipient, so the three facts a signer must check are all in the list.
// Only data the caller already has is shown; no risk score is invented.
// `from` is optional so existing callers keep working unchanged.
import { Button } from '../ui/components/button';
import { CopyButton } from '../ui/components/copy-button';
import { AddressIdenticon } from '../ui/components/address-identicon';
import {
  isSameAddress,
  shortenAddress,
} from '../wallet/address-detection';
import type { FeeBreakdownRow } from '../wallet/fee-display';
import {
  resolveContractCall,
  type ClearSigningInput,
} from '../wallet/clear-signing';
import type { TxSimulationResult } from '../wallet/tx-simulation';
import type { SendApprovalStage } from './send-approval';

export type SendReviewProps = {
  chainName: string;
  symbol: string;
  /** Sending account, when the caller knows it. Shown as the From row. */
  from?: string;
  recipient: string;
  amount: string;
  fee: string;
  total: string;
  feeNote: string;
  /**
   * P2-A, M3: the fee's composition — gas limit, max fee and priority
   * fee (EVM), fee rate + planned fee (Bitcoin family), base fee +
   * rent (Solana), energy (TRON). Shown as a <details> under the
   * Estimated fee row: the total stays visible by default, the
   * breakdown opens on expand. Empty or absent when the fee is
   * unknown (TON) — no breakdown is shown, never a guessed one.
   */
  feeBreakdown?: FeeBreakdownRow[];
  /** Fiat equivalent of the amount, when the price feed has one
      ("≈ $1,000.00"). Omitted in devnet (test tokens have no value)
      and when the feed has no fresh quote — the coin amounts are the
      source of truth, never an invented dollar figure. */
  fiatAmount?: string;
  /** Token contract / mint / master, when the send is a token transfer. Shown as its own row so the signer can check it. */
  tokenContract?: string;
  /**
   * Copycat warning from the details step, when the selected token is
   * unverified but a verified token with the same name or symbol
   * exists on this chain under a different contract. Shown as its own
   * alert so the signer checks the contract before signing.
   */
  tokenWarning?: string;
  /**
   * Lookalike warning from the details step (survey Lane 2, Kenning):
   * the recipient resembles a known address. Shown again here as its
   * own alert, because Review is the last gate before signing — the
   * user acknowledged it once on the details step to get here, and
   * the reminder makes the acknowledgement a deliberate one.
   */
  lookalikeWarning?: string;
  /**
   * Recipient warnings from the details step (audit W-12): the
   * recipient is the selected token's own contract, or a first-time
   * recipient not in the address book or history. Shown again here
   * as its own alert, because Review is the last gate before
   * signing. A burn address never reaches Review: validateRecipient
   * blocks it.
   */
  recipientWarning?: string;
  /**
   * EVM contract call this send makes, when it makes one (ERC-20
   * token sends). Shown as a human-readable clear-signing section
   * when the vendored ERC-7730 snapshot matches the call, and as the
   * raw data otherwise — a reading is never invented.
   */
  contractCall?: ClearSigningInput;
  /**
   * G-02: the pre-send chain simulation result for this review, when
   * the chain has a simulation leg (EVM + Solana). Absent on
   * BTC/LTC/DOGE/TRX/TON — the section then says so honestly,
   * never a faked result. Undefined while the review-time run is
   * still in flight: the section reads the same as absent until
   * the result lands.
   */
  simulation?: TxSimulationResult;
  /**
   * G-02: the recipient amount the Solana simulation observed, in
   * display form ("0.001 SOL") — only when the simulation is 'ok'
   * and the engine reported an observed amount. EVM never sets it:
   * a plain eth_call cannot trace balance changes.
   */
  simulationObservedAmount?: string;
  disabledReason: string;
  stage: SendApprovalStage;
  onBack: () => void;
  onSend: () => void;
  /** TEMPORARY devnet mode: the test network this send broadcasts to. */
  devnetNetworkName?: string;
};

const approvalStageCopy = {
  review: {
    heading: 'Review your send',
    helper: 'Review the recipient, amount and fee — tapping Send signs and broadcasts in one tap.',
  },
  simulating: {
    heading: 'Checking the send can go ahead…',
    helper: 'Simulating the send to check it can go ahead before sending.',
  },
  signing: {
    heading: 'Sending…',
    helper: 'Signing the send with your vault key, then broadcasting it.',
  },
  broadcasting: {
    heading: 'Sending…',
    helper: 'Broadcasting the signed transaction to the network.',
  },
  sent: {
    heading: 'Sent',
    helper: 'The transaction was broadcast to the network.',
  },
  'broadcast-failed': {
    heading: 'Send failed — not sent',
    helper: 'The broadcast failed. Nothing was sent — the signed transaction is still here.',
  },
  'broadcast-devnet': {
    heading: 'Broadcasting to the test network…',
    helper: 'The signed transaction is being sent to the test network. Test tokens have no value.',
  },
} satisfies Record<
  SendApprovalStage,
  { heading: string; helper: string }
>;

/**
 * Lane B (Send-flow fix, 2026-11-29): the hero amount's size, by the
 * length of its number part. At text-4xl a 17-digit amount
 * ("0.000049978427288 ETH") measures 378 px wide in a 332 px box at
 * 412 px — and 310 px at 390 px — so it clips at the right screen
 * edge instead of fitting (measured live in the browser, scrollWidth
 * 378 > clientWidth 332). Thresholds use the measured 0.62em/char
 * (Baloo 2 semibold tabular figures) with headroom for a 360 px phone
 * (280 px box): 11 chars at text-4xl is 246 px, 14 at text-3xl is
 * 259 px, 17 at text-2xl is 252 px, 21 at text-xl is 259 px, and the
 * longest realistic number (24 decimals, 26 chars) at text-base is
 * 257 px. Short amounts keep the big hero; only long ones shrink.
 * break-words stays on the hero as a backstop, so a wider-than-
 * expected font wraps instead of clipping — the full amount is
 * always shown, never truncated.
 */
export function reviewHeroSizeClass(amount: string): string {
  const digits = amount.split(' ')[0] ?? amount;
  const len = digits.length;
  if (len <= 11) return 'text-4xl';
  if (len <= 14) return 'text-3xl';
  if (len <= 17) return 'text-2xl';
  if (len <= 21) return 'text-xl';
  return 'text-base';
}

/**
 * R16 (Lane B): the Amount row's size, by the length of its number
 * part — the same length-based shrink as the hero. The old comment
 * claimed the number token is at most 20 chars; formatNativeWithSymbol
 * emits full precision, so a large amount is 26 chars (the hero's own
 * longest-realistic figure) and a 29-char number is possible. At
 * text-base a 26-char number is ~258 px before the symbol, so long
 * numbers step down to text-sm, then text-xs — the full amount is
 * always shown, never truncated or split mid-number.
 */
export function reviewRowAmountSizeClass(amount: string): string {
  const digits = amount.split(' ')[0] ?? amount;
  const len = digits.length;
  if (len <= 20) return 'text-base';
  if (len <= 26) return 'text-sm';
  return 'text-xs';
}

export function SendReview({
  chainName,
  symbol,
  from,
  recipient,
  amount,
  fee,
  total,
  feeNote,
  feeBreakdown,
  fiatAmount,
  tokenContract,
  tokenWarning,
  lookalikeWarning,
  recipientWarning,
  contractCall,
  simulation,
  simulationObservedAmount,
  disabledReason,
  stage,
  onBack,
  onSend,
  devnetNetworkName,
}: SendReviewProps) {
  const { heading, helper } = approvalStageCopy[stage];
  const clearSigning =
    contractCall === undefined ? null : resolveContractCall(contractCall);
  // Lane 3 (UX-major): a send to your own address is worth one plain
  // line on the review — it is usually a mistake, and never a secret.
  const isSelfSend =
    from !== undefined && from !== '' && isSameAddress(recipient, from);

  return (
    <section
      aria-labelledby="send-review-heading"
      className="space-y-4 p-6"
    >
      <header className="space-y-2">
        <h1 id="send-review-heading" className="font-bold">
          {heading}
        </h1>
        {/* Redesign Lane 3: one helper line, not two — the old static
            "Check each row carefully" line repeated the stage helper
            underneath it. */}
        <p className="text-sm text-muted-foreground">{helper}</p>
      </header>

      {/* Redesign Lane 3: the amount is the hero — the eye lands on
          the number first, then checks the rows. It is the same amount
          string as the Amount row below, not a second figure.
          Lane B: sized by length (reviewHeroSizeClass) — a long amount
          at text-4xl clips at the right edge on a phone. */}
      <p
        className={
          'break-words text-center font-semibold tabular-nums ' +
          reviewHeroSizeClass(amount)
        }
      >
        {amount}
      </p>
      {fiatAmount && (
        <p className="text-center text-sm text-muted-foreground tabular-nums">
          {fiatAmount}
        </p>
      )}

      <div className="rounded-flat-lg border border-border p-4">
        <dl className="divide-y divide-border">
          <div className="flex items-start justify-between gap-4 pb-3">
            <dt className="shrink-0 text-sm text-muted-foreground">Network</dt>
            <dd className="min-w-0 break-words text-right text-base">
              {chainName} · {symbol}
            </dd>
          </div>

          {from && (
            <div className="flex items-start justify-between gap-4 py-3">
              <dt className="shrink-0 text-sm text-muted-foreground">From</dt>
              <dd className="flex min-w-0 items-center justify-end gap-2 text-right font-mono text-sm">
                <AddressIdenticon address={from} size={24} />
                <span className="min-w-0 break-all">{from}</span>
              </dd>
            </div>
          )}

          <div className="flex items-start justify-between gap-4 py-3">
            <dt className="shrink-0 text-sm text-muted-foreground">Recipient</dt>
            <dd className="min-w-0 text-right text-base">
              {/* Lane 3 (UX-major): shortened, full on tap — the signer
                  checks the short form at a glance and the whole
                  address, with Copy, before signing. The full value is
                  never lost: a shortened address is never the only copy.
                  Lane P2-C (M6): the identicon pairs the short form —
                  the check happens at a glance, before expanding. */}
              <details>
                <summary className="flex min-h-11 cursor-pointer items-center justify-end gap-2 font-mono">
                  <AddressIdenticon address={recipient} size={24} />
                  {shortenAddress(recipient)}
                </summary>
                <p className="mt-1 break-all font-mono">{recipient}</p>
                <CopyButton
                  value={recipient}
                  label="Copy recipient address"
                  className="mt-2"
                />
              </details>
            </dd>
          </div>

          <div className="flex items-start justify-between gap-4 py-3">
            <dt className="shrink-0 text-sm text-muted-foreground">Amount</dt>
            {/* Lane B: no break-words here — an exact figure must never
                split mid-number (that is how a fee read as nonsense on
                a phone). It wraps only at spaces; the number token is
                NOT bounded at 20 chars (formatNativeWithSymbol emits
                full precision — 26 chars is the longest realistic
                number), so long numbers step down by
                reviewRowAmountSizeClass instead of overflowing the
                ~280 px value column at 390 px (R16). */}
            <dd
              className={`min-w-0 text-right tabular-nums ${reviewRowAmountSizeClass(amount)}`}
            >
              {amount}
            </dd>
          </div>

          {tokenContract && (
            <div className="flex items-start justify-between gap-4 py-3">
              <dt className="shrink-0 text-sm text-muted-foreground">Token contract</dt>
              <dd className="min-w-0 break-all text-right font-mono text-sm">
                {tokenContract}
              </dd>
            </div>
          )}

          <div className="flex items-start justify-between gap-4 py-3">
            <dt className="shrink-0 text-sm text-muted-foreground">Estimated fee</dt>
            {/* Lane B: no break-words here — the fee is one exact number
                with one unit, and break-words split it mid-number: on
                the owner's phone "0.000000021572712 ETH" wrapped after
                "...727", leaving "12 ETH" on the next line, which reads
                as a garbled fee. It wraps only at spaces now, so the
                number stays whole and the fiat can drop to the next
                line ("0.000000032431791" / "ETH (≈ $0.00)"). The fee
                string itself was already correct — one number, one unit
                (formatNativeWithSymbol, send.tsx fee prop) — the split
                was purely presentational. */}
            <dd className="min-w-0 text-right text-base tabular-nums">
              {fee}
            </dd>
          </div>

          {/* P2-A, M3: the fee's composition — total by default,
              breakdown on expand. Fees in the native token, not
              Gwei, except the EVM max/priority fees, which are
              the gas price itself. The breakdown is its own
              full-width row, not nested in the fee value column:
              nested, the value column was ~50 px wide and a
              priority fee like "0.000000906 Gwei" broke mid-number. */}
          {feeBreakdown !== undefined && feeBreakdown.length > 0 && (
            <div className="py-3">
              <details className="text-sm">
                <summary className="flex min-h-11 cursor-pointer items-center text-muted-foreground">
                  Fee breakdown
                </summary>
                <dl className="mt-1 space-y-1">
                  {feeBreakdown.map((row) => (
                    <div
                      key={row.label}
                      className="flex items-start justify-between gap-4"
                    >
                      <dt className="shrink-0 text-muted-foreground">
                        {row.label}
                      </dt>
                      <dd className="min-w-0 break-words text-right tabular-nums">
                        {row.value}
                      </dd>
                    </div>
                  ))}
                </dl>
              </details>
            </div>
          )}

          <div className="flex items-start justify-between gap-4 pt-3 font-semibold">
            <dt className="shrink-0">Total</dt>
            {/* Lane B: no break-words — same as Amount above: an exact
                figure must never split mid-number. */}
            <dd className="min-w-0 text-right tabular-nums">
              {total}
            </dd>
          </div>
        </dl>
      </div>

      {isSelfSend && (
        <p role="note" className="text-base text-ink">
          You are sending to your own address.
        </p>
      )}

      {tokenWarning !== undefined && (
        <div
          role="alert"
          className="space-y-2 rounded-flat-lg border border-warning-border bg-warning-surface p-3 text-warning-text"
        >
          <p className="font-semibold">Check the token</p>
          <p className="break-words text-base">{tokenWarning}</p>
        </div>
      )}

      {lookalikeWarning !== undefined && (
        <div
          role="alert"
          className="space-y-2 rounded-flat-lg border border-error bg-paper p-3"
        >
          <p className="font-semibold text-error">Check the recipient — lookalike address</p>
          <p className="break-words text-base text-ink">{lookalikeWarning}</p>
        </div>
      )}

      {recipientWarning !== undefined && (
        <div
          role="alert"
          className="space-y-2 rounded-flat-lg border border-warning-border bg-warning-surface p-3 text-warning-text"
        >
          <p className="font-semibold">Check the recipient</p>
          <p className="break-words text-base">{recipientWarning}</p>
        </div>
      )}

      {contractCall !== undefined && (
        <div className="space-y-2 rounded-flat-lg border border-border p-4">
          <h2 className="font-semibold">Contract call</h2>
          {clearSigning === null ? (
            <>
              <p className="text-sm text-muted-foreground">
                No clear-signing info — raw data below. Check carefully.
              </p>
              <p className="break-all font-mono text-xs">
                {contractCall.data}
              </p>
            </>
          ) : (
            <>
              <p className="text-sm text-muted-foreground">
                {clearSigning.contractName ?? 'Standard ERC-20'} ·{' '}
                {clearSigning.intent} — {clearSigning.functionName}
              </p>
              <dl className="divide-y divide-border">
                {clearSigning.rows.map((row) => (
                  <div
                    key={row.label}
                    className="flex items-start justify-between gap-4 py-2"
                  >
                    <dt className="shrink-0 text-sm text-muted-foreground">
                      {row.label}
                    </dt>
                    <dd className="min-w-0 break-all text-right font-mono text-sm">
                      {row.value}
                    </dd>
                  </div>
                ))}
              </dl>
              <p className="text-xs text-muted-foreground">
                Labels from the ERC-7730 registry snapshot.
              </p>
            </>
          )}
        </div>
      )}

      {/* G-02: pre-send simulation — the review-time run's result,
          after the contract-call section, before the fee note. The
          Send button stays enabled even on a revert: the tap-time
          re-run is the enforcement (chain state may have changed),
          and this section is the display. Exact figures (amount,
          fee, observed amount) never break mid-number — no
          break-words here, they wrap only at spaces (Lane B rule).
          The revert reason is shown as the engine returned it, in
          plain language; the raw revert data (hex) is never shown. */}
      <div className="space-y-2 rounded-flat-lg border border-border p-4">
        <h2 className="font-semibold">Simulation</h2>
        {simulation === undefined ? (
          <p className="text-sm text-muted-foreground">
            Simulation isn&apos;t available for this chain.
          </p>
        ) : simulation.status === 'ok' ? (
          <>
            <p className="font-semibold">
              Simulation: this send will go through.
            </p>
            {/* Lane B: no break-words — the amount and fee are exact
                figures; they wrap only at spaces, so a long amount
                never splits mid-number. */}
            <p className="text-base tabular-nums">
              {amount} leaves your wallet and arrives at the recipient.
              The fee is {fee}. No token approvals change.
            </p>
            {simulation.chain === 'sol' &&
              simulationObservedAmount !== undefined && (
                <p className="text-base tabular-nums">
                  Recipient receives {simulationObservedAmount}, as
                  observed in the simulation.
                </p>
              )}
          </>
        ) : simulation.status === 'revert' ? (
          <div
            role="alert"
            className="space-y-2 rounded-flat-lg border border-error bg-paper p-3"
          >
            <p className="break-words text-base font-semibold text-error">
              This send would revert: {simulation.reason}
            </p>
          </div>
        ) : (
          <div
            role="alert"
            className="space-y-2 rounded-flat-lg border border-warning-border bg-warning-surface p-3 text-warning-text"
          >
            <p className="break-words text-base">
              Simulation unavailable: {simulation.reason} You can still
              send — this send was not checked.
            </p>
          </div>
        )}
      </div>

      <small className="block text-sm text-muted-foreground">{feeNote}</small>

      <div
        role="alert"
        className="space-y-2 rounded-flat-lg border border-warning-border bg-warning-surface p-3 text-warning-text"
      >
        {devnetNetworkName ? (
          <>
            <p className="font-semibold">Devnet test mode</p>
            <p className="break-words text-base">
              {`This send broadcasts to the ${devnetNetworkName} test network only. Test tokens have no value.`}
            </p>
          </>
        ) : (
          <>
            <p className="font-semibold">One tap sends it.</p>
            <p className="break-words text-base">{disabledReason}</p>
          </>
        )}
      </div>

      {/* Redesign Lane 3: the action row sticks to the bottom of the
          viewport while the review scrolls (DESIGN-SYSTEM §1: one
          primary action, at thumb height, sticky when the content is
          taller than the screen). At 390 px the review runs ~100 px
          past the fold even after tightening — without this, Send
          sits below the fold on the step where trust is
          decided. When the content fits, the row simply sits in flow.
          It is the last thing in the section, so nothing slides under
          it. */}
      <div className="sticky bottom-0 -mx-6 -mb-6 border-t border-ink bg-paper px-6 py-3">
        <div className="flex flex-wrap justify-between gap-3">
          <Button type="button" variant="secondary" size="md" onClick={onBack}>
            Back
          </Button>
          <Button
            type="button"
            size="md"
            onClick={onSend}
            disabled={stage !== 'review'}
          >
            Send
          </Button>
        </div>
      </div>
    </section>
  );
}

