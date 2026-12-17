// Pending-broadcast reconciliation — the live caller for the
// confirmation policy (1C-F01) and the boot/pass consumer for the
// pending-broadcast store (1C-F02).
//
// Every send/swap broadcast is recorded in state/pending-broadcasts.ts
// (send.tsx, swap.tsx) and, until this module, nothing ever read the
// record back: entries piled up to the 50-cap and the oldest silently
// dropped. wallet-context.tsx runs reconcilePendingBroadcastsNow on
// boot and after every history pass. Each entry is resolved against
// the chain's own public indexer (wallet/tracker.ts lookupTransaction
// — read-only, no keys, no funds) and the confirmation policy
// (engine/confirmation-policy.ts) decides whether the entry settled:
//
// - BTC/LTC: the full policy. assessConfirmation gets a real
//   observation — inclusion height + block hash + tip height from the
//   mempool.space-compatible lookup, plus the canonical block hash at
//   the inclusion height fetched from the same API. A 1-confirmation
//   BTC transaction is 'included', not settled: the policy demands 6.
//   A canonical-hash mismatch is 'reorged' and the entry stays for
//   human review. An incomplete observation (missing hash, missing
//   tip, failed canonical fetch) fails closed to unknown.
// - TRX: evaluateTron with the inclusion block number from the
//   TronGrid lookup and the solidified block from getnowblock.
// - Everything else (EVM incl. ETH, DOGE, TON, SOL, ...): no complete
//   policy observation exists — ETH has no finalised source in
//   Blockscout, TON has no out-message-outcome source, DOGE has no
//   canonical-hash source wired — so the indexer's own confirmed
//   status is the observation. It is the same evidence the Track
//   screen already shows the user as confirmed.
// - A lookup that fails, finds nothing, or is unsupported for the
//   chain leaves the entry pending: a failed fetch is not an empty
//   transaction list. A lookup that says the transaction FAILED
//   (reverted / contractRet FAILED) is terminal — it will never
//   confirm, the ambiguity is resolved, and the wallet history shows
//   the failed transaction — so the entry is removed.
//
// Settlement is a two-pass observation, by design: transition()
// cannot skip inclusion, so a first sighting of an on-chain
// evaluation moves an entry from 'unknown' to 'included' (persisted
// on the record), and only a second confirmed evaluation settles it
// to 'confirmed' (removed). A reorged or unknown evaluation preserves
// the state — the entry stays pending, never silently cleared.
//
// This never resubmits a transaction, never signs, never broadcasts,
// and never touches funds. Concurrent runs are coalesced: a second
// call while one is in flight joins the first instead of doubling
// the indexer traffic.
import type { ChainId } from '@bawa/contracts';
import {
  assessConfirmation,
  evaluateTron,
  transition,
} from '../engine/confirmation-policy';
import type { Evaluation } from '../engine/confirmation-policy';
import { isRecord, readBoundedBodyText } from '../wallet/guards';
import { fetchJson, fetchWithTimeout } from '../wallet/adapters/types';
import { lookupTransaction } from '../wallet/tracker';
import type { TrackedTx } from '../wallet/tracker';
import {
  listPendingBroadcasts,
  listPendingBroadcastsDevnet,
  reconcilePendingBroadcasts,
  reconcilePendingBroadcastsDevnet,
} from './pending-broadcasts';
import type {
  BroadcastReconcileOutcome,
  PendingBroadcast,
} from './pending-broadcasts';

/** Mempool.space-compatible API bases (BTC + LTC share the shape). */
const MEMPOOL_API_BASE: Record<'btc' | 'ltc', { mainnet: string; devnet: string }> = {
  btc: {
    mainnet: 'https://mempool.space/api',
    devnet: 'https://mempool.space/testnet4/api',
  },
  ltc: {
    mainnet: 'https://litecoinspace.org/api',
    devnet: 'https://litecoinspace.org/testnet/api',
  },
};

