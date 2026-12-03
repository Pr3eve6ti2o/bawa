// C-M07: the confirmation-policy evaluators, wired into the payment
// pages. Before this, `engine/confirmation-policy.ts` had no
// production caller: the payer watcher trusted the adapter's
// `status === 'confirmed'`, which on BTC means "in a block at any
// depth" and on EVM means "has a block number" — neither is the
// pinned policy (BTC 6 confirmations; ETH finalised + 12). This
// module fetches a real chain view for a payment transaction,
// assesses it with the pinned evaluator, and hands the verdict to
// `derivePaymentStatus`, where it rules when present. When no chain
// view can be fetched — an unsupported chain, or a failed fetch —
// the verdict is `unavailable` and the adapter status is the
// documented fallback, so the payer page never regresses to a state
// it cannot reach.
//
// What is wired: BTC (mempool.space) and every EVM chain (the pinned
// RPC client, assessed under the ETH rule: finalised + 12). What is
// NOT wired: TRX and TON — no chain-view fetcher exists that can
// build a TronObservation (solidified view) or TonObservation
// (masterchain anchor + message outcome) from the current adapters,
// so those verdicts stay `unavailable` and the adapter status rules.
// That is the remaining C-M07 gap.
//
// Read-only throughout. No signing, no broadcast, no funds moved.
// A failed or malformed chain view never confirms: it yields
// `unavailable` (fallback) or, when the view itself is sound,
// the evaluator's own fail-closed `unknown`.
import { CHAINS, type ChainId } from './chains';
import {
  assessConfirmation,
  type ConfirmationObservation,
} from '../engine/confirmation-policy';
import { fetchJson } from './adapters/types';
import { evmClientForChain, type EvmRpcClient } from './adapters/token-balances';
import { isRecord } from './guards';
import type { PaymentIncomingTx } from './payment-pages';

/** Chains a policy verdict can be fetched for. */
export function supportsPaymentChainView(chain: ChainId): boolean {
  return chain === 'btc' || CHAINS[chain].evmChainId !== null;
}

/**
 * A fetched chain view for one payment transaction: the observation
 * the pinned evaluator needs, or why none could be built. `reverted`
 * is an EVM receipt whose status is 0x0 — included, but the call
 * failed on-chain, so it moved no funds and can never confirm.
 */
export type PaymentChainView =
  | { status: 'ok'; observation: ConfirmationObservation }
  | { status: 'reverted'; reason: string }
  | { status: 'unsupported'; reason: string }
  | { status: 'error'; reason: string };

/** The verdict `derivePaymentStatus` applies to one counted transfer. */
export interface PaymentPolicyVerdict {
  state:
    | 'confirmed'
    | 'included'
    | 'seen'
    | 'reorged'
    | 'unknown'
    | 'unavailable';
  /** True only when the pinned policy says the transfer is settled. */
  settlementEligible: boolean;
  confirmations: number | null;
  reason: string;
}

export interface FetchPaymentChainViewDeps {
  evmClient?: EvmRpcClient;
  /** Injectable JSON fetch (tests); defaults to the shared fetchJson. */
  fetchJsonImpl?: (url: string, init?: RequestInit) => Promise<unknown>;
}

const BLOCK_HASH_PATTERN = /^0x[0-9a-fA-F]{64}$/;

function isValidBlockHash(value: unknown): value is string {
  return typeof value === 'string' && BLOCK_HASH_PATTERN.test(value);
}

function isNonNegativeInteger(value: unknown): value is number {
  return (
    typeof value === 'number' &&
    Number.isInteger(value) &&
    value >= 0
  );
}

/** Parse an RPC hex quantity (`0x…`) to a safe non-negative integer, or null. */
function parseHexQuantity(value: unknown): number | null {
  if (typeof value !== 'string' || !/^0x[0-9a-fA-F]+$/.test(value)) return null;
  const parsed = Number.parseInt(value, 16);
  return Number.isSafeInteger(parsed) && parsed >= 0 ? parsed : null;
}

function strip0x(hash: string): string {
  return hash.startsWith('0x') || hash.startsWith('0X') ? hash.slice(2) : hash;
}

const MEMPOOL_SPACE_API = 'https://mempool.space/api';

