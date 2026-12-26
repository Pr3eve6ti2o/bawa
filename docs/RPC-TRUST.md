# RPC trust: what providers see, and how answers are checked

The example web wallet reads balances, history and prices from
public endpoints run by other people. This page is the builder's
map of that trust: what each provider learns, how the wallet
checks an answer before showing it, and how to keep the default
surface small in your own build.

## How an answer is checked

1. **Chain identity first.** Every EVM endpoint must answer
   `eth_chainId` with the expected chain id before its first read
   is trusted (`runOnHealthyClient` / `runOnClient` in
   `apps/web/src/wallet/adapters/evm.ts`); a mismatch evicts the
   endpoint and the next one is tried. The Networks screen probe
   (`apps/web/src/wallet/rpc-probe.ts`) applies the same check,
   plus a balance read on the zero address, before calling an
   endpoint working. Verified identities are remembered per
   endpoint (page lifetime, with a persisted record), so the
   check costs one extra call per endpoint, not one per read.
2. **Quorum above a threshold.** Chain identity proves an
   endpoint claims the right chain, not that its state answers
   are honest. A native balance at or above 0.01 of the native
   coin (`QUORUM_BALANCE_THRESHOLD_WEI` in
   `apps/web/src/wallet/rpc-quorum.ts`) is cross-checked: up to
   three chain-verified endpoints are asked and only a value at
   least two agree on is shown (2-of-3 where three endpoints
   exist; most chains list two endpoints, so agreement of both).
   Total disagreement shows the balance as unavailable rather
   than displaying one provider's number. Below the threshold,
   on first paint, or when only one endpoint answers, the single
   chain-verified answer stands with its source label — a
   single-source value is never presented as quorum-checked.
   Cross-check readers are time-bounded (1.5 s) and skip
   endpoints that failed within the last minute, so a dead
   endpoint cannot hold a funded read hostage.
3. **Failover, then honesty.** Reads sweep the endpoint list
   once each; when every endpoint fails, the read reports
   unavailable with the reason. A loading or failed balance
   never shows a false $0.00.

Known limits, stated plainly: endpoints at different block
heights can disagree honestly for a few seconds after a
transaction lands, which surfaces as a temporary unavailable
read. Token balances, history and prices are single-source
today (with source labels); the explorer-balance path used by
chains whose RPCs cannot answer state reads is single-source
by necessity. Quorum multiplies requests to public endpoints,
which is why it is bounded to three endpoints and to reads
above the threshold.

## What each provider sees (privacy table)

Every request reveals the reader's IP address to the endpoint
operator. Beyond that:

| Read | Who is asked | What they learn |
| --- | --- | --- |
| Native balance (EVM) | The chain's RPC endpoints; up to 3 above the quorum threshold | The address, the chain, timing. No key, no identity |
| Token balances / NFT lookups | RPC endpoints, Blockscout instances, Ankr (keyed, 15 chains) | The address and which chains are checked |
| History | Explorer/indexer APIs (Blockscout, Routescan, Etherscan V2, NodeReal, Ankr, mempool.space, TronGrid, TonCenter, Solana RPC) | The address and page depth |
| Prices | CoinGecko and fallbacks, streaming feed when on | Which assets are priced, timing; no address |
| Swap quotes | LI.FI, Velora, STON.fi (when enabled) | Pair, amount, recipient address on quote |
| Broadcast | The chain's RPC endpoints | The signed transaction (public once mined) |

Keys never leave the device: signing is offline, and no
provider is sent a recovery phrase, private key or API key.
Build-time `VITE_*` keys (NodeReal, Ankr) identify the
deployment, not the reader, and are visible to anyone who
opens the site — see the Free and Paid guide.

## Minimal defaults for your build

- **22 chains on by default, 73 expanded.** A fresh wallet only
  reads the default set; expanded chains are reached through
  Networks and Add Token, and picking a chain for
  Receive/Send/payment turns it on so funds cannot hide.
- **Two endpoints per chain is the norm** (88 of 95 chains list
  two, 4 list three, 3 list one). That is enough for failover
  plus quorum agreement without spraying requests across many
  operators; adding endpoints widens the set of operators who
  see the address, so add them for reliability you need, not
  by default.
- **The owner can reorder or replace endpoints** in Networks;
  the wallet pins the endpoint that last answered and
  re-verifies chain identity after a reorder.
- **Self-hosting removes the third party entirely**: point a
  chain at your own node in Networks and that chain's reads
  stay between the browser and your server.
