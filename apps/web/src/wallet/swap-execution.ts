// Swap execution — swap-execution lane, 2026-11-29.
//
// The engine behind the Swap screen's execution card: turn a live
// quote's provider transaction into a signed, broadcast, confirmed
// swap. Flow, in order:
//
//   quote -> allowance check (ERC-20 from-token only) -> approval
//   transaction where the allowance is short (exact amount, shown
//   and confirmed) -> sign the swap transaction offline with the
//   vault key -> broadcast through the chain's mainnet adapter ->
//   poll for confirmation.
//
// Nothing here touches a mnemonic or a private key — signing lives
// in wallet/send.ts (`signEvmCalldataOffline`), broadcast in
// `broadcastSigned`, both behind the send flow's guards (a
// test-marked account never broadcasts; a devnet adapter is
// refused). This module only builds and validates the transactions
// those functions sign and send, and reads the allowance and the
// confirmation. The amounts are the providers' own figures, never
// invented; a provider transaction that fails validation is refused
// here, before any key is used.
import { isRecord, ownValue } from './guards';
import { isBoundSwapCalldata } from './swap-calldata';
import type { ChainId } from '../engine/boundary';
import { lookupTransaction } from './tracker';
import { evmClientForChain } from './adapters/token-balances';
import type { SwapExecutionRequest } from './swap-quotes';
import type { VeloraExecutionRequest } from './velora-quotes';

/**
 * One ready-to-sign EVM swap transaction, normalised from either
 * provider (LI.FI's transactionRequest or Velora's buildTx).
 * `gasPriceBaseUnits` may be null when the provider did not quote
 * one — the screen fills it from the adapter's live fee tiers
 * before signing, exactly like the send flow's tier price.
 */
export interface ExecutableSwapTx {
  /** Router/bridge contract the transaction calls. */
  to: string;
  /** Native value the transaction carries, in the source chain's smallest units. */
  valueBaseUnits: string;
  /** Calldata the router executes. */
  data: string;
  /** Gas limit the provider estimated. */
  gasLimitBaseUnits: string;
  /** Gas price the provider quoted, or null. */
  gasPriceBaseUnits: string | null;
  /** EVM chain id the provider priced for, or null when it did not report one. */
  chainId: number | null;
  /** Sender the provider priced for, or null when it did not report one. */
  from: string | null;
}

/** The swap the screen reviewed, against which a provider transaction is checked. */
export interface SwapExecutionExpectation {
  /** EVM chain id of the source chain. */
  chainId?: number;
  /** Sender address on the source chain. */
  fromAddress?: string;
  /** Native value the transaction must carry ('0' for an ERC-20 from-token). */
  valueBaseUnits?: string;
  /** Router the review approved (execution-time re-check only). */
  to?: string;
  /** Reviewed source amount, base units (calldata presence re-check). */
  fromAmountBaseUnits?: string;
  /** Reviewed minimum received, base units (calldata presence re-check). */
  toAmountMinBaseUnits?: string;
  /** Reviewed recipient (calldata presence re-check, EVM only). */
  recipient?: string;
  /**
   * A037: the reviewed maximum network fee (gasPrice x
   * gasLimit, wei). A fresh transaction whose maximum fee
   * exceeds the reviewed maximum is refused, so a re-quote
   * cannot quietly sign at a higher fee than was reviewed.
   */
  maxFeeBaseUnits?: string;
}

/** Smallest gas limit a swap transaction may carry (a plain transfer). */
export const SWAP_MIN_GAS_LIMIT = 21_000n;
/** Largest gas limit a swap transaction may carry (above any real swap). */
export const SWAP_MAX_GAS_LIMIT = 10_000_000n;
/**
 * A037: largest gas price a provider swap transaction may
 * carry (1,000 gwei). Above every sustained mainnet/L2 fee
 * market; a provider figure past it is a defect or an
 * attack, never a fee to sign. The reviewed-maximum compare
 * (maxFeeBaseUnits) is the tighter, per-swap bound.
 */
export const SWAP_MAX_GAS_PRICE_WEI = 1_000_000_000_000n;

function isEvmAddress(value: unknown): value is string {
  return typeof value === 'string' && /^0x[0-9a-fA-F]{40}$/.test(value);
}

