// EVM fee tiers (P2-A, M2): Slow / Standard / Fast with time
// estimates, derived from live fee data — never invented.
//
// The source is viem's estimateFeesPerGas on the chain's own RPC
// (via the EVM adapter's estimateFeeTiers): maxFeePerGas and
// maxPriorityFeePerGas as the network reports them right now. The
// mined pattern's derivation is applied exactly:
//   Slow     = maxFeePerGas x1,   priority fee /10, ~5 min
//   Standard = maxFeePerGas x1.5, priority fee /5,  ~30 sec
//   Fast     = maxFeePerGas x2,   priority fee /2,  ~15 sec
// A legacy chain reports no priority fee (its estimateFeeTiers
// returns '0'): the tier still varies the max fee, and the priority
// row is omitted from the breakdown rather than shown as a fake 0.
//
// All arithmetic is BigInt: x1.5 is (base * 3) / 2, priority
// divisions floor. The fee for a tier is maxFeePerGas x gasLimit
// PLUS the chain's L1 data fee when the base carries one (OP-stack
// L2s: the L2 gas price is only part of what the send costs; the L1
// fee is read live from the chain's GasPriceOracle by the adapter,
// so the tier total is the whole fee, never the L2 part shown as
// the whole). W-02: the gas limit the caller passes is the
// eth_estimateGas result plus the 20% margin — 21,000 native and
// 100,000 ERC-20 are only the fallbacks when no estimate was
// available. The tier's feeBaseUnits is therefore a max at the
// estimated limit, and the send preview recomputes it from the
// fresh estimate at review time rather than reusing the
// details-step figure.
export type FeeTierId = 'slow' | 'standard' | 'fast';

export interface FeeTier {
  id: FeeTierId;
  label: string;
  /** Estimated inclusion time, seconds (pattern estimate, not measured). */
  estimatedSeconds: number;
  /** Display label for the estimate, e.g. "~30 sec". */
  estimatedLabel: string;
  maxFeePerGasWei: string;
  maxPriorityFeePerGasWei: string;
  /** Total fee for the tier at the tier's gas limit, in wei. */
  feeBaseUnits: string;
  /**
   * The L1 data fee inside feeBaseUnits, in wei ('0' when the chain
   * has none). Optional so tiers built without an L1 read keep
   * compiling; deriveFeeTiers always sets it.
   */
  l1FeeWei?: string;
  /**
   * True on an OP-stack chain whose L1 oracle could not be read on
   * any endpoint: feeBaseUnits is then L2-only, and the breakdown
   * must say the L1 data fee is not included rather than implying
   * the total is complete. Optional; deriveFeeTiers always sets it.
   */
  l1FeeUnavailable?: boolean;
}

/**
 * One UTXO fee tier (L-35): the mempool's own rate for a target,
 * in sat/vB — not a multiplier of anything. There is no total fee
 * here: a UTXO total needs the transaction's vsize, which depends
 * on the inputs the preview selects, so the preview plans the fee
 * from the picked tier's rate (planBtcFee) instead of reading a
 * total off the tier. The time estimates are the mempool targets
 * themselves (next block ~10 min, half hour, hour), not measured.
 */
export interface UtxoFeeTier {
  id: FeeTierId;
  label: string;
  /** Estimated inclusion time, seconds (mempool target, not measured). */
  estimatedSeconds: number;
  /** Display label for the estimate, e.g. "~30 min". */
  estimatedLabel: string;
  /** The tier's rate in sat/vB (decimal string, whole satoshis). */
  satPerVByte: string;
}

/**
 * The selection the send preview signs with: the tier's per-gas
 * fees, plus the tier's total fee (feeBaseUnits) so the preview
 * quotes the same total the details step showed — including the L1
 * data fee on OP-stack chains — instead of recomputing an L2-only
 * total from the max fee. feeBaseUnits stays optional so selections
 * built without it (older callers, tests) keep working: the preview
 * falls back to the recompute then.
 */
export type FeeTierSelection = Pick<
  FeeTier,
  'id' | 'label' | 'maxFeePerGasWei' | 'maxPriorityFeePerGasWei'
> & {
  feeBaseUnits?: string;
  l1FeeWei?: string;
};

export const FEE_TIER_ORDER: readonly FeeTierId[] = [
  'slow',
  'standard',
  'fast',
] as const;

const TIER_DEFS: Record<
  FeeTierId,
  {
    label: string;
    estimatedSeconds: number;
    estimatedLabel: string;
    /** Numerator / denominator of the max-fee multiplier. */
    maxFeeNumerator: bigint;
    maxFeeDenominator: bigint;
    /** Priority-fee divisor. */
    priorityDivisor: bigint;
  }
> = {
  slow: {
    label: 'Slow',
    estimatedSeconds: 300,
    estimatedLabel: '~5 min',
    maxFeeNumerator: 1n,
    maxFeeDenominator: 1n,
    priorityDivisor: 10n,
  },
  standard: {
    label: 'Standard',
    estimatedSeconds: 30,
    estimatedLabel: '~30 sec',
    maxFeeNumerator: 3n,
    maxFeeDenominator: 2n,
    priorityDivisor: 5n,
  },
  fast: {
    label: 'Fast',
    estimatedSeconds: 15,
    estimatedLabel: '~15 sec',
    maxFeeNumerator: 2n,
    maxFeeDenominator: 1n,
    priorityDivisor: 2n,
  },
};

