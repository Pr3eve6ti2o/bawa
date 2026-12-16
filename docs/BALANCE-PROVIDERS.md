# Balance providers, chain by chain

Current state (2026-12-16): 95 chains supported, 94 balance-verified,
34 history-verified, 33 payable. This page records, for every chain
that was balance-unsupported at the start of 2026-12-16, the
provider that can answer a native balance, whether it is wired,
and what still blocks it. Endpoints below were probed live on
2026-12-16 from a server shell with an `Origin` header for the
live site; a CORS value is what the response actually sent.
Keyless means no API key was needed for the probe. A balance is
only marked verified in `apps/web/src/wallet/chains.ts` and
`registry/capabilities.json` after the adapter is wired and the
live cross-check passes; a probed-but-unwired provider stays
blocked, never faked.

## Wired 2026-12-16: the nine Cosmos SDK chains

All nine use the public Polkachu LCD bank-balances route
(`GET /cosmos/bank/v1beta1/balances/{address}`), keyless,
`access-control-allow-origin: *`. For each chain the LCD
`node_info` network id matched the registry, an unfunded address
answered an empty balance list (a genuine zero), and the native
denom supply pinned the decimals. Adapter:
`apps/web/src/wallet/adapters/cosmos.ts`. Balance only; history,
fee-quote and transaction inputs stay unavailable for these
chains, and none of them became payable.

| Chain | LCD host | Native denom | Decimals |
| --- | --- | --- | --- |
| Cosmos Hub (ATOM) | `cosmos-api.polkachu.com` | `uatom` | 6 |
| Osmosis (OSMO) | `osmosis-api.polkachu.com` | `uosmo` | 6 |
| Injective (INJ) | `injective-api.polkachu.com` | `inj` | 18 |
| Celestia (TIA) | `celestia-api.polkachu.com` | `utia` | 6 |
| dYdX (DYDX) | `dydx-api.polkachu.com` | `adydx` | 18 |
| Sei (SEI) | `sei-api.polkachu.com` | `usei` | 6 |
| Axelar (AXL) | `axelar-api.polkachu.com` | `uaxl` | 6 |
| Noble (USDC) | `noble-api.polkachu.com` | `uusdc` | 6 |
| Juno (JUNO) | `juno-api.polkachu.com` | `ujuno` | 6 |

Provenance (HASH) already used the same route
(`provenance-api.polkachu.com`, denom `nhash`, 9 decimals) with
balance and history verified 2026-12-13.

Fallback LCDs were wired later on 2026-12-16 (iteration 29):
PublicNode REST (`cosmos-rest.publicnode.com` and the matching
per-chain hosts) for eight chains and the official
`api.noble.xyz` for Noble, each probed live with node_info
network ids matching and bank balances agreeing with the
primary, CORS `*`. The fallback answers only when the primary
fails or is unreadable; if both fail, the balance reports an
error, never a zero.

## Wired 2026-12-16: six more native balances

XRP Ledger, Stellar, NEAR, Tezos, Algorand and Kaspa joined
later the same day (iteration 29), each probed live with a
funded and an unfunded account, CORS on the response, and a
second source agreeing where one exists. Adapter:
`apps/web/src/wallet/adapters/native-balance.ts`. Balance
only; history, fee-quote and transaction inputs stay
unavailable, none became payable, and the asset detail says
"Balance only" with Send and Payment page disabled. The
figure is the account total: XRP and Stellar reserves and
the Algorand minimum balance are part of it, and no spendable
amount is claimed because sending is not connected.

| Chain | Provider and route | Genuine zero | Decimals |
| --- | --- | --- | --- |
| XRP Ledger (XRP) | XRPL cluster `account_info` | `actNotFound` error shape | 6 |
| Stellar (XLM) | Horizon account read | 404 for an unfunded account | 7 |
| NEAR (NEAR) | `rpc.mainnet.near.org` view_account, dRPC fallback | `UNKNOWN_ACCOUNT` error shape | 24 |
| Tezos (XTZ) | TzBeta contract balance, TzKT fallback | `0` mutez | 6 |
| Algorand (ALGO) | Algonode account read | Zero amount | 6 |
| Kaspa (KAS) | Kaspa API address balance | Zero sompi | 8 |

XRP and Kaspa are single-source, stated plainly: the Ripple
`s1.ripple.com` endpoint answers without CORS, so the browser
cannot use it as a fallback.

