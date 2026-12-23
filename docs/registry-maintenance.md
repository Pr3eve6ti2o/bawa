# Registry maintenance

## What this document is, and what you will be able to do after reading it

This document explains how to maintain the Bawa AI Wallet Builder
registries — the machine-readable catalogues that record what the
repository actually provides. After reading it you will be able to
list the registry files and what each one holds, explain the evidence
statuses and when each one may be assigned, walk the entry lifecycle
from `PROPOSED` to `IMPLEMENTED_AND_VERIFIED`, explain the version 2
operation model and the version 4 87-chain upgrade, apply the licence
and pin rules, and run the full update procedure (edit, validate,
test, detect, date, review, commit) without breaking the gates.

The registries catalogue wallet profiles, chain/network operation
support, engines and UI resources. They record availability and
evidence, not capabilities we hope an upstream project might provide.
That sentence is the governing rule of the whole registry: a registry
entry is a claim about something that exists in this repository, with
evidence, and a claim without evidence is not a registry entry — it is
a wish, and it belongs in a proposal, not in the catalogue.

Only include resources that actually exist in this repository. Each
entry must describe what is available, what it supports and how to use
it. Use repository paths and recorded findings; do not invent support
or extrapolate between networks. Support on one chain says nothing
about support on another chain, even if the two chains look similar.

## Files

| Path | Contents |
| --- | --- |
| `registry/profiles.json` | 12 wallet profiles, each with a v2 `operations` map (10 wallet-build operations) |
| `registry/capabilities.json` | Version 4: 95-chain `chainSupport` roll-up (v4 introduced 2026-11-26 at 87 chains, commit `2a0fa75`; 8 chains added 2026-12-09), each entry recording 10 operations; `coins` table holds 57 entries |
| `registry/engines.json` | 6 engine entries |
| `registry/ui.json` | 11 UI entries, including 3 research-only `OPEN` entries |

The schemas are `registry/schemas/profile.schema.json`,
`registry/schemas/registry.schema.json`,
`registry/schemas/chains.schema.json` and
`registry/schemas/tokens.schema.json`. Follow their existing structure
when editing — a new entry that does not match the schema will fail
validation, and validation is a gate, not a suggestion. The 146-entry
total counts registry entries, not individual operation records.
(Corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F56;
was 37.) The correction matters because the old figure (37) counted
something else entirely and understated the size of the catalogue by
a factor of four; a reader using it to judge the registry's coverage
would have been misled.

Validation lives in `scripts/validate-registry.mjs`; registry tests
live in `tests/registry.test.mjs`. The capability detector is
`ai/detect-capabilities.mjs` — it reads the registry and decides what
a build request can be routed to, so a wrong registry entry does not
just mislead a human reader, it misroutes a build.

## Entry lifecycle and evidence

Add an existing repository resource as `PROPOSED`. Inspect it, run the
relevant tests or build it, and record the scope and result. Move to
`IMPLEMENTED_AND_VERIFIED` only when the evidence demonstrates the
claimed behaviour. A profile starter moves to
`STARTER_IMPLEMENTED_AND_VERIFIED` when its starter is demonstrated
within its documented scope; the missing components are listed in the
profile's `implemented`/`missing` fields. Use
`DOCUMENTED_NOT_TESTED` when support is documented but has not been
demonstrated.

Mark an entry `OPEN` when a necessary fact is missing; state the
question rather than guessing. An unverified licence or pin also
requires a research-only restriction. Research-only entries are never
selectable, whatever other checks pass — the detector must not route a
build to something whose licence or pin has not been verified, even if
every other check is green.

Use these evidence statuses consistently:

| Status | Evidence required when assigning it |
| --- | --- |
| `PROPOSED` | Identify the existing repository resource and proposed use; make no verified-support claim. |
| `IMPLEMENTED_AND_VERIFIED` | Demonstrated behaviour for the exact claim, backed by a test run, build or recorded inspection. Record the scope, method and outcome. |
| `STARTER_IMPLEMENTED_AND_VERIFIED` | The starter for this profile is implemented and verified within its documented scope; it is not a complete wallet. Missing components are listed in the profile's `implemented`/`missing` fields. |
| `DOCUMENTED_NOT_TESTED` | Cite documentation or inspection findings describing support, and state what has not been exercised or demonstrated. |
| `OPEN` | Record the missing fact, why it matters and what evidence would settle it. |
| `EXTERNALLY_DEPENDENT` | Identify and evidence the external prerequisite; distinguish local support from what depends on it. |
| `UNVERIFIED` | Record the unsubstantiated claim or pin, checks attempted and their outcome. A pin that does not resolve belongs here. |

