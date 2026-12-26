// S6 (UI/UX next-phase): payment pages (Cryptomus-like, non-custodial).
//
// A merchant creates a payment page — asset, amount, label, expiry —
// and shares its link. The link is self-contained: it carries only
// that payment's details (chain, fresh xpub-derived address, amount,
// token, label, expiry, id). It carries NO seed, NO xpub beyond the
// single derived address, and NO API key — so a shared link can never
// leak wallet state, and regenerating the API key cannot revoke a link
// already shared (there is no server to consult; the S5 dialog copy
// said otherwise and was corrected with this lane).
//
// The payer page (`screens/payment-page.tsx`) renders from the link
// alone — no vault, no wallet needed — and watches the fresh address
// for an incoming payment through the existing adapters
// (`wallet/tracker.ts` history for native + EVM tokens,
// `wallet/adapters/token-balances.ts` for SPL/Jetton/TRC-20 balances).
// Because each page gets a fresh, never-before-shown address, any
// balance on it is payment for this invoice.
//
// Status machine (Cryptomus statuses mapped onto the OKX a2a machine
// from the research brief): pending -> settling (payment detected,
// unconfirmed) -> completed (confirmed on-chain, tx hash + block +
// fee) / partial (underpaid: "send the remaining Z") / overpaid /
// expired (link expired before settlement). A payment that lands
// after expiry still counts (post-expiry reconciliation): expiry only
// forces `expired` while the page is underpaid. A success state is
// never shown before on-chain confirmation.
//
// Amounts are compared as bigint base units — never floats.
// Headlines show the human form (capped, approx-marked when
// trimmed, never rounded up); the exact form lives in the QR
// payload, Copy amount, print and technical details.
//
// No key value is ever logged, put in a URL, or printed by a test.
// Tests use fixture addresses and amounts only.
import { CHAINS, SUPPORTED_CHAINS, chainConfig, type ChainId } from './chains';
import { BTC_CONFIRMATIONS_REQUIRED } from '../engine/confirmation-policy';
import { CHAIN_DECIMALS, canonicalDecimalAmountText, decimalToBaseUnits, formatNativeAmount, formatNativeAmountCapped } from './chain-amount-format';
import { detectAddressFormat } from './address-detection';
import { isValidStarknetAddress } from '../engine/starknet-derive';
import { isValidProvenanceAddress } from '../engine/provenance-address';
import { isValidTestnetBtcAddress, isValidTestnetTonAddress } from './devnet';
import { appBasePath, isPaymentAmountTooLarge, isValidPaymentToken } from './payment-links';
import { DEFAULT_TOKENS, type TokenRecord } from './tokens';
import { isPayablePaymentChain, paymentTokenWatch } from './payment-chains';
import type { PaymentPolicyVerdict } from './payment-confirmation';
import { cleanDisplayText, hasUnsafeUrlChars, isSafeHttpsUrl } from './guards';
import { contractIdentity, sameAddress, sameContract } from './identity';

/**
 * Batch 4 (enable-all, payment/invoice remake): the merchant options
 * a payment page can carry, modelled on BTCPay/Stripe invoice fields
 * (order id, redirect URL, merchant name) and bounded to what a
 * client-side link can honestly support. Everything here lives in
 * the link, visible and editable by whoever holds it — the merchant
 * verifies amount and address on-chain before fulfilling. There is
 * no server, no webhook and no bwk_-gated anything: the key
 * identifies the wallet, it authorises nothing.
 */
export interface PaymentPageOptions {
  /** Merchant reference / order id, shown on the page and invoice. */
  reference?: string;
  /** Merchant display name (bounded branding: name + initial avatar). */
  merchantName?: string;
  /** https return URL after a confirmed payment (tx/ref appended, unverified). */
  redirectUrl?: string;
  /** Support contact: https URL or email, shown when the payer needs help. */
  supportContact?: string;
  /** Underpayment tolerance in basis points (50 = 0.5%), capped at 500. */
  toleranceBps?: number;
}

export const PAYMENT_REFERENCE_MAX_LENGTH = 64;
/** Iter5: bound the typed amount/price text. 100 chars is far past
 * any real supply (the huge-amount fixture is 27) and keeps the
 * payment URI inside QR capacity; longer reads as invalid, never
 * a render crash. */
export const PAYMENT_AMOUNT_MAX_LENGTH = 100;
export const PAYMENT_MERCHANT_NAME_MAX_LENGTH = 60;
export const PAYMENT_SUPPORT_MAX_LENGTH = 200;
export const PAYMENT_REDIRECT_MAX_LENGTH = 500;
export const PAYMENT_TOLERANCE_MAX_BPS = 500;
export const PAYMENT_TOLERANCE_OPTIONS_BPS: readonly number[] = [0, 50, 100, 200];

/**
 * A32: the one plain-decimal form a link amount may travel in.
 * Typed input keeps the locale grammar (1,50 / 1,000 / .5 / +5 /
 * unicode digits), but a link amount is read by merchant systems
 * whose parsers disagree on those forms — so build and parse both
 * rewrite to plain decimal (1.5 / 1000 / 0.5 / 5) and the copied
 * link and invoice never preserve the ambiguous form. Null when
 * the text is not an amount at all.
 */
export function canonicalPaymentAmountText(amount: string): string | null {
  const canonical = canonicalDecimalAmountText(amount);
  if (canonical === null) return null;
  const [whole = '', fraction = ''] = canonical.split('.');
  const wholePart = whole.replace(/^0+(?=\d)/, '') || '0';
  const fractionPart = fraction.replace(/0+$/, '');
  return fractionPart === '' ? wholePart : `${wholePart}.${fractionPart}`;
}

function isHttpsUrl(value: string): boolean {
  return isSafeHttpsUrl(value, PAYMENT_REDIRECT_MAX_LENGTH);
}

/**
 * A22: the identity key for one payable token. EVM hex contracts
 * are case-insensitive; base58 contracts (SPL mints, TON/TRX)
 * are not — two mints differing only by letter case are
 * distinct tokens and must never collapse into one option.
 * contractIdentity applies exactly that chain-aware rule.
 */
export function paymentOptionKey(
  chain: ChainId,
  tokenContract?: string,
): string {
  return `${chain}:${tokenContract === undefined ? 'native' : contractIdentity(chain, tokenContract)}`;
}

/**
 * A21: a provider-supplied explorer URL is rendered as an href
 * and copied into invoices. Only a bounded https URL with no
 * unsafe characters may do either; anything else (javascript:,
 * a newline forging invoice lines, a megabyte string) is no
 * explorer link at all.
 */
export function safeExplorerUrl(value: string | null | undefined): string | null {
  if (value === null || value === undefined) return null;
  return isSafeHttpsUrl(value, 2_048) && !hasUnsafeUrlChars(value)
    ? value
    : null;
}

/**
 * A21: a provider fee is display-only enrichment. A malformed
 * or unbounded fee (negative, decimal, empty, a million digits)
 * must drop the fee row, never crash the Paid screen inside
 * formatNativeAmount.
 */
export function isValidProviderBaseUnits(
  value: string | null | undefined,
): value is string {
  return typeof value === 'string' && /^\d{1,80}$/.test(value);
}

/**
 * Iter53: a support contact is an https URL with no
 * credentials or a plain email. The old email regex also
 * matched a credential URL (https://shop.example@evil.example
 * is non-space text, an @, then a dotted host), and the payer
 * page rendered it as a direct href to evil.example; it also
 * accepted mailto header injection (?subject=, &body=). A
 * value carrying a scheme must pass the https check, and the
 * email arm rejects header separators and URL punctuation.
 */
export function isSupportContact(value: string): boolean {
  if (value.includes('://')) return isHttpsUrl(value);
  return /^[^\s@?&=<>()[\]\\,;:'"/]+@[^\s@?&=<>()[\]\\,;:'"/]+\.[^\s@?&=<>()[\]\\,;:'"/]+$/.test(
    value,
  );
}

/**
 * True when display text carries nothing a payer can read: blank,
 * or only control/bidi characters cleanDisplayText strips. The
 * builder writes the cleaned form into the link, so validating
 * the raw form alone let a bidi-only name/label/symbol build a
 * link whose cleaned field was empty — a link parse then
 * rejected (or, for a symbol, rendered with no symbol at all).
 */
function isBlankDisplayText(value: string, maxLength: number): boolean {
  return cleanDisplayText(value, maxLength) === '';
}

/** Validate merchant options before a link is built; throws on the first failure. */
export function validatePaymentOptions(options: PaymentPageOptions): void {
  if (
    options.reference !== undefined &&
    (isBlankDisplayText(options.reference, PAYMENT_REFERENCE_MAX_LENGTH) ||
      options.reference.length > PAYMENT_REFERENCE_MAX_LENGTH)
  ) {
    throw new Error('Invalid payment reference.');
  }
  if (
    options.merchantName !== undefined &&
    (isBlankDisplayText(options.merchantName, PAYMENT_MERCHANT_NAME_MAX_LENGTH) ||
      options.merchantName.length > PAYMENT_MERCHANT_NAME_MAX_LENGTH)
  ) {
    throw new Error('Invalid merchant name.');
  }
  if (
    options.redirectUrl !== undefined &&
    (options.redirectUrl.length > PAYMENT_REDIRECT_MAX_LENGTH ||
      !isHttpsUrl(options.redirectUrl))
  ) {
    throw new Error('Invalid return URL.');
  }
  if (
    options.supportContact !== undefined &&
    (options.supportContact.length > PAYMENT_SUPPORT_MAX_LENGTH ||
      !isSupportContact(options.supportContact.trim()))
  ) {
    throw new Error('Invalid support contact.');
  }
  if (
    options.toleranceBps !== undefined &&
    (!Number.isSafeInteger(options.toleranceBps) ||
      options.toleranceBps < 0 ||
      options.toleranceBps > PAYMENT_TOLERANCE_MAX_BPS)
  ) {
    throw new Error('Invalid payment tolerance.');
  }
}

/** Append the merchant options to a link query (only when set). */
function appendPaymentOptions(query: URLSearchParams, options: PaymentPageOptions): void {
  // Iter52: never emit control/bidi text into a shared link.
  if (options.reference !== undefined) query.set('ref', cleanDisplayText(options.reference, PAYMENT_REFERENCE_MAX_LENGTH));
  if (options.merchantName !== undefined) query.set('name', cleanDisplayText(options.merchantName, PAYMENT_MERCHANT_NAME_MAX_LENGTH));
  if (options.redirectUrl !== undefined) query.set('redir', options.redirectUrl);
  if (options.supportContact !== undefined) query.set('support', options.supportContact);
  if (options.toleranceBps !== undefined && options.toleranceBps > 0) {
    query.set('tol', String(options.toleranceBps));
  }
}

/**
 * Parse the merchant options from a link query. Returns the options,
 * or a payer-facing failure reason when a present option is invalid —
 * a hand-edited link can never smuggle a javascript: redirect or an
 * unbounded tolerance onto the payer page.
 */
/**
 * A11: a money link must not have two readings. URLSearchParams.get
 * is first-wins; a merchant bot/server parser that takes the last
 * value (common in several stacks) would reconcile a different
 * amount/address/tolerance from the same link. Any duplicated
 * singleton key is an invalid link. `opt` is the one repeatable
 * key (multi specific mode) and is never in the singleton list.
 */
function hasDuplicateSingletonKey(
  query: URLSearchParams,
  keys: readonly string[],
): boolean {
  const seen = new Set<string>();
  for (const key of query.keys()) {
    if (!keys.includes(key) && !key.startsWith('a_')) continue;
    if (seen.has(key)) return true;
    seen.add(key);
  }
  return false;
}

const PAYMENT_OPTION_KEYS = ['ref', 'name', 'redir', 'support', 'tol'] as const;

function parsePaymentOptions(
  query: URLSearchParams,
): { ok: true; options: PaymentPageOptions } | { ok: false; reason: string } {
  const options: PaymentPageOptions = {};
  // Iter51: bound each option before validation trims or
  // regex-scans it; the caps are validatePaymentOptions' own.
  const overlong =
    (query.get('ref')?.length ?? 0) > PAYMENT_REFERENCE_MAX_LENGTH ||
    (query.get('name')?.length ?? 0) > PAYMENT_MERCHANT_NAME_MAX_LENGTH ||
    (query.get('redir')?.length ?? 0) > PAYMENT_REDIRECT_MAX_LENGTH ||
    (query.get('support')?.length ?? 0) > PAYMENT_SUPPORT_MAX_LENGTH;
  if (overlong) {
    return { ok: false, reason: 'This payment link has invalid payment options.' };
  }
  const reference = query.get('ref');
  if (reference !== null) options.reference = cleanDisplayText(reference, PAYMENT_REFERENCE_MAX_LENGTH);
  const merchantName = query.get('name');
  if (merchantName !== null) options.merchantName = cleanDisplayText(merchantName, PAYMENT_MERCHANT_NAME_MAX_LENGTH);
  const redirectUrl = query.get('redir');
  if (redirectUrl !== null) options.redirectUrl = redirectUrl;
  const supportContact = query.get('support');
  if (supportContact !== null) options.supportContact = supportContact;
  const tol = query.get('tol');
  if (tol !== null) {
    // Iter42: bound before Number() (see parseQuantity).
    if (tol.length > 15 || !/^\d+$/.test(tol)) {
      return { ok: false, reason: 'This payment link has an invalid tolerance.' };
    }
    options.toleranceBps = Number(tol);
  }
  try {
    validatePaymentOptions(options);
  } catch {
    return { ok: false, reason: 'This payment link has invalid payment options.' };
  }
  return { ok: true, options };
}

/**
 * The merchant return URL with the payment facts appended for
 * reconciliation. Labelled unverified wherever it is offered: anyone
 * can craft these parameters, so the merchant must still verify the
 * transaction on-chain.
 */
export function buildReturnUrl(
  redirectUrl: string,
  facts: { id: string; reference?: string; txHash?: string | null; status: 'paid' },
): string {
  // P3: a paid return is built only for a confirmed payment. The
  // type says so; this runtime check holds for JS callers too —
  // no caller can mint a bawa_status=paid return for a settling,
  // partial or otherwise unconfirmed payment.
  if (facts.status !== 'paid') throw new Error('Invalid return status.');
  // Iter53: never navigate to a non-https or credential
  // return URL, even if a caller bypasses link parsing.
  if (!isHttpsUrl(redirectUrl)) throw new Error('Invalid return URL.');
  const url = new URL(redirectUrl);
  url.searchParams.set('bawa_id', facts.id);
  url.searchParams.set('bawa_status', facts.status);
  if (facts.reference !== undefined) url.searchParams.set('bawa_ref', facts.reference);
  if (facts.txHash) url.searchParams.set('bawa_tx', facts.txHash);
  return url.toString();
}

/** One payment page, as encoded in its shareable link. */
export interface PaymentPageParams extends PaymentPageOptions {
  /** Client-generated UUID (crypto.randomUUID): the link's id, not a secret. */
  id: string;
  chain: ChainId;
  /** Fresh xpub-derived address — the only address this page ever shows. */
  address: string;
  /** Decimal amount in user units (e.g. '0.001' ETH, '25' USDC). */
  amount: string;
  /** Token contract / SPL mint / Jetton master when this pays a token. */
  tokenContract?: string;
  /** Decimals of tokenContract; required for a token payment. */
  tokenDecimals?: number;
  /** Token symbol for display (e.g. 'USDC'). */
  tokenSymbol?: string;
  /** Short label, shown to the payer (max 80 chars). */
  label: string;
  /**
   * Expiry as Unix epoch milliseconds, or null for no expiry.
   * Batch 1 (enable-all, owner order 2026-12-13): new payment
   * pages never expire — the Expires-after control is gone and
   * links carry no exp parameter. Links already issued keep
   * their exp and keep parsing and expiring exactly as before.
   */
  expiresAtMs: number | null;
  /**
   * P3/A24: creation time carried IN the link (iat), epoch ms.
   * Transfers timestamped before it (minus a clock-skew margin)
   * are an earlier payment to a reused address, never this
   * invoice's payment. `null` = unknown age: a legacy link issued
   * before iat existed. Unknown age is stated, never repaired
   * with a synthetic parse-time timestamp — such a link keeps
   * completing on a confirmed payment, with a warning and no
   * auto-redirect (see derivePaymentStatus). A crafted link can
   * backdate iat; a self-contained link cannot prove its own age
   * (no server, no signature), so this stops honest reuse and
   * second invoices, not forgery.
   */
  createdAtMs: number | null;
}

export type PaymentPageLinkResult =
  | { ok: true; params: PaymentPageParams }
  | { ok: false; reason: string };

// Batch 1 (enable-all, owner order 2026-12-13): no expiry choice
// exists any more. PAYMENT_EXPIRY_OPTIONS /
// DEFAULT_PAYMENT_EXPIRY_MINUTES (DECISIONS section 87's 24-hour
// default) are removed; new pages are created with
// expiresAtMs: null and their links carry no exp parameter.
// Already-issued links keep expiring as encoded.

/** Payer-page watcher: poll the fresh address this often… */
export const PAYMENT_POLL_INTERVAL_MS = 3_000;
/** …except on Starknet: starknet_getEvents is capped at 20/min and the
 *  adapter makes two queries per poll (from=X, to=X), so 3 s polling
 *  (40/min) trips the ceiling; 10 s polling is 12/min, safe margin. */
export const STARKNET_PAYMENT_POLL_INTERVAL_MS = 10_000;

/** Per-chain payer-page poll interval: 10 s on Starknet, 3 s elsewhere. */
export function paymentPollIntervalMs(chain: ChainId): number {
  return chain === 'starknet' ? STARKNET_PAYMENT_POLL_INTERVAL_MS : PAYMENT_POLL_INTERVAL_MS;
}
/** …for at most this long per auto-check run, then pause and offer "Check again" (OKX a2a pattern). */
export const PAYMENT_POLL_BUDGET_MS = 60_000;
/**
 * B-02: while a payment is settling or part-paid, confirmation
 * commonly takes longer than the 60 s budget (ETH finalised is
 * ~13 min) — the page promised "updates itself" then quietly
 * froze. In those states auto-checking continues up to this
 * longer bound, then pauses with a plain sentence and the
 * Check again button. Waiting (nothing seen) keeps the 60 s
 * budget: no money is in flight yet.
 */
export const PAYMENT_POLL_EXTENDED_BUDGET_MS = 15 * 60_000;

/**
 * A001: how far before a link's creation time a transfer may be
 * timestamped and still count for that link. Two minutes absorbs
 * ordinary clock skew and block-timestamp granularity; the former
 * fifteen minutes let a transfer that paid an earlier invoice
 * also complete a second invoice created within the window.
 */
export const PAYMENT_IAT_SKEW_MS = 2 * 60_000;
/**
 * Iter17: bound on the B-01 first-check gate. Each history fetch
 * times out at 10 s, but a check chains several (deep-scan pages,
 * endpoint fallbacks, shallow poll), so a hung RPC held the QR
 * for 45 s+ in the iter17 probe — and past the 60 s poll budget
 * the page then paused without ever re-checking. After this
 * deadline the gate settles exactly as a failed check does (QR +
 * "couldn't check — last known status"); the in-flight check
 * still lands and updates the state when it finishes. 20 s is
 * two fetch timeouts: a slow-but-alive deep scan plus shallow
 * poll normally settles inside it.
 */
export const PAYMENT_FIRST_CHECK_DEADLINE_MS = 20_000;

/**
 * Payer-page history window (B2): one deep-scan page holds this many
 * transfers, and a deep scan walks at most PAYMENT_HISTORY_MAX_PAGES
 * pages — 250 transfers at the theoretical max (5 pages x 50); per-chain
 * caps are lower (Aptos 10, BSC 100, Starknet 20) — stopping early once the incoming total
 * covers the expected amount. The old window was a single page of
 * 10 transfers, so a payment to a busy or reused address (whose
 * newest transfers are all outgoing) was never detected. A deep scan
 * runs once per auto-check run and on a manual "Check again"; the
 * 3 s polls in between read only the newest page and merge in what
 * the scan found, so a busy address costs at most one scan per run
 * instead of one scan per poll (Ankr allows 50 requests/minute).
 */
export const PAYMENT_HISTORY_PAGE_SIZE = 50;
export const PAYMENT_HISTORY_MAX_PAGES = 5;

/** Max label length, enforced at build and parse time. */
export const PAYMENT_LABEL_MAX_LENGTH = 80;

function isSupportedChain(value: string): value is ChainId {
  return (SUPPORTED_CHAINS as readonly string[]).includes(value);
}

/**
 * The verified default token for this contract, when Bawa knows it.
 * Symbol and decimals in the link are editable text: a known
 * contract must never be relabelled (USDC shown as BTC) or
 * redenominated (dec=18 on a 6-decimal token) by the link.
 */
export function knownPaymentToken(params: PaymentPageParams): TokenRecord | null {
  if (params.tokenContract === undefined) return null;
  return knownTokenFor(params.chain, params.tokenContract);
}

/** The verified default token for a (chain, contract) pair, if Bawa knows it. */
function knownTokenFor(chain: ChainId, contract: string): TokenRecord | null {
  return (
    DEFAULT_TOKENS.find(
      (token) =>
        token.chain === chain && sameContract(token.chain, token.contract, contract),
    ) ?? null
  );
}

