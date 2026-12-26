// P2-A, M2: fee-tier derivation from live base fees + Gwei formatting.
import { describe, expect, it } from 'vitest';
import {
  deriveFeeTiers,
  deriveUtxoFeeTiers,
  formatGwei,
  maxSendReserveWei,
} from './fee-tiers';

describe('deriveFeeTiers', () => {
  // Live-shape base: 58.575359 Gwei max fee, 0.000004709 Gwei priority
  // (ETH estimateFeesPerGas, probed 2026-11-28).
  const base = {
    maxFeePerGasWei: '58575359000',
    maxPriorityFeePerGasWei: '4709',
  };

  it('derives Slow / Standard / Fast at x1 / x1.5 / x2 with priority /10 / /5 / /2', () => {
    const tiers = deriveFeeTiers(base, 21000n);
    expect(tiers.map((tier) => tier.id)).toEqual([
      'slow',
      'standard',
      'fast',
    ]);
    expect(tiers[0]).toMatchObject({
      label: 'Slow',
      estimatedLabel: '~5 min',
      maxFeePerGasWei: '58575359000',
      maxPriorityFeePerGasWei: '470',
      feeBaseUnits: (58575359000n * 21000n).toString(),
    });
    expect(tiers[1]).toMatchObject({
      label: 'Standard',
      estimatedLabel: '~30 sec',
      maxFeePerGasWei: '87863038500',
      maxPriorityFeePerGasWei: '941',
      feeBaseUnits: (87863038500n * 21000n).toString(),
    });
    expect(tiers[2]).toMatchObject({
      label: 'Fast',
      estimatedLabel: '~15 sec',
      maxFeePerGasWei: '117150718000',
      maxPriorityFeePerGasWei: '2354',
      feeBaseUnits: (117150718000n * 21000n).toString(),
    });
  });

  it('uses the token gas limit for the fee when asked', () => {
    const tiers = deriveFeeTiers(base, 100000n);
    expect(tiers[1]?.feeBaseUnits).toBe((87863038500n * 100000n).toString());
  });

  it('keeps a zero priority fee at zero (legacy chain)', () => {
    const tiers = deriveFeeTiers(
      { maxFeePerGasWei: '50000000000', maxPriorityFeePerGasWei: '0' },
      21000n,
    );
    expect(tiers.map((tier) => tier.maxPriorityFeePerGasWei)).toEqual([
      '0',
      '0',
      '0',
    ]);
    expect(tiers[1]?.maxFeePerGasWei).toBe('75000000000');
  });

  it('rejects a zero max fee instead of deriving three 0 Gwei tiers', () => {
    expect(() =>
      deriveFeeTiers(
        { maxFeePerGasWei: '0', maxPriorityFeePerGasWei: '0' },
        21000n,
      ),
    ).toThrow(/zero/i);
  });

  it('adds the L1 data fee to the tier total, native vs token by gas limit', () => {
    // Live-shape OP base (estimateFeesPerGas + GasPriceOracle,
    // probed 2026-11-29): max fee 1,028,660 wei, priority
    // 1,000,000 wei, L1 fee 600,000,000 wei native / 700,000,000
    // wei token (distinct here so the test proves the selection).
    const opBase = {
      maxFeePerGasWei: '1028660',
      maxPriorityFeePerGasWei: '1000000',
      l1FeeNativeWei: '600000000',
      l1FeeTokenWei: '700000000',
    };
    const native = deriveFeeTiers(opBase, 21000n);
    expect(native[0]?.feeBaseUnits).toBe(
      (1028660n * 21000n + 600000000n).toString(),
    );
    expect(native[0]?.l1FeeWei).toBe('600000000');
    expect(native[0]?.l1FeeUnavailable).toBe(false);
    const token = deriveFeeTiers(opBase, 100000n);
    expect(token[0]?.feeBaseUnits).toBe(
      (1028660n * 100000n + 700000000n).toString(),
    );
    expect(token[0]?.l1FeeWei).toBe('700000000');
  });

  it('the L1 fee breaks exact division: the sign gas price is maxFeePerGasWei, not fee / gas limit', () => {
    // Merge-time regression (2026-11-29): the tier total is
    // maxFeePerGas x gasLimit PLUS the L1 data fee, so it is not an
    // exact multiple of the gas limit — the old sign path recovered
    // the gas price by dividing the total by 21000 / 100000 and
    // threw 'Fee quote does not match a 21000-gas transfer' on every
    // OP-stack send. The gas price to sign with is the tier's
    // maxFeePerGasWei; the L1 fee is not part of the signed
    // transaction's gasPrice.
    const opBase = {
      maxFeePerGasWei: '1028660',
      maxPriorityFeePerGasWei: '1000000',
      l1FeeNativeWei: '600000000',
      l1FeeTokenWei: '700000000',
    };
    const native = deriveFeeTiers(opBase, 21000n);
    const tier = native[1]!;
    // The total is NOT an exact multiple of 21000 (the L1 fee
    // breaks it) — dividing would not recover the gas price.
    expect(BigInt(tier.feeBaseUnits) % 21000n).not.toBe(0n);
    // Subtracting the L1 fee recovers exactly maxFeePerGas x 21000.
    expect(BigInt(tier.feeBaseUnits) - BigInt(tier.l1FeeWei ?? '0')).toBe(
      BigInt(tier.maxFeePerGasWei) * 21000n,
    );
    const token = deriveFeeTiers(opBase, 100000n);
    const tokenTier = token[1]!;
    // The token L1 fee (700,000,000) happens to be a multiple of
    // 100000, so the total divides exactly — but the division recovers
    // an INFLATED gas price (maxFeePerGas + l1Fee / 100000), not the
    // real one. Either way the division does not recover the gas price.
    expect(BigInt(tokenTier.feeBaseUnits) / 100000n).not.toBe(
      BigInt(tokenTier.maxFeePerGasWei),
    );
    expect(
      BigInt(tokenTier.feeBaseUnits) - BigInt(tokenTier.l1FeeWei ?? '0'),
    ).toBe(BigInt(tokenTier.maxFeePerGasWei) * 100000n);
  });

  it('marks L2-only totals when the L1 oracle could not be read', () => {
    const tiers = deriveFeeTiers(
      {
        maxFeePerGasWei: '1028660',
        maxPriorityFeePerGasWei: '1000000',
        l1FeeUnavailable: true,
      },
      21000n,
    );
    expect(tiers[0]?.feeBaseUnits).toBe((1028660n * 21000n).toString());
    expect(tiers[0]?.l1FeeWei).toBe('0');
    expect(tiers[0]?.l1FeeUnavailable).toBe(true);
  });

  it('keeps the OP tiers distinct and non-zero in Gwei', () => {
    const tiers = deriveFeeTiers(
      { maxFeePerGasWei: '1028660', maxPriorityFeePerGasWei: '1000000' },
      21000n,
    );
    expect(tiers.map((tier) => formatGwei(tier.maxFeePerGasWei))).toEqual([
      '0.001',
      '0.0015',
      '0.0021',
    ]);
  });
});

