# `apps/web/src/wallet/`

The web wallet's core logic: chains, vault, signing, balances/history, prices, swaps and payment pages. Screens render; this directory decides. 175 tracked files, including `adapters/` (32 files — see `adapters/README.md`).

Key files:

- `chains.ts` — the 87-chain table (`CHAINS`, `SUPPORTED_CHAINS`); `chainConfig` / `pathFor` lookups; `availableFor('history' | 'balance')` pins 30 history / 66 balance chains.
- `chains-expanded.ts` — the 65 expansion chains (`EXPANDED_CHAIN_COUNT = 65`; 45 EVM + 17 non-EVM (9 Cosmos + 8 other) + 3 OKX-reference).
- `tokens.ts` — `DEFAULT_TOKENS` (23; the 23rd is Starknet ETH, payment-picker only) and `DEFAULT_ENABLED_CHAINS` (22 curated chains).
- `vault.ts`, `vault-crypto.ts`, `auto-lock.ts` — the local vault: PBKDF2-SHA256 600,000 + AES-GCM-256, key in memory only, auto-lock 0/1/5/15/60/1440 min (off by default).
- `core.ts` — wallet creation/restore (`createWallet`, `restoreWallet`), `deriveAddresses`, `createPartialSigner` / `withSigningKey` (signers revoked on lock).
- `send.ts` — offline signers (`signEvmOffline`, `signBtcOffline`, `signTrxOffline`, `signTonOffline`, `signSolOffline`, `signSplOffline`) and `broadcastSigned` (EVM-only, behind the Send tap).
- `run-send-simulation.ts` — G-02 pre-send simulation: live preview + freshness check before every signing; verified on 21 of the 22 curated chains (all but DOGE).
- `api-key.ts`, `payment-pages.ts`, `payment-chains.ts` — per-phrase API keys (HKDF-SHA256, `bwk_` prefix), payment pages (`/pay`), 30 payable chains (= `availableFor('history')`).
- `swap-execution.ts`, `swap-quotes.ts`, `swap-providers.ts`, `relay-quotes.ts`, `velora-quotes.ts`, `stonfi-quotes.ts`, `stonfi-signing.ts`, `gaszip-refuel.ts` — swap quotes + execution (quote → allowance → approval → signing → broadcast → confirmation).
- `prices.ts`, `price-fallbacks.ts`, `price-alerts.ts` — CoinGecko first with CoinLore/Coinbase/DexScreener/TonAPI fallbacks; foreground-only price alerts.
- `token-verification.ts`, `lookalike.ts`, `address-book.ts`, `activity-timeline-data.ts`, `onramp.ts`, `buy-providers.ts`, `template.ts`, `clear-signing.ts`, `backup-shares.ts`, `devnet.ts` — token verification, Kenning lookalike defence, address book, timeline data, Buy providers, Phase 8 templates, ERC-7730 clear signing, Shamir backup shares, devnet mode.

Boundaries: chain adapters never receive mnemonics, seeds, private keys, xprvs or vault keys, including in tests. Secrets never cross from the vault into watch-only or public network layers. See `ARCHITECTURE.md` and `docs/CREATE-THIS-SPEC.md` (§2–§5, §12A, §32).