function isHexData(value: unknown): value is string {
  // Iter49: bound calldata before the regex and retention
  // (100 KB, as in the quote parsers).
  return (
    typeof value === 'string' &&
    value.length <= 200_002 &&
    /^0x([0-9a-fA-F]{2})*$/.test(value)
  );
}

function asDecimalString(value: unknown): string | null {
  // Iter49: 1,000-digit bound before the regex, retention
  // and the gas-limit BigInt band check below.
  if (
    typeof value === 'string' &&
    value.length <= 1_000 &&
    /^\d+$/.test(value)
  ) {
    return value;
  }
  if (typeof value === 'number' && Number.isSafeInteger(value) && value >= 0) {
    return String(value);
  }
  return null;
}

/**
 * Normalise a provider execution request into the transaction the
 * signer takes, or null when it fails validation. The checks are
 * the safety net between the provider and the key: a bad `to`, a
 * non-hex `data`, a non-decimal value, or a gas limit outside the
 * sane band refuses here — the screen then says the quote cannot
 * be executed instead of signing a transaction it cannot vouch for.
 */
export function normalizeSwapExecution(
  request: SwapExecutionRequest | VeloraExecutionRequest,
  expected?: SwapExecutionExpectation,
): ExecutableSwapTx | null {
  if (!isRecord(request)) return null;
  // B18 (EIP-7702): a type-4 transaction or an authorisation
  // list delegates the account to contract code with one
  // signature. Swap execution never builds one, and a
  // provider request carrying either is refused whole.
  const authList = ownValue(request, 'authorizationList');
  const accessList = ownValue(request, 'accessList');
  const txType = ownValue(request, 'type');
  // Wave 2: any present authorisation/access list refuses,
  // whatever its shape — a non-array list is a provider
  // defect, not an absent one — and the type-4 spellings a
  // JSON provider can emit all refuse.
  if (
    (authList !== undefined && authList !== null) ||
    (accessList !== undefined && accessList !== null) ||
    txType === 4 ||
    txType === '4' ||
    txType === '0x4' ||
    txType === '0x04' ||
    txType === 'eip7702'
  ) {
    return null;
  }
  const to = ownValue(request, 'to');
  const data = ownValue(request, 'data');
  if (!isEvmAddress(to) || !isHexData(data)) return null;
  // Lane B/H2: execution-time calldata re-check with the reviewed
  // amount/recipient, not shape alone — an empty, selector-only,
  // ERC-20 approve/transfer (top-level or nested), or
  // stranger-paying payload never reaches the signer, whatever
  // the quote parser allowed.
  if (
    !isBoundSwapCalldata(data, {
      fromAmountBaseUnits: expected?.fromAmountBaseUnits,
      toAmountMinBaseUnits: expected?.toAmountMinBaseUnits,
      recipient: expected?.recipient,
    })
  ) {
    return null;
  }
  const value = asDecimalString(ownValue(request, 'valueBaseUnits'));
  if (value === null) return null;
  // Phase 4 (3A F6): the provider transaction must match the swap it
  // executes. A provider mix-up that changed the chain, the sender,
  // the native value or (at execution time) the router is refused
  // here, before any key is used — previously only the fresh
  // toAmountMin was checked.
  const requestChainId =
    typeof ownValue(request, 'chainId') === 'number'
      ? (ownValue(request, 'chainId') as number)
      : null;
  const requestFrom = ownValue(request, 'from');
  const from =
    typeof requestFrom === 'string' && isEvmAddress(requestFrom)
      ? requestFrom
      : null;
  // A031 wave 2: absent-pass is closed. When the review
  // names the chain/sender, a provider request that omits
  // either (or carries an unparseable sender) refuses —
  // omission is not agreement. Quote parsers that cannot
  // name chain/from stay display-only at review time by
  // not passing an expectation; execution always passes one.
  if (
    expected?.chainId !== undefined &&
    requestChainId !== expected.chainId
  ) {
    return null;
  }
  if (
    expected?.fromAddress !== undefined &&
    (from === null ||
      from.toLowerCase() !== expected.fromAddress.toLowerCase())
  ) {
    return null;
  }
  if (
    expected?.valueBaseUnits !== undefined &&
    value !== expected.valueBaseUnits
  ) {
    return null;
  }
  if (
    expected?.to !== undefined &&
    to.toLowerCase() !== expected.to.toLowerCase()
  ) {
    return null;
  }
  const gasLimit = asDecimalString(ownValue(request, 'gasLimitBaseUnits'));
  if (gasLimit === null) return null;
  let gasLimitBig: bigint;
  try {
    gasLimitBig = BigInt(gasLimit);
  } catch {
    return null;
  }
  if (gasLimitBig < SWAP_MIN_GAS_LIMIT || gasLimitBig > SWAP_MAX_GAS_LIMIT) {
    return null;
  }
  const gasPrice = asDecimalString(ownValue(request, 'gasPriceBaseUnits'));
  // A037 wave 2: a fresh request with no gas price cannot
  // be compared with the reviewed maximum, so it refuses
  // and the user re-reviews instead of tier-filling past
  // the reviewed fee.
  if (gasPrice === null && expected?.maxFeeBaseUnits !== undefined) {
    return null;
  }
  if (gasPrice !== null) {
    let gasPriceBig: bigint;
    try {
      gasPriceBig = BigInt(gasPrice);
    } catch {
      return null;
    }
    if (gasPriceBig <= 0n || gasPriceBig > SWAP_MAX_GAS_PRICE_WEI) {
      return null;
    }
    if (expected?.maxFeeBaseUnits !== undefined) {
      if (!/^\d+$/.test(expected.maxFeeBaseUnits)) return null;
      if (gasPriceBig * gasLimitBig > BigInt(expected.maxFeeBaseUnits)) {
        return null;
      }
    }
  }
  return {
    to,
    valueBaseUnits: value,
    data,
    gasLimitBaseUnits: gasLimit,
    gasPriceBaseUnits: gasPrice,
    chainId: requestChainId ?? expected?.chainId ?? null,
    from: from ?? expected?.fromAddress ?? null,
  };
}

