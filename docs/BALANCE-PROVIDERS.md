# Balance providers, chain by chain

Current state (2026-12-16): 95 chains supported, 82 balance-verified,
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
balance and history verified 2026-12-13. Single source per
chain, stated plainly: if that chain's LCD is down, the balance
reports an error, never a zero.

## Still balance-blocked: the remaining thirteen

Each row names the best keyless provider found, the live probe
result, and the specific blocker. None of these is wired yet;
the registry keeps balance `NOT_SUPPORTED` for all thirteen.

| Chain | Provider and route | Probe 2026-12-16 | Blocker |
| --- | --- | --- | --- |
| Filecoin (FIL) | Glif node `Filecoin.WalletBalance` JSON-RPC | Answered with CORS `*` but rejected the probe address encoding | Wallet address is `f1...`, not `0x`; needs a valid-address funded cross-check and attoFIL handling before wiring |
| XRP Ledger (XRP) | `xrplcluster.com` `account_info` | 200, CORS `*`, real funded balance in drops | Not wired yet; an unfunded account answers `actNotFound`, which must map to a genuine zero, and the 20 XRP reserve must not be presented as spendable |
| Stellar (XLM) | Horizon `horizon.stellar.org/accounts/{id}` | 200, CORS echoes the site origin, native balance in the balances list | Not wired yet; unfunded accounts answer 404 (genuine zero) and the base reserve must be handled honestly |
| Polkadot (DOT) | PublicNode `polkadot-rpc.publicnode.com` JSON-RPC | 200, CORS `*`, `system_chain` answered `Polkadot` | Balance needs a `state_call`/`System.Account` storage read with SCALE decoding; no plain balance method |
| NEAR (NEAR) | `rpc.mainnet.near.org` `query` `view_account` | 200, CORS `*`, real `amount` in yoctoNEAR | Not wired yet; implicit-account (64-hex) versus named-account address forms must both be handled |
| Aptos (APT) | Aptos Labs indexer GraphQL `current_fungible_asset_balances` | Adapter already implements balance, but the live probe was rate-limited (HTTP 408 then 429, anonymous per-IP limit) | Capability stays blocked until a live funded cross-check passes; history is already verified through the same indexer |
| Tezos (XTZ) | `rpc.tzbeta.net` contract balance endpoint | 200, CORS `*`, mutez string for the burn address | Not wired yet; `tz1`/`tz2`/`tz3`/`KT1` address forms and the empty-account 404 must be handled |
| Algorand (ALGO) | Algonode `mainnet-api.algonode.cloud/v2/accounts/{addr}` | 200, CORS `*`, `amount` in microAlgos | Not wired yet; minimum-balance lockup must not be presented as spendable |
| Hedera (HBAR) | Mirror node `mainnet-public.mirrornode.hedera.com/api/v1/accounts/{id}` | 200, CORS `*`, balance in tinybars for `0.0.98` | Derived wallet address form (account id versus alias/EVM address) must be pinned before wiring; a wrong form reads someone else's account |
| Cardano (ADA) | Koios `api.koios.rest/api/v1/address_info` | 200 with an empty list for the probe address, but no CORS header | Browser reads are blocked without CORS; needs a CORS-sending keyless provider or a key |
| Kaspa (KAS) | `api.kaspa.org/addresses/{addr}/balance` | 200, CORS `*`, balance in sompi | Not wired yet; CashAddr checksum validation must precede any request |
| Starknet (STRK) | Starkscan JSON-RPC (history) | History verified 2026-12-04; the generic dRPC endpoints answer `starknet_chainId` with CORS `*` | STRK balance is an ERC-20 `balanceOf` contract call (`starknet_call`) against the STRK token contract; not wired or cross-checked yet |
| Hyperliquid (HYPE) | `api.hyperliquid.xyz/info` | 200, CORS `*`, but the spot state answer for the zero address returned non-zero balances | Do not wire on this evidence: the response does not behave like a per-address balance for an unfunded address, and HYPE spot versus HyperEVM balances must not be conflated |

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
