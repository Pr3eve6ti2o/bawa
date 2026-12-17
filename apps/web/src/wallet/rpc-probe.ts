/**
 * Live RPC endpoint probe (Lane F, FIX-ALL, 2026-11-24).
 *
 * The Networks screen's "Check" button calls this for each endpoint a
 * chain lists, so the owner sees which ones actually answer — from
 * their own browser, not from a report. A registry entry that has
 * gone dead (Aurora's 1rpc.io backup answers -32001 "usage limit"
 * since 2026-11-24; Solana's Vibe Station backup went connection-refused and was
 * replaced by solana.publicnode.com on 2026-11-27) shows up here honestly instead of hiding
 * behind a Primary/Backup badge.
 *
 * Each probe is the smallest call that proves the endpoint serves the
 * right chain: eth_chainId (+ eth_getBalance on the zero address, +
 * eth_blockNumber for the block height where the host allows it) for
 * EVM chains, getSlot for Solana, the tip height for
 * Bitcoin/Litecoin, getnowblock for TRON, getMasterchainInfo for
 * TON, and BlockCypher's chain info for Dogecoin. The balance read
 * is a hard gate, not a detail like the block height: Bug Hunt 2
 * (2026-12-08) showed a World Chain Sepolia endpoint that answered
 * chain id and block height yet refused eth_getBalance (-32601),
 * failing one balance on every Assets pass while the probe called
 * it working. Dogecoin's SoChain host has no address-free check — it
 * only answers balance reads for an address — so it reports
 * `unchecked` with the reason, and the row's "Last balance from"
 * line is its check instead of a guessed one.
 *
 * Timeouts are 10 s per endpoint; a slow host reports failed, never
 * hangs the screen. No key, no credentials, no funds move.
 *
 * Lane 80-APP (2026-11-24): the expanded non-EVM chains have no
 * address-free liveness check wired here, so they report unchecked
 * with the reason — never a failed 'Not an EVM chain'. Their RPC
 * endpoints were verified live when the chain data was recorded
 * (chains-expanded.ts rpcEvidence — the canonical dataset; the
 * production chain data lives in chains.ts); the in-app probe only
 * covers the
 * chains above.
 */
import type { ChainId } from '../engine/boundary';
import { isRecord } from './guards';
import { CHAINS } from './chains';

export type RpcProbeResult =
  | { status: 'working'; latencyMs: number; detail: string }
  | { status: 'failed'; latencyMs: number; reason: string }
  | { status: 'unchecked'; latencyMs: number; reason: string };

const PROBE_TIMEOUT_MS = 10_000;

// Iter49: a user-added endpoint is untrusted — its reply
// body is read with a cap, never whole, and reason text
// shown on screen is bounded.
const PROBE_MAX_BODY_BYTES = 1_000_000;
const PROBE_MAX_REASON_CHARS = 512;

async function readBoundedText(response: Response): Promise<string> {
  const reader = response.body?.getReader();
  if (reader === undefined) {
    const text = await response.text();
    if (text.length > PROBE_MAX_BODY_BYTES) {
      throw new Error('Reply too large');
    }
    return text;
  }
  const chunks: Uint8Array[] = [];
  let total = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > PROBE_MAX_BODY_BYTES) {
      await reader.cancel().catch(() => undefined);
      throw new Error('Reply too large');
    }
    chunks.push(value);
  }
  const bytes = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return new TextDecoder().decode(bytes);
}

function boundedReason(message: string): string {
  return message.length > PROBE_MAX_REASON_CHARS
    ? message.slice(0, PROBE_MAX_REASON_CHARS)
    : message;
}

function isSafeHeight(value: unknown): value is number {
  return (
    typeof value === 'number' &&
    Number.isSafeInteger(value) &&
    value >= 0
  );
}

type FetchFn = (
  input: string,
  init?: RequestInit,
) => Promise<Response>;

/** POSTs JSON and returns the parsed body; throws a plain message on any failure. */
async function postJson(
  fetchFn: FetchFn,
  url: string,
  body: unknown,
): Promise<unknown> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), PROBE_TIMEOUT_MS);
  try {
    const response = await fetchFn(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
      signal: controller.signal,
    });
    if (!response.ok) {
      throw new Error(`HTTP ${response.status}`);
    }
    return JSON.parse(await readBoundedText(response)) as unknown;
  } catch (error: unknown) {
    if (error instanceof Error && error.name === 'AbortError') {
      throw new Error('Timed out after 10 s');
    }
    throw error instanceof Error ? error : new Error('Request failed');
  } finally {
    clearTimeout(timer);
  }
}

/** GETs a URL and returns the parsed body, or the raw text for the height endpoints. */
async function getText(fetchFn: FetchFn, url: string): Promise<string> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), PROBE_TIMEOUT_MS);
  try {
    const response = await fetchFn(url, { signal: controller.signal });
    if (!response.ok) {
      throw new Error(`HTTP ${response.status}`);
    }
    return await readBoundedText(response);
  } catch (error: unknown) {
    if (error instanceof Error && error.name === 'AbortError') {
      throw new Error('Timed out after 10 s');
    }
    throw error instanceof Error ? error : new Error('Request failed');
  } finally {
    clearTimeout(timer);
  }
}

