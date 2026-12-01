# ai/prompts/create-web-merchant-receive.md

Request: Create a merchant receive-only web wallet: receive, QR cards (Template A pattern, WCAG AA contrast), payment links, watch-only tracking, no send path.
Read: `AGENTS.md`.
Read: `WALLET_BUILDER.md`.
Profile: `registry/profiles.json` entry `web-merchant-receive` (Phase 8 template; run `node scripts/validate-registry.mjs` to re-check).

- Proposed UI contract: the 14-screen contract in docs/14, section 5.1, narrowed by the template — Receive is the whole product; Send, Swap, Price alerts, Address book and Wallets are switched off and render the template notice.
- Foundation: `token-ui` (owner-approved).
- Chain and derivation coverage: the 22 curated chains (registry/chains.json derivation templates; TON generation-only, Solana fully-hardened Ed25519).
- Verification required: generate with `node scripts/generate-project.mjs web-merchant-receive`, build with `npm run build` (exit 0), verify the flows in a real browser with a disposable vault (create/import, balance load, receive QR renders on the Template A card, payment link carries chain + address + amount, /send renders the template notice, watch-only add).

Out of scope: inferring engine capabilities from the UI foundation, or claiming signing/broadcast support beyond what the registry evidences. This template has no send path by design.
