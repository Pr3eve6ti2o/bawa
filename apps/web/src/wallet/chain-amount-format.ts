// chain-amount-format.ts — per-chain native-amount formatting.
//
// CHAIN_DECIMALS is the native decimal count per chain (BTC 8, ETH 18,
// TRX 6, TON 9, SOL 9, …); formatNativeAmount / formatNativeWithSymbol
// render a base-unit amount in its chain's native unit with its symbol.
// Pure formatting — no network, no prices, no wallet state.

import type { ChainId } from '../engine/boundary';

export const CHAIN_DECIMALS: Record<ChainId, number> = {
  btc: 8,
  eth: 18,
  trx: 6,
  ton: 9,
  sol: 9,
  bsc: 18,
  matic: 18,
  arb: 18,
  op: 18,
  base: 18,
  avax: 18,
  ltc: 8,
  doge: 8,
  gnosis: 18,
  celo: 18,
  linea: 18,
  mantle: 18,
  scroll: 18,
  opbnb: 18,
  metis: 18,
  aurora: 18,
  fantom: 18,
  zksync: 18,
  cronos: 18,
  kava: 18,
  filecoin: 18,
  zora: 18,
  mode: 18,
  fraxtal: 18,
  berachain: 18,
  sei: 18,
  arbnova: 18,
  worldchain: 18,
  manta: 18,
  unichain: 18,
  ink: 18,
  abstract: 18,
  soneium: 18,
  apechain: 18,
  sonic: 18,
  hyperevm: 18,
  monad: 18,
  ronin: 18,
  immutable: 18,
  fuse: 18,
  velas: 18,
  syscoin: 18,
  theta: 18,
  iotex: 18,
  xlayer: 18,
  boba: 18,
  taiko: 18,
  astar: 18,
  telos: 18,
  conflux: 18,
  core: 18,
  songbird: 18,
  rootstock: 18,
  pulsechain: 18,
  xdc: 18,
  chiliz: 18,
  etc: 18,
  flare: 18,
  zetachain: 18,
  hemi: 18,
  bob: 18,
  flowevm: 18,
  cosmos: 6,
  osmosis: 6,
  xrp: 6,
  stellar: 7,
  polkadot: 10,
  near: 24,
  aptos: 8,
  tezos: 6,
  algorand: 6,
  hedera: 8,
  injective: 18,
  celestia: 6,
  dydx: 18,
  seicosmos: 6,
  axelar: 6,
  noble: 6,
  juno: 6,
  cardano: 6,
  kaspa: 8,
  starknet: 18,
  robinhood: 18,
  arc: 18,
  plasma: 18,
  stable: 18,
  pharos: 18,
  sui: 9,
  provenance: 9,
  hyperliquid: 8,
};

/**
 * Formats a smallest-unit integer string as a decimal amount, exactly
 * (no floats, no rounding). Groups the integer part in thousands and trims
 * trailing zeros from the fraction. Throws on non-integer or negative input.
 */
export function formatNativeAmount(
  valueBaseUnits: string,
  decimals: number,
): string {
  if (!/^\d+$/.test(valueBaseUnits)) {
    throw new Error('Invalid amount: expected a non-negative integer string.');
  }
  if (
    !Number.isSafeInteger(decimals) ||
    decimals < 0 ||
    decimals > 255
  ) {
    throw new Error(
      'Invalid amount: decimals must be a non-negative integer no larger than 255.',
    );
  }
  const digits = valueBaseUnits.replace(/^0+(?=\d)/, '');
  const padded = digits.padStart(decimals + 1, '0');
  const integerPart = padded.slice(0, padded.length - decimals) || '0';
  const fractionPart = decimals === 0 ? '' : padded.slice(padded.length - decimals);
  const grouped = integerPart.replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  const trimmedFraction = fractionPart.replace(/0+$/, '');
  return trimmedFraction === '' ? grouped : `${grouped}.${trimmedFraction}`;
}

/**
 * A1: the machine form of an exact amount — same exact decimal as
 * formatNativeAmount but NEVER grouped. QR payloads, Copy amount and
 * payment URIs carry this form: "1,000.5" is not a valid BIP-21 /
 * Solana Pay amount, external wallets reject or misread the comma,
 * and the Bawa send-link parser refuses it (the amount was silently
 * dropped from TRON/Starknet QR codes). Grouping is display-only.
 */
