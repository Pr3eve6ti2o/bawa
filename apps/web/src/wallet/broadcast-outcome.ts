// Broadcast-outcome classification, shared by Send and Swap (P1.1).
//
// A broadcast failure is "unknown" when the transaction may already
// be on the network: the acknowledgement was lost, not the
// transaction refused. Those errors never offer a blind retry —
// retrying re-signs with a fresh nonce and can pay twice. Only an
// independent network check (the pending-broadcast record) resolves
// them.
//
// Two families count as unknown:
// - Transport loss: a timeout, a dropped connection or an aborted
//   request. The node may have accepted the transaction before the
//   answer was lost.
// - The node says it already has it, or the nonce is already spent:
//   "already known" / "already imported" / "already in mempool" /
//   "known transaction" mean an earlier attempt (for example a
//   failover endpoint that timed out here but landed there) already
//   delivered this exact signed transaction. "nonce too low" means
//   the account nonce has moved past this transaction — it either
//   landed, or another transaction consumed the nonce. Either way
//   the safe answer is check-first, never a blind re-send with a
//   fresh nonce (owner decision D8: a never-landed send may sit in
//   check-first state; that friction is accepted over a double-send).
//
// Any other rejection — insufficient funds, an invalid transaction,
// a fee too low — is a clear refusal before landing: nothing was
// sent, so a retry re-runs the whole flow with live fees instead of
// replaying the refused payload.

const UNKNOWN_BROADCAST_OUTCOME =
  /timed? ?out|took too long|network error|failed to fetch|fetch failed|abort|econnreset|socket hang up|already known|already imported|already in (the )?mempool|already processed|known transaction|txn-already|nonce too low/i;

export function isUnknownBroadcastOutcome(reason: string): boolean {
  return UNKNOWN_BROADCAST_OUTCOME.test(reason);
}
