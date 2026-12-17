// adapters/ton.ts — TON chain adapter (balances + history).
//
// createTonAdapter serves TON balances and history over TonCenter
// (toncenter.com/api/v2/jsonRPC); base64ToHex converts the base64
// hashes the API returns. Mainnet broadcast always throws (non-EVM
// broadcast is disabled) — the STON.fi swap corridor broadcasts its
// signed BoC directly to TonCenter instead (see ../stonfi-signing.ts).

import {
  createDisabledBroadcast,
  DEFAULT_TON_WALLET_VERSION,
  assertTonWalletVersion,
  endpointHost,
  httpFetchTransport,
  messageOf,
  resolveEndpoints,
  toAdapterError,
  type AdapterBalance,
  type AdapterResult,
  type AdapterTx,
  type BroadcastResult,
  type ChainAdapter,
  type EndpointList,
  type FeeEstimate,
  type FetchTransport,
  type TonWalletVersion,
  type TxInput,
} from './types';
import { isRecord } from '../guards';
import { BawaError, WalletErrorCodes } from '../errors';
import { withRetry } from '../retry';
import { bytesToBase64Url, crc16Xmodem } from '../../engine/address-codecs';
import { DEFAULT_TOKENS } from '../tokens';

const NETWORK_ID = 'ton:-239';
const BASE_URL = 'https://toncenter.com/api/v2/jsonRPC';

/**
 * Masterchain genesis (`init` block) of the network the adapter talks
 * to — the network pin for the identity check (L-36). TonCenter's
 * getMasterchainInfo answers on ANY network, so a well-formed seqno
 * alone proves only that the endpoint answers, not that it is mainnet:
 * a testnet URL would pass it. The `init` block is the network's
 * genesis state, constant per network — mainnet's and testnet's differ.
 * Both pins were read live from toncenter.com and
 * testnet.toncenter.com on 2026-12-02 (getMasterchainInfo, the same
 * call the adapter makes); re-pin them only from a fresh live read if
 * a network ever re-genesis.
 */
const TON_MAINNET_INIT = {
  rootHash: 'F6OpKZKqvqeFp6CQmFomXNMfMj2EnaUSOXN+Mh+wVWk=',
  fileHash: 'XplPz01CXAps5qeSWUtxcyBfdAo5zVb1N979KLSKD24=',
};
const TON_TESTNET_INIT = {
  rootHash: 'gj+B8wb/AmlPk1z1AhVI484rhrUpgSr2oSFIh56VoSg=',
  fileHash: 'Z+IKwYS54DmmJmesw/nAD5DzWadnOCMzee+kdgSYDOg=',
};
// TonAPI is a different API shape (REST, not TonCenter JSON-RPC):
// balance-only fallback, verified live 2026-11-23 —
// /v2/accounts/{address} returns { balance: "<nanotons>" } keyless,
// and /v2/blockchain/masterchain-head returns { seqno } for identity.
// Mainnet only: the devnet adapter never falls back to mainnet TonAPI.
const TONAPI_BASE_URL = 'https://tonapi.io';
const TONAPI_SOURCE = 'tonapi';
const DECIMALS = 9;

interface TonAdapterOverrides {
  baseUrl?: string;
  /**
   * Ordered TonCenter-compatible base URLs, or a resolver re-read on
   * every call (the RPC manager). Defaults to [baseUrl].
   */
  baseUrls?: EndpointList;
  /** TonAPI base URL (balance fallback). */
  tonApiBaseUrl?: string;
  /**
   * Devnet overrides (temporary devnet mode): the network id, the
   * explorer base, whether testnet address forms are accepted, and
   * the devnet broadcast. Unset, the adapter is the mainnet adapter
   * exactly as before.
   */
  networkId?: string;
  explorerBaseUrl?: string;
  acceptTestnetAddresses?: boolean;
  broadcast?: (signedTx: unknown) => Promise<BroadcastResult>;
  retryDelaysMs?: number[];
  /**
   * Minimum gap (ms) between the start of one TonCenter request and the
   * start of the next. Default 1100 (TonCenter's keyless tier allows
   * ~1 req/s). Tests may pass a smaller gap; production must not.
   */
  minCallGapMs?: number;
  /**
   * Injectable transport (item 2). Defaults to the single-attempt HTTP
   * transport; tests inject a fake instead of stubbing the global fetch.
   */
  transport?: FetchTransport;
  /**
   * Wallet contract version (item 4, adapter half). Defaults to V4R2, the
   * version `send.ts` pins today. Unknown versions throw at construction.
   */
  version?: TonWalletVersion;
}

const sleep = (delayMs: number): Promise<void> =>
  new Promise<void>((resolve) => {
    setTimeout(resolve, delayMs);
  });


function isTonAddress(address: string, acceptTestnet = false): boolean {
  if (address.length !== 48) return false;
  // Devnet mode accepts testnet-flagged forms ONLY (kQ bounceable, 0Q
  // non-bounceable); mainnet mode accepts EQ/UQ only. A mainnet address
  // on the devnet adapter is an isolation error, not a lookup.
  if (acceptTestnet) {
    return address.startsWith('kQ') || address.startsWith('0Q');
  }
  return address.startsWith('EQ') || address.startsWith('UQ');
}