function jsonRpcResult(body: unknown): unknown {
  if (!isRecord(body)) throw new Error('Unexpected reply');
  if (isRecord(body.error)) {
    const message =
      typeof body.error.message === 'string'
        ? boundedReason(body.error.message)
        : 'RPC error';
    throw new Error(message);
  }
  return body.result;
}

async function probeEvm(
  chain: ChainId,
  url: string,
  fetchFn: FetchFn,
  startedMs: number,
): Promise<RpcProbeResult> {
  const evmChainId = CHAINS[chain].evmChainId;
  if (evmChainId === null) {
    return {
      status: 'failed',
      latencyMs: Date.now() - startedMs,
      reason: 'Not an EVM chain',
    };
  }
  const expected = `0x${evmChainId.toString(16)}`;
  const chainIdBody = await postJson(fetchFn, url, {
    jsonrpc: '2.0',
    method: 'eth_chainId',
    params: [],
    id: 1,
  });
  const got = jsonRpcResult(chainIdBody);
  if (got !== expected) {
    // Iter49: only a canonical hex quantity is echoed; any
    // other answer is named, never interpolated whole.
    const answered =
      typeof got === 'string' &&
      got.length <= 66 &&
      /^0x[0-9a-fA-F]+$/.test(got)
        ? `chain ${got}`
        : 'an unexpected chain id';
    return {
      status: 'failed',
      latencyMs: Date.now() - startedMs,
      reason: `Answered as ${answered}, expected ${evmChainId}`,
    };
  }
  // Bug Hunt 2 (2026-12-08): chain identity alone does not prove the
  // endpoint serves balances — World Chain Sepolia's dRPC endpoint
  // answered eth_chainId and eth_blockNumber yet refused
  // eth_getBalance (-32601 "the method eth_getBalance does not
  // exist/is not available"), failing one balance on every pass
  // while this probe reported it working. A balance read on the zero
  // address (a valid read for any address) is a hard gate: a refusal
  // here fails the probe. The block height below stays tolerated
  // (some hosts refuse it while serving the chain fine) — a balance
  // refusal is not tolerated, because the wallet cannot read a
  // balance from an endpoint that refuses it.
  try {
    const balanceBody = await postJson(fetchFn, url, {
      jsonrpc: '2.0',
      method: 'eth_getBalance',
      params: ['0x0000000000000000000000000000000000000000', 'latest'],
      id: 2,
    });
    jsonRpcResult(balanceBody);
  } catch (error: unknown) {
    return {
      status: 'failed',
      latencyMs: Date.now() - startedMs,
      reason:
        error instanceof Error
          ? boundedReason(`eth_getBalance refused: ${error.message}`)
          : 'eth_getBalance refused',
    };
  }
  // The block height is the proof detail, but some public hosts
  // refuse it (Cloudflare-eth: -32046) while serving the chain fine —
  // so a refusal here still counts as working, without a height.
  try {
    const blockBody = await postJson(fetchFn, url, {
      jsonrpc: '2.0',
      method: 'eth_blockNumber',
      params: [],
      id: 3,
    });
    const block = jsonRpcResult(blockBody);
    // Iter40: a garbage height rendered "block NaN" and a huge
    // one Infinity through parseInt. Only a plain hex quantity
    // within a sane length is a height; anything else falls
    // through to the chain-confirmed detail below.
    if (
      typeof block === 'string' &&
      block.length <= 66 &&
      /^0x[0-9a-fA-F]+$/.test(block)
    ) {
      return {
        status: 'working',
        latencyMs: Date.now() - startedMs,
        detail: `block ${groupedHex(block)}`,
      };
    }
  } catch {
    // Fall through: chain identity is proven, height is not.
  }
  return {
    status: 'working',
    latencyMs: Date.now() - startedMs,
    detail: `chain ${evmChainId} confirmed`,
  };
}

/** Exact en-GB grouping for a decimal digit string (Iter40). */
function groupedDigits(digits: string): string {
  return BigInt(digits)
    .toString()
    .replace(/\B(?=(\d{3})+(?!\d))/g, ',');
}

/** Exact en-GB grouping for a 0x hex quantity (Iter40). */
function groupedHex(hex: string): string {
  return groupedDigits(BigInt(hex).toString());
}

async function probeSolana(
  url: string,
  fetchFn: FetchFn,
  startedMs: number,
): Promise<RpcProbeResult> {
  const body = await postJson(fetchFn, url, {
    jsonrpc: '2.0',
    method: 'getSlot',
    params: [],
    id: 1,
  });
  const slot = jsonRpcResult(body);
  // Iter40: a negative, fractional or unsafe slot is not a
  // height — refuse it like any other unexpected reply.
  if (
    typeof slot !== 'number' ||
    !Number.isSafeInteger(slot) ||
    slot < 0
  ) {
    throw new Error('Unexpected reply');
  }
  return {
    status: 'working',
    latencyMs: Date.now() - startedMs,
    detail: `slot ${slot.toLocaleString('en-GB')}`,
  };
}

