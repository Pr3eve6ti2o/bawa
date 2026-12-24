import type { ChainId } from '../engine/boundary';
import { CHAIN_DECIMALS, formatNativeWithSymbol, tryBigInt } from './chain-amount-format';
import { chainConfig } from './chains';
import { formatGwei, type FeeTier } from './fee-tiers';
import { isEvmTxChain } from '../engine/watch-only-families';

type FeeDisplay =
  | { kind: 'amount'; feeBaseUnits: string }
  | { kind: 'rate'; rateText: string }
  | { kind: 'unknown' };

export function describeFeeEstimate(input: {
  unit: string;
  feeBaseUnits: string;
  feeUnknown?: boolean;
}): FeeDisplay {
  if (input.feeUnknown === true) return { kind: 'unknown' };
  if (
    input.unit === 'sat/vB' ||
    input.unit.toLowerCase().includes('energy')
  ) {
    return { kind: 'rate', rateText: `${input.feeBaseUnits} ${input.unit}` };
  }
  return { kind: 'amount', feeBaseUnits: input.feeBaseUnits };
}

/**
 * Fee breakdown for the Send review screen (P2-A, M3): the total
 * stays visible by default and the composition opens on expand
 * (<details> in send-review.tsx). Fees are shown in the native token,
 * not Gwei — except the EVM max/priority fees, which the mined
 * pattern quotes in Gwei and which are the gas price itself, not the
 * total. Every row comes from a live figure the caller passes in:
 * the picked tier, the preview fee, or the details-step estimate.
 * Nothing is invented: a row with no live figure is omitted, and a
 * chain with no known fee (TON) gets no breakdown at all.
 */
export type FeeBreakdownRow = { label: string; value: string };