/**
 * TON RPC schema validators (item 3). Hand-written, no zod: this is the
 * only call site needing them, and a dependency for three small shapes
 * would be heavier than the validators themselves (recorded lane decision:
 * no new dependency; review the reasoning in the P1 lane report). Each
 * validator throws BawaError PROVIDER_INVALID_RESPONSE; call sites convert
 * that into an AdapterResult error — adapter methods never throw.
 */
function invalidTonResponse(operation: string): BawaError {
  return new BawaError(WalletErrorCodes.PROVIDER_INVALID_RESPONSE, {
    operation,
  });
}

function parseTonBalance(value: unknown): string {
  if (typeof value !== 'string' || !/^\d+$/.test(value)) {
    throw invalidTonResponse('ton.getBalance');
  }
  return value;
}

/**
 * Validates a getMasterchainInfo response: a well-formed `last.seqno`,
 * AND the `init` block matching the expected network's genesis state
 * (L-36). The seqno alone proves only that the endpoint answers — the
 * init pin is what proves it is the expected network. The init block
 * is workchain -1, shard '0', seqno 0, with the network's constant
 * root and file hashes.
 */
function parseTonMasterchainSeqno(
  value: unknown,
  expectedInit: { rootHash: string; fileHash: string },
): number {
  const last = isRecord(value) ? value['last'] : undefined;
  const seqno = isRecord(last) ? last['seqno'] : undefined;
  if (
    typeof seqno !== 'number' ||
    !Number.isSafeInteger(seqno) ||
    seqno < 0
  ) {
    throw invalidTonResponse('ton.identity');
  }
  const init = isRecord(value) ? value['init'] : undefined;
  if (
    !isRecord(init) ||
    init['workchain'] !== -1 ||
    init['shard'] !== '0' ||
    init['seqno'] !== 0 ||
    init['root_hash'] !== expectedInit.rootHash ||
    init['file_hash'] !== expectedInit.fileHash
  ) {
    throw invalidTonResponse('ton.identity');
  }
  return seqno;
}

function parseTonTxList(value: unknown): unknown[] {
  if (!Array.isArray(value)) {
    throw invalidTonResponse('ton.getHistory');
  }
  return value;
}

/**
 * Parses a `runGetMethod seqno` stack (`[['num', '0x…']]`). Seqno 0 is a
 * valid seqno (a fresh wallet has seqno 0): it must parse to 0, never be
 * treated as missing — the ton 16.3.0 seqno-0 `validUntil` regression test
 * pins this.
 *
 * The run's `exit_code` must be 0: TonCenter answers ok:true even when
 * the get-method failed, and the stack on a failed run is garbage. Live
 * devnet finding (Lane D, 2026-11-22): on an uninitialized wallet the
 * run returns exit_code -13 with stack 0x14c97; reading that stack as a
 * seqno signed a message with seqno 85143 and the network rejected it.
 * A missing exit_code is tolerated (older fixtures / responses), but a
 * present non-zero one is always a failure.
 */
function parseTonSeqno(value: unknown): number {
  const exitCode = isRecord(value) ? value['exit_code'] : undefined;
  if (typeof exitCode === 'number' && exitCode !== 0) {
    throw invalidTonResponse('ton.getTxInputs');
  }
  const stack = isRecord(value) ? value['stack'] : undefined;
  const first = Array.isArray(stack) ? stack[0] : undefined;
  const hex =
    Array.isArray(first) && typeof first[1] === 'string' ? first[1] : undefined;
  if (hex === undefined || !/^0x[0-9a-fA-F]+$/.test(hex)) {
    throw invalidTonResponse('ton.getTxInputs');
  }
  const seqno = Number.parseInt(hex, 16);
  if (!Number.isSafeInteger(seqno) || seqno < 0) {
    throw invalidTonResponse('ton.getTxInputs');
  }
  return seqno;
}

/** Parses a `getAddressInformation` account state (`uninitialized` | `active` | `frozen`). */
function parseTonAccountState(value: unknown): string {
  const state = isRecord(value) ? value['state'] : undefined;
  if (typeof state !== 'string' || state.length === 0) {
    throw invalidTonResponse('ton.getTxInputs');
  }
  return state;
}

/** Base64 (TonCenter tx hashes) to lowercase hex, without Buffer. */
export function base64ToHex(base64: string): string {
  const binary = atob(base64);
  let hex = '';
  for (let i = 0; i < binary.length; i++) {
    hex += binary.charCodeAt(i).toString(16).padStart(2, '0');
  }
  return hex;
}

// --- Jetton history (Lane B V3) ---------------------------------------
// A Jetton transfer moves token, not TON: the attached TON is only the
// gas / forwarding amount. TonCenter's getTransactions carries the
// message bodies, so the legs are parsed here — no @ton/core (it is a
// devDependency only) and no new dependency: a hand-rolled bit reader
// over the message cell's raw bytes.

/** Jetton transfer op (TEP-74): op + query_id + amount + destination + ... */
const JETTON_TRANSFER_OP = 0x0f8a7ea5;
/** Jetton transfer-notification op: op + query_id + amount + sender + ... */
const JETTON_NOTIFICATION_OP = 0x7362d09c;

