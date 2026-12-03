# Runbook — price-feed flakiness (by reference)

> **Scope note (updated 2026-11-28, docs-audit-b, token-gaps ceade79).** The price feed is in this tree since the Lane C merge (2026-11-24): `apps/web/src/wallet/prices.ts` with last-good retention, CoinLore / DexScreener / TonAPI / Coinbase fallbacks and per-source row labels; the dashboard shows fiat totals and per-unit prices. The "no price feed" paragraph below describes the tree as it was on 2026-11-20 and is kept as history; the "by reference" sections still describe that tree, not this one.
>
> **Scope note.** This checkout has no price feed. There is no CoinGecko
> client, no `prices.ts`, and no per-unit price display in this tree; the
> dashboard shows native amounts only and never invents a fiat value.
> The price feed exists only on `panel-rebuild/multichain-create`
> (`apps/web/src/wallet/prices.ts`, `prices.test.tsx`). This runbook
> covers that feed **by reference only**, for the merge that brings it
> in (see Prerequisite 0 of the repo-study apply plan). Do not create a
> price feed in this tree on the strength of this runbook.
>
> Lane C note, 2026-11-24: the merge described above has since happened
> — `apps/web/src/wallet/prices.ts` is in this tree, with last-good
> retention, CoinLore / DexScreener / TonAPI / Coinbase fallbacks and
> per-source row labels. The "by reference" framing and the two
> corrections below describe the multichain-create tree as it was on
> 2026-11-20, not this tree. For the feed as it runs now, read
> [ADR-0007](../adr/0007-price-feed-provider.md) (provider terms and
> fallback providers, with free/paid tiers) and the module headers in
> `prices.ts`, `price-fallbacks.ts`, `dex-prices.ts` and
> `token-prices.ts`.

## Price sources the wallet is built from

CoinGecko first (batched `/simple/price`, one call per refresh), then
CoinLore, DexScreener, TonAPI (TON) and Coinbase (47 chains) as
fallbacks for the chains whose CoinGecko quote is not fresh. The full
per-provider entries — what each source is, how the wallet uses it,
which chains it covers, and its free and paid tiers with source pages —
live in [ADR-0007](../adr/0007-price-feed-provider.md) ("Provider terms"
and "Fallback providers"). Do not copy the tier figures here; the ADR is
the one home for them.

## How the multichain-create feed works (reference)

Verified against the multichain-create tree by Lane P1's Prerequisite 0
diff (2026-11-20). Two claims the apply plan's brief made about this
feed are **wrong** and are corrected here — do not repeat them:

- Source: CoinGecko first, DexScreener and TonAPI as fallback for unlisted tokens, 87 chains (`PRICE_IDS` 87 entries / 64 unique ids, `PRICE_ASSET_IDS`),
  `fetchPrices`, `usePrices`, `portfolioTotal`. One GET, 10 s timeout,
  **no retry**. 429 maps to `rate-limited` with `Retry-After` seconds
  honoured as `retryAfterMs`; non-2xx → `provider`; abort → `timeout`;
  other fetch failure → `network`.
- Freshness states exist: `fresh` / `expired` / `unavailable`
  (`missing` / `missing-timestamp` / `invalid-price`) / `error`;
  `MAX_QUOTE_AGE_MS` is 10 minutes.
- **Correction 1 — no last-good cache.** A failed refresh replaces
  the whole map: `usePrices` sets all 13 entries to
  `{ status: 'error', reason: 'network' }` on fetch failure, and
  `fetchPrices` returns an all-error map on 429 / non-2xx / parse
  failure. The previous good quotes are discarded, not retained. The
  merge must **add** last-good retention; it cannot carry it over.
- **Correction 2 — no 60-second refresh.** There is no `setInterval`
  anywhere in `apps/web/src` on multichain-create, and `refreshPrices`
  occurs in `dashboard.tsx` only twice (the `usePrices()` destructure
  and the button `onClick`). Prices load only when the user presses
  "Refresh prices". (The auto-fetch on mount + 60 s refresh seen live
  on 2026-11-20 belongs to the `fix-preview-gaps` branch, not to
  multichain-create.) The merge must decide the refresh policy
  explicitly; it must not assume a 60 s interval exists to preserve.