/** Decimals this payment is denominated in: the token's, else the native coin's. */
export function paymentDecimals(params: PaymentPageParams): number {
  if (params.tokenContract !== undefined && params.tokenDecimals === undefined) {
    // 1A-F25: a token payment without its decimals must fail loudly
    // here, not silently price at the chain's native decimals — the
    // interface requires tokenDecimals for a token payment, and
    // parsePaymentPageLink enforces it; any other constructor that
    // omits it is a programming error, not a fallback.
    throw new Error(
      'A token payment requires tokenDecimals — refusing to price it at the native decimals.',
    );
  }
  return params.tokenContract !== undefined
    ? (knownPaymentToken(params)?.decimals ??
      (params.tokenDecimals as number))
    : CHAIN_DECIMALS[params.chain];
}

/** Display symbol: the known token's, else the link's, else the native symbol. */
export function paymentSymbol(params: PaymentPageParams): string {
  // An unknown token with no symbol in the link must not borrow
  // the native coin's symbol: "25 ETH" beside a token contract
  // reads as the native coin, warning strip or not.
  // A10: a native coin's symbol is the chain's own, always — a
  // link-supplied symbol beside no contract must not relabel ETH
  // as BTC (the multi opt=eth|BTC|| form of the same hole).
  if (params.tokenContract === undefined) {
    return chainConfig(params.chain).symbol;
  }
  return knownPaymentToken(params)?.symbol ?? params.tokenSymbol ?? 'Token';
}

/** Expected amount in base units, or null when the amount is invalid for these decimals. */
export function paymentExpectedBaseUnits(params: PaymentPageParams): string | null {
  return decimalToBaseUnits(params.amount, paymentDecimals(params));
}

/** Human + atomic form (OKX rule): `0.0004 USDC (400)`. */
export function formatPaymentAmount(params: PaymentPageParams, baseUnits: string): string {
  const decimals = paymentDecimals(params);
  return `${formatNativeAmount(baseUnits, decimals)} ${paymentSymbol(params)} (${baseUnits})`;
}

/**
 * Iter80 payment polish (preview): the amount a payer reads in a
 * headline — capped at 6 fraction digits, prefixed with \u2248 when
 * the cap actually trims, never rounded up. Exact values stay in
 * the copy action, the QR payload and the technical details; the
 * word "exactly" is never shown beside this rounded form.
 */
export function formatHumanAmountNumber(
  baseUnits: string,
  decimals: number,
): string {
  const full = formatNativeAmount(baseUnits, decimals);
  const dot = full.indexOf('.');
  if (dot === -1) return full;
  const integerPart = full.slice(0, dot).replace(/,/g, '');
  const fraction = full.slice(dot + 1);
  // Whole amounts cap at 6 fraction digits; sub-unit amounts keep
  // four significant digits so a tiny BTC tip never reads as a
  // different, smaller number (0.00001234 stays 0.00001234).
  let allowed = 6;
  if (integerPart === '0') {
    const firstSignificant = fraction.search(/[1-9]/);
    if (firstSignificant >= 0) {
      allowed = Math.max(6, firstSignificant + 4);
    }
  }
  const capped = formatNativeAmountCapped(baseUnits, decimals, allowed);
  return capped === full ? full : `\u2248 ${capped}`;
}

export function formatHumanPaymentAmount(
  params: Pick<PaymentPageParams, 'chain' | 'tokenContract' | 'tokenDecimals' | 'tokenSymbol'>,
  baseUnits: string,
): string {
  const decimals = paymentDecimals(params as PaymentPageParams);
  return `${formatHumanAmountNumber(baseUnits, decimals)} ${paymentSymbol(params as PaymentPageParams)}`;
}

/**
 * Exact amount text grouped for reading: integer part in threes
 * ("12500 ETH" -> "12,500 ETH") and, B-25, a long fraction in
 * fours separated by thin spaces so a tiny amount's significant
 * digits can be counted ("0.000000000000000001" reads in blocks).
 * Display only — copy/QR values never pass through here, and a
 * fraction of 8 digits or fewer is left exactly as written.
 */
export function groupExactAmountText(text: string): string {
  const match = /^(\d+)(\.(\d+))?(\s+\S.*)?$/.exec(text.trim());
  if (match === null) return text;
  const integer = (match[1] ?? '').replace(/^0+(?=\d)/, '');
  const grouped = integer.replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  const fraction = match[3] ?? '';
  const groupedFraction =
    fraction.length > 8
      ? `.${fraction.replace(/(\d{4})(?=\d)/g, '$1\u2009')}`
      : (match[2] ?? '');
  return `${grouped}${groupedFraction}${match[4] ?? ''}`;
}

/** Paid share as a whole percentage 0-100, from base units. */
export function paymentProgressPercent(
  receivedBaseUnits: string,
  expectedBaseUnits: string,
): number {
  if (!/^\d+$/.test(receivedBaseUnits) || !/^\d+$/.test(expectedBaseUnits)) return 0;
  const expected = BigInt(expectedBaseUnits);
  if (expected === 0n) return 0;
  const received = BigInt(receivedBaseUnits);
  if (received >= expected) return 100;
  return Number((received * 100n) / expected);
}

/**
 * B-25 + iter35 P2-5: received share for display with one
 * decimal, rounded like the amounts beside it (66.56% reads
 * "66.6", matching 0.006656 of 0.01) but capped at 99.9 while
 * the payment is still short, so it never reads as complete.
 */
export function paymentProgressPercentText(
  receivedBaseUnits: string,
  expectedBaseUnits: string,
): string {
  if (!/^\d+$/.test(receivedBaseUnits) || !/^\d+$/.test(expectedBaseUnits)) return '0';
  const expected = BigInt(expectedBaseUnits);
  if (expected === 0n) return '0';
  const received = BigInt(receivedBaseUnits);
  if (received >= expected) return '100';
  const tenths = Math.min(
    999,
    Number((received * 1000n + expected / 2n) / expected),
  );
  if (tenths === 0) return '<0.1';
  const whole = Math.floor(tenths / 10);
  const tenth = tenths % 10;
  return tenth === 0 ? String(whole) : `${whole}.${tenth}`;
}

/**
 * Display form of a CONVERTED amount (a live price conversion — the
 * conversion floors to base units, so an 18-decimal chain can show 18
 * fraction digits of noise, e.g. 0.015442061956367188 ETH). The fraction
 * caps at 6 digits (the S1 list-row rule) and the result is prefixed
 * with ≈ when the trim actually shortens it; amounts that already fit
 * in 6 fraction digits are returned unchanged. The helper cannot tell
 * an exact amount from a converted one — CALLERS pass only converted
 * amounts (the payer rows and the selected converted display); exact
 * amounts (merchant-set, received, fees) are shown in full and must
 * NOT go through this helper, or a legitimate 8-decimal BTC amount
 * would gain a ≈. The exact value is what the QR and the wallet carry
 * — the display only trims it for reading — and it is never rounded up
 * (the conversion rule).
 */
export function formatAmountNumberForDisplay(baseUnits: string, decimals: number): string {
  const full = formatNativeAmount(baseUnits, decimals);
  const capped = formatNativeAmountCapped(baseUnits, decimals, 6);
  return capped === full ? full : `≈ ${capped}`;
}

/** Client-generated payment id: a UUID v4 from crypto.randomUUID when available, else from crypto.getRandomValues (L-20 — the old Math.random fallback was not a UUID and not unpredictable). Throws when no secure randomness exists: an id must never be guessed. */
export function newPaymentId(): string {
  const randomUUID = globalThis.crypto?.randomUUID;
  if (typeof randomUUID === 'function') return randomUUID.call(globalThis.crypto);
  const getRandomValues = globalThis.crypto?.getRandomValues;
  if (typeof getRandomValues === 'function') {
    const bytes = new Uint8Array(16);
    getRandomValues.call(globalThis.crypto, bytes);
    // RFC 4122 v4: version nibble 4, variant bits 10.
    bytes[6] = (bytes[6]! & 0x0f) | 0x40;
    bytes[8] = (bytes[8]! & 0x3f) | 0x80;
    const hex = [...bytes]
      .map((byte) => byte.toString(16).padStart(2, '0'))
      .join('');
    return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
  }
  throw new Error('Secure randomness is unavailable: cannot generate a payment id.');
}

/** UUID shape (v4 or any version): what newPaymentId produces. Kept for
 * reference; parse/build accept any non-empty id (existing shared links
 * and test fixtures use opaque ids), so this is not a gate. */
export const PAYMENT_ID_PATTERN =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/**
 * Starknet carve-out (payment-chain allowlist expansion, 2026-12-04):
 * a Starknet address is 0x + up to 64 hex digits — the same shape as
 * a raw 32-byte private key — so detectAddressFormat reports it as a
 * secret and the generic rule rejects it. A payment link whose chain
 * is explicitly starknet may carry one, validated with
 * isValidStarknetAddress in that context only. Every other context
 * (seed import, send, key handling) keeps the generic rejection:
 * this helper is called only from the payment-link build/parse pair,
 * and only when the link's own chain field says starknet. A value
 * that fails Starknet validation is still rejected, and a Starknet
 * address on any other chain is still rejected by the chain checks
 * below. The address is used only as a payment recipient — never as
 * a key — so accepting it here cannot expose a secret.
 */
function isStarknetPaymentAddress(chain: string, address: string): boolean {
  return chain === 'starknet' && isValidStarknetAddress(address.trim());
}

/**
 * Sui / Provenance carve-outs (2026-12-14, manual-create bug): both
 * became payable 2026-12-13 (history-verified / payable), but neither
 * address form is known to detectAddressFormat — a Sui address is
 * 0x + 64 hex (read as a private key, like Starknet/Aptos) and a
 * Provenance address is pb1 bech32 (no pattern at all). All-payable
 * creation therefore failed with "Invalid payment address." while
 * the ETH-only demo worked. Same scoped rule as Starknet: accept
 * only when the link's own chain names that chain and the value
 * validates for it (address-book.ts rules). A Sui-shaped value on
 * any other chain stays rejected as a secret.
 */
function isChainScopedPaymentAddress(chain: string, address: string): boolean {
  const value = address.trim();
  if (isStarknetPaymentAddress(chain, value)) return true;
  if (chain === 'sui') return /^0x[0-9a-fA-F]{64}$/.test(value);
  if (chain === 'provenance') return isValidProvenanceAddress(value);
  // Iter16 matrix: Aptos was missing from this carve-out, so a
  // legacy single-chain Aptos link (0x + 64 hex, read as a
  // secret) was refused at build and parse while the multi form
  // accepted it. Same scoped rule and shape as the multi path.
  if (chain === 'aptos') return /^0x[0-9a-fA-F]{1,64}$/.test(value);
  return false;
}

/**
 * Round 89: the zero address is a burn address on every 0x chain
 * (EVM, Ronin form, Aptos, Starknet, Sui) — a payment sent there
 * is lost for good, and no merchant wallet sits behind it. A link
 * naming it (hand-edited or a creation bug) must refuse, never
 * render a payable QR. The same value as a token contract names
 * no token at all.
 */
function isZeroHexAddress(value: string): boolean {
  const trimmed = value.trim().toLowerCase();
  if (trimmed.startsWith('ronin:')) return /^0{40}$/.test(trimmed.slice(6));
  return /^0x0+$/.test(trimmed);
}

/**
 * A14: a token contract as it may appear in a link — no
 * whitespace anywhere (a padded known contract could defeat
 * the verified-token lookup and reopen relabelling, and the
 * URI builder refuses it, degrading the QR to a broken send
 * link under "exact amount" wording) and the chain's own
 * contract format, the same check buildPaymentUri applies.
 */
function isValidLinkTokenContract(chain: ChainId, contract: string): boolean {
  return (
    contract.length <= 512 &&
    !/\s/.test(contract) &&
    !isZeroHexAddress(contract) &&
    isValidPaymentToken(chain, contract)
  );
}

/**
 * Round 94: the same refusal for the non-0x chains' zero/burn
 * forms, each verified payable in a probe before this fix —
 * TRON zero, the Bitcoin burn address, TON zero (friendly and
 * raw forms), Solana system-program address. Exact known
 * values only; no pattern that could refuse a real wallet.
 */
function isZeroOrBurnAddress(chain: string, value: string): boolean {
  if (isZeroHexAddress(value)) return true;
  const trimmed = value.trim();
  if (chain === 'trx') return trimmed === 'T9yD14Nj9j7xAB4dbGeiX9h8unkKHxuWwb';
  if (chain === 'btc') return trimmed === '1111111111111111111114oLvT2';
  if (chain === 'sol') return trimmed === '11111111111111111111111111111111';
  if (chain === 'ton') {
    return /^0:0{64}$/.test(trimmed) || /^[EU]QA{43}[A-Za-z0-9_-]{3}$/.test(trimmed);
  }
  return false;
}

/**
 * Validate the params before a link is built (L-20): build must never
 * emit a link parse rejects. Mirrors parsePaymentPageLink's rules —
 * the same chain, address, amount, token, label and expiry checks —
 * and throws on the first failure. The payment-create screen
 * pre-validates amount and label, so this is the seam's own guard,
 * not the UI's. The id is checked only for non-empty and length, like
 * parse: it is an opaque client-generated identifier, not necessarily
 * a UUID (existing shared links and fixtures use opaque ids).
 */
export function validatePaymentPageParams(params: PaymentPageParams): void {
  if (params.id.trim() === '' || params.id.length > 128) {
    throw new Error('Invalid payment id.');
  }
  if (!isSupportedChain(params.chain)) {
    throw new Error('Unknown payment chain.');
  }
  if (isZeroOrBurnAddress(params.chain, params.address)) {
    throw new Error('Invalid payment address.');
  }
  const format = detectAddressFormat(params.address.trim());
  if (format === null || format.kind === 'secret') {
    // Starknet carve-out (see isStarknetPaymentAddress): build must
    // never emit a link parse rejects, so the same scoped rule
    // applies here — accept only a valid Starknet address on a link
    // whose chain is explicitly starknet. When the carve-out accepts,
    // the format-kind checks below do not run: there is no format to
    // check (the original code threw here, so format was never null
    // below it — the else-if keeps that invariant).
    if (!isChainScopedPaymentAddress(params.chain, params.address)) {
      throw new Error('Invalid payment address.');
    }
  } else if (format.kind === 'chain' && format.chain !== params.chain) {
    throw new Error('Payment address is for the wrong network.');
  } else if (format.kind === 'evm' && CHAINS[params.chain].evmChainId === null) {
    throw new Error('Invalid payment address.');
  }
  if (params.tokenContract !== undefined) {
    // A14: whitespace / wrong-chain-format contracts are refused
    // at build, exactly as parse refuses them.
    if (!isValidLinkTokenContract(params.chain, params.tokenContract)) {
      throw new Error('Invalid payment token.');
    }
    if (
      params.tokenDecimals === undefined ||
      !Number.isSafeInteger(params.tokenDecimals) ||
      params.tokenDecimals < 0 ||
      params.tokenDecimals > 36
    ) {
      throw new Error('Invalid payment token decimals.');
    }
    if (
      params.tokenSymbol !== undefined &&
      (isBlankDisplayText(params.tokenSymbol, 12) || params.tokenSymbol.length > 12)
    ) {
      throw new Error('Invalid payment token symbol.');
    }
  }
  if (
    params.tokenContract === undefined &&
    ((params.tokenSymbol !== undefined &&
      params.tokenSymbol !== chainConfig(params.chain).symbol) ||
      params.tokenDecimals !== undefined)
  ) {
    // A10/A11: symbol/decimals beside no contract are a relabel
    // attempt or an ambiguous link — never build one.
    throw new Error('Invalid payment token.');
  }
  if (params.amount.trim().length > PAYMENT_AMOUNT_MAX_LENGTH) {
    throw new Error('Invalid payment amount.');
  }
  const expected = paymentExpectedBaseUnits(params);
  if (expected === null || expected === '0') {
    throw new Error('Invalid payment amount.');
  }
  if (isPaymentAmountTooLarge(params.chain, expected, params.tokenContract)) {
    // A12: past the chain word/supply bound the QR is unpayable.
    throw new Error('Payment amount is too large for this network.');
  }
  if (
    isBlankDisplayText(params.label, PAYMENT_LABEL_MAX_LENGTH) ||
    params.label.length > PAYMENT_LABEL_MAX_LENGTH
  ) {
    throw new Error('Invalid payment label.');
  }
  if (
    params.expiresAtMs !== null &&
    (!Number.isSafeInteger(params.expiresAtMs) || params.expiresAtMs <= 0)
  ) {
    throw new Error('Invalid payment expiry.');
  }
  // P3: building a NEW link requires a real creation time — the
  // builder must never emit another unknown-age link. (Parsing a
  // legacy link without iat is the only source of createdAtMs
  // null, and it never passes through here.)
  if (!isKnownCreatedAtMs(params.createdAtMs)) {
    throw new Error('Invalid payment creation time.');
  }
  validatePaymentOptions(params);
}

/**
 * P3: a creation time is known only when it is a safe integer
 * of at least one second, not dated more than a day ahead of
 * this clock (the parser's iat rule). The one-second floor is
 * the builder's iat edge: iat is whole seconds
 * (floor(createdAtMs / 1000)), so a createdAtMs under 1000
 * would build iat=0, which the parser refuses — the builder
 * must never emit a link its own parser rejects. Anything
 * else — null, undefined, NaN, a fraction, a sub-second or
 * far-future value from a bypassing caller — is unknown age
 * and fails closed wherever age matters.
 */
export function isKnownCreatedAtMs(value: number | null | undefined): value is number {
  return (
    typeof value === 'number' &&
    Number.isSafeInteger(value) &&
    value >= 1000 &&
    value <= Date.now() + 24 * 60 * 60 * 1000
  );
}

/**
 * Build the shareable payment-page link. The origin is the app's own
 * origin (window.location.origin at the call site); the deployment
 * subpath is kept via appBasePath, exactly like buildBawaSendLink —
 * a link shared from the Pages preview keeps its /bawa/ prefix.
 */
export function buildPaymentPageLink(origin: string, params: PaymentPageParams): string {
  validatePaymentPageParams(params);
  const query = new URLSearchParams();
  query.set('chain', params.chain);
  query.set('to', params.address);
  // A32: plain decimal only in the link (see canonicalPaymentAmountText).
  query.set('amount', canonicalPaymentAmountText(params.amount) ?? params.amount);
  if (params.tokenContract !== undefined) {
    query.set('token', params.tokenContract);
    // A known contract is written with its verified decimals/symbol,
    // never a constructor-supplied relabel (see knownPaymentToken).
    query.set('dec', String(paymentDecimals(params)));
    if (params.tokenSymbol !== undefined) {
      query.set('sym', cleanDisplayText(paymentSymbol(params), 12));
    }
  }
  query.set('label', cleanDisplayText(params.label, PAYMENT_LABEL_MAX_LENGTH));
  appendPaymentOptions(query, params);
  if (params.expiresAtMs !== null) {
    query.set('exp', String(Math.floor(params.expiresAtMs / 1000)));
  }
  // P3/A24: always carry the creation time so an earlier payment
  // to a reused address cannot satisfy this invoice.
  // validatePaymentPageParams has already refused unknown age.
  query.set('iat', String(Math.floor((params.createdAtMs as number) / 1000)));
  query.set('id', params.id);
  return `${origin.replace(/\/$/, '')}${appBasePath()}/pay?${query.toString()}`;
}

/**
 * P3/A24: parse the link-carried creation time (iat, epoch
 * seconds). Absent = unknown age, a link issued before iat
 * existed (null; no earlier-payment filter, no synthetic
 * timestamp, warning + no auto-redirect downstream). Present
 * but malformed or dated
 * more than a day ahead of the payer's clock = invalid link,
 * never silently ignored.
 */
function parseIssuedAtMs(
  query: URLSearchParams,
): { ok: true; issuedAtMs: number | null } | { ok: false } {
  const iat = query.get('iat');
  if (iat === null) return { ok: true, issuedAtMs: null };
  if (iat.length > 15 || !/^\d+$/.test(iat)) return { ok: false };
  const issuedAtMs = Number(iat) * 1000;
  if (
    !Number.isSafeInteger(issuedAtMs) ||
    issuedAtMs <= 0 ||
    issuedAtMs > Date.now() + 24 * 60 * 60 * 1000
  ) {
    return { ok: false };
  }
  return { ok: true, issuedAtMs };
}

/**
 * Parse + validate a payment-page link. Every field is re-validated:
 * a hand-edited link can never inject an invalid payment (unknown
 * chain, a phrase instead of an address, an address for the wrong
 * chain, a bad amount, a missing label). Expiry is NOT rejected here
 * — an expired link still parses so the page can say so.
 */