// ERC-20 function selectors (first 4 bytes of keccak256(signature)).
const ALLOWANCE_SELECTOR = '0xdd62ed3e';
const APPROVE_SELECTOR = '0x095ea7b3';

/** 20-byte address hex (no 0x) left-padded to a 32-byte ABI word. */
function paddedAddress(address: string): string {
  return address.toLowerCase().replace(/^0x/, '').padStart(64, '0');
}

/** 32-byte big-endian word for an unsigned decimal amount. */
function paddedAmount(amountBaseUnits: string): string {
  return BigInt(amountBaseUnits).toString(16).padStart(64, '0');
}

/**
 * ERC-20 allowance(owner, spender) calldata, encoded by hand (the
 * repo's raw-calldata style — see adapters/token-balances.ts).
 * Throws on a bad address or amount.
 */
export function buildErc20AllowanceData(
  owner: string,
  spender: string,
): string {
  if (!isEvmAddress(owner) || !isEvmAddress(spender)) {
    throw new Error('Invalid ERC-20 allowance owner or spender.');
  }
  return `${ALLOWANCE_SELECTOR}${paddedAddress(owner)}${paddedAddress(spender)}`;
}

/**
 * ERC-20 approve(spender, amount) calldata, encoded by hand (same
 * style). The approval is for the EXACT swap amount, never an
 * unlimited allowance. Throws on a bad address or amount.
 */
export function buildErc20ApproveData(
  spender: string,
  amountBaseUnits: string,
): string {
  if (!isEvmAddress(spender)) {
    throw new Error('Invalid ERC-20 approval spender.');
  }
  // Iter49: bound before the regex, and refuse an amount
  // above uint256 — it would encode into an over-long ABI
  // word instead of the exact approval the user reviewed.
  if (
    amountBaseUnits.length > 1_000 ||
    !/^\d+$/.test(amountBaseUnits) ||
    BigInt(amountBaseUnits) > 2n ** 256n - 1n
  ) {
    throw new Error('Invalid ERC-20 approval amount.');
  }
  return `${APPROVE_SELECTOR}${paddedAddress(spender)}${paddedAmount(amountBaseUnits)}`;
}

export interface Erc20AllowanceInput {
  chain: ChainId;
  /** Token contract whose allowance is read. */
  tokenContract: string;
  owner: string;
  spender: string;
}

