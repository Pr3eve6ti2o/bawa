# ADR-0003 — Mainnet-first direction

## Context

On 2026-11-14, the owner ordered a mainnet-first direction. The repository is primarily built for mainnet, not testnet; testnet code remains secondary and for testing.

`docs/archive/mainnet-gap-assessment.md` marks all four chains NOT ready. As of 2026-11-14: no broadcast existed; all send, broadcast, token, and contract functions threw. The owner declined M-35 funding on 2026-11-13, so no live-send verification existed. TON is receive-only under the owner's scope. (Update 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1G-F16: the "no broadcast" state is superseded — EVM broadcast is implemented behind the single Send tap and the first live mainnet send succeeded 2026-11-29; see the 2026-12-01 amendment below. Non-EVM chains still cannot broadcast.)

## Decision

The README, capability map, and gap assessment will frame mainnet as primary and testnet as testing-only. Keep testnet code as secondary support. Nothing may claim mainnet readiness the repository does not have.

## Status

accepted

## Amendment (2026-12-01, Phase 4 Lane 4E)

EVM broadcast is now implemented (CREATE-THIS-SPEC §0.1/§73) and the first live mainnet send succeeded 2026-11-29 (OP Mainnet, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250, receipt status 1). The Decision (mainnet-first framing) stands; only the state description in Context/Consequences (“No broadcast exists”, “Mainnet sending remains unavailable”) is stale — it describes the 2026-11-13 state. Other chains still cannot broadcast.

## Consequences

- The gap assessment is the honest readiness record.
- The repository stays testnet-safe in behaviour while mainnet-first in direction.
- Mainnet sending is now available for EVM chains (single Send tap; first live send 2026-11-29, OP Mainnet) and remains unavailable for non-EVM chains; changing the framing does not close the implementation or verification gaps. (Bullet corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1G-F16 — also corrected 2026-12-02, fix-audit-3 C-M50; it previously read "Mainnet sending remains unavailable".)
- Any mainnet claim needs executed evidence.