/**
 * BTC chain view from mempool.space: the transaction record
 * (`status.confirmed / block_height / block_hash`), the tip height,
 * and the canonical block hash at the inclusion height — the hash
 * comparison is what catches a reorg, never height alone.
 */
async function fetchBtcChainView(
  hash: string,
  fetchJsonImpl: (url: string, init?: RequestInit) => Promise<unknown>,
): Promise<PaymentChainView> {
  try {
    const raw = await fetchJsonImpl(`${MEMPOOL_SPACE_API}/tx/${hash}`);
    if (!isRecord(raw) || !isRecord(raw.status)) {
      return { status: 'error', reason: 'Unexpected transaction response shape.' };
    }
    const status = raw.status;
    if (typeof status.confirmed !== 'boolean') {
      return { status: 'error', reason: 'Unexpected transaction response shape.' };
    }
    const tipRaw = await fetchJsonImpl(`${MEMPOOL_SPACE_API}/blocks/tip/height`);
    if (!isNonNegativeInteger(tipRaw)) {
      return { status: 'error', reason: 'Unexpected chain tip response shape.' };
    }
    if (!status.confirmed) {
      // Mempool-only: seen, never confirmed. No block data may ride
      // along — the evaluator rejects a mempool observation that
      // carries it.
      return {
        status: 'ok',
        observation: {
          chain: 'btc',
          txid: hash,
          inclusionHeight: null,
          inclusionBlockHash: null,
          canonicalBlockHashAtInclusionHeight: null,
          tipHeight: tipRaw,
          finalized: false,
          stale: false,
        },
      };
    }
    // mempool.space returns block hashes bare (64 hex, no 0x
    // prefix) — unlike the EVM RPC, so the 0x-prefixed check above
    // does not apply here.
    if (
      !isNonNegativeInteger(status.block_height) ||
      typeof status.block_hash !== 'string' ||
      !/^[0-9a-fA-F]{64}$/.test(status.block_hash)
    ) {
      return { status: 'error', reason: 'Unexpected transaction response shape.' };
    }
    const inclusionHeight = status.block_height;
    const inclusionBlockHash = status.block_hash as string;
    const canonicalRaw = await fetchJsonImpl(
      `${MEMPOOL_SPACE_API}/block-height/${inclusionHeight}`,
    );
    if (typeof canonicalRaw !== 'string' || !/^[0-9a-fA-F]{64}$/.test(canonicalRaw)) {
      return { status: 'error', reason: 'Unexpected canonical block response shape.' };
    }
    return {
      status: 'ok',
      observation: {
        chain: 'btc',
        txid: hash,
        inclusionHeight,
        inclusionBlockHash,
        canonicalBlockHashAtInclusionHeight: canonicalRaw,
        tipHeight: tipRaw,
        finalized: false,
        stale: false,
      },
    };
  } catch (error: unknown) {
    return {
      status: 'error',
      reason: error instanceof Error ? error.message : 'Could not fetch the chain view.',
    };
  }
}

/**
 * EVM chain view from the pinned RPC: the transaction receipt
 * (inclusion height + hash + execution status), the tip height, the
 * finalised block number, and the canonical block hash at the
 * inclusion height. Assessed under the ETH rule (finalised + 12)
 * for every EVM chain — the conservative reading of the pinned
 * policy for chains the evaluator does not name separately.
 */
