# Runbook — refresh failure (balances / history)

> **Scope:** this runbook covers the balance and history refresh for every chain: `refreshBalances()` and `refreshHistory()` in `apps/web/src/state/wallet-context.tsx` (they live there inline; the standalone `apps/web/src/state/wallet-refresh.ts` module was deleted in the fix-all programme, Lane H item 13 — it was never wired in, and its re-wire was proved infeasible without behaviour change), and the screens that show their state (`screens/dashboard.tsx`, `screens/transaction-history.tsx`).
>
> **What you will be able to do after reading this page:** read any refresh state the wallet shows and know what it means, triage a refresh failure in five steps, and know the three things you must never do while triaging.
>
> **Prerequisites:** none beyond the wallet running. The state names below are the wallet's own vocabulary — `loading`, `zero`, `available`/`loaded`, `unavailable`, `error` — and this page defines each one before using it.

## Contents

- [What the states mean](#what-the-states-mean)
- [Rules that never change](#rules-that-never-change)
- [Triage](#triage)
- [What not to do](#what-not-to-do)
- [Background refresh](#background-refresh)

## What the states mean

| State | Meaning | What the user sees |
| --- | --- | --- |
| `loading` | A fetch is in flight. | Skeleton / "Loading…". |
| `zero` | The provider answered: the balance is 0 (or history is empty). | `0` / "No transactions yet". This is a successful answer, not a failure. |
| `available` / `loaded` | The provider answered with data. | The value / the transactions. |
| `unavailable` | The provider answered that the data is not available (no adapter, no address, no network, provider-side "down"). The last-good value, if any, is retained. | "Unavailable" + the short reason (e.g. `no-adapter`, `no-network`) + the last successful check time + Retry. |
| `error` | The fetch failed (timeout, HTTP error, malformed response) after the retry budget was spent. The last-good value, if any, is retained. | "Error" + the sanitised reason + the last successful check time + Retry. |

The `unavailable` vs `error` distinction is the one that matters most in triage: `unavailable` means the provider answered and the answer was "not available" — a known condition, not a failure of the fetch. `error` means the fetch itself failed after the retry budget was spent. They look similar on screen (both show a reason and a Retry button) but they point at different causes: `unavailable` points at configuration or provider state, `error` points at the network or the provider's response.

The reason shown is a short machine-readable token, never a raw error payload, address, or balance. The tokens the refresh actually produces (see set inline in `wallet-context.tsx` — there is no single sanitiser function; the dead `sanitiseReason` lived only in the deleted `wallet-refresh.ts`): `no-adapter`, `timeout`, `network`, `rate-limited` (HTTP 429), `not-found`, `provider`, `invalid-response`, `invalid-address`, `no-address`, `no-result`, `invalid-balance`, `partial-discovery`, `unknown`. (Correction 2026-12-01, Phase 4 Lane 4E: `adapter-load-failed`, `bad-request`, `provider-unavailable` and `network-mismatch` never occur in any non-test source file in `apps/web/src/`; the adapter layer returns free-form reason strings, not a fixed token set — this list is the tokens the code actually produces, not a closed set.)

## Rules that never change

- A failed fetch is never reported as zero. Zero is a successful answer. Reporting a failure as zero would tell the user their funds are gone — the worst possible misreading of a network problem.
- An RPC timeout must not read as "transaction failed". A timeout is a read failure; a transaction failure is a different outcome. The wallet cannot know whether a timed-out broadcast succeeded, and it must say so rather than guessing.
- The reason shown is a short machine-readable token, never a raw error payload, address, or balance. Raw payloads leak data into logs and reports; tokens do not.

## Triage

1. **Which chains, which operation?** One chain failing points at that chain's provider; all chains failing points at the adapter load, the network, or the app. This single question halves the search space before anything else is checked.
2. **Read the sanitised failure.** On retry exhaustion the refresh reports operation, chain, attempt count, and the exhaustion reason. That is the diagnosis; do not go looking for more in the console. The console may hold more detail, but the exhaustion report is the sanctioned summary — if it does not explain the failure, the next step is to improve the report, not to go spelunking.
3. **Check the last successful time.** If the last-good check was recent, the data shown is fresh enough to act on; if it is old, say so — do not present stale data as current. The wallet shows the last successful check time precisely so the reader can make this judgement.
4. **Retry once from the UI.** The Retry button re-runs the refresh with a fresh budget. If it fails again, stop: repeated manual retries do not fix a provider outage. Each retry spends budget against the same limit that just failed.
5. **Check the chain runbook.** TON has its own runbook ([ton-refresh.md](ton-refresh.md)); the price feed has its own ([price-feed.md](price-feed.md)). Chain-specific failure modes live in the chain runbook, not here.

## What not to do

- Do not clear the last-good value to "fix" the display. Stale data with a timestamp is more honest than an empty state — an empty state tells the user nothing, while a timestamped stale value tells them exactly how old the information is.
- Do not retry broadcasts from here. Refresh retries apply to reads only. A possibly-successful broadcast stays unknown (`markBroadcastUnknown`) and is never auto-resubmitted: resubmitting a broadcast that already succeeded would move funds twice.
- Do not paste raw error payloads, URLs with keys, or addresses into logs or reports. Sanitised operation/chain/attempt/exhaustion only.

## Background refresh

After unlock, balances and history refresh in the background; the wallet shows as soon as addresses are derived. A failed background refresh does not throw and does not block unlock — it lands in the per-chain state above, and the Retry button re-runs it. If the adapter module itself fails to load, the refresh reports an explicit failure instead of failing silently (the empty catch that used to swallow it was removed by the repo-study Phase 3, item 28). The design rule behind this: a background job that fails silently is invisible, and an invisible failure is never fixed — so the failure is surfaced in the same state table as a foreground failure.

## Next step

For TON's own failure modes, see [ton-refresh.md](ton-refresh.md). For the price feed, see [price-feed.md](price-feed.md).