A guide's assertion is not verification. Registry validation and
registry tests check the records; they do not by themselves
demonstrate wallet behaviour. A successful build proves buildability,
not every operation listed for a network. These three sentences are
the most commonly violated rules in registry work, so they are worth
restating in plain terms: a guide saying "this works" is a claim, not
evidence; the validator checking that a JSON file is well-formed is
not evidence that the wallet it describes works; and a build that
compiles proves the code compiles, not that the operations it lists
actually run. Evidence means a test run, a build, or a recorded
inspection *of the exact behaviour claimed*.

Every transition needs the previous status, new status, dated reason
and supporting evidence. Promotions must meet the destination status's
evidence rule for the resource and version concerned. Resolve the
stated gap before promoting from `OPEN` or `UNVERIFIED`; check the
relevant prerequisite before promoting from `EXTERNALLY_DEPENDENT`.
A promotion without a dated reason and evidence is not a promotion —
it is an edit, and the validator cannot catch it, so the reviewer
must.

Record downgrades on the same day the problem is found. If a verified
foundation stops building, record the failing command and result and
downgrade to the status the remaining evidence supports. Do not leave
it verified while waiting for a fix, and do not erase the earlier
evidence. The earlier evidence stays as the record of what *was*
verified, and the downgrade is the record of what changed — both are
needed to understand the history.

## Registry v2 (2026-11-19, PR2 Lane A)

Version 2 adds the machine-readable operation support a planner checks
before routing a request. A catalogue listing is NOT support: listing a
chain never implies the profile can do an operation on it. The v2
change exists precisely because the v1 catalogue could be read that
way — a chain listed in a profile looked like a chain the profile
supported, and the planner had no machine-readable way to tell the
difference.

### The wallet-build operations

The 10 operations are the wallet-build schema `require` vocabulary —
the words a build request uses when it says what it needs:

`create`, `derive`, `restore`, `receive`, `balance`, `history`,
`fee-quote`, `plan-transfer`, `local-sign`, `verify-signature`.

They are NOT the per-network operations in `capabilities.json` entries
(`generate`, `derive`, `watch-only`, `receive-address`, `import`,
`recover`, `send`, `sign`, `broadcast`, `confirm`). The per-network
maps are the repository-tooling record and are unchanged in v2; the new
maps are the per-profile / per-chain support record. The two
vocabularies describe different things (what a wallet build needs vs
what the repository tooling records), and conflating them produces
claims that look verified but are not. There is deliberately no
`broadcast` wallet-build operation: broadcast is implemented for EVM
only in `broadcastSigned` (live since 2026-11-29, first live mainnet
send OP Mainnet) and disabled on every other chain, in all profiles.
(The 'broadcast is disabled in every adapter' wording is the
2026-11-19 state, corrected 2026-12-01 and again 2026-12-02,
fix-audit-3 C-M50; the 10-operation map still carries no `broadcast`
operation.)

### Where the statuses live

- Every profile in `registry/profiles.json` carries an `operations`
 object with all 10 operations. The status is the MINIMUM across the
 profile's chains: an operation is only claimed at a status if it holds
 for every chain the profile lists. (Example: web-wallet `fee-quote` is
 `DOCUMENTED_NOT_TESTED` because TON fee-quote is blocked, even though
 BTC/ETH/TRX fee-quote is verified.) The minimum rule is what stops a
 profile from claiming an operation it can only do on three of its
 four chains.
- `registry/capabilities.json` carries a top-level `chainSupport` object
 keyed by chain id (`btc`, `eth`, `trx`, `ton`). Each entry is
 `{ "profiles": [<profile ids listing this chain>], "operations": {...} }`.
 The operations status is the BEST status demonstrated for that operation
 on that specific chain by any profile listing it. (Example:
 `chainSupport.btc.fee-quote` is `IMPLEMENTED_AND_VERIFIED` from the web
 wallet, while `chainSupport.ton.fee-quote` is `DOCUMENTED_NOT_TESTED`.)
 The best-status rule here is the mirror image of the minimum rule
 above: per-chain, the registry records the strongest demonstration
 anyone has achieved on that chain, so a reader can see what is
 possible on BTC even if one particular profile cannot do it.