async function fetchEvmChainView(
  chain: ChainId,
  hash: string,
  client: EvmRpcClient,
): Promise<PaymentChainView> {
  try {
    const receiptRaw = await client.request({
      method: 'eth_getTransactionReceipt',
      params: [hash],
    });
    const tipRaw = await client.request({ method: 'eth_blockNumber', params: [] });
    const tipHeight = parseHexQuantity(tipRaw);
    if (tipHeight === null) {
      return { status: 'error', reason: 'Unexpected chain tip response shape.' };
    }
    if (receiptRaw === null) {
      // No receipt yet: mempool-only.
      return {
        status: 'ok',
        observation: {
          chain: 'eth',
          txid: hash,
          inclusionHeight: null,
          inclusionBlockHash: null,
          canonicalBlockHashAtInclusionHeight: null,
          tipHeight,
          finalized: false,
          stale: false,
        },
      };
    }
    if (!isRecord(receiptRaw)) {
      return { status: 'error', reason: 'Unexpected receipt response shape.' };
    }
    if (receiptRaw.status === '0x0') {
      return {
        status: 'reverted',
        reason: 'Transaction reverted on-chain.',
      };
    }
    if (
      receiptRaw.status !== '0x1' ||
      !isValidBlockHash(receiptRaw.blockHash) ||
      parseHexQuantity(receiptRaw.blockNumber) === null
    ) {
      return { status: 'error', reason: 'Unexpected receipt response shape.' };
    }
    const inclusionHeight = parseHexQuantity(receiptRaw.blockNumber) as number;
    const inclusionBlockHash = strip0x(receiptRaw.blockHash as string);
    const finalizedRaw = await client.request({
      method: 'eth_getBlockByNumber',
      params: ['finalized', false],
    });
    if (
      !isRecord(finalizedRaw) ||
      parseHexQuantity(finalizedRaw.number) === null
    ) {
      return { status: 'error', reason: 'Unexpected finalised block response shape.' };
    }
    const finalizedNumber = parseHexQuantity(finalizedRaw.number) as number;
    const canonicalRaw = await client.request({
      method: 'eth_getBlockByNumber',
      params: [`0x${inclusionHeight.toString(16)}`, false],
    });
    if (!isRecord(canonicalRaw) || !isValidBlockHash(canonicalRaw.hash)) {
      return { status: 'error', reason: 'Unexpected canonical block response shape.' };
    }
    return {
      status: 'ok',
      observation: {
        chain: 'eth',
        txid: hash,
        inclusionHeight,
        inclusionBlockHash,
        canonicalBlockHashAtInclusionHeight: strip0x(
          canonicalRaw.hash as string,
        ),
        tipHeight,
        finalized: inclusionHeight <= finalizedNumber,
        stale: false,
      },
    };
  } catch (error: unknown) {
    return {
      status: 'error',
      reason: error instanceof Error ? error.message : 'Could not fetch the chain view.',
    };
  }
}

/**
 * Fetch the chain view for one payment transaction. BTC reads
 * mempool.space; EVM chains read the pinned RPC. Every other chain
 * (TRX, TON, …) has no chain-view fetcher that can build the
 * evaluator's observation yet, so it reports `unsupported` — the
 * caller falls back to the adapter status.
 */
export async function fetchPaymentChainView(
  chain: ChainId,
  hash: string,
  deps: FetchPaymentChainViewDeps = {},
): Promise<PaymentChainView> {
  if (chain === 'btc') {
    return fetchBtcChainView(hash, deps.fetchJsonImpl ?? fetchJson);
  }
  if (CHAINS[chain].evmChainId !== null) {
    return fetchEvmChainView(chain, hash, deps.evmClient ?? evmClientForChain(chain));
  }
  return {
    status: 'unsupported',
    reason: `No chain view is available for ${chain} yet.`,
  };
}

const UNAVAILABLE = (reason: string): PaymentPolicyVerdict => ({
  state: 'unavailable',
  settlementEligible: false,
  confirmations: null,
  reason,
});

/**
 * Assess one counted transfer against its fetched chain view with
 * the pinned evaluator. A view for a different transaction never
 * applies — a txid mismatch is `unavailable`, not a verdict. A
 * view that could not be fetched (`unsupported` / `error`) is
 * `unavailable` too: `derivePaymentStatus` then falls back to the
 * adapter status, as documented there.
 */
export function assessPaymentTx(
  chain: ChainId,
  tx: PaymentIncomingTx,
  view: PaymentChainView,
): PaymentPolicyVerdict {
  if (view.status === 'unsupported' || view.status === 'error') {
    return UNAVAILABLE(view.reason);
  }
  if (view.status === 'reverted') {
    return {
      state: 'included',
      settlementEligible: false,
      confirmations: null,
      reason: view.reason,
    };
  }
  if (view.observation.txid.toLowerCase() !== tx.hash.toLowerCase()) {
    return UNAVAILABLE('Chain view is for a different transaction.');
  }
  const assessment = assessConfirmation(view.observation);
  return {
    state: assessment.status,
    settlementEligible: assessment.settlementEligible,
    confirmations: assessment.confirmations,
    reason: assessment.reason,
  };
}
