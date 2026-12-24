# web-wallet

- Platform: web
- Status: STARTER_IMPLEMENTED_AND_VERIFIED — Starter implemented and verified within its documented scope; not a complete wallet.
- Chains: btc (m/84'/0'/0'/0/i), eth (m/44'/60'/0'/0/i), trx (m/44'/195'/0'/0/i), ton (m/44'/607'/0' generation-only)
- Engine: trust-wallet-core 4.11.1 — IMPLEMENTED_AND_VERIFIED
- UI: token-ui / web-01-token-ui — IMPLEMENTED_AND_VERIFIED
- Verification: IMPLEMENTED_AND_VERIFIED

<!-- Derived from registry/profiles.json. Do not edit by hand; re-generate after any registry change. -->

Operations map (from `registry/profiles.json`): create I&V · derive I&V · restore I&V · receive I&V · balance I&V · history I&V · fee-quote DNT · plan-transfer I&V · local-sign I&V · verify-signature DNT.

## Implemented

- in-browser HD wallet creation (BIP-39 24 words, empty passphrase) with password-protected encrypted local vault (AES-256-GCM, PBKDF2 600k) and recovery confirmation reproducing identical addresses
- watch-only address derivation in the browser for BTC/ETH/TRX via wallet-core WASM with pre-WASM validation (Base58Check, checksum, private rejection, per-chain versions, R-01 point validation)
- 23 screens with honest loading/empty/stale/locked/gate-failed/error states (the 14-screen contract in docs/14 §5.1; swap, backup-shares, address-book and track-transaction are additional routes, and lock is an app state — 28 routes counted in src/app/app.tsx at main `4f9b33d9`, 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1H-F51)
- receive-QR display
- import of extended public keys only
- read-only mainnet balances and transaction history via per-chain adapters (95 chains, 191 RPCs, 56 testnets, 23 tokens in the registry export; balances verified on 94 chains, history verified on 34, 33 payable; Cardano is the one balance-blocked chain; the Android bundled registry copy is a separate, stale 87-chain / 174-RPC snapshot)
- offline send: transaction construction (plan-transfer) and local signing via wallet-core AnySigner for BTC/ETH/TRX/TON, with post-sign verification for BTC/ETH/TRX
- mainnet broadcast for EVM chains (live Send since 2026-11-29, owner order; broadcastSigned submits through the EVM adapter and reports 'unsupported' for the other chains)
- swap execution (§74, 2026-11-30): LI.FI + Velora quotes, exact-amount ERC-20 approval, offline signing, EVM broadcast → submitted → confirmed with explorer link
- live prices for the 22 default tokens via the CoinGecko feed with DexScreener/TonAPI fallback
- optional auto-lock (OFF by default; toggle + duration on /security; vault locks after the chosen period, unlocking needs the password, raw derived key not stored while on)

## Missing