describe('deriveUtxoFeeTiers', () => {
  // L-35: the mempool rates ARE the tiers — no multipliers, no
  // derivation. Fast is the next-block rate, standard the half-hour
  // rate, slow the hour rate.
  it('passes the mempool rates through as the tiers, with the mempool time targets', () => {
    const tiers = deriveUtxoFeeTiers({
      satPerVByte: { fast: '12', standard: '8', slow: '4' },
    });
    expect(tiers.map((tier) => tier.id)).toEqual([
      'slow',
      'standard',
      'fast',
    ]);
    expect(tiers[0]).toEqual({
      id: 'slow',
      label: 'Slow',
      estimatedSeconds: 3600,
      estimatedLabel: '~60 min',
      satPerVByte: '4',
    });
    expect(tiers[1]).toEqual({
      id: 'standard',
      label: 'Standard',
      estimatedSeconds: 1800,
      estimatedLabel: '~30 min',
      satPerVByte: '8',
    });
    expect(tiers[2]).toEqual({
      id: 'fast',
      label: 'Fast',
      estimatedSeconds: 600,
      estimatedLabel: '~10 min',
      satPerVByte: '12',
    });
  });

  it('rejects a zero, fractional or non-numeric rate', () => {
    for (const satPerVByte of [
      { fast: '0', standard: '8', slow: '4' },
      { fast: '12.5', standard: '8', slow: '4' },
      { fast: '12', standard: '', slow: '4' },
      { fast: '12', standard: '8', slow: '-1' },
    ]) {
      expect(() => deriveUtxoFeeTiers({ satPerVByte })).toThrow(
        /positive whole/,
      );
    }
  });
});

