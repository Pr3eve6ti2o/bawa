// sol-simulation.ts — G-02 pre-send transaction simulation, Solana leg.
//
// V1 simulates through the chain's native `simulateTransaction`
// JSON-RPC method against the wallet's existing Solana RPC
// (resolveRpcEndpoints('sol')) — keyless, no vendor API, the exact
// parallel of eth_call for the EVM leg. The spec's `sonar` reference
// (OKX, MIT) is a LOCAL simulator on LiteSVM: a Rust CLI with no
// JS/WASM build, and a LiteSVM WASM would be multi-MB against ~976 KB
// of bundle headroom, so it is not bundled (coordinator decision).
// simulateTransaction also returns post-simulation account state, so
// Solana gives REAL observed balance changes: the recipient's
// post-simulation minus pre-simulation balance.
//
// The unsigned transaction built here is the EXACT transaction the
// send flow will sign: the same SolTransaction, the same
// solSystemTransferInstruction (native SOL), and the same hand-built
// SPL instructions signSplOffline uses (createAssociatedTokenAccount
// when the recipient token account is missing, then TransferChecked)
// — only the signing step is skipped, and the serialised form carries
// zero signatures with sigVerify: false.
//
// The function never throws for an RPC failure: any RPC error,
// timeout or unparseable response is status 'unavailable' with a
// plain-language reason, and an 'ok' is never faked.

import type { ChainId } from '../engine/boundary';
import { decodeBase58 } from '../engine/address-codecs';
import { resolveRpcEndpoints } from './chains';
import { isRecord } from './guards';
import { deriveAssociatedTokenAddress } from './adapters/token-balances';
import {
  httpFetchTransport,
  resolveEndpoints,
  type EndpointList,
  type FetchTransport,
} from './adapters/types';
import {
  createAssociatedTokenAccountInstruction,
  createTransferCheckedInstruction,
} from './send';
import {
  SolPublicKey,
  SolTransaction,
  serializeUnsignedSolTransaction,
  solSystemTransferInstruction,
} from './solana-tx';

/**
 * The result-type contract shared with the EVM engine
 * (wallet/tx-simulation.ts, Lane A) — same shape so the review screen
 * can consume both uniformly. `chain` is always 'sol' here, and
 * `approvalsChange` is always 'none': a send is a transfer, not an
 * approval.
 */
export type TxSimulationStatus = 'ok' | 'revert' | 'unavailable';

export type TxSimulationResult =
  | {
      status: 'ok';
      chain: ChainId;
      kind: 'native' | 'token';
      amountBaseUnits: string;
      recipient: string;
      approvalsChange: 'none';
      observedRecipientAmountBaseUnits?: string;
      note?: string;
    }
  | { status: 'revert'; chain: ChainId; reason: string; rawRevertData?: string }
  | { status: 'unavailable'; chain: ChainId; reason: string };

/** Input for one Solana pre-send simulation. */
export type SimulateSolanaSendInput = {
  /** Sender address (base58): the fee payer of the simulated transaction. */
  from: string;
  /** Recipient address (base58). */
  to: string;
  /** Amount in base units: lamports for SOL, token base units for SPL. */
  amountBaseUnits: string;
  /** 'native' for SOL, 'token' for an SPL transfer. */
  kind: 'native' | 'token';
  /** SPL mint address (base58). Required when kind is 'token'. */
  mint?: string;
  /** SPL token decimals, as used by TransferChecked. Required when kind is 'token'. */
  decimals?: number;
  /** Ordered RPC list override; defaults to resolveRpcEndpoints('sol'). */
  rpcUrls?: EndpointList;
  /** Injectable transport; defaults to the single-attempt HTTP transport. */
  transport?: FetchTransport;
  /** Overall bound for the simulation in milliseconds (default 10000). */
  timeoutMs?: number;
};

/** Default bound for one simulation: 10 seconds, then 'unavailable'. */
export const SOL_SIMULATION_TIMEOUT_MS = 10000;

/** Cap on a revert reason taken from simulation logs. */
const MAX_REVERT_REASON_LENGTH = 300;

/** Cap on the raw revert data carried for debugging. */
const MAX_RAW_REVERT_DATA_LENGTH = 500;

const RPC_UNREACHABLE_REASON =
  'The Solana network could not be reached. Please check your connection and retry.';
