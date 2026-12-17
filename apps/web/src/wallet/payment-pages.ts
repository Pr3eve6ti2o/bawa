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
// Amounts are compared as bigint base units — never floats. All
// user-facing amounts show human + atomic form (the OKX rule):
// `0.0004 USDC (400)`.
//
// No key value is ever logged, put in a URL, or printed by a test.
// Tests use fixture addresses and amounts only.
import { CHAINS, SUPPORTED_CHAINS, chainConfig, type ChainId } from './chains';
import { BTC_CONFIRMATIONS_REQUIRED } from '../engine/confirmation-policy';
import { CHAIN_DECIMALS, decimalToBaseUnits, formatNativeAmount, formatNativeAmountCapped } from './chain-amount-format';
import { detectAddressFormat } from './address-detection';
import { isValidStarknetAddress } from '../engine/starknet-derive';
import { isValidProvenanceAddress } from '../engine/provenance-address';
import { isValidTestnetBtcAddress, isValidTestnetTonAddress } from './devnet';
import { appBasePath } from './payment-links';
import { DEFAULT_TOKENS, type TokenRecord } from './tokens';
import { isPayablePaymentChain, paymentTokenWatch } from './payment-chains';
import type { PaymentPolicyVerdict } from './payment-confirmation';
import { cleanDisplayText, hasUnsafeUrlChars, isSafeHttpsUrl } from './guards';
import { sameContract } from './identity';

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
export const PAYMENT_MERCHANT_NAME_MAX_LENGTH = 60;
export const PAYMENT_SUPPORT_MAX_LENGTH = 200;
export const PAYMENT_REDIRECT_MAX_LENGTH = 500;
export const PAYMENT_TOLERANCE_MAX_BPS = 500;
export const PAYMENT_TOLERANCE_OPTIONS_BPS: readonly number[] = [0, 50, 100, 200];