/** Live base fee data, as the adapter reports it (wei strings). */
export type FeeTierBase = {
  maxFeePerGasWei: string;
  maxPriorityFeePerGasWei: string;
  /**
   * OP-stack chains only: the live L1 data fee for a native transfer
   * (empty calldata) and for an ERC-20 transfer (68-byte transfer
   * calldata), as read from the chain's GasPriceOracle. Absent on
   * chains with no L1 data fee. When present, deriveFeeTiers adds
   * the matching one to the tier total.
   */
  l1FeeNativeWei?: string;
  l1FeeTokenWei?: string;
  /** True when the L1 oracle could not be read: the tiers are L2-only. */
  l1FeeUnavailable?: boolean;
};

/**
 * A037: hard fee ceilings. An RPC reporting a max fee above
 * 1,000 gwei, or a UTXO rate above 2,000 sat/vB, is treated
 * as a defective/lying source and refused — tiers are never
 * derived by amplifying an unbounded figure (x1.5/x2).
 */
export const MAX_FEE_PER_GAS_WEI = 1_000_000_000_000n;
export const MAX_UTXO_SAT_PER_VBYTE = 2_000n;

export function deriveFeeTiers(
  base: FeeTierBase,
  gasLimit: bigint,
): FeeTier[] {
  const maxFee = BigInt(base.maxFeePerGasWei);
  if (maxFee > MAX_FEE_PER_GAS_WEI) {
    throw new Error(
      'Fee-tier base fee is above the 1000 Gwei ceiling: the network reported an implausible gas price.',
    );
  }
  // A zero max fee is never a tier: a 0 Gwei fee would never confirm,
  // and a zero here means the gas-price read failed or the RPC lied.
  // Reject it loudly instead of deriving three 0 Gwei tiers from it —
  // the adapter turns this into "fee unavailable", never a fake 0.
  if (maxFee === 0n) {
    throw new Error(
      'Fee-tier base fee is zero: the network reported a 0 gas price.',
    );
  }
  const priority = BigInt(base.maxPriorityFeePerGasWei);
  // OP-stack L1 data fee: the token shape carries calldata, so its
  // L1 fee applies whenever the gas limit is above a native transfer
  // (the wallet only ever passes 21,000 or 100,000 here). When the
  // base carries only one of the two, it stands for both.
  const l1Fee =
    base.l1FeeNativeWei === undefined && base.l1FeeTokenWei === undefined
      ? 0n
      : BigInt(
          gasLimit > 21000n
            ? (base.l1FeeTokenWei ?? base.l1FeeNativeWei ?? '0')
            : (base.l1FeeNativeWei ?? '0'),
        );
  return FEE_TIER_ORDER.map((id) => {
    const def = TIER_DEFS[id];
    const tierMaxFee =
      (maxFee * def.maxFeeNumerator) / def.maxFeeDenominator;
    // A priority fee above the tier max fee can never be
    // paid as quoted; clamp it to the max fee.
    const rawPriority = priority / def.priorityDivisor;
    const tierPriority =
      rawPriority > tierMaxFee ? tierMaxFee : rawPriority;
    return {
      id,
      label: def.label,
      estimatedSeconds: def.estimatedSeconds,
      estimatedLabel: def.estimatedLabel,
      maxFeePerGasWei: tierMaxFee.toString(),
      maxPriorityFeePerGasWei: tierPriority.toString(),
      feeBaseUnits: (tierMaxFee * gasLimit + l1Fee).toString(),
      l1FeeWei: l1Fee.toString(),
      l1FeeUnavailable: base.l1FeeUnavailable === true,
    };
  });
}

/**
 * UTXO fee tiers (L-35): the mempool's three rates, as reported —
 * no multipliers, no derivation. The rates are the tiers: fast is
 * the next-block rate, standard the half-hour rate, slow the hour
 * rate, with the mempool targets as the time estimates. A zero or
 * negative rate is rejected loudly (a 0 sat/vB fee would never
 * confirm), and a non-integer rate is rejected too — the adapter
 * already rounds to whole satoshis, so a fraction here means the
 * data did not come from the adapter.
 */
export function deriveUtxoFeeTiers(data: {
  satPerVByte: { fast: string; standard: string; slow: string };
}): UtxoFeeTier[] {
  const UTXO_TIER_DEFS: Record<
    FeeTierId,
    { label: string; estimatedSeconds: number; estimatedLabel: string }
  > = {
    slow: { label: 'Slow', estimatedSeconds: 3600, estimatedLabel: '~60 min' },
    standard: { label: 'Standard', estimatedSeconds: 1800, estimatedLabel: '~30 min' },
    fast: { label: 'Fast', estimatedSeconds: 600, estimatedLabel: '~10 min' },
  };
  return FEE_TIER_ORDER.map((id) => {
    const def = UTXO_TIER_DEFS[id];
    const rate = data.satPerVByte[id];
    if (
      !/^[0-9]+$/.test(rate) ||
      BigInt(rate) === 0n ||
      BigInt(rate) > MAX_UTXO_SAT_PER_VBYTE
    ) {
      throw new Error(
        `UTXO fee-tier rate for ${id} is not a positive whole sat/vB value: ${rate}`,
      );
    }
    return {
      id,
      label: def.label,
      estimatedSeconds: def.estimatedSeconds,
      estimatedLabel: def.estimatedLabel,
      satPerVByte: rate,
    };
  });
}