const SIMULATION_TIMEOUT_REASON =
  'The Solana simulation timed out. Please retry.';
const SIMULATION_FAILED_REASON =
  'The Solana simulation could not be completed. Please retry.';
const REVERT_FALLBACK_REASON = 'The transaction would fail on-chain.';

/** True when the value is a 32-byte base58 Solana address. */
function isSolanaAddress(value: string): boolean {
  // Iter49: bound before the base58 decode walk.
  if (value.length < 32 || value.length > 44) return false;
  const decoded = decodeBase58(value);
  return decoded !== null && decoded.length === 32;
}

/**
 * Standard base64 (not URL-safe) for a byte array. `Buffer` is not a
 * browser global and the `buffer` package is not in the bundle, so
 * this module must not rely on a Node global. Chunked like
 * wallet/vault.ts so long transactions do not blow the stack.
 */
function bytesToBase64(bytes: Uint8Array): string {
  let binary = '';
  const CHUNK = 0x8000;
  for (let i = 0; i < bytes.length; i += CHUNK) {
    binary += String.fromCharCode(...bytes.subarray(i, i + CHUNK));
  }
  return btoa(binary);
}

/**
 * One transport request bounded at `timeoutMs`: the transport's own
 * timeout (passed through) aborts the real fetch, and the race
 * bounds transports that ignore it — a hanging mock included.
 */
async function requestWithTimeout(
  transport: FetchTransport,
  url: string,
  init: RequestInit,
  timeoutMs: number,
): Promise<unknown> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  try {
    return await Promise.race([
      transport.request(url, init, timeoutMs),
      new Promise<never>((_resolve, reject) => {
        timer = setTimeout(() => {
          reject(new Error('Solana RPC request timed out.'));
        }, timeoutMs);
      }),
    ]);
  } finally {
    if (timer !== undefined) clearTimeout(timer);
  }
}

/**
 * One JSON-RPC call against the Solana endpoints, with the same sweep
 * as the adapter (adapters/sol.ts solanaRpcCall): endpoints in order,
 * JSON-RPC error objects treated as a failure of that endpoint.
 * Throws on failure — the caller reports it as 'unavailable' instead
 * of guessing.
 */
async function solanaRpc(
  transport: FetchTransport,
  urls: string[],
  method: string,
  params: unknown[],
  timeoutMs: number,
): Promise<unknown> {
  let lastError: unknown = new Error('No Solana endpoints configured.');
  for (const url of urls) {
    let raw: unknown;
    try {
      raw = await requestWithTimeout(
        transport,
        url,
        {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            Accept: 'application/json',
          },
          body: JSON.stringify({ jsonrpc: '2.0', id: 1, method, params }),
        },
        timeoutMs,
      );
    } catch (error: unknown) {
      lastError = error;
      continue;
    }
    if (isRecord(raw) && isRecord(raw['error'])) {
      lastError = new Error(
        typeof raw['error']['message'] === 'string'
          ? raw['error']['message'].slice(0, 512)
          : 'RPC error',
      );
      continue;
    }
    return raw;
  }
  throw lastError;
}

/** Bounds a promise at `timeoutMs`; rejects with a timeout error. */
async function withDeadline<T>(promise: Promise<T>, timeoutMs: number): Promise<T> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  try {
    return await Promise.race([
      promise,
      new Promise<never>((_resolve, reject) => {
        timer = setTimeout(() => {
          reject(new Error('Solana simulation timed out.'));
        }, timeoutMs);
      }),
    ]);
  } finally {
    if (timer !== undefined) clearTimeout(timer);
  }
}

/**
 * A lamport/token balance value as an exact decimal string. A string
 * value is used verbatim; a number must be a safe non-negative
 * integer, else the value is unusable — never a rounded guess (same
 * rule as the adapter's getBalance).
 */
function parseBaseUnitsValue(value: unknown): string | null {
  if (typeof value === 'string') {
    // Iter49: 1,000-digit bound before the regex and BigInt.
    return value.length <= 1_000 && /^[0-9]+$/.test(value) ? value : null;
  }
  if (typeof value === 'number') {
    return Number.isSafeInteger(value) && value >= 0 ? String(value) : null;
  }
  return null;
}

