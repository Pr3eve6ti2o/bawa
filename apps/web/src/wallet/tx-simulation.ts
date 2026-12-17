/**
 * Pre-send transaction simulation — EVM leg (G-02, audit-redo Phase 5,
 * top pick).
 *
 * The review screen runs this before the user signs, so a send that
 * would revert on-chain is caught first and a send that can execute is
 * confirmed — instead of the user discovering the revert after paying
 * gas. Read-only throughout: one `eth_call`, no signing, no broadcast,
 * no funds moved.
 *
 * CALLER CONTRACT — callers pass the EXACT call the send will sign:
 * - Native send: `{ to: recipient, data: '0x', value: amount }`.
 * - ERC-20 send: `{ to: tokenContract, data: buildErc20TransferData(recipient, amount), value: '0' }`.
 *   Build the calldata with `buildErc20TransferData` from
 *   `wallet/send.ts` — never re-encode it here. `value` and
 *   `gasLimitBaseUnits` are decimal base-unit strings (a `0x` hex
 *   quantity is also accepted for `value`); they are converted to hex
 *   for the RPC call, and the result reports decimal base units.
 *
 * WHAT THE SIMULATION CAN PROVE — and what it cannot:
 * - A successful `eth_call` proves the call executes against the
 *   latest block at call time: no revert, and for ERC-20 transfers a
 *   `true` return (or an empty return from non-standard tokens such
 *   as USDT, which return nothing). The amounts in an `ok` result are
 *   the preview's expected figures, confirmed executable by that
 *   successful simulation.
 * - It CANNOT prove observed balance changes: this is a plain
 *   `eth_call` — no `debug_traceCall` (public RPCs disable it), so
 *   nothing here traces state diffs. `observedRecipientAmountBaseUnits`
 *   is therefore never set on the EVM leg (Solana fills it from its
 *   post-simulation account state).
 * - It CANNOT guarantee the real send succeeds: chain state moves
 *   between simulation and broadcast (balance, nonce, prices), the
 *   real send's gas limit may differ from the simulated one, and a
 *   contract can behave differently in a call than in a transaction
 *   (rare for plain transfers, but possible). A successful simulation
 *   is a green light, not a guarantee.
 * - A failed or unanswered simulation NEVER fakes an `ok`: it returns
 *   `unavailable`, and the review warns honestly instead of blocking.
 *   Only a positive revert finding blocks signing.
 *
 * REVERT REASONS — `eth_call` reverting means the transaction WOULD
 * revert. The reason is parsed, in order, from the ABI-encoded
 * `Error(string)` data (selector `0x08c379a0`), the `Panic(uint256)`
 * data (selector `0x4e487b71`, mapped to plain language where known),
 * and the error message (`execution reverted: X`, `revert X`,
 * `reverted with reason string "X"`). Anything unparseable falls back
 * to the generic revert reason, with the raw data kept when present.
 * Note: the shared JSON-RPC client (`evmClientForChain`) turns a
 * JSON-RPC error envelope into a plain `Error(message)` and drops the
 * envelope's `error.data`, so on that path only message-based reasons
 * survive; the data-decoding path fires when the client preserves
 * `data` (for example a viem client, or a mock in tests).
 */

import { hexToBytes } from 'viem';
import type { ChainId } from './chains';
import { evmClientForChain, type EvmRpcClient } from './adapters/token-balances';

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

export interface EvmSendCallInput {
  chain: ChainId;
  from: string;
  to: string;
  data: string;
  value: string;
  gasLimitBaseUnits?: string;
  evmClient?: EvmRpcClient;
}

/** Bound on the whole simulation round-trip (the RPC client already
 * times out each attempt at 10 s; this bounds the full sweep). */
const SIMULATION_TIMEOUT_MS = 10_000;

/** ERC-20 `transfer(address,uint256)` selector. */
const ERC20_TRANSFER_SELECTOR = 'a9059cbb';
/** `Error(string)` selector. */
const ERROR_STRING_SELECTOR = '08c379a0';
/** `Panic(uint256)` selector. */
const PANIC_SELECTOR = '4e487b71';

const GENERIC_REVERT_REASON = 'The transaction would revert on-chain.';
const FALSE_RETURN_REASON =
  'The token transfer would return false — the tokens would not move.';
const NETWORK_UNAVAILABLE_REASON = 'The network did not answer the simulation check.';
const TIMEOUT_REASON = 'The simulation check timed out before the network answered.';
const UNREADABLE_RESPONSE_REASON =
  'The network returned a response the simulation could not read.';