/**
 * Max-send safety reserve for a fee tier (send-flow fix, Lane A).
 *
 * The L2 part of a send's fee is BOUNDED: the signed transaction
 * can never pay more L2 gas than maxFeePerGas x gasLimit, which is
 * already inside the tier's feeBaseUnits. The ONLY unbounded part
 * is the OP-stack L1 data fee — read once from the GasPriceOracle
 * at estimate time, then moving with the L1 gas price until the
 * transaction lands. Live OP Mainnet sends overshot the estimate
 * twice: the actual fee came in 167,059,310 wei above the estimate
 * once (the total then exceeded a 0.00005 ETH balance by
 * 67,059,310 wei) and the total exceeded the same balance by
 * 19,747,279 wei another time. A live probe (2026-11-29, 4 samples
 * over ~60s) showed the L1 fee itself moving 14.42% in a minute
 * (min 599,840,970 wei, max 686,387,396 wei, spread 86,546,426
 * wei), and the worst observed overshoot (~167e6 wei) is ~2x that
 * 60s spread — the estimate can be wrong by far more than the
 * minute-to-minute move. Falling gas prices make it worse, not
 * better: a lower gas price raises the recomputed Max, so the
 * shortfall grows.
 *
 * The reserve is therefore 1x the tier's L1 fee: it covers the L1
 * fee doubling outright — ~7x the observed 60s spread and ~3.6x
 * the worst observed overshoot (against a ~6e8 wei L1 fee) — while
 * staying tiny next to the balance (a ~6e8 wei L1 fee is ~0.0012%
 * of a 0.00005 ETH balance). It is sized off the L1 fee, not the
 * gas price, so a falling gas price cannot shrink it. On a chain
 * with no L1 fee the reserve is 0 and Max is unchanged. When the
 * tier says the L1 fee is unavailable (l1FeeUnavailable) this
 * reserve is meaningless — the caller must disable Max instead of
 * guessing one.
 */
export function maxSendReserveWei(tier: Pick<FeeTier, 'l1FeeWei'>): bigint {
  return BigInt(tier.l1FeeWei ?? '0');
}

/**
 * Format wei as Gwei with at most `maxDecimals` decimals, trailing
 * zeros trimmed ("58575359" -> "58.58" at 2 decimals). Rounds half
 * up. A priority fee of a few thousand wei is 0.000004709 Gwei — it
 * needs maxDecimals 9 to survive; the default 2 is for max-fee
 * display, where sub-0.01 Gwei precision is noise.
 *
 * Sub-0.01 Gwei values are real, not noise: OP Mainnet's live max
 * fee is ~0.001 Gwei (probed 2026-11-29), and at 2 decimals every
 * tier rounded to "0 Gwei" — a fee that would never confirm, shown
 * as if the network were free. So below 0.01 Gwei at least 4
 * decimals are used (Slow 0.001, Standard 0.0015, Fast 0.0021 stay
 * distinct), and a non-zero value is never allowed to round to
 * "0": decimals extend to 9 until the first significant digit
 * survives. Zero stays "0".
 */
export function formatGwei(wei: string | bigint, maxDecimals = 2): string {
  const raw = typeof wei === 'string' ? BigInt(wei) : wei;
  if (raw === 0n) return '0';
  // Iter60: a negative value rendered "-1.-5000" — the sign
  // belongs to the whole figure, not to each part.
  const sign = raw < 0n ? '-' : '';
  const value = raw < 0n ? -raw : raw;
  let decimals = maxDecimals;
  if (maxDecimals > 0 && value < 10_000_000n) {
    decimals = Math.max(decimals, 4);
  }
  let out = formatGweiAt(value, decimals);
  while (out === '0' && decimals < 9) {
    decimals += 1;
    out = formatGweiAt(value, decimals);
  }
  return `${sign}${out}`;
}

function formatGweiAt(value: bigint, maxDecimals: number): string {
  const whole = value / 1_000_000_000n;
  const remainder = value % 1_000_000_000n;
  if (maxDecimals <= 0 || remainder === 0n) return whole.toString();
  const scale = 10n ** BigInt(maxDecimals);
  // Round half up: add half a unit of the last kept place first.
  const scaled =
    (remainder * scale * 2n + 1_000_000_000n) / (2n * 1_000_000_000n);
  if (scaled >= scale) return (whole + 1n).toString();
  const frac = scaled.toString().padStart(maxDecimals, '0').replace(/0+$/, '');
  return frac === '' ? whole.toString() : `${whole}.${frac}`;
}