/**
 * Token amount from a jsonParsed account value:
 * value.data.parsed.info.tokenAmount.amount. Null when the shape is
 * not a parsed token account.
 */
function parseTokenAmountFromAccount(value: unknown): string | null {
  if (!isRecord(value)) return null;
  const data = isRecord(value['data']) ? value['data'] : undefined;
  const parsed =
    data !== undefined && isRecord(data['parsed']) ? data['parsed'] : undefined;
  const info =
    parsed !== undefined && isRecord(parsed['info']) ? parsed['info'] : undefined;
  const tokenAmount =
    info !== undefined && isRecord(info['tokenAmount'])
      ? info['tokenAmount']
      : undefined;
  if (tokenAmount === undefined || typeof tokenAmount['amount'] !== 'string') {
    return null;
  }
  return tokenAmount['amount'].length <= 1_000 &&
    /^[0-9]+$/.test(tokenAmount['amount'])
    ? tokenAmount['amount']
    : null;
}

function unavailable(reason: string): TxSimulationResult {
  return { status: 'unavailable', chain: 'sol', reason };
}

/** The `result` object of a JSON-RPC envelope, or null when absent. */
function rpcResult(raw: unknown): Record<string, unknown> | null {
  if (!isRecord(raw)) return null;
  const result = raw['result'];
  return isRecord(result) ? result : null;
}

function rawRevertDataOf(err: unknown): string | undefined {
  if (err === null || err === undefined) return undefined;
  try {
    // Iter49: bound the stringify walk itself — node count,
    // array length and string length — not only the slice.
    let nodes = 0;
    const text = JSON.stringify(err, (_key, value: unknown) => {
      nodes += 1;
      if (nodes > 1_000) return undefined;
      if (typeof value === 'string') return value.slice(0, 500);
      if (Array.isArray(value)) return value.slice(0, 32);
      return value;
    });
    if (text === undefined) return undefined;
    return text.length > MAX_RAW_REVERT_DATA_LENGTH
      ? text.slice(0, MAX_RAW_REVERT_DATA_LENGTH)
      : text;
  } catch {
    return undefined;
  }
}

/**
 * The revert reason from the simulation logs: the first log line
 * that reports a failure, e.g. 'insufficient funds' or a program
 * error. When the logs carry no reason, the plain fallback.
 */
function revertReason(logs: unknown, err: unknown): TxSimulationResult {
  let reason: string | null = null;
  if (Array.isArray(logs)) {
    // Iter49: cap the log walk and each line before the regex.
    for (const line of logs.slice(0, 1_000)) {
      if (
        typeof line === 'string' &&
        line.length <= 4_096 &&
        /failed|error/i.test(line)
      ) {
        reason = line;
        break;
      }
    }
  }
  if (reason === null) {
    return {
      status: 'revert',
      chain: 'sol',
      reason: REVERT_FALLBACK_REASON,
      rawRevertData: rawRevertDataOf(err),
    };
  }
  const trimmed =
    reason.length > MAX_REVERT_REASON_LENGTH
      ? reason.slice(0, MAX_REVERT_REASON_LENGTH)
      : reason;
  return {
    status: 'revert',
    chain: 'sol',
    reason: trimmed,
    rawRevertData: rawRevertDataOf(err),
  };
}

/**
 * Simulate one Solana send and report what the recipient would
 * actually receive. Builds the exact unsigned transaction the send
 * flow will sign (fresh recent blockhash, fee payer = sender), runs
 * it through `simulateTransaction` with sigVerify: false and the
 * sender + recipient accounts requested as jsonParsed, and returns
 * the observed recipient balance change.
 *
 * Never throws for an RPC failure: RPC errors, timeouts and
 * unparseable responses are status 'unavailable'. Invalid input is
 * 'unavailable' too — the caller passed a send that cannot be built,
 * not a transaction the chain rejected.
 */
export async function simulateSolanaSend(
  input: SimulateSolanaSendInput,
): Promise<TxSimulationResult> {
  const timeoutMs =
    typeof input.timeoutMs === 'number' &&
    Number.isFinite(input.timeoutMs) &&
    input.timeoutMs > 0
      ? Math.min(input.timeoutMs, 60_000)
      : SOL_SIMULATION_TIMEOUT_MS;
  try {
    return await withDeadline(runSolanaSimulation(input, timeoutMs), timeoutMs);
  } catch (error: unknown) {
    if (error instanceof Error && error.message === 'Solana simulation timed out.') {
      return unavailable(SIMULATION_TIMEOUT_REASON);
    }
    return unavailable(SIMULATION_FAILED_REASON);
  }
}

