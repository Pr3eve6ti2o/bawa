import { describe, expect, it } from 'vitest';
import {
  decimalToBaseUnits,
  formatListAmountWithSymbol,
  formatMachineAmount,
  formatNativeAmount,
  formatNativeAmountCapped,
  formatNativeWithSymbol,
  normaliseDecimalAmountText,
  tryBigInt,
} from './chain-amount-format';

describe('formatNativeAmount', () => {
  it('formats zero', () => {
    expect(formatNativeAmount('0', 8)).toBe('0');
  });

  it('formats one satoshi', () => {
    expect(formatNativeAmount('1', 8)).toBe('0.00000001');
  });

  it('formats one whole unit', () => {
    expect(formatNativeAmount('100000000', 8)).toBe('1');
    expect(formatNativeAmount('1000000000000000000', 18)).toBe('1');
    expect(formatNativeAmount('1000000', 6)).toBe('1');
  });

  it('trims trailing zeros but keeps significant decimals', () => {
    expect(formatNativeAmount('123456789', 8)).toBe('1.23456789');
    expect(formatNativeAmount('1234567890123456789', 18)).toBe(
      '1.234567890123456789',
    );
    expect(formatNativeAmount('150000000', 8)).toBe('1.5');
  });

  it('groups thousands in the integer part', () => {
    expect(formatNativeAmount('12345678900000000', 8)).toBe('123,456,789');
    expect(formatNativeAmount('1234567000000000000000000', 18)).toBe(
      '1,234,567',
    );
  });

  it('throws on non-integer, negative or empty input', () => {
    expect(() => formatNativeAmount('1.5', 8)).toThrow(/integer/);
    expect(() => formatNativeAmount('-1', 8)).toThrow(/integer/);
    expect(() => formatNativeAmount('', 8)).toThrow(/integer/);
    expect(() => formatNativeAmount('abc', 8)).toThrow(/integer/);
  });

  it('rejects decimals above 255 (padStart bound, Lane B C12)', () => {
    expect(() => formatNativeAmount('1', 256)).toThrow(/255/);
    expect(formatNativeAmount('1', 255)).toBe('0.' + '0'.repeat(254) + '1');
  });

  it('appends the symbol', () => {
    expect(formatNativeWithSymbol('150000000', 8, 'BTC')).toBe('1.5 BTC');
  });
});

describe('formatNativeAmountCapped (iter59)', () => {
  it('never reads nonzero dust as zero', () => {
    expect(formatNativeAmountCapped('100', 9, 6)).toBe('0.0000001');
    expect(formatNativeAmountCapped('123', 9, 6)).toBe('0.00000012');
    expect(formatNativeAmountCapped('0', 9, 6)).toBe('0');
  });

  it('trims trailing zeros and truncates, never rounds up', () => {
    expect(formatNativeAmountCapped('11000001', 7, 6)).toBe('1.1');
    expect(formatNativeAmountCapped('1999999', 6, 6)).toBe('1.999999');
  });
});

describe('formatListAmountWithSymbol', () => {
  it('caps the fraction at 6 decimals, truncating never rounding up', () => {
    // The live 18-decimal rows that wrapped at 390 px (S1 L1).
    expect(
      formatListAmountWithSymbol('4774551794456062094343', 18, 'ETH'),
    ).toBe('4,774.551794 ETH');
    expect(
      formatListAmountWithSymbol('2854912749994', 18, 'ETH'),
    ).toBe('0.000002 ETH');
    expect(
      formatListAmountWithSymbol('1500000000000000000', 18, 'ETH'),
    ).toBe('1.5 ETH');
  });

  it('keeps short amounts exact', () => {
    expect(formatListAmountWithSymbol('0', 18, 'ETH')).toBe('0 ETH');
    expect(formatListAmountWithSymbol('1136601177', 6, 'USDC')).toBe(
      '1,136.601177 USDC',
    );
    expect(formatListAmountWithSymbol('500000', 6, 'MNT')).toBe('0.5 MNT');
  });

  it('never renders a funded dust balance as zero', () => {
    expect(formatListAmountWithSymbol('122900000', 18, 'ETH')).toBe(
      '0.00000000012 ETH',
    );
    expect(formatListAmountWithSymbol('2900400000', 18, 'BNB')).toBe(
      '0.0000000029 BNB',
    );
  });
});

