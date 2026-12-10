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
// What is wired: BTC (mempool.space), every EVM chain (the pinned
// RPC client, assessed under the ETH rule: finalised + 12), TRX
// (Trongrid: gettransactionbyid for the execution result,
// gettransactioninfobyid for the inclusion block — gettransactionbyid
// carries no blockNumber, verified live 2026-12-03 on three included
// transactions — and walletsolidity/getnowblock for the solidified
// block) and TON (TonAPI: the transaction by hash plus
// masterchain-head). TON caps at `included`: the single-transaction
// view cannot observe the outgoing-message outcome the TON policy
// needs for `confirmed` (delivery is only visible in the
// destination's next transaction), and the inclusion anchor is not
// observed either (the shard block's min_ref_mc_seqno is a lower
// bound, not the anchor, so it is not used as one). A bounced,
// failed or aborted TON transaction is still detected, and an
// included one is `included`, never `unavailable`. A TRX or TON
// transaction the indexer does not know is `unknown`, never
// `unavailable`, so a missing transaction never falls back to the
// adapter status — the payment stays settling.
//
// Read-only throughout. No signing, no broadcast, no funds moved.
// A failed or malformed chain view never confirms: it yields
// `unavailable` (fallback) or, when the view itself is sound,
// the evaluator's own fail-closed `unknown`.
import { CHAINS, type ChainId } from './chains';
import {
  assessConfirmation,
  evaluateTon,
  evaluateTron,
  type ConfirmationObservation,
  type Evaluation,
  type TonObservation,
  type TronObservation,
} from '../engine/confirmation-policy';
import { fetchJson } from './adapters/types';
import { base64ToHex } from './adapters/ton';
import { evmClientForChain, type EvmRpcClient } from './adapters/token-balances';
import { isRecord } from './guards';
import type { PaymentIncomingTx } from './payment-pages';

/** Chains a policy verdict can be fetched for. */
export function supportsPaymentChainView(chain: ChainId): boolean {
  return (
    chain === 'btc' ||
    chain === 'trx' ||
    chain === 'ton' ||
    CHAINS[chain].evmChainId !== null
  );
}

/**
 * A fetched chain view for one payment transaction: the observation
 * the pinned evaluator needs, or why none could be built. `reverted`
 * is an EVM receipt whose status is 0x0 — included, but the call
 * failed on-chain, so it moved no funds and can never confirm.
 */
export type PaymentChainView =
  | {
      status: 'ok';
      /** Which evaluator the observation belongs to. */
      kind: 'confirmation';
      observation: ConfirmationObservation;
    }
  | { status: 'ok'; kind: 'tron'; observation: TronObservation }
  | { status: 'ok'; kind: 'ton'; observation: TonObservation }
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
    | 'reverted'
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
        kind: 'confirmation',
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
      kind: 'confirmation',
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
        kind: 'confirmation',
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
      kind: 'confirmation',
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

const TRONGRID_API = 'https://api.trongrid.io';
const TONAPI_API = 'https://tonapi.io';

/** A TRX transaction the indexer does not know: included never. */
function tronNotIncluded(hash: string): PaymentChainView {
  return {
    status: 'ok',
    kind: 'tron',
    observation: {
      txid: hash,
      included: false,
      blockNumber: null,
      contractRet: null,
      solidifiedBlockNumber: null,
      distinctSolidifyingSRs: null,
      dataAvailable: false,
      stale: false,
    },
  };
}

/**
 * TRX chain view from Trongrid (keyless): the transaction record
 * (`ret[0].contractRet`), the inclusion block number, and the latest
 * solidified block.
 *
 * Two endpoints, because neither carries both facts:
 * gettransactionbyid has the execution result but no blockNumber
 * (verified live 2026-12-03: three included transactions, all
 * without it — the tracker/reconcile path that reads blockNumber
 * from gettransactionbyid therefore never sees an inclusion block),
 * so the inclusion block comes from gettransactioninfobyid, and the
 * solidified block from walletsolidity/getnowblock. A transaction
 * known to the indexer but with no execution result yet is
 * not-included (`unknown` under the evaluator), never an error: a
 * missing result is not a failed fetch. A FAILED execution is
 * `reverted` — it moved no funds and can never confirm.
 */