export type Erc20AllowanceResult =
  | { status: 'ok'; allowanceBaseUnits: string }
  | { status: 'unavailable'; reason: string };

interface Erc20AllowanceDeps {
  /** Injectable RPC client (tests); otherwise the chain's client. */
  evmClient?: ReturnType<typeof evmClientForChain>;
}

/**
 * Read an ERC-20 allowance with one read-only eth_call. A failed
 * read is `unavailable` — the screen then refuses the swap rather
 * than approving blind or skipping the check.
 */
export async function fetchErc20Allowance(
  input: Erc20AllowanceInput,
  deps: Erc20AllowanceDeps = {},
): Promise<Erc20AllowanceResult> {
  let data: string;
  try {
    data = buildErc20AllowanceData(input.owner, input.spender);
  } catch {
    return {
      status: 'unavailable',
      reason: 'The allowance could not be checked for this token.',
    };
  }
  const client = deps.evmClient ?? evmClientForChain(input.chain);
  let raw: unknown;
  try {
    raw = await client.request({
      method: 'eth_call',
      params: [
        { to: input.tokenContract, data },
        'latest',
      ],
    });
  } catch {
    return {
      status: 'unavailable',
      reason: 'The allowance could not be checked — the network did not answer.',
    };
  }
  // Iter41: 1,000-character bound, as in tryBigInt.
  if (
    typeof raw !== 'string' ||
    raw.length > 1_000 ||
    !/^0x[0-9a-fA-F]+$/.test(raw)
  ) {
    return {
      status: 'unavailable',
      reason: 'The allowance could not be read for this token.',
    };
  }
  try {
    return { status: 'ok', allowanceBaseUnits: BigInt(raw).toString() };
  } catch {
    return {
      status: 'unavailable',
      reason: 'The allowance could not be read for this token.',
    };
  }
}

/** True when the allowance covers the amount (exact BigInt compare). */
export function allowanceCovers(
  allowanceBaseUnits: string,
  amountBaseUnits: string,
): boolean {
  // Iter49: never BigInt-convert an unbounded amount.
  if (
    allowanceBaseUnits.length > 1_000 ||
    amountBaseUnits.length > 1_000 ||
    !/^\d+$/.test(allowanceBaseUnits) ||
    !/^\d+$/.test(amountBaseUnits)
  ) {
    return false;
  }
  try {
    return BigInt(allowanceBaseUnits) >= BigInt(amountBaseUnits);
  } catch {
    return false;
  }
}

export type SwapConfirmation =
  | 'confirmed'
  | 'failed'
  | 'unknown';

interface SwapConfirmationDeps {
  /** Lookup override (tests); otherwise the tracker's live lookup. */
  lookup?: typeof lookupTransaction;
  /** Poll interval override (tests); default 5 s, the toast's cadence. */
  pollIntervalMs?: number;
  /** Poll budget override (tests); default 60 polls (~5 min, the toast's). */
  maxPolls?: number;
}

const CONFIRM_POLL_INTERVAL_MS = 5_000;
const CONFIRM_MAX_POLLS = 60;

/**
 * Poll for a broadcast swap's confirmation, the same cadence and
 * budget as the lifecycle toast (5 s, ~5 min). Returns 'confirmed'
 * when the tracker reports it, 'failed' when the transaction
 * itself failed on-chain, and 'unknown' when the budget runs out
 * or the chain cannot be polled — the screen then points at the
 * explorer instead of claiming an outcome it has not seen.
 */
export async function waitForSwapConfirmation(
  chain: ChainId,
  txHash: string,
  deps: SwapConfirmationDeps = {},
): Promise<SwapConfirmation> {
  const lookup = deps.lookup ?? lookupTransaction;
  const pollIntervalMs = deps.pollIntervalMs ?? CONFIRM_POLL_INTERVAL_MS;
  const maxPolls = deps.maxPolls ?? CONFIRM_MAX_POLLS;
  for (let poll = 0; poll < maxPolls; poll += 1) {
    if (poll > 0) {
      await new Promise((resolve) => setTimeout(resolve, pollIntervalMs));
    }
    let result: Awaited<ReturnType<typeof lookupTransaction>>;
    try {
      result = await lookup(chain, txHash, { devnet: false });
    } catch {
      continue;
    }
    if (result.status === 'ok' && result.data.status === 'confirmed') {
      return 'confirmed';
    }
    if (result.status === 'ok' && result.data.status === 'failed') {
      return 'failed';
    }
    if (result.status === 'unsupported') {
      return 'unknown';
    }
  }
  return 'unknown';
}