const UNSUPPORTED_CALL_REASON = 'The simulation cannot check this call type.';
const UNREADABLE_AMOUNT_REASON = 'The simulation could not read the send amount.';
const OK_NOTE =
  'The simulation confirmed this call can execute. The amounts shown are the expected figures from the send preview.';

/** Known Solidity panic codes, in plain language. */
const PANIC_REASONS: Record<string, string> = {
  '01': 'The contract hit an assertion failure.',
  '11': 'The contract hit an arithmetic overflow.',
  '12': 'The contract divided by zero.',
  '21': 'The contract hit an invalid enum value.',
  '22': 'The contract hit a badly encoded storage byte array.',
  '31': 'The contract popped an empty array.',
  '32': 'The contract accessed an array out of bounds.',
  '41': 'The contract ran out of memory.',
  '51': 'The contract called a function that cannot receive funds.',
};

/** Decimal base units, or null when the value is not a number. Accepts
 * a decimal string or a `0x` hex quantity. */
function normalizeDecimalAmount(value: string): string | null {
  // Iter49: 1,000-character bound before trim, regex or BigInt.
  if (value.length > 1_000) return null;
  const trimmed = value.trim();
  if (!/^0x[0-9a-fA-F]+$/.test(trimmed) && !/^[0-9]+$/.test(trimmed)) return null;
  try {
    return BigInt(trimmed).toString(10);
  } catch {
    return null;
  }
}

/** Decimal base units as a `0x` hex quantity for the RPC call. */
function toHexQuantity(decimalBaseUnits: string): string {
  return `0x${BigInt(decimalBaseUnits).toString(16)}`;
}

/** One 32-byte ABI word from a hex string (no `0x`), or null when the
 * slice is missing or malformed. */
function wordAt(hex: string, byteOffset: number): bigint | null {
  const chunk = hex.slice(byteOffset * 2, byteOffset * 2 + 64);
  if (chunk.length !== 64 || !/^[0-9a-f]+$/.test(chunk)) return null;
  return BigInt(`0x${chunk}`);
}

/** Decode an ERC-20 `transfer(address,uint256)` calldata into the
 * recipient and amount it would move, or null when the data is not a
 * well-formed transfer call. */
function decodeTransferCalldata(data: string): {
  recipient: string;
  amountBaseUnits: string;
} | null {
  // Iter49: a transfer call is exactly 136 hex chars (138
  // with 0x); never lowercase an unbounded calldata whole.
  if (data.length > 138) return null;
  const clean = data.toLowerCase().replace(/^0x/, '');
  if (!clean.startsWith(ERC20_TRANSFER_SELECTOR)) return null;
  if (clean.length !== 8 + 64 + 64) return null;
  const recipientWord = clean.slice(8, 72);
  const amountWord = clean.slice(72, 136);
  if (!/^[0-9a-f]{64}$/.test(recipientWord) || !/^[0-9a-f]{64}$/.test(amountWord)) {
    return null;
  }
  // The recipient is the low 20 bytes of the first word; the high
  // bytes must be zero (a plain address, as buildErc20TransferData
  // encodes it).
  if (recipientWord.slice(0, 24) !== '0'.repeat(24)) return null;
  return {
    recipient: `0x${recipientWord.slice(24)}`,
    amountBaseUnits: BigInt(`0x${amountWord}`).toString(10),
  };
}

/** Decode ABI-encoded `Error(string)` revert data, or null when the
 * data is not a well-formed `Error(string)` payload. */
function decodeErrorString(data: string): string | null {
  // Iter49: the decoded reason caps at 10,000 bytes, so a
  // longer payload can never decode; bound before folding.
  if (data.length > 25_000) return null;
  const clean = data.toLowerCase().replace(/^0x/, '');
  if (!clean.startsWith(ERROR_STRING_SELECTOR)) return null;
  const body = clean.slice(8);
  const offset = wordAt(body, 0);
  const length = wordAt(body, 32);
  if (offset === null || length === null) return null;
  const offsetNum = Number(offset);
  const lengthNum = Number(length);
  if (!Number.isSafeInteger(offsetNum) || !Number.isSafeInteger(lengthNum)) return null;
  if (offsetNum < 32 || lengthNum > 10000) return null;
  const start = (offsetNum + 32) * 2;
  const end = start + lengthNum * 2;
  if (end > body.length) return null;
  try {
    return new TextDecoder().decode(hexToBytes(`0x${body.slice(start, end)}`));
  } catch {
    return null;
  }
}

