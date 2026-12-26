# ADR-0005: Adopted libraries — scoped, pinned libraries alongside Wallet Core

> Current state (2026-12-26): Wallet Core is the derivation engine and
> one signing engine; `@noble/curves` and `@noble/hashes` (pinned in
> `apps/web/package.json`) provide signing and hashing on paths Wallet
> Core does not cover. The library set is the manifest, checked by
> `scripts/check-doc-manifest.mjs`; the table below is the historical
> adoption record with corrections marked.

- **Status:** Accepted
- **Date:** 2026-11-14 (amended 2026-11-26 and 2026-11-28)
- **Deciders:** Repository owner and the dependency-review lane

## Context

A wallet needs a small set of supporting libraries around its signing
engine: something to handle BIP-39 mnemonics, something to handle decimal
money arithmetic exactly, and something to supply wordlists. Each library
is a dependency the wallet trusts with correctness-critical work, so each
one was chosen deliberately, pinned to an exact version, and given a
defined scope — what it is allowed to do and, just as importantly, what it
is not allowed to do.

The signing engine is settled separately by ADR-0001: Trust Wallet's
Wallet Core 4.9.3 is the sole engine for key derivation, signing, and
address generation. Nothing in this record changes that. The libraries
adopted here support the engine; none of them signs anything.

Two amendments followed. On 2026-11-26, dinero.js was removed from the
adopted set. On 2026-11-28, the record was corrected in two places: the
decimal and wordlist libraries are development dependencies, not runtime
dependencies, and the fiat price call site that this record once said did
not exist now does exist, via the price feed decided in ADR-0007.

## Decision

Adopt exactly these five libraries, each pinned to the stated version and
limited to the stated scope:

| Library | Version | Scope |
| --- | --- | --- |
| `@scure/bip39` | 2.4.0 | BIP-39 mnemonic generation and validation |
| `bip39` | 3.1.2 | BIP-39 mnemonic support (companion to `@scure/bip39`) |
| `mnemonic` | — | Correction 2026-12-26: this package is absent from `apps/web/package.json`; mnemonic handling uses `@scure/bip39` (runtime) and `bip39`/`mnemonic-words` (development) |
| `decimal.js` | 10.6.0 | Exact decimal arithmetic for money amounts (development dependency) |
| `mnemonic-words` | 2.0.0 | Mnemonic wordlists (development dependency) |

Removed from the adopted set: `dinero.js` 2.0.2, removed 2026-11-24
(recorded by the 2026-11-26 amendment). It is not to be reintroduced
without a new decision.

Wallet Core remains a signing engine (ADR-0001); noble curves/hashes sign and hash where Wallet Core has no path, each use pinned and tested. No adopted
library derives keys, signs transactions, or generates addresses.

## Options considered

- **Adopt the five libraries above, pinned exactly (chosen).** Each
 library does one job, each version is fixed so installs are
 reproducible, and the scopes keep signing work inside Wallet Core.
- **Adopt dinero.js for money handling (rejected and later removed).**
 Dinero.js was initially in the set at version 2.0.2. It was removed on
 2026-11-24 because exact decimal arithmetic is covered by `decimal.js`
 and the extra money-abstraction layer was not earning its place. The
 removal is recorded, not silent, so a later reader does not re-add it
 thinking it was merely forgotten.
- **Use a single all-in-one crypto library instead of Wallet Core plus
 helpers.** Rejected. Wallet Core is the verified signing engine
 (ADR-0001); replacing it would reopen the derivation and address
 verification that the review had already settled.
- **Leave versions unpinned (ranges).** Rejected for the same reason as
 in ADR-0001: a range lets a fresh install pull an unverified release of
 correctness-critical code.

## Consequences

- Installs are reproducible: the exact versions above are what every
 developer and every build gets.
- Money arithmetic is exact. Amounts are handled with `decimal.js`, never
 with floating-point arithmetic, so a balance of 0.1 plus 0.2 is 0.3 and
 not 0.30000000000000004.
- `decimal.js` and `mnemonic-words` are development dependencies. They
 are used by the build, tests, and tooling — not shipped as runtime
 dependencies of the wallet.
- The fiat price call site now exists: live fiat values come from the
 price feed decided in ADR-0007 (CoinGecko by default). The earlier
 statement in this record that no fiat call site existed is corrected by
 the 2026-11-28 amendment.
- Adding a new library, or changing a pinned version, is a deliberate act
 that needs its own review and record. The set above changes only through a manifest edit plus this record, until
 such a decision is made.

## Amendments

- **2026-11-26:** `dinero.js` 2.0.2 removed from the adopted set
 (removal executed 2026-11-24).
- **2026-11-28:** `decimal.js` and `mnemonic-words` are development
 dependencies, not runtime dependencies. The fiat live call site now
 exists via ADR-0007 (CoinGecko default price feed).

## Related records

- [ADR-0001](0001-wallet-core-pin.md) — Wallet Core 4.9.3 as the sole
 signing engine.
- [ADR-0007](0007-price-feed-provider.md) — the CoinGecko default price
 feed and its fallbacks, including the fiat call site.
- The dependency inventory, licence check, and per-branch verification
 for these libraries are recorded in
 docs/archive/programme-reports-2026-11-20/LANE-C-REPORT.md.
