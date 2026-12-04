# ai/prompts/create-evm-wallet.md

Request: Create an ETH-focused wallet under the proposed EVM profile.
Read: `AGENTS.md`.
Read: `WALLET_BUILDER.md`.
Profile: `registry/profiles.json` entry `evm-wallet` (validated in Phase 3; run `node scripts/validate-registry.mjs` to re-check).

- Proposed chain and derivation reference: ETH — `m/44'/60'/0'/0/i`.
- Proposed chain-state policy: finalized.
- Capability boundary: ETH derivation does not establish generic EVM operation.
- Verification required: Phase 3 validation covering ETH derivation and the finalized policy before promising this profile; exact procedures, passing evidence and generic EVM-operation evidence: OPEN.

Out of scope: generic EVM-operation claims inferred from ETH derivation alone, and signing/broadcast (implemented in the app — EVM broadcast live since 2026-11-29 — not built by this prompt).
