# ai/prompts/create-web-multichain-portfolio.md

Request: Create a multi-chain portfolio web wallet: the 22 curated chains, dashboard with progressive hero, prices with fallbacks, history where verified, watch-only add.
Read: `AGENTS.md`.
Read: `WALLET_BUILDER.md`.
Profile: `registry/profiles.json` entry `web-multichain-portfolio` (Phase 8 template; run `node scripts/validate-registry.mjs` to re-check).

- Proposed UI contract: the 14-screen contract in docs/14, section 5.1, narrowed by the template — full wallet flows on the 22 curated chains; Swap, Price alerts, Address book and Wallets are switched off and render the template notice.
- Foundation: `token-ui` (owner-approved).
- Chain and derivation coverage: the 22 curated chains (registry/chains.json derivation templates; TON generation-only, Solana fully-hardened Ed25519).
- Verification required: generate with `node scripts/generate-project.mjs web-multichain-portfolio`, build with `npm run build` (exit 0), verify the flows in a real browser with a disposable vault (create/import, balance load, receive QR renders, send flow reaches review without a broadcast, watch-only add).

Out of scope: inferring engine capabilities from the UI foundation, or claiming signing/broadcast support beyond what the registry evidences (EVM broadcast is implemented; the BTC/TRX/TON adapters still cannot broadcast). History is verified for 18 of the 22 curated chains; bsc, opbnb, metis and fantom are balance-only (no working keyless indexer).
