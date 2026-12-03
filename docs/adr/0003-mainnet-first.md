# ADR-0003 — Mainnet-first direction

## Context

On 2026-11-14, the owner ordered a mainnet-first direction. The repository is primarily built for mainnet, not testnet; testnet code remains secondary and for testing.

`docs/archive/mainnet-gap-assessment.md` marked all four chains NOT ready at 2026-11-14 (superseded in part 2026-11-29 — see the banner there; the live readiness record is `docs/CAPABILITY-MAP.md` §8–§9). EVM broadcast is live since 2026-11-29 (first live send, OP Mainnet, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250); non-EVM broadcast remains disabled. The owner declined M-35 funding on 2026-11-13, so no live-send verification existed then. TON is receive-only under the owner's scope.

## Decision

The README, capability map, and gap assessment will frame mainnet as primary and testnet as testing-only. Keep testnet code as secondary support. Nothing may claim mainnet readiness the repository does not have.

## Status

accepted

## Amendment (2026-12-01, Phase 4 Lane 4E)

EVM broadcast is now implemented (CREATE-THIS-SPEC §0.1/§73) and the first live mainnet send succeeded 2026-11-29 (OP Mainnet, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250, receipt status 1). The Decision (mainnet-first framing) stands; only the state description in Context/Consequences (“No broadcast exists”, “Mainnet sending remains unavailable”) is stale — it describes the 2026-11-13 state. Other chains still cannot broadcast.

## Consequences

- The capability map (§8–§9) is the honest readiness record; the 2026-11-14 gap assessment is superseded in part (see the banner there).
- The repository stays testnet-safe in behaviour while mainnet-first in direction.
- Mainnet sending is now available for EVM chains (single Send tap; first live send 2026-11-29, OP Mainnet) and remains unavailable for non-EVM chains; changing the framing does not close the implementation or verification gaps. (Bullet corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1G-F16 — also corrected 2026-12-02, fix-audit-3 C-M50; it previously read "Mainnet sending remains unavailable".)
- Any mainnet claim needs executed evidence.