function isHttpsUrl(value: string): boolean {
  return isSafeHttpsUrl(value, PAYMENT_REDIRECT_MAX_LENGTH);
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

/** Validate merchant options before a link is built; throws on the first failure. */
export function validatePaymentOptions(options: PaymentPageOptions): void {
  if (
    options.reference !== undefined &&
    (options.reference.trim() === '' ||
      options.reference.length > PAYMENT_REFERENCE_MAX_LENGTH)
  ) {
    throw new Error('Invalid payment reference.');
  }
  if (
    options.merchantName !== undefined &&
    (options.merchantName.trim() === '' ||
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
  facts: { id: string; reference?: string; txHash?: string | null; status: string },
): string {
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
  /** Creation time as Unix epoch milliseconds (record-keeping only). */
  createdAtMs: number;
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
    ? (params.tokenDecimals as number)
    : CHAIN_DECIMALS[params.chain];
}

/** Display symbol: the token's, else the chain's native symbol. */
export function paymentSymbol(params: PaymentPageParams): string {
  return params.tokenSymbol ?? chainConfig(params.chain).symbol;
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
    if (params.tokenContract.trim() === '') {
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
      (params.tokenSymbol.trim() === '' || params.tokenSymbol.length > 12)
    ) {
      throw new Error('Invalid payment token symbol.');
    }
  }
  const expected = paymentExpectedBaseUnits(params);
  if (expected === null || expected === '0') {
    throw new Error('Invalid payment amount.');
  }
  if (
    params.label.trim() === '' ||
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
  validatePaymentOptions(params);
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
  query.set('amount', params.amount);
  if (params.tokenContract !== undefined) {
    query.set('token', params.tokenContract);
    query.set('dec', String(params.tokenDecimals ?? paymentDecimals(params)));
    if (params.tokenSymbol !== undefined) query.set('sym', cleanDisplayText(params.tokenSymbol, 12));
  }
  query.set('label', cleanDisplayText(params.label, PAYMENT_LABEL_MAX_LENGTH));
  appendPaymentOptions(query, params);
  if (params.expiresAtMs !== null) {
    query.set('exp', String(Math.floor(params.expiresAtMs / 1000)));
  }
  query.set('id', params.id);
  return `${origin.replace(/\/$/, '')}${appBasePath()}/pay?${query.toString()}`;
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

  const chain = query.get('chain');
  if (chain === null || !isSupportedChain(chain)) {
    return fail('This payment link names an unknown network.');
  }
  const address = query.get('to');
  if (address === null || address.length > 512 || address.trim() === '') {
    return fail('This payment link has no payment address.');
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
  const tokenContract = query.get('token') ?? undefined;
  let tokenDecimals: number | undefined;
  let tokenSymbol: string | undefined;
  if (tokenContract !== undefined) {
    if (tokenContract.length > 512 || tokenContract.trim() === '') return fail('This payment link has an invalid token.');
    const dec = query.get('dec');
    if (dec === null || dec.length > 15 || !/^\d+$/.test(dec)) {
      return fail('This payment link is missing the token decimals.');
    }
    tokenDecimals = Number(dec);
    if (!Number.isSafeInteger(tokenDecimals) || tokenDecimals < 0 || tokenDecimals > 36) {
      return fail('This payment link has invalid token decimals.');
    }
    tokenSymbol = query.get('sym') ?? undefined;
    if (tokenSymbol !== undefined && (tokenSymbol.trim() === '' || tokenSymbol.length > 12)) {
      return fail('This payment link has an invalid token symbol.');
    }
  }
  const decimals = tokenContract !== undefined ? (tokenDecimals as number) : CHAIN_DECIMALS[chain];
  const expected = decimalToBaseUnits(amount.trim(), decimals);
  if (expected === null || expected === '0') {
    return fail('This payment link has an invalid amount.');
  }

  const label = query.get('label');
  if (
    label === null ||
    cleanDisplayText(label, PAYMENT_LABEL_MAX_LENGTH) === '' ||
    label.length > PAYMENT_LABEL_MAX_LENGTH
  ) {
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
  const parsedOptions = parsePaymentOptions(query);
  if (!parsedOptions.ok) return fail(parsedOptions.reason);

  return {
    ok: true,
    params: {
      id: id.trim(),
      chain,
      address: address.trim(),
      amount: amount.trim(),
      tokenContract,
      tokenDecimals,
      tokenSymbol: tokenSymbol === undefined ? undefined : cleanDisplayText(tokenSymbol, 12),
      label: cleanDisplayText(label, PAYMENT_LABEL_MAX_LENGTH),
      ...parsedOptions.options,
      expiresAtMs,
      createdAtMs: Date.now(),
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
  /** Raw smallest-unit integer as a decimal string. */
  amountBaseUnits: string;
  status: 'confirmed' | 'pending' | 'failed';
  confirmations: number | null;
  blockHeight: number | null;
  feeBaseUnits: string | null;
  explorerUrl: string | null;
  /** Unix epoch milliseconds, or null when unknown. */
  timestamp: number | null;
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
export function incomingTxMergeKey(tx: PaymentIncomingTx): string {
  return tx.hash === '' ? `|${tx.amountBaseUnits}|${tx.timestamp ?? ''}` : tx.hash;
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
  /** True when completion relied on the merchant's underpayment tolerance. */
  withinTolerance: boolean;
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
 * Derive the payment status from the incoming transfers to the fresh
 * address. Pure: the watcher supplies the transfers, this decides.
 *
 * Order matters: a full (or over-) payment wins over expiry
 * (post-expiry reconciliation — a late payment still counts); expiry
 * only forces `expired` while the page is underpaid. Failed transfers
 * move no funds and are excluded from the total.
 *
 * C-M07: `verdicts` carries the confirmation-policy verdict per
 * transfer hash (from `wallet/payment-confirmation.ts`). A verdict
 * rules when present and available: a transfer counts as confirmed
 * only when the pinned policy says so (BTC 6 confirmations; ETH
 * finalised + 12; Fuse/ETC confirmations-only 12/100 with canonical
 * hash, R20; TRX solidified; TON anchored and delivered — TON
 * caps at `included` from the single-transaction view, see
 * `wallet/payment-confirmation.ts`) — the adapter's
 * `status === 'confirmed'` alone never settles a payment once a
 * verdict exists. A verdict of `unavailable` (no chain view for the
 * chain, or a failed fetch) falls back to the adapter status, so the
 * page keeps working where the policy cannot be checked yet.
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
  verdicts?: ReadonlyMap<string, PaymentPolicyVerdict>,
): PaymentStatusResult {
  const expected = paymentExpectedBaseUnits(params);
  if (expected === null) throw new Error('Invalid payment amount.');
  const counted = incoming
    .filter((tx) => tx.status !== 'failed' && /^\d+$/.test(tx.amountBaseUnits))
    .filter((tx) => {
      // R10 (Lane B): a reverted transfer moved no funds — it is not
      // counted as received, the same way a failed transfer is not.
      // The hash guard keeps hash-less rows (Aptos has no chain view,
      // so no verdict) out of the verdict lookup.
      if (tx.hash === '') return true;
      return verdicts?.get(tx.hash)?.state !== 'reverted';
    })
    .slice()
    .sort((a, b) => {
      if (a.timestamp === null && b.timestamp === null) return 0;
      if (a.timestamp === null) return 1;
      if (b.timestamp === null) return -1;
      return a.timestamp - b.timestamp;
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
  const expired = params.expiresAtMs !== null && nowMs > params.expiresAtMs;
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
  const allConfirmed =
    paymentSet.length > 0 &&
    paymentSet.every((tx) => {
      const verdict = verdicts?.get(tx.hash);
      if (verdict !== undefined && verdict.state !== 'unavailable') {
        return verdict.settlementEligible;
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
  const paidLate =
    params.expiresAtMs !== null &&
    completingTx !== null &&
    completingTx.timestamp !== null &&
    completingTx.timestamp > params.expiresAtMs;
  const withinTolerance =
    toleranceBps > 0 &&
    compareBaseUnits(received, expected) < 0 &&
    compareBaseUnits(received, effectiveExpected) >= 0;
  return { status, receivedBaseUnits: received, expectedBaseUnits: expected, remainingBaseUnits: remaining, completingTx, countedTxs: counted, paidLate, withinTolerance };
}

// --- Merchant records (localStorage, payment details only) ---------------

/** localStorage record: the payment details, so the merchant can find a shared link again. Never a seed, xpub or key. */
export const PAYMENT_PAGE_RECORDS_KEY = 'bawa-payment-pages:v1';

/** Max stored pages; the oldest drops off. */
export const PAYMENT_PAGE_RECORDS_CAP = 20;

export interface PaymentPageRecord extends PaymentPageParams {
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
    if (typeof record.link !== 'string' || record.link.length > 4096) {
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
  return record.expiresAtMs !== null && nowMs > record.expiresAtMs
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
// unpayable options with a count, and the payer page says so.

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
  /** Creation time as Unix epoch milliseconds (record-keeping only). */
  createdAtMs: number;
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
    if (CHAINS[entry.chain].evmChainId !== null) {
      if (!isValidEvmPaymentAddress(stored, entry.chain)) {
        throw new Error('Invalid payment address.');
      }
    } else if (!isValidMultiPaymentAddress(stored, entry.chain, devnet)) {
      throw new Error('Invalid payment address.');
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

/** Decimals the price is denominated in: the pricing token's, else the pricing chain's native decimals. */
export function multiPriceDecimals(params: PaymentPageMultiParams): number {
  if (params.priceTokenContract !== undefined && params.priceTokenDecimals === undefined) {
    throw new Error(
      'A token price requires priceTokenDecimals — refusing to price it at the native decimals.',
    );
  }
  return params.priceTokenContract !== undefined
    ? (params.priceTokenDecimals as number)
    : CHAIN_DECIMALS[params.priceChain];
}

/** The price in base units, or null when the amount is invalid for these decimals. */
export function multiPriceBaseUnits(params: PaymentPageMultiParams): string | null {
  return decimalToBaseUnits(params.priceAmount, multiPriceDecimals(params));
}

/** Display symbol of the pricing token: the token's, else the pricing chain's native symbol. */
export function multiPriceSymbol(params: PaymentPageMultiParams): string {
  return params.priceTokenSymbol ?? chainConfig(params.priceChain).symbol;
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
  if (value === '') return false;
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
    if (params.priceTokenContract.trim() === '') {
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
      (params.priceTokenSymbol.trim() === '' || params.priceTokenSymbol.length > 12)
    ) {
      throw new Error('Invalid pricing token symbol.');
    }
  }
  const priceBase = multiPriceBaseUnits(params);
  if (priceBase === null || priceBase === '0') {
    throw new Error('Invalid payment price.');
  }
  if (
    params.label.trim() === '' ||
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
      const key = `${option.chain}:${option.tokenContract?.toLowerCase() ?? 'native'}`;
      if (seen.has(key)) throw new Error('A payment token is listed twice.');
      seen.add(key);
      if (option.tokenContract !== undefined) {
        if (option.tokenContract.trim() === '') throw new Error('Invalid payment token.');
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
          (option.tokenSymbol.trim() === '' || option.tokenSymbol.length > 12)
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
        throw new Error('Invalid payment address.');
      }
    } else if (!isValidMultiPaymentAddress(address, chain, devnet)) {
      throw new Error('Invalid payment address.');
    }
  }
}

/** One option encoded for the link: chain|symbol|contract|decimals (contract/decimals empty for a native coin). */
function encodeMultiOption(option: PaymentPageMultiOption): string {
  return [
    option.chain,
    option.tokenSymbol ?? '',
    option.tokenContract ?? '',
    option.tokenDecimals === undefined ? '' : String(option.tokenDecimals),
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
  if (contract === '') {
    return { chain, tokenSymbol: symbol === '' ? undefined : symbol };
  }
  if (dec === '' || dec.length > 15 || !/^\d+$/.test(dec)) return null;
  const tokenDecimals = Number(dec);
  if (!Number.isSafeInteger(tokenDecimals) || tokenDecimals < 0 || tokenDecimals > 36) {
    return null;
  }
  return {
    chain,
    tokenContract: contract,
    tokenDecimals,
    tokenSymbol: symbol === '' ? undefined : symbol,
  };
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
  query.set('price', params.priceAmount);
  query.set('pchain', params.priceChain);
  if (params.priceTokenContract !== undefined) {
    query.set('ptoken', params.priceTokenContract);
    query.set('pdec', String(params.priceTokenDecimals ?? multiPriceDecimals(params)));
    if (params.priceTokenSymbol !== undefined) query.set('psym', cleanDisplayText(params.priceTokenSymbol, 12));
  }
  if (params.mode === 'all') {
    query.set('all', '1');
    query.set('chains', params.chains.join(','));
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
  const priceChain = query.get('pchain');
  if (priceChain === null || !isSupportedChain(priceChain)) {
    return fail('This payment link names an unknown pricing network.');
  }
  const priceTokenContract = query.get('ptoken') ?? undefined;
  let priceTokenDecimals: number | undefined;
  let priceTokenSymbol: string | undefined;
  if (priceTokenContract !== undefined) {
    if (priceTokenContract.length > 512 || priceTokenContract.trim() === '') return fail('This payment link has an invalid pricing token.');
    const dec = query.get('pdec');
    if (dec === null || dec.length > 15 || !/^\d+$/.test(dec)) {
      return fail('This payment link is missing the pricing token decimals.');
    }
    priceTokenDecimals = Number(dec);
    if (!Number.isSafeInteger(priceTokenDecimals) || priceTokenDecimals < 0 || priceTokenDecimals > 36) {
      return fail('This payment link has invalid pricing token decimals.');
    }
    priceTokenSymbol = query.get('psym') ?? undefined;
    if (priceTokenSymbol !== undefined && (priceTokenSymbol.trim() === '' || priceTokenSymbol.length > 12)) {
      return fail('This payment link has an invalid pricing token symbol.');
    }
  }
  const priceDecimals = priceTokenContract !== undefined
    ? (priceTokenDecimals as number)
    : CHAIN_DECIMALS[priceChain];
  if (decimalToBaseUnits(priceAmount.trim(), priceDecimals) === null ||
      decimalToBaseUnits(priceAmount.trim(), priceDecimals) === '0') {
    return fail('This payment link has an invalid price.');
  }

  const all = query.get('all') === '1';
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
    for (const raw of rawOptions) {
      const option = decodeMultiOption(raw);
      if (option === null) return fail('This payment link has an invalid payment token.');
      decoded.push(option);
    }
    options = decoded;
    chains = [...new Set(decoded.map((option) => option.chain))];
  }

  // Addresses: one per chain the page uses — the chain's own key
  // (a_eth) first, then its group key (aevm). The stored key is the
  // one actually found, so a round-trip keeps the same shape.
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
  if (label === null || cleanDisplayText(label, PAYMENT_LABEL_MAX_LENGTH) === '' || label.length > PAYMENT_LABEL_MAX_LENGTH) {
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
  const parsedOptions = parsePaymentOptions(query);
  if (!parsedOptions.ok) return fail(parsedOptions.reason);

  return {
    ok: true,
    params: {
      id: id.trim(),
      label: cleanDisplayText(label, PAYMENT_LABEL_MAX_LENGTH),
      ...parsedOptions.options,
      expiresAtMs,
      createdAtMs: Date.now(),
      net,
      priceAmount: priceAmount.trim(),
      priceChain,
      priceTokenContract,
      priceTokenDecimals,
      priceTokenSymbol: priceTokenSymbol === undefined ? undefined : cleanDisplayText(priceTokenSymbol, 12),
      mode: all ? 'all' : 'specific',
      chains,
      options,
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
 * multi-token parser, anything else to the legacy parser. Legacy
 * links (already shared) keep working exactly as before.
 */
export function parsePaymentPageLinkKind(search: string): PaymentPageLinkKindResult {
  // Iter51: bound before the dispatch parse (the chosen
  // parser bounds again for direct callers).
  if (search.length > 65_536) return { ok: false, reason: 'This payment link is too long.' };
  const query = new URLSearchParams(search.startsWith('?') ? search : `?${search}`);
  if (query.get('mode') === 'multi') {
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
    const key = `${chain}:${tokenContract?.toLowerCase() ?? 'native'}`;
    if (seen.has(key)) return;
    seen.add(key);
    if (!isPayablePaymentChain(chain, devnet)) {
      skipped.push({ chain, tokenSymbol });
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
      skipped.push({ chain, tokenSymbol });
      return;
    }
    const address = addressForMultiOption(params, { chain });
    if (address === null) {
      skipped.push({ chain, tokenSymbol });
      return;
    }
    const known =
      tokenContract === undefined
        ? undefined
        : defaults.find(
            (candidate) =>
              candidate.chain === chain &&
              sameContract(chain, candidate.contract, tokenContract),
          );
    const decimals =
      tokenContract === undefined
        ? CHAIN_DECIMALS[chain]
        : (tokenDecimals ?? known?.decimals);
    if (decimals === undefined) {
      skipped.push({ chain, tokenSymbol });
      return;
    }
    const symbol = tokenSymbol ?? known?.symbol ?? chainConfig(chain).symbol;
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
  if (params.mode === 'all') {
    for (const chain of params.chains) {
      push(chain, undefined, undefined, undefined);
      for (const token of defaults) {
        if (token.chain === chain) push(chain, token.contract, token.decimals, token.symbol);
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
 * uses multiPriceBaseUnits for it (exact). Prices are fixed-point
 * at 1e8; all arithmetic is BigInt.
 */
export function convertPriceToBaseUnits(args: {
  priceAmount: string;
  priceDecimals: number;
  /** USD price per whole unit of the pricing token (quote form: decimal string). */
  priceUsdPerWhole: number | string;
  /** USD price per whole unit of the option token (quote form: decimal string). */
  optionUsdPerWhole: number | string;
  optionDecimals: number;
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
  const priceUsd = Number(args.priceUsdPerWhole);
  const optionUsd = Number(args.optionUsdPerWhole);
  if (!Number.isFinite(priceUsd) || priceUsd <= 0) return null;
  if (!Number.isFinite(optionUsd) || optionUsd <= 0) return null;
  const priceBase = decimalToBaseUnits(priceAmount, priceDecimals);
  if (priceBase === null || priceBase === '0') return null;
  const priceScaledNumber = Math.round(priceUsd * 100_000_000);
  const optionScaledNumber = Math.round(optionUsd * 100_000_000);
  if (!Number.isFinite(priceScaledNumber) || priceScaledNumber <= 0) return null;
  if (!Number.isFinite(optionScaledNumber) || optionScaledNumber <= 0) return null;
  const priceScaled = BigInt(priceScaledNumber);
  const optionScaled = BigInt(optionScaledNumber);
  const numerator =
    BigInt(priceBase) * priceScaled * 10n ** BigInt(optionDecimals);
  const denominator = optionScaled * 10n ** BigInt(priceDecimals);
  const out = numerator / denominator;
  return out <= 0n ? null : out.toString();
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

/** Human invoice number from the payment id: INV-XXXXXXXX. */
export function invoiceNumberFor(id: string): string {
  const compact = id.replace(/[^a-zA-Z0-9]/g, '').slice(0, 8).toUpperCase();
  return `INV-${compact === '' ? 'PAYMENT' : compact}`;
}

export interface PaymentInvoice {
  number: string;
  /** Iter27: a devnet invoice is marked everywhere it travels. */
  devnet: boolean;
  merchantName: string | null;
  label: string;
  reference: string | null;
  /** Exact amount due, e.g. "25 USDC". */
  amountDueText: string;
  /** Fiat equivalent when priced, e.g. "≈ $25.00"; null when unpriced. */
  fiatText: string | null;
  networkName: string | null;
  address: string | null;
  statusText: string;
  amountPaidText: string | null;
  amountRemainingText: string | null;
  createdText: string | null;
  paymentLink: string | null;
  txHash: string | null;
  explorerUrl: string | null;
}

export function paymentStatusText(status: PaymentStatus, paidLate = false): string {
  switch (status) {
    case 'pending':
      return 'Waiting for payment';
    case 'partial':
      return 'Partially paid';
    case 'settling':
      return 'Detected — confirming';
    case 'completed':
      return paidLate ? 'Paid (after expiry)' : 'Paid';
    case 'overpaid':
      return 'Paid (overpaid)';
    case 'expired':
      return 'Expired';
  }
}

export function buildPaymentInvoice(args: {
  id: string;
  label: string;
  reference?: string;
  merchantName?: string;
  amountDueText: string;
  fiatText?: string | null;
  networkName?: string | null;
  address?: string | null;
  status: PaymentStatus;
  devnet?: boolean;
  paidLate?: boolean;
  amountPaidText?: string | null;
  amountRemainingText?: string | null;
  createdAtMs?: number | null;
  paymentLink?: string | null;
  txHash?: string | null;
  explorerUrl?: string | null;
}): PaymentInvoice {
  return {
    number: invoiceNumberFor(args.id),
    devnet: args.devnet ?? false,
    // Iter52: invoice fields are plain text; a newline in a
    // label or reference must not forge Amount/Status lines.
    merchantName: args.merchantName === undefined ? null : cleanDisplayText(args.merchantName, PAYMENT_MERCHANT_NAME_MAX_LENGTH),
    label: cleanDisplayText(args.label, PAYMENT_LABEL_MAX_LENGTH),
    reference: args.reference === undefined ? null : cleanDisplayText(args.reference, PAYMENT_REFERENCE_MAX_LENGTH),
    amountDueText: args.amountDueText,
    fiatText: args.fiatText ?? null,
    networkName: args.networkName ?? null,
    address: args.address ?? null,
    statusText: paymentStatusText(args.status, args.paidLate ?? false),
    amountPaidText: args.amountPaidText ?? null,
    amountRemainingText: args.amountRemainingText ?? null,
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
    paymentLink: args.paymentLink ?? null,
    txHash: args.txHash ?? null,
    explorerUrl: args.explorerUrl ?? null,
  };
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
  lines.push(
    `Amount due: ${invoice.amountDueText}${invoice.fiatText !== null ? ` (${invoice.fiatText})` : ''}`,
  );
  if (invoice.amountPaidText !== null) lines.push(`Amount paid: ${invoice.amountPaidText}`);
  if (invoice.amountRemainingText !== null) {
    lines.push(`Amount remaining: ${invoice.amountRemainingText}`);
  }
  if (invoice.networkName !== null) lines.push(`Network: ${invoice.networkName}`);
  if (invoice.address !== null) lines.push(`Pay to: ${invoice.address}`);
  lines.push(`Status: ${invoice.statusText}`);
  if (invoice.txHash !== null) lines.push(`Transaction: ${invoice.txHash}`);
  if (invoice.explorerUrl !== null) lines.push(`Explorer: ${invoice.explorerUrl}`);
  if (invoice.paymentLink !== null) lines.push(`Payment page: ${invoice.paymentLink}`);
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
        out.label = joined.length <= PAYMENT_LABEL_MAX_LENGTH
          ? joined
          : `${names[0]} + ${names.length - 1} more`;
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
        const text = qty > 1 ? `${itemName} × ${qty}` : itemName;
        out.label = text.length <= PAYMENT_LABEL_MAX_LENGTH ? text : itemName.slice(0, PAYMENT_LABEL_MAX_LENGTH);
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