- `chainSupport.profiles` must list exactly the profiles whose `chains`
 include that chain. The validator enforces this, plus version 2, plus
 that every `operations` map has exactly the 10 operations with a known
 status. If a profile adds a chain and `chainSupport` is not updated to
 match, validation fails — the two files cannot drift apart silently.

### Status vocabulary for operations

Only these four statuses may appear in an `operations` map:

| Status | Meaning |
| --- | --- |
| `IMPLEMENTED_AND_VERIFIED` | Demonstrated behaviour for the exact claim, backed by a test run, build or recorded inspection (same evidence rule as the entry-level status). |
| `STARTER_IMPLEMENTED_AND_VERIFIED` | The starter demonstrates the operation within its documented scope; it is not a complete wallet. (Android `receive` only: receive-QR display in the starter UI, with no on-device derivation behind it.) |
| `DOCUMENTED_NOT_TESTED` | Documented or described but not demonstrated — including documented as blocked or unavailable (TON fee-quote; TON post-sign-verify, which is partial only). |
| `NOT_SUPPORTED` | The profile/chain does not provide the operation: no implementation in scope (all CLI send/sign/broadcast-adjacent operations; Android on-device derivation — the AAR now exists, Step 4 `f9f312b`, and on-device execution is verified (Phase 1C fixture gate PASSED on-device), so the operation is no longer `NOT_SUPPORTED` on that ground. (Correction 2026-12-01, Phase 4 Lane 4E.)). |

Do not use `PROPOSED`, `OPEN`, `UNVERIFIED` or `EXTERNALLY_DEPENDENT`
inside an `operations` map; the validator rejects them there. The
operations map is a support claim, not a work queue — if an operation
is proposed or blocked on an unknown, that belongs in the entry-level
status and the profile's `missing` list, not in the operations map.

### Send/sign claims in free-text lists

