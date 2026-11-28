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
// (21,000 native, 100,000 ERC-20) — the same gas limits the send
// path already quotes at — PLUS the chain's L1 data fee when the
// base carries one (OP-stack L2s: the L2 gas price is only part of
// what the send costs; the L1 fee is read live from the chain's
// GasPriceOracle by the adapter, so the tier total is the whole fee,
// never the L2 part shown as the whole).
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

export function deriveFeeTiers(
  base: FeeTierBase,
  gasLimit: bigint,
): FeeTier[] {
  const maxFee = BigInt(base.maxFeePerGasWei);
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
    const tierPriority = priority / def.priorityDivisor;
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
  const value = typeof wei === 'string' ? BigInt(wei) : wei;
  if (value === 0n) return '0';
  let decimals = maxDecimals;
  if (maxDecimals > 0 && value < 10_000_000n) {
    decimals = Math.max(decimals, 4);
  }
  let out = formatGweiAt(value, decimals);
  while (out === '0' && decimals < 9) {
    decimals += 1;
    out = formatGweiAt(value, decimals);
  }
  return out;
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
