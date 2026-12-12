# Runbook — price-feed flakiness (by reference)

> **Scope:** this page is a runbook for the price feed — the CoinGecko-first feed with CoinLore, DexScreener, TonAPI and Coinbase fallbacks that prices the wallet's balances. Read the scope notes below first, because this page describes **two different trees**: the multichain-create tree as it was on 2026-11-20 (the "by reference" sections), and the current tree since the Lane C merge (2026-11-24). The corrections in each section say which tree a claim describes; a claim read against the wrong tree is a wrong claim.
>
> **What you will be able to do after reading this page:** tell which price-feed claims describe the current tree and which describe the 2026-11-20 tree, triage the three failure modes, and name the three things you must never do with a price.
>
> **Terms used here.** The *price feed* is the module that fetches token prices (`apps/web/src/wallet/prices.ts`) and the hook that exposes them (`usePrices`). A *fresh* quote is one younger than `MAX_QUOTE_AGE_MS` (10 minutes); older than that, it is *expired*. *Last-good retention* means a failed refresh keeps the previous good quotes (marked with their age) instead of replacing them with errors.

## Contents

- [Scope notes — read first](#scope-notes--read-first)
- [Price sources the wallet is built from](#price-sources-the-wallet-is-built-from)
- [How the multichain-create feed works (reference)](#how-the-multichain-create-feed-works-reference)
- [Failure modes (reference)](#failure-modes-reference)
- [What not to do](#what-not-to-do)

## Scope notes — read first

> **Scope note (updated 2026-11-28, docs-audit-b, token-gaps ceade79).** The price feed is in this tree since the Lane C merge (2026-11-24): `apps/web/src/wallet/prices.ts` with last-good retention, CoinLore / DexScreener / TonAPI / Coinbase fallbacks and per-source row labels; the dashboard shows fiat totals and per-unit prices. The "no price feed" paragraph below describes the tree as it was on 2026-11-20 and is kept as history; the "by reference" sections still describe that tree, not this one.

> **Scope note.** This checkout has no price feed. There is no CoinGecko client, no `prices.ts`, and no per-unit price display in this tree; the dashboard shows native amounts only and never invents a fiat value. The price feed exists only on `panel-rebuild/multichain-create` (`apps/web/src/wallet/prices.ts`, `prices.test.tsx`). This runbook covers that feed **by reference only**, for the merge that brings it in (see Prerequisite 0 of the repo-study apply plan). Do not create a price feed in this tree on the strength of this runbook.

> Lane C note, 2026-11-24: the merge described above has since happened — `apps/web/src/wallet/prices.ts` is in this tree, with last-good retention, CoinLore / DexScreener / TonAPI / Coinbase fallbacks and per-source row labels. The "by reference" framing and the two corrections below describe the multichain-create tree as it was on 2026-11-20, not this tree. For the feed as it runs now, read [ADR-0007](../adr/0007-price-feed-provider.md) (provider terms and fallback providers, with free/paid tiers) and the module headers in `prices.ts`, `price-fallbacks.ts`, `dex-prices.ts` and `token-prices.ts`.

How to use the three notes: the first note is the current state (feed in tree since 2026-11-24, with last-good retention and fallbacks). The second note is the 2026-11-20 state, kept so the "by reference" sections below can be read in context. The third note is the bridge: the merge happened, and the authoritative description of the feed as it runs now is ADR-0007 plus the module headers — not this runbook's reference sections.

## Price sources the wallet is built from

CoinGecko first (batched `/simple/price`, one call per refresh), then CoinLore, DexScreener, TonAPI (TON) and Coinbase (47 chains) as fallbacks for the chains whose CoinGecko quote is not fresh. The full per-provider entries, what each source is, how the wallet uses it, which chains it covers, and its free and paid tiers with source pages, live in [ADR-0007](../adr/0007-price-feed-provider.md) ("Provider terms" and "Fallback providers"). Do not copy the tier figures here; the ADR is the one home for them.

The order matters: CoinGecko is tried first because it covers the most chains with one batched call; the fallbacks cover the chains CoinGecko does not price, or prices stale. A chain no source prices shows unavailable, never a guessed price.

## How the multichain-create feed works (reference)

Verified against the multichain-create tree by Lane P1's Prerequisite 0 diff (2026-11-20). Two claims the apply plan's brief made about this feed are **wrong** and are corrected here — do not repeat them:

- Source: CoinGecko first, DexScreener and TonAPI as fallback for unlisted tokens, 95 chains (`PRICE_IDS` 95 entries / 70 unique ids, `PRICE_ASSET_IDS`), `fetchPrices`, `usePrices`, `portfolioTotal`. One GET, 10 s timeout, **no retry**. 429 maps to `rate-limited` with `Retry-After` seconds honoured as `retryAfterMs`; non-2xx → `provider`; abort → `timeout`; other fetch failure → `network`.
- Freshness states exist: `fresh` / `expired` / `unavailable` (`missing` / `missing-timestamp` / `invalid-price`) / `error`; `MAX_QUOTE_AGE_MS` is 10 minutes.
- **Correction 1 — no last-good cache.** A failed refresh replaces the whole map: `usePrices` sets all 13 entries to `{ status: 'error', reason: 'network' }` on fetch failure, and `fetchPrices` returns an all-error map on 429 / non-2xx / parse failure. The previous good quotes are discarded, not retained. The merge must **add** last-good retention; it cannot carry it over.
- **Correction 2 — no 60-second refresh.** There is no `setInterval` anywhere in `apps/web/src` on multichain-create, and `refreshPrices` occurs in `dashboard.tsx` only twice (the `usePrices()` destructure and the button `onClick`). Prices load only when the user presses "Refresh prices". (The auto-fetch on mount + 60 s refresh seen live on 2026-11-20 belongs to the `fix-preview-gaps` branch, not to multichain-create.) The merge must decide the refresh policy explicitly; it must not assume a 60 s interval exists to preserve.
- **No in-flight coalescing.** `usePrices` guards concurrent refreshes with a boolean `useRef(false)` — a second `refresh()` while one is in flight is silently dropped, not coalesced onto the same promise. The merge must replace this with a shared-promise coalescer if callers are to share one in-flight response.
- Display: per-unit price per chain when fresh (`BTC $61,596.00 per BTC`); `Price expired`, `Price unavailable`, or a quiet dash (`—`) when the feed errored. The failure is named only in the Partial disclosure (`Prices couldn't be loaded for N assets`, with a Retry), never as a banner and not repeated as `Price error` on every row; settled no-price rows read `No price` (text/icon diet batch 1, 2026-12-12). Zero-balance rows and locked rows show no price slot.
- The hero total (`portfolioTotal`) honestly returns `unavailable` (never `$0.00`) when any balance or price is missing/expired/error, and `partial` when only some chains contribute. (Update 2026-11-28, docs-audit-b, token-gaps ceade79: the shipped hero rule sums the chains that loaded and marks the total partial — a failed chain contributes 0 and the hero shows a partial note (`apps/web/src/screens/dashboard.tsx`); "one TON failure blanks the whole portfolio total" describes the 2026-11-20 multichain-create tree, not this one.)

The three corrections are the point of this section: the apply plan's brief assumed a last-good cache, a 60-second refresh, and in-flight coalescing, and none of the three existed in the tree the brief described. Each correction names the merge work it implies, so the merge could not silently inherit a behaviour that was never there.

## Failure modes (reference)

### 1. No values after load

- **Symptom:** the dashboard shows no per-unit prices a few seconds after load, with a disabled "Refreshing prices…" button.
- **Triage:** check whether the CoinGecko request returned 200 with fresh quotes (then it is a display gap — the feed was healthy and nothing rendered it) or whether the request failed / rate-limited (then it is a feed failure). Do not assume a rate limit: the feed has been healthy while the display was empty. The distinction decides the fix: a display gap is fixed in the screen, a feed failure is fixed in the feed, and fixing the wrong one wastes the run.
- **Fix direction:** wire the price into every surface that shows a balance (dashboard rows, asset list), with the three honest states above. Never render a stale price as current, and never render `$0.00` for a failed feed.

### 2. Rate limiting

- **Symptom:** intermittent `Price unavailable` / a failed price (quiet dash on the row, banner above the list).
- **Triage:** a 429 is reported as `rate-limited` with the server's `Retry-After` honoured as `retryAfterMs`. (Correction 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1G-F18: the "no last-good cache" line below describes the 2026-11-20 multichain-create tree, not this tree — last-good retention EXISTS in this tree since the Lane C merge (2026-11-24): `prices.ts:359` P0-A design, `:682` "Shared last-good-cache write tail". A failed refresh now retains the last good quotes, so the honest state is the retained (possibly stale) value with its age shown, not a fabricated value.) The "no last-good cache" sentence that follows is the 2026-11-20 record, kept as history: there was no last-good cache to cover the outage, a failed refresh replaced the map with errors, so the honest state was a quiet dash on the row with the list-level banner naming the failure (`Prices couldn't be loaded for N assets`, with Retry) and the last successful time, not a fabricated value (F4, 2026-11-29). Adding last-good retention was merge work (see above), not existing behaviour at the time.

### 3. Stale hero total

- **Symptom:** portfolio total `Unavailable` while individual rows show prices.
- **Cause:** the hero goes `Unavailable` when ANY chain fails. Fix by changing the hero rule (sum the chains that loaded and mark the total partial), not by hiding the failed chain.
- **Update 2026-11-28 (docs-audit-b, token-gaps ceade79):** the fix above has landed in this tree — the shipped hero sums loaded chains and marks the total partial (`apps/web/src/screens/dashboard.tsx`). This failure mode describes the 2026-11-20 multichain-create tree.

## What not to do

- Never invent a price. A missing price is `unavailable`, never `$0.00`. A zero where a price should be misstates the user's wealth by the full value of the holding.
- Never retry the feed in a tight loop against a rate limit. There is no automatic refresh and no back-off in the feed today; any retry added at merge must be bounded and must honour `Retry-After`. A tight retry loop against a 429 is how a rate limit becomes a ban.
- Never present a cached price without its age. A price without a time is a claim; a price with a time is data. The age is what lets the reader judge whether the number is still worth acting on.

## Next step

For the provider terms and fallback tiers behind this feed, see [ADR-0007](../adr/0007-price-feed-provider.md). For the balance/history refresh states that sit beside prices on the dashboard, see [refresh-failure.md](refresh-failure.md).