/** TronGrid bases, as used by wallet/tracker.ts. */
const TRONGRID_BASE = {
  mainnet: 'https://api.trongrid.io',
  devnet: 'https://nile.trongrid.io',
};

/**
 * Canonical block hash at a height from the mempool-compatible API
 * (GET /block-height/<height> returns the bare hash as plain text).
 * Null on any failure or malformed reply — the policy then stays
 * unknown instead of confirming on bad evidence.
 */
async function fetchCanonicalBlockHash(
  chain: 'btc' | 'ltc',
  height: number,
  devnet: boolean,
): Promise<string | null> {
  const base = MEMPOOL_API_BASE[chain][devnet ? 'devnet' : 'mainnet'];
  try {
    const response = await fetchWithTimeout(
      `${base}/block-height/${height}`,
    );
    if (!response.ok) return null;
    // Iter50: a block hash is 64 hex chars; never read an
    // unbounded body to find it.
    const text = (await readBoundedBodyText(response, 65_536)).trim();
    return /^[0-9a-fA-F]{64}$/.test(text) ? text.toLowerCase() : null;
  } catch {
    return null;
  }
}

/**
 * Latest solidified block number from TronGrid getnowblock — the
 * number TRON solidification is measured against. Null on any
 * failure or malformed reply.
 */
async function fetchTronSolidifiedBlock(devnet: boolean): Promise<number | null> {
  const base = devnet ? TRONGRID_BASE.devnet : TRONGRID_BASE.mainnet;
  try {
    const raw: unknown = await fetchJson(`${base}/wallet/getnowblock`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: '{}',
    });
    if (!isRecord(raw)) return null;
    const header = raw.block_header;
    const rawData = isRecord(header) ? header.raw_data : undefined;
    const number = isRecord(rawData) ? rawData.number : undefined;
    return typeof number === 'number' &&
      Number.isInteger(number) &&
      number >= 0
      ? number
      : null;
  } catch {
    return null;
  }
}

function unknownEvaluation(reason: string): Evaluation {
  return {
    state: 'unknown',
    confirmed: false,
    reason,
    policyVersion: 'pending-broadcast-reconcile-1',
  };
}

/**
 * The policy evaluation for a lookup the indexer reports as
 * confirmed. BTC/LTC and TRX get the real evaluators; every other
 * chain gets the indexer's own confirmed status as the evaluation
 * (see the module header for why no complete observation exists
 * there yet).
 */
async function evaluateConfirmedLookup(
  chain: ChainId,
  tracked: TrackedTx,
  devnet: boolean,
): Promise<Evaluation> {
  if (chain === 'btc' || chain === 'ltc') {
    if (
      tracked.blockHeight === null ||
      tracked.blockHash === null ||
      tracked.tipHeight === null
    ) {
      return unknownEvaluation('incomplete-observation');
    }
    const canonical = await fetchCanonicalBlockHash(
      chain,
      tracked.blockHeight,
      devnet,
    );
    const assessment = assessConfirmation({
      chain,
      txid: tracked.hash,
      inclusionHeight: tracked.blockHeight,
      inclusionBlockHash: tracked.blockHash,
      canonicalBlockHashAtInclusionHeight: canonical,
      tipHeight: tracked.tipHeight,
      finalized: false,
      stale: false,
    });
    return {
      state: assessment.status,
      confirmed: assessment.settlementEligible,
      reason: assessment.reason,
      policyVersion: 'confirmation-policy-1',
    };
  }

  if (chain === 'trx') {
    if (tracked.blockHeight === null) {
      return unknownEvaluation('incomplete-observation');
    }
    const solidified = await fetchTronSolidifiedBlock(devnet);
    return evaluateTron({
      txid: tracked.hash,
      included: true,
      blockNumber: tracked.blockHeight,
      contractRet: 'SUCCESS',
      solidifiedBlockNumber: solidified,
      distinctSolidifyingSRs: null,
      dataAvailable: solidified !== null,
      stale: false,
    });
  }

  return {
    state: 'confirmed',
    confirmed: true,
    reason: 'indexer-confirmed',
    policyVersion: 'tracker-1',
  };
}