export type SwapSimulationResult =
  | { status: 'ok' }
  | { status: 'reverted'; reason: string }
  | { status: 'unavailable'; reason: string };

interface SwapSimulationDeps {
  /** Injectable RPC client (tests); otherwise the chain's client. */
  evmClient?: ReturnType<typeof evmClientForChain>;
}

/**
 * A038: simulate the exact swap (or approval) transaction
 * with eth_call before signing. A revert means the chain
 * would refuse it — signing would only burn gas — so the
 * caller refuses and asks for a fresh quote. An RPC that
 * cannot answer is `unavailable`, never a silent pass: the
 * caller treats it the same way, because a simulation that
 * did not run proves nothing. eth_call does not check gas
 * payment; it checks execution, which is the part the
 * provider calldata controls.
 */
export async function simulateSwapTransaction(
  input: {
    chain: ChainId;
    from: string;
    to: string;
    valueBaseUnits: string;
    data: string;
  },
  deps: SwapSimulationDeps = {},
): Promise<SwapSimulationResult> {
  if (
    !isEvmAddress(input.from) ||
    !isEvmAddress(input.to) ||
    !isHexData(input.data) ||
    !/^\d+$/.test(input.valueBaseUnits)
  ) {
    return {
      status: 'unavailable',
      reason: 'The swap could not be simulated before signing.',
    };
  }
  const client = deps.evmClient ?? evmClientForChain(input.chain);
  try {
    await client.request({
      method: 'eth_call',
      params: [
        {
          from: input.from,
          to: input.to,
          value: `0x${BigInt(input.valueBaseUnits).toString(16)}`,
          data: input.data,
        },
        'latest',
      ],
    });
    return { status: 'ok' };
  } catch (error: unknown) {
    const message =
      error instanceof Error ? error.message : String(error);
    if (/revert|execution reverted|insufficient/i.test(message)) {
      return {
        status: 'reverted',
        reason:
          'Simulation shows this swap would fail on-chain, so it was not signed. Fetch a fresh quote and review again.',
      };
    }
    return {
      status: 'unavailable',
      reason:
        'The swap could not be simulated before signing, so it was not signed. Check your connection and try again.',
    };
  }
}

/**
 * B18 (EIP-7702): true when an account's code is a 7702
 * delegation designator (0xef0100 + delegate address). A
 * delegated account's signatures carry delegate-code risk
 * the review must surface; callers check the sender (and
 * recipient) code with eth_getCode and warn on a match.
 */
export function isEip7702DelegationCode(code: unknown): boolean {
  return (
    typeof code === 'string' &&
    /^0xef0100[0-9a-fA-F]{40}$/.test(code)
  );
}

export type DelegationCheckResult =
  | { status: 'delegated'; delegate: string }
  | { status: 'not-delegated' }
  | { status: 'unavailable' };

interface DelegationCheckDeps {
  evmClient?: ReturnType<typeof evmClientForChain>;
}

/**
 * B18 wave 2: read an account's code with eth_getCode and
 * report EIP-7702 delegation. The swap review surfaces a
 * delegated sender/recipient before signing; an RPC that
 * cannot answer is `unavailable`, never a silent pass.
 */
export async function checkEip7702Delegation(
  chain: ChainId,
  address: string,
  deps: DelegationCheckDeps = {},
): Promise<DelegationCheckResult> {
  if (!isEvmAddress(address)) return { status: 'unavailable' };
  const client = deps.evmClient ?? evmClientForChain(chain);
  let code: unknown;
  try {
    code = await client.request({
      method: 'eth_getCode',
      params: [address, 'latest'],
    });
  } catch {
    return { status: 'unavailable' };
  }
  if (typeof code !== 'string' || !/^0x([0-9a-fA-F]{2})*$/.test(code)) {
    return { status: 'unavailable' };
  }
  if (isEip7702DelegationCode(code)) {
    return { status: 'delegated', delegate: `0x${code.slice(8)}` };
  }
  return { status: 'not-delegated' };
}
