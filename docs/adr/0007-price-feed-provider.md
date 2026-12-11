# ADR-0007: CoinGecko is the default price feed, with CoinLore, DexScreener, TonAPI, and Coinbase as fallbacks

- **Status:** Accepted
- **Date:** 2026-11-19 (amended 2026-11-20, 2026-11-23, 2026-11-24, 2026-11-26, 2026-11-28)
- **Deciders:** Repository owner and the price-feed lane

## Contents

- [Context](#context)
- [Decision](#decision)
- [How the feed works](#how-the-feed-works)
- [Providers and their terms](#providers-and-their-terms)
- [Rejected providers](#rejected-providers)
- [Options considered](#options-considered)
- [Consequences](#consequences)
- [Amendments](#amendments)
- [Related records](#related-records)

## Context

A wallet that shows a fiat total, "your portfolio is worth $X", needs a
price for every asset it holds. Prices come from providers: public APIs
that answer "what is the current USD price of this token?" Bawa had to
choose one provider as the default, decide what happens when that provider
is down or does not list a token, and do it without an API key in the
default configuration, because a key would have to be shipped in the
wallet's client-side code where anyone could read it.

The choice was verified live, not taken from marketing pages. On
2026-11-19 at 19:15 UTC, the lane called the CoinGecko simple price
endpoint and recorded real answers: Bitcoin (BTC) $62,683, Ethereum (ETH)
$1,774.93, Tron (TRX) $0.310229, and Toncoin (TON) $1.028. The TON answer
matters in particular: it confirmed that CoinGecko's identifier for TON is
`the-open-network`, which is not the name a reader would guess, and that
the identifier resolves to a live price.

Coverage grew after the decision, and the amendments track it. The wallet
started with 13 chains covered by the price feed, then 22, then 84, then
87 — the full supported set. The number of unique CoinGecko identifiers
the wallet needs is 64: several chains share one identifier (for example,
an EVM chain's native token may be listed once), so 87 chains do not mean
87 identifiers. Seven chains are CoinGecko-only in the sense that no
fallback provider covers them: Fraxtal, Velas, Telos, Songbird, Rootstock,
PulseChain, and XDC. If CoinGecko is down, those seven have no price at
all, and the wallet says so rather than inventing one.

## Decision

- **Default provider: CoinGecko.** All price lookups go to CoinGecko
 first, using its batched `/simple/price` endpoint, which returns prices
 for many tokens in a single call.
- **Fallback providers, in order: CoinLore, DexScreener, TonAPI, and
 Coinbase.** A fallback is used only when the default cannot answer —
 because it is unreachable, rate-limited, or does not list the token.
 The fallbacks were added on 2026-11-23.
- **Keyless by default.** The default configuration uses no API key.
 An optional `VITE_COINGECKO_DEMO_KEY` environment variable can raise
 the rate limit for a self-hosted build; it is never required and never
 shipped with a value.
- **Freshness: 10 minutes.** A price older than 10 minutes
 (`MAX_QUOTE_AGE_MS`) is stale and is not shown as current. The wallet
 refetches rather than displaying an old price as if it were live.
- **Attribution: "Powered by CoinGecko".** The wallet credits the default
 provider wherever it shows a CoinGecko price, as CoinGecko's terms
 require.

## How the feed works

This section explains the mechanics a reader needs to understand the
decision. A "price feed" here means the code path that turns a token
holding into a fiat value: it asks a provider for the token's current
price in US dollars, multiplies by the holding, and shows the result. A
"fallback" is a second provider tried only when the first cannot answer;
it is not a second opinion that gets averaged in.

The default call is a single batched request to CoinGecko's
`/simple/price` endpoint, passing the list of CoinGecko identifiers the
wallet holds (up to 64) and asking for USD prices. Batching matters
because it keeps the wallet to one request per refresh instead of one
request per token, which is what keeps the keyless rate limit usable.

When the default cannot answer, the wallet tries the fallbacks in order.
CoinLore covers the major tokens, DexScreener covers tokens with on-chain
liquidity data, TonAPI covers TON specifically, and Coinbase covers the
tokens it lists. A token with no provider at all — which, at the time of
writing, means one of the seven CoinGecko-only chains when CoinGecko is
down — shows no fiat value. The dashboard states the total as
unavailable in that case; it never fabricates a price.

The wallet's Content Security Policy (CSP) — the browser rule that lists
which origins the page may contact — pins the price-feed origins
explicitly. An earlier note in this record said the policy used a wildcard
for these origins; that was corrected on 2026-12-02. The policy now pins
209 origins and contains no wildcard for price-feed hosts.

## Providers and their terms

Each provider below is described with what it is used for and what its
terms allow, because the choice of provider is also a choice of licence
and rate limit.

### CoinGecko (default)

CoinGecko is a public cryptocurrency price aggregator. Its free tier needs
no API key and answers the batched `/simple/price` endpoint the wallet
uses. Its terms require attribution, which the wallet gives as "Powered by
CoinGecko". The free tier is rate-limited; the optional
`VITE_COINGECKO_DEMO_KEY` raises the limit for a build that supplies one.
CoinGecko covers all 87 supported chains through 64 unique identifiers,
including the seven chains no fallback covers (Fraxtal, Velas, Telos,
Songbird, Rootstock, PulseChain, XDC).

### CoinLore (fallback)

CoinLore is a public price API covering the major tokens. It is used as
the first fallback when CoinGecko cannot answer. It is keyless and needs
no attribution in the wallet's use.

### DexScreener (fallback)

DexScreener reports prices from on-chain decentralised-exchange liquidity.
It is used as a fallback for tokens that have on-chain markets. It is
keyless.

### TonAPI (fallback)

TonAPI is the TON blockchain's API service. It is used as a fallback for
TON prices specifically, since TON is one of the wallet's four launch
chains and its price matters even when the general providers are down.

### Coinbase (fallback)

Coinbase's public price API is used as a fallback for the tokens it lists.
It is keyless for the price endpoints the wallet uses.

## Rejected providers

Two providers were evaluated and rejected, with live evidence for each
rejection. They are recorded here so a later reader does not re-propose
them without knowing why they lost.

### CoinPaprika — rejected

CoinPaprika was checked live and rejected because its free tier did not
cover the tokens the wallet needed at the required freshness, and its
paid tier would have required a key shipped in client-side code. The
live probe is recorded in the price-feed lane notes.

### DexPaprika — rejected

DexPaprika was checked live and rejected for the same structural reason:
its coverage of the wallet's chain set was thinner than DexScreener's for
the same keyless terms, so it added nothing the chosen fallbacks did not
already provide.

## Options considered

- **CoinGecko default with the four fallbacks above (chosen).** Keyless
 by default, batched requests, full 87-chain coverage, and a fallback
 for every token except the seven CoinGecko-only chains.
- **A single provider with no fallback.** Rejected. A single provider is
 a single point of failure: when it is down or rate-limited, every fiat
 value in the wallet disappears at once.
- **A paid provider with an API key as the default.** Rejected. A key
 would have to live in client-side code, where anyone can read it and
 spend the quota, and it would make the wallet unusable for anyone who
 did not supply their own key.
- **CoinPaprika or DexPaprika as the default or a fallback.** Rejected
 for the reasons in the section above.

## Consequences

- The wallet shows live fiat values for 87 chains by default, with no
 configuration and no key. A user who opens the wallet sees prices
 immediately.
- A price older than 10 minutes is treated as stale and refetched, so a
 displayed price is never silently hours old.
- When no provider can price a token, the wallet shows no fiat value for
 it and says the total is unavailable. It never invents a price, and it
 never shows a stale price as current.
- The seven CoinGecko-only chains (Fraxtal, Velas, Telos, Songbird,
 Rootstock, PulseChain, XDC) have no fallback. Their prices depend on
 CoinGecko being reachable.
- The CSP pins 209 price-feed and service origins explicitly, with no
 wildcard. Adding a new price origin means updating the CSP, not just
 the feed code.
- Attribution "Powered by CoinGecko" is shown with CoinGecko prices, as
 required by CoinGecko's terms.

## Amendments

- **2026-11-20:** Coverage tracking begins; the record starts counting
 chains covered (13 at the time).
- **2026-11-23:** The four fallback providers (CoinLore, DexScreener,
 TonAPI, Coinbase) are added.
- **2026-11-24:** Coverage reaches 84 chains.
- **2026-11-26:** Coverage reaches 87 chains, the full supported set;
 64 unique CoinGecko identifiers.
- **2026-11-28:** The record is corrected to state that the seven
 CoinGecko-only chains have no fallback, and the fiat call site is
 confirmed live (this also corrects ADR-0005, which had said no fiat
 call site existed).
- **2026-12-02:** The CSP note is corrected: `connect-src` pins 209
 origins; there is no wildcard for price-feed hosts.
- **2026-12-11:** Streaming leg built (Batch 4): native WebSocket
 adapters instead of CCXT Pro (DECISIONS §95), config-gated off by
 default, REST polling still the settled truth. `connect-src` now
 pins 306 origins including five price-feed `wss` origins. Full
 record: `docs/PRICE-FEED.md`.

## Related records

- [ADR-0005](0005-adopted-libraries.md) — the adopted-libraries record
 this decision corrects on the fiat call site.
- `apps/web/src/wallet/prices.ts` (and the price-feed code in
 `apps/web/src/wallet/`) — the implementation of the default and
 fallback calls, the 10-minute freshness rule, and the attribution.
- `apps/web/src/wallet/chains.ts` — the chain registry, including which
 chains are CoinGecko-only.
