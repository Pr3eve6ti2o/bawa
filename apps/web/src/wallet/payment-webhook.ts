// Payment webhook core — preview only, pure, no network.
//
// Design (owner-gated, not shipped): a merchant-self-hosted watch-only
// watcher holds an address list only — no seed, no xpub, no private
// key, and never the bwk_ API key (it identifies a phrase and
// authorises nothing; a server that could verify it would have to
// hold seed material). The watcher reuses derivePaymentStatus /
// assessPaymentTx verbatim so payer page and webhook can never
// disagree, and sends signed webhook HINTS: a signature proves the
// merchant's own server said it, not that the chain did. Receivers
// re-verify on-chain before fulfilling high-value orders.
//
// Effectively-once = deterministic event IDs (re-observing the same
// chain state regenerates the same ID) + transactional outbox with
// at-least-once POSTs + receiver dedupe on the event ID. True
// exactly-once over HTTP does not exist.
//
// This module is deliberately unreachable from the app entry: no
// screen imports it, so the shipped bundle is unaffected until the
// owner decides to build the server. No HTTP listener, no fetch
// sender, no timers, no persistence, no credential field here.
// Auto-sweep is rejected (custodial); collecting stays a local
// wallet action. payment.completed fires only on the same
// settlement-eligible state that shows green Paid — never before
// on-chain confirmation.

import { hmac } from '@noble/hashes/hmac.js';
import { sha256 } from '@noble/hashes/sha2.js';
import { bytesToHex, utf8ToBytes } from '@noble/hashes/utils.js';
import type { PaymentStatus, PaymentStatusResult } from './payment-pages';

/** One watched invoice: the payer-link fields plus merchant ref. */
export interface WatchRecord {
  paymentId: string;
  merchantRef: string;
  chain: string;
  address: string;
  tokenContract: string | null;
  /** Base units, integer string — never a float. */
  expectedBaseUnits: string;
  /** Link creation time (iat); null = legacy unknown-age watch. */
  createdAtMs: number | null;
  webhookUrl: string;
}

const INTEGER_STRING = /^(0|[1-9][0-9]*)$/;
// Extended keys must never reach a watcher: address list only.
// Public AND private forms (xpub/xprv family, SLIP-132 variants).
const XPUB_LIKE =
  /^(xpub|ypub|zpub|tpub|upub|vpub|xprv|yprv|zprv|tprv|uprv|vprv|Ltub|Mtub|dgub)[1-9A-HJ-NP-Za-km-z]{50,}$/;

function looksLikeSecretMaterial(value: string): boolean {
  if (value.includes('bwk_')) return true;
  if (value.includes('-----BEGIN')) return true;
  if (XPUB_LIKE.test(value.trim())) return true;
  // A recovery phrase is 12+ lowercase words; no watch field is.
  const words = value.trim().split(/\s+/);
  return words.length >= 12 && words.every((w) => /^[a-z]+$/.test(w));
}

/** Loopback/private/link-local/local-name hosts a sender must refuse. */
function isPrivateOrLocalHost(hostname: string): boolean {
  const host = hostname.toLowerCase().replace(/^\[|\]$/g, '');
  if (
    host === 'localhost' ||
    host.endsWith('.localhost') ||
    host.endsWith('.local') ||
    host.endsWith('.internal')
  ) {
    return true;
  }
  const v4 = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(host);
  if (v4 !== null) {
    const [a, b] = [Number(v4[1]), Number(v4[2])];
    return (
      a === 0 ||
      a === 10 ||
      a === 127 ||
      (a === 169 && b === 254) ||
      (a === 172 && b >= 16 && b <= 31) ||
      (a === 192 && b === 168) ||
      a >= 224
    );
  }
  if (!host.includes(':')) return false;
  return (
    host === '::1' ||
    host.startsWith('fe80:') ||
    host.startsWith('fc') ||
    host.startsWith('fd')
  );
}

/**
 * Validate a watch record. Returns a list of problems (empty = ok).
 * Rejects bwk_-shaped, xpub-shaped and phrase-shaped values in every
 * field so a secret can never land in watcher logs or storage by
 * accident, non-https webhook URLs, and non-integer amounts.
 */