export function parsePaymentPageLink(search: string): PaymentPageLinkResult {
  const fail = (reason: string): PaymentPageLinkResult => ({ ok: false, reason });
  // Iter51: bound the raw query before parsing it whole on
  // page load; a builder-made link is far below this.
  if (search.length > 65_536) return fail('This payment link is too long.');
  const query = new URLSearchParams(search.startsWith('?') ? search : `?${search}`);
  // A11: duplicated singleton keys are two readings of one money
  // link (amount=1&amount=999) — invalid, never first-wins. A mode
  // key here is likewise ambiguous: dispatch owns mode, and a
  // legacy link carrying one is not a legacy link.
  if (
    query.get('mode') !== null ||
    hasDuplicateSingletonKey(query, [
      'net', 'chain', 'to', 'amount', 'token', 'dec', 'sym', 'label',
      'exp', 'iat', 'id', ...PAYMENT_OPTION_KEYS,
    ])
  ) {
    return fail(
      'This payment link repeats a field, so it has two readings. Ask the merchant for a new link.',
    );
  }

  // Round 75: single pages are mainnet-only. A crafted
  // net=devnet single link rendered as an ordinary mainnet
  // payment — a payer told it was a test could send real
  // funds. Devnet pages are multi links; refuse the rest.
  const netRaw = query.get('net');
  if (netRaw !== null && netRaw !== 'mainnet') {
    return fail(
      netRaw === 'devnet'
        ? 'This is a devnet test link in single-token form, which Bawa does not pay. Ask the merchant for a new link.'
        : 'This payment link names an unknown network mode.',
    );
  }

  const chain = query.get('chain');
  if (chain === null || !isSupportedChain(chain)) {
    return fail('This payment link names an unknown network.');
  }
  const address = query.get('to');
  if (address === null || address.length > 512 || address.trim() === '') {
    return fail('This payment link has no payment address.');
  }
  if (isZeroOrBurnAddress(chain, address)) {
    return fail(
      'This payment link pays the zero address, where funds are lost. Ask the merchant for a new link.',
    );
  }
  const format = detectAddressFormat(address.trim());
  if (format === null || format.kind === 'secret') {
    // Starknet carve-out (see isStarknetPaymentAddress): a 0x+64hex
    // Starknet address reads as a private key to the generic
    // detector — accept it only when the link's chain is explicitly
    // starknet and it validates as one. When the carve-out accepts,
    // the chain/evm checks below do not run: there is no format to
    // check (the original code failed here, so format was never null
    // below it — the else-if keeps that invariant).
    if (!isChainScopedPaymentAddress(chain, address)) {
      return fail('This payment link has an invalid payment address.');
    }
  } else if (format.kind === 'chain' && format.chain !== chain) {
    return fail(
      `This payment link is for ${chainConfig(chain).displayName}, but its address is a ${format.label} address.`,
    );
  } else if (format.kind === 'evm' && CHAINS[chain].evmChainId === null) {
    return fail('This payment link has an invalid payment address.');
  }

  const amount = query.get('amount');
  if (amount === null || amount.trim() === '') {
    return fail('This payment link has no amount.');
  }
  if (amount.trim().length > PAYMENT_AMOUNT_MAX_LENGTH) {
    return fail('This payment link has an invalid amount.');
  }
  const tokenContract = query.get('token') ?? undefined;
  let tokenDecimals: number | undefined;
  let tokenSymbol: string | undefined;
  if (tokenContract !== undefined) {
    // A14: a padded or wrong-format contract is an invalid link,
    // never a payable page whose QR silently degrades.
    if (!isValidLinkTokenContract(chain, tokenContract)) return fail('This payment link has an invalid token.');
    const dec = query.get('dec');
    if (dec === null || dec.length > 15 || !/^\d+$/.test(dec)) {
      return fail('This payment link is missing the token decimals.');
    }
    tokenDecimals = Number(dec);
    if (!Number.isSafeInteger(tokenDecimals) || tokenDecimals < 0 || tokenDecimals > 36) {
      return fail('This payment link has invalid token decimals.');
    }
    tokenSymbol = query.get('sym') ?? undefined;
    if (tokenSymbol !== undefined && (isBlankDisplayText(tokenSymbol, 12) || tokenSymbol.length > 12)) {
      return fail('This payment link has an invalid token symbol.');
    }
  }
  // Validate at the decimals the page will actually use: for a
  // known contract the verified decimals win over the link's dec,
  // so an amount valid only at a spoofed dec (25.1234567 USDC at
  // dec=18) is rejected here instead of parsing and then pricing
  // to null/0 on the payer page.
  if (
    tokenContract === undefined &&
    (query.get('sym') !== null || query.get('dec') !== null)
  ) {
    // A10/A11: a symbol/decimals with no token contract can only
    // relabel the native coin — refuse instead of ignoring.
    return fail('This payment link has an invalid token.');
  }
  const decimals =
    tokenContract !== undefined
      ? (knownTokenFor(chain, tokenContract)?.decimals ??
        (tokenDecimals as number))
      : CHAIN_DECIMALS[chain];
  const expected = decimalToBaseUnits(amount.trim(), decimals);
  if (expected === null || expected === '0') {
    return fail('This payment link has an invalid amount.');
  }
  if (isPaymentAmountTooLarge(chain, expected, tokenContract)) {
    // A12: beyond the chain bound no wallet can pay this amount;
    // the page must say so instead of showing an "exact" QR.
    return fail(
      'This payment amount is too large for this network. Ask the merchant for a new link.',
    );
  }

  const label = query.get('label');
  if (label !== null && label.length > PAYMENT_LABEL_MAX_LENGTH) {
    return fail('This payment link label is too long.');
  }
  if (label === null || cleanDisplayText(label, PAYMENT_LABEL_MAX_LENGTH) === '') {
    return fail('This payment link has no label.');
  }
  // Batch 1: no exp parameter means no expiry (new links).
  // A present-but-malformed exp still fails; already-issued
  // links keep their expiry exactly as encoded.
  const exp = query.get('exp');
  let expiresAtMs: number | null = null;
  if (exp !== null) {
    if (exp.length > 15 || !/^\d+$/.test(exp)) {
      return fail('This payment link has an invalid expiry.');
    }
    expiresAtMs = Number(exp) * 1000;
    if (!Number.isSafeInteger(expiresAtMs) || expiresAtMs <= 0) {
      return fail('This payment link has an invalid expiry.');
    }
  }
  const id = query.get('id');
  if (id === null || id.trim() === '' || id.length > 128) {
    return fail('This payment link has no payment id.');
  }
  const issued = parseIssuedAtMs(query);
  if (!issued.ok) return fail('This payment link has an invalid creation time.');
  const parsedOptions = parsePaymentOptions(query);
  if (!parsedOptions.ok) return fail(parsedOptions.reason);

  return {
    ok: true,
    params: {
      id: id.trim(),
      chain,
      address: address.trim(),
      // A32: canonicalise at parse so the page, its copied link
      // and the invoice all carry the plain-decimal form.
      amount: canonicalPaymentAmountText(amount) ?? amount.trim(),
      tokenContract,
      tokenDecimals,
      tokenSymbol: tokenSymbol === undefined ? undefined : cleanDisplayText(tokenSymbol, 12),
      label: cleanDisplayText(label, PAYMENT_LABEL_MAX_LENGTH),
      ...parsedOptions.options,
      expiresAtMs,
      // P3: absent iat stays unknown age (null) — never a
      // synthetic parse-time timestamp.
      createdAtMs: issued.issuedAtMs,
    },
  };
}

// --- Status machine -------------------------------------------------------

export type PaymentStatus =
  | 'pending'
  | 'partial'
  | 'settling'
  | 'completed'
  | 'expired'
  | 'overpaid';

/** One incoming transfer to the fresh address, as the watcher reports it. */
export interface PaymentIncomingTx {
  hash: string;
  /** P0: network the transfer was seen on, when the watcher knows it.
   * A transfer on any other network is never credited. */
  chain?: ChainId;
  /** P0: token contract the transfer moved, when known. A transfer of
   * any other token (or the native coin against a token invoice, and
   * vice versa) is never credited. Undefined = watcher already scoped
   * the query to this invoice's token (balance watch). */
  tokenContract?: string | null;
  /** A4: actual recipient the transfer paid, when the adapter
   * carries it. A transfer to any other address is never credited
   * (an indexer row for a stranger must not read as this payment).
   * Null/undefined = adapter does not carry it; the query scoping
   * is the only guarantee then. */
  recipient?: string | null;
  /** A7: identity of this transfer within its transaction (one
   * ERC-20 Transfer log of a batch/multisend, one output). Two
   * rows sharing a hash but carrying distinct transferIds are
   * distinct transfers and both count; the same transferId handed
   * twice is the same transfer and counts once. Absent = legacy
   * hash-only identity. */
  transferId?: string;
  /** Raw smallest-unit integer as a decimal string. */
  amountBaseUnits: string;
  status: 'confirmed' | 'pending' | 'failed';
  confirmations: number | null;
  blockHeight: number | null;
  feeBaseUnits: string | null;
  explorerUrl: string | null;
  /** Unix epoch milliseconds, or null when unknown. */
  timestamp: number | null;
  /**
   * How this row was detected. 'balance' = inferred from the
   * address token balance (SPL / Jetton / TRC-20 watch): there is
   * no transaction, hash or timestamp behind it, so it is
   * detection, never confirmation — derivePaymentStatus never
   * completes a payment on a balance-detected row, whatever its
   * adapter status says. Absent = a transaction-history row.
   */
  detection?: 'balance' | 'transaction';
}

/**
 * R5 (Lane B): the merge key for incoming payer transfers. Hashed
 * rows dedupe by hash (the shallow row wins on conflict — it is the
 * newest read). Hash-less rows (Aptos: the adapter returns no hash)
 * cannot dedupe by hash — two transfers to one address would
 * collapse to one and the received total would drop on the next poll
 * — so they key on amount + timestamp instead. (mergeHistories in
 * receive-discovery.ts applies the same rule to AdapterTx rows.)
 */
export function paymentTxHashKey(hash: string): string {
  return /^0x[0-9a-fA-F]+$/.test(hash) ? hash.toLowerCase() : hash;
}

export function incomingTxMergeKey(tx: PaymentIncomingTx): string {
  if (tx.hash === '') return `|${tx.amountBaseUnits}|${tx.timestamp ?? ''}`;
  const hashKey = paymentTxHashKey(tx.hash);
  return tx.transferId === undefined ? hashKey : `${hashKey}|${tx.transferId}`;
}

/**
 * A7: stamp each hashed row with its identity within the
 * transaction. Adapters emit one row per ERC-20 Transfer log, so
 * one batch/multisend transaction can carry two transfers to the
 * invoice address under one hash — hash-only dedup counted only
 * the first and a full payment read Partial for ever. The ordinal
 * is assigned per identical (hash, amount, timestamp, recipient)
 * group within one read, so the deep scan and the shallow poll
 * stamp the same transfer the same way and the merge below aligns
 * them; a read truncated mid-transaction still merges to the
 * fuller count. Hash-less rows (Aptos) keep counting separately.
 */
export function withTransferIds(
  rows: readonly PaymentIncomingTx[],
): PaymentIncomingTx[] {
  const seen = new Map<string, number>();
  return rows.map((tx) => {
    if (tx.hash === '' || tx.transferId !== undefined) return tx;
    const group = `${paymentTxHashKey(tx.hash)}|${tx.amountBaseUnits}|${tx.timestamp ?? ''}|${tx.recipient ?? ''}`;
    const ordinal = seen.get(group) ?? 0;
    seen.set(group, ordinal + 1);
    return { ...tx, transferId: `${tx.amountBaseUnits}|${tx.timestamp ?? ''}|${ordinal}` };
  });
}

/**
 * A7: merge the deep scan's finds into the shallow poll as a
 * multiset — per merge key the fuller read wins, never the sum.
 * The old Map union collapsed two identical hash-less Aptos
 * transfers (same amount + timestamp) into one whenever deep-found
 * rows existed, and two same-hash logs into one always. Shallow
 * rows win on conflict (newest read); deep rows beyond the shallow
 * multiplicity are appended.
 */
export function mergeIncomingTxs(
  shallow: readonly PaymentIncomingTx[],
  deep: readonly PaymentIncomingTx[],
): PaymentIncomingTx[] {
  const shallowCounts = new Map<string, number>();
  for (const tx of shallow) {
    const key = incomingTxMergeKey(tx);
    shallowCounts.set(key, (shallowCounts.get(key) ?? 0) + 1);
  }
  const deepSeen = new Map<string, number>();
  const extra: PaymentIncomingTx[] = [];
  for (const tx of deep) {
    const key = incomingTxMergeKey(tx);
    const ordinal = deepSeen.get(key) ?? 0;
    deepSeen.set(key, ordinal + 1);
    if (ordinal >= (shallowCounts.get(key) ?? 0)) extra.push(tx);
  }
  return [...shallow, ...extra];
}

export interface PaymentStatusResult {
  status: PaymentStatus;
  /** Total received, base units (failed transfers excluded). */
  receivedBaseUnits: string;
  expectedBaseUnits: string;
  /** Still owed, base units (0 when paid in full or overpaid). */
  remainingBaseUnits: string;
  /** The transfer that first brought the total to the expected amount (chronological), if any. */
  completingTx: PaymentIncomingTx | null;
  /** Incoming transfers that count toward this payment (failed excluded), chronological. */
  countedTxs: PaymentIncomingTx[];
  /**
   * Batch 4: true when the completing transfer landed after a legacy
   * link's expiry (BTCPay Expired + Paid late). The payment still
   * counts — post-expiry reconciliation — but the page names it, so
   * the merchant confirms before fulfilling. New links never expire,
   * so this is legacy-only.
   */
  paidLate: boolean;
  /**
   * A15: true when paidLate rests on observation, not a transfer
   * timestamp — a balance-watch completion (SPL/Jetton/TRC-20,
   * timestamp null) first seen after expiry. It may have arrived
   * in time; the page says "seen after expiry" and the merchant
   * confirms, instead of plain "Paid" or a false "paid late".
   */
  paidLateObserved: boolean;
  /**
   * P2 (iter3): true when any counted transfer landed after a
   * legacy link's expiry — including a late partial that never
   * completes. The expired summary must not claim such money
   * "arrived before expiry".
   */
  receivedLate: boolean;
  /** True when completion relied on the merchant's underpayment tolerance. */
  withinTolerance: boolean;
  /**
   * A24: transfers to this address timestamped before the link
   * was created (minus the skew margin). They never count —
   * a reused address's earlier payment must not read as this
   * invoice paid — and the page names them so the reuse is
   * visible instead of silently ignored.
   */
  earlierTxs: PaymentIncomingTx[];
  /** P0: failed/reverted transfers to the address (deduped). They move
   * no funds and never count, but the page must say a payment failed
   * instead of silently staying on Waiting. */
  failedTxs: PaymentIncomingTx[];
  /**
   * P3: true when the link carries no usable creation time
   * (legacy link without iat, or a caller-supplied invalid
   * createdAtMs). Age-based filtering is impossible, so an
   * earlier payment to a reused address cannot be told apart
   * from this invoice's payment. The payment still completes
   * once confirmed; the page warns and never auto-redirects.
   * Known residual (decision-gated, error-fix 2026-12-25): the
   * clean payer UI shows no unknown-age warning, and the
   * pruned-receipt endpoint sweep means an ancient transfer
   * counted by a no-iat link can now reach Paid/overpaid
   * instead of sticking at Detected. Restoring a warning or
   * sunsetting unsigned links is the owner's call — no UI
   * change here without a preview verdict.
   */
  unknownAge: boolean;
  /**
   * P3, fail-closed in the core: true only for a confirmed
   * completed/overpaid payment on a known-age link. Settling,
   * partial, pending, expired and every unknown-age state are
   * false, so no caller can auto-return a payer as paid before
   * confirmation, or on a link whose age cannot be checked.
   * A manual Return button on a confirmed payment is separate.
   */
  autoRedirectAllowed: boolean;
  /**
   * True when any counted transfer was detected from the address
   * balance rather than seen as a transaction (SPL / Jetton /
   * TRC-20 token watch). Such a payment is never completed or
   * overpaid here and never auto-redirects: the page shows
   * "Detected — verify on-chain" and the merchant verifies
   * before fulfilling (README payment section).
   */
  balanceDetected: boolean;
}

function addBaseUnits(a: string, b: string): string {
  return (BigInt(a) + BigInt(b)).toString();
}

function compareBaseUnits(a: string, b: string): number {
  const diff = BigInt(a) - BigInt(b);
  return diff < 0n ? -1 : diff > 0n ? 1 : 0;
}

/**
 * The transfers that constitute this payment: the counted transfers
 * up to and including the completing transfer, in chronological
 * order. A transfer that arrives AFTER the payment is already
 * complete is not part of this payment — it is an overpayment or an
 * unrelated transfer to a reused address — and it never vetoes
 * completion (D3). Transfers BEFORE the completing transfer do
 * count: a partial payment is part of the payment and must confirm
 * too. Empty when no transfer completed the payment yet.
 */
export function paymentSetTxs(
  countedTxs: readonly PaymentIncomingTx[],
  completingTx: PaymentIncomingTx | null,
): PaymentIncomingTx[] {
  if (completingTx === null) return [];
  const index = countedTxs.indexOf(completingTx);
  if (index === -1) return [];
  return countedTxs.slice(0, index + 1);
}

/**
 * A003: a verdict binds the transfer it assessed, not just its
 * hash. When the verdict carries the recipient, amount or token
 * it observed, each must match this invoice and this row —
 * including the amount actually received, so a transfer-tax
 * token that delivers less than the event figure cannot settle
 * the full invoice amount. Absent fields are unbound (older
 * verdict producers), never a mismatch.
 */
function verdictBindsTransfer(
  verdict: PaymentPolicyVerdict,
  tx: PaymentIncomingTx,
  params: PaymentPageParams,
): boolean {
  if (
    verdict.recipient !== undefined &&
    verdict.recipient !== null &&
    verdict.recipient !== '' &&
    !sameAddress(params.chain, verdict.recipient, params.address)
  ) {
    return false;
  }
  if (
    verdict.amountBaseUnits !== undefined &&
    verdict.amountBaseUnits !== null &&
    verdict.amountBaseUnits !== tx.amountBaseUnits
  ) {
    return false;
  }
  if (verdict.tokenContract !== undefined) {
    const expectedToken = params.tokenContract ?? null;
    if (expectedToken === null) {
      if (verdict.tokenContract !== null) return false;
    } else if (
      verdict.tokenContract === null ||
      !sameContract(params.chain, verdict.tokenContract, expectedToken)
    ) {
      return false;
    }
  }
  return true;
}

/**
 * Derive the payment status from the incoming transfers to the fresh
 * address. Pure: the watcher supplies the transfers, this decides.
 *
 * Order matters: a full (or over-) payment wins over expiry
 * (post-expiry reconciliation — a late payment still counts); expiry
 * only forces `expired` while the page is underpaid. Failed transfers
 * move no funds and are excluded from the total.
 *
 * C-M07/P3: `verdicts` carries the confirmation-policy verdict per
 * transfer hash (from `wallet/payment-confirmation.ts`). When the
 * caller supplies the verdict channel (both payer pages always do),
 * derive fails closed inside the core: on a chain with a chain view
 * (BTC, TRX, TON, every EVM chain) a hashed transfer counts as
 * confirmed only when its verdict is present, available and
 * settlement-eligible under the pinned policy (BTC 6 confirmations;
 * ETH finalised + 12; Fuse/ETC confirmations-only 12/100 with
 * canonical hash, R20; TRX solidified; TON anchored and delivered —
 * TON caps at `included` from the single-transaction view, see
 * `wallet/payment-confirmation.ts`). A missing verdict (fetch not
 * landed yet) or `unavailable` (fetch failed) is settling, never a
 * fall-back to the adapter's any-depth `status === 'confirmed'` —
 * so no paid state, and no paid return, before confirmation. The
 * adapter status rules only where no verdict can exist: a chain
 * with no chain view. A balance-detected row (SPL / Jetton /
 * TRC-20 token watch — no hash, no timestamp, never a synthetic
 * one) is detection, not confirmation: it can make a payment
 * partial or settling, never completed/overpaid, and never
 * auto-redirects, whatever status the watcher stamped on it.
 * `verdicts` is a required argument (A003): the preliminary/
 * counting call passes an empty map, which fails closed exactly
 * like a verdict fetch that has not landed — it must not render
 * a paid state. `consumedHashes` (A001) names transfer hashes
 * already consumed by a DIFFERENT invoice on this device; they
 * never count again here, so one transfer cannot complete two
 * invoices. The completing hash of THIS invoice is excluded by
 * the caller (see consumedPaymentHashesFor).
 *
 * D3: confirmation is judged on the PAYMENT SET only — the counted
 * transfers up to and including the completing transfer
 * (paymentSetTxs). The old rule required EVERY counted transfer to
 * confirm, so an unrelated newer unfinalized incoming transfer to
 * a reused address vetoed completion forever: on Base (finalised
 * lag ~25 minutes, blocks ~0.2 s apart) any busy address always
 * had a newer unfinalized transfer, and the payment never
 * completed even though the payment itself was finalised with
 * thousands of confirmations. A transfer after completion is not
 * this payment, so it cannot veto it; a transfer before completion
 * is part of this payment, so it still must confirm.
 */