describe('maxSendReserveWei', () => {
  // Live OP Mainnet shape, probed 2026-11-29: maxFeePerGas
  // 1,019,844 wei; L1 fee min 599,840,970 wei over 4 samples in
  // ~60s (max 686,387,396, spread 86,546,426 = 14.42% of min).
  // Balance 0.00005 ETH — the balance of the live sends that
  // failed for insufficient funds.
  const opBase = {
    maxFeePerGasWei: '1019844',
    maxPriorityFeePerGasWei: '1000000',
    l1FeeNativeWei: '599840970',
    l1FeeTokenWei: '686387396',
  };
  const balance = 50000000000000n;

  it('leaves a reserve equal to the L1 fee: Max = balance - fee - L1 fee', () => {
    const standard = deriveFeeTiers(opBase, 21000n)[1]!;
    // Standard tier: maxFee 1,529,766 wei x 21000 + L1 599,840,970.
    expect(standard.feeBaseUnits).toBe('32724926970');
    expect(maxSendReserveWei(standard)).toBe(599840970n);
    const max =
      balance -
      BigInt(standard.feeBaseUnits) -
      maxSendReserveWei(standard);
    expect(max).toBe(49966675232060n);
  });

  it('keeps a Max send within the balance across the observed fee range', () => {
    const standard = deriveFeeTiers(opBase, 21000n)[1]!;
    const max =
      balance -
      BigInt(standard.feeBaseUnits) -
      maxSendReserveWei(standard);
    // The L2 part is bounded by maxFeePerGas x gasLimit, so only
    // the L1 fee can move: actual fee = L2 + actual L1.
    const l2Fee = BigInt(standard.maxFeePerGasWei) * 21000n;
    const l1Estimate = BigInt(standard.l1FeeWei ?? '0');
    // Overshoots above the estimate seen in live sends, the L1
    // fee's own 60s move (min -> max sample), and a full doubling
    // of the L1 fee — the case the reserve is sized for.
    const actualL1Fees = [
      l1Estimate + 19747279n,
      l1Estimate + 67059310n,
      l1Estimate + 167059310n,
      686387396n,
      l1Estimate * 2n,
    ];
    for (const actualL1 of actualL1Fees) {
      expect(max + (l2Fee + actualL1)).toBeLessThanOrEqual(balance);
    }
    // At exactly a doubled L1 fee the total lands exactly on the
    // balance — the reserve is fully used, never exceeded.
    expect(max + (l2Fee + l1Estimate * 2n)).toBe(balance);
    // Without the reserve (the old Max = balance - fee) the worst
    // observed overshoot already breaks the balance — the fix is
    // what keeps the send inside it.
    const oldMax = balance - BigInt(standard.feeBaseUnits);
    expect(oldMax + (l2Fee + l1Estimate + 167059310n)).toBeGreaterThan(
      balance,
    );
  });

  it('is zero on a chain with no L1 fee, leaving Max unchanged', () => {
    const standard = deriveFeeTiers(
      { maxFeePerGasWei: '58575359000', maxPriorityFeePerGasWei: '4709' },
      21000n,
    )[1]!;
    expect(standard.l1FeeWei).toBe('0');
    expect(maxSendReserveWei(standard)).toBe(0n);
    expect(
      balance - BigInt(standard.feeBaseUnits) - maxSendReserveWei(standard),
    ).toBe(balance - BigInt(standard.feeBaseUnits));
    // A tier built without an L1 read at all also reserves nothing.
    expect(maxSendReserveWei({})).toBe(0n);
    expect(maxSendReserveWei({ l1FeeWei: '0' })).toBe(0n);
  });
});

describe('formatGwei', () => {
  it('formats whole and fractional Gwei at 2 decimals', () => {
    expect(formatGwei('50000000000')).toBe('50');
    expect(formatGwei('58575359000')).toBe('58.58');
    expect(formatGwei('58575359')).toBe('0.06');
  });

  it('keeps tiny priority fees exact at 9 decimals', () => {
    expect(formatGwei('4709', 9)).toBe('0.000004709');
    expect(formatGwei('0', 9)).toBe('0');
  });

  it('carries over when rounding crosses a whole Gwei', () => {
    expect(formatGwei('999999999')).toBe('1');
  });

  it('never rounds a non-zero sub-0.01 Gwei value to "0"', () => {
    // OP Mainnet live max fees, probed 2026-11-29: Slow 0.001028,
    // Standard 0.001542, Fast 0.002057 Gwei — at 2 decimals every
    // one of these read "0 Gwei" on the fee-speed tiers.
    expect(formatGwei('1028660')).toBe('0.001');
    expect(formatGwei('1542990')).toBe('0.0015');
    expect(formatGwei('2057320')).toBe('0.0021');
    expect(formatGwei('5000')).toBe('0.00001');
    expect(formatGwei('1')).toBe('0.000000001');
    expect(formatGwei('0')).toBe('0');
  });
});

describe('iter60 formatGwei sign', () => {
  it('puts the sign on the whole figure', () => {
    expect(formatGwei('-1500000000')).toBe('-1.5');
    expect(formatGwei(-1n)).toBe('-0.000000001');
    expect(formatGwei('-50000000000')).toBe('-50');
  });
});

describe('A037 fee ceilings', () => {
  it('refuses an RPC max fee above 1000 gwei instead of amplifying it', () => {
    expect(() =>
      deriveFeeTiers(
        {
          maxFeePerGasWei: '50000000000000',
          maxPriorityFeePerGasWei: '1000000000',
        },
        21000n,
      ),
    ).toThrow(/ceiling/);
  });

  it('clamps a priority fee above the tier max fee', () => {
    const tiers = deriveFeeTiers(
      {
        maxFeePerGasWei: '1000000000',
        maxPriorityFeePerGasWei: '5000000000',
      },
      21000n,
    );
    for (const tier of tiers) {
      expect(BigInt(tier.maxPriorityFeePerGasWei)).toBeLessThanOrEqual(
        BigInt(tier.maxFeePerGasWei),
      );
    }
  });

  it('refuses UTXO rates above 2000 sat/vB', () => {
    expect(() =>
      deriveUtxoFeeTiers({
        satPerVByte: { fast: '5000', standard: '100', slow: '10' },
      }),
    ).toThrow();
  });
});
