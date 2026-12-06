# ADR-0009: `fetchJson` makes one attempt and never retries

- **Status:** Accepted
- **Date:** 2026-11-20
- **Deciders:** Repository owner and the engine lane

## Context

The wallet talks to many public services: block explorers, price feeds,
indexers, and RPC endpoints. Every one of those calls goes through a
single helper, `fetchJson`, which performs an HTTP fetch and parses the
response as JSON. Because it is the single call site, its retry behaviour
decides the retry behaviour of the whole wallet — and a wrong choice here
would be multiplied across every provider.

The question was whether `fetchJson` should retry a failed request. The
case for retrying is that networks are unreliable: a single dropped packet
or a momentary provider hiccup should not make a balance lookup fail. The
case against is stronger, and it has three parts. First, a retry policy
inside the shared helper cannot know what the caller is doing: retrying a
read is harmless, but retrying a broadcast — sending a signed transaction
to the network — could submit the same transaction twice, and a duplicate
broadcast can mean a duplicate spend. Second, retries hide the true
failure rate: if every call silently tries three times, a provider that is
failing half its requests looks healthy until it fails completely. Third,
retries multiply load on a provider that is already struggling, which is
the worst time to add traffic.

The resolution is to split the responsibility. The shared helper never
retries. The decision to retry, and the budget for it, belongs to the
caller, which knows whether its call is a read or a broadcast and how many
attempts it can afford.

## Decision

- `fetchJson` makes exactly one attempt per call, with a 10-second
  timeout. It never retries, for any reason.
- Retries live in callers, not in `fetchJson`. A caller that wants to
  retry does so explicitly, under a named retry budget, using the shared
  `retry.ts` helper.
- Retries apply to reads only. A broadcast is never retried.
- When a broadcast's outcome is ambiguous — the request was sent but the
  response was lost, so the wallet does not know whether the network
  received it — the wallet records the outcome as unknown, using
  `markBroadcastUnknown`. It never resends the transaction and never
  composes a replacement without an independent reconciliation first:
  checking the network, from a separate source, for whether the original
  transaction landed.

## Options considered

- **Single attempt in `fetchJson`, retries in callers under an explicit
  budget (chosen).** Keeps the shared helper predictable, keeps retry
  decisions where the context lives, and makes it impossible to retry a
  broadcast by accident.
- **Retry inside `fetchJson` with a fixed policy (for example, three
  attempts with backoff).** Rejected. The helper cannot tell a read from
  a broadcast, so a uniform policy would either retry broadcasts — risking
  duplicate submission — or refuse to retry reads that could safely be
  retried.
- **No retries anywhere.** Rejected. Reads against flaky public endpoints
  genuinely benefit from a retry, and forbidding retries outright would
  make balance and history lookups fail on transient errors that a single
  retry would have survived.
- **Retry broadcasts but mark them idempotent.** Rejected. The wallet
  cannot guarantee idempotency against providers it does not control, and
  an "unknown" outcome must stay unknown until the network itself is
  checked.

## Consequences

- `fetchJson` is predictable: one call, one attempt, 10 seconds, then an
  error. Any caller can reason about exactly how many requests it makes.
- Every retry in the codebase is visible at the call site, with its
  budget named in `retry.ts` usage. There is no hidden retry behaviour to
  discover during an incident.
- A failed broadcast is never silently repeated. An ambiguous broadcast
  is recorded as unknown and left for reconciliation, so the wallet can
  never double-spend by retrying.
- A provider that is failing shows its true failure rate in the wallet's
  behaviour, because retries are counted per caller rather than hidden
  inside the shared helper.

## Related records

- `apps/web/src/wallet/fetchJson` (the single call site) and
  `apps/web/src/wallet/retry.ts` (the caller-side retry helper).
- `apps/web/src/wallet/send.ts` — `broadcastSigned` and
  `markBroadcastUnknown`, where the no-retry rule for broadcasts is
  enforced.
- [ADR-0003](0003-mainnet-first.md) — the mainnet broadcast posture this
  record protects.