async function runSolanaSimulation(
  input: SimulateSolanaSendInput,
  timeoutMs: number,
): Promise<TxSimulationResult> {
  if (!isSolanaAddress(input.from) || !isSolanaAddress(input.to)) {
    return unavailable('Invalid Solana sender or recipient address.');
  }
  if (
    input.amountBaseUnits.length > 1_000 ||
    !/^[0-9]+$/.test(input.amountBaseUnits) ||
    BigInt(input.amountBaseUnits) <= 0n
  ) {
    return unavailable('Amount must be a positive integer in base units.');
  }
  if (input.kind === 'token') {
    if (input.mint === undefined || !isSolanaAddress(input.mint)) {
      return unavailable('Invalid Solana token mint address.');
    }
    if (
      input.decimals === undefined ||
      !Number.isSafeInteger(input.decimals) ||
      input.decimals < 0 ||
      input.decimals > 255
    ) {
      return unavailable('Token decimals must be an integer between 0 and 255.');
    }
  }

  const transport = input.transport ?? httpFetchTransport;
  const urls = resolveEndpoints(input.rpcUrls, resolveRpcEndpoints('sol'));

  // Fresh recent blockhash, like the adapter's getTxInputs
  // (getLatestBlockhash) that the send flow signs against.
  let blockhash: string;
  try {
    const raw = await solanaRpc(transport, urls, 'getLatestBlockhash', [], timeoutMs);
    const result = rpcResult(raw);
    const value = result !== null ? result['value'] : undefined;
    const candidate =
      isRecord(value) && typeof value['blockhash'] === 'string'
        ? value['blockhash']
        : null;
    if (candidate === null) {
      return unavailable('The Solana network returned an invalid blockhash.');
    }
    const decoded = decodeBase58(candidate);
    if (decoded === null || decoded.length !== 32) {
      return unavailable('The Solana network returned an invalid blockhash.');
    }
    blockhash = candidate;
  } catch {
    return unavailable(RPC_UNREACHABLE_REASON);
  }

  const fromKey = new SolPublicKey(input.from);
  const toKey = new SolPublicKey(input.to);

  // Pre-simulation recipient balance, and — for SPL — whether the
  // recipient token account already exists. The same getAccountInfo
  // read answers both: a present-but-null value is the RPC's
  // no-account signal (an exact zero, and the transaction must create
  // the account); a missing value key is a malformed answer.
  let preRecipientAmount: string;
  let recipientAtaExists = false;
  let senderAta: string | null = null;
  let recipientAta: string | null = null;
  if (input.kind === 'native') {
    try {
      const raw = await solanaRpc(transport, urls, 'getBalance', [input.to], timeoutMs);
      const result = rpcResult(raw);
      const value = result !== null ? result['value'] : undefined;
      const parsed = value === undefined ? null : parseBaseUnitsValue(value);
      if (parsed === null) {
        return unavailable('The Solana network returned an invalid balance.');
      }
      preRecipientAmount = parsed;
    } catch {
      return unavailable(RPC_UNREACHABLE_REASON);
    }
  } else {
    senderAta = deriveAssociatedTokenAddress(input.from, input.mint as string);
    recipientAta = deriveAssociatedTokenAddress(input.to, input.mint as string);
    if (senderAta === null || recipientAta === null) {
      return unavailable('Invalid Solana token account address.');
    }
    try {
      const raw = await solanaRpc(
        transport,
        urls,
        'getAccountInfo',
        [recipientAta, { encoding: 'jsonParsed' }],
        timeoutMs,
      );
      const result = rpcResult(raw);
      if (result === null || !('value' in result)) {
        return unavailable('The Solana network returned an invalid balance.');
      }
      const value = result['value'];
      if (value === null) {
        preRecipientAmount = '0';
        recipientAtaExists = false;
      } else if (isRecord(value)) {
        const parsed = parseTokenAmountFromAccount(value);
        if (parsed === null) {
          return unavailable('The Solana network returned an invalid balance.');
        }
        preRecipientAmount = parsed;
        recipientAtaExists = true;
      } else {
        return unavailable('The Solana network returned an invalid balance.');
      }
    } catch {
      return unavailable(RPC_UNREACHABLE_REASON);
    }
  }

  // The exact unsigned transaction the send flow will sign:
  // signSolOffline builds one SystemProgram.transfer; signSplOffline
  // builds TransferChecked, creating the recipient token account
  // first when it is missing. Only the signing step is skipped.
  const transaction = new SolTransaction({
    feePayer: fromKey,
    recentBlockhash: blockhash,
  });
  try {
    if (input.kind === 'native') {
      transaction.add(
        solSystemTransferInstruction(fromKey, toKey, BigInt(input.amountBaseUnits)),
      );
    } else {
      const mintKey = new SolPublicKey(input.mint as string);
      const senderAtaKey = new SolPublicKey(senderAta as string);
      const recipientAtaKey = new SolPublicKey(recipientAta as string);
      if (!recipientAtaExists) {
        transaction.add(
          createAssociatedTokenAccountInstruction(
            fromKey,
            recipientAtaKey,
            toKey,
            mintKey,
          ),
        );
      }
      transaction.add(
        createTransferCheckedInstruction(
          senderAtaKey,
          mintKey,
          recipientAtaKey,
          fromKey,
          BigInt(input.amountBaseUnits),
          input.decimals as number,
        ),
      );
    }
  } catch {
    return unavailable('Amount is too large for a Solana transfer.');
  }

  // Accounts whose post-simulation state the response must carry:
  // the two system accounts for SOL, the two associated token
  // accounts for SPL — in the same order the balances are read back.
  const accountAddresses =
    input.kind === 'native'
      ? [input.from, input.to]
      : [senderAta as string, recipientAta as string];
  const recipientAccountIndex = 1;

  let simValue: Record<string, unknown>;
  try {
    const unsignedBase64 = bytesToBase64(
      serializeUnsignedSolTransaction(transaction),
    );
    const raw = await solanaRpc(
      transport,
      urls,
      'simulateTransaction',
      [
        unsignedBase64,
        {
          sigVerify: false,
          commitment: 'processed',
          encoding: 'base64',
          accounts: { encoding: 'jsonParsed', addresses: accountAddresses },
        },
      ],
      timeoutMs,
    );
    const result = rpcResult(raw);
    const value = result !== null ? result['value'] : undefined;
    if (!isRecord(value) || !('err' in value)) {
      return unavailable(
        'The Solana simulation returned a response that could not be read.',
      );
    }
    simValue = value;
  } catch {
    return unavailable(RPC_UNREACHABLE_REASON);
  }

  const err = simValue['err'];
  if (err !== null && err !== undefined) {
    return revertReason(simValue['logs'], err);
  }

  const accounts = simValue['accounts'];
  if (
    !Array.isArray(accounts) ||
    accounts.length <= recipientAccountIndex ||
    accounts.length > 1_000
  ) {
    return unavailable(
      'The simulation succeeded but the resulting balance could not be read.',
    );
  }
  const postAccount = accounts[recipientAccountIndex];
  let postRecipientAmount: string | null = null;
  if (input.kind === 'native') {
    postRecipientAmount =
      isRecord(postAccount) && postAccount['lamports'] !== undefined
        ? parseBaseUnitsValue(postAccount['lamports'])
        : null;
  } else {
    postRecipientAmount =
      postAccount === null ? null : parseTokenAmountFromAccount(postAccount);
  }
  if (postRecipientAmount === null) {
    return unavailable(
      'The simulation succeeded but the resulting balance could not be read.',
    );
  }

  const observed = BigInt(postRecipientAmount) - BigInt(preRecipientAmount);
  const result: Extract<TxSimulationResult, { status: 'ok' }> = {
    status: 'ok',
    chain: 'sol',
    kind: input.kind,
    amountBaseUnits: input.amountBaseUnits,
    recipient: input.to,
    approvalsChange: 'none',
    observedRecipientAmountBaseUnits: observed.toString(),
  };
  if (input.kind === 'token' && !recipientAtaExists) {
    result.note =
      'The recipient token account does not exist yet. This transaction creates it.';
  }
  return result;
}