export function validateWatchRecord(watch: WatchRecord): string[] {
  const problems: string[] = [];
  const fields: Array<[string, string]> = [
    ['paymentId', watch.paymentId],
    ['merchantRef', watch.merchantRef],
    ['chain', watch.chain],
    ['address', watch.address],
    ['expectedBaseUnits', watch.expectedBaseUnits],
    ['webhookUrl', watch.webhookUrl],
  ];
  if (watch.tokenContract !== null) {
    fields.push(['tokenContract', watch.tokenContract]);
  }
  for (const [name, value] of fields) {
    if (value.trim() === '') problems.push(`${name} is empty`);
    else if (looksLikeSecretMaterial(value)) {
      problems.push(`${name} looks like secret material and is refused`);
    }
  }
  if (!INTEGER_STRING.test(watch.expectedBaseUnits)) {
    problems.push('expectedBaseUnits must be an integer string (base units)');
  } else if (BigInt(watch.expectedBaseUnits) === 0n) {
    problems.push('expectedBaseUnits must be greater than zero');
  }
  let url: URL | null = null;
  try {
    url = new URL(watch.webhookUrl);
  } catch {
    problems.push('webhookUrl is not a URL');
  }
  if (url !== null && url.protocol !== 'https:') {
    problems.push('webhookUrl must be https');
  }
  if (url !== null) {
    // A future sender POSTs to this URL from the merchant's own
    // server: embedded credentials would leak into logs, a
    // fragment is never sent, and a private/loopback host turns
    // the watcher into an SSRF probe of its own network.
    if (url.username !== '' || url.password !== '') {
      problems.push('webhookUrl must not contain credentials');
    }
    if (url.hash !== '') {
      problems.push('webhookUrl must not contain a fragment');
    }
    if (isPrivateOrLocalHost(url.hostname)) {
      problems.push('webhookUrl host must be a public host');
    }
  }
  if (
    watch.createdAtMs !== null &&
    (!Number.isFinite(watch.createdAtMs) || watch.createdAtMs < 0)
  ) {
    problems.push('createdAtMs must be a non-negative timestamp or null');
  }
  return problems;
}

export type WebhookEventType =
  | 'payment.seen'
  | 'payment.partial'
  | 'payment.completed'
  | 'payment.overpaid'
  | 'payment.expired'
  | 'payment.reorged';

export interface WebhookEvent {
  id: string;
  type: WebhookEventType;
  paymentId: string;
  merchantRef: string;
  chain: string;
  address: string;
  tokenContract: string | null;
  expectedBaseUnits: string;
  receivedBaseUnits: string;
  remainingBaseUnits: string;
  completingTxHash: string | null;
  /** False for legacy unknown-age watches: never auto-fulfil. */
  ageKnown: boolean;
  paidLate: boolean;
  /** Hints, not truth: re-verify on-chain before fulfilling. */
  verifyOnChain: true;
}

function safeBigInt(value: string): bigint {
  try {
    return BigInt(value);
  } catch {
    return 0n;
  }
}

function stateVersion(result: PaymentStatusResult): string {
  const counted = result.countedTxs
    .map((tx) => `${tx.hash ?? ''}:${tx.transferId ?? ''}:${tx.amountBaseUnits}`)
    .sort()
    .join(',');
  return `${result.status}|${result.receivedBaseUnits}|${counted}`;
}

/** Deterministic: same chain state re-observed => same ID. */
export function eventIdFor(
  merchantId: string,
  watch: WatchRecord,
  type: WebhookEventType,
  result: PaymentStatusResult,
): string {
  // Length-prefixed fields: a '|' inside an ID can never make two
  // different (merchant, payment, type, state) tuples collide.
  const fields = [merchantId, watch.paymentId, type, stateVersion(result)];
  const digest = sha256(
    utf8ToBytes(fields.map((f) => `${f.length}:${f}`).join('|')),
  );
  return `evt_${bytesToHex(digest).slice(0, 32)}`;
}

const STATUS_EVENT: Partial<Record<PaymentStatus, WebhookEventType>> = {
  settling: 'payment.seen',
  partial: 'payment.partial',
  completed: 'payment.completed',
  overpaid: 'payment.overpaid',
  expired: 'payment.expired',
};

/**
 * Pure transition -> events. Identical re-observation emits nothing.
 * A previously counted transfer losing settlement (received total
 * drops after partial/completed/overpaid) emits payment.reorged so
 * fulfilment can be reversed or was delayed until settlement.
 */