export function derivePaymentStatus(
  params: PaymentPageParams,
  incoming: readonly PaymentIncomingTx[],
  nowMs: number,
  verdicts: ReadonlyMap<string, PaymentPolicyVerdict>,
  consumedHashes?: ReadonlySet<string>,
): PaymentStatusResult {
  // Runtime backstop for untyped callers: a missing verdict map
  // is an empty one (fail-closed), never an adapter fall-back.
  const verdictMap: ReadonlyMap<string, PaymentPolicyVerdict> =
    verdicts ?? new Map();
  const expected = paymentExpectedBaseUnits(params);
  if (expected === null) throw new Error('Invalid payment amount.');
  const onThisInvoice = (tx: PaymentIncomingTx): boolean => {
    // P0: wrong/unsupported network is never credited, even if a
    // watcher row somehow carries another chain's transfer.
    if (tx.chain !== undefined && tx.chain !== params.chain) return false;
    if (tx.tokenContract !== undefined) {
      if (params.tokenContract === undefined) {
        if (tx.tokenContract !== null) return false;
      } else if (
        tx.tokenContract === null ||
        !sameContract(params.chain, tx.tokenContract, params.tokenContract)
      ) {
        return false;
      }
    }
    // A4: a transfer the adapter says paid someone else is never
    // credited, however it entered the history list.
    if (
      tx.recipient !== undefined &&
      tx.recipient !== null &&
      tx.recipient !== '' &&
      !sameAddress(params.chain, tx.recipient, params.address)
    ) {
      return false;
    }
    return true;
  };
  // A24/A001: a transfer timestamped before this link existed is
  // an earlier payment to a reused address. The two-minute margin
  // absorbs merchant/payer clock skew and block-timestamp
  // granularity for a payment made straight after creation.
  // Timestamp-less balance-watch rows cannot be placed either
  // way. On a known-age link they keep counting (the address was
  // fresh at iat; named residual: a pre-existing balance on a
  // reused balance-watched address still reads as received). On
  // an unknown-age link they cannot complete the payment (Lane
  // B): with no iat and no transfer timestamp there is nothing
  // tying that balance to this invoice, so it reads as settling
  // — never Paid, never a paid return — until a hashed transfer
  // proves it.
  // P3: unknown age fails closed here, in the core — any
  // createdAtMs that is not a known creation time (null legacy,
  // or an invalid value from a bypassing caller) is unknown.
  const unknownAge = !isKnownCreatedAtMs(params.createdAtMs);
  const isEarlierTx = (tx: PaymentIncomingTx): boolean =>
    !unknownAge &&
    tx.timestamp !== null &&
    tx.timestamp < (params.createdAtMs as number) - PAYMENT_IAT_SKEW_MS;
  // A26: a zero-amount row moved no money. It must not join the
  // payment set (a pending 0-value transfer vetoed Paid forever),
  // nor read as an earlier/failed payment.
  const isZeroAmount = (tx: PaymentIncomingTx): boolean =>
    /^0+$/.test(tx.amountBaseUnits);
  const earlierTxs = incoming.filter(
    (tx) =>
      onThisInvoice(tx) &&
      tx.status !== 'failed' &&
      isValidProviderBaseUnits(tx.amountBaseUnits) &&
      !isZeroAmount(tx) &&
      isEarlierTx(tx),
  );
  // A26: the same hash reported both failed and counted (pending/
  // confirmed) is one transfer that progressed — the counted row
  // wins, so it is not also named a failed attempt beside Paid.
  const countedKeys = new Set(
    incoming
      .filter(
        (tx) =>
          onThisInvoice(tx) &&
          !isEarlierTx(tx) &&
          tx.status !== 'failed' &&
          tx.hash !== '' &&
          !(consumedHashes?.has(paymentTxHashKey(tx.hash)) ?? false) &&
          verdictMap.get(paymentTxHashKey(tx.hash))?.state !== 'reverted' &&
          isValidProviderBaseUnits(tx.amountBaseUnits) &&
          !isZeroAmount(tx),
      )
      .map((tx) => incomingTxMergeKey(tx)),
  );
  const failedTxs = incoming
    .filter(
      (tx) =>
        onThisInvoice(tx) &&
        !isEarlierTx(tx) &&
        !isZeroAmount(tx) &&
        !(tx.hash !== '' && countedKeys.has(incomingTxMergeKey(tx))) &&
        (tx.status === 'failed' ||
          (tx.hash !== '' && verdictMap.get(paymentTxHashKey(tx.hash))?.state === 'reverted')),
    )
    .filter((tx, index, all) =>
      tx.hash === ''
        ? true
        : all.findIndex(
            (other) => incomingTxMergeKey(other) === incomingTxMergeKey(tx),
          ) === index,
    );
  const counted = incoming
    .filter(onThisInvoice)
    .filter(
      (tx) =>
        tx.hash === '' ||
        !(consumedHashes?.has(paymentTxHashKey(tx.hash)) ?? false),
    )
    .filter((tx) => !isEarlierTx(tx))
    // A21: bound provider amounts before BigInt sums them — a
    // million-digit string is a broken/compromised provider,
    // not a payment (80 digits covers uint256 with room).
    .filter(
      (tx) =>
        tx.status !== 'failed' &&
        isValidProviderBaseUnits(tx.amountBaseUnits) &&
        !isZeroAmount(tx),
    )
    .filter((tx) => {
      // R10 (Lane B): a reverted transfer moved no funds — it is not
      // counted as received, the same way a failed transfer is not.
      // The hash guard keeps hash-less rows (Aptos has no chain view,
      // so no verdict) out of the verdict lookup.
      if (tx.hash === '') return true;
      return verdictMap.get(paymentTxHashKey(tx.hash))?.state !== 'reverted';
    })
    .slice()
    .sort((a, b) => {
      if (a.timestamp === null && b.timestamp === null) return 0;
      if (a.timestamp === null) return 1;
      if (b.timestamp === null) return -1;
      return a.timestamp - b.timestamp;
    })
    // A watcher merge can hand the same transfer twice; counting
    // it twice could read a half payment as complete. Identity is
    // hash + transferId (A7): two logs of one batch transaction
    // both count, the same log twice counts once. Hash-less rows
    // keep counting separately (two real Aptos transfers can share
    // amount and timestamp).
    // A26: conflicting rows for one identity (a provider returning
    // pending + confirmed for one hash) resolve to the most
    // progressed row, never the earliest — the pending copy used
    // to stick a confirmed payment at Settling. Same-status
    // amount conflicts keep the smaller amount: provider
    // disagreement must never over-credit.
    .filter((tx, index, all) => {
      if (tx.hash === '') return true;
      const rank = (row: PaymentIncomingTx): number =>
        row.status === 'confirmed' ? 2 : row.status === 'pending' ? 1 : 0;
      const rivals = all.filter(
        (other) => incomingTxMergeKey(other) === incomingTxMergeKey(tx),
      );
      const bestRank = Math.max(...rivals.map(rank));
      if (rank(tx) !== bestRank) return false;
      const best = rivals.filter((row) => rank(row) === bestRank);
      const smallest = best.reduce(
        (min, row) =>
          BigInt(row.amountBaseUnits) < BigInt(min) ? row.amountBaseUnits : min,
        best[0]?.amountBaseUnits ?? tx.amountBaseUnits,
      );
      if (tx.amountBaseUnits !== smallest) return false;
      // First such row by position — the same object handed
      // twice (deep + shallow) must still count once.
      return index === all.findIndex(
        (row) =>
          incomingTxMergeKey(row) === incomingTxMergeKey(tx) &&
          rank(row) === bestRank &&
          row.amountBaseUnits === smallest,
      );
    });
  // Batch 4: merchant underpayment tolerance (BTCPay/NOWPayments
  // model) — exchange withdrawal fees shave amounts, so a merchant
  // may count a payment within tolerance as paid in full. The
  // effective threshold is expected minus the tolerated fraction,
  // floored; remaining still reports against the full expected
  // amount, and overpaid still means strictly more than expected.
  const toleranceBps = params.toleranceBps ?? 0;
  const tolerated =
    toleranceBps > 0
      ? (BigInt(expected) * BigInt(toleranceBps)) / 10_000n
      : 0n;
  const effectiveExpected = (BigInt(expected) - tolerated).toString();
  let received = '0';
  let completingTx: PaymentIncomingTx | null = null;
  for (const tx of counted) {
    received = addBaseUnits(received, tx.amountBaseUnits);
    if (completingTx === null && compareBaseUnits(received, effectiveExpected) >= 0) {
      completingTx = tx;
    }
  }
  const remaining =
    compareBaseUnits(received, expected) >= 0
      ? '0'
      : (BigInt(expected) - BigInt(received)).toString();
  // A27: one boundary rule everywhere — at the expiry instant
  // the link is expired (now >= expires), single and multi alike.
  const expired = params.expiresAtMs !== null && nowMs >= params.expiresAtMs;
  // C-M05: `overpaid` is a success state, so — like `completed` — it
  // is shown only once every transfer in the payment set is
  // confirmed on-chain. An overpayment that is still unconfirmed is
  // `settling`, never a success state before confirmation (see the
  // module header).
  // C-M07: a policy verdict, when present and available, replaces
  // the adapter status as the confirmation test for that transfer.
  // D3: only the payment set (paymentSetTxs) must confirm — a
  // transfer after completion is not this payment and never vetoes
  // it, so a busy reused address cannot block completion.
  const paymentSet = paymentSetTxs(counted, completingTx);
  // P3 fail-closed: same chain set as supportsPaymentChainView in
  // payment-confirmation.ts (kept inline — that module imports
  // types from here, so importing it back would cycle).
  const chainViewRequired =
    params.chain === 'btc' ||
    params.chain === 'trx' ||
    params.chain === 'ton' ||
    CHAINS[params.chain].evmChainId !== null;
  // Balance detection is not confirmation (README: balance-
  // detected SPL / Jetton / TRC-20 token payments are never
  // marked complete). The explicit provenance flag rules; the
  // shape check is the fail-closed backstop for a caller that
  // forgets it — a token row with no hash and no timestamp can
  // only have come from a balance read. A hash-less NATIVE row
  // with a timestamp (Aptos history) is a transaction row and
  // keeps the adapter-status rule below.
  const isBalanceDetected = (tx: PaymentIncomingTx): boolean =>
    tx.detection === 'balance' ||
    (params.tokenContract !== undefined &&
      tx.hash === '' &&
      tx.timestamp === null);
  const balanceDetected = counted.some(isBalanceDetected);
  const allConfirmed =
    paymentSet.length > 0 &&
    // Lane B: a hash-less balance-watch row is not confirmation
    // on an unknown-age link (see isEarlierTx note above).
    !(unknownAge && paymentSet.some((tx) => tx.hash === '')) &&
    // A001: a hashed row with no timestamp cannot be placed
    // against this link's creation time, so it can be detected
    // and counted toward settling/partial, never confirmed.
    !paymentSet.some((tx) => tx.hash !== '' && tx.timestamp === null) &&
    paymentSet.every((tx) => {
      if (isBalanceDetected(tx)) return false;
      if (chainViewRequired && tx.hash !== '') {
        const verdict = verdictMap.get(paymentTxHashKey(tx.hash));
        return (
          verdict !== undefined &&
          verdict.state !== 'unavailable' &&
          verdict.settlementEligible &&
          verdictBindsTransfer(verdict, tx, params)
        );
      }
      const verdict =
        tx.hash === '' ? undefined : verdictMap.get(paymentTxHashKey(tx.hash));
      if (verdict !== undefined && verdict.state !== 'unavailable') {
        return verdict.settlementEligible && verdictBindsTransfer(verdict, tx, params);
      }
      return tx.status === 'confirmed';
    });
  let status: PaymentStatus;
  if (compareBaseUnits(received, expected) > 0) {
    status = allConfirmed ? 'overpaid' : 'settling';
  } else if (compareBaseUnits(received, effectiveExpected) >= 0 && received !== '0') {
    status = allConfirmed ? 'completed' : 'settling';
  } else if (received !== '0') {
    status = expired ? 'expired' : 'partial';
  } else {
    status = expired ? 'expired' : 'pending';
  }
  // A15: a completing transfer with no timestamp (balance
  // watch) first observed after expiry is named late-observed,
  // never plain Paid — the merchant must confirm before
  // fulfilling either way.
  const paidLateObserved =
    params.expiresAtMs !== null &&
    completingTx !== null &&
    completingTx.timestamp === null &&
    nowMs >= params.expiresAtMs;
  const paidLate =
    params.expiresAtMs !== null &&
    completingTx !== null &&
    ((completingTx.timestamp !== null &&
      completingTx.timestamp > params.expiresAtMs) ||
      paidLateObserved);
  const receivedLate =
    params.expiresAtMs !== null &&
    counted.some(
      (tx) =>
        (tx.timestamp !== null && tx.timestamp > (params.expiresAtMs as number)) ||
        (tx.timestamp === null && nowMs >= (params.expiresAtMs as number)),
    );
  const withinTolerance =
    toleranceBps > 0 &&
    compareBaseUnits(received, expected) < 0 &&
    compareBaseUnits(received, effectiveExpected) >= 0;
  // P3: auto-redirect is a paid return, so it needs a confirmed
  // success state (completed/overpaid already require
  // allConfirmed) on a known-age link. Unknown-age completions
  // keep completing, with the warning, and stay on the page.
  const autoRedirectAllowed =
    !unknownAge &&
    // A003: a late payment stays on the page with its late
    // wording; the merchant return is never fired silently for
    // a payment that arrived after expiry.
    !paidLate &&
    allConfirmed &&
    (status === 'completed' || status === 'overpaid');
  return { status, receivedBaseUnits: received, expectedBaseUnits: expected, remainingBaseUnits: remaining, completingTx, countedTxs: counted, paidLate, paidLateObserved, receivedLate, withinTolerance, earlierTxs, failedTxs, unknownAge, autoRedirectAllowed, balanceDetected };
}

// --- Merchant records (localStorage, payment details only) ---------------

/** localStorage record: the payment details, so the merchant can find a shared link again. Never a seed, xpub or key. */
export const PAYMENT_PAGE_RECORDS_KEY = 'bawa-payment-pages:v1';

/** Max stored pages; the oldest drops off. */
export const PAYMENT_PAGE_RECORDS_CAP = 20;

export interface PaymentPageRecord extends PaymentPageParams {
  /** Merchant-created records always carry their real creation time; only a parsed legacy link is unknown-age. */
  createdAtMs: number;
  /** Last 4 chars of the phrase's API key at creation, for the merchant's own records. Null when the key was unavailable. */
  keyLast4: string | null;
  /**
   * S6 multi-token pages: the full shareable link, so the merchant's
   * Recent list can reopen the exact multi-token page. The summary
   * fields above (chain/address/amount) carry the pricing option only
   * — rebuilding a link from them would lose the other options.
   * Legacy records have no link; their link is rebuilt from the
   * summary fields as before.
   */
  link?: string;
  /** A001: hash of the transfer that completed this invoice, once known on this device. */
  completingTxHash?: string | null;
}

// In-memory fallback when localStorage is unavailable (private mode):
// the list still works for the session, it just does not persist.
let memoryRecords: PaymentPageRecord[] = [];

function readAllRecords(): PaymentPageRecord[] {
  let stored: PaymentPageRecord[] = [];
  try {
    const raw = globalThis.localStorage?.getItem(PAYMENT_PAGE_RECORDS_KEY);
    if (raw !== null && raw !== undefined && raw.length <= 2_000_000) {
      const parsed: unknown = JSON.parse(raw);
      // Iter45: bound the walk like the write cap below — a
      // crafted array was filtered whole on every read.
      if (Array.isArray(parsed)) {
        stored = (parsed as unknown[])
          .slice(0, 10_000)
          .filter(isPaymentPageRecord);
      }
    }
  } catch {
    // Storage unreadable — the session copy below is all there is.
  }
  // Session entries win over stored ones by id (they are the newer
  // copy when a write failed part-way), newest first.
  const byId = new Map<string, PaymentPageRecord>();
  for (const record of stored) byId.set(record.id, record);
  for (const record of memoryRecords) byId.set(record.id, record);
  // Iter45: reads cap at the write cap, newest first.
  return [...byId.values()]
    .sort((a, b) => b.createdAtMs - a.createdAtMs)
    .slice(0, PAYMENT_PAGE_RECORDS_CAP);
}

function isPaymentPageRecord(value: unknown): value is PaymentPageRecord {
  if (value === null || typeof value !== 'object') return false;
  const record = value as Partial<PaymentPageRecord>;
  if (
    typeof record.id !== 'string' ||
    typeof record.chain !== 'string' ||
    typeof record.address !== 'string' ||
    record.address.length > 512 ||
    typeof record.amount !== 'string' ||
    record.amount.length > 128 ||
    typeof record.label !== 'string' ||
    (typeof record.expiresAtMs !== 'number' && record.expiresAtMs !== null) ||
    typeof record.createdAtMs !== 'number' ||
    !Number.isSafeInteger(record.createdAtMs) ||
    record.createdAtMs <= 0 ||
    record.createdAtMs > Date.now() + 24 * 60 * 60 * 1000 ||
    (record.tokenContract !== undefined &&
      (typeof record.tokenContract !== "string" ||
        record.tokenContract.length > 256)) ||
    (record.tokenSymbol !== undefined &&
      (typeof record.tokenSymbol !== "string" ||
        record.tokenSymbol.length > 12)) ||
    (record.keyLast4 !== null &&
      record.keyLast4 !== undefined &&
      (typeof record.keyLast4 !== 'string' || record.keyLast4.length > 16))
  ) {
    return false;
  }
  // Iter45: the record was trusted by type only — any chain
  // string, unbounded amount/label, 1e308 times and unchecked
  // optional fields, and the Recent list reopens the stored
  // link as an href. Hold a stored record to the link
  // builder's own rules, and a stored link to the link
  // parser's, so nothing the builder would refuse can be
  // read back as a merchant record.
  try {
    validatePaymentPageParams(record as PaymentPageParams);
  } catch {
    return false;
  }
  if (record.link !== undefined) {
    // Iter15: an all-mode pinned link (A31) runs well past the
    // old 4,096 cap, so a just-created all-mode page was
    // written, reported persisted, then filtered out on read —
    // Recent never showed it and a reload lost it. The bound
    // is the invoice link bound (iter14); the parser below
    // still refuses anything it cannot read.
    if (typeof record.link !== 'string' || record.link.length > 70_000) {
      return false;
    }
    let url: URL;
    try {
      url = new URL(record.link);
    } catch {
      return false;
    }
    // Iter53: the Recent list reopens this stored link as an
    // href, so it must be https with no credentials or unsafe
    // characters (http only for a localhost development
    // record), never a credential-spoofed or downgraded host.
    const localhostHttp =
      url.protocol === 'http:' &&
      (url.hostname === 'localhost' ||
        url.hostname === '127.0.0.1' ||
        url.hostname === '[::1]');
    if (
      hasUnsafeUrlChars(record.link) ||
      url.username !== '' ||
      url.password !== '' ||
      (url.protocol !== 'https:' && !localhostHttp)
    ) {
      return false;
    }
    if (!parsePaymentPageLinkKind(url.search).ok) return false;
  }
  return true;
}

function writeAllRecords(records: PaymentPageRecord[]): boolean {
  const capped = records.slice(0, PAYMENT_PAGE_RECORDS_CAP);
  try {
    if (globalThis.localStorage === undefined) throw new Error('no storage');
    globalThis.localStorage.setItem(PAYMENT_PAGE_RECORDS_KEY, JSON.stringify(capped));
    memoryRecords = [];
    return true;
  } catch {
    // Storage unavailable — keep the session copy only. Iter24:
    // report it, so the UI never claims the device kept a record
    // that a reload will lose.
    memoryRecords = capped;
    return false;
  }
}

/** Most recent first. */
// --- Consumed transfer hashes (A001) -----------------------------------
//
// One transfer completes one invoice. When a payer page reaches a
// confirmed completed/overpaid state it records the completing
// hash against that invoice here; a later invoice on the same
// device passes every OTHER invoice's hashes to derivePaymentStatus
// as consumedHashes, so the same transfer cannot complete it too.
// Local to the device by design: merchant-side proof across
// devices is the signed link plus the merchant's own records.

export const PAYMENT_CONSUMED_HASHES_KEY = 'bawa-payment-consumed-hashes:v1';
export const PAYMENT_CONSUMED_HASHES_CAP = 1000;

interface ConsumedPaymentHash {
  hashKey: string;
  invoiceKey: string;
  consumedAtMs: number;
}

/** Stable per-invoice key for the consumed-hash registry. */
export function paymentInvoiceKey(params: {
  id: string;
  chain: string;
  address: string;
}): string {
  return `${params.id}|${params.chain}|${params.address}`;
}

function readConsumedHashes(): ConsumedPaymentHash[] {
  try {
    const raw = globalThis.localStorage?.getItem(PAYMENT_CONSUMED_HASHES_KEY);
    if (raw === null || raw === undefined || raw.length > 500_000) return [];
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .slice(-PAYMENT_CONSUMED_HASHES_CAP)
      .filter(
        (entry): entry is ConsumedPaymentHash =>
          entry !== null &&
          typeof entry === 'object' &&
          typeof (entry as ConsumedPaymentHash).hashKey === 'string' &&
          typeof (entry as ConsumedPaymentHash).invoiceKey === 'string',
      );
  } catch {
    return [];
  }
}

/** Hash keys consumed by invoices other than `invoiceKey`. */
export function consumedPaymentHashesFor(
  invoiceKey: string,
): ReadonlySet<string> {
  return new Set(
    readConsumedHashes()
      .filter((entry) => entry.invoiceKey !== invoiceKey)
      .map((entry) => entry.hashKey),
  );
}