export function buildFeeBreakdown(input: {
  chain: ChainId;
  isToken: boolean;
  /** The picked fee tier, when the chain is EVM and tiers loaded. */
  tier: FeeTier | null;
  /** The preview's fee, in the chain's base units. */
  feeBaseUnits: string;
  /**
   * W-02: the gas limit the preview estimated (eth_estimateGas plus
   * the margin), as a decimal string. Absent, the breakdown falls
   * back to the fixed limits (21,000 native, 100,000 token) — the
   * same fallback the preview uses when no estimate was available.
   */
  gasLimitBaseUnits?: string;
  /** TON only: the fee is unknown at preview time. */
  feeUnknown?: boolean;
  /** SOL token sends: the rent for the recipient token account ('0' when none). */
  rentBaseUnits?: string;
  /**
   * TRON token sends: the energy the preview fee was priced at, and
   * whether it came from the live simulation (true) or the verified
   * upper bound (false). Omitted when unknown — the row is then left
   * off rather than showing a guessed figure (the old hardcoded
   * "65,000 (upper bound)" was wrong for first-time recipients:
   * audit W-10 measured 130,285).
   */
  energyUnits?: string;
  energyLive?: boolean;
  /**
   * The details-step estimate's rate, when the fee is a rate rather
   * than an amount: the sat/vB rate (BTC/LTC/DOGE) or the SUN-per-
   * unit energy fee (TRON native). Omitted for token sends, whose
   * estimate is already a total.
   */
  rateBaseUnits?: string;
  rateUnit?: string;
}): FeeBreakdownRow[] {
  if (input.feeUnknown === true) return [];
  const symbol = chainConfig(input.chain).symbol;
  const decimals = CHAIN_DECIMALS[input.chain];

  // EVM: gas limit, max fee and (when the tier reports one) priority
  // fee. W-01: the max fee IS a max now — the signer builds a type-2
  // transaction whose fee is base fee plus tip, capped at this max
  // (before W-01 the legacy transaction paid the whole "max" as its
  // gas price, so the label was wrong). W-02: the gas limit is the
  // preview's estimate, not the fixed 21,000 / 100,000. Without a
  // tier the max fee is the gas price recovered from the preview fee
  // by the same exact division the signer uses; a fee that does not
  // divide exactly omits the row rather than showing a rounded gas
  // price as fact.
  if (isEvmTxChain(input.chain)) {
    // C-L06: the gas limit comes from the preview as a string — a
    // malformed value falls back to the fixed limits (the same
    // fallback as an absent estimate), never a throw inside BigInt().
    const gasLimit =
      input.gasLimitBaseUnits !== undefined
        ? (tryBigInt(input.gasLimitBaseUnits) ??
          (input.isToken ? 100000n : 21000n))
        : input.isToken
          ? 100000n
          : 21000n;
    const rows: FeeBreakdownRow[] = [
      {
        label: 'Gas limit',
        value: gasLimit.toLocaleString('en-GB'),
      },
    ];
    if (input.tier !== null) {
      rows.push({
        label: 'Max fee',
        value: `${formatGwei(input.tier.maxFeePerGasWei)} Gwei`,
      });
      // Row 2.19: the per-gas cap alone does not tell the user the
      // most this send can cost. Total cap = gas limit x max fee;
      // display only (the signer already caps at maxFeePerGas), and
      // a malformed tier figure omits the row.
      const maxFeeWei = tryBigInt(input.tier.maxFeePerGasWei);
      if (maxFeeWei !== null) {
        rows.push({
          label: 'Fee cap (most you can pay)',
          value: formatNativeWithSymbol(
            (gasLimit * maxFeeWei).toString(),
            decimals,
            symbol,
          ),
        });
      }
      // C-L06: a malformed priority fee omits the row instead of
      // throwing inside BigInt().
      const priorityFee = tryBigInt(input.tier.maxPriorityFeePerGasWei);
      if (priorityFee !== null && priorityFee > 0n) {
        rows.push({
          label: 'Priority fee',
          value: `${formatGwei(input.tier.maxPriorityFeePerGasWei, 9)} Gwei`,
        });
      }
      // Send-fix merge (2026-11-29): when the L1 data fee could not be
      // estimated, the total does not include it — say so, rather than
      // letting the total read as complete. (Lane C exposes
      // l1FeeUnavailable on FeeTier for exactly this.)
      if (input.tier.l1FeeUnavailable === true) {
        rows.push({
          label: 'L1 data fee',
          value: 'Not included — could not be estimated',
        });
      }
    } else {
      // C-L06: a malformed fee omits the row instead of throwing
      // inside BigInt() (same as a fee that does not divide exactly).
      const fee = tryBigInt(input.feeBaseUnits);
      if (fee !== null && fee % gasLimit === 0n) {
        rows.push({
          label: 'Max fee',
          value: `${formatGwei(fee / gasLimit)} Gwei`,
        });
        // Row 2.19: without a tier the preview fee IS the cap
        // (gas limit x recovered gas price) — name it as such.
        rows.push({
          label: 'Fee cap (most you can pay)',
          value: formatNativeWithSymbol(fee.toString(), decimals, symbol),
        });
      }
    }
    return rows;
  }

  // Bitcoin family: the rate the plan used, plus the planned fee.
  if (
    (input.chain === 'btc' ||
      input.chain === 'ltc' ||
      input.chain === 'doge') &&
    input.rateBaseUnits !== undefined &&
    input.rateUnit !== undefined
  ) {
    return [
      { label: 'Fee rate', value: `${input.rateBaseUnits} ${input.rateUnit}` },
      {
        label: 'Planned fee',
        value: formatNativeWithSymbol(
          input.feeBaseUnits,
          decimals,
          symbol,
        ),
      },
    ];
  }

  // Solana: the 5,000-lamport base fee, plus the rent when a token
  // send creates the recipient's token account.
  if (input.chain === 'sol') {
    const rows: FeeBreakdownRow[] = [
      {
        label: 'Base fee',
        value: `${input.feeBaseUnits} lamports (${formatNativeWithSymbol(input.feeBaseUnits, decimals, symbol)})`,
      },
    ];
    // C-L06: a malformed rent omits the row instead of throwing
    // inside BigInt().
    const rentBaseUnits = input.rentBaseUnits;
    const rent =
      rentBaseUnits === undefined ? null : tryBigInt(rentBaseUnits);
    if (rentBaseUnits !== undefined && rent !== null && rent > 0n) {
      rows.push({
        label: 'Account rent',
        value: formatNativeWithSymbol(
          rentBaseUnits,
          decimals,
          symbol,
        ),
      });
    }
    return rows;
  }

  // TRON native: the fee is an energy rate, not an amount — show the
  // rate. A TRON token send quotes the energy the preview was priced
  // at (live simulation or the verified upper bound); with no figure
  // the row is omitted, never guessed.
  if (input.chain === 'trx') {
    if (input.isToken) {
      if (input.energyUnits === undefined) return [];
      // Iter40: Number() rendered a malformed figure as NaN
      // and a huge one as Infinity in the fee row read before
      // signing. Exact grouped digits for a plain digit
      // string; a malformed figure omits the row, as when the
      // figure is absent — never guessed.
      if (
        input.energyUnits.length > 1_000 ||
        !/^\d+$/.test(input.energyUnits)
      ) {
        return [];
      }
      const grouped = BigInt(input.energyUnits)
        .toString()
        .replace(/\B(?=(\d{3})+(?!\d))/g, ',');
      return [
        {
          label: 'Energy estimate',
          value: `${grouped} (${input.energyLive === true ? 'live estimate' : 'upper bound'})`,
        },
      ];
    }
    if (
      input.rateBaseUnits !== undefined &&
      input.rateUnit !== undefined
    ) {
      return [
        {
          label: 'Energy fee',
          value: `${input.rateBaseUnits} ${input.rateUnit}`,
        },
      ];
    }
    return [];
  }

  // TON and every other chain: no breakdown — the fee is unknown
  // (TON) or the total already says everything there is.
  return [];
}