/** A user-friendly TON address, decoded: workchain + 32-byte hash. */
function decodeTonFriendlyAddress(
  address: string,
): { workchain: number; hash: Uint8Array } | null {
  if (address.length !== 48) return null;
  const normalized = address.replace(/-/g, '+').replace(/_/g, '/');
  const padded = normalized + '='.repeat((4 - (normalized.length % 4)) % 4);
  let binary: string;
  try {
    binary = atob(padded);
  } catch {
    return null;
  }
  if (binary.length !== 36) return null;
  const bytes = new Uint8Array(36);
  for (let i = 0; i < 36; i += 1) bytes[i] = binary.charCodeAt(i);
  // CRC16-XMODEM over the first 34 bytes, stored big-endian.
  const stored = ((bytes[34] ?? 0) << 8) | (bytes[35] ?? 0);
  if (crc16Xmodem(bytes.slice(0, 34)) !== stored) return null;
  const workchainByte = bytes[1] ?? 0;
  const workchain = workchainByte >= 128 ? workchainByte - 256 : workchainByte;
  return { workchain, hash: bytes.slice(2, 34) };
}

/** Friendly TON address to raw `workchain:hex` form, or null when malformed. */
function tonAddressToRaw(address: string): string | null {
  const decoded = decodeTonFriendlyAddress(address);
  if (decoded === null) return null;
  const hex = [...decoded.hash]
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
  return `${decoded.workchain}:${hex}`;
}

/**
 * Two TON address spellings name the same account when their raw
 * `workchain:hex` forms match (L-36). A friendly address has two
 * spellings — EQ (bounceable, flag 0x11) and UQ (non-bounceable, flag
 * 0x51) — for one account, so an exact string compare misses a
 * self-transfer whose counterparty arrives in the other spelling.
 * Spellings that do not decode as friendly fall back to exact string
 * equality (a raw `workchain:hex` spelling equals itself).
 */
function sameTonAddress(a: string, b: string): boolean {
  if (a === b) return true;
  const rawA = tonAddressToRaw(a);
  const rawB = tonAddressToRaw(b);
  return rawA !== null && rawB !== null && rawA === rawB;
}

/** Raw workchain + hash to a bounceable user-friendly address. */
function formatTonFriendlyAddress(
  workchain: number,
  hash: Uint8Array,
  testnet: boolean,
): string {
  const bytes = new Uint8Array(36);
  bytes[0] = testnet ? 0x91 : 0x11;
  bytes[1] = workchain & 0xff;
  bytes.set(hash, 2);
  const crc = crc16Xmodem(bytes.slice(0, 34));
  bytes[34] = (crc >> 8) & 0xff;
  bytes[35] = crc & 0xff;
  return bytesToBase64Url(bytes);
}

/** Read `count` bits (MSB first) starting at bit `start`. Null when the bytes run out. */
function readTonBits(
  bytes: Uint8Array,
  start: number,
  count: number,
): { value: bigint; next: number } | null {
  if (count < 0 || start < 0 || start + count > bytes.length * 8) return null;
  let value = 0n;
  for (let i = 0; i < count; i += 1) {
    const bitIndex = start + i;
    const byte = bytes[Math.floor(bitIndex / 8)] ?? 0;
    const bit = (byte >> (7 - (bitIndex % 8))) & 1;
    value = (value << 1n) | BigInt(bit);
  }
  return { value, next: start + count };
}

/** Read a TON coins value: 4-bit byte length, then that many bytes big-endian. */
function readTonCoins(
  bytes: Uint8Array,
  start: number,
): { value: bigint; next: number } | null {
  const length = readTonBits(bytes, start, 4);
  if (length === null) return null;
  const amount = readTonBits(bytes, length.next, Number(length.value) * 8);
  if (amount === null) return null;
  return amount;
}

/** Read a TON MsgAddress (addr_std only): 2-bit type, 1-bit anycast, 8-bit workchain, 256-bit hash. */
function readTonMsgAddress(
  bytes: Uint8Array,
  start: number,
  testnet: boolean,
): { address: string; next: number } | null {
  const type = readTonBits(bytes, start, 2);
  if (type === null || type.value !== 2n) return null;
  const anycast = readTonBits(bytes, type.next, 1);
  if (anycast === null || anycast.value !== 0n) return null;
  const workchain = readTonBits(bytes, anycast.next, 8);
  if (workchain === null) return null;
  const hash = readTonBits(bytes, workchain.next, 256);
  if (hash === null) return null;
  const workchainSigned =
    workchain.value >= 128n ? Number(workchain.value) - 256 : Number(workchain.value);
  const hashBytes = new Uint8Array(32);
  let remaining = hash.value;
  for (let i = 31; i >= 0; i -= 1) {
    hashBytes[i] = Number(remaining & 0xffn);
    remaining >>= 8n;
  }
  return {
    address: formatTonFriendlyAddress(workchainSigned, hashBytes, testnet),
    next: hash.next,
  };
}

type JettonBody = {
  /** 'transfer' (out) or 'notification' (in). */
  kind: 'transfer' | 'notification';
  amount: bigint;
  /** Transfer destination / notification sender, friendly form. */
  party: string;
};

/**
 * Parse a Jetton transfer / transfer-notification body from a message
 * cell's raw bytes (the `message` field of a TonCenter out_msg/in_msg,
 * base64 — it carries a trailing newline, so it is trimmed). Null when
 * the body is not a Jetton leg, or when any read fails: a leg that
 * cannot be parsed is a plain-TON leg, never a fabricated one.
 */
