# TON on Android: the SDK gap and the chosen approach

Date: 2026-11-29. Lane 4 of the repo-survey follow-through programme
(honest gaps, part 2). This is a record, not code: it decides how
Bawa Android does TON, so nobody re-litigates it or quietly adopts a
dependency that contradicts it.

## The gap: no maintained Kotlin (or JVM) TON SDK exists

Re-confirmed first-hand on 2026-11-29 (GitHub REST API, from
loud-stone), and independently by the repo survey (lane-b §6, §9;
consolidated REPORT.md §B/§9):

| SDK | State (verified 2026-11-29) | Licence | Verdict |
|---|---|---|---|
| ton-blockchain/ton-kotlin (was andreypfau/ton-kotlin) | **Archived**; last push 2025-11-11 | Apache-2.0 | Do not adopt |
| ton-blockchain/ton4j | Maintained; last push 2026-10-08 | **GPL-3.0** | Reference only |
| TegroTON/Telegram-Cryptocurrency-Wallet-TON-Kotlin | Active (last push 2026-11-27); builds on andreypfau/ton-kotlin | — | Do not follow its stack |

- **ton-kotlin is archived.** The repo moved from andreypfau to
  ton-blockchain and carries `archived: true` (the survey records
  the archive date as 2026-02-15; the last push is 2025-11-11).
  Its 32 forks are stale personal copies (latest pushes February
  2026, survey lane-b §6) — there is no maintained fork to switch
  to. Adopting an archived SDK would pin TON to unmaintained cell /
  BOC / signing code.
- **ton4j is the only maintained JVM TON SDK, and it is GPL-3.0.**
  It stays usable as a *reference* for request shapes (see below)
  but must never be bundled and no code may be copied from it:
  GPL-3.0 code in Bawa would make the whole app GPL-3.0. The same
  rule bars the other GPL-3.0 TON-adjacent code the survey found
  (bitcoin-wallet, gemwalletcom/wallet, Blockstream/green_android).
- **TegroTON, the newest Kotlin TON wallet found, builds on the
  archived SDK itself** (its README links TON integration to
  andreypfau/ton-kotlin). It is not evidence of a maintained path —
  it is evidence that nobody has built one.
- **mytonwallet-org/mytonwallet** (the largest TON wallet codebase,
  844 stars) is under a custom source-available licence, not open
  source: study-only, nothing copied.

## The chosen approach: hand-rolled TonCenter HTTP + TonAPI, TON Connect for signing flows

This is what Bawa Android already does, and this lane confirms it
as the standing decision rather than a stopgap:

1. **History / balances: TonCenter `getTransactions` (primary) with
   TonAPI as fallback** — already implemented in
   `LiveHistoryRepository.tonHistory` and the balance path; the
   survey's Gap 3 (TonAPI + TonCenter v3) is the closed precedent.
   No SDK is involved: plain HTTP over the app's `HttpTransport`.
2. **Fees / sending: hand-roll `estimateFee` / `sendBoc` /
   `runGetMethod` over OkHttp**, following ton4j's *request shapes*
   as reference only (never its code). The single production
   precedent in Kotlin is Vultisig Android's TON fee path — read it
   before writing Bawa's (survey lane-b §7). There is still no
   maintained Kotlin TON SDK to lean on.
3. **Wallet connection / dApp signing: TON Connect** (the standard
   protocol). NOT implemented: neither the web wallet nor Android
   speaks TON Connect today — the only mentions are comments in
   `stonfi-signing.ts` about TON Connect wallets' message limits,
   `SURVEY-L4-REPORT.md`, and this document. No SDK dependency is
   needed for the transport: TON Connect is a JSON message protocol
   over a bridge.
4. **Address derivation stays in Trust Wallet Core** (`TonConfig`:
   contract version, wallet id, workchain, network, derivation
   path, deposit address). TON cross-wallet compatibility is NOT
   established — the address depends on contract version, wallet id,
   workchain and network — and the app must record the full config
   at creation and must not promise another TON wallet importing the
   same phrase yields the same address.

## What this decision does NOT authorise

- Adopting ton-kotlin (archived) or any of its forks.
- Bundling ton4j, or copying any ton4j code, however small.
- Copying from TegroTON or mytonwallet (archived-SDK stack /
  source-available licence).
- Inventing a TON SDK dependency. If a maintained permissively
  licensed Kotlin TON SDK appears, that is a new decision for the
  owner, recorded here — not a quiet dependency bump.

## Re-check

Re-run the three API checks above (archived flag, last push,
licence) before any future TON-stack change. If ton-kotlin is ever
unarchived under a maintained fork, or a new Apache-2.0/MIT Kotlin
TON SDK ships, this document is the place to record the change.