export type ResolvePendingBroadcastOptions = {
  devnet?: boolean;
  /**
   * Injectable lookup for tests; defaults to the live
   * lookupTransaction. A test stub returns the canned TrackedTx
   * without touching the network.
   */
  lookup?: typeof lookupTransaction;
};

/**
 * Resolve one pending broadcast against its chain. Read-only: it
 * answers with a resolution and, for a kept entry, the next
 * confirmation state — the reconcile step owns the write.
 */
export async function resolvePendingBroadcast(
  entry: PendingBroadcast,
  opts: ResolvePendingBroadcastOptions = {},
): Promise<BroadcastReconcileOutcome> {
  const devnet = opts.devnet === true;
  const lookup = opts.lookup ?? lookupTransaction;
  let result: Awaited<ReturnType<typeof lookupTransaction>>;
  try {
    result = await lookup(entry.chain, entry.txHash, { devnet });
  } catch {
    // A lookup that throws is a failed fetch, not an empty list.
    return { resolution: 'unknown' };
  }
  if (result.status !== 'ok') {
    // not-found, error, unsupported: fail closed, state preserved.
    return { resolution: 'unknown' };
  }
  const tracked = result.data;
  if (tracked.status === 'failed') {
    // Terminal: the transaction executed and failed. It will never
    // confirm; the ambiguity is resolved and history shows it.
    return { resolution: 'confirmed' };
  }

  let evaluation: Evaluation;
  if (tracked.status === 'pending') {
    // Known to the indexer but in no block yet: seen, not included.
    evaluation = {
      state: 'seen',
      confirmed: false,
      reason: 'indexer-pending',
      policyVersion: 'tracker-1',
    };
  } else {
    evaluation = await evaluateConfirmedLookup(entry.chain, tracked, devnet);
  }

  const current = entry.confirmationState ?? 'unknown';
  const next = transition(current, evaluation, false);
  if (next.state === 'confirmed') {
    return { resolution: 'confirmed' };
  }
  return {
    resolution: 'unknown',
    ...(next.state !== current ? { nextState: next.state } : {}),
  };
}

const inFlightByStore: Record<
  'mainnet' | 'devnet',
  Promise<{ confirmed: number; stillUnknown: number }> | null
> = { mainnet: null, devnet: null };

/**
 * Reconcile every pending broadcast (mainnet or devnet store) against
 * its chain and remove the settled ones. Safe to call on boot and
 * after every history pass: an empty store resolves immediately with
 * no network traffic, and concurrent calls join the in-flight run
 * instead of doubling the indexer traffic. Never throws: a failed
 * pass resolves with nothing removed, and the next pass retries.
 */
export function reconcilePendingBroadcastsNow(
  devnet = false,
  opts: ResolvePendingBroadcastOptions = {},
): Promise<{ confirmed: number; stillUnknown: number }> {
  const storeKey = devnet ? 'devnet' : 'mainnet';
  const inFlight = inFlightByStore[storeKey];
  if (inFlight !== null) return inFlight;
  const run = (async () => {
    try {
      const reconcile = devnet
        ? reconcilePendingBroadcastsDevnet
        : reconcilePendingBroadcasts;
      return await reconcile((entry) =>
        resolvePendingBroadcast(entry, { ...opts, devnet }),
      );
    } catch {
      // The resolver never throws and the store swallows write
      // failures, so this is near-unreachable — but if the pass
      // itself fails, report the entries still waiting, not a guess.
      try {
        const remaining = devnet
          ? listPendingBroadcastsDevnet()
          : listPendingBroadcasts();
        return { confirmed: 0, stillUnknown: remaining.length };
      } catch {
        return { confirmed: 0, stillUnknown: 0 };
      }
    } finally {
      inFlightByStore[storeKey] = null;
    }
  })();
  inFlightByStore[storeKey] = run;
  return run;
}