/** Decode ABI-encoded `Panic(uint256)` revert data into plain
 * language, or null when the data is not a well-formed panic. */
function decodePanic(data: string): string | null {
  if (data.length > 74) return null;
  const clean = data.toLowerCase().replace(/^0x/, '');
  if (!clean.startsWith(PANIC_SELECTOR)) return null;
  const code = wordAt(clean.slice(8), 0);
  if (code === null) return null;
  const codeHex = code.toString(16).padStart(2, '0');
  return (
    PANIC_REASONS[codeHex] ?? `The contract hit an internal error (panic code 0x${codeHex}).`
  );
}

/** The `message`, `data` and JSON-RPC `code` of a thrown error,
 * following viem's `cause` nesting (the raw RPC error lives there). */
interface CollectedError {
  message: string;
  data?: string;
  code?: number;
}

function readErrorFields(value: unknown, out: CollectedError, depth: number): void {
  if (depth > 3) return;
  if (typeof value === 'string') {
    // Iter49: retain only a bounded head for scanning.
    if (out.message === '') out.message = value.slice(0, 8_192);
    return;
  }
  if (typeof value !== 'object' || value === null) return;
  const record = value as Record<string, unknown>;
  if (out.message === '' && typeof record['message'] === 'string') {
    out.message = record['message'].slice(0, 8_192);
  }
  if (out.data === undefined && typeof record['data'] === 'string') {
    out.data = record['data'].slice(0, 25_000);
  }
  if (out.code === undefined && typeof record['code'] === 'number') {
    out.code = record['code'];
  }
  if (record['cause'] !== undefined) readErrorFields(record['cause'], out, depth + 1);
}

/** First long `0x` hex run in a message, if any (some clients embed
 * the revert data in the message text). */
function findHexDataInMessage(message: string): string | undefined {
  const match = /0x[0-9a-fA-F]{10,}/.exec(message);
  return match === null ? undefined : match[0];
}

function isRevertSignal(info: CollectedError, revertData: string | undefined): boolean {
  if (info.code === 3) return true;
  if (revertData !== undefined) {
    const clean = revertData.toLowerCase();
    if (clean.startsWith(`0x${ERROR_STRING_SELECTOR}`) || clean.startsWith(`0x${PANIC_SELECTOR}`)) {
      return true;
    }
  }
  return /revert/i.test(info.message);
}

