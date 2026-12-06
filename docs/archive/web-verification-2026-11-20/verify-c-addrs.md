# Verify C — valid mainnet addresses, 2026-11-19: PASS

This file is the Verify C report: the valid-mainnet-addresses verification
for the web wallet, on 2026-11-19. Verify C is the third of six verifies
(A–F). Its question is whether the addresses the wallet derives are valid
mainnet addresses — not merely well-formed strings, but addresses that are
correctly checksummed, on the right network, and confirmed by independent
checks. A string that looks like an address but fails its checksum, or
that belongs to a testnet, would send funds nowhere or to the wrong
network.

## Verdict: PASS

## What was checked

Three independent checks were run per address. "Independent" means each
check uses a different method and a different source, so that a flaw in
one check cannot produce a false pass in all three:

1. **Format and checksum.** The address is checked against its chain's
   format rules and its checksum (where the chain has one): the Bech32
   checksum for Bitcoin's `bc1q…` addresses, the EIP-55 mixed-case
   checksum for Ethereum, the Base58Check checksum for Tron, and the
   TON address format and flags.
2. **Wallet Core validation.** `CoinTypeExt.validate` is run on each
   derived address, using Wallet Core itself as the second check.
3. **External confirmation.** The address is checked against an external
   source — the chain's public explorer or a second library — as the
   third check.

The addresses checked are the fresh-mnemonic addresses (derived from a
fresh disposable mnemonic, never printed, never committed) and the fixture
vectors from Verify B. The negative controls were also run: malformed
addresses, wrong-network addresses, and bad checksums were all rejected,
proving the checks reject as well as accept.

## Notes — the honest caveats

Three caveats are recorded, because a verify that hides its caveats is a
verify that overclaims:

- **TON `UQ` is non-bounceable, not bounceable.** A TON address starting
  with `UQ` is a non-bounceable address; one starting with `EQ` is
  bounceable. An earlier note described a `UQ` address as bounceable.
  That was wrong, and it matters: a bounceable address returns funds to
  the sender if the destination cannot receive them, and a
  non-bounceable address does not. The addresses in this verify are
  `UQ` — non-bounceable — and they are recorded as such.
- **Wallet Core `validate` alone does not prove checksum or network for
  ETH and TON.** The `validate` call checks that the address is
  well-formed for the chain; it does not by itself prove the checksum is
  right (for ETH) or the network is mainnet (for TON). That is why this
  verify runs three checks per address, not one: the checksum check and
  the external check carry the weight `validate` cannot.
- **Address strings alone cannot prove network for TRX and ETH.** An
  address string does not carry its network: a Tron address and an
  Ethereum address are strings, and the string alone does not say which
  network it belongs to. The network is proven by the derivation path
  and the endpoint the address was checked against, not by the string.
  This verify records the path and the endpoint for each address, so the
  network claim rests on them.

## Test counts

- **Vitest wallet: 105 tests passed.**
- **Vitest engine: 68 tests passed.**

The two suites together (173 tests) cover the wallet core and the engine
that the address checks run through. Both passed fully at the verify
date.

## Sol calls: 0

No Sol calls were made for this verify. The checks were run hands-on.

## What this verify does not prove

Verify C proves the addresses are valid mainnet addresses. It does not
prove the addresses hold funds (Verify D), that the wallet can sign for
them (Verify E), or that the addresses are handled without leaking
secrets (Verify F). It also does not prove the addresses belong to the
user: the derivation proof (Verify B) is what ties an address to a seed
phrase, and this verify builds on it.

## Where to look next

- `verify-d-balances.md` (this folder) — Verify D.
- `verify-b-derive.md` (this folder) — Verify B, the derivation proof.
- `rebuild-evidence.md` (this folder) — the probe results, including
  the per-chain pubkey rules.