async function fetchTrxChainView(
  hash: string,
  fetchJsonImpl: (url: string, init?: RequestInit) => Promise<unknown>,
): Promise<PaymentChainView> {
  const post = (url: string, body: unknown) =>
    fetchJsonImpl(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
  try {
    const byId = await post(`${TRONGRID_API}/wallet/gettransactionbyid`, {
      value: hash,
    });
    if (!isRecord(byId) || Object.keys(byId).length === 0) {
      return tronNotIncluded(hash);
    }
    if (
      typeof byId.txID !== 'string' ||
      byId.txID.toLowerCase() !== hash.toLowerCase()
    ) {
      return { status: 'error', reason: 'Unexpected transaction response shape.' };
    }
    if (!Array.isArray(byId.ret) || byId.ret.length === 0) {
      // Known to the indexer, no execution result yet: not included.
      return tronNotIncluded(hash);
    }
    const firstRet = byId.ret[0];
    if (!isRecord(firstRet)) {
      return { status: 'error', reason: 'Unexpected transaction response shape.' };
    }
    const contractRet = firstRet.contractRet;
    if (contractRet !== 'SUCCESS' && contractRet !== 'FAILED') {
      return { status: 'error', reason: 'Unexpected transaction response shape.' };
    }
    if (contractRet === 'FAILED') {
      return { status: 'reverted', reason: 'Transaction failed on-chain.' };
    }
    const info = await post(`${TRONGRID_API}/wallet/gettransactioninfobyid`, {
      value: hash,
    });
    if (
      !isRecord(info) ||
      Object.keys(info).length === 0 ||
      typeof info.id !== 'string' ||
      info.id.toLowerCase() !== hash.toLowerCase() ||
      !isNonNegativeInteger(info.blockNumber)
    ) {
      return {
        status: 'error',
        reason: 'Unexpected transaction-info response shape.',
      };
    }
    const solidifiedRaw = await post(`${TRONGRID_API}/walletsolidity/getnowblock`, {});
    if (
      !isRecord(solidifiedRaw) ||
      !isRecord(solidifiedRaw.block_header) ||
      !isRecord(solidifiedRaw.block_header.raw_data) ||
      !isNonNegativeInteger(solidifiedRaw.block_header.raw_data.number)
    ) {
      return {
        status: 'error',
        reason: 'Unexpected solidified block response shape.',
      };
    }
    return {
      status: 'ok',
      kind: 'tron',
      observation: {
        txid: hash,
        included: true,
        blockNumber: info.blockNumber,
        contractRet: 'SUCCESS',
        solidifiedBlockNumber: solidifiedRaw.block_header.raw_data.number,
        distinctSolidifyingSRs: null,
        dataAvailable: true,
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
 * A TON transaction hash as lowercase hex: strips a 0x prefix, or
 * converts the base64 form TonCenter uses. Null when neither shape.
 */
function normalizeTonTxid(hash: string): string | null {
  const bare =
    hash.startsWith('0x') || hash.startsWith('0X') ? hash.slice(2) : hash;
  if (/^[0-9a-fA-F]{64}$/.test(bare)) return bare.toLowerCase();
  if (/^[A-Za-z0-9+/]{43}=$/.test(bare)) {
    try {
      return base64ToHex(bare).toLowerCase();
    } catch {
      return null;
    }
  }
  return null;
}

/** TonAPI shard-block id: "(workchain,shard,seqno)". */
const TON_BLOCK_PATTERN = /^\(-?\d+,-?\d+,\d+\)$/;

/**
 * TON chain view from TonAPI (keyless): the transaction by hash plus
 * the masterchain head. The shard block id comes from the
 * transaction's `block` field; the inclusion anchor is NOT observed
 * — the shard block's min_ref_mc_seqno is a lower bound on the
 * anchor, not the anchor itself, so using it would weaken the
 * policy's check — and the outgoing-message outcome is only
 * observable as bounced / failed / aborted from this one
 * transaction: `delivered` is visible only in the destination's next
 * transaction, so the outcome stays null and the evaluator caps the
 * verdict at `included`. A 404 is not-included (`unknown` under the
 * evaluator), never an error: a missing transaction is not a failed
 * fetch.
 */
async function fetchTonChainView(
  hash: string,
  fetchJsonImpl: (url: string, init?: RequestInit) => Promise<unknown>,
): Promise<PaymentChainView> {
  const hex = normalizeTonTxid(hash);
  if (hex === null) {
    return { status: 'error', reason: 'Invalid TON transaction hash format.' };
  }
  try {
    let txRaw: unknown = null;
    let notFound = false;
    try {
      txRaw = await fetchJsonImpl(
        `${TONAPI_API}/v2/blockchain/transactions/${hex}`,
      );
    } catch (error: unknown) {
      if (error instanceof Error && error.message === 'HTTP 404') {
        notFound = true;
      } else {
        throw error;
      }
    }
    const headRaw = await fetchJsonImpl(
      `${TONAPI_API}/v2/blockchain/masterchain-head`,
    );
    if (!isRecord(headRaw) || !isNonNegativeInteger(headRaw.seqno)) {
      return {
        status: 'error',
        reason: 'Unexpected masterchain head response shape.',
      };
    }
    const currentMasterchainSeqno = headRaw.seqno;
    if (notFound || txRaw === null) {
      return {
        status: 'ok',
        kind: 'ton',
        observation: {
          txid: hex,
          included: false,
          shardBlockId: null,
          inclusionAnchorSeqno: null,
          currentMasterchainSeqno,
          outMessageOutcome: null,
          dataAvailable: true,
          stale: false,
        },
      };
    }
    if (
      !isRecord(txRaw) ||
      typeof txRaw.hash !== 'string' ||
      txRaw.hash.toLowerCase() !== hex ||
      typeof txRaw.block !== 'string' ||
      !TON_BLOCK_PATTERN.test(txRaw.block) ||
      typeof txRaw.success !== 'boolean' ||
      typeof txRaw.aborted !== 'boolean' ||
      (txRaw.out_msgs !== undefined && !Array.isArray(txRaw.out_msgs))
    ) {
      return { status: 'error', reason: 'Unexpected transaction response shape.' };
    }
    const outMsgs = Array.isArray(txRaw.out_msgs) ? txRaw.out_msgs : [];
    let outMessageOutcome: TonObservation['outMessageOutcome'] = null;
    if (txRaw.aborted) {
      outMessageOutcome = 'aborted';
    } else if (!txRaw.success) {
      outMessageOutcome = 'failed';
    } else if (outMsgs.some((m) => isRecord(m) && m.bounced === true)) {
      outMessageOutcome = 'bounced';
    }
    return {
      status: 'ok',
      kind: 'ton',
      observation: {
        txid: hex,
        included: true,
        shardBlockId: txRaw.block,
        inclusionAnchorSeqno: null,
        currentMasterchainSeqno,
        outMessageOutcome,
        dataAvailable: true,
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
 * mempool.space; EVM chains read the pinned RPC; TRX reads Trongrid
 * (transaction + transaction-info + solidified block); TON reads
 * TonAPI (transaction by hash + masterchain head). Every other chain
 * has no chain-view fetcher yet, so it reports `unsupported` — the
 * caller falls back to the adapter status.
 */
export async function fetchPaymentChainView(
  chain: ChainId,
  hash: string,
  deps: FetchPaymentChainViewDeps = {},
): Promise<PaymentChainView> {
  const fetch = deps.fetchJsonImpl ?? fetchJson;
  if (chain === 'btc') {
    return fetchBtcChainView(hash, fetch);
  }
  if (chain === 'trx') {
    return fetchTrxChainView(hash, fetch);
  }
  if (chain === 'ton') {
    return fetchTonChainView(hash, fetch);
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
    // R10 (Lane B): a reverted receipt moved no funds and can never
    // confirm — it is its own verdict state, not 'included'. Calling
    // it included let derivePaymentStatus count the amount as
    // received (settling with the full amount shown) for a payment
    // that never arrived; derivePaymentStatus now excludes reverted
    // transfers from the received total.
    return {
      state: 'reverted',
      settlementEligible: false,
      confirmations: null,
      reason: view.reason,
    };
  }
  // TON hashes arrive hex, 0x-prefixed or base64 (TonCenter form);
  // the observation always carries hex, so both sides normalise.
  const observationTxid =
    view.kind === 'ton'
      ? normalizeTonTxid(view.observation.txid)
      : view.observation.txid.toLowerCase();
  const txHash =
    view.kind === 'ton' ? normalizeTonTxid(tx.hash) : tx.hash.toLowerCase();
  if (
    observationTxid === null ||
    txHash === null ||
    observationTxid !== txHash
  ) {
    return UNAVAILABLE('Chain view is for a different transaction.');
  }
  if (view.kind === 'tron' || view.kind === 'ton') {
    // TRX/TON have no confirmation count in their evaluators — the
    // verdict is the policy state itself. `confirmed` is the
    // settlement flag in both (solidified for TRX; anchored and
    // delivered for TON, which the single-transaction view cannot
    // observe, so TON caps at `included`).
    const evaluation: Evaluation =
      view.kind === 'tron'
        ? evaluateTron(view.observation)
        : evaluateTon(view.observation);
    return {
      state: evaluation.state,
      settlementEligible: evaluation.confirmed,
      confirmations: null,
      reason: evaluation.reason,
    };
  }
  const assessment = assessConfirmation(view.observation);
  return {
    state: assessment.status,
    settlementEligible: assessment.settlementEligible,
    confirmations: assessment.confirmations,
    reason: assessment.reason,
  };
}