/** Record that `hash` completed `invoiceKey` on this device. */
export function markPaymentHashConsumed(
  hash: string,
  invoiceKey: string,
  nowMs: number = Date.now(),
): void {
  if (hash === '') return;
  const hashKey = paymentTxHashKey(hash);
  const entries = readConsumedHashes().filter(
    (entry) => entry.hashKey !== hashKey,
  );
  entries.push({ hashKey, invoiceKey, consumedAtMs: nowMs });
  try {
    globalThis.localStorage?.setItem(
      PAYMENT_CONSUMED_HASHES_KEY,
      JSON.stringify(entries.slice(-PAYMENT_CONSUMED_HASHES_CAP)),
    );
  } catch {
    // Storage unavailable: the iat/age checks still apply.
  }
}

export function readPaymentPageRecords(): PaymentPageRecord[] {
  return readAllRecords();
}

/** Remove one stored payment link record by id. */
export function removePaymentPageRecord(id: string): void {
  writeAllRecords(readAllRecords().filter((entry) => entry.id !== id));
}

/** Remove every stored payment link record. */
export function clearPaymentPageRecords(): void {
  writeAllRecords([]);
}

/** Store a created page (newest first, capped). False when the
 * record is session-only (storage full or blocked). */
export function savePaymentPageRecord(record: PaymentPageRecord): boolean {
  const records = readAllRecords().filter((entry) => entry.id !== record.id);
  records.unshift(record);
  return writeAllRecords(records);
}

/** 'active' until the expiry passes, then 'expired' — the merchant list's only live state (full payment status lives on the payer page). */
export function paymentPageExpiryState(
  record: PaymentPageRecord,
  nowMs: number,
): 'active' | 'expired' {
  return record.expiresAtMs !== null && nowMs >= record.expiresAtMs
    ? 'expired'
    : 'active';
}

/**
 * S6-04: "Last checked" is a duration, never a clock time. A
 * payer comparing two checks wants to know how stale the check is,
 * not what time the clock showed.
 */
export function formatLastChecked(lastCheckedMs: number | null, nowMs: number): string {
  // Iter59: a non-finite stamp read "Checked NaN hours ago",
  // and hours grew unbounded ("Checked 720 hours ago" for a
  // month); unknown reads as not checked, days past 48 hours.
  if (
    lastCheckedMs === null ||
    !Number.isFinite(lastCheckedMs) ||
    !Number.isFinite(nowMs)
  ) {
    return 'Not checked yet';
  }
  const seconds = Math.floor((nowMs - lastCheckedMs) / 1000);
  // Iter61: a stamp well in the future read "Checked just
  // now" however wrong the clock was; name it unknown.
  if (seconds < -60) return 'Checked at an unknown time';
  if (seconds < 5) return 'Checked just now';
  if (seconds < 60) return `Checked ${seconds} seconds ago`;
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) {
    return minutes === 1 ? 'Checked 1 minute ago' : `Checked ${minutes} minutes ago`;
  }
  const hours = Math.floor(minutes / 60);
  if (hours < 48) {
    return hours === 1 ? 'Checked 1 hour ago' : `Checked ${hours} hours ago`;
  }
  const days = Math.floor(hours / 24);
  // Iter61: days grew unbounded ("Checked 400 days ago");
  // years take over past a year, singular kept.
  if (days >= 365) {
    const years = Math.floor(days / 365);
    return years === 1 ? 'Checked 1 year ago' : `Checked ${years} years ago`;
  }
  return days === 1 ? 'Checked 1 day ago' : `Checked ${days} days ago`;
}

/**
 * S6-04: the confirmations count with its real meaning — singular
 * at 1, and the pinned policy ("N of 6") on BTC/LTC. The old row
 * read "1 confirmations" at one confirmation: wrong plural, and a
 * bare count with no stated requirement.
 */
export function formatConfirmations(chain: PaymentPageParams['chain'], confirmations: number): string {
  // Iter59: a malformed provider count rendered as-is ("NaN
  // confirmations", "1.5 confirmations", "-1 confirmations");
  // a count is a non-negative whole number, unknown is 0.
  const count = Number.isFinite(confirmations)
    ? Math.max(0, Math.floor(confirmations))
    : 0;
  if (chain === 'btc' || chain === 'ltc') {
    return `${count.toLocaleString('en-GB')} of ${BTC_CONFIRMATIONS_REQUIRED} confirmations`;
  }
  return count === 1
    ? '1 confirmation'
    : `${count.toLocaleString('en-GB')} confirmations`;
}

