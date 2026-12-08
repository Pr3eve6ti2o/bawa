/**
 * ROUND_HALF_UP means nearest, ties away from zero (1.005 goes to 1.01);
 * precision is significant digits, currency scale is fractional digits —
 * they are different settings.
 */

import {
  multiplyByPowerOfTen,
  multiplyParts,
  parseDecimalString,
  toFixedHalfUp,
} from './decimal';

// Display/fiat only: never use these results as transaction or adapter inputs.
const MAX_SAFE_MINOR_UNITS = 9_007_199_254_740_991n;
const MAX_DECIMAL_PLACES = 1_000_000_000;
const MAX_DISPLAY_DECIMAL_PLACES = 100;
// Bound the digit strings used in BigInt decimal arithmetic: an
// unbounded digit string is unbounded CPU (100k digits measured at
// ~7s). 1,000 digits is >12x the largest real value (a 256-bit
// integer, 78 digits).
const MAX_INTEGER_STRING_LENGTH = 1_000;

const MONEY_ERROR_MESSAGES = {
  integerString: (label: string): string =>
    `${label} must be a non-negative integer string of at most ${MAX_INTEGER_STRING_LENGTH} digits`,
  decimalPlaces: (label: string): string =>
    `${label} must be a safe non-negative integer at most ${MAX_DECIMAL_PLACES}`,
  displayDecimalPlaces:
    `displayDecimals must be a safe non-negative integer at most ${MAX_DISPLAY_DECIMAL_PLACES}`,
  safeMinorUnits: (label: string): string =>
    `${label} must be a safe non-negative integer`,
  usdAmount:
    'USD amount must be a non-negative decimal string with two fractional digits',
  symbol: 'symbol must be a non-empty string',
  minorUnitsList:
    'minorUnitsList must be an array of safe non-negative integers',
  sumFiatUSDTotal: 'sumFiatUSD total exceeds the safe integer range',
} as const;

// The arithmetic in ./decimal is exact BigInt, so no precision
// setting is needed: the 2,000-digit Decimal clone this replaced
// existed only to keep the same operations exact.

function assertIntegerString(value: string, label: string): void {
  if (
    typeof value !== 'string' ||
    value.length === 0 ||
    value.length > MAX_INTEGER_STRING_LENGTH ||
    /[^0-9]/.test(value)
  ) {
    throw new Error(MONEY_ERROR_MESSAGES.integerString(label));
  }
}

function assertDecimalPlaces(value: number, label: string): void {
  if (
    !Number.isSafeInteger(value) ||
    value < 0 ||
    value > MAX_DECIMAL_PLACES
  ) {
    throw new Error(MONEY_ERROR_MESSAGES.decimalPlaces(label));
  }
}

function assertDisplayDecimalPlaces(value: number): void {
  if (
    !Number.isSafeInteger(value) ||
    value < 0 ||
    value > MAX_DISPLAY_DECIMAL_PLACES
  ) {
    throw new Error(MONEY_ERROR_MESSAGES.displayDecimalPlaces);
  }
}

function assertSafeMinorUnits(value: number, label: string): void {
  if (!Number.isSafeInteger(value) || value < 0) {
    throw new Error(MONEY_ERROR_MESSAGES.safeMinorUnits(label));
  }
}

function formatUsdDecimal(amount: string): string {
  if (
    typeof amount !== 'string' ||
    /^[0-9]+\.[0-9]{2}$/.exec(amount)?.[0] !== amount
  ) {
    throw new Error(MONEY_ERROR_MESSAGES.usdAmount);
  }

  const grouped = amount.replace(/^[0-9]+/, (integerPart) =>
    integerPart.replace(/\B(?=(\d{3})+(?!\d))/g, ','),
  );
  return `$${grouped}`;
}

export function formatFeePreview(
  valueBaseUnits: string,
  decimals: number,
  symbol: string,
  displayDecimals = 6,
  // Adaptive precision (send-fix merge, 2026-11-29): opt-in ONLY.
  // The default path keeps the exact displayDecimals contract (the
  // seeded BigInt oracle in money.test.ts verifies it). When true, a
  // non-zero fee never displays as "0": OP Mainnet fees are ~2.5e10
  // wei = 0.0000000255 ETH, which rounds to "0" at the default 6
  // decimals, so the display widens until the first significant
  // digit shows (capped at 12 decimals). Mirrors the adaptive
  // formatGwei in wallet/fee-tiers.ts. Only the Send amount-screen
  // fee preview opts in.
  adaptivePrecision = false,
): string {
  assertIntegerString(valueBaseUnits, 'valueBaseUnits');
  assertDecimalPlaces(decimals, 'decimals');
  assertDisplayDecimalPlaces(displayDecimals);

  if (typeof symbol !== 'string' || symbol.trim().length === 0) {
    throw new Error(MONEY_ERROR_MESSAGES.symbol);
  }

  // Power-of-ten division preserves the input's significant digits.
  const formatAt = (precision: number): string => {
    const fixed = toFixedHalfUp(
      multiplyByPowerOfTen(parseDecimalString(valueBaseUnits), -decimals),
      precision,
    );
    return fixed.includes('.')
      ? fixed.replace(/0+$/, '').replace(/\.$/, '')
      : fixed;
  };

  if (!adaptivePrecision) return `${formatAt(displayDecimals)} ${symbol}`;

  let precision = displayDecimals;
  let amount = formatAt(precision);
  while (
    amount === '0' &&
    valueBaseUnits !== '0' &&
    precision < 12
  ) {
    precision += 2;
    amount = formatAt(precision);
  }

  return `${amount} ${symbol}`;
}

