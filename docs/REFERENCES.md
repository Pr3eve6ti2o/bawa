# Canonical References

> **Scope:** these are the primary specifications and upstream projects Bawa relies on. This page is a link index with one line of context per entry — what the specification or project is, and which part of Bawa depends on it. It is not a tutorial: the explanations live in the guides that cite these references. **Do not add a link here without a consumer** — every entry below is referenced by code or by a guide, and a link nobody uses is a link nobody maintains.
>
> **What you will be able to do after reading this page:** find the specification behind any BIP, EIP, or SLIP number a guide mentions, find the upstream project behind any library the wallet uses, and find the live service behind any provider the app calls.
>
> **Standing rule:** re-check current implementation behaviour before production releases. A specification does not change, but an implementation's use of it does — a pinned version below is the version the code was checked against, not a promise that the upstream project has not moved on.

## Contents

- [Link check status](#link-check-status)
- [Standards](#standards)
- [Trust Wallet ecosystem](#trust-wallet-ecosystem)
- [Independent verification](#independent-verification)
- [Live services the app calls](#live-services-the-app-calls)
- [Repositories the wallet draws from](#repositories-the-wallet-draws-from)

## Link check status

Link check 2026-11-28 (Lane A docs audit, from loud-stone): every link below resolves or answers as a live service, except the npmjs, Routescan and CoinGecko web pages, which return 403 from the shared egress IP (bot protection, not a dead link), and the CoinGecko API, which rate-limits the shared IP (429). The two BSC dataseeds answer `eth_chainId` `0x38` — their root-path 404 is expected for JSON-RPC endpoints, as is the CoinGecko API root 404 and the Bitget Agent API root 404.

How to read that paragraph: a 403 or 429 from a shared egress IP is the provider's bot protection reacting to the shared address, not evidence the link is dead — the link resolves for a normal browser. A 404 on the root path of a JSON-RPC endpoint is expected, because a JSON-RPC endpoint only answers POSTed method calls, not a browser's GET of `/`. If a link below returns a genuine DNS failure or a 404 on a documentation page (not an API root), that is a dead link and should be reported, not worked around.

## Standards

These are the Bitcoin and Ethereum improvement proposals that define the formats the wallet implements. A BIP number is the specification's identity — when a guide says "BIP-44", it means this document, and the path structure it defines.

- BIP-32 — https://bips.dev/32/ — Hierarchical deterministic wallets: how one seed derives a tree of keys.
- BIP-39 — https://bips.dev/39/ — Mnemonic code words: how a seed is expressed as 12 or 24 words.
- BIP-43 — https://bips.dev/43/ — Purpose field for deterministic wallets: the `m / purpose' / …` level that lets different standards share one seed.
- BIP-44 — https://bips.dev/44/ — Multi-account hierarchy: the `m / 44' / coin' / account' / change / index` path the wallet uses for most chains.
- BIP-84 — https://bips.dev/84/ — Native SegWit (`bc1q…`) derivation for Bitcoin.
- BIP-141 — https://bips.dev/141/ — Segregated Witness: the transaction format behind native SegWit addresses.
- BIP-173 — https://bips.dev/173/ — Bech32 address encoding: the `bc1…` address format.
- BIP-174 / PSBT — https://bips.dev/174/ — Partially Signed Bitcoin Transactions: the format for passing an unsigned transaction between signers.
- BIP-321 — https://bips.dev/321/ — Payment request URIs: the `bitcoin:…?amount=…` format a wallet scans from a QR code.
- BIP-371 / Taproot PSBT — https://bips.dev/371/ — Taproot fields for PSBTs.
- EIP-681 — https://eips.ethereum.org/EIPS/eip-681 — Payment request URIs for Ethereum: the `ethereum:…?value=…` format.
- SLIP-0010 — https://github.com/satoshilabs/slips/blob/master/slip-0010.md — Universal private-key derivation from a master seed (the Ed25519 path used by Solana, TON, and others).
- SLIP-0044 — https://github.com/satoshilabs/slips/blob/master/slip-0044.md — The registered coin-type registry: the number in the `coin'` level of a BIP-44 path.
- SLIP-0132 — https://github.com/satoshilabs/slips/blob/master/slip-0132.md — Extended public/private key version bytes (xpub, ypub, zpub, …).
- TON TEP-3 — https://github.com/ton-blockchain/TEPs/blob/master/text/0003-wallets.md — TON wallet contract conventions.

## Trust Wallet ecosystem

Trust Wallet Core is the library the wallet uses for key derivation on many chains, and Trust Wallet Assets is the token metadata (icons, info) it draws on. The registry references are pinned to Wallet Core 4.9.3, matching `tools/hdwallet-gen/package-lock.json` — the pin is deliberate, so a new Core release does not silently change derivation behaviour.

- Trust Wallet organisation — https://github.com/trustwallet
- Wallet Core — https://github.com/trustwallet/wallet-core
- Wallet Core README — https://github.com/trustwallet/wallet-core/blob/master/README.md
- Wallet Core HDWallet API — https://trustwallet.github.io/docc/documentation/walletcore/hdwallet/
- Wallet Core registry fields — https://github.com/trustwallet/wallet-core/blob/4.9.3/docs/registry-fields.md
- Wallet Core registry — https://github.com/trustwallet/wallet-core/blob/4.9.3/registry.json

- Trust Wallet Assets — https://github.com/trustwallet/assets
- Assets repository overview — https://github.com/trustwallet/assets/blob/master/knowledge/architecture/repo-overview.md

## Independent verification

These are the tools used to verify derivations independently — to check that the wallet's output matches a second, unrelated implementation, rather than trusting one library. Guide 11 documents how the verification is done; these are the tools it uses.

- bip_utils — https://github.com/ebellocchia/bip_utils
- PyPI bip-utils — https://pypi.org/project/bip-utils/
- @hdwallet/core — https://www.npmjs.com/package/@hdwallet/core

The last item is reference/research material only; its current npm page states that it is not ready for production use. Do not build a production path on it — it is cited because it was studied, not because it is used.

## Live services the app calls

Lane C, FIX-ALL programme, 2026-11-24. The full entries — what each service does for the wallet, which chains it covers, and its free and paid tiers with source pages — live in docs/13 (RPCs), docs/06 (history indexers) and ADR-0007 (price sources). This section is the link index only: if you need to know what a service costs or which chains it covers, go to the guide or ADR, not to this list.

Removed from this list 2026-12-01 (Phase 4 Lane 4E): 1RPC (no chain has a 1rpc.io endpoint configured — F51 root) and Blockstream Esplora (zero hits in `apps/web/src/`; the BTC adapter uses mempool.space). Esplora remains under 'Repositories the wallet draws from' as a study reference only — it was studied, it is not called.

### RPC providers

An RPC provider answers the wallet's read calls: balances, chain state, and (for some chains) transaction submission. The wallet calls these directly from the browser, so each one must be keyless and CORS-open, or the call fails in the browser.

- PublicNode — https://publicnode.com
- TronGrid — https://www.trongrid.io — rate limits: https://developers.tron.network/reference/rate-limits
- TonCenter — https://toncenter.com — rate limits: https://docs.ton.org/api/rate-limit
- TonAPI — https://tonapi.io — pricing: https://console.tonapi.io
- mempool.space API — https://mempool.space/docs/api/rest
- Litecoinspace — https://litecoinspace.org
- SoChain — https://sochain.com — limits: https://sochain.com/docs/limits — pricing: https://sochain.com/pricing
- BlockCypher — https://www.blockcypher.com — pricing: https://www.blockcypher.com/pricing.html — rate limits: https://www.blockcypher.com/dev/
- Binance public dataseed — https://bsc-dataseed.binance.org
- DeFiBit BSC dataseed — https://bsc-dataseed1.defibit.io — BSC third endpoint (Add Token fallback, 2026-11-28; probed live, keyless, CORS-open)

### History indexers

A history indexer answers "what transactions touched this address". The wallet's history adapters call these; the per-chain choice of indexer is documented in guide 06.

- Blockscout — https://blockscout.com — Pro API docs: https://docs.blockscout.com/devs/pro-api.md
- Routescan — https://routescan.io — pricing: https://routescan.io/pricing
- Scrollscan — https://scrollscan.com
- Etherscan API rate limits — https://info.etherscan.com/api-return-errors/

### Price sources

Price sources answer "what is this token worth". The price feed's failure modes are in the [price-feed runbook](runbooks/price-feed.md); the choice of price sources is ADR-0007.

- CoinGecko API — https://api.coingecko.com/api/v3 — pricing: https://www.coingecko.com/en/api/pricing — terms: https://www.coingecko.com/en/api_terms
- CoinLore API — https://www.coinlore.com/cryptocurrency-data-api
- DexScreener API — https://docs.dexscreener.com/api/reference
- TonAPI rates — https://tonapi.io
- Coinbase Exchange API rate limits — https://docs.cdp.coinbase.com/exchange/rest-api/rate-limits

### Token verification lists

A token is verified by contract address, not by name or symbol — see `apps/web/src/wallet/token-verification.ts`. Raydium and DexScreener are deliberately not verifiers: any token with a pool is listable there, so listing there proves nothing about the token's legitimacy.

- CoinGecko contract endpoint — https://api.coingecko.com/api/v3 (see Price sources above)
- Jupiter Strict (Solana) — https://raw.githubusercontent.com/jup-ag/token-list/main/validated-tokens.csv — banned mints refused first: https://raw.githubusercontent.com/jup-ag/token-list/main/banned-tokens.csv
- 1inch token list (EVM, per chain) — https://tokens.1inch.io/v1.2/{chainId}
- Uniswap Default (EVM) — https://tokens.uniswap.org
- PancakeSwap Extended (BSC) — https://tokens.pancakeswap.finance/pancakeswap-extended.json
- Bitget Agent API (EVM) — https://copenapi.bgwapi.io — agent-side script only; the browser leg cannot fire, so it is not a live in-app call

## Repositories the wallet draws from

These are the upstream repositories the wallet's code, patterns, or study material come from. "Draws from" covers three different relationships, and the note in brackets says which: a library the code imports, a repository vendored into the tree, or a project studied for patterns only. A patterns-only repository is not a dependency — do not treat it as one.

- Trust Wallet Core — https://github.com/trustwallet/wallet-core
- Trust Wallet Assets — https://github.com/trustwallet/assets
- viem — https://github.com/wevm/viem
- @scure/bip39 — https://github.com/paulmillr/scure-bip39
- Blockstream Esplora — https://github.com/Blockstream/esplora
- mempool — https://github.com/mempool/mempool
- Blockscout — https://github.com/blockscout/blockscout
- Cosmos Chain Registry — https://github.com/cosmos/chain-registry
- consenlabs/token-ui (vendored) — https://github.com/ConsenLabs/token-ui
- ui-ux-pro-max-skill — https://github.com/nextlevelbuilder/ui-ux-pro-max-skill
- Ivy Wallet (patterns only, GPL-3.0) — https://github.com/Ivy-Apps/ivy-wallet

## Next step

For how the standards above are applied to key derivation, see [guide 04, Wallet Generation](04-wallet-generation/README.md). For the provider choices behind the live-services list, see [guide 06, Wallet Tracking](06-tracking/README.md) (history indexers), [guide 13, Wallet App Architecture](13-wallet-app-architecture/README.md) (RPCs), and ADR-0007 (price sources).
