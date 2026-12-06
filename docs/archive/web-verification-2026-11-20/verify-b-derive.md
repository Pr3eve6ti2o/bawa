# Verify B — creation, recovery, and derivation at `fe6fd76`, 2026-11-19: PASS

This file is the Verify B report: the creation, recovery, and derivation
verification for the web wallet at commit `fe6fd76`, on 2026-11-19.
Verify B is the second of six verifies (A–F). Its question is whether the
wallet can create a wallet, restore one from a recovery phrase, and derive
the right addresses from it. A wallet that derives the wrong addresses
from a seed phrase is a wallet that loses funds, so this verify checks the
derivation against the published vectors — the known-good addresses for
known mnemonics — rather than against the wallet's own claims.

## Verdict: PASS

## What was checked

The verification ran at `fe6fd76`, on 2026-11-19. Four checks ran:

1. **Wallet Core WASM hash matches.** The WASM binary's size and hash
   were checked against the verified values (10,422,325 bytes, SHA-256
   `13a18a38…77217`; see ADR-0001). A mismatched binary would mean the
   derivation runs on unverified code, and the verify would fail before
   any address was derived.
2. **Fresh 24-word mnemonic.** A fresh mnemonic was generated in the
   browser flow: 24 words, valid under BIP-39 (`Mnemonic.isValid` true).
   The generation uses the device's randomness, and the words are shown
   once for write-down.
3. **Fixture vectors.** The derived addresses were checked against the
   published fixture vectors:
   - BTC: `bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd` (native SegWit,
     `m/84'/0'/0'/0/0`).
   - ETH: `0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7`
     (`m/44'/60'/0'/0/0`).
   - TRX: `TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c` (`m/44'/195'/0'/0/0`).
   - TON: `UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn`
     (`m/44'/607'/0'`, non-bounceable, workchain 0).
   Every vector matched exactly.
4. **TRX 33-byte trap reproduced.** The trap — passing the 33-byte
   compressed key to Tron's address derivation, which aborts the WASM
   module — was reproduced, and the correct 65-byte uncompressed path was
   confirmed to derive the right address. The trap is a property of
   Wallet Core's per-chain key handling, and reproducing it proves the
   wallet knows the rule rather than accidentally avoiding it.
5. **Vitest core + chains: 27 of 27 passed.** The derivation and registry
   test suites passed fully: `core.test.ts` and `chains.test.ts` together
   ran 27 tests, all passing.

## What the vectors prove

A fixture vector is a known answer: a specific mnemonic derives a
specific address, published by the Wallet Core project and checkable by
anyone. Matching the vectors proves the wallet's derivation is the same
derivation Wallet Core defines — not a local variant that happens to
produce plausible-looking addresses. The four addresses above are the
proof for the four launch chains, and the 27 passing tests are the proof
that the derivation code, the registry, and the vectors agree with each
other.

## Sol calls: 0

No Sol calls were made for this verify. The checks were run hands-on, and
the addresses above are the recorded outputs.

## What this verify does not prove

Verify B proves creation, recovery, and derivation. It does not prove the
addresses are valid on their networks in the stronger sense — that they
are checksummed, on the right network, and confirmed by independent
checks. That is Verify C. It does not prove balances, history, signing,
or secret handling — Verifies D, E, and F. Each has its own report.

## Where to look next

- `verify-c-addrs.md` (this folder) — Verify C.
- `verify-a-build.md` (this folder) — Verify A, the precondition.
- `rebuild-evidence.md` (this folder) — the probe results behind the
  vectors, including the TRX 33-byte abort reproduction.
- `docs/adr/0001-wallet-core-pin.md` — the Wallet Core pin the WASM
  hash check rests on.
