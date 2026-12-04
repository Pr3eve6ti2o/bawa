# ai/prompts/create-web-minimal-starter.md

Request: Create a minimal web wallet: a single-chain (Ethereum) HD wallet with create/import, balance, send and receive with QR.
Read: `AGENTS.md`.
Read: `WALLET_BUILDER.md`.
Profile: `registry/profiles.json` entry `web-minimal-starter` (Phase 8 template; run `node scripts/validate-registry.mjs` to re-check).

- Proposed UI contract: the 14-screen contract in docs/14, section 5.1, narrowed by the template — Send and Receive only, plus Home and Assets; Swap, Price alerts, Address book and Wallets are switched off and render the template notice.
- Foundation: `token-ui` (owner-approved).
- Chain and derivation coverage: Ethereum only (m/44'/60'/0'/0/i).
- Verification required: generate with `node scripts/generate-project.mjs web-minimal-starter`, build with `npm run build` (exit 0), verify the flows in a real browser with a disposable vault (create/import, balance load, receive QR renders, send flow reaches review; verification stops at review — no broadcast is performed in verification, even though EVM broadcast is implemented in the app since 2026-11-29).

Out of scope: inferring engine capabilities from the UI foundation, or claiming signing/broadcast support beyond what the registry evidences (EVM broadcast is implemented; the BTC/TRX/TON adapters still cannot broadcast).
