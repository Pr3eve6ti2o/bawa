# Lane B report — the multichain registry as the source of truth for 13 chains

This file is Lane B's report on the multichain registry, written on
2026-11-20. The registry is the wallet's source of truth for per-chain
facts: for each chain, its identifiers, its derivation path, its recovery
profile, and what the wallet can do with it. Before this lane, the wallet
knew four chains. After it, the registry covered thirteen — and, more
importantly, it covered them in one place, in one shape, so that adding
the fourteenth chain would be a data change, not a code change.

## Contents

- [What the lane did](#what-the-lane-did)
- [The 13 chains](#the-13-chains)
- [The derivation probe](#the-derivation-probe)
- [Catalogue sources](#catalogue-sources)
- [Files changed](#files-changed)
- [Design decisions](#design-decisions)
- [Verification](#verification)
- [Sol calls](#sol-calls)
- [Open items](#open-items)
- [How to read this report](#how-to-read-this-report)

## What the lane did

The lane's job was to make the registry the source of truth for the
chains the wallet supports. Concretely, that meant three things. First,
extend the registry from 4 chains to 13, adding nine: Solana, BSC,
Polygon, Arbitrum, Optimism, Base, Avalanche, Litecoin, and Dogecoin.
Second, verify that the registry's derivation data is right, by probing
address derivation against Wallet Core 4.9.3 and checking the results
against known addresses. Third, record the catalogue sources the registry
was built from, so a later reader can check any entry against its source.

The lane's evidence is indexed in `README.md` in this folder: the
registry extracts, the 14-line probe log, and the five run logs.

## The 13 chains

The registry covers 13 chains after this lane. The four that were already
there are Bitcoin, Ethereum, Tron, and Toncoin — the launch chains. The
nine added by this lane are:

| Chain | Id | Derivation path | Profile |
| --- | --- | --- | --- |
| Solana | `sol` | `m/44'/501'/0'/0'` | Solana (Ed25519, no xpub children) |
| BSC (BNB Smart Chain) | `bsc` | `m/44'/60'/0'/0/i` | EVM (coin type 60, as Ethereum) |
| Polygon | `matic` | `m/44'/60'/0'/0/i` | EVM |
| Arbitrum | `arb` | `m/44'/60'/0'/0/i` | EVM |
| Optimism | `op` | `m/44'/60'/0'/0/i` | EVM |
| Base | `base` | `m/44'/60'/0'/0/i` | EVM |
| Avalanche | `avax` | `m/44'/60'/0'/0/i` | EVM (C-Chain) |
| Litecoin | `ltc` | `m/44'/2'/0'/0/i` | UTXO (coin type 2) |
| Dogecoin | `doge` | `m/44'/3'/0'/0/i` | UTXO (coin type 3) |

The EVM chains share the Ethereum derivation path because they are
Ethereum-compatible: the same coin type (60) and the same path shape.
The UTXO chains (Litecoin, Dogecoin, Bitcoin) each have their own coin
type under BIP-44. Solana uses its own path and its own key type
(Ed25519), and — like TON — cannot derive children from an extended
public key.

## The derivation probe

The lane probed derivation against Wallet Core 4.9.3: for each chain, it
derived addresses from a test mnemonic and checked them against the
addresses the registry claims. The probe ran 14 checks (one per line of
`probe-2026-11-20.jsonl`) and used spot addresses — specific, known
addresses checked by hand — rather than a bulk comparison, so that each
result is individually meaningful.

The probe confirmed the registry's derivation data for all 13 chains,
including the per-chain pubkey rules that later caused real bugs: Bitcoin
needs the 33-byte compressed key, Ethereum and Tron need the 65-byte
uncompressed key, and the rule is per-chain, not a blanket choice. The
probe's full output is in the probe log; the spot addresses it checked
are recorded there, not repeated here, so that this report and the log
cannot drift apart.

## Catalogue sources

The registry was built from four catalogue sources, each pinned to a
commit so its contents are reproducible:

- **Trust Wallet registry, commit `d40d24a…`.** The chain and token
  records: names, symbols, and the asset data the wallet's logos and
  metadata come from.
- **ethereum-lists, commit `428cd0b…`.** The chain records for the EVM
  chains: chain ids, names, native currencies, and RPC endpoints.
- **SLIP-44.** The coin-type registry: the numbers that assign each chain
  its derivation coin type (Bitcoin 0, Litecoin 2, Dogecoin 3, Ethereum
  60, Tron 195, Solana 501, TON 607).
- **Blockchair genesis hashes.** The genesis block hashes used to confirm
  that a chain's identity matches its network: the hash of the first
  block is a fingerprint no two chains share.

A registry entry whose source cannot be named is an entry that cannot be
checked. Every entry in the 13-chain registry names its source in one of
the four above.

## Files changed

The lane changed the registry and its tests, and the files that depend on
them. The changed files are: the chain registry itself (`chains.ts` and
its tests), the derivation core where a per-chain rule needed expressing,
and the documentation that describes the registry. The exact file list is
in the lane's run logs (see `README.md` in this folder). No screen was
changed: this lane is data and verification, not UI.

## Design decisions

- **One registry, one shape.** Every chain has one entry in the same
  shape: identifiers, path builder, endpoints, history indexer, and
  capability table. A chain that needs a special case states it in its
  entry; it does not get a second registry.
- **The registry is the source of truth.** Screens, adapters, and the
  guide read the registry; they do not carry their own copies of chain
  facts. A chain fact that exists in two places will disagree, and the
  registry is the place that wins.
- **Capabilities carry evidence.** A capability (balance, history,
  fee-quote) is marked verified only with its evidence named — the
  adapter and the live cross-check that proved it. A capability without
  evidence is blocked or unsupported, never silently verified.
- **Derivation is probed, not assumed.** Every chain's derivation is
  checked against known addresses before its registry entry is trusted.
  The probe is the proof; the entry is the claim.

## Verification

The lane verified its work with the gates that existed on 2026-11-20:

- `npx tsc --noEmit` — exit 0.
- `npm run build` — exit 0.
- `npx vitest run` — 473 of 473 tests passed.
- `validate-registry` — the registry validation script passed, confirming
  the registry's shape and its entries.
- Root suite: 95 of 96 checks passed, with one pre-existing failure — the
  M-31 test, which was failing before this lane and was not this lane's
  to fix. (M-31 was fixed later, at `9f06e41`; see
  `programme-reports-2026-11-20/ORG-FINALISATION.md`.)

## Sol calls

The lane made 10 Sol calls. 8 landed (their output was used), 1 did not
land (its output was unusable), and 2 failed as content-blocked (the
model refused the request). The 8 that landed produced registry entries,
probe code, and documentation that were then verified hands-on. The
verification above — not the call count — is what makes the registry
trustworthy.

## Open items

- **ChainId unification — CLOSED 2026-12-02.** The open item about
  unifying the chain identifier type across the codebase was closed on
  2026-12-02. The identifiers are unified; the item is recorded here as
  closed so it is not reopened.
- **The registry has since grown.** The 13 chains in this report are a
  snapshot. The registry now covers 87 chains (see
  `apps/web/src/wallet/chains.ts`). A reader who wants the current
  registry should read the code, not this report.

## How to read this report

Read this report as the record of how the registry became the source of
truth, and of the 13 chains it covered on 2026-11-20. Its design
decisions still govern the registry — one registry, one shape, evidence
for every capability, derivation probed not assumed — and its verification
counts describe that day. For the current registry, read
`apps/web/src/wallet/chains.ts` and its tests.

## Where to look next

- `README.md` (this folder) — the index of this lane's evidence.
- `../programme-reports-2026-11-20/LANE-C-REPORT.md` — the Lane C
  report, which verified the dependency files the registry rests on.
- `apps/web/src/wallet/chains.ts` — the current registry.