function parseJettonBody(
  messageBase64: string,
  testnet: boolean,
): JettonBody | null {
  const normalized = messageBase64
    .trim()
    .replace(/-/g, '+')
    .replace(/_/g, '/');
  const padded =
    normalized + '='.repeat((4 - (normalized.length % 4)) % 4);
  let binary: string;
  try {
    binary = atob(padded);
  } catch {
    return null;
  }
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) bytes[i] = binary.charCodeAt(i);
  const op = readTonBits(bytes, 0, 32);
  if (op === null) return null;
  const queryId = readTonBits(bytes, op.next, 64);
  if (queryId === null) return null;
  const amount = readTonCoins(bytes, queryId.next);
  if (amount === null) return null;
  const party = readTonMsgAddress(bytes, amount.next, testnet);
  if (party === null) return null;
  if (op.value === BigInt(JETTON_TRANSFER_OP)) {
    return { kind: 'transfer', amount: amount.value, party: party.address };
  }
  if (op.value === BigInt(JETTON_NOTIFICATION_OP)) {
    return { kind: 'notification', amount: amount.value, party: party.address };
  }
  return null;
}

type JettonLeg = {
  direction: 'in' | 'out';
  amount: bigint;
  /** The Jetton wallet contract (msg destination / source), friendly form. */
  jettonWallet: string;
  /** Transfer destination / notification sender, friendly form. */
  counterparty: string;
};

/**
 * The Jetton legs of one transaction: one per out_msg carrying a
 * transfer body, plus one for an in_msg carrying a notification body.
 * Only msg.dataRaw bodies are parsed; anything else is a plain-TON leg.
 */
function jettonLegsForEntry(
  inMsg: Record<string, unknown> | undefined,
  outMsgs: unknown[],
  testnet: boolean,
): JettonLeg[] {
  const legs: JettonLeg[] = [];
  const bodyForMessage = (
    message: Record<string, unknown>,
    kind: 'transfer' | 'notification',
  ): JettonBody | null => {
    const msgData = isRecord(message['msg_data']) ? message['msg_data'] : null;
    if (msgData === null || msgData['@type'] !== 'msg.dataRaw') return null;
    const encoded =
      typeof message['message'] === 'string' ? message['message'] : null;
    if (encoded === null) return null;
    const parsed = parseJettonBody(encoded, testnet);
    if (parsed === null || parsed.kind !== kind) return null;
    return parsed;
  };
  for (const out of outMsgs) {
    if (!isRecord(out)) continue;
    const body = bodyForMessage(out, 'transfer');
    if (body === null) continue;
    const destination =
      typeof out['destination'] === 'string' ? out['destination'] : null;
    if (destination === null) continue;
    legs.push({
      direction: 'out',
      amount: body.amount,
      jettonWallet: destination,
      counterparty: body.party,
    });
  }
  if (inMsg !== undefined) {
    const body = bodyForMessage(inMsg, 'notification');
    if (body !== null) {
      const source =
        typeof inMsg['source'] === 'string' ? inMsg['source'] : null;
      if (source !== null) {
        legs.push({
          direction: 'in',
          amount: body.amount,
          jettonWallet: source,
          counterparty: body.party,
        });
      }
    }
  }
  return legs;
}

type JettonWalletInfo = {
  symbol: string;
  decimals: number;
  /** The user's Jetton wallet address, raw `workchain:hex` form. */
  walletAddressRaw: string;
};

type RenderedJettonLeg = {
  direction: AdapterTx['direction'];
  amount: string;
  counterparty: string | null;
  token: { symbol: string; decimals: number };
};

/**
 * Render a transaction's Jetton legs as one row: out beats in, amounts
 * in the chosen direction are summed, and the counterparty is shown
 * only when every summed leg shares one. Null when no leg can be
 * attributed to a known Jetton master — the caller then falls back to
 * the plain-TON rendering.
 */
function renderJettonLegs(
  legs: JettonLeg[],
  address: string,
  wallets: Map<string, JettonWalletInfo>,
): RenderedJettonLeg | null {
  if (legs.length === 0) return null;
  const outs = legs.filter((leg) => leg.direction === 'out');
  const chosen = outs.length > 0 ? outs : legs.filter((leg) => leg.direction === 'in');
  if (chosen.length === 0) return null;
  // Attribution: every chosen leg must belong to the same known Jetton
  // master, via the user's Jetton wallet address for that master.
  let token: { symbol: string; decimals: number } | null = null;
  for (const leg of chosen) {
    const raw = tonAddressToRaw(leg.jettonWallet);
    const info =
      raw === null
        ? undefined
        : [...wallets.values()].find(
            (wallet) => wallet.walletAddressRaw === raw,
          );
    if (info === undefined) return null;
    if (token === null) {
      token = { symbol: info.symbol, decimals: info.decimals };
    } else if (token.symbol !== info.symbol || token.decimals !== info.decimals) {
      return null;
    }
  }
  if (token === null) return null;
  const amount = chosen.reduce((sum, leg) => sum + leg.amount, 0n);
  const parties = new Set(chosen.map((leg) => leg.counterparty));
  // Counterparty only when all summed legs share one.
  let counterparty: string | null =
    parties.size === 1 ? [...parties][0] ?? null : null;
  let direction: AdapterTx['direction'] = chosen[0]?.direction ?? 'out';
  if (direction === 'out' && counterparty !== null && sameTonAddress(counterparty, address)) {
    direction = 'self';
    counterparty = null;
  }
  return { direction, amount: amount.toString(), counterparty, token };
}

