# web-power-user

- Platform: web
- Status: STARTER_IMPLEMENTED_AND_VERIFIED — Starter implemented and verified within its documented scope; not a complete wallet.
- Template: power user — all 87 chains, swaps (LI.FI/Velora quotes), price alerts, address book, multi-account.
- Chains: all 87 chains in registry/chains.json (see registry/profiles.json for the full list)
- Engine: trust-wallet-core 4.9.3 — IMPLEMENTED_AND_VERIFIED
- UI: token-ui / web-01-token-ui — IMPLEMENTED_AND_VERIFIED
- Verification: IMPLEMENTED_AND_VERIFIED

<!-- Derived from registry/profiles.json. Do not edit by hand; re-generate after any registry change. -->

Operations map (from `registry/profiles.json`): create I&V · derive I&V · restore I&V · receive I&V · balance I&V · history I&V · fee-quote DNT · plan-transfer I&V · local-sign I&V · verify-signature DNT.

## Implemented

- in-browser HD wallet creation (BIP-39 24 words, empty passphrase) with password-protected encrypted local vault (AES-256-GCM, PBKDF2 600k) and recovery confirmation reproducing identical addresses, for all 87 chains
- multi-chain dashboard with the progressive hero total, live prices via the CoinGecko provider (ADR-0007) with fallbacks, and transaction history where verified (26 chains; bsc, base, opbnb, metis and fantom are balance-only)
- receive with address QR and payment-request QR (payment URI with amount) on the Template A QR card
- offline send flow to review with transaction construction (plan-transfer) and local signing via wallet-core AnySigner
- swap quotes on the /swap screen (LI.FI + Velora), exact-amount ERC-20 approval and offline signing
- price alerts on held tokens (owner-named 24th UX point)
- address book with lookalike-address warnings before send
- multi-account management on the Wallets screen
- watch-only address derivation in the browser for BTC/ETH/TRX via wallet-core WASM with pre-WASM validation
- watch-only add from the dashboard (watched balances shown alongside vault balances)
- import of extended public keys only
- screens with honest loading/empty/stale/locked/gate-failed/error states
- live prices via the CoinGecko feed with DexScreener/TonAPI fallback, all 87 chains
- optional auto-lock (OFF by default; toggle + duration on /security; vault locks after the chosen period, unlocking needs the password, raw derived key not stored while on)

## Missing

- broadcast for the BTC/TRX/TON adapters (EVM broadcast is implemented; the other adapters still throw)
- TON fee-quote (send preview reports unavailable; signing still works with a seqno)
- TON post-sign verification (partial only: no-error + 32-byte hash + BOC magic, no BOC re-parse)
- fee estimator still missing; price feed exists (apps/web/src/wallet/prices.ts, CoinGecko, all 87 chains)
- live-browser balance/history run (adapters verified in Node; history loading diagnosed as sandbox-network, unproven outside it — the app's own CSP does not block these fetches: every mainnet history/RPC origin is pinned in connect-src (all 11 historyBaseUrl hosts, all 170 RPC hosts and all mainnet adapter fetch hosts, verified first-hand 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1H-F55; the CSP is enforced in a served preview via vite preview headers and the build-time meta CSP, so the mechanism was plausible but the origins are all pinned))
- on-device derivation (web has no on-device concept - derivation is in-browser WASM)

## Security boundaries

- mnemonics, seeds, private keys, private extended keys, vault keys and wallet handles stay inside the trusted key/vault boundary
- chain adapters never receive secrets or secret-bearing objects
- UI never holds secrets and never owns transaction authority or signing policy

## Security notes

- The web boundary (apps/web/src/engine/boundary.ts) derives all 6 published fixture addresses exactly (BTC/ETH/TRX indices 0 and 1) via wallet-core 4.9.3 WASM. 4.9.3 is the repository pin and the guides' reference engine. CLI derivation evidence alone does not verify this integration — the boundary tests do.
- WEB-01 pre-approves token-ui, registry foundation web-01-token-ui, as the web UI foundation. Phase 5 inspection is complete (2026-11-10). token-ui (pin 6380d5d4, MIT) is vendored into apps/web/src/ui/.
- The visual direction is style B (polished financial: flat, hairline, tabular, real semantic colour), owner-picked 2026-11-27, superseding Bawa Balanced (STYLE-04) and its 4-colour cap (docs/DECISIONS.md §34); only the QR share-card templates and the Welcome illustration keep the paper/comic touch.
- Planned generation uses BIP-39 with 24 words and an empty passphrase. Fixed derivation policy: BTC m/84'/0'/0'/0/i; ETH m/44'/60'/0'/0/i; TRX m/44'/195'/0'/0/i. Account 0 and receiving branch 0 are fixed. Watch-only derivation is restricted to BTC, ETH and TRX; the web boundary verifies it in-browser via the boundary tests.
- TON is a single address at m/44'/607'/0', wallet V4 R2, wallet ID 698983191. TON has no xpub; watch-only is by public address, and the web wallet has TON balance/history adapters and offline signing for it.
- Mainnet is the default (ADR-0003); testnet is for demonstration/testing only.
- The template narrows chains and features only; it does not change derivation, signing or broadcast policy. The EVM send path is the starter's (live Send since 2026-11-29, owner order).

## Verification requirements

- derivation reproduces the published fixtures
- no secret reaches adapters, UI state, logs or telemetry
- starter builds from a clean checkout
- 14-screen contract coverage checked against docs/14 section 5.1
- the token-ui foundation completes Phase 5 inspection before adoption and retains UI-only responsibilities (met: Phase 5 inspection done 2026-11-10; foundation adopted in Phase 6)
- Trust Wallet Core 4.9.3 integration is verified for the web profile without exposing secrets or signing authority to the UI
- the fixed derivation policy is preserved, including BTC/ETH/TRX-only watch-only derivation and TON single-address generation-only
- any future transaction construction, send, sign, broadcast or confirmation-policy enforcement has separate implementation and verification evidence on testnet

## Sources

- tools/hdwallet-gen
- docs/11-trust-wallet-and-independent-verification
- docs/14-wallet-app-implementation
- docs/mainnet/MAINNET-GUIDE.md
- web-01-token-ui
- WEB-01
- style B (supersedes STYLE-04)
- M-38
- docs/04-wallet-generation