- **No in-flight coalescing.** `usePrices` guards concurrent refreshes
  with a boolean `useRef(false)` — a second `refresh()` while one is
  in flight is silently dropped, not coalesced onto the same promise.
  The merge must replace this with a shared-promise coalescer if
  callers are to share one in-flight response.
- Display: per-unit price per chain when fresh (`BTC $61,596.00 per
  BTC`); `Price expired`, `Price unavailable`, or a quiet dash (`—`)
  when the feed errored. The failure is named once above the list
  (`Prices couldn't be loaded for N assets`, with a Retry), not
  repeated as `Price error` on every row (F4, 2026-11-29).
  Zero-balance rows and locked rows show no price slot.
- The hero total (`portfolioTotal`) honestly returns `unavailable`
  (never `$0.00`) when any balance or price is missing/expired/error,
  and `partial` when only some chains contribute. (Update 2026-11-28, docs-audit-b, token-gaps ceade79: the shipped hero rule sums the chains that loaded and marks the total partial — a failed chain contributes 0 and the hero shows a partial note (`apps/web/src/screens/dashboard.tsx`); "one TON failure blanks the whole portfolio total" describes the 2026-11-20 multichain-create tree, not this one.)

## Failure modes (reference)

### 1. No values after load

- **Symptom:** the dashboard shows no per-unit prices a few seconds
  after load, with a disabled "Refreshing prices…" button.
- **Triage:** check whether the CoinGecko request returned 200 with
  fresh quotes (then it is a display gap — the feed was healthy and
  nothing rendered it) or whether the request failed / rate-limited
  (then it is a feed failure). Do not assume a rate limit: the feed
  has been healthy while the display was empty.
- **Fix direction:** wire the price into every surface that shows a
  balance (dashboard rows, asset list), with the three honest states
  above. Never render a stale price as current, and never render
  `$0.00` for a failed feed.

### 2. Rate limiting

- **Symptom:** intermittent `Price unavailable` / a failed price
  (quiet dash on the row, banner above the list).
- **Triage:** a 429 is reported as `rate-limited` with the server's
  `Retry-After` honoured as `retryAfterMs`. (Correction 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1G-F18: the "no last-good cache" line below describes the 2026-11-20 multichain-create tree, not this tree — last-good retention EXISTS in this tree since the Lane C merge (2026-11-24): `prices.ts:359` P0-A design, `:682` "Shared last-good-cache write tail". A failed refresh now retains the last good quotes, so the honest state is the retained (possibly stale) value with its age shown, not a fabricated value.) The "no last-good cache" sentence that follows is the 2026-11-20 record, kept as history: there was no last-good
  cache to cover the outage — a failed refresh replaced the map with
  errors — so the honest state was a quiet dash on the row with the
  list-level banner naming the failure (`Prices couldn't be loaded
  for N assets`, with Retry) and the last successful time, not a
  fabricated value (F4, 2026-11-29). Adding last-good retention
  was merge work (see above), not existing behaviour at the time.

### 3. Stale hero total

- **Symptom:** portfolio total `Unavailable` while individual rows
  show prices.
- **Cause:** the hero goes `Unavailable` when ANY chain fails. Fix by
  changing the hero rule (sum the chains that loaded and mark the
  total partial), not by hiding the failed chain.
- **Update 2026-11-28 (docs-audit-b, token-gaps ceade79):** the fix above has landed in this tree — the shipped hero sums loaded chains and marks the total partial (`apps/web/src/screens/dashboard.tsx`). This failure mode describes the 2026-11-20 multichain-create tree.

## What not to do

- Never invent a price. A missing price is `unavailable`, never `$0.00`.
- Never retry the feed in a tight loop against a rate limit. There is
  no automatic refresh and no back-off in the feed today; any retry
  added at merge must be bounded and must honour `Retry-After`.
- Never present a cached price without its age. A price without a time
  is a claim; a price with a time is data.
