# ai/prompts/create-web-power-user.md

Request: Create a power-user web wallet: all 95 chains, swaps (LI.FI/Velora quotes), price alerts, address book, multi-account.
Read: `AGENTS.md`.
Read: `WALLET_BUILDER.md`.
Profile: `registry/profiles.json` entry `web-power-user` (Phase 8 template; run `node scripts/validate-registry.mjs` to re-check).

- Proposed UI contract: the 14-screen contract in docs/14, section 5.1, with every feature on.
- Foundation: `token-ui` (owner-approved).
- Chain and derivation coverage: all 95 chains (registry/chains.json; TON generation-only, Solana fully-hardened Ed25519).
- Verification required: generate with `node scripts/generate-project.mjs web-power-user`, build with `npm run build` (exit 0), verify the flows in a real browser with a disposable vault (create/import, balance load, receive QR renders, send flow reaches review without a broadcast, swap reaches a quote, price alert created, address book add, watch-only add).

Out of scope: inferring engine capabilities from the UI foundation, or claiming signing/broadcast support beyond what the registry evidences (EVM broadcast is implemented; the BTC/TRX/TON adapters still cannot broadcast). History is verified for 34 chains; bsc, base, opbnb, metis and fantom are balance-only (no working keyless indexer). (Updated 2026-12-16, launch loop iteration 36: 34 chains. Corrected 2026-12-04, docs-refresh-2: 28 chains — Aptos + Starknet joined 2026-12-04; was 26 chains. Corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1H-F47; was 27 chains, base omitted.)