async function probeTipHeight(
  url: string,
  fetchFn: FetchFn,
  startedMs: number,
): Promise<RpcProbeResult> {
  const text = (await getText(fetchFn, `${url}/blocks/tip/height`)).trim();
  if (text.length > 1_000 || !/^\d+$/.test(text)) {
    throw new Error('Unexpected reply');
  }
  return {
    status: 'working',
    latencyMs: Date.now() - startedMs,
    detail: `block ${groupedDigits(text)}`,
  };
}

async function probeTron(
  url: string,
  fetchFn: FetchFn,
  startedMs: number,
): Promise<RpcProbeResult> {
  const body = await postJson(fetchFn, `${url}/wallet/getnowblock`, {});
  if (!isRecord(body)) throw new Error('Unexpected reply');
  const header = body.block_header;
  const rawData = isRecord(header) ? header.raw_data : undefined;
  const number = isRecord(rawData) ? rawData.number : undefined;
  // Iter49: NaN, Infinity, negative and fractional heights
  // are not heights.
  if (!isSafeHeight(number)) throw new Error('Unexpected reply');
  return {
    status: 'working',
    latencyMs: Date.now() - startedMs,
    detail: `block ${number.toLocaleString('en-GB')}`,
  };
}

async function probeTon(
  url: string,
  fetchFn: FetchFn,
  startedMs: number,
): Promise<RpcProbeResult> {
  const body = await postJson(fetchFn, url, {
    jsonrpc: '2.0',
    method: 'getMasterchainInfo',
    params: {},
    id: 1,
  });
  const result = jsonRpcResult(body);
  if (!isRecord(result)) throw new Error('Unexpected reply');
  const last = result.last;
  const seqno = isRecord(last) ? last.seqno : undefined;
  if (!isSafeHeight(seqno)) throw new Error('Unexpected reply');
  return {
    status: 'working',
    latencyMs: Date.now() - startedMs,
    detail: `seqno ${seqno.toLocaleString('en-GB')}`,
  };
}

async function probeDoge(
  _url: string,
  _fetchFn: FetchFn,
  startedMs: number,
): Promise<RpcProbeResult> {
  return {
    status: 'unchecked',
    latencyMs: Date.now() - startedMs,
    reason:
      'SoChain only answers balance reads for an address — the last balance from SoChain is its check',
  };
}

/**
 * Probes one endpoint for one chain. Never throws: every failure is
 * a `failed` result with the reason in plain words.
 */
export async function probeRpcEndpoint(
  chain: ChainId,
  url: string,
  fetchFn: FetchFn = globalThis.fetch,
): Promise<RpcProbeResult> {
  const startedMs = Date.now();
  try {
    // 1A-F05: an unknown chain used to throw a TypeError reading
    // evmChainId off undefined, surfacing the internal message as
    // the probe reason. Fail with a plain reason instead.
    if (CHAINS[chain] === undefined) {
      return {
        status: 'failed',
        latencyMs: Date.now() - startedMs,
        reason: 'Unknown chain',
      };
    }
    if (chain === 'sol') return await probeSolana(url, fetchFn, startedMs);
    if (chain === 'btc' || chain === 'ltc') {
      return await probeTipHeight(url, fetchFn, startedMs);
    }
    if (chain === 'trx') return await probeTron(url, fetchFn, startedMs);
    if (chain === 'ton') return await probeTon(url, fetchFn, startedMs);
    if (chain === 'doge') {
      if (url.includes('blockcypher.com')) {
        const text = await getText(fetchFn, url);
        const parsed: unknown = JSON.parse(text);
        if (!isRecord(parsed) || !isSafeHeight(parsed.height)) {
          throw new Error('Unexpected reply');
        }
        return {
          status: 'working',
          latencyMs: Date.now() - startedMs,
          detail: `block ${parsed.height.toLocaleString('en-GB')}`,
        };
      }
      return await probeDoge(url, fetchFn, startedMs);
    }
    // Lane 80-APP: a non-EVM chain with no probe above is unchecked,
    // not failed — its RPCs were verified live at data time.
    if (CHAINS[chain].evmChainId === null) {
      return {
        status: 'unchecked',
        latencyMs: Date.now() - startedMs,
        reason:
          'No in-app liveness check is wired for this chain yet; its RPC endpoints were verified live when the chain data was recorded.',
      };
    }
    return await probeEvm(chain, url, fetchFn, startedMs);
  } catch (error: unknown) {
    return {
      status: 'failed',
      latencyMs: Date.now() - startedMs,
      reason:
        error instanceof Error
          ? boundedReason(error.message)
          : 'Request failed',
    };
  }
}