export function formatMachineAmount(
  valueBaseUnits: string,
  decimals: number,
): string {
  return formatNativeAmount(valueBaseUnits, decimals).replace(/,/g, '');
}

export function formatNativeWithSymbol(
  valueBaseUnits: string,
  decimals: number,
  symbol: string,
): string {
  return `${formatNativeAmount(valueBaseUnits, decimals)} ${symbol}`;
}

/**
 * F5 (polish, L2): a list-row amount — the same exact decimal as
 * formatNativeAmount, but with the fraction capped at
 * maxFractionDigits (truncated, never rounded up: a list must never
 * show more than the wallet holds). Full precision lives on the asset
 * detail screen; a list row shows at most 6 decimals, so an 18-decimal
 * balance never collides with the price column or truncates mid-number.
 */
export function formatNativeAmountCapped(
  valueBaseUnits: string,
  decimals: number,
  maxFractionDigits: number,
): string {
  const full = formatNativeAmount(valueBaseUnits, decimals);
  const dot = full.indexOf('.');
  if (dot === -1) return full;
  const cap = Math.max(0, Math.floor(maxFractionDigits));
  const capped = full.slice(0, dot + 1 + cap);
  const trimmed = capped.replace(/0+$/, '').replace(/\.$/, '');
  // Iter59: dust under the cap read as zero ("0.0000001"
  // capped to "0"), so a nonzero minimum or converted amount
  // displayed as nothing. Keep the first significant digits,
  // as the list amount already does; truncation still never
  // rounds up.
  if (trimmed === '0' && /[1-9]/.test(full)) {
    const integerPart = full.slice(0, dot);
    const fraction = full.slice(dot + 1);
    const firstSignificant = fraction.search(/[1-9]/);
    if (firstSignificant !== -1) {
      const significant = fraction
        .slice(firstSignificant, firstSignificant + 2)
        .replace(/0+$/, '');
      return `${integerPart}.${fraction.slice(0, firstSignificant)}${significant}`;
    }
  }
  return trimmed;
}

export function formatNativeWithSymbolCapped(
  valueBaseUnits: string,
  decimals: number,
  symbol: string,
  maxFractionDigits = 6,
): string {
  return `${formatNativeAmountCapped(valueBaseUnits, decimals, maxFractionDigits)} ${symbol}`;
}

/**
 * H1 (S1 L1): the amount as a LIST row shows it — the fraction caps
 * at 6 decimals. The full-precision amount (18 decimals on EVM
 * chains) wrapped mid-number in the row and crowded the price
 * column at 390 px ("4,774.551794456062094343 ETH", "0.000002859291005984
 * ETH"); the detail screen keeps the exact amount
 * (formatNativeWithSymbol), so nothing is lost — the list just
 * stops pretending to be the ledger. Truncation, never rounding up:
 * a row never shows more than the wallet holds. Dust that would
 * truncate to 0.000000 keeps its first two significant digits
 * instead ("0.00000000012 ETH"), so a funded dust row never reads
 * as zero.
 */
export function formatListAmountWithSymbol(
  valueBaseUnits: string,
  decimals: number,
  symbol: string,
): string {
  const full = formatNativeAmount(valueBaseUnits, decimals);
  const dot = full.indexOf('.');
  if (dot === -1) return `${full} ${symbol}`;
  const integerPart = full.slice(0, dot);
  const fraction = full.slice(dot + 1);
  if (fraction.length <= 6) return `${full} ${symbol}`;
  const kept = fraction.slice(0, 6).replace(/0+$/, '');
  if (kept !== '') return `${integerPart}.${kept} ${symbol}`;
  const firstSignificant = fraction.search(/[1-9]/);
  if (firstSignificant === -1) return `${integerPart} ${symbol}`;
  const significant = fraction
    .slice(firstSignificant, firstSignificant + 2)
    .replace(/0+$/, '');
  return `${integerPart}.${fraction.slice(0, firstSignificant)}${significant} ${symbol}`;
}

/**
 * Parse a base-units decimal string to bigint, or null when it is not
 * a non-negative integer string. BigInt() throws on malformed input,
 * so every value that arrives from a screen cache, a live adapter
 * balance, or a display input goes through here instead of a bare
 * BigInt() call (C-L06).
 */