export function deriveWebhookEvents(
  merchantId: string,
  watch: WatchRecord,
  prev: PaymentStatusResult | null,
  next: PaymentStatusResult,
): WebhookEvent[] {
  if (prev !== null && stateVersion(prev) === stateVersion(next)) return [];
  const events: WebhookEvent[] = [];
  const make = (type: WebhookEventType): WebhookEvent => ({
    id: eventIdFor(merchantId, watch, type, next),
    type,
    paymentId: watch.paymentId,
    merchantRef: watch.merchantRef,
    chain: watch.chain,
    address: watch.address,
    tokenContract: watch.tokenContract,
    expectedBaseUnits: next.expectedBaseUnits,
    receivedBaseUnits: next.receivedBaseUnits,
    remainingBaseUnits: next.remainingBaseUnits,
    completingTxHash: next.completingTx?.hash ?? null,
    ageKnown: watch.createdAtMs !== null,
    paidLate: next.paidLate,
    verifyOnChain: true,
  });
  if (
    prev !== null &&
    safeBigInt(next.receivedBaseUnits) <
      safeBigInt(prev.receivedBaseUnits) &&
    (prev.status === 'partial' ||
      prev.status === 'completed' ||
      prev.status === 'overpaid' ||
      prev.status === 'settling')
  ) {
    events.push(make('payment.reorged'));
  }
  const type = STATUS_EVENT[next.status];
  if (type !== undefined && (prev === null || prev.status !== next.status || type === 'payment.partial')) {
    events.push(make(type));
  }
  return events;
}

/** Canonical JSON: sorted keys, so signing is byte-stable. */
export function canonicalEventBody(event: WebhookEvent): string {
  const sorted = Object.fromEntries(
    Object.entries(event).sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0)),
  );
  return JSON.stringify(sorted);
}

/**
 * Stripe-shaped signing with a server-generated per-endpoint secret
 * (never derived from the phrase, never bwk_):
 * header `t=<unix>,v1=<hex HMAC-SHA256(secret, t + "." + rawBody)>`.
 */
export function signWebhook(
  secret: string,
  timestampSeconds: number,
  rawBody: string,
): string {
  if (secret === '') {
    throw new Error('Webhook secret must not be empty.');
  }
  if (!Number.isInteger(timestampSeconds) || timestampSeconds < 0) {
    throw new Error('Webhook timestamp must be a non-negative integer.');
  }
  const mac = hmac(
    sha256,
    utf8ToBytes(secret),
    utf8ToBytes(`${timestampSeconds}.${rawBody}`),
  );
  return `t=${timestampSeconds},v1=${bytesToHex(mac)}`;
}

function constantTimeEqual(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i += 1) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

/** Verify signature + 5-minute replay window. */
export function verifyWebhook(
  secret: string,
  header: string,
  rawBody: string,
  nowSeconds: number,
  toleranceSeconds = 300,
): boolean {
  if (secret === '') return false;
  if (!Number.isFinite(toleranceSeconds) || toleranceSeconds < 0) {
    return false;
  }
  const match = /^t=([0-9]+),v1=([0-9a-f]{64})$/.exec(header.trim());
  if (match === null) return false;
  const timestamp = Number(match[1]);
  if (Math.abs(nowSeconds - timestamp) > toleranceSeconds) return false;
  const expected = signWebhook(secret, timestamp, rawBody);
  return constantTimeEqual(expected, `t=${timestamp},v1=${match[2]}`);
}

// --- Outbox reducer (pure; delays are data, never slept here) ---

export interface OutboxEntry {
  eventId: string;
  attempts: number;
  state: 'pending' | 'acked' | 'dead';
  nextDelaySeconds: number;
}

export const OUTBOX_MAX_ATTEMPTS = 8;

/** Exponential backoff schedule in seconds, capped at 1 hour. */
export function outboxDelaySeconds(attempt: number): number {
  const n = Number.isFinite(attempt) ? Math.max(1, Math.floor(attempt)) : 1;
  return Math.min(3600, 30 * 2 ** (n - 1));
}

export function outboxEnqueue(
  entries: OutboxEntry[],
  eventId: string,
): OutboxEntry[] {
  if (entries.some((e) => e.eventId === eventId)) return entries;
  return [
    ...entries,
    { eventId, attempts: 0, state: 'pending', nextDelaySeconds: 0 },
  ];
}

export function outboxAttempt(
  entries: OutboxEntry[],
  eventId: string,
  delivered: boolean,
): OutboxEntry[] {
  return entries.map((entry) => {
    if (entry.eventId !== eventId || entry.state !== 'pending') return entry;
    if (delivered) return { ...entry, state: 'acked', nextDelaySeconds: 0 };
    const attempts = entry.attempts + 1;
    if (attempts >= OUTBOX_MAX_ATTEMPTS) {
      return { ...entry, attempts, state: 'dead', nextDelaySeconds: 0 };
    }
    return {
      ...entry,
      attempts,
      nextDelaySeconds: outboxDelaySeconds(attempts),
    };
  });
}

/**
 * Receiver dedupe contract: claim the event ID atomically in the
 * receiver's store (unique constraint); fulfil only on first claim.
 * At-least-once delivery + this = effectively-once fulfilment.
 */
export interface EventIdStore {
  /** Returns true if newly claimed, false if already processed. */
  claim(eventId: string): boolean;
}

export function claimEventId(store: EventIdStore, eventId: string): boolean {
  return store.claim(eventId);
}