/** First line of a reason, trimmed, quotes stripped, length-capped. */
function cleanReason(raw: string): string {
  // Iter49: first line by index, never split the whole string.
  const newline = raw.indexOf('\n');
  const firstLine = newline === -1 ? raw : raw.slice(0, newline);
  const trimmed = firstLine.trim().replace(/^["']|["']$/g, '');
  // Iter60: the cap never ends on half a surrogate pair.
  if (trimmed.length <= 300) return trimmed;
  const sliced = trimmed.slice(0, 300);
  const last = sliced.charCodeAt(sliced.length - 1);
  const whole =
    last >= 0xd800 && last <= 0xdbff ? sliced.slice(0, -1) : sliced;
  return `${whole}…`;
}

function reasonFromMessage(message: string): string | undefined {
  const patterns = [
    /execution reverted:\s*([^\n]+)/i,
    /reverted with reason string\s*["']([^"'\n]+)["']/i,
    /\brevert\s+([^\n]+)/i,
  ];
  for (const pattern of patterns) {
    const match = pattern.exec(message);
    if (match !== null && match[1] !== undefined) {
      const reason = cleanReason(match[1]);
      if (reason !== '') return reason;
    }
  }
  return undefined;
}

function reasonFromRevert(message: string, revertData: string | undefined): string {
  if (revertData !== undefined) {
    const decoded = decodeErrorString(revertData) ?? decodePanic(revertData);
    if (decoded !== null && decoded !== '') return decoded;
  }
  return reasonFromMessage(message) ?? GENERIC_REVERT_REASON;
}

function classifyError(error: unknown, chain: ChainId): TxSimulationResult {
  const info: CollectedError = { message: '' };
  readErrorFields(error, info, 0);
  const rawData = info.data !== undefined && info.data !== '' && info.data !== '0x' ? info.data : undefined;
  const revertData = rawData ?? findHexDataInMessage(info.message);
  if (isRevertSignal(info, revertData)) {
    return {
      status: 'revert',
      chain,
      reason: reasonFromRevert(info.message, revertData),
      ...(revertData !== undefined ? { rawRevertData: revertData } : {}),
    };
  }
  return { status: 'unavailable', chain, reason: NETWORK_UNAVAILABLE_REASON };
}

/** The ERC-20 transfer return value: `true` (moved), `false`
 * (returned false — the tokens would not move), `empty` (no return
 * data — non-standard tokens such as USDT return nothing), or
 * `unparseable` (a return the simulation cannot read). */
function checkTokenReturn(raw: string): 'true' | 'false' | 'empty' | 'unparseable' {
  if (raw.length > 66) return 'unparseable';
  const clean = raw.toLowerCase().replace(/^0x/, '');
  if (clean === '') return 'empty';
  if (clean.length !== 64 || !/^[0-9a-f]{64}$/.test(clean)) return 'unparseable';
  const value = BigInt(`0x${clean}`);
  if (value === 0n) return 'false';
  if (value === 1n) return 'true';
  return 'unparseable';
}

/**
 * Simulate an EVM send with a read-only `eth_call` of the exact call
 * the send will sign (see the module comment for the caller contract).
 * Never throws for an RPC failure: a revert becomes `revert`, anything
 * else the simulation cannot answer becomes `unavailable`. Never fakes
 * an `ok`.
 */
export async function simulateEvmSendCall(
  input: EvmSendCallInput,
): Promise<TxSimulationResult> {
  const { chain } = input;
  // Iter49: only a native send or an exact transfer call is
  // supported; never lowercase unbounded calldata whole.
  const data =
    input.data.length <= 138 ? input.data.toLowerCase() : 'oversized';
  const isNative = data === '' || data === '0x';
  const transfer = isNative ? null : decodeTransferCalldata(data);
  if (!isNative && transfer === null) {
    return { status: 'unavailable', chain, reason: UNSUPPORTED_CALL_REASON };
  }
  const amountBaseUnits = isNative
    ? normalizeDecimalAmount(input.value)
    : transfer?.amountBaseUnits ?? null;
  const recipient = isNative ? input.to : (transfer?.recipient ?? '');
  if (amountBaseUnits === null) {
    return { status: 'unavailable', chain, reason: UNREADABLE_AMOUNT_REASON };
  }

  const callParams: {
    from: string;
    to: string;
    data: string;
    value: string;
    gas?: string;
  } = {
    from: input.from,
    to: input.to,
    data: input.data,
    value: toHexQuantity(amountBaseUnits),
  };
  if (input.gasLimitBaseUnits !== undefined) {
    const gasDecimal = normalizeDecimalAmount(input.gasLimitBaseUnits);
    if (gasDecimal !== null) callParams.gas = toHexQuantity(gasDecimal);
  }

  const client = input.evmClient ?? evmClientForChain(chain);
  let timer: ReturnType<typeof setTimeout> | undefined;
  let timedOut = false;
  try {
    const timeout = new Promise<never>((_resolve, reject) => {
      timer = setTimeout(() => {
        timedOut = true;
        reject(new Error('Simulation timed out.'));
      }, SIMULATION_TIMEOUT_MS);
    });
    const raw = await Promise.race([
      client.request({ method: 'eth_call', params: [callParams, 'latest'] }),
      timeout,
    ]);
    if (typeof raw !== 'string') {
      return { status: 'unavailable', chain, reason: UNREADABLE_RESPONSE_REASON };
    }
    if (!isNative) {
      const tokenReturn = checkTokenReturn(raw);
      if (tokenReturn === 'false') {
        return { status: 'revert', chain, reason: FALSE_RETURN_REASON };
      }
      if (tokenReturn === 'unparseable') {
        return { status: 'unavailable', chain, reason: UNREADABLE_RESPONSE_REASON };
      }
    }
    return {
      status: 'ok',
      chain,
      kind: isNative ? 'native' : 'token',
      amountBaseUnits,
      recipient,
      approvalsChange: 'none',
      note: OK_NOTE,
    };
  } catch (error) {
    if (timedOut) {
      return { status: 'unavailable', chain, reason: TIMEOUT_REASON };
    }
    return classifyError(error, chain);
  } finally {
    if (timer !== undefined) clearTimeout(timer);
  }
}
