# web-minimal-starter

- Platform: web
- Status: STARTER_IMPLEMENTED_AND_VERIFIED — Starter implemented and verified within its documented scope; not a complete wallet.
- Template: single-chain (Ethereum) HD wallet — create/import, balance, send, receive with QR. Smallest surface, fastest to verify.
- Chains: eth (m/44'/60'/0'/0/i)
- Engine: trust-wallet-core 4.9.3 — IMPLEMENTED_AND_VERIFIED
- UI: token-ui / web-01-token-ui — IMPLEMENTED_AND_VERIFIED
- Verification: IMPLEMENTED_AND_VERIFIED

<!-- Derived from registry/profiles.json. Do not edit by hand; re-generate after any registry change. -->

Operations map (from `registry/profiles.json`): create I&V · derive I&V · restore I&V · receive I&V · balance I&V · history I&V · fee-quote DNT · plan-transfer I&V · local-sign I&V · verify-signature DNT.

## Implemented

- in-browser HD wallet creation (BIP-39 24 words, empty passphrase) with password-protected encrypted local vault (AES-256-GCM, PBKDF2 600k) and recovery confirmation reproducing identical addresses, Ethereum only
- single-chain dashboard with the progressive hero total, live prices via the CoinGecko provider (ADR-0007) and transaction history for Ethereum
- receive with address QR and payment-request QR (payment URI with amount)
- offline send flow to review with transaction construction (plan-transfer) and local signing via wallet-core AnySigner for Ethereum
- watch-only address derivation in the browser for Ethereum via wallet-core WASM with pre-WASM validation
- import of extended public keys only
- screens with honest loading/empty/stale/locked/gate-failed/error states; features switched off by the template render the template notice instead of their screen

## Missing

- swap screen (no swap quotes in this template)
- price alerts
- address book
- multi-account management (Wallets screen)
- chains other than Ethereum (no second chain in this template)
- fee estimator still missing; price feed exists (apps/web/src/wallet/prices.ts, CoinGecko, all 87 chains)

## Security boundaries

- mnemonics, seeds, private keys, private extended keys, vault keys and wallet handles stay inside the trusted key/vault boundary
- chain adapters never receive secrets or secret-bearing objects
- UI never holds secrets and never owns transaction authority or signing policy

## Security notes

- The web boundary (apps/web/src/engine/boundary.ts) derives all 6 published fixture addresses exactly (BTC/ETH/TRX indices 0 and 1) via wallet-core 4.9.3 WASM. 4.9.3 is the repository pin and the guides' reference engine. CLI derivation evidence alone does not verify this integration — the boundary tests do.
- WEB-01 pre-approves token-ui, registry foundation web-01-token-ui, as the web UI foundation. Phase 5 inspection is complete (2026-11-10). token-ui (pin 6380d5d4, MIT) is vendored into apps/web/src/ui/.
- The visual direction is style B (polished financial: flat, hairline, tabular, real semantic colour), owner-picked 2026-11-27, superseding Bawa Balanced (STYLE-04) and its 4-colour cap (docs/DECISIONS.md §34); only the QR share-card templates and the Welcome illustration keep the paper/comic touch.
- Planned generation uses BIP-39 with 24 words and an empty passphrase. Fixed derivation policy: ETH m/44'/60'/0'/0/i. Account 0 and receiving branch 0 are fixed.
- Mainnet is the default (ADR-0003); testnet is for demonstration/testing only.
- The template narrows chains and features only; it does not change derivation, signing or broadcast policy. The EVM send path is the starter's (live Send since 2026-11-29, owner order).

## Verification requirements

- derivation reproduces the published ETH fixtures (ETH indices 0 and 1)
- no secret reaches adapters, UI state, logs or telemetry
- starter builds from a clean checkout
- screen coverage checked against the template's screen set (features switched off by the template render the template notice instead of their screen)
- the token-ui foundation completes Phase 5 inspection before adoption and retains UI-only responsibilities (met: Phase 5 inspection done 2026-11-10; foundation adopted in Phase 6)
- Trust Wallet Core 4.9.3 integration is verified for the web minimal-starter profile without exposing secrets or signing authority to the UI
- the fixed derivation policy is preserved for ETH only (m/44'/60'/0'/0/i), including ETH-only watch-only derivation
- any future transaction construction, send, sign, broadcast or confirmation-policy enforcement for ETH has separate implementation and verification evidence on testnet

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