describe('decimalToBaseUnits', () => {
  it('converts exact decimal amounts without floats', () => {
    expect(decimalToBaseUnits('1.5', 18)).toBe('1500000000000000000');
    expect(decimalToBaseUnits('0.00000001', 8)).toBe('1');
    expect(decimalToBaseUnits('0', 6)).toBe('0');
    expect(decimalToBaseUnits('12', 6)).toBe('12000000');
    expect(decimalToBaseUnits('.5', 18)).toBe('500000000000000000');
    expect(decimalToBaseUnits('5.', 6)).toBe('5000000');
  });

  it('accepts pasted grouped amounts and a leading plus', () => {
    expect(decimalToBaseUnits('1,000', 6)).toBe('1000000000');
    expect(decimalToBaseUnits('1 000', 6)).toBe('1000000000');
    expect(decimalToBaseUnits('1,000.5', 6)).toBe('1000500000');
    expect(decimalToBaseUnits('1\u00a0000.5', 6)).toBe('1000500000');
    expect(decimalToBaseUnits('+5', 6)).toBe('5000000');
    expect(decimalToBaseUnits('+.5', 6)).toBe('500000');
  });

  it('reads a typed decimal comma as a paste of it already did (iter76)', () => {
    expect(decimalToBaseUnits('0,5', 6)).toBe('500000');
    expect(decimalToBaseUnits('1,50', 6)).toBe('1500000');
    expect(decimalToBaseUnits(',5', 6)).toBe('500000');
    expect(decimalToBaseUnits('1,000', 6)).toBe('1000000000');
  });

  it('folds local-script digits to the same value (iter76)', () => {
    expect(decimalToBaseUnits('\u0660\u066b\u0665', 6)).toBe('500000');
    expect(decimalToBaseUnits('\uff10.\uff15', 6)).toBe('500000');
    expect(decimalToBaseUnits('\u0967\u0968', 6)).toBe('12000000');
    expect(decimalToBaseUnits('\u0661\u066c\u0660\u0660\u0660', 6)).toBe('1000000000');
  });

  it('refuses mixed comma forms instead of guessing', () => {
    expect(decimalToBaseUnits('1.000,5', 6)).toBeNull();
    expect(decimalToBaseUnits('12,34,567', 6)).toBeNull();
    expect(decimalToBaseUnits('1 00', 6)).toBeNull();
    expect(decimalToBaseUnits('0,555', 6)).toBeNull();
  });

  it('returns null for invalid or over-precise amounts', () => {
    expect(decimalToBaseUnits('abc', 18)).toBeNull();
    expect(decimalToBaseUnits('-1', 18)).toBeNull();
    expect(decimalToBaseUnits('1.234567891', 8)).toBeNull();
    expect(decimalToBaseUnits('', 18)).toBeNull();
    expect(decimalToBaseUnits('.', 18)).toBeNull();
  });
});

describe('normaliseDecimalAmountText', () => {
  it('normalises typed amounts for display', () => {
    expect(normaliseDecimalAmountText('.5')).toBe('0.5');
    expect(normaliseDecimalAmountText('5.')).toBe('5');
    expect(normaliseDecimalAmountText('00.50')).toBe('0.50');
    expect(normaliseDecimalAmountText(' 12 ')).toBe('12');
    expect(normaliseDecimalAmountText('abc')).toBe('abc');
    expect(normaliseDecimalAmountText('1,000.50')).toBe('1000.50');
    expect(normaliseDecimalAmountText('+5')).toBe('5');
    expect(normaliseDecimalAmountText('0,5')).toBe('0.5');
  });
});

describe('tryBigInt', () => {
  it('parses ordinary integer strings and refuses malformed ones', () => {
    expect(tryBigInt('0')).toBe(0n);
    expect(tryBigInt('123456789')).toBe(123456789n);
    expect(tryBigInt('')).toBeNull();
    expect(tryBigInt('-1')).toBeNull();
    expect(tryBigInt('1.5')).toBeNull();
  });

  it('refuses digit strings beyond the 1,000-digit bound (iteration 38)', () => {
    expect(tryBigInt('9'.repeat(1_000))).not.toBeNull();
    expect(tryBigInt('9'.repeat(1_001))).toBeNull();
    expect(tryBigInt('9'.repeat(100_000))).toBeNull();
  });
});

describe('formatMachineAmount (A1)', () => {
  it('never groups, at any size', () => {
    expect(formatMachineAmount('1000500000', 6)).toBe('1000.5');
    expect(formatMachineAmount('12345678900000000', 8)).toBe('123456789');
    expect(formatMachineAmount('3344000000000000', 18)).toBe('0.003344');
    expect(formatMachineAmount('0', 6)).toBe('0');
  });
});