/** Expiry countdown: "29:51", or "N h MM min" past an hour. */
export function formatPaymentCountdown(ms: number): string {
  // Iter57: ceil, so the last payable second never reads
  // "Expires in 0:00"; a non-finite value is 0:00, never NaN:NaN.
  if (!Number.isFinite(ms) || ms <= 0) return '0:00';
  const totalSeconds = Math.ceil(ms / 1000);
  const hours = Math.floor(totalSeconds / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;
  // Iter61: hours grew unbounded for a far-future expiry
  // ("49 h 00 min", "10000 h 00 min"); days take over
  // past 48 hours.
  if (hours >= 48) {
    const days = Math.floor(hours / 24);
    return `${days.toLocaleString('en-GB')} d ${String(hours % 24).padStart(2, '0')} h`;
  }
  if (hours > 0) return `${hours} h ${String(minutes).padStart(2, '0')} min`;
  return `${minutes}:${String(seconds).padStart(2, '0')}`;
}

/**
 * S6-04: true when the watch failed because the chain has no
 * history adapter at all — the page can never check that network,
 * so the error must say so (and point at the merchant) instead of
 * blaming the payer's connection. Lane D F1: a missing or rejected
 * history key (Ankr/NodeReal) is the same kind of failure — a
 * configuration problem on the merchant's side, not the payer's
 * connection — so it points at the merchant too.
 */
export function isPaymentWatchUnavailable(reason: string): boolean {
  return (
    reason.includes('History is not available for this chain') ||
    reason.includes('history is not set up yet') ||
    reason.includes('API key rejected')
  );
}

// 1B-F36: explorer address URL for the three balance-watch chains
// (SPL / Jetton / TRC-20 — the only chains whose watch has no
// transaction hash, so the completed state cannot link a tx). The
// bases match the adapters' own defaults (sol.ts explorer.solana.com,
// ton.ts tonviewer.com, trx.ts tronscan.org); if an adapter base
// moves, this moves with it. Any other chain has no balance watch,
// so there is no address to link.
export function explorerAddressUrl(
  chain: PaymentPageParams['chain'],
  address: string,
): string | null {
  switch (chain) {
    case 'sol':
      return 'https://explorer.solana.com/address/' + encodeURIComponent(address);
    case 'ton':
      return 'https://tonviewer.com/' + encodeURIComponent(address);
    case 'trx':
      return 'https://tronscan.org/#/address/' + encodeURIComponent(address);
    default:
      return null;
  }
}

// --- Multi-token payment pages (UI/UX REDO 2, S6) ----------------------
//
// The merchant picks the allowed tokens (step 2: "all" payable tokens
// or specific ones) and sets ONE price, in one pricing token. The
// payer page lists the allowed tokens and lets the payer pick one;
// every other token's amount is computed live from the public price
// feeds (price in USD, floored to the token's smallest unit so the
// payer never overpays on rounding) and locks when the payer picks.
// The pricing token itself is always exact — no conversion.
//
// Why one price instead of an amount per token: "all" cannot be
// typed per token (dozens of tokens), and a price is what the
// merchant is actually selling. A single-token page degenerates to
// the legacy exact-amount behaviour (the pricing token is the only
// option), and legacy links keep parsing unchanged below.
//
// ADDRESSES: one fresh address per address GROUP, not per chain —
// where the group's chains coincide. Every EVM chain derives the
// SAME 0x address for one phrase / account / index (verified
// first-hand 2026-12-04: eth/base/arb/matic/op/bsc all equal), so
// EVM chains that are at the same fresh index share the 'evm'
// address. But the fresh index is PER CHAIN, and indexes diverge
// as soon as the merchant creates pages on different chains — so
// two EVM chains can hold DIFFERENT fresh addresses. The link
// therefore carries a per-chain address (a_eth, a_arb, ...) whenever
// the chains differ, and the shared 'evm' address only when they
// agree (groupPaymentAddresses decides at build time; the parser
// accepts either form, chain key first). No xpub ever enters a
// link — the same invariant as the legacy format. The other chains
// (btc/ltc/doge/sol/ton/trx) each carry their own key in any case.
//
// PAYABILITY is not a parse gate: a link stays readable even if a
// chain later loses its history adapter. resolveMultiOptions drops
// unpayable options, and the payer page names them unavailable.

/** Mainnet or devnet test mode. Devnet links carry net=devnet; mainnet links omit it. */
export type PaymentPageNet = 'mainnet' | 'devnet';

/** One allowed token on a multi-token page (address resolved from the link's address map). */
export interface PaymentPageMultiOption {
  chain: ChainId;
  /** Token contract / SPL mint / Jetton master when this pays a token; absent = the chain's native coin. */
  tokenContract?: string;
  /** Decimals of tokenContract; required for a token option. */
  tokenDecimals?: number;
  /** Token symbol for display (e.g. 'USDC'). */
  tokenSymbol?: string;
}

/** A multi-token payment page, as encoded in its shareable link. */
export interface PaymentPageMultiParams extends PaymentPageOptions {
  /** Client-generated UUID (crypto.randomUUID): the link's id, not a secret. */
  id: string;
  /** Short label, shown to the payer (max 80 chars). */
  label: string;
  /** Expiry as Unix epoch milliseconds, or null for no expiry (Batch 1: new pages never expire). */
  expiresAtMs: number | null;
  /** P3/A24: link-carried creation time (iat), epoch ms; null = unknown-age legacy link. See PaymentPageParams. */
  createdAtMs: number | null;
  net: PaymentPageNet;
  /** The merchant's price, in user units of the pricing token. */
  priceAmount: string;
  /** Chain of the pricing token. */
  priceChain: ChainId;
  /** Contract of the pricing token; absent = the pricing chain's native coin. */
  priceTokenContract?: string;
  /** Decimals of the pricing token; required when priceTokenContract is set. */
  priceTokenDecimals?: number;
  /** Symbol of the pricing token, for display. */
  priceTokenSymbol?: string;
  /** 'all' = every payable token on `chains`, reconstructed at pay time; 'specific' = exactly `options`. */
  mode: 'all' | 'specific';
  /** Chains the page covers (all mode) or that its options sit on (specific mode). */
  chains: ChainId[];
  /** The allowed tokens in specific mode; empty in all mode. */
  options: PaymentPageMultiOption[];
  /**
   * A31: all mode pins the exact option set it was created with
   * (natives + the default tokens of that day + the pricing
   * token), carried in the link as pin entries. Resolving against
   * today's defaults let a later default token become payable on
   * an old link the merchant never allowed, and a removed token
   * silently vanish. Absent only on legacy all-mode links, which
   * resolve against current defaults as before.
   */
  pinnedOptions?: PaymentPageMultiOption[];
  /**
   * Fresh addresses by address group: 'evm' when every EVM chain on
   * the page shares one address, otherwise the chain id per chain
   * ('eth', 'arb', ...). Non-EVM chains always use their own chain
   * id ('btc', 'sol', ...). One entry per chain the page uses, at
   * most — never the xpub, never a seed.
   */
  addresses: Record<string, string>;
}

export type MultiPaymentPageLinkResult =
  | { ok: true; params: PaymentPageMultiParams }
  | { ok: false; reason: string };

/** Address group for a chain: all EVM chains share 'evm', the rest use their own chain id. */
export function paymentAddressGroup(chain: ChainId): string {
  return CHAINS[chain].evmChainId !== null ? 'evm' : chain;
}

/** Query key carrying one address group's address: 'aevm', 'a_btc', 'a_sol', ... */
export function paymentAddressKey(chain: ChainId): string {
  const group = paymentAddressGroup(chain);
  return group === 'evm' ? 'aevm' : `a_${group}`;
}

/** The fresh address a resolved option is paid to: the option's own chain key first, then its group key ('evm'). Null when the link carries neither. */
export function addressForMultiOption(
  params: PaymentPageMultiParams,
  option: { chain: ChainId },
): string | null {
  return (
    params.addresses[option.chain] ??
    params.addresses[paymentAddressGroup(option.chain)] ??
    null
  );
}

/**
 * L-02: an address on an EVM chain is valid for a payment page when
 * it is a bare 0x address — or, for Ronin, the wallet's own
 * `ronin:<40 hex>` form. Ronin is an EVM chain (evmChainId 2020)
 * but Trust Wallet Core derives its addresses with the ronin:
 * prefix, so detectAddressFormat reports { kind: 'chain', chain:
 * 'ronin' } instead of 'evm' — and the old evm-only check rejected
 * every all-mode page (Ronin is one of the 33 payable chains), so
 * creation failed with "Invalid payment address." the moment
 * derivation got fast enough to reach the link builder, and the
 * payer-side parse rejected the link too. The payer side already
 * accepts the form elsewhere: isValidMultiPaymentAddress matches
 * the chain, and the EVM adapter normalises the prefix before the
 * RPC calls. (The legacy single-chain path never had this bug: it
 * accepts a chain-kind address when it names the same chain.)
 * A ronin: address is valid ONLY for the Ronin chain — a
 * hand-crafted link cannot smuggle it onto another chain — and a
 * secret (private key / phrase) never validates.
 */
function isValidEvmPaymentAddress(address: string, chain: ChainId): boolean {
  if (isZeroHexAddress(address)) return false;
  const format = detectAddressFormat(address.trim());
  if (format === null || format.kind === 'secret') return false;
  if (format.kind === 'evm') return true;
  return format.kind === 'chain' && format.chain === 'ronin' && chain === 'ronin';
}

/**
 * Group fresh addresses (one per chain) into the link's address map:
 * EVM chains that agree share the single 'evm' key; EVM chains that
 * differ — and every non-EVM chain — keep their own chain key.
 * Throws on an address that is not valid for its chain, so build
 * never emits a link parse rejects.
 */
export function groupPaymentAddresses(
  entries: ReadonlyArray<{ chain: ChainId; address: string }>,
  devnet: boolean,
): Record<string, string> {
  const out: Record<string, string> = {};
  const evm = entries.filter((entry) => CHAINS[entry.chain].evmChainId !== null);
  const evmAddresses = new Set(evm.map((entry) => entry.address.trim().toLowerCase()));
  if (evm.length > 0) {
    if (evmAddresses.size === 1) {
      out.evm = evm[0]?.address.trim() ?? '';
    } else {
      for (const entry of evm) out[entry.chain] = entry.address.trim();
    }
  }
  for (const entry of entries) {
    if (CHAINS[entry.chain].evmChainId !== null) continue;
    out[entry.chain] = entry.address.trim();
  }
  for (const entry of entries) {
    const stored = out[entry.chain] ?? out[paymentAddressGroup(entry.chain)];
    if (stored === undefined || stored.trim() === '') {
      throw new Error('A payment address is missing.');
    }
    // Iter40: name the network. All-mode creation failed once
    // with a bare "Invalid payment address." and nothing in the
    // error said which of the 33 fresh addresses was refused,
    // so the failure could not be chased after the fact.
    if (CHAINS[entry.chain].evmChainId !== null) {
      if (!isValidEvmPaymentAddress(stored, entry.chain)) {
        throw new Error(
          `Invalid payment address for ${chainConfig(entry.chain).displayName}.`,
        );
      }
    } else if (!isValidMultiPaymentAddress(stored, entry.chain, devnet)) {
      throw new Error(
        `Invalid payment address for ${chainConfig(entry.chain).displayName}.`,
      );
    }
  }
  return out;
}

/** True when two (chain, contract) pairs name the same payable token ('native' when no contract). */
export function isSamePaymentToken(
  aChain: ChainId,
  aContract: string | undefined,
  bChain: ChainId,
  bContract: string | undefined,
): boolean {
  if (aChain !== bChain) return false;
  if (aContract === undefined && bContract === undefined) return true;
  if (aContract === undefined || bContract === undefined) return false;
  return sameContract(aChain, aContract, bContract);
}

/**
 * The verified default token for the pricing contract, when Bawa
 * knows it. psym/pdec in the link are editable text, exactly like
 * sym/dec on the single page: a known pricing contract must never
 * be relabelled (USDC priced as BTC) or redenominated (pdec=18 on
 * a 6-decimal token, which priced the exact option at 10^12 times
 * the intended base units) by the link.
 */
export function knownMultiPriceToken(
  params: PaymentPageMultiParams,
): TokenRecord | null {
  if (params.priceTokenContract === undefined) return null;
  return knownTokenFor(params.priceChain, params.priceTokenContract);
}

/** Decimals the price is denominated in: the pricing token's, else the pricing chain's native decimals. */
export function multiPriceDecimals(params: PaymentPageMultiParams): number {
  if (params.priceTokenContract !== undefined && params.priceTokenDecimals === undefined) {
    throw new Error(
      'A token price requires priceTokenDecimals — refusing to price it at the native decimals.',
    );
  }
  return params.priceTokenContract !== undefined
    ? (knownMultiPriceToken(params)?.decimals ??
      (params.priceTokenDecimals as number))
    : CHAIN_DECIMALS[params.priceChain];
}

/** The price in base units, or null when the amount is invalid for these decimals. */
export function multiPriceBaseUnits(params: PaymentPageMultiParams): string | null {
  return decimalToBaseUnits(params.priceAmount, multiPriceDecimals(params));
}

/** Display symbol of the pricing token: the known token's, else the link's, else the pricing chain's native symbol. */
export function multiPriceSymbol(params: PaymentPageMultiParams): string {
  return (
    knownMultiPriceToken(params)?.symbol ??
    params.priceTokenSymbol ??
    (params.priceTokenContract !== undefined
      ? 'Token'
      : chainConfig(params.priceChain).symbol)
  );
}

/**
 * Validate an address for a payment on one chain. Mirrors
 * parsePaymentPageLink's rules, plus the devnet BTC testnet forms
 * (tb1 / m/n base58) — detectAddressFormat only knows mainnet BTC,
 * so devnet BTC is checked with isValidTestnetBtcAddress instead.
 */
export function isValidMultiPaymentAddress(
  address: string,
  chain: ChainId,
  devnet: boolean,
): boolean {
  const value = address.trim();
  if (value === '' || isZeroOrBurnAddress(chain, value)) return false;
  if (devnet && chain === 'btc') return isValidTestnetBtcAddress(value);
  // Iter26: devnet TON addresses carry the testnet flag (0Q/kQ
  // forms), which detectAddressFormat does not know — without this
  // branch every all-tokens devnet payment page failed creation
  // with "Invalid payment address." Mainnet-form TON in devnet and
  // testnet-form TON on mainnet both stay rejected.
  if (devnet && chain === 'ton') return isValidTestnetTonAddress(value);
  // Aptos (payment-chain allowlist expansion, Lane B2, 2026-12-04):
  // a 0x + 1–64 hex value is an Aptos address. detectAddressFormat
  // reads a 0x + 64 hex value as a 32-byte private key — the safe
  // reading in a recipient field, and it stays that way there. Here
  // the chain is already established as Aptos by the payment page,
  // so the Aptos shape (the same rule as address-book.ts) is the
  // correct reading. This branch accepts the Aptos shape for the
  // Aptos chain only, and never routes an Aptos address through the
  // secret reading.
  if (chain === 'aptos') return /^0x[0-9a-fA-F]{1,64}$/.test(value);
  const format = detectAddressFormat(value);
  if (format === null || format.kind === 'secret') {
    // Starknet carve-out (see isStarknetPaymentAddress): a 0x+64hex
    // Starknet address reads as a private key — accept it only when
    // this address is for the starknet chain and it validates as one.
    // The EVM-group check (format.kind !== 'evm') is a separate call
    // site and is untouched: a secret-shaped value is still never an
    // EVM address.
    return isChainScopedPaymentAddress(chain, value);
  }
  if (format.kind === 'chain') return format.chain === chain;
  return CHAINS[chain].evmChainId !== null;
}

/**
 * Validate multi-page params before a link is built: build must never
 * emit a link parse rejects. Mirrors parseMultiPaymentPageLink's
 * rules. The pricing option must be among the allowed tokens (in
 * specific mode it must be listed; in all mode it must sit on a
 * listed chain).
 */
export function validateMultiPaymentPageParams(params: PaymentPageMultiParams): void {
  if (params.id.trim() === '' || params.id.length > 128) {
    throw new Error('Invalid payment id.');
  }
  if (!isSupportedChain(params.priceChain)) {
    throw new Error('Unknown pricing chain.');
  }
  const devnet = params.net === 'devnet';
  if (!isPayablePaymentChain(params.priceChain, devnet)) {
    throw new Error('The pricing chain cannot take payments.');
  }
  if (params.priceTokenContract !== undefined) {
    if (!isValidLinkTokenContract(params.priceChain, params.priceTokenContract)) {
      throw new Error('Invalid pricing token.');
    }
    if (
      params.priceTokenDecimals === undefined ||
      !Number.isSafeInteger(params.priceTokenDecimals) ||
      params.priceTokenDecimals < 0 ||
      params.priceTokenDecimals > 36
    ) {
      throw new Error('Invalid pricing token decimals.');
    }
    if (
      params.priceTokenSymbol !== undefined &&
      (isBlankDisplayText(params.priceTokenSymbol, 12) || params.priceTokenSymbol.length > 12)
    ) {
      throw new Error('Invalid pricing token symbol.');
    }
  }
  if (params.priceAmount.trim().length > PAYMENT_AMOUNT_MAX_LENGTH) {
    throw new Error('Invalid payment price.');
  }
  const priceBase = multiPriceBaseUnits(params);
  if (priceBase === null || priceBase === '0') {
    throw new Error('Invalid payment price.');
  }
  if (
    isPaymentAmountTooLarge(params.priceChain, priceBase, params.priceTokenContract)
  ) {
    throw new Error('Payment price is too large for this network.');
  }
  if (
    params.priceTokenContract === undefined &&
    ((params.priceTokenSymbol !== undefined &&
      params.priceTokenSymbol !== chainConfig(params.priceChain).symbol) ||
      params.priceTokenDecimals !== undefined)
  ) {
    throw new Error('Invalid pricing token.');
  }
  if (
    isBlankDisplayText(params.label, PAYMENT_LABEL_MAX_LENGTH) ||
    params.label.length > PAYMENT_LABEL_MAX_LENGTH
  ) {
    throw new Error('Invalid payment label.');
  }
  if (
    params.expiresAtMs !== null &&
    (!Number.isSafeInteger(params.expiresAtMs) || params.expiresAtMs <= 0)
  ) {
    throw new Error('Invalid payment expiry.');
  }
  // P3: see validatePaymentPageParams — never build unknown-age.
  if (!isKnownCreatedAtMs(params.createdAtMs)) {
    throw new Error('Invalid payment creation time.');
  }
  validatePaymentOptions(params);
  if (params.chains.length === 0) {
    throw new Error('A payment page needs at least one network.');
  }
  for (const chain of params.chains) {
    if (!isSupportedChain(chain)) throw new Error('Unknown payment chain.');
    if (!isPayablePaymentChain(chain, devnet)) {
      throw new Error(`Payments cannot be checked on ${chainConfig(chain).displayName}.`);
    }
  }
  if (params.mode === 'all') {
    if (params.options.length !== 0) {
      throw new Error('An all-tokens page carries no explicit options.');
    }
    if (params.pinnedOptions !== undefined) {
      // Iter14 (A31 x A13): an empty pin set builds a link with
      // no pin entries, which parses back as a legacy all-mode
      // link resolving today's defaults — a silently different
      // token set than the merchant pinned. And a pin set
      // without the pricing token resolves with no pricing
      // option, so every payer dead-ends at "can't be paid"
      // even though build claimed the link valid.
      if (params.pinnedOptions.length === 0) {
        throw new Error('A pinned token list cannot be empty.');
      }
      if (
        !params.pinnedOptions.some((option) =>
          isSamePaymentToken(
            option.chain,
            option.tokenContract,
            params.priceChain,
            params.priceTokenContract,
          ),
        )
      ) {
        throw new Error('The pricing token must be one of the allowed tokens.');
      }
      const seenPinned = new Set<string>();
      for (const option of params.pinnedOptions) {
        if (!params.chains.includes(option.chain)) {
          throw new Error('A pinned token sits on a chain the page does not cover.');
        }
        const key = paymentOptionKey(option.chain, option.tokenContract);
        if (seenPinned.has(key)) throw new Error('A payment token is listed twice.');
        seenPinned.add(key);
        if (
          option.tokenContract !== undefined &&
          (option.tokenContract.includes('|') ||
            !isValidLinkTokenContract(option.chain, option.tokenContract) ||
            option.tokenDecimals === undefined ||
            !Number.isSafeInteger(option.tokenDecimals) ||
            option.tokenDecimals < 0 ||
            option.tokenDecimals > 36 ||
            (option.tokenSymbol !== undefined &&
              (isBlankDisplayText(option.tokenSymbol, 12) ||
                option.tokenSymbol.length > 12 ||
                option.tokenSymbol.includes('|'))))
        ) {
          throw new Error('Invalid payment token.');
        }
      }
    }
    // A13: the pricing chain must be one of the page's chains —
    // otherwise no address is carried for it and every payer
    // dead-ends. A custom pricing token on a listed chain is
    // fine: resolve includes it explicitly.
    if (!params.chains.includes(params.priceChain)) {
      throw new Error('The pricing token must be one of the allowed tokens.');
    }
  } else {
    if (params.options.length === 0) {
      throw new Error('A payment page needs at least one token.');
    }
    const seen = new Set<string>();
    for (const option of params.options) {
      if (!isSupportedChain(option.chain)) throw new Error('Unknown payment chain.');
      if (!isPayablePaymentChain(option.chain, devnet)) {
        throw new Error(`Payments cannot be checked on ${chainConfig(option.chain).displayName}.`);
      }
      if (!params.chains.includes(option.chain)) {
        throw new Error('An option sits on a chain the page does not cover.');
      }
      const key = paymentOptionKey(option.chain, option.tokenContract);
      if (seen.has(key)) throw new Error('A payment token is listed twice.');
      seen.add(key);
      if (
        option.tokenContract === undefined &&
        ((option.tokenSymbol !== undefined &&
          option.tokenSymbol !== chainConfig(option.chain).symbol) ||
          option.tokenDecimals !== undefined)
      ) {
        // A10: a native option's symbol is the chain's own.
        throw new Error('Invalid payment token.');
      }
      if (option.tokenContract !== undefined) {
        if (option.tokenContract.includes('|') || !isValidLinkTokenContract(option.chain, option.tokenContract)) throw new Error('Invalid payment token.');
        if (
          option.tokenDecimals === undefined ||
          !Number.isSafeInteger(option.tokenDecimals) ||
          option.tokenDecimals < 0 ||
          option.tokenDecimals > 36
        ) {
          throw new Error('Invalid payment token decimals.');
        }
        if (
          option.tokenSymbol !== undefined &&
          (isBlankDisplayText(option.tokenSymbol, 12) || option.tokenSymbol.length > 12 ||
          option.tokenSymbol.includes('|'))
        ) {
          throw new Error('Invalid payment token symbol.');
        }
      }
    }
    if (
      !params.options.some((option) =>
        isSamePaymentToken(
          option.chain,
          option.tokenContract,
          params.priceChain,
          params.priceTokenContract,
        ),
      )
    ) {
      throw new Error('The pricing token must be one of the allowed tokens.');
    }
  }
  if (
    params.addresses.evm !== undefined &&
    params.chains.some((chain) => {
      if (CHAINS[chain].evmChainId === null) return false;
      const perChain = params.addresses[chain];
      if (perChain === undefined) return false;
      return !(chain === 'ronin' && perChain.trim().startsWith('ronin:'));
    })
  ) {
    // A11: build must never emit the two-addresses form parse refuses.
    throw new Error('Two addresses for one network.');
  }
  // Every chain the page uses carries a valid fresh address — its
  // own chain key first, then its group key ('evm').
  for (const chain of params.chains) {
    const address =
      params.addresses[chain] ?? params.addresses[paymentAddressGroup(chain)];
    if (address === undefined || address.trim() === '') {
      throw new Error('A payment address is missing.');
    }
    if (CHAINS[chain].evmChainId !== null) {
      if (!isValidEvmPaymentAddress(address, chain)) {
        throw new Error(
          `Invalid payment address for ${chainConfig(chain).displayName}.`,
        );
      }
    } else if (!isValidMultiPaymentAddress(address, chain, devnet)) {
      throw new Error(
        `Invalid payment address for ${chainConfig(chain).displayName}.`,
      );
    }
  }
}

/** One option encoded for the link: chain|symbol|contract|decimals (contract/decimals empty for a native coin). A known contract is encoded with its verified symbol/decimals. */
function encodeMultiOption(option: PaymentPageMultiOption): string {
  const known =
    option.tokenContract === undefined
      ? null
      : knownTokenFor(option.chain, option.tokenContract);
  return [
    option.chain,
    // A10: a native option is encoded with the chain's own symbol,
    // never a constructor-supplied relabel.
    cleanDisplayText(
      option.tokenContract === undefined
        ? chainConfig(option.chain).symbol
        : (known?.symbol ?? option.tokenSymbol ?? ''),
      12,
    ),
    option.tokenContract ?? '',
    option.tokenDecimals === undefined
      ? ''
      : String(known?.decimals ?? option.tokenDecimals),
  ].join('|');
}

function decodeMultiOption(
  raw: string,
): PaymentPageMultiOption | null {
  // Iter51: bound the encoded option and its retained fields;
  // the symbol cap matches validateMultiPaymentPageParams.
  if (raw.length > 1_024) return null;
  const parts = raw.split('|');
  if (parts.length !== 4) return null;
  const [chain, symbol, contract, dec] = parts as [string, string, string, string];
  if (!isSupportedChain(chain)) return null;
  if (symbol.length > 12 || contract.length > 512) return null;
  const cleanedSymbol = cleanDisplayText(symbol, 12);
  if (symbol !== '' && cleanedSymbol === '') return null;
  if (contract === '') {
    // A10: opt=eth|BTC|| rendered "BTC · Native coin" on Ethereum,
    // priced and paid as ETH. A native option's symbol is the
    // chain's own — the link's symbol field is ignored here and
    // forced again at resolve, so it can never relabel the coin.
    if (dec !== '') return null;
    return { chain, tokenSymbol: chainConfig(chain).symbol };
  }
  // A14: whitespace / wrong-chain-format option contracts are
  // invalid, never a degraded QR.
  if (!isValidLinkTokenContract(chain, contract)) return null;
  if (dec === '' || dec.length > 15 || !/^\d+$/.test(dec)) return null;
  const tokenDecimals = Number(dec);
  if (!Number.isSafeInteger(tokenDecimals) || tokenDecimals < 0 || tokenDecimals > 36) {
    return null;
  }
  return {
    chain,
    tokenContract: contract,
    tokenDecimals,
    tokenSymbol: cleanedSymbol === '' ? undefined : cleanedSymbol,
  };
}

/**
 * A31: the option set an all-mode page pins at creation — the
 * native coin and every current default token on each listed
 * chain, plus the pricing token when it is not already there.
 */
export function pinnedAllModeOptions(
  params: PaymentPageMultiParams,
  defaults: readonly TokenRecord[] = DEFAULT_TOKENS,
): PaymentPageMultiOption[] {
  const out: PaymentPageMultiOption[] = [];
  const seen = new Set<string>();
  const push = (option: PaymentPageMultiOption): void => {
    const key = paymentOptionKey(option.chain, option.tokenContract);
    if (seen.has(key)) return;
    seen.add(key);
    out.push(option);
  };
  for (const chain of params.chains) {
    push({ chain, tokenSymbol: chainConfig(chain).symbol });
    for (const token of defaults) {
      if (token.chain === chain) {
        push({
          chain,
          tokenContract: token.contract,
          tokenDecimals: token.decimals,
          tokenSymbol: token.symbol,
        });
      }
    }
    if (chain === params.priceChain && params.priceTokenContract !== undefined) {
      push({
        chain,
        tokenContract: params.priceTokenContract,
        tokenDecimals: params.priceTokenDecimals,
        tokenSymbol: params.priceTokenSymbol,
      });
    }
  }
  return out;
}

/**
 * Build the shareable multi-token payment-page link. The origin is
 * the app's own origin; the deployment subpath is kept via
 * appBasePath, exactly like buildPaymentPageLink.
 */
export function buildMultiPaymentPageLink(
  origin: string,
  params: PaymentPageMultiParams,
): string {
  validateMultiPaymentPageParams(params);
  const query = new URLSearchParams();
  query.set('mode', 'multi');
  if (params.net === 'devnet') query.set('net', 'devnet');
  // A32: plain decimal only in the link.
  query.set('price', canonicalPaymentAmountText(params.priceAmount) ?? params.priceAmount);
  query.set('pchain', params.priceChain);
  if (params.priceTokenContract !== undefined) {
    query.set('ptoken', params.priceTokenContract);
    // Verified decimals/symbol for a known pricing contract, as on
    // the single page (see knownMultiPriceToken).
    query.set('pdec', String(multiPriceDecimals(params)));
    if (params.priceTokenSymbol !== undefined) {
      query.set('psym', cleanDisplayText(multiPriceSymbol(params), 12));
    }
  }
  if (params.mode === 'all') {
    query.set('all', '1');
    query.set('chains', params.chains.join(','));
    // A31: pin the option set this page was created with. When
    // the caller did not supply one, pin today's natives +
    // defaults + pricing token — the set the merchant saw.
    const pinned = params.pinnedOptions ?? pinnedAllModeOptions(params);
    for (const option of pinned) query.append('pin', encodeMultiOption(option));
  } else {
    for (const option of params.options) query.append('opt', encodeMultiOption(option));
  }
  for (const [group, address] of Object.entries(params.addresses)) {
    query.set(group === 'evm' ? 'aevm' : `a_${group}`, address);
  }
  query.set('label', cleanDisplayText(params.label, PAYMENT_LABEL_MAX_LENGTH));
  appendPaymentOptions(query, params);
  if (params.expiresAtMs !== null) {
    query.set('exp', String(Math.floor(params.expiresAtMs / 1000)));
  }
  // P3/A24: always carry the creation time (see
  // buildPaymentPageLink); validateMultiPaymentPageParams has
  // already refused unknown age.
  query.set('iat', String(Math.floor((params.createdAtMs as number) / 1000)));
  query.set('id', params.id);
  return `${origin.replace(/\/$/, '')}${appBasePath()}/pay?${query.toString()}`;
}

/**
 * Parse + validate a multi-token payment-page link. Every field is
 * re-validated, like the legacy parser. Expiry is NOT rejected — an
 * expired link still parses so the page can say so. Payability is
 * NOT a parse gate (see the module note above); an option on a
 * chain the watcher can no longer check is dropped at resolve time,
 * not here.
 */
export function parseMultiPaymentPageLink(search: string): MultiPaymentPageLinkResult {
  const fail = (reason: string): MultiPaymentPageLinkResult => ({ ok: false, reason });
  // Iter51: bound the raw query before parsing it whole; an
  // all-chains builder link with every address is far below.
  if (search.length > 65_536) return fail('This payment link is too long.');
  const query = new URLSearchParams(search.startsWith('?') ? search : `?${search}`);

  // A11: duplicated singleton keys (price=1&price=999, a_eth twice)
  // are two readings of one money link — invalid, never first-wins.
  // `opt` is the one repeatable key.
  if (
    hasDuplicateSingletonKey(query, [
      'mode', 'net', 'price', 'pchain', 'ptoken', 'pdec', 'psym',
      'all', 'chains', 'label', 'exp', 'iat', 'id', 'aevm',
      ...PAYMENT_OPTION_KEYS,
    ])
  ) {
    return fail(
      'This payment link repeats a field, so it has two readings. Ask the merchant for a new link.',
    );
  }
  if (query.get('mode') !== 'multi') {
    return fail('This payment link is not a multi-token link.');
  }
  const netRaw = query.get('net') ?? 'mainnet';
  if (netRaw !== 'mainnet' && netRaw !== 'devnet') {
    return fail('This payment link names an unknown network mode.');
  }
  const net: PaymentPageNet = netRaw;
  const devnet = net === 'devnet';

  const priceAmount = query.get('price');
  if (priceAmount === null || priceAmount.trim() === '') {
    return fail('This payment link has no price.');
  }
  if (priceAmount.trim().length > PAYMENT_AMOUNT_MAX_LENGTH) {
    return fail('This payment link has an invalid price.');
  }
  const priceChain = query.get('pchain');
  if (priceChain === null || !isSupportedChain(priceChain)) {
    return fail('This payment link names an unknown pricing network.');
  }
  const priceTokenContract = query.get('ptoken') ?? undefined;
  let priceTokenDecimals: number | undefined;
  let priceTokenSymbol: string | undefined;
  if (priceTokenContract !== undefined) {
    if (!isValidLinkTokenContract(priceChain, priceTokenContract)) return fail('This payment link has an invalid pricing token.');
    const dec = query.get('pdec');
    if (dec === null || dec.length > 15 || !/^\d+$/.test(dec)) {
      return fail('This payment link is missing the pricing token decimals.');
    }
    priceTokenDecimals = Number(dec);
    if (!Number.isSafeInteger(priceTokenDecimals) || priceTokenDecimals < 0 || priceTokenDecimals > 36) {
      return fail('This payment link has invalid pricing token decimals.');
    }
    priceTokenSymbol = query.get('psym') ?? undefined;
    if (priceTokenSymbol !== undefined && (isBlankDisplayText(priceTokenSymbol, 12) || priceTokenSymbol.length > 12)) {
      return fail('This payment link has an invalid pricing token symbol.');
    }
  }
  if (
    priceTokenContract === undefined &&
    (query.get('psym') !== null || query.get('pdec') !== null)
  ) {
    // A10/A11: pricing symbol/decimals with no pricing contract
    // can only relabel the native pricing coin.
    return fail('This payment link has an invalid pricing token.');
  }
  // Validate the price at the verified decimals for a known
  // pricing contract, not the link's pdec (see knownMultiPriceToken).
  const priceDecimals =
    priceTokenContract !== undefined
      ? (knownTokenFor(priceChain, priceTokenContract)?.decimals ??
        (priceTokenDecimals as number))
      : CHAIN_DECIMALS[priceChain];
  const priceBaseUnits = decimalToBaseUnits(priceAmount.trim(), priceDecimals);
  if (priceBaseUnits === null || priceBaseUnits === '0') {
    return fail('This payment link has an invalid price.');
  }
  if (isPaymentAmountTooLarge(priceChain, priceBaseUnits, priceTokenContract)) {
    return fail(
      'This payment price is too large for this network. Ask the merchant for a new link.',
    );
  }

  // A11: all/specific must be unambiguous — all=1 with opt entries,
  // specific mode with a chains list, or an all value other than 1
  // each carry a second reading a merchant parser may take.
  const allRaw = query.get('all');
  if (allRaw !== null && allRaw !== '1') {
    return fail('This payment link has an invalid token mode.');
  }
  if (allRaw === '1' && query.getAll('opt').length > 0) {
    return fail(
      'This payment link names its tokens two ways. Ask the merchant for a new link.',
    );
  }
  if (allRaw === null && query.get('chains') !== null) {
    return fail(
      'This payment link names its tokens two ways. Ask the merchant for a new link.',
    );
  }
  // A31: pin entries belong to all mode only; beside specific
  // options they are a second token list.
  if (allRaw === null && query.getAll('pin').length > 0) {
    return fail(
      'This payment link names its tokens two ways. Ask the merchant for a new link.',
    );
  }
  const all = allRaw === '1';
  const chainsRaw = query.get('chains');
  let chains: ChainId[];
  let options: PaymentPageMultiOption[] = [];
  if (all) {
    if (chainsRaw === null || chainsRaw.length > 4_096 || chainsRaw.trim() === '') {
      return fail('This payment link names no networks.');
    }
    const listed = chainsRaw.split(',').map((entry) => entry.trim()).filter((entry) => entry !== '');
    // Iter51: at most the 95 real chains, de-duplicated, so a
    // crafted list cannot loop the address checks per repeat.
    if (listed.length === 0 || listed.length > 95 || listed.some((entry) => !isSupportedChain(entry))) {
      return fail('This payment link names an unknown network.');
    }
    chains = [...new Set(listed)] as ChainId[];
  } else {
    const rawOptions = query.getAll('opt');
    if (rawOptions.length > 512) {
      return fail('This payment link names too many payment tokens.');
    }
    if (rawOptions.length === 0) {
      return fail('This payment link names no payment tokens.');
    }
    const decoded: PaymentPageMultiOption[] = [];
    const seenOptions = new Set<string>();
    for (const raw of rawOptions) {
      const option = decodeMultiOption(raw);
      if (option === null) return fail('This payment link has an invalid payment token.');
      // Round 89: the builder refuses a token listed twice; a
      // hand-edited link with duplicates resolved to an unpayable
      // "Price can't be shown" page. Refuse with the reason named,
      // never silently reinterpret a money link.
      const key = paymentOptionKey(option.chain, option.tokenContract);
      if (seenOptions.has(key)) {
        return fail('This payment link lists a payment token twice. Ask the merchant for a new link.');
      }
      seenOptions.add(key);
      decoded.push(option);
    }
    options = decoded;
    chains = [...new Set(decoded.map((option) => option.chain))];
  }

  // A31: decode the pinned option set of an all-mode link. A
  // malformed, duplicated or off-chain pin is an invalid link,
  // never a silently different token list.
  let pinnedOptions: PaymentPageMultiOption[] | undefined;
  if (all) {
    const rawPins = query.getAll('pin');
    if (rawPins.length > 512) {
      return fail('This payment link names too many payment tokens.');
    }
    if (rawPins.length > 0) {
      const decodedPins: PaymentPageMultiOption[] = [];
      const seenPins = new Set<string>();
      for (const raw of rawPins) {
        const option = decodeMultiOption(raw);
        if (option === null || !chains.includes(option.chain)) {
          return fail('This payment link has an invalid payment token.');
        }
        const key = paymentOptionKey(option.chain, option.tokenContract);
        if (seenPins.has(key)) {
          return fail('This payment link lists a payment token twice. Ask the merchant for a new link.');
        }
        seenPins.add(key);
        decodedPins.push(option);
      }
      // Iter14 (A31 x A13): the pinned set must carry the
      // pricing token — without it the page resolves no
      // pricing option and dead-ends, instead of the link
      // being refused by name like every other A13 case.
      if (
        !decodedPins.some((option) =>
          isSamePaymentToken(
            option.chain,
            option.tokenContract,
            priceChain,
            priceTokenContract,
          ),
        )
      ) {
        return fail(
          'This payment link prices in a token it does not accept. Ask the merchant for a new link.',
        );
      }
      pinnedOptions = decodedPins;
    }
  }

  // A13: parse enforces the builder's pricing-membership rule.
  // Specific mode: the pricing token must be a listed option.
  // All mode: its chain must be listed (a custom pricing token
  // on a listed chain resolves explicitly, so it stays payable).
  // Before this, a crafted pricing-outside-options link parsed
  // and dead-ended at "Price can't be shown".
  if (all) {
    if (!chains.includes(priceChain)) {
      return fail(
        'This payment link prices in a token it does not accept. Ask the merchant for a new link.',
      );
    }
  } else if (
    !options.some((option) =>
      isSamePaymentToken(
        option.chain,
        option.tokenContract,
        priceChain,
        priceTokenContract,
      ),
    )
  ) {
    return fail(
      'This payment link prices in a token it does not accept. Ask the merchant for a new link.',
    );
  }

  // Addresses: one per chain the page uses — the chain's own key
  // (a_eth) first, then its group key (aevm). The stored key is the
  // one actually found, so a round-trip keeps the same shape.
  // A11: a per-chain EVM address beside the shared aevm address is
  // two recipients for one chain — the chain key silently won.
  if (
    query.get('aevm') !== null &&
    chains.some((chain) => {
      if (CHAINS[chain].evmChainId === null) return false;
      const perChain = query.get(`a_${chain}`);
      if (perChain === null) return false;
      // Ronin exception (L-02): a ronin:-form address beside aevm
      // is the established shape — the prefixed form cannot be
      // mistaken for the shared 0x address.
      return !(chain === 'ronin' && perChain.trim().startsWith('ronin:'));
    })
  ) {
    return fail(
      'This payment link gives two addresses for one network. Ask the merchant for a new link.',
    );
  }
  const addresses: Record<string, string> = {};
  for (const chain of chains) {
    const group = paymentAddressGroup(chain);
    const chainKey = `a_${chain}`;
    const groupKey = group === 'evm' ? 'aevm' : `a_${group}`;
    const foundKey =
      query.get(chainKey) !== null
        ? chainKey
        : query.get(groupKey) !== null
          ? groupKey
          : null;
    if (foundKey === null) {
      return fail('This payment link has no payment address.');
    }
    const address = (query.get(foundKey) as string).trim();
    if (address === '') {
      return fail('This payment link has no payment address.');
    }
    if (CHAINS[chain].evmChainId !== null) {
      if (!isValidEvmPaymentAddress(address, chain)) {
        return fail('This payment link has an invalid payment address.');
      }
    } else if (!isValidMultiPaymentAddress(address, chain, devnet)) {
      return fail('This payment link has an invalid payment address.');
    }
    addresses[foundKey === 'aevm' ? 'evm' : foundKey.slice(2)] = address;
  }

  const label = query.get('label');
  if (label !== null && label.length > PAYMENT_LABEL_MAX_LENGTH) {
    return fail('This payment link label is too long.');
  }
  if (label === null || cleanDisplayText(label, PAYMENT_LABEL_MAX_LENGTH) === '') {
    return fail('This payment link has no label.');
  }
  // Batch 1: no exp parameter means no expiry (new links).
  // A present-but-malformed exp still fails; already-issued
  // links keep their expiry exactly as encoded.
  const exp = query.get('exp');
  let expiresAtMs: number | null = null;
  if (exp !== null) {
    if (exp.length > 15 || !/^\d+$/.test(exp)) {
      return fail('This payment link has an invalid expiry.');
    }
    expiresAtMs = Number(exp) * 1000;
    if (!Number.isSafeInteger(expiresAtMs) || expiresAtMs <= 0) {
      return fail('This payment link has an invalid expiry.');
    }
  }
  const id = query.get('id');
  if (id === null || id.trim() === '' || id.length > 128) {
    return fail('This payment link has no payment id.');
  }
  const issued = parseIssuedAtMs(query);
  if (!issued.ok) return fail('This payment link has an invalid creation time.');
  const parsedOptions = parsePaymentOptions(query);
  if (!parsedOptions.ok) return fail(parsedOptions.reason);

  return {
    ok: true,
    params: {
      id: id.trim(),
      label: cleanDisplayText(label, PAYMENT_LABEL_MAX_LENGTH),
      ...parsedOptions.options,
      expiresAtMs,
      // P3: absent iat stays unknown age (null) — never a
      // synthetic parse-time timestamp.
      createdAtMs: issued.issuedAtMs,
      net,
      // A32: plain decimal, as on the single page.
      priceAmount: canonicalPaymentAmountText(priceAmount) ?? priceAmount.trim(),
      priceChain,
      priceTokenContract,
      priceTokenDecimals,
      priceTokenSymbol: priceTokenSymbol === undefined ? undefined : cleanDisplayText(priceTokenSymbol, 12),
      mode: all ? 'all' : 'specific',
      chains,
      options,
      ...(pinnedOptions !== undefined ? { pinnedOptions } : {}),
      addresses,
    },
  };
}

export type PaymentPageLinkKindResult =
  | { ok: true; kind: 'legacy'; params: PaymentPageParams }
  | { ok: true; kind: 'multi'; params: PaymentPageMultiParams }
  | { ok: false; reason: string };

/**
 * Dispatch a /pay link by its shape: mode=multi goes to the
 * multi-token parser, no mode to the legacy parser. Legacy
 * links (already shared) keep working exactly as before. Any
 * other mode value is refused by name rather than silently
 * reinterpreted as a legacy link (round 114).
 */
export function parsePaymentPageLinkKind(search: string): PaymentPageLinkKindResult {
  // Iter51: bound before the dispatch parse (the chosen
  // parser bounds again for direct callers).
  if (search.length > 65_536) return { ok: false, reason: 'This payment link is too long.' };
  const query = new URLSearchParams(search.startsWith('?') ? search : `?${search}`);
  // A11: mode=multi&mode=legacy is two readings — refuse before
  // dispatch picks the first.
  if (query.getAll('mode').length > 1) {
    return {
      ok: false,
      reason:
        'This payment link repeats a field, so it has two readings. Ask the merchant for a new link.',
    };
  }
  const mode = query.get('mode');
  if (mode !== null && mode !== 'multi') {
    return { ok: false, reason: 'This payment link names an unknown payment mode.' };
  }
  if (mode === 'multi') {
    const multi = parseMultiPaymentPageLink(search);
    return multi.ok ? { ok: true, kind: 'multi', params: multi.params } : multi;
  }
  const legacy = parsePaymentPageLink(search);
  return legacy.ok ? { ok: true, kind: 'legacy', params: legacy.params } : legacy;
}

/** One allowed token, resolved to a payable address + display facts for the payer page. */
export interface PaymentPageMultiResolvedOption {
  chain: ChainId;
  /** Token contract / SPL mint / Jetton master; absent = the chain's native coin. */
  tokenContract?: string;
  tokenDecimals: number;
  tokenSymbol: string;
  /** The fresh address this option is paid to. */
  address: string;
  /** The default-token record when this option is a known default (carries coingeckoId for pricing). */
  known?: TokenRecord;
  /** True when this option IS the pricing option (exact amount, no conversion). */
  isPricingOption: boolean;
}

export interface ResolveMultiOptionsResult {
  options: PaymentPageMultiResolvedOption[];
  /**
   * Options (specific mode) or chains (all mode) dropped because the
   * watcher cannot check them — the payer page names them honestly
   * instead of listing a token that can never confirm.
   */
  skipped: { chain: ChainId; tokenSymbol?: string }[];
}

/**
 * Resolve a multi-token page's allowed tokens to payable options.
 * All mode rebuilds from the default token list + the native coin of
 * each listed chain; specific mode uses the link's own options.
 * Unpayable chains (no history adapter) and options without an
 * address are skipped, never listed as payable.
 */
export function resolveMultiOptions(
  params: PaymentPageMultiParams,
  defaults: readonly TokenRecord[] = DEFAULT_TOKENS,
): ResolveMultiOptionsResult {
  const devnet = params.net === 'devnet';
  const options: PaymentPageMultiResolvedOption[] = [];
  const skipped: { chain: ChainId; tokenSymbol?: string }[] = [];
  const seen = new Set<string>();
  function push(
    chain: ChainId,
    tokenContract: string | undefined,
    tokenDecimals: number | undefined,
    tokenSymbol: string | undefined,
  ): void {
    const key = paymentOptionKey(chain, tokenContract);
    if (seen.has(key)) return;
    seen.add(key);
    const knownEarly =
      tokenContract === undefined
        ? undefined
        : defaults.find(
            (candidate) =>
              candidate.chain === chain &&
              sameContract(chain, candidate.contract, tokenContract),
          );
    // Unknown token, no symbol: never the native symbol (see
    // paymentSymbol) — in the chooser or the skipped naming.
    // A10: a native coin always displays the chain's own symbol,
    // whatever symbol a crafted link or caller supplied.
    const displaySymbol =
      tokenContract === undefined
        ? chainConfig(chain).symbol
        : (knownEarly?.symbol ?? tokenSymbol ?? 'Token');
    if (!isPayablePaymentChain(chain, devnet)) {
      skipped.push({ chain, tokenSymbol: displaySymbol });
      return;
    }
    // Devnet token balances are watched on mainnet RPCs, so a
    // devnet token option whose watch is balance-based (TRX/TON)
    // could never be checked — only history-watched devnet tokens
    // (Sepolia ERC-20) resolve. Mainnet balance watches are fine.
    if (
      devnet &&
      tokenContract !== undefined &&
      paymentTokenWatch(chain, devnet) !== 'history'
    ) {
      skipped.push({ chain, tokenSymbol: displaySymbol });
      return;
    }
    const address = addressForMultiOption(params, { chain });
    if (address === null) {
      skipped.push({ chain, tokenSymbol: displaySymbol });
      return;
    }
    const known = knownEarly;
    const decimals =
      tokenContract === undefined
        ? CHAIN_DECIMALS[chain]
        : (known?.decimals ?? tokenDecimals);
    if (decimals === undefined) {
      skipped.push({ chain, tokenSymbol: displaySymbol });
      return;
    }
    const symbol = displaySymbol;
    options.push({
      chain,
      tokenContract,
      tokenDecimals: decimals,
      tokenSymbol: symbol,
      address,
      known,
      isPricingOption: isSamePaymentToken(
        chain,
        tokenContract,
        params.priceChain,
        params.priceTokenContract,
      ),
    });
  }
  if (params.mode === 'all' && params.pinnedOptions !== undefined) {
    // A31: the pinned set rules — a default added since creation
    // is not payable on this link, a removed one still is.
    for (const option of params.pinnedOptions) {
      push(option.chain, option.tokenContract, option.tokenDecimals, option.tokenSymbol);
    }
  } else if (params.mode === 'all') {
    // Legacy all-mode link with no pin: current defaults, as
    // those links have always resolved.
    for (const chain of params.chains) {
      push(chain, undefined, undefined, undefined);
      for (const token of defaults) {
        if (token.chain === chain) push(chain, token.contract, token.decimals, token.symbol);
      }
      // A13: a merchant pricing an all-tokens page in their own
      // added token created a link whose pricing option never
      // resolved — every payer got "Price can't be shown".
      // Include the pricing token explicitly (dedup makes this
      // a no-op for native/default pricing tokens).
      if (chain === params.priceChain && params.priceTokenContract !== undefined) {
        push(
          chain,
          params.priceTokenContract,
          params.priceTokenDecimals,
          params.priceTokenSymbol,
        );
      }
    }
  } else {
    for (const option of params.options) {
      push(option.chain, option.tokenContract, option.tokenDecimals, option.tokenSymbol);
    }
  }
  return { options, skipped };
}

/**
 * Convert the merchant's price into one option's smallest units,
 * from the two USD prices (per whole unit). Floored, so the payer
 * never overpays on rounding; null when either price is missing or
 * unusable. The pricing option itself never converts — the caller
 * uses multiPriceBaseUnits for it (exact). Prices are parsed as
 * exact decimals (BigInt rational, per-price scale) and floored
 * once at the end; all arithmetic is BigInt.
 */
/** Exact decimal price: value = num * 10^exp, num > 0. Null when
 * the price is not a positive decimal within sane bounds (a price
 * past 1e300 or with hundreds of digits is a broken source, and
 * reads Unavailable, never a crash or a rounded guess). */
function parseExactDecimalPrice(
  value: number | string,
): { num: bigint; exp: number } | null {
  const text = typeof value === 'number' ? String(value) : value.trim();
  const match = /^(\d+)(?:\.(\d*))?(?:[eE]([+-]?\d+))?$/.exec(text)
    ?? /^\.(\d+)(?:[eE]([+-]?\d+))?$/.exec(text);
  if (match === null) return null;
  let intPart = '';
  let fracPart = '';
  let expPart: string | undefined;
  if (text.startsWith('.')) {
    fracPart = match[1] ?? '';
    expPart = match[2];
  } else {
    intPart = match[1] ?? '';
    fracPart = match[2] ?? '';
    expPart = match[3];
  }
  const digits = (intPart + fracPart).replace(/^0+/, '');
  if (digits === '' || digits.length > 400) return null;
  const exp10 = expPart === undefined ? 0 : Number(expPart);
  if (!Number.isSafeInteger(exp10) || Math.abs(exp10) > 400) return null;
  const exp = exp10 - fracPart.length;
  // Magnitude bound: 1e301 stays unusable (iter39), tiny prices
  // down to 1e-400 still parse exactly.
  if (exp + digits.length > 301) return null;
  return { num: BigInt(digits), exp };
}

export function convertPriceToBaseUnits(args: {
  priceAmount: string;
  priceDecimals: number;
  /** USD price per whole unit of the pricing token (quote form: decimal string). */
  priceUsdPerWhole: number | string;
  /** USD price per whole unit of the option token (quote form: decimal string). */
  optionUsdPerWhole: number | string;
  optionDecimals: number;
  /** A12: chain bound for the option; a conversion past it is
   * unpayable and reads unavailable, never an exact QR. */
  maxBaseUnits?: bigint;
}): string | null {
  const { priceAmount, priceDecimals, optionDecimals } = args;
  // Iter39: decimals arrive from link params and token records.
  // A negative or fractional count throws in BigInt below and a
  // huge count builds an enormous integer; the token bound
  // elsewhere is 0-36. A finite USD price above about 1e300
  // also overflows the 1e8 scaling to Infinity, and
  // BigInt(Infinity) throws inside the payer page render — a
  // broken price source must read Unavailable, never crash.
  const usableDecimals = (value: number): boolean =>
    Number.isSafeInteger(value) && value >= 0 && value <= 36;
  if (!usableDecimals(priceDecimals) || !usableDecimals(optionDecimals)) {
    return null;
  }
  // A8: exact decimal prices. The old float 1e8 scaling rounded a
  // $0.000000015 token to 1e-8, asking the payer ~50% more than
  // the merchant's price (and ~33% less the other way) — the
  // floor rule was defeated by the scaling round. Parse each
  // price string as num * 10^exp with BigInt digits, floor once.
  const priceUsd = parseExactDecimalPrice(args.priceUsdPerWhole);
  const optionUsd = parseExactDecimalPrice(args.optionUsdPerWhole);
  if (priceUsd === null || optionUsd === null) return null;
  const priceBase = decimalToBaseUnits(priceAmount, priceDecimals);
  if (priceBase === null || priceBase === '0') return null;
  // out = priceBase * priceUsd * 10^optionDecimals
  //       / (optionUsd * 10^priceDecimals), floored.
  const exponent =
    priceUsd.exp + optionDecimals - (optionUsd.exp + priceDecimals);
  let numerator = BigInt(priceBase) * priceUsd.num;
  let denominator = optionUsd.num;
  if (exponent >= 0) {
    numerator *= 10n ** BigInt(exponent);
  } else {
    denominator *= 10n ** BigInt(-exponent);
  }
  const out = numerator / denominator;
  if (out <= 0n) return null;
  if (args.maxBaseUnits !== undefined && out > args.maxBaseUnits) return null;
  return out.toString();
}


// --- Invoice (Batch 4, enable-all payment/invoice remake) --------------
//
// A purchase auto-generates an invoice and a payment page from the
// same data. The invoice fields follow the Stripe/BTCPay shape —
// human number, merchant, line item (the label), reference/order id,
// amount due / paid / remaining, network, receiving address, status,
// date, payment link, transaction — bounded to what a client-side
// link can honestly state: no tax or shipping computation, no
// server PDF, no emailed receipt. The payer and merchant get a
// printable view and a copyable text invoice generated in the
// browser from the link itself.

/** Human invoice number from the payment id: INV-<full compact id>.
 * A33: the old 8-character slice collided for ids sharing a
 * prefix — same number and same download filename for different
 * invoices. The full compact id (bounded by the 128-char link id)
 * keeps numbers and filenames distinct. */
export function invoiceNumberFor(id: string): string {
  const compact = id.replace(/[^a-zA-Z0-9]/g, '').slice(0, 64).toUpperCase();
  return `INV-${compact === '' ? 'PAYMENT' : compact}`;
}

export interface PaymentInvoice {
  number: string;
  /** Iter27: a devnet invoice is marked everywhere it travels. */
  devnet: boolean;
  merchantName: string | null;
  label: string;
  reference: string | null;
  /** Exact amount due, e.g. "25 USDC". Print/copy use this form. */
  amountDueText: string;
  /** Human-rounded amount due for the screen card; exact stays above. */
  amountDueHumanText?: string | null;
  /** Fiat equivalent when priced, e.g. "≈ $25.00"; null when unpriced. */
  fiatText: string | null;
  networkName: string | null;
  address: string | null;
  statusText: string;
  /** Iter80: machine status for the pill/stepper; optional for old literals. */
  status?: PaymentStatus;
  amountPaidText: string | null;
  amountRemainingText: string | null;
  /** Iter80: human-rounded paid/remaining for display; exact stays above. */
  amountPaidHumanText?: string | null;
  amountRemainingHumanText?: string | null;
  createdText: string | null;
  /** Iter80: expiry date-time when the link expires; null when it never does. */
  expiresText?: string | null;
  paymentLink: string | null;
  /** Iter5: exact payment-request URI (remaining amount + network)
   * for the print QR while payable; null when not payable/unknown. */
  paymentUri?: string | null;
  txHash: string | null;
  explorerUrl: string | null;
  /** Round 78: contract of a token outside the verified list, so
   * the warning travels with the invoice (screen/print/copy),
   * not only the payer page strip. */
  unverifiedTokenContract?: string | null;
  /** A15: late flags so the invoice pill matches statusText. */
  paidLate?: boolean;
  paidLateObserved?: boolean;
  /** Balance-detected (never confirmed here) so the pill matches statusText. */
  balanceDetected?: boolean;
  /** A16: tolerance completion explained, e.g. short-by amount. */
  toleranceNote?: string | null;
  /** A18: when the status was last checked, for copy/print. */
  statusAsOfText?: string | null;
  /** A18: failed attempts named, never silently Waiting. */
  failedPaymentText?: string | null;
}

/**
 * P0: the ONE authoritative status label. Badge, stepper, payment
 * card and invoice all render this (stepper steps derive from the
 * same status), so they can never contradict each other.
 */
export function paymentStatusLabel(
  status: PaymentStatus,
  paidLate = false,
  paidLateObserved = false,
  balanceDetected = false,
): string {
  switch (status) {
    case 'pending':
      return 'Waiting';
    case 'partial':
      return 'Partially paid';
    case 'settling':
      // A balance-detected payment will never confirm on this
      // page — "confirming" would promise a Paid state that
      // must not come. Name the merchant's verification step.
      return balanceDetected
        ? 'Detected \u2014 verify on-chain'
        : 'Detected \u2014 confirming';
    case 'completed':
      // A15: observed-late (balance watch, no timestamp) is
      // named as seen, not asserted as paid late.
      return paidLateObserved
        ? 'Paid (seen after expiry)'
        : paidLate
          ? 'Paid (after expiry)'
          : 'Paid';
    case 'overpaid':
      // P2 (iter3): a late overpayment needs the same merchant
      // confirmation as a late exact payment — name it.
      return paidLateObserved
        ? 'Overpaid (seen after expiry)'
        : paidLate
          ? 'Overpaid (after expiry)'
          : 'Overpaid';
    case 'expired':
      return 'Expired';
  }
}

export function paymentStatusText(
  status: PaymentStatus,
  paidLate = false,
  paidLateObserved = false,
  balanceDetected = false,
): string {
  return paymentStatusLabel(status, paidLate, paidLateObserved, balanceDetected);
}

/** B-12: wall-clock expiry time (HH:MM, payer's timezone). */
export function formatExpiryClockTime(expiresAtMs: number): string {
  return new Date(expiresAtMs).toLocaleTimeString('en-GB', {
    hour: '2-digit',
    minute: '2-digit',
  });
}

/**
 * P0: exact Paid / Remaining / Total display trio. Every figure is
 * the full-precision base-unit value, so displayed Paid + Remaining
 * always equals displayed Total \u2014 the capped human form truncates
 * both sides down and read 0.006656 + 0.003343 = 0.009999 against a
 * 0.01 total. Use wherever the three are shown together.
 */
export function paymentBreakdownText(args: {
  decimals: number;
  symbol: string;
  receivedBaseUnits: string;
  remainingBaseUnits: string;
  expectedBaseUnits: string;
}): { paidText: string; remainingText: string; totalText: string } {
  // B-25: display grouping for huge/tiny exact figures; the
  // copy/QR machine values are built elsewhere, ungrouped.
  const exact = (baseUnits: string) =>
    groupExactAmountText(`${formatNativeAmount(baseUnits, args.decimals)} ${args.symbol}`);
  return {
    paidText: exact(args.receivedBaseUnits),
    remainingText: exact(args.remainingBaseUnits),
    totalText: exact(args.expectedBaseUnits),
  };
}

export function buildPaymentInvoice(args: {
  id: string;
  label: string;
  reference?: string;
  merchantName?: string;
  amountDueText: string;
  amountDueHumanText?: string | null;
  fiatText?: string | null;
  networkName?: string | null;
  address?: string | null;
  status: PaymentStatus;
  devnet?: boolean;
  paidLate?: boolean;
  paidLateObserved?: boolean;
  balanceDetected?: boolean;
  /** A16: completion relied on tolerance; shortText names the gap. */
  withinTolerance?: boolean;
  toleranceShortText?: string | null;
  /** A18: last successful check; null = not checked yet (payer
   * page), undefined = not applicable (create preview). */
  statusAsOfMs?: number | null;
  /** A18: failed attempts to name on the invoice. */
  failedCount?: number;
  amountPaidText?: string | null;
  amountRemainingText?: string | null;
  amountPaidHumanText?: string | null;
  amountRemainingHumanText?: string | null;
  createdAtMs?: number | null;
  expiresAtMs?: number | null;
  paymentLink?: string | null;
  paymentUri?: string | null;
  txHash?: string | null;
  explorerUrl?: string | null;
  unverifiedTokenContract?: string | null;
}): PaymentInvoice {
  // A21: every invoice text field is single-line and bounded,
  // not only label/reference/merchant — a provider-supplied
  // txHash/explorer/address carrying a newline must not forge
  // Amount/Status lines in the copied or printed invoice, and
  // the explorer href is https-only (safeExplorerUrl).
  const cleanField = (
    value: string | null | undefined,
    max: number,
  ): string | null =>
    value === null || value === undefined
      ? null
      : cleanDisplayText(value, max) || null;
  // A32: the invoice's payment link carries the plain-decimal
  // amount even when the payer opened a locale-grammar link
  // (amount=1,50) — merchant systems read this URL.
  const canonicalLink = (value: string | null | undefined): string | null => {
    // Iter14 (A31 long links): an all-mode pinned link runs to
    // thousands of characters; the old 4,096 cap silently
    // truncated it mid-parameter in the copied invoice, so the
    // forwarded "anyone with this link can pay" link was
    // broken. Bound at the parser's own link limit instead —
    // a link the parser accepts must copy whole.
    const cleaned = cleanField(value, 70_000);
    if (cleaned === null) return null;
    try {
      const url = new URL(cleaned);
      for (const key of ['amount', 'price']) {
        const raw = url.searchParams.get(key);
        if (raw !== null) {
          const canonical = canonicalPaymentAmountText(raw);
          if (canonical !== null && canonical !== raw) {
            url.searchParams.set(key, canonical);
          }
        }
      }
      return url.toString();
    } catch {
      return cleaned;
    }
  };
  return {
    number: invoiceNumberFor(args.id),
    devnet: args.devnet ?? false,
    // Iter52: invoice fields are plain text; a newline in a
    // label or reference must not forge Amount/Status lines.
    merchantName: args.merchantName === undefined ? null : cleanDisplayText(args.merchantName, PAYMENT_MERCHANT_NAME_MAX_LENGTH) || null,
    label: cleanDisplayText(args.label, PAYMENT_LABEL_MAX_LENGTH),
    reference: args.reference === undefined ? null : cleanDisplayText(args.reference, PAYMENT_REFERENCE_MAX_LENGTH) || null,
    amountDueText: cleanDisplayText(args.amountDueText, 200),
    amountDueHumanText: cleanField(args.amountDueHumanText, 200),
    fiatText: cleanField(args.fiatText, 200),
    networkName: cleanField(args.networkName, 120),
    address: cleanField(args.address, 512),
    statusText: paymentStatusText(
      args.status,
      args.paidLate ?? false,
      args.paidLateObserved ?? false,
      args.balanceDetected ?? false,
    ),
    paidLate: args.paidLate ?? false,
    paidLateObserved: args.paidLateObserved ?? false,
    balanceDetected: args.balanceDetected ?? false,
    toleranceNote:
      args.withinTolerance === true
        ? `Counted as paid in full within the merchant tolerance${
            args.toleranceShortText
              ? ` (short by ${cleanDisplayText(args.toleranceShortText, 200)})`
              : ''
          }.`
        : null,
    statusAsOfText:
      args.statusAsOfMs === undefined
        ? null
        : args.statusAsOfMs === null ||
            !Number.isFinite(args.statusAsOfMs) ||
            Number.isNaN(new Date(args.statusAsOfMs).getTime())
          ? 'not checked yet'
          : new Date(args.statusAsOfMs).toLocaleString('en-GB', {
              day: 'numeric',
              month: 'short',
              year: 'numeric',
              hour: '2-digit',
              minute: '2-digit',
              timeZoneName: 'short',
            }),
    failedPaymentText:
      args.failedCount !== undefined && args.failedCount > 0
        ? // B-31: a failed transaction still consumed its
          // network fee — never promise no funds moved at all.
          `${args.failedCount} payment attempt${args.failedCount === 1 ? '' : 's'} failed — the amount did not arrive (a network fee may still have been charged).`
        : null,
    status: args.status,
    amountPaidHumanText: cleanField(args.amountPaidHumanText, 200),
    amountRemainingHumanText: cleanField(args.amountRemainingHumanText, 200),
    amountPaidText: cleanField(args.amountPaidText, 200),
    amountRemainingText: cleanField(args.amountRemainingText, 200),
    createdText:
      args.createdAtMs === undefined ||
      args.createdAtMs === null ||
      !Number.isFinite(args.createdAtMs) ||
      Number.isNaN(new Date(args.createdAtMs).getTime())
        ? null
        : new Date(args.createdAtMs).toLocaleDateString('en-GB', {
            day: 'numeric',
            month: 'short',
            year: 'numeric',
          }),
    expiresText:
      args.expiresAtMs === undefined ||
      args.expiresAtMs === null ||
      !Number.isFinite(args.expiresAtMs) ||
      Number.isNaN(new Date(args.expiresAtMs).getTime())
        ? null
        : new Date(args.expiresAtMs).toLocaleString('en-GB', {
            day: 'numeric',
            month: 'short',
            year: 'numeric',
            hour: '2-digit',
            minute: '2-digit',
            // B-12: a printed expiry without a timezone is a
            // deadline nobody can convert.
            timeZoneName: 'short',
          }),
    paymentLink: canonicalLink(args.paymentLink),
    paymentUri: cleanField(args.paymentUri, 4_096),
    txHash: cleanField(args.txHash, 512),
    explorerUrl: safeExplorerUrl(args.explorerUrl),
    unverifiedTokenContract: cleanField(args.unverifiedTokenContract, 512),
  };
}

/**
 * Iter18: the ONE instruction line copy and print share. A payable
 * invoice only says "send exactly" when the amount is a real figure,
 * a pay-to address exists and the status has actually been checked —
 * before the first check settles (B-01), with a converted amount
 * unavailable, or before a token is chosen, the sheet must send the
 * reader back to the payment page instead of inviting a payment the
 * page itself is withholding. Final/settling states say do not send
 * in print exactly as they already did in copy.
 */
export function paymentInvoiceInstruction(invoice: PaymentInvoice): string {
  const payable =
    invoice.status === 'pending' ||
    invoice.status === 'partial' ||
    invoice.statusText === 'Waiting' ||
    invoice.statusText === 'Partially paid';
  if (!payable) {
    return invoice.status === 'settling' ||
      invoice.statusText === 'Detected — confirming' ||
      invoice.statusText === 'Detected — verify on-chain'
      ? 'Payment detected — do not resend.'
      : 'Do not send more to this address.';
  }
  if (invoice.statusAsOfText === 'not checked yet') {
    return 'Status not checked yet — open the payment page and check before paying. Do not send from this invoice alone.';
  }
  const owedText = invoice.amountRemainingText ?? invoice.amountDueText;
  if (!/^\d/.test(owedText)) {
    return 'Amount could not be shown — open the payment page and wait for the exact amount before paying. Do not send yet.';
  }
  if (invoice.address === null) {
    return 'Open the payment page to choose how to pay — no pay-to address is shown on this invoice yet.';
  }
  return (
    `Send exactly ${owedText}` +
    `${invoice.networkName !== null ? ` on ${invoice.networkName} only — other networks can lose funds` : ''}. ` +
    'Network fees are paid separately.'
  );
}

/** The invoice as plain text, for copy/share/print. Honest footer included. */
export function formatPaymentInvoiceText(invoice: PaymentInvoice): string {
  const lines: string[] = [`Invoice ${invoice.number}`];
  if (invoice.devnet) {
    lines.push('DEVNET — test payment request. Not real funds.');
  }
  if (invoice.merchantName !== null) lines.push(`From: ${invoice.merchantName}`);
  lines.push(`Item: ${invoice.label}`);
  if (invoice.reference !== null) lines.push(`Reference: ${invoice.reference}`);
  if (invoice.createdText !== null) lines.push(`Date: ${invoice.createdText}`);
  if (invoice.expiresText) lines.push(`Expires: ${invoice.expiresText}`);
  lines.push(
    `Total: ${invoice.amountDueText}${invoice.fiatText !== null ? ` (${invoice.fiatText})` : ''}`,
  );
  // B-23: status and the send-exactly instruction sit directly
  // under the total — a forwarded partial invoice used to show
  // Total and Pay to long before Remaining/Status, with no
  // warning that the remaining amount, on that network only,
  // is what must be sent.
  lines.push(`Status: ${invoice.statusText}`);
  // A18: last-known status is never presented as current, and
  // a failed payment never copies as plain Waiting.
  if (invoice.statusAsOfText) {
    lines.push(`Status as of: ${invoice.statusAsOfText}`);
  }
  lines.push(paymentInvoiceInstruction(invoice));
  if (invoice.amountPaidText !== null) lines.push(`${invoice.balanceDetected ? 'Detected' : 'Paid'}: ${invoice.amountPaidText}`);
  if (invoice.amountRemainingText !== null) {
    lines.push(`Remaining: ${invoice.amountRemainingText}`);
  }
  // A16: a short payment marked Paid must say why, in the
  // document whoever reconciles from it actually reads.
  if (invoice.toleranceNote) lines.push(invoice.toleranceNote);
  if (invoice.networkName !== null) lines.push(`Network: ${invoice.networkName}`);
  if (invoice.unverifiedTokenContract) {
    lines.push(
      `Token contract (not in Bawa's verified list — check it before paying): ${invoice.unverifiedTokenContract}`,
    );
  }
  if (invoice.address !== null) lines.push(`Pay to: ${invoice.address}`);
  if (invoice.failedPaymentText) lines.push(invoice.failedPaymentText);
  if (invoice.txHash !== null) lines.push(`Transaction: ${invoice.txHash}`);
  if (invoice.explorerUrl !== null) lines.push(`Explorer: ${invoice.explorerUrl}`);
  if (invoice.paymentLink !== null) {
    // B-23: the link is a capability — say so before it rides
    // along in a forwarded invoice.
    lines.push(
      `Payment page (anyone with this link can view the status and pay): ${invoice.paymentLink}`,
    );
  }
  lines.push(
    'Generated in the browser from the payment data. Confirm payment on-chain; this invoice text alone is not proof of payment.',
  );
  lines.push('Paid directly to the merchant wallet. Bawa never holds funds.');
  return lines.join('\n');
}

// --- Purchase auto-detect (Batch 4) -------------------------------------
//
// A merchant system (website, bot, shop) links to /pay/create with the
// purchase in the URL and the wizard auto-detects Amount, Label and
// Reference — no retyping, nothing messed up by hand:
//   ?amount=25&label=Order%2042&ref=ORD-42
//   ?item=Sample%20mug&price=0.01&qty=2&ref=ORD-42
//   ?items=Mug:0.01:2;Card:0.005&ref=ORD-42
// plus name/redirect/support/tol options and auto=1 to generate the
// invoice + payment page immediately once the wallet is unlocked.
// All arithmetic is exact decimal string math (BigInt scaled), never
// floats. Invalid purchase data is ignored field by field, never an
// error page: the merchant can still type the values.

export interface PurchasePrefill {
  amount: string | null;
  label: string | null;
  reference: string | null;
  merchantName: string | null;
  redirectUrl: string | null;
  supportContact: string | null;
  toleranceBps: number | null;
  autoCreate: boolean;
  /** How the amount was detected, for the wizard's filled-in note. */
  source: 'items' | 'item' | 'amount' | null;
}

const DECIMAL_SCALE = 18;

function parseDecimalScaled(value: string): bigint | null {
  // Iter51: bound before trim/regex; the whole part caps at
  // 1000 digits below, so this loses no legitimate price.
  if (value.length > 1_100) return null;
  const trimmed = value.trim();
  if (!/^\d+(\.\d+)?$/.test(trimmed)) return null;
  const [whole, fraction = ''] = trimmed.split('.') as [string, string];
  // Iter39: bound the whole part like money.ts, decimal.ts and
  // tryBigInt (1,000 digits). A crafted purchase link is parsed
  // on page load, so an unbounded digit string must fail fast
  // instead of freezing the merchant form.
  if (whole.length > 1000) return null;
  if (fraction.length > DECIMAL_SCALE) return null;
  return BigInt(whole) * 10n ** BigInt(DECIMAL_SCALE) +
    BigInt(fraction.padEnd(DECIMAL_SCALE, '0') || '0');
}

function formatDecimalScaled(scaled: bigint): string {
  const base = 10n ** BigInt(DECIMAL_SCALE);
  const whole = scaled / base;
  const fraction = (scaled % base)
    .toString()
    .padStart(DECIMAL_SCALE, '0')
    .replace(/0+$/, '');
  return fraction === '' ? whole.toString() : `${whole.toString()}.${fraction}`;
}

function parseQuantity(value: string | null): number | null {
  if (value === null) return 1;
  const trimmed = value.trim();
  // Iter42: dec, tol, exp and qty were digit strings of
  // any length converted with Number() before the range
  // check refused them, so a crafted link with a
  // million-digit parameter was parsed whole on page
  // load. Every sibling amount is bounded (iter38-41);
  // these fail exactly as malformed input did before.
  if (trimmed.length > 15 || !/^\d+$/.test(trimmed)) return null;
  const qty = Number(trimmed);
  return qty >= 1 && qty <= 10_000 ? qty : null;
}

/** Slice to at most maxLength code units without leaving a lone high surrogate. */
function sliceWithoutSplittingPair(text: string, maxLength: number): string {
  const sliced = text.slice(0, Math.max(0, maxLength));
  const last = sliced.charCodeAt(sliced.length - 1);
  return last >= 0xd800 && last <= 0xdbff ? sliced.slice(0, -1) : sliced;
}

export function parsePurchasePrefill(search: string): PurchasePrefill {
  // Iter51: bound the raw query before parsing it whole; an
  // oversized prefill reads as no prefill, never truncated.
  if (search.length > 32_768) {
    return {
      amount: null, label: null, reference: null, merchantName: null,
      redirectUrl: null, supportContact: null, toleranceBps: null,
      autoCreate: false, source: null,
    };
  }
  const query = new URLSearchParams(search.startsWith('?') ? search : `?${search}`);
  const out: PurchasePrefill = {
    amount: null,
    label: null,
    reference: null,
    merchantName: null,
    redirectUrl: null,
    supportContact: null,
    toleranceBps: null,
    autoCreate: query.get('auto') === '1',
    source: null,
  };
  const reference = query.get('ref') ?? query.get('reference') ?? query.get('order');
  if (reference !== null && reference.trim() !== '' &&
      reference.length <= PAYMENT_REFERENCE_MAX_LENGTH) {
    out.reference = cleanDisplayText(reference, PAYMENT_REFERENCE_MAX_LENGTH) || null;
  }
  const merchantName = query.get('name');
  if (merchantName !== null && merchantName.trim() !== '' &&
      merchantName.length <= PAYMENT_MERCHANT_NAME_MAX_LENGTH) {
    out.merchantName = cleanDisplayText(merchantName, PAYMENT_MERCHANT_NAME_MAX_LENGTH) || null;
  }
  const redirectUrl = query.get('redirect') ?? query.get('redir');
  if (redirectUrl !== null && redirectUrl.length <= PAYMENT_REDIRECT_MAX_LENGTH &&
      isHttpsUrl(redirectUrl)) {
    out.redirectUrl = redirectUrl;
  }
  const support = query.get('support');
  if (support !== null && support.length <= PAYMENT_SUPPORT_MAX_LENGTH &&
      isSupportContact(support.trim())) {
    out.supportContact = support.trim();
  }
  const tol = query.get('tol');
  if (tol !== null && tol.length <= 15 && /^\d+$/.test(tol) && Number(tol) <= PAYMENT_TOLERANCE_MAX_BPS) {
    out.toleranceBps = Number(tol);
  }
  const labelParam = query.get('label');
  if (labelParam !== null && labelParam.trim() !== '' &&
      labelParam.length <= PAYMENT_LABEL_MAX_LENGTH) {
    out.label = cleanDisplayText(labelParam, PAYMENT_LABEL_MAX_LENGTH) || null;
  }

  // items=Name:price:qty;Name:price — summed exactly, label from names.
  const itemsRaw = query.get('items');
  if (itemsRaw !== null && itemsRaw.length <= 16_384 && itemsRaw.trim() !== '') {
    let total = 0n;
    const names: string[] = [];
    let valid = true;
    // Iter39: cap the entry count and each item name before
    // parsing or joining — the label itself caps at
    // PAYMENT_LABEL_MAX_LENGTH, so a longer name can never be
    // shown and a thousand-entry list can never be a purchase.
    const entries = itemsRaw.split(';');
    if (entries.length > 100) valid = false;
    for (const entry of valid ? entries : []) {
      const parts = entry.split(':').map((part) => part.trim());
      if (
        parts.length < 2 ||
        parts.length > 3 ||
        parts[0] === '' ||
        (parts[0] as string).length > PAYMENT_LABEL_MAX_LENGTH
      ) {
        valid = false;
        break;
      }
      const price = parseDecimalScaled(parts[1] as string);
      const qty = parseQuantity(parts[2] ?? null);
      if (price === null || price === 0n || qty === null) {
        valid = false;
        break;
      }
      total += price * BigInt(qty);
      const itemName = cleanDisplayText(parts[0], PAYMENT_LABEL_MAX_LENGTH);
      if (itemName === '') { valid = false; break; }
      names.push(qty > 1 ? `${itemName} × ${qty}` : itemName);
    }
    if (valid && total > 0n) {
      out.amount = formatDecimalScaled(total);
      out.source = 'items';
      if (out.label === null) {
        const joined = names.join(', ');
        if (joined.length <= PAYMENT_LABEL_MAX_LENGTH) {
          out.label = joined;
        } else {
          // Keep the whole label inside the cap: a first name at
          // the cap plus the suffix used to overflow it, so the
          // prefilled form could never create as filled.
          const suffix = ` + ${names.length - 1} more`;
          out.label = `${sliceWithoutSplittingPair(
            names[0] ?? '',
            PAYMENT_LABEL_MAX_LENGTH - suffix.length,
          )}${suffix}`;
        }
      }
      return out;
    }
  }

  // item + price + qty — one line item.
  const item = query.get('item');
  const priceRaw = query.get('price');
  if (item !== null && item.length <= 256 && item.trim() !== '' && priceRaw !== null) {
    const price = parseDecimalScaled(priceRaw);
    const qty = parseQuantity(query.get('qty') ?? query.get('quantity'));
    if (price !== null && price > 0n && qty !== null) {
      out.amount = formatDecimalScaled(price * BigInt(qty));
      out.source = 'item';
      if (out.label === null) {
        const itemName = cleanDisplayText(item, PAYMENT_LABEL_MAX_LENGTH);
        if (itemName !== '') {
          // Truncate the name, never the quantity: slicing the
          // joined text turned "x 100" into "x 10" at the cap.
          const suffix = qty > 1 ? ` × ${qty}` : '';
          out.label =
            itemName.length + suffix.length <= PAYMENT_LABEL_MAX_LENGTH
              ? `${itemName}${suffix}`
              : `${sliceWithoutSplittingPair(
                  itemName,
                  PAYMENT_LABEL_MAX_LENGTH - suffix.length,
                )}${suffix}`;
        }
      }
      return out;
    }
  }

  // amount directly.
  const amountRaw = query.get('amount');
  if (amountRaw !== null) {
    const amount = parseDecimalScaled(amountRaw);
    if (amount !== null && amount > 0n) {
      out.amount = formatDecimalScaled(amount);
      out.source = 'amount';
    }
  }
  return out;
}
