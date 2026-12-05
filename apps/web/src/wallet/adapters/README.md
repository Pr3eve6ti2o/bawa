# `apps/web/src/wallet/adapters/`

One adapter module per chain family, plus the generic EVM adapter, shared UTXO helpers, token reads, and the two keyed history adapters. 14 modules + `index.ts` + `types.ts` + 16 test files (32 files).

- `btc.ts` — Bitcoin (mempool.space / Blockstream history).
- `eth.ts` — Ethereum.
- `evm.ts` — generic EVM adapter: `sendRawTransaction` (broadcast leg) and history via Etherscan V2 / Routescan / Blockscout / gnosisscan; serves the EVM chains.
- `trx.ts` — TRON (TronGrid; PublicNode RPC fallback).
- `ton.ts` — TON (TonAPI).
- `sol.ts` — Solana.
- `ltc.ts` — Litecoin.
- `doge.ts` — Dogecoin.
- `apt.ts` — Aptos history via the Aptos Labs indexer.
- `starknet.ts` — Starknet history via Starkscan keyless JSON-RPC (`starknet_getEvents`, 100-block window).
- `ankr.ts` — Base history via the Ankr Advanced API (keyed, `VITE_ANKR_API_KEY`).
- `nodereal.ts` — BNB Smart Chain history via NodeReal MegaNode (keyed, `VITE_NODEREAL_API_KEY`).
- `utxo-shared.ts` — shared UTXO helpers for the UTXO-family adapters.
- `token-balances.ts` — token-balance reads (incl. `tronTokenBaseUrls`).
- `index.ts`, `types.ts` — barrel export and shared adapter types.

Non-EVM adapters throw on broadcast (`BROADCAST_DISABLED_MESSAGE`, reported `unsupported`): broadcast is EVM-only by owner order. History coverage is 30 chains; the five still blocked are opBNB, Metis, Fantom, Mode, Hemi. See `docs/CREATE-THIS-SPEC.md` §2.7 and `docs/13-wallet-app-architecture/README.md`.