- broadcast for the BTC/TRX/TON adapters (EVM broadcast is implemented; the other adapters still throw)
- TON fee-quote (send preview reports unavailable; signing still works with a seqno)
- TON post-sign verification (partial only: no-error + 32-byte hash + BOC magic, no BOC re-parse)
- live-browser balance/history run on a normal network (adapters verified in Node; history loading diagnosed as sandbox-network, unproven outside it — the app's own CSP does not block these fetches: every mainnet history/RPC origin is pinned in connect-src (all 11 historyBaseUrl hosts, all 170 RPC hosts and all mainnet adapter fetch hosts, verified first-hand 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1H-F55; the CSP is enforced in a served preview via vite preview headers and the build-time meta CSP, so the mechanism was plausible but the origins are all pinned))
- on-device derivation (web has no on-device concept — derivation is in-browser WASM)

## Security boundaries

- mnemonics, seeds, private keys, private extended keys, vault keys and wallet handles stay inside the trusted key/vault boundary
- chain adapters never receive secrets or secret-bearing objects
- UI never holds secrets and never owns transaction authority or signing policy

## Security notes

- The web boundary (apps/web/src/engine/boundary.ts) derives all 6 published fixture addresses exactly (BTC/ETH/TRX indices 0 and 1) via wallet-core 4.11.1 WASM; 172 test files: 4,463 tests passed and 5 skipped (gates at main `d436dfe3`, 2026-12-04, fix-remainders merge, CI web job run 47204035334 attempt 2; was 171 files / 4,393 passed at the merged fix-audit-3 tip `9a8c5477`, 2026-12-03, final re-pin pass; was 164 files / 4,182 passed at the fix-audit-3-b tip, 2026-12-02, fix-audit-3 Lane B; the 3,479-passed figure was the gates at token-gaps `bcf180e`, 2026-11-29, fix-all programme; the 3,477-passed figure was the gates at `658937d`, the 3,459-passed figure the gates at `65daa64`); vite build exits 0; live site serves index-CIFdVPkO.js, root 200, asset 200 (gh-pages `5e2b8499`, main `d436dfe3`). 4.11.1 is the repository pin (web and tools); 4.9.2 is the guides' reference engine. CLI derivation evidence alone does not verify this integration — the boundary tests do.
- WEB-01 pre-approves token-ui, registry foundation web-01-token-ui, as the web UI foundation. Phase 5 inspection is complete (2026-11-10). token-ui (pin 6380d5d4, MIT) is vendored into apps/web/src/ui/; the 14-screen contract from docs/14 section 5.1 is implemented and the app now has 14 screens; send is implemented as offline signing with EVM broadcast (live Send since 2026-11-29).
- The visual direction is style B (polished financial: flat, hairline, tabular, real semantic colour), owner-picked 2026-11-27, superseding Bawa Balanced (STYLE-04) and its 4-colour cap (docs/DECISIONS.md §34); only the QR share-card templates and the Welcome illustration keep the paper/comic touch. The 14-screen contract in docs/14-wallet-app-implementation section 5.1 is the single source of truth for screens.
- Planned generation uses BIP-39 with 24 words and an empty passphrase. Fixed derivation policy: BTC m/84'/0'/0'/0/i; ETH m/44'/60'/0'/0/i; TRX m/44'/195'/0'/0/i. Account 0 and receiving branch 0 are fixed. Watch-only derivation is restricted to BTC, ETH and TRX; the web boundary verifies it in-browser via the boundary tests.
- TON is a single address at m/44'/607'/0', wallet V4 R2, wallet ID 698983191. TON has no xpub; watch-only is by public address, and the web wallet has TON balance/history adapters and offline signing for it.
- The end-to-end send/sign/broadcast/confirm flow remains DOCUMENTED_NOT_TESTED; transaction construction (plan-transfer) and local signing exist in apps/web, but Send broadcast is implemented in the web profile for EVM only (live Send since 2026-11-29, owner order; STON.fi swap orders broadcast to TON mainnet when the unverified paths are enabled).
- Mainnet is the default (ADR-0003); testnet is for demonstration/testing only.
- M-38 confirmation policies are implemented as an evaluator module (apps/web/src/engine/confirmation-policy.ts: BTC 6 confirmations as a customary recommendation; ETH finalised, retaining "12" only as an unsourced extra minimum, never as a substitute for finality; TRX 19 distinct SRs of 27 via /walletsolidity/*; TON 1 masterchain seqno after inclusion plus an outgoing-message outcome check) but are not yet wired into a live send/receive flow.

## Verification requirements

- derivation reproduces the published fixtures
- no secret reaches adapters, UI state, logs or telemetry
- starter builds from a clean checkout
- 14-screen contract coverage checked against docs/14 section 5.1
- the token-ui foundation completes Phase 5 inspection before adoption and retains UI-only responsibilities (met: Phase 5 inspection done 2026-11-10; foundation adopted in Phase 6)
- Trust Wallet Core 4.11.1 integration is verified for the web profile without exposing secrets or signing authority to the UI
- the fixed derivation policy is preserved, including BTC/ETH/TRX-only watch-only derivation and TON single-address generation-only
- broadcast and confirmation-policy wiring have separate implementation and verification evidence on testnet (transaction construction, send, signing and EVM broadcast are implemented in apps/web; non-EVM broadcast is not)

## Sources

- tools/hdwallet-gen
- docs/11-trust-wallet-and-independent-verification
- docs/14-wallet-app-implementation
- docs/mainnet/MAINNET-GUIDE.md
- web-01-token-ui
- WEB-01
- style B (supersedes STYLE-04, docs/DECISIONS.md §34)
- M-38
