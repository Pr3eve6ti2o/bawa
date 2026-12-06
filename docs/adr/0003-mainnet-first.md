# ADR-0003: Mainnet first — testnets are for testing only

- **Status:** Accepted
- **Date:** 2026-11-14 (amended 2026-12-01; consequences corrected 2026-12-02)
- **Deciders:** Repository owner

## Context

A wallet can run against two kinds of network. Mainnet is the real network:
real funds, real fees, irreversible transactions. A testnet is a parallel
network that mimics mainnet with valueless test tokens, meant for trying
things out without risk. Bawa had to decide which one it treats as primary,
because the choice runs through everything: which addresses the wallet
derives, which endpoints it calls, what the screens say, and what a user
can lose by mistake.

The owner ordered on 2026-11-14 that mainnet is primary. The wallet is a
real wallet for real funds, and testnets exist only so features can be
tested safely before they touch mainnet. That order was later amended on
2026-12-01 to record how each chain family actually stands, and the
consequences section was corrected on 2026-12-02 to match the code as it
then was.

The state of the chains at the time of the amendment: EVM broadcast — the
ability to send a signed transaction to the network — has been live since
the first live send on 2026-11-29, an OP Mainnet transaction
(`0x51fb1b…682a05`, block 160,185,250). Non-EVM broadcast is disabled: the
wallet can construct and sign transactions offline for Bitcoin, Tron, and
Toncoin, but it does not broadcast them. TON is receive-only in practice:
the wallet can derive a TON address and receive funds at it, but it does
not send TON.

## Decision

- Mainnet is the wallet's primary network. All default behaviour —
  address derivation, balance and history lookups, and any broadcast —
  targets mainnet.
- Testnets are for testing only. They are never a default, never a
  fallback for a failed mainnet call, and never presented to the user as
  an equal choice.
- EVM chains broadcast live, behind the user's explicit Send tap.
  Non-EVM broadcast stays disabled. TON is receive-only.

## Options considered

- **Mainnet primary, testnet testing-only (chosen).** Matches the wallet's
  purpose as a real wallet, and keeps test funds and real funds from ever
  being confused.
- **Testnet-first development with mainnet as a later switch.** Rejected.
  It would have meant building and verifying the wallet against networks
  whose behaviour differs from mainnet, then re-verifying everything at
  the switch.
- **Dual-network wallet with a user-facing network switch.** Rejected as
  the default posture. A switch invites the exact mistake this decision
  exists to prevent: a user sending real funds on a testnet, or test
  funds on mainnet, because the current network was not clear.

## Consequences

- The wallet derives mainnet addresses only. A mainnet address is never
  shown alongside a testnet address as if the two were interchangeable.
- Balance, history, and price lookups call mainnet endpoints. A failed
  mainnet call reports "unavailable"; it never silently falls back to a
  testnet endpoint that would return different data.
- EVM sends broadcast on mainnet after the user taps Send. The broadcast
  path is single-tap: the earlier two-step "Sign offline" then "Send now"
  flow is gone (see `apps/web/AGENTS.md`).
- Non-EVM sends sign offline and stop there. The screens say so plainly
  ("Send signed — not broadcast") rather than presenting the send as
  complete.
- TON addresses can receive funds; the wallet does not offer to send TON.
- Any testnet support added later must arrive as a deliberate, separately
  decided feature, with its own record, and must not change the mainnet
  default.

## Amendments

- **2026-12-01:** The per-chain broadcast state is recorded as it stands:
  EVM broadcast live since the first live send (2026-11-29, OP Mainnet);
  non-EVM broadcast disabled; TON receive-only.
- **2026-12-02:** The consequences section was corrected to match the
  code at that date (the earlier wording overstated what non-EVM chains
  could do).

## Related records

- The first live send is recorded in the guide and in the verification
  history under `docs/archive/`.
- `apps/web/src/wallet/send.ts` — the offline signing and broadcast code,
  including the disabled broadcast path for non-EVM chains.
- `apps/web/src/engine/confirmation-policy.md` — how the wallet confirms
  transactions on Tron and TON once they are on the network.