export function createTonAdapter(
  overrides: TonAdapterOverrides = {},
): ChainAdapter {
  const baseUrl = overrides.baseUrl ?? BASE_URL;
  const transport = overrides.transport ?? httpFetchTransport;
  // Devnet overrides default to the mainnet values, so a mainnet
  // adapter constructed without them is byte-for-byte the old one.
  const networkId = overrides.networkId ?? NETWORK_ID;
  const explorerBaseUrl = overrides.explorerBaseUrl ?? 'https://tonviewer.com';
  const acceptTestnet = overrides.acceptTestnetAddresses ?? false;
  // Fail loudly on an unsupported version (item 4): the adapter and the
  // signer must never silently disagree about the wallet contract.
  const version = assertTonWalletVersion(
    overrides.version ?? DEFAULT_TON_WALLET_VERSION,
  );
  // Per-adapter serial gate (Phase 3, Lane H): TonCenter's keyless tier
  // allows ~1 req/s, and Bawa fires the identity check, the balance and
  // the history back-to-back — three calls inside ~1 s, so history 429s
  // twice before recovering. Every rpc() call runs through one promise
  // chain, and every HTTP attempt waits until ~1100 ms after the previous
  // attempt STARTED (not finished), covering the identity check and the
  // 429 retries. A token bucket adds nothing over this for a 1 req/s
  // limit with a single consumer.
  const minCallGapMs = overrides.minCallGapMs ?? 1100;
  let gateChain: Promise<void> = Promise.resolve();
  let lastAttemptStartedAtMs = 0;
  const waitForGap = async (): Promise<void> => {
    const nowMs = Date.now();
    const waitMs = minCallGapMs - (nowMs - lastAttemptStartedAtMs);
    if (waitMs > 0) {
      await sleep(waitMs);
    }
    lastAttemptStartedAtMs = Date.now();
  };
  // Chain-identity check result, cached per instance: TON's identity rests
  // on the pinned genesis `init` block (L-36), not on the host — a
  // testnet URL would answer getMasterchainInfo just as well as a
  // mainnet one, so the host alone proves nothing. The expected init
  // is picked per mode (mainnet vs testnet) at the call site.
  // The endpoint is fixed at construction, so one check per instance is enough.
  let identityChecked = false;
  let identityCheckInFlight: Promise<AdapterResult<never> | null> | null = null;

  // Merge 1 (Lane B): the deleted adopt-proper branch's 429 loop kept, but the fetch goes
  // through repo-study's injectable transport with withRetry (item 2).
  // Layering, each layer owning one concern:
  // - withRetry retries TRANSIENT failures (502/503/504/network) with
  //   backoff; a 429 is never retried there. It is returned as a
  //   sentinel so the loop below owns it with retryDelaysMs, exactly as
  //   the deleted branch did — withRetry would otherwise retry a 429 on its
  //   own backoff and exhaust with a bare 'HTTP 429' reason, losing the
  //   rate-limit message the tests pin. Broadcast is never retried —
  //   it stays disabled.
  type RpcAttempt =
    | { kind: 'ok'; raw: unknown; endpoint: string }
    | { kind: 'rate-limited' };
  // RPC failover (UI/UX fixes, item 19): one attempt sweeps the
  // TonCenter-compatible endpoints in order. A 429 on one endpoint
  // tries the next before the outer loop owns the rate limit; a
  // transport error tries the next endpoint and only throws when every
  // endpoint failed (the last non-429 error, so a network failure is
  // never reported as a rate limit).
  const resolveBaseUrls = (): string[] =>
    resolveEndpoints(overrides.baseUrls, [baseUrl]);
  const attemptFetch = async (
    method: string,
    params: Record<string, unknown>,
  ): Promise<RpcAttempt> => {
    let sawRateLimit = false;
    let lastNon429Error: unknown = null;
    for (const url of resolveBaseUrls()) {
      try {
        const raw = await transport.request(url, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ id: 1, jsonrpc: '2.0', method, params }),
        });
        return { kind: 'ok', raw, endpoint: url };
      } catch (error: unknown) {
        if (messageOf(error) === 'HTTP 429') {
          sawRateLimit = true;
          continue;
        }
        lastNon429Error = error;
      }
    }
    if (lastNon429Error !== null) throw lastNon429Error;
    if (sawRateLimit) return { kind: 'rate-limited' };
    throw new Error('No TON endpoints configured.');
  };

  const rpcUnpaced = async (
    method: string,
    params: Record<string, unknown>,
  ): Promise<AdapterResult<unknown>> => {
    const retryDelaysMs = (overrides.retryDelaysMs ?? [1200, 2400]).slice(0, 2);

    for (let attempt = 0; ; attempt += 1) {
      let raw: unknown = undefined;
      let rateLimited = false;
      let endpoint = BASE_URL;

      // The gap is enforced per attempt, so a 429 retry also waits its
      // turn instead of firing into the same 1 s window. The retry
      // delay (1200/2400 ms) already exceeds the gap, so in production
      // the wait here is normally zero after a retry sleep.
      await waitForGap();
      let fetched: RpcAttempt;
      try {
        fetched = await withRetry(() => attemptFetch(method, params), {
          operation: 'ton.rpc',
        });
      } catch (error: unknown) {
        // withRetry exhausted on a transient failure: report it, never zero.
        return { status: 'error', reason: messageOf(error) };
      }
      if (fetched.kind === 'rate-limited') {
        rateLimited = true;
      } else {
        raw = fetched.raw;
        endpoint = fetched.endpoint;
      }

      if (rateLimited || (isRecord(raw) && raw['ok'] === false && raw['code'] === 429)) {
        const delayMs = retryDelaysMs[attempt];
        if (delayMs === undefined) {
          return {
            status: 'error',
            reason: 'TonCenter rate limit exceeded (HTTP 429); please retry.',
          };
        }
        await sleep(delayMs);
        continue;
      }

      if (!isRecord(raw)) {
        return { status: 'error', reason: 'Invalid response: expected an object' };
      }
      if (raw['ok'] !== true) {
        const error = raw['error'];
        return {
          status: 'error',
          reason:
            typeof error === 'string'
              ? error
              : isRecord(error) && typeof error['message'] === 'string'
                ? error['message']
                : `TonCenter request failed (${method})`,
        };
      }
      return {
        status: 'ok',
        data: raw['result'],
        source: endpointHost(endpoint),
        fetchedAt: Date.now(),
      };
    }
  };

  // Serialised entry point: every call waits its turn on the chain, so
  // two concurrent callers (balance + history) can never overlap, and
  // each call's attempts are gap-checked in waitForGap. The chain is kept
  // alive on failure so one failed call never blocks the next.
  const rpc = async (
    method: string,
    params: Record<string, unknown>,
  ): Promise<AdapterResult<unknown>> => {
    const run = gateChain.then(() => rpcUnpaced(method, params));
    gateChain = run.then(
      () => undefined,
      () => undefined,
    );
    return run;
  };

  const requireNetwork = async (): Promise<AdapterResult<never> | null> => {
    if (identityChecked) return null;

    // Merge 1 (Lane B): the deleted adopt-proper branch's in-flight dedup kept (concurrent
    // balance + history share ONE identity check — the rate-limiting test
    // pins exactly 3 fetch calls), with repo-study's schema validator
    // (item 3) replacing the hand-rolled seqno check.
    if (identityCheckInFlight === null) {
      identityCheckInFlight = (async (): Promise<AdapterResult<never> | null> => {
        const result = await rpc('getMasterchainInfo', {});
        if (result.status !== 'ok') return result;
        try {
          parseTonMasterchainSeqno(
            result.data,
            acceptTestnet ? TON_TESTNET_INIT : TON_MAINNET_INIT,
          );
        } catch {
          return {
            status: 'error',
            reason: `Network identity check failed: the endpoint did not return ${acceptTestnet ? 'testnet' : 'mainnet'} masterchain info.`,
          };
        }
        identityChecked = true;
        return null;
      })().finally(() => {
        identityCheckInFlight = null;
      });
    }

    return await identityCheckInFlight;
  };

  // TonAPI balance fallback (UI/UX fixes, item 19): when TonCenter is
  // down, the balance comes from TonAPI's REST account read instead.
  // Mainnet only — the devnet adapter (acceptTestnet) never reads
  // mainnet TonAPI. The TonAPI calls bypass the TonCenter serial gate
  // (different host, different rate limit).
  const tonApiBaseUrl = overrides.tonApiBaseUrl ?? TONAPI_BASE_URL;
  const tonApiEnabled = !acceptTestnet;
  const getTonApiBalance = async (
    address: string,
  ): Promise<AdapterResult<AdapterBalance>> => {
    let raw: unknown;
    try {
      raw = await withRetry(
        () => transport.request(`${tonApiBaseUrl}/v2/accounts/${address}`),
        { operation: 'ton.getBalance.tonapi' },
      );
    } catch (error: unknown) {
      return toAdapterError(error);
    }
    const balance = isRecord(raw) ? raw['balance'] : undefined;
    if (typeof balance !== 'string' || !/^\d+$/.test(balance)) {
      return {
        status: 'error',
        reason: 'Invalid response: expected a TonAPI balance',
      };
    }
    return {
      status: 'ok',
      data: {
        chain: 'ton',
        address,
        networkId,
        valueBaseUnits: balance,
        decimals: DECIMALS,
        source: TONAPI_SOURCE,
        fetchedAt: Date.now(),
      },
      source: TONAPI_SOURCE,
      fetchedAt: Date.now(),
    };
  };

  /**
   * The user's Jetton wallet address per known TON master (Lane B V3):
   * TonAPI `GET /v2/accounts/{address}/jettons/{master}` answers the
   * wallet address for a master the user holds. Best-effort — any
   * failure yields no entry, and the leg falls back to plain TON.
   * Mainnet only (tonApiEnabled is false on the devnet adapter).
   * The TonAPI calls bypass the TonCenter serial gate (different host,
   * different rate limit), like the balance fallback.
   */
  const resolveJettonWallets = async (
    address: string,
  ): Promise<Map<string, JettonWalletInfo>> => {
    const wallets = new Map<string, JettonWalletInfo>();
    if (!tonApiEnabled) return wallets;
    for (const token of DEFAULT_TOKENS) {
      if (token.chain !== 'ton') continue;
      let raw: unknown;
      try {
        raw = await transport.request(
          `${tonApiBaseUrl}/v2/accounts/${address}/jettons/${token.contract}`,
        );
      } catch {
        continue;
      }
      const wallet = isRecord(raw) ? raw['wallet_address'] : undefined;
      const walletAddress = isRecord(wallet) ? wallet['address'] : undefined;
      if (typeof walletAddress === 'string' && walletAddress !== '') {
        wallets.set(token.contract, {
          symbol: token.symbol,
          decimals: token.decimals,
          walletAddressRaw: walletAddress,
        });
      }
    }
    return wallets;
  };

  const getBalance = async (
    address: string,
  ): Promise<AdapterResult<AdapterBalance>> => {
    if (!isTonAddress(address, acceptTestnet)) {
      return { status: 'error', reason: 'Invalid TON address' };
    }
    const identity = await requireNetwork();
    if (identity) {
      if (!tonApiEnabled) return identity;
      // TonCenter identity failed: TonAPI's masterchain head proves
      // its API is live before the balance is read from it.
      try {
        const head = await withRetry(
          () =>
            transport.request(
              `${tonApiBaseUrl}/v2/blockchain/masterchain-head`,
            ),
          { operation: 'ton.identity.tonapi' },
        );
        const seqno = isRecord(head) ? head['seqno'] : undefined;
        if (typeof seqno !== 'number') return identity;
      } catch {
        return identity;
      }
      return await getTonApiBalance(address);
    }
    const result = await rpc('getAddressBalance', { address });
    if (result.status === 'ok') {
      let balance: string;
      try {
        balance = parseTonBalance(result.data);
      } catch (error: unknown) {
        return toAdapterError(error);
      }
      return {
        status: 'ok',
        data: {
          chain: 'ton',
          address,
          networkId,
          valueBaseUnits: balance,
          decimals: DECIMALS,
          source: result.source,
          fetchedAt: Date.now(),
        },
        source: result.source,
        fetchedAt: Date.now(),
      };
    }
    if (!tonApiEnabled) return result;
    // TonCenter balance failed after a good identity: fall back to
    // TonAPI. When TonAPI fails too, the TonCenter error is reported —
    // the primary failure is the one the owner needs to see.
    const fallback = await getTonApiBalance(address);
    return fallback.status === 'ok' ? fallback : result;
  };

  const getHistory = async (
    address: string,
    limit = 10,
  ): Promise<AdapterResult<AdapterTx[]>> => {
    if (!isTonAddress(address, acceptTestnet)) {
      return { status: 'error', reason: 'Invalid TON address' };
    }
    const identity = await requireNetwork();
    if (identity) return identity;
    const result = await rpc('getTransactions', { address, limit });
    if (result.status !== 'ok') return result;
    let list: unknown[];
    try {
      list = parseTonTxList(result.data);
    } catch (error: unknown) {
      return toAdapterError(error);
    }
    // First pass: parse each entry's TON legs and Jetton legs (pure —
    // no network). The Jetton-wallet lookup below then runs once per
    // history call, not once per transaction.
    type ParsedTx = {
      hash: string;
      utime: number;
      jettonLegs: JettonLeg[];
      ton: {
        direction: AdapterTx['direction'];
        amount: string;
        counterparty: string | null;
      } | null;
    };
    const parsed: ParsedTx[] = [];
    for (const entry of list) {
      if (!isRecord(entry)) continue;
      const txId = isRecord(entry['transaction_id']) ? entry['transaction_id'] : undefined;
      const hashBase64 =
        isRecord(txId) && typeof txId['hash'] === 'string' ? txId['hash'] : '';
      if (!hashBase64) continue;
      let hash: string;
      try {
        // Lane B L6: a malformed hash skips the entry instead of
        // throwing out of the whole history list.
        hash = base64ToHex(hashBase64);
      } catch {
        continue;
      }
      const utime = typeof entry['utime'] === 'number' ? entry['utime'] : NaN;
      const inMsg = isRecord(entry['in_msg']) ? entry['in_msg'] : undefined;
      const outMsgs = Array.isArray(entry['out_msgs']) ? entry['out_msgs'] : [];
      // Lane B V3 (remainder): a plain-TON transaction can carry
      // several out messages — the row sums every out value instead
      // of showing only the first leg (outMsgs[0]). The counterparty
      // is shown only when every out shares one destination, the
      // same rule as the Jetton rendering below.
      const outRecords = outMsgs.filter(
        (msg): msg is Record<string, unknown> => isRecord(msg),
      );
      let ton: ParsedTx['ton'] = null;
      if (outRecords.length > 0) {
        let total = 0n;
        const destinations: (string | null)[] = [];
        for (const out of outRecords) {
          const value = typeof out['value'] === 'string' ? out['value'] : '0';
          // Iter41: 1,000-digit bound, as in tryBigInt.
          if (value.length <= 1_000 && /^\d+$/.test(value)) {
            total += BigInt(value);
          }
          destinations.push(
            typeof out['destination'] === 'string' ? out['destination'] : null,
          );
        }
        // Dedupe by account, not by spelling (L-36): one destination
        // reported in both its EQ and UQ spellings is one counterparty,
        // not two. A missing destination still counts as its own
        // (null) entry, as before. The first spelling seen is kept.
        const destinationByAccount = new Map<string | null, string | null>();
        for (const destination of destinations) {
          const key =
            destination === null
              ? null
              : (tonAddressToRaw(destination) ?? destination);
          if (!destinationByAccount.has(key)) {
            destinationByAccount.set(key, destination);
          }
        }
        const uniqueDestinations = [...destinationByAccount.values()];
        ton = {
          direction: 'out',
          amount: total.toString(),
          counterparty:
            uniqueDestinations.length === 1 ? (uniqueDestinations[0] ?? null) : null,
        };
      } else if (inMsg) {
        // 1A-F41: the out-message path only sums digit-string values;
        // the in-message value gets the same check — a non-numeric
        // value falls back to '0' instead of passing a non-numeric
        // amountBaseUnits into the row.
        const inValue = typeof inMsg['value'] === 'string' ? inMsg['value'] : '';
        ton = {
          direction: 'in',
          amount: /^\d+$/.test(inValue) ? inValue : '0',
          counterparty:
            typeof inMsg['source'] === 'string' && inMsg['source'] !== ''
              ? inMsg['source']
              : null,
        };
      }
      // A wallet sending to its own address is a self-transfer — the
      // compare is by account (L-36), so the counterparty's EQ/UQ
      // spelling does not matter.
      if (
        ton !== null &&
        ton.direction === 'out' &&
        ton.counterparty !== null &&
        sameTonAddress(ton.counterparty, address)
      ) {
        ton = { direction: 'self', amount: ton.amount, counterparty: null };
      }
      parsed.push({
        hash,
        utime,
        jettonLegs: jettonLegsForEntry(inMsg, outMsgs, acceptTestnet),
        ton,
      });
    }
    // One Jetton-wallet lookup per history call, only when some entry
    // actually carries a Jetton leg.
    const jettonWallets = parsed.some((p) => p.jettonLegs.length > 0)
      ? await resolveJettonWallets(address)
      : new Map<string, JettonWalletInfo>();
    const txs: AdapterTx[] = [];
    for (const p of parsed) {
      // A Jetton leg renders the token amount, not the attached TON;
      // a leg that cannot be attributed falls back to the plain-TON
      // rendering. No in- or out-message to attribute: skip rather
      // than fabricate.
      const jetton = renderJettonLegs(p.jettonLegs, address, jettonWallets);
      const rendered = jetton ?? p.ton;
      if (rendered === null) continue;
      txs.push({
        hash: p.hash,
        chain: 'ton',
        networkId,
        direction: rendered.direction,
        amountBaseUnits: rendered.amount,
        ...(jetton !== null ? { token: jetton.token } : {}),
        counterparty: rendered.counterparty,
        timestamp: Number.isFinite(p.utime) ? p.utime * 1000 : null,
        status: 'confirmed',
        explorerUrl: `${explorerBaseUrl}/transaction/${encodeURIComponent(p.hash)}`,
      });
    }
    return { status: 'ok', data: txs, source: result.source, fetchedAt: Date.now() };
  };

  const estimateFee = async (): Promise<AdapterResult<FeeEstimate>> => {
    // TON fees depend on the unsigned message; no read-only fee endpoint
    // exists. Never invent a fee number — Phase 4 estimates it per message.
    return {
      status: 'unavailable',
      reason: 'TON fees depend on the unsigned message; estimated at send time',
    };
  };

  const getTxInputs = async (
    address: string,
  ): Promise<AdapterResult<TxInput>> => {
    if (!isTonAddress(address, acceptTestnet)) {
      return { status: 'error', reason: 'Invalid TON address' };
    }
    const identity = await requireNetwork();
    if (identity) return identity;
    const result = await rpc('runGetMethod', {
      address,
      method: 'seqno',
      stack: [],
    });
    if (result.status !== 'ok') return result;
    let seqno: number;
    try {
      seqno = parseTonSeqno(result.data);
    } catch (error: unknown) {
      // A failed seqno run means the account has no code to run it — an
      // uninitialized wallet. Its seqno is 0 by definition, but only
      // the account state may say so: a failed run on an active or
      // unreadable account stays an error, never a guessed 0.
      const stateResult = await rpc('getAddressInformation', { address });
      if (stateResult.status !== 'ok') return toAdapterError(error);
      try {
        if (parseTonAccountState(stateResult.data) !== 'uninitialized') {
          return toAdapterError(error);
        }
      } catch {
        return toAdapterError(error);
      }
      seqno = 0;
    }
    return {
      status: 'ok',
      // The version travels with the seqno so the Phase 4 send flow signs
      // against the same contract the adapter read (item 4).
      data: { kind: 'seqno', seqno, walletVersion: version },
      source: result.source,
      fetchedAt: Date.now(),
    };
  };

  // Mainnet: always throws. Devnet: the injected devnet broadcast.
  const broadcast: ChainAdapter['broadcast'] =
    overrides.broadcast ?? createDisabledBroadcast();

  return {
    chain: 'ton',
    networkId,
    getBalance,
    getHistory,
    estimateFee,
    getTxInputs,
    broadcast,
  };
}