## Wired 2026-12-16: four more balances (iteration 30)

Filecoin and Polkadot joined as balance-only chains, and
Aptos and Starknet gained verified balance on their existing
history adapters, later the same day. Each provider was
probed live with a funded and an unfunded account and CORS
on the response; unreadable answers are errors, never zero.

| Chain | Provider and route | Genuine zero | Decimals |
| --- | --- | --- | --- |
| Filecoin (FIL) | Glif `Filecoin.WalletBalance`, Filfox fallback | `"0"` attoFIL for an unfunded f1 | 18 |
| Polkadot (DOT) | PublicNode `state_getStorage` System.Account, `rpc.polkadot.io` fallback | Null storage (account does not exist) | 10 |
| Aptos (APT) | Fullnode REST balance, indexer GraphQL fallback | Bare `0` octas | 8 |
| Starknet (STRK) | STRK `balanceOf` via `starknet_call` (PublicNode, Starkscan fallback) | `[0x0, 0x0]` u256 | 18 |

Filecoin's figure is the f1 account total in attoFIL; its
FEVM chain id does not make the f1 address an EVM account,
so sending, history and payment pages stay blocked and the
asset detail says "Balance only" with Send disabled.
Polkadot's total is free + reserved planck from the
AccountInfo SCALE record (frozen is a subset of free and is
never added again); the SS58 checksum is verified before
the storage key is built. Aptos fullnode figures matched
the indexer for the largest holders; a fullnode amount
beyond the safe-integer range is unreadable and falls back
to the indexer rather than rounding. Starknet's u256 is
reassembled exactly from its low and high felts. Aptos and
Starknet were already history-verified and payable; their
Send actions stay disabled because native sending is not
connected for either chain.

## Wired 2026-12-16: two more balances (iteration 31)

Hedera and Hyperliquid joined as balance-only chains later
the same day, each probed live with funded and unfunded
accounts and CORS on the response; unreadable answers are
errors, never zero.

| Chain | Provider and route | Genuine zero | Decimals |
| --- | --- | --- | --- |
| Hedera (HBAR) | Mirror node `accounts?account.publickey=` for the derived key, second mirror host fallback | Empty account list (not created yet) | 8 |
| Hyperliquid (HYPE) | `api.hyperliquid.xyz/info` spotClearinghouseState, spot HYPE token 150 | No HYPE entry in the spot balances list | 8 |

Hedera's derived address form is `0.0.` plus the DER-encoded
Ed25519 public key. The mirror node rejects that form as an
account id (400, probed live), but its `account.publickey`
query resolves the key: funded Ed25519 accounts agree on
both mirror hosts, and a key can control more than one
account, so the figure is the sum over its live accounts in
tinybars. A plain account id and the base32 ECDSA alias form
are read directly; a 404 there is an account not created
yet. Hyperliquid's native figure is spot HYPE: the perp
account value is denominated in USD and HyperEVM native
HYPE is a separate chain here, so neither is shown for this
chain. The spot total already includes any held amount.
Hyperliquid is single-source, stated plainly: the `api-ui`
host is the same operator and agrees live, but it is not an
independent fallback.

## Still balance-blocked: the remaining one

The row names the best keyless provider found, the live
probe result, and the specific blocker. It is not wired
yet; the registry keeps balance `NOT_SUPPORTED` for it.

| Chain | Provider and route | Probe 2026-12-16 | Blocker |
| --- | --- | --- | --- |
| Cardano (ADA) | Koios `api.koios.rest/api/v1/address_info` | 200 with an empty list for the probe address, but no CORS header (rechecked iterations 30 and 31); Blockfrost and CardanoScan answer CORS `*` but need a key (403/401), AdaStat answers 404 without CORS, and the Dandelion GraphQL host no longer resolves | Browser reads are blocked without CORS; needs a CORS-sending keyless provider or a key |

## How a chain graduates

1. Probe the provider live: funded address, unfunded address,
   wrong-chain address, CORS, auth and rate-limit behaviour.
2. Wire a balance-only adapter that returns an error result —
   never a zero — for a failed or unreadable answer.
3. Add the provider origin to the CSP connect-src list in
   `apps/web/src/app/security-headers.ts` and its test.
4. Mark balance verified in `chains.ts` with the dated evidence
   and in `registry/capabilities.json`; update the counts in the
   README, docs index, capability map and this page together.
5. History and payable status do not follow automatically:
   payment pages stay gated to history-verified chains.
