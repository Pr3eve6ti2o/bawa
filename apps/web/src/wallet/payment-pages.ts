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
import { CHAIN_DECIMALS, decimalToBaseUnits, formatNativeAmount } from './chain-amount-format';
import { detectAddressFormat } from './address-detection';
import { appBasePath } from './payment-links';
import type { PaymentPolicyVerdict } from './payment-confirmation';

/** One payment page, as encoded in its shareable link. */
export interface PaymentPageParams {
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
  /** Expiry as Unix epoch milliseconds. */
  expiresAtMs: number;
  /** Creation time as Unix epoch milliseconds (record-keeping only). */
  createdAtMs: number;
}

export type PaymentPageLinkResult =
  | { ok: true; params: PaymentPageParams }
  | { ok: false; reason: string };

/** Expiry choices the merchant picks from; default 30 minutes. */
export const PAYMENT_EXPIRY_OPTIONS = [
  { minutes: 15, label: '15 minutes' },
  { minutes: 30, label: '30 minutes' },
  { minutes: 60, label: '1 hour' },
  { minutes: 1440, label: '24 hours' },
] as const;

export const DEFAULT_PAYMENT_EXPIRY_MINUTES = 30;

/** Payer-page watcher: poll the fresh address this often… */
export const PAYMENT_POLL_INTERVAL_MS = 3_000;
/** …for at most this long per auto-check run, then pause and offer "Check again" (OKX a2a pattern). */
export const PAYMENT_POLL_BUDGET_MS = 60_000;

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
    throw new Error('Invalid payment address.');
  }
  if (format.kind === 'chain' && format.chain !== params.chain) {
    throw new Error('Payment address is for the wrong network.');
  }
  if (format.kind === 'evm' && CHAINS[params.chain].evmChainId === null) {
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
    !Number.isSafeInteger(params.expiresAtMs) ||
    params.expiresAtMs <= 0
  ) {
    throw new Error('Invalid payment expiry.');
  }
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
    if (params.tokenSymbol !== undefined) query.set('sym', params.tokenSymbol);
  }
  query.set('label', params.label);
  query.set('exp', String(Math.floor(params.expiresAtMs / 1000)));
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
  const query = new URLSearchParams(search.startsWith('?') ? search : `?${search}`);

  const chain = query.get('chain');
  if (chain === null || !isSupportedChain(chain)) {
    return fail('This payment link names an unknown network.');
  }
  const address = query.get('to');
  if (address === null || address.trim() === '') {
    return fail('This payment link has no payment address.');
  }
  const format = detectAddressFormat(address.trim());
  if (format === null || format.kind === 'secret') {
    return fail('This payment link has an invalid payment address.');
  }
  if (format.kind === 'chain' && format.chain !== chain) {
    return fail(
      `This payment link is for ${chainConfig(chain).displayName}, but its address is a ${format.label} address.`,
    );
  }
  if (format.kind === 'evm' && CHAINS[chain].evmChainId === null) {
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
    if (tokenContract.trim() === '') return fail('This payment link has an invalid token.');
    const dec = query.get('dec');
    if (dec === null || !/^\d+$/.test(dec)) {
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
    label.trim() === '' ||
    label.length > PAYMENT_LABEL_MAX_LENGTH
  ) {
    return fail('This payment link has no label.');
  }
  const exp = query.get('exp');
  if (exp === null || !/^\d+$/.test(exp)) {
    return fail('This payment link has no expiry.');
  }
  const expiresAtMs = Number(exp) * 1000;
  if (!Number.isSafeInteger(expiresAtMs) || expiresAtMs <= 0) {
    return fail('This payment link has an invalid expiry.');
  }
  const id = query.get('id');
  if (id === null || id.trim() === '' || id.length > 128) {
    return fail('This payment link has no payment id.');
  }

  return {
    ok: true,
    params: {
      id: id.trim(),
      chain,
      address: address.trim(),
      amount: amount.trim(),
      tokenContract,
      tokenDecimals,
      tokenSymbol,
      label,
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
}

function addBaseUnits(a: string, b: string): string {
  return (BigInt(a) + BigInt(b)).toString();
}

function compareBaseUnits(a: string, b: string): number {
  const diff = BigInt(a) - BigInt(b);
  return diff < 0n ? -1 : diff > 0n ? 1 : 0;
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
 * finalised + 12; TRX solidified; TON anchored and delivered — TON
 * caps at `included` from the single-transaction view, see
 * `wallet/payment-confirmation.ts`) — the adapter's
 * `status === 'confirmed'` alone never settles a payment once a
 * verdict exists. A verdict of `unavailable` (no chain view for the
 * chain, or a failed fetch) falls back to the adapter status, so the
 * page keeps working where the policy cannot be checked yet.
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
    .slice()
    .sort((a, b) => {
      if (a.timestamp === null && b.timestamp === null) return 0;
      if (a.timestamp === null) return 1;
      if (b.timestamp === null) return -1;
      return a.timestamp - b.timestamp;
    });
  let received = '0';
  let completingTx: PaymentIncomingTx | null = null;
  for (const tx of counted) {
    received = addBaseUnits(received, tx.amountBaseUnits);
    if (completingTx === null && compareBaseUnits(received, expected) >= 0) {
      completingTx = tx;
    }
  }
  const remaining =
    compareBaseUnits(received, expected) >= 0
      ? '0'
      : (BigInt(expected) - BigInt(received)).toString();
  const expired = nowMs > params.expiresAtMs;
  // C-M05: `overpaid` is a success state, so — like `completed` — it
  // is shown only once every counted transfer is confirmed on-chain.
  // An overpayment that is still unconfirmed is `settling`, never a
  // success state before confirmation (see the module header).
  // C-M07: a policy verdict, when present and available, replaces
  // the adapter status as the confirmation test for that transfer.
  const allConfirmed =
    counted.length > 0 &&
    counted.every((tx) => {
      const verdict = verdicts?.get(tx.hash);
      if (verdict !== undefined && verdict.state !== 'unavailable') {
        return verdict.settlementEligible;
      }
      return tx.status === 'confirmed';
    });
  let status: PaymentStatus;
  if (compareBaseUnits(received, expected) > 0) {
    status = allConfirmed ? 'overpaid' : 'settling';
  } else if (compareBaseUnits(received, expected) === 0) {
    status = allConfirmed ? 'completed' : 'settling';
  } else if (received !== '0') {
    status = expired ? 'expired' : 'partial';
  } else {
    status = expired ? 'expired' : 'pending';
  }
  return { status, receivedBaseUnits: received, expectedBaseUnits: expected, remainingBaseUnits: remaining, completingTx, countedTxs: counted };
}

// --- Merchant records (localStorage, payment details only) ---------------

/** localStorage record: the payment details, so the merchant can find a shared link again. Never a seed, xpub or key. */
export const PAYMENT_PAGE_RECORDS_KEY = 'bawa-payment-pages:v1';

/** Max stored pages; the oldest drops off. */
export const PAYMENT_PAGE_RECORDS_CAP = 20;

export interface PaymentPageRecord extends PaymentPageParams {
  /** Last 4 chars of the phrase's API key at creation, for the merchant's own records. Null when the key was unavailable. */
  keyLast4: string | null;
}

// In-memory fallback when localStorage is unavailable (private mode):
// the list still works for the session, it just does not persist.
let memoryRecords: PaymentPageRecord[] = [];

function readAllRecords(): PaymentPageRecord[] {
  let stored: PaymentPageRecord[] = [];
  try {
    const raw = globalThis.localStorage?.getItem(PAYMENT_PAGE_RECORDS_KEY);
    if (raw !== null && raw !== undefined) {
      const parsed: unknown = JSON.parse(raw);
      if (Array.isArray(parsed)) stored = parsed.filter(isPaymentPageRecord);
    }
  } catch {
    // Storage unreadable — the session copy below is all there is.
  }
  // Session entries win over stored ones by id (they are the newer
  // copy when a write failed part-way), newest first.
  const byId = new Map<string, PaymentPageRecord>();
  for (const record of stored) byId.set(record.id, record);
  for (const record of memoryRecords) byId.set(record.id, record);
  return [...byId.values()].sort((a, b) => b.createdAtMs - a.createdAtMs);
}

function isPaymentPageRecord(value: unknown): value is PaymentPageRecord {
  if (value === null || typeof value !== 'object') return false;
  const record = value as Partial<PaymentPageRecord>;
  return (
    typeof record.id === 'string' &&
    typeof record.chain === 'string' &&
    typeof record.address === 'string' &&
    typeof record.amount === 'string' &&
    typeof record.label === 'string' &&
    typeof record.expiresAtMs === 'number' &&
    typeof record.createdAtMs === 'number'
  );
}

function writeAllRecords(records: PaymentPageRecord[]): void {
  const capped = records.slice(0, PAYMENT_PAGE_RECORDS_CAP);
  try {
    globalThis.localStorage?.setItem(PAYMENT_PAGE_RECORDS_KEY, JSON.stringify(capped));
  } catch {
    // Storage unavailable — keep the session copy only.
    memoryRecords = capped;
  }
}

/** Most recent first. */
export function readPaymentPageRecords(): PaymentPageRecord[] {
  return readAllRecords();
}

/** Store a created page (newest first, capped). */
export function savePaymentPageRecord(record: PaymentPageRecord): void {
  const records = readAllRecords().filter((entry) => entry.id !== record.id);
  records.unshift(record);
  writeAllRecords(records);
}

/** 'active' until the expiry passes, then 'expired' — the merchant list's only live state (full payment status lives on the payer page). */
export function paymentPageExpiryState(
  record: PaymentPageRecord,
  nowMs: number,
): 'active' | 'expired' {
  return nowMs > record.expiresAtMs ? 'expired' : 'active';
}