/**
 * Fiat minor units for a balance at a price, or null when the exact
 * result is not a safe non-negative integer (L-28: the old throw
 * above MAX_SAFE_INTEGER escaped the unguarded prices.ts call sites
 * — portfolioTotal and fiatValueForPricedBalance — and would have
 * crashed the dashboard hero for a single huge balance; the screens
 * already caught it and showed nothing, so null is the same outcome
 * everywhere, without the throw). Invalid inputs still throw: a
 * malformed balance or price is a caller bug, not an unpriceable
 * value. USD-only: the price side is always USD (audit-2 G-08,
 * multi-currency, still open) — this function converts, it does not
 * choose the currency.
 */
export function fiatMinorUnits(
  balanceBaseUnits: string,
  chainDecimals: number,
  priceMinorUnitsPerWhole: string,
): number | null {
  assertIntegerString(balanceBaseUnits, 'balanceBaseUnits');
  assertDecimalPlaces(chainDecimals, 'chainDecimals');
  assertIntegerString(priceMinorUnitsPerWhole, 'priceMinorUnitsPerWhole');

  // Exact BigInt arithmetic (no precision setting, no JS numbers):
  // balance / 10^chainDecimals * price, rounded half-up to an integer.
  const roundedMinorUnits = toFixedHalfUp(
    multiplyParts(
      multiplyByPowerOfTen(
        parseDecimalString(balanceBaseUnits),
        -chainDecimals,
      ),
      parseDecimalString(priceMinorUnitsPerWhole),
    ),
    0,
  );

  const integerMinorUnits = BigInt(roundedMinorUnits);
  if (
    integerMinorUnits < 0n ||
    integerMinorUnits > MAX_SAFE_MINOR_UNITS
  ) {
    return null;
  }

  // The string-to-number conversion, after an exact BigInt safety proof.
  return Number(roundedMinorUnits);
}

/**
 * Fiat minor units for a balance at a USD price string, or null when
 * the exact result is not a safe non-negative integer (same L-28
 * guard as fiatMinorUnits). Unlike fiatMinorUnits, the price is the
 * raw USD price, not integer minor units per whole: the
 * multiplication rounds half-up ONCE, at the end. Price-fix
 * (2026-12-08): the old path rounded the per-unit price to integer
 * cents first (usdPriceToMinorUnitsPerWhole), which zeroed any price
 * under $0.005 — a 72,286 PLS holding at $0.00000469 read $0.00 and
 * collapsed into the sub-cent dust group, even though it is worth
 * $0.34. A price under a cent is still a price when the balance is
 * large. Invalid inputs still throw: a malformed balance or price is
 * a caller bug, not an unpriceable value.
 */
export function fiatMinorUnitsForUsdPrice(
  balanceBaseUnits: string,
  chainDecimals: number,
  usdPrice: string,
): number | null {
  assertIntegerString(balanceBaseUnits, 'balanceBaseUnits');
  assertDecimalPlaces(chainDecimals, 'chainDecimals');
  let price: ReturnType<typeof parseDecimalString>;
  try {
    price = parseDecimalString(usdPrice);
  } catch {
    throw new Error(
      'usdPrice must be a finite decimal string greater than zero',
    );
  }
  if (price.isZero || price.neg) {
    throw new Error(
      'usdPrice must be a finite decimal string greater than zero',
    );
  }

  // Exact BigInt arithmetic (no precision setting, no JS numbers):
  // balance / 10^chainDecimals * price * 100, rounded half-up to an
  // integer once, at the end.
  const roundedMinorUnits = toFixedHalfUp(
    multiplyParts(
      multiplyByPowerOfTen(
        parseDecimalString(balanceBaseUnits),
        -chainDecimals,
      ),
      multiplyByPowerOfTen(price, 2),
    ),
    0,
  );

  const integerMinorUnits = BigInt(roundedMinorUnits);
  if (
    integerMinorUnits < 0n ||
    integerMinorUnits > MAX_SAFE_MINOR_UNITS
  ) {
    return null;
  }

  // The string-to-number conversion, after an exact BigInt safety proof.
  return Number(roundedMinorUnits);
}

// Integer minor units (cents) as a dollars string with two fractional
// digits, e.g. 12345n -> "123.45". Replaces dinero's toDecimal(); the
// value is already an exact integer, so no library is needed.
function minorUnitsToUsdDecimal(minorUnits: bigint): string {
  const dollars = minorUnits / 100n;
  const cents = minorUnits % 100n;
  return `${dollars.toString()}.${cents.toString().padStart(2, '0')}`;
}

export function formatFiatUSD(minorUnits: number): string {
  assertSafeMinorUnits(minorUnits, 'minorUnits');
  return formatUsdDecimal(minorUnitsToUsdDecimal(BigInt(minorUnits)));
}

export function sumFiatUSD(minorUnitsList: readonly number[]): string {
  if (!Array.isArray(minorUnitsList)) {
    throw new Error(MONEY_ERROR_MESSAGES.minorUnitsList);
  }

  let checkedTotal = 0n;

  for (const minorUnits of minorUnitsList) {
    assertSafeMinorUnits(minorUnits, 'minorUnitsList entry');

    checkedTotal += BigInt(minorUnits);
    if (checkedTotal > MAX_SAFE_MINOR_UNITS) {
      throw new Error(MONEY_ERROR_MESSAGES.sumFiatUSDTotal);
    }
  }

  return formatUsdDecimal(minorUnitsToUsdDecimal(checkedTotal));
}
