# Bawa Reference Implementation

> **Scope:** Bawa contains a small, security-conscious reference implementation for one-time wallet creation and watch-only public derivation. It is deliberately narrower than a commercial wallet product: it creates wallet material and derives public addresses from it, and it does not track, reconcile, send, or broadcast. This page states what the implementation is, what each tool does, and what is verified — and what is not.
>
> **What you will be able to do after reading this page:** run the generator and the derivation tools, drive the derivation daemon's JSON protocol, name the three verification layers and their gaps, and tell whether a given deployment step is in scope for this reference code or is an external application's job.
>
> **Prerequisites:** Node 22 (`>=22 <23`), Python with the pinned requirements, and a controlling terminal — the generator requires one (see [Runtime boundary](#runtime-boundary)). No online chain connection is needed to create wallet material.

## Contents

- [Runtime boundary](#runtime-boundary)
- [Current implementation](#current-implementation)
- [Daemon protocol](#daemon-protocol)
- [Current reference policy](#current-reference-policy)
- [Verification layers](#verification-layers)
- [Dependency rule](#dependency-rule)
- [Production status](#production-status)

## Runtime boundary

```
Interactive generation (implemented here):
  Trust Wallet Core → BTC/ETH/TRON account public roots; TON address + `ton_path`.

Online application
  Public derivation (implemented by `derive.js` / `derive-daemon.js`):
    BTC/ETH/TRON public roots → addresses.
      ↓
  External application responsibilities, not implemented by these tools:
    RPC / node / indexer access → tracking / payment reconciliation.
```

Read the diagram top to bottom. Generation happens offline, in the terminal, using Trust Wallet Core: it produces the account public roots (xpub/zpub) for BTC, ETH and TRON, plus the TON address and its derivation path. Public derivation then turns those public roots into addresses — also offline, and also without any private key. Everything below that line — talking to a node, reading an indexer, tracking balances, reconciling payments — is the external application's job, not this implementation's. A tool that only derives addresses cannot tell you whether a payment arrived; that needs a chain connection this code deliberately does not make.

The generator does not need an online chain connection to create wallet material. `derive.js`, `derive-daemon.js` and `compare.js` all contain private-extended-key rejection guards — `compare.js` validates each chain xpub with `validateAccountKey` (`tools/hdwallet-gen/compare.js:126`; `tools/hdwallet-gen/extended-key.js:257-262`), so it does enforce a public-only input boundary. Covered by a regression test (`test/smoke.test.js`, ZPRV case). (Corrected 2026-12-02, fix-audit-3 C-H03: this sentence previously claimed `compare.js` had no guard.)

The generator requires a controlling terminal. If it cannot open `/dev/tty` for writing, it reports FATAL and exits with status 1. Network-independent generation does not imply unattended operation: the terminal requirement is deliberate, because generation asks the operator to confirm and to record the recovery phrase, and that confirmation must come from a person at a terminal, not from a script.

## Current implementation

- `tools/make_wallet.py` — orchestration, environment/bootstrap checks and backup handling. This is the entry point: it checks the environment is sane before anything else runs.
- `tools/hdwallet-gen/generate.js` — Trust Wallet Core generation and public-root export. Runs the engine, produces the phrase, the seed, and the public roots.
- `tools/hdwallet-gen/derive.js` — one-shot public derivation. One run, one address (or a small set), then exit.
- `tools/hdwallet-gen/derive-daemon.js` — JSON-line daemon for repeated public derivation. Stays running and answers one derivation per input line; see [Daemon protocol](#daemon-protocol).
- `tools/hdwallet-gen/compare.js` — comparison helper intended for public inputs; it must not be relied on to reject private extended keys. It does contain a `validateAccountKey` guard (see above), but its contract is comparison of public inputs — the guard is defence in depth, not the tool's purpose. Callers must pass public keys; the tool is not the boundary that guarantees it.
- `tools/decrypt_seed.py` — controlled recovery of the encrypted seed artifact. The only tool that touches the encrypted seed, and it exists for recovery checks, not for routine use.

## Daemon protocol

`tools/hdwallet-gen/derive-daemon.js` accepts one JSON object per line:

```json
{"chain":"btc|eth|trx","xpub":"...","index":5}
```

Twenty chains are supported for `chain` — `btc`, `eth`, `trx`, `ltc`, `doge` and 15 EVM chains (`bsc`, `matic`, `arb`, `op`, `base`, `avax`, `gnosis`, `celo`, `linea`, `mantle`, `scroll`, `opbnb`, `metis`, `aurora`, `fantom`; `derive-daemon.js:60-64` `ALLOWED_CHAINS` — 20, one fewer than `derive.js`'s 21, because the daemon lacks `btc-change`); TON public derivation is not provided by the daemon. TON is intentionally treated as chain-specific (see [Current reference policy](#current-reference-policy)), so its derivation does not go through the generic daemon path.

On launch, the daemon prints the startup line `{"ready":true}`. Success responses are `{"ok":true,"address":"..."}`. Failure responses are `{"ok":false,"error":"..."}`.

Limits, with units: the line-length limit is 4096 characters (`MAX_LINE_LENGTH`), the xpub-length limit is 200 characters (`MAX_XPUB_LENGTH`) and the maximum index is 2147483647 (`MAX_INDEX`, the largest signed 32-bit integer). Blank lines are rejected with a bad-json error. On `SIGTERM`, the daemon exits cleanly with code 0. The limits are guards against malformed input, not performance tuning: a line longer than 4096 characters cannot be a legitimate derivation request, so it is rejected rather than parsed.

`test/smoke.test.js` §6 exercises the startup line, a BTC derivation and an unknown-chain rejection.

## Current reference policy

- Bitcoin BIP-84 account: `m/84'/0'/0'` → `zpub`.
- Ethereum BIP-44 account: `m/44'/60'/0'` → `xpub`.
- TRON BIP-44 account: `m/44'/195'/0'` → `xpub`.

`derive.js` and `derive-daemon.js` use the external `/0/i` branch: BTC `m/84'/0'/0'/0/i`, ETH `m/44'/60'/0'/0/i` and TRON `m/44'/195'/0'/0/i`. The `/0/` is the external (receiving) branch; the `/1/` branch is change, and the daemon's missing `btc-change` is why it supports 20 chains to `derive.js`'s 21.

- TON: exports the address obtained through `w.getAddressForCoin(CoinType.ton)` and the stdout JSON field `ton_path`, whose value is `m/44'/607'/0'` (from `CoinTypeExt.derivationPath(CoinType.ton)`). Neither `derive.js` nor `derive-daemon.js` provides TON public derivation.

TON is intentionally treated as chain-specific because wallet contract/version and wallet-ID/subwallet semantics matter. A TON address depends on which wallet contract version is deployed and which wallet ID it carries — the same key with a different contract version or wallet ID is a different address, so TON cannot be derived by the generic path that works for BTC, ETH and TRON.

The exported TON address uses contract Wallet V4 R2 with wallet ID / subwallet `698983191` (0x29A9A317). The wallet ID is load-bearing: V4R2 with wallet ID 0 derives a different address. See `docs/11` for the verified fixture.

## Verification layers

1. Trust Wallet Core deterministic self-checks. The engine checks its own output is deterministic: the same seed must always produce the same keys.
2. Official BIP/CIP/TEP vector coverage has not been established; identify applicable fixtures, their provenance and the checks performed before claiming this layer. This layer is open, not done — do not claim it until the fixtures are named and the checks are recorded.
3. Independent `bip_utils` comparisons cover BTC, ETH and TRX at indices 0–1, plus BTC change 0 and the TON address fixture (`test/differential_test.py`, verified first-hand 2026-11-28). This is the independent check: a second, unrelated implementation (Python `bip_utils`) must produce the same addresses as Trust Wallet Core, or the derivation is wrong somewhere.
4. `test/smoke.test.js` includes `derive.js` rejection tests for a bad chain, a negative index and an empty xpub; no repository test feeds a private extended key to compare.js (the daemon rejection tests in the smoke suite, `test/smoke.test.js:462` and `:472`, DO feed private extended keys to the daemon). The asymmetry is recorded honestly: the daemon's private-key rejection is tested; `compare.js`'s is not, because `compare.js` is not the boundary that guarantees it.
5. Integration and reconciliation testing is an external application responsibility; no such test file is present in this repository. This implementation ends at address derivation; anything that reads a chain to reconcile payments belongs to the application that uses it.

See [Testing](TESTING.md).

## Dependency rule

`@trustwallet/wallet-core` is the wallet-crypto engine. `bip-utils` is a pinned reference-test dependency only. `@hdwallet/core` is not used by the runtime.

The wallet package pins `@trustwallet/wallet-core` to `4.9.3` and declares Node `>=22 <23`. Python requirements pin `cryptography==50.0.2` and `bip-utils==2.12.3`. The pins are exact because derivation behaviour must not drift with a dependency update: a new Wallet Core version could change a derivation path's output, and this implementation's whole purpose is that the output does not change.

## Production status

This is reference/security-conscious code, not a security audit and not a hosted custody solution. Before real-money deployment, verify a clean installation in `tools/hdwallet-gen` using its committed `package-lock.json` and a Node version in the declared range `>=22 <23`, full independent differential coverage, chain-specific fixtures, secret/dependency scanning, reproducible release checksums/provenance and an external security review. Each item in that list is a gate, not a suggestion: the reference implementation is the starting point for a production wallet, not a production wallet itself.

## Next step

For the testing that backs the verification layers above, see [Testing](TESTING.md). For the derivation paths in the wider guide, see [guide 04, Wallet Generation](04-wallet-generation/README.md) and [guide 11, Trust Wallet Core & Independent Verification](11-trust-wallet-and-independent-verification/README.md).