export function tryBigInt(value: string): bigint | null {
  // Iteration 38: bound the digit count like money.ts and
  // decimal.ts (1,000 digits). Callers read adapter
  // balances, fees and token parts, so a crafted provider
  // string must fail fast instead of building an unbounded
  // BigInt (a 100k-digit conversion costs seconds).
  if (value.length > 1_000 || !/^\d+$/.test(value)) return null;
  try {
    return BigInt(value);
  } catch {
    return null;
  }
}
/**
 * Iter76: fold the digits a local keyboard or a copied bank
 * figure may carry — Arabic-Indic, Extended Arabic-Indic,
 * Devanagari, Bengali and fullwidth digits, with the Arabic
 * decimal separator and thousands separator — to the ASCII
 * digits the amount grammar reads. The value is unchanged;
 * only the script it was typed in is.
 */
export function foldAmountDigits(value: string): string {
  let out = '';
  for (const char of value) {
    const code = char.codePointAt(0) as number;
    const zero =
      code >= 0x660 && code <= 0x669
        ? 0x660
        : code >= 0x6f0 && code <= 0x6f9
          ? 0x6f0
          : code >= 0x966 && code <= 0x96f
            ? 0x966
            : code >= 0x9e6 && code <= 0x9ef
              ? 0x9e6
              : code >= 0xff10 && code <= 0xff19
                ? 0xff10
                : null;
    if (zero !== null) out += String(code - zero);
    else if (code === 0x66b) out += '.';
    else if (code === 0x66c) out += ',';
    else out += char;
  }
  return out;
}

/**
 * Canonical decimal text for a typed or pasted amount, or null.
 * One grammar everywhere amounts are typed (Send, Swap, Payment,
 * Receive, price alerts): plain decimals, .5 and 5., a leading +,
 * and thousands grouping with commas or spaces exactly as the app
 * itself displays grouped amounts (1,000 / 1 000 / 1,000.5, NBSP
 * and thin-space variants). Iter76: a decimal comma with one or
 * two fractional digits (0,5 / 1,50 / ,5) reads as the decimal
 * point, exactly as a paste of the same text already did
 * (iter69) — a decimal keyboard in much of the world offers a
 * comma, not a point, and typing must mean what pasting means.
 * Three digits after the comma stays thousands grouping
 * (1,000), and mixed forms (1.000,5, 12,34,567) are still
 * refused, never guessed — stripping the comma would silently
 * turn 0,5 into 5.
 */
export function canonicalDecimalAmountText(amount: string): string | null {
  const trimmed = foldAmountDigits(amount.trim()).replace(/^\+/, '');
  if (/^(?:\d+(?:\.\d*)?|\.\d+)$/.test(trimmed)) return trimmed;
  if (/^\d+,\d{1,2}$/.test(trimmed)) return trimmed.replace(',', '.');
  if (/^,\d{1,2}$/.test(trimmed)) return '0.' + trimmed.slice(1);
  const grouped =
    /^\d{1,3}(?:,\d{3})+(?:\.\d*)?$/.test(trimmed) ||
    /^\d{1,3}(?:[ \u00a0\u202f]\d{3})+(?:\.\d*)?$/.test(trimmed);
  if (!grouped) return null;
  if (/^0[, \u00a0\u202f]/.test(trimmed)) return null;
  return trimmed.replace(/[, \u00a0\u202f]/g, '');
}

export function decimalToBaseUnits(amount: string, decimals: number): string | null {
  const canonical = canonicalDecimalAmountText(amount);
  if (canonical === null) return null;
  const [whole, fraction = ''] = canonical.split('.');
  if (fraction.length > decimals) return null;
  const combined = (whole + fraction.padEnd(decimals, '0')).replace(/^0+(?=\d)/, '');
  return combined === '' ? '0' : combined;
}

/**
 * Normalise a typed decimal amount for display and storage: ".5"
 * becomes "0.5", "5." becomes "5", "00.50" becomes "0.50".
 * Precision is preserved; invalid text returns trimmed unchanged.
 */
export function normaliseDecimalAmountText(amount: string): string {
  const trimmed = amount.trim();
  const canonical = canonicalDecimalAmountText(amount);
  if (canonical === null) return trimmed;
  const [whole = '', fraction] = canonical.split('.');
  const wholePart = whole.replace(/^0+(?=\d)/, '') || '0';
  return fraction ? wholePart + '.' + fraction : wholePart;
}
