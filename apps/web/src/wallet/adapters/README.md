# `src/wallet/adapters` — chain adapters

This directory holds the chain adapters: the modules that fetch balances
and history from public mainnet endpoints, one module per chain or chain
family. An adapter is the wallet's only contact with a chain's network.
It takes a public address, asks a public endpoint, and returns a balance
or a list of transactions. It never sees a secret (see Boundaries below).

## Contents

- [Scope and size](#scope-and-size)
- [The adapters](#the-adapters)
- [How an adapter works](#how-an-adapter-works)
- [History: 34 chains verified, 61 blocked](#history-34-chains-verified-61-blocked)
- [Broadcast](#broadcast)
- [Boundaries](#boundaries)
- [Where to look next](#where-to-look-next)

## Scope and size

Verified first-hand against the code at main `4717f986`
(2026-12-16, iteration 33): this directory holds **44 files**: 19 adapter
modules, `index.ts`, `types.ts`, 22 test files, and this README. Recount
before quoting it; new balance and history adapters land here first.

## The adapters

| Module | Chain | What it fetches |
| --- | --- | --- |
| `btc.ts` | Bitcoin | Balance and history from mempool.space, cross-checked against Blockstream |
| `eth.ts` | Ethereum | Balance via viem against the publicnode RPC; history via its indexer |
| `evm.ts` | EVM chains (generic) | Balance and history for the EVM chains that share the generic adapter, via their pinned RPC and history endpoints |
| `trx.ts` | Tron | Balance and history from TronGrid, plus the latest block header for signing |
| `ton.ts` | Toncoin | Balance and history from TonCenter |
| `sol.ts` | Solana | Balance and history from its public endpoints |
| `ltc.ts` | Litecoin | Balance and history (UTXO-shared logic — see below) |
| `doge.ts` | Dogecoin | Balance and history (UTXO-shared logic — see below) |
| `apt.ts` | Aptos | Balance and history via the Aptos Labs indexer GraphQL (keyless); added 2026-12-04 |
| `starknet.ts` | Starknet | Balance and history via Starkscan; added 2026-12-04 |
| `ankr.ts` | Base (history) | History via the Ankr Advanced API, keyed; added 2026-12-04 |
| `nodereal.ts` | BSC (history) | History via the NodeReal MegaNode indexer, keyed; added 2026-12-04 |
| `token-balances.ts` | Token balances | ERC-20 and equivalent token balances across the EVM chains |
| `utxo-shared.ts` | UTXO chains (shared) | The shared UTXO logic used by the Bitcoin, Litecoin, and Dogecoin adapters |
| `cosmos.ts` | Cosmos SDK chains | Native balances via Polkachu LCD with a PublicNode/official fallback (nine chains); balance only |
| `native-balance.ts` | XRP, Stellar, NEAR, Tezos, Algorand, Kaspa, Filecoin, Polkadot, Hedera, Hyperliquid | Native balances from each chain's public source; balance only, no history or send |
| `sui.ts` | Sui | Balance and history via Sui GraphQL |
| `provenance.ts` | Provenance | Balance and history via Polkachu LCD |
| `d2-history.ts` | D2 history shells | History adapters for Robinhood, Plasma, Stable, Pharos and Hyperliquid, gated off until the owner supplies free keys; no route is claimed live |
| `index.ts` | — | Registers every adapter once, before render (called from `main.tsx`) |
| `types.ts` | — | The shared adapter types and the single `fetchJson` call site |

## How an adapter works

Every adapter follows the same contract, defined in `types.ts`:

1. It takes a public address (and, for history, a limit). It never takes
 a seed, mnemonic, private key, or xpub.
2. It makes its requests through the single `fetchJson` call site
 (`types.ts:104`), which makes one attempt with a 10-second timeout and
 never retries (ADR-0009). A caller that wants a retry does so
 explicitly, under a named budget, for reads only.
3. It returns a balance or a history list — or an honest error. A failed
 fetch shows as "unavailable", never as zero. The distinction matters:
 zero is a balance, unavailable is a failure, and the screens must not
 confuse them.
4. It reports its capability honestly in the chain registry
 (`../chains.ts`): verified where the adapter and a live cross-check
 prove it, blocked where no working source exists, and unsupported
 where the chain cannot do it at all.

Two details deserve emphasis because they have caused real bugs. First,
Bitcoin amounts above `Number.MAX_SAFE_INTEGER` lose precision as JSON
numbers; the limitation is recorded in a comment in `btc.ts` and the
adapter works in satoshis where precision matters. Second, Tron has no
on-chain chain-id, so its identity rests on the pinned mainnet endpoint:
TronGrid's `getnowblock` returning a block above zero is what proves the
adapter is talking to mainnet. TronScan is used only as an explorer link,
never as a provider.

## History: 34 chains verified, 61 blocked

History is verified for 34 chains (the exact list is pinned in
`../chains.test.ts`). Five of the 61 blocked chains are EVM chains with an
attempted-but-unwired indexer:

| Chain | Why it is blocked |
| --- | --- |
| opBNB | No working keyless public history indexer exists |
| Metis | No working keyless public history indexer exists |
| Fantom | No working keyless public history indexer exists |
| Mode | Its explorer API answered 503 twice on the day it was probed (2026-12-01); its Blockscout instance does not serve the history routes |
| Hemi | Its Blockscout instance returns 404 for every `/api/v2/addresses/*` route |

The owner decision for the first three is recorded: an Etherscan API key
or another indexer is needed, and until one is provided the chains stay
blocked rather than being given a fabricated history. A blocked chain
shows its history as unavailable with the reason, not as an empty list.

Two chains left the keyless set on 2026-12-04, when the payment-chain
allowlist lane wired them to keyed indexers: BSC history now comes from
the NodeReal MegaNode indexer and Base history from the Ankr Advanced API.
Both were probed live, returning real transactions, before the wiring
landed. Their history is verified — through a keyed source, not a keyless
one — and the key is a build-time `VITE_*` variable. It is baked into the public
bundle, so anyone who loads the site can read it. Keeping the key
off the page would need a signing/proxy service, which needs the owner's
word (see SEC-1 in the Lane B code-audit report).

## Broadcast

Broadcast is disabled in every adapter. An adapter that is asked to
broadcast throws `BROADCAST_DISABLED_MESSAGE`. The only broadcast path in
the wallet is `broadcastSigned` in `../send.ts`, for EVM chains, behind
the user's explicit Send tap, on mainnet only. Non-EVM sends sign offline
and stop there. Mainnet broadcasting stays disabled for non-EVM chains
until separately authorised (ADR-0003).

## Boundaries

- **Adapters take public addresses only.** They never see a seed,
 mnemonic, private key, or xpub. The rule is stated in a doc comment in
 `types.ts` and is enforced by the code: the only fetch call site takes
 an address. The secret grep for this directory finds only that doc
 comment — no code hits.
- **Adapters do not hold state.** They fetch and return. Balances and
 history are held by the wallet context in `src/state/`, which clears
 stale balances on lock.
- **Adapters do not invent data.** A missing field is reported as
 missing, a failed fetch as unavailable, and a chain with no indexer as
 blocked. The adapter layer is where the wallet's honesty about data
 begins; the screens can only display what the adapters report.

## Where to look next

- `../README.md` — the wallet core logic this directory serves.
- `../chains.ts` — the chain registry, including the capability tables
 the adapters feed.
- `../chains.test.ts` — the pinned capability lists (94 balance, 34
 history, 3 fee-quote).
- `../../engine/confirmation-policy.md` — how Tron and TON transactions
 are confirmed once observed.
- `docs/adr/0009-fetchjson-no-retry.md` — the single-attempt fetch rule.
- `docs/adr/0003-mainnet-first.md` — the mainnet broadcast posture.
