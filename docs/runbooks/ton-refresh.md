# Runbook — TON refresh flakiness

> **Scope:** TON balances and history come from TonCenter's unauthenticated JSON-RPC endpoint (`https://toncenter.com/api/v2/jsonRPC`), via the hand-rolled client in `apps/web/src/wallet/adapters/ton.ts`. This runbook covers the failure modes that are **specific to TON**. The general refresh states — what `loading`, `zero`, `available`, `unavailable`, and `error` mean for every chain — are in [refresh-failure.md](refresh-failure.md); read that first if you have not seen the state table, because this runbook uses those state names without redefining them.
>
> **What you will be able to do after reading this page:** recognise the three TON-specific failure modes, tell a normal slow TON load from a real failure, and know the two things you must never do to work around the rate limit.

## Contents

- [Known failure modes](#known-failure-modes)
  - [1. Rate limiting (HTTP 429)](#1-rate-limiting-http-429)
  - [2. Slow first load](#2-slow-first-load)
  - [3. `seqno` / validity edge cases](#3-seqno--validity-edge-cases)
- [What not to do](#what-not-to-do)

## Known failure modes

### 1. Rate limiting (HTTP 429)

TonCenter's unauthenticated limit is about 1 request per second per IP. The wallet used to fire the balance and history requests in parallel, so they raced for the single token and whichever lost 429'd into serial retry chains — the "Loading TON balance…" state that lasted 10+ seconds.

- **Symptom:** TON balance stuck on loading, then `error` with reason `rate-limited` (or a timeout after retries); other chains fine. The "other chains fine" part is the diagnostic: if every chain fails, the problem is not TON's rate limit — see [refresh-failure.md](refresh-failure.md) triage step 1.
- **Fix in place:** history starts only after the balance wave settles (sequenced, not parallel). Do not re-parallelise them. The sequencing is the fix: two requests that cannot both fit in one second must not be fired in the same second.
- **Residual:** history can still 429 twice and retry to success in a few seconds. The balance wins first-try and the history lag is invisible to the user. If the balance itself 429s, wait: the retry budget is finite and the state will show `error` with a Retry button. Do not hammer Retry — each press spends budget against the same 1 req/s limit, so rapid retries make the wait longer, not shorter.

### 2. Slow first load

TON is the slowest adapter on a cold start. A balance that takes several seconds is normal; a balance that never resolves is not.

- **Symptom:** "Loading TON balance…" for more than ~10 seconds.
- **Triage:** check whether the state moves to `zero` / `available` (healthy, just slow) or to `error` (see §1). A whole-dashboard "Balance unavailable" episode that clears on its own after ~10 seconds without action is the sequenced-retry behaviour, not a bug — the dashboard briefly shows the pre-settlement state and then the real values arrive. The failure mode here is misdiagnosis: treating a slow-but-healthy load as a bug and "fixing" it by changing the sequencing that §1 depends on.

### 3. `seqno` / validity edge cases

The TON adapter validates TonCenter payloads with shape checks (`getAddressBalance`, `getAddressState`, seqno stack). A malformed payload is reported as `error`, never accepted silently. If a TON history entry shows an impossible timestamp or a seqno of 0 with a bogus validity, that is a payload-validation failure: record the sanitised reason and the payload shape (never the address or balance), and treat it as an adapter bug, not a network blip.

The distinction matters because the fix is different: a network blip is fixed by waiting and retrying, while a payload-validation failure means the adapter's assumptions about TonCenter's response shape are wrong and the adapter code needs changing. `seqno` is TON's sequence number for an account — it increments with each transaction — so a seqno of 0 on an account with history is impossible, and an impossible timestamp is the same class of signal: the payload does not mean what the adapter thinks it means.

## What not to do

- Do not add a second TON endpoint or an API key to work around the rate limit without an architecture decision (open question: adopt `@ton/ton` vs keep the hand-rolled client). The limit is a property of the unauthenticated endpoint, not a bug in the wallet — adding an endpoint changes the architecture, the key management, and the cost model, and that is a decision, not a fix.
- Do not raise the retry budget for TON alone. The budget is per-operation and finite by design; a higher budget just waits longer against the same limit. The rate limit is 1 request per second per IP: no retry budget changes that, it only changes how long the user waits to be told.

## Next step

For the general refresh states and triage order, see [refresh-failure.md](refresh-failure.md). For the price feed's own failure modes, see [price-feed.md](price-feed.md).