The validator's send/sign wording ban in `implemented[]` is now
evidence-scoped, because the rebuild falsified its old premise ("no
signing code exists in the repository"). A profile may name send/sign in
`implemented[]` only when its own `operations` map verifies BOTH
`plan-transfer` and `local-sign` (currently only web-wallet). Broadcast
and submission wording stays forbidden in `implemented[]` for EVERY
profile. Bare `send` / `sign` / `broadcast` elements are never allowed in
`implemented[]` — write an evidenced sentence instead. A bare word is
a claim without a scope; an evidenced sentence says what was
demonstrated, on which chain, and how.

### Recorded caveats (2026-11-19)

These limits are part of the v2 record, not footnotes to be dropped on
the next edit. They are recorded here because a future editor who
does not know about them will re-introduce the same over-claims:

- TON `fee-quote` is blocked: send preview reports unavailable; signing
 still works with a seqno. No fee is invented. A send preview that
 cannot quote a fee must say so, not guess one.
- TON `verify-signature` is partial only: no-error + 32-byte hash + BOC
 magic, no BOC re-parse (no BOC parser vendored). Lane E's independent
 TON verification covers the cryptography through repo tooling, not
 inside the app.
- TRX index-1 HDWallet-path address does not match the published xpub
 fixture (`TWuKAx5ibV2fa65UL4Rg4W4hke3LdE2G8B` via xpub); the
 discrepancy is unresolved and recorded, not claimed.
 RESOLVED 2026-12-03, fix-remainders R2 (P2-173): re-derived first-hand
 from the published test-vector mnemonic (ripple scissors...): the xpub
 route and the HDWallet route (getKey at m/44'/195'/0'/0/1, compressed
 key,.uncompressed(), deriveAddressFromPublicKey) BOTH give
 TWuKAx5ibV2fa65UL4Rg4W4hke3LdE2G8B, and both agree at index 0
 (TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c). The fixture was correct; the
 discrepancy was never a defect. Probe run under Node 22 against
 wallet-core 4.9.3 in apps/web; probe script kept at
 ~/workspace/bawa-fix-remainders-r2/probe-trx173.cjs.
- Balances/history are verified in Node (Lane D, two-source cross-checks);
 the app's own CSP (`connect-src 'self'`) blocks the adapter fetches in
 a served browser preview, so no lane verified balances inside a real
 browser. Widening `connect-src` to the four pinned provider origins is
 a later code change.
- No live non-zero balance was ever checked; all fixture addresses are
 exact-zero. Non-zero rendering is covered by stubbed unit tests only.

**Correction (2026-11-28, Lane A docs audit):** the two caveats above
no longer hold. Balances and history have been verified inside a real
browser since 2026-11-23 (CDP runs in the fix programme and the
dashboard-count lane — `docs/DECISIONS.md` §46/§47, live rows with real
balances, 43/43 linked rows), and live non-zero balances have been
checked (funded and watch-only addresses, e.g. the Vitalik watch-only
fan-out across 16 EVM chains). The 2026-11-19 text above stays as the
dated v2 record.

## Registry v4 (2026-11-26, commit `2a0fa75`)

Version 4 upgrades the validator and the vocabulary to the 87-chain
tree: version check 4 (from v3), the 87-chain `chainSupport`
vocabulary taken from the schema enum (from 84, +cardano, kaspa,
starknet), and the v4 profiles rule for the 74 expansion chains.
`chainSupport.history` I&V went from 10 to 17 chains in the same
change; the validator exits 0 with 0 errors. The v2 record above
stays as the dated record of the 2026-11-19 model. The v4 change is
an upgrade of the same system, not a replacement: the operation
vocabulary, the evidence rules, and the minimum/best status rules
are all unchanged.

**Lag (2026-11-28, Lane A docs audit):** `chainSupport.history` I&V
is still 17 in the registry while `chains.ts` history covers 18 —
Gnosis joined via keyless gnosisscan.io (`d06a224`, 2026-11-28) and
the registry entry has not caught up. That is a registry lag, not a
docs fix. The code moved first and the registry has not caught up;
the fix is a registry edit, not a docs edit.

**Lag update (2026-12-01, Phase 4 Lane 4E):** the registry has since caught up to 18, but code now covers 26 — the lag is 18 vs 26 (registry `chainSupport.history` I&V 18, `chains.ts` history 26). (Correction 2026-12-01, docs-refresh Lane D: lag closed — the registry now records history I&V 26, matching `chains.ts`; `capabilities.json` v4, generated 2026-12-01; Base corrected from verified to blocked 2026-12-02, fix-audit-3 Lane D.) The lag history is worth keeping because it shows the failure mode: code and registry move on different schedules, and the registry is only correct if someone closes the gap after each code change.

## Licences and pins

MIT and Apache-2.0 foundations are adopted. Record their licence evidence; adoption
does not automatically verify their build or behaviour. Adopting a
licence means the project has decided the licence is acceptable; it
does not mean the code under that licence has been tested.

Reciprocal licences, including AGPL, stay research-only without an explicit,
recorded licensing decision. Unknown or unverified licences also stay research-only.
Do not lift that restriction until the licence decision is recorded, the pin is
verified and the normal evidence requirements are met. Passing tests is not a
licensing decision. A reciprocal licence (one that requires derivative
work to be shared under the same terms) has legal consequences that no
amount of passing tests can resolve; only a recorded decision by
someone authorised to make it can lift the restriction.

A pin that does not resolve is `UNVERIFIED`. Preserve the failed lookup evidence;
never silently substitute a plausible version, tag or commit. Any correction must
be explicit and evidenced. The AGPL-3.0-or-later XChain entry remains `OPEN`, research-only, and never selectable; its pin `3e550d05e913e29e5c3cf24527bf504f1a4fe942` is verified as the `master` HEAD of `XChain-Platform/xchain-wallet` (commit 2026-11-01, release v0.342.1) and is absent from `xchainjs/xchainjs-lib`. The XChain case is the worked example of the rule: the pin was verified (it resolves, to a real commit), and the entry is still `OPEN` and never selectable, because verification of the pin is not a licensing decision.

The engine pin is `@trustwallet/wallet-core` **4.11.1** for web and tools (the Android AAR is 4.8.4). See `docs/engine-reproducibility.md`. A version change needs a
separate recorded decision and a re-run of install, the suite, differential checks
and fixtures. Registry checks are not a substitute for those runs. Changing the
engine version changes every address, signature and derivation in the wallet;
a registry edit that merely records the new version number, without the
re-runs, would be a false claim.

## Update procedure

Follow these steps in order. Each step has a check, and a failure at
any step stops the procedure — do not commit a registry change that
has not passed all of them.

1. Edit the relevant JSON against the schemas. Check the resource, supported scope
 and usage instructions against repository evidence. Apply the lifecycle and
 licence rules above, and record any inspection, test or build findings.

2. From the repository root, run `node scripts/validate-registry.mjs`.
 The current baseline prints `OK: 10 files, 149 entries validated` and exits `0`. (Corrected 2026-12-03, final re-pin pass; was "8 files, 146 entries", corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F56; was "7 files, 37 entries".)
 An intentional addition may change the totals; investigate unexplained changes. A total that moved without an intentional addition means something else changed the registry — find out what before committing.

3. Run `node --test tests/registry.test.mjs`. The current suite contains 44 tests (corrected 2026-12-03, final re-pin pass; was 39);
 require all tests to pass. Do not weaken checks to hide an unsupported entry. If a test fails because your entry is genuinely unsupported, the correct response is to fix the entry, not the test.

4. Run `node ai/detect-capabilities.mjs`. Review the result against the edited
 records and check that research-only resources cannot become selectable.
 Successful execution alone is not evidence of supported wallet behaviour — it proves the detector runs, not that its routing decisions are right.

5. Set `reviewed_at` to today's date (`YYYY-MM-DD`) for every entry reviewed or
 changed. Every entry must carry a date. Do not refresh untouched entries merely
 to make the registry look current. A date on an entry is a claim that someone
 reviewed it on that date; refreshing untouched entries fabricates that claim.

6. Review the diff and commit the JSON with any supporting repository changes.
 Put the evidence in the commit message: affected entries, old and new statuses,
 review date, commands and results, inspected paths and findings, and references
 to recorded licence or pin decisions. For `IMPLEMENTED_AND_VERIFIED`, include
 behavioural evidence separately from the registry check results. The commit message is the audit trail: a future reader should be able to reconstruct why each status changed without asking anyone.

## Current state

The recorded baseline is 149 validated entries across 10 files (corrected 2026-12-03, final re-pin pass; was 146 across 8). `web-wallet` and `android-wallet`
are `STARTER_IMPLEMENTED_AND_VERIFIED` since the acceptance programme (2026-11-10);
they carried `IMPLEMENTED_AND_VERIFIED` in Phases 6–7 under the old label. Three UI entries remain
research-only `OPEN`, and the XChain pin is verified in `XChain-Platform/xchain-wallet`; XChain remains never selectable, and no XChain code has been copied. The XChain pin verification is fresh evidence (2026-11-12); the rest of this summary records the existing state.

Registry v2 (2026-11-19, PR2 Lane A): `capabilities.json` is version 2 with
`chainSupport` for btc/eth/trx/ton; every profile carries the 10-operation
map. The rebuilt web wallet verifies offline send (`plan-transfer` +
`local-sign`, all four chains; post-sign verification for BTC/ETH/TRX) and
read-only balances/history; EVM broadcast is implemented (first live mainnet send 2026-11-29, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250); other chains still cannot broadcast. (Correction 2026-12-01, Phase 4 Lane 4E.)
(Superseded in part — see Registry v4 above: `capabilities.json` is now
version 4 with 95-chain `chainSupport` (87 at the v4 event, 8 added 2026-12-09), and offline local-sign now covers
BTC/ETH/TRX/TON/SOL plus the generalised EVM signer for all 61 EVM
chains (60 with native send; Filecoin, `evmChainId` 314, has no native send).)

## Where to go next

- For the chain coverage the registry records, read
 `docs/CAPABILITY-MAP.md`.
- For the wallet profiles the registry catalogues, read the profile
 definitions in `registry/profiles.json` and the guide in
 `docs/12-chain-registry-and-assets/README.md`.
- For the engine pin and its verification, read
 `docs/wallet-reference-map.md`.
