// Iter69: pasting an amount copied from a bank, exchange or chat
// usually carries its currency with it ("$25", "25 USD", "₹1,000",
// "2.5%"). Every amount input rejected those with a generic error,
// although the number itself was fine. Paste is normalised once,
// here, for every decimal input; typing is unchanged, and a paste
// that is already a plain amount is left to the browser.

import { foldAmountDigits } from '../wallet/chain-amount-format';

const CURRENCY_CODES =
  'USD|EUR|GBP|INR|JPY|AUD|CAD|CHF|CNY|AED|SGD|HKD|NZD|ZAR|NGN|KES|PKR|BDT|LKR|NPR';
const LEADING_CURRENCY = new RegExp(
  `^([$\u20AC\u00A3\u00A5\u20B9\u20BD\u20A9]|${CURRENCY_CODES})\\s*`,
  'i',
);
const TRAILING_CURRENCY = new RegExp(
  `\\s*([$\u20AC\u00A3\u00A5\u20B9\u20BD\u20A9%]|${CURRENCY_CODES})$`,
  'i',
);
const PLAIN_AMOUNT = /^(\d[\d,]*(\.\d*)?|\.\d+)$/;

/**
 * The amount a paste should become, or null when the paste needs
 * no help (already plain, or not an amount at all — the field's
 * own validation then says so, unchanged).
 */
export function normaliseAmountPaste(pasted: string): string | null {
  if (pasted.length > 128) return null;
  // Iter76: a pasted figure in Arabic-Indic, Devanagari or
  // fullwidth digits folds to ASCII digits first, so the
  // currency and decimal-comma rules below see one grammar.
  let value = foldAmountDigits(pasted.trim());
  value = value.replace(LEADING_CURRENCY, '');
  value = value.replace(TRAILING_CURRENCY, '');
  // Grouped thousands copied with spaces: "1 000.50".
  value = value.replace(/(\d)[\s\u00A0](?=\d)/g, '$1');
  // A decimal comma with one or two fractional digits ("0,5",
  // "1,50") is not a thousands group; three digits ("1,000") is.
  if (/^\d+,\d{1,2}$/.test(value)) value = value.replace(',', '.');
  if (!PLAIN_AMOUNT.test(value)) return null;
  return value === pasted ? null : value;
}

/** onPaste handler factory for a decimal input's setter. */
export function amountPasteHandler(
  apply: (value: string) => void,
): (event: { clipboardData: { getData: (type: string) => string }; preventDefault: () => void }) => void {
  return (event) => {
    const normalised = normaliseAmountPaste(
      event.clipboardData.getData('text'),
    );
    if (normalised === null) return;
    event.preventDefault();
    apply(normalised);
  };
}
