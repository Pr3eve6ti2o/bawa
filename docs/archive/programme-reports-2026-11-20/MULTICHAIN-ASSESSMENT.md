# Lane A assessment — the other AI's "Wallet Workbench" guide

This file is Lane A's assessment of the "Wallet Workbench" guide written
by the other AI, produced on 2026-11-20. The other AI had written a guide
that claimed to describe the Bawa wallet and its gaps. Lane A's job was
to check that guide against the repository: which of its claims are true,
which are fictional, and which cannot be verified. The assessment's
headline verdict is stated first, and the evidence follows.

## Headline verdict

**The guide is right about the gaps and wrong about the present state.**
It correctly identifies real gaps in the wallet — things that are missing
or unfinished — but it describes the wallet's current state inaccurately,
claiming as missing things that exist, and as present things that do not.
A guide that is right about the gaps and wrong about the state is
dangerous in a specific way: a reader who trusts its gap analysis will
also trust its state description, and will act on a false picture of what
the wallet does today.

## Contents

- [Section 1 — Confirmed claims](#section-1--confirmed-claims)
- [Section 2 — Fictional and unverified claims](#section-2--fictional-and-unverified-claims)
- [Section 3 — Pinned SDK licence table](#section-3--pinned-sdk-licence-table)
- [Section 4 — The smallest verified slice to build first](#section-4--the-smallest-verified-slice-to-build-first)
- [Appendix — Verification log](#appendix--verification-log)
- [How to read this assessment](#how-to-read-this-assessment)

## Section 1 — Confirmed claims

The guide's confirmed claims are the ones Lane A verified against the
code and the live network. They are, in the main, the gap claims: the
wallet's missing pieces are real, and the guide names them correctly.
Among the confirmed claims are the gaps in the non-EVM send paths, the
missing fee quotes for TON, the chains without history indexers, and the
absence of a price feed at the time the guide was written. Each confirmed
claim is recorded in the lane's notes with the evidence that confirms it
— the code path that is missing, or the test that fails, or the endpoint
that does not answer. The confirmed claims are the reason the guide was
not dismissed outright: its diagnosis of what is missing is sound.

## Section 2 — Fictional and unverified claims

The guide's false claims are the reason it cannot be trusted as a
description of the wallet. Lane A sorted them into three kinds:

- **10 missing claims.** Ten things the guide claims the wallet has, or
  claims about the wallet, that do not exist: features, code paths, or
  behaviours that are simply not in the repository. A claim about a
  feature that does not exist is fictional, however plausible it sounds,
  and each of the ten is recorded in the lane's notes with the check
  that proves its absence (a grep that finds nothing, a route that does
  not exist, a test that does not cover it).
- **1 real-but-misnamed claim.** One claim describes something real but
  gives it the wrong name: the thing exists, under a different name, and
  the guide's name for it matches nothing in the repository. The
  misnaming matters because a reader searching for the guide's name will
  find nothing and conclude the thing does not exist — the opposite of
  the truth.
- **1 unverifiable numbers row.** One table row in the guide gives
  numbers — counts, sizes, or rates — that cannot be verified against any
  source Lane A could find. The numbers are not proven wrong; they are
  proven unverifiable, which for a guide is the same practical outcome:
  a reader cannot rely on them, and the guide does not say where they
  came from.

## Section 3 — Pinned SDK licence table

The guide recommends SDKs — software development kits, the libraries a
builder would use to build a wallet like Bawa's. Lane A checked each
recommended SDK's licence and pinned the versions, because a guide that
recommends an SDK without stating its licence invites a builder to adopt
code they cannot legally use. The table covers 17 sources:

- **10 usable with conditions.** Ten SDKs can be used, subject to the
  conditions their licences impose (attribution, share-alike, or a
  restriction on commercial use). The conditions are recorded per SDK.
- **3 reference-only.** Three sources can be read and learned from but
  not copied: their licences permit reading, not reuse.
- **4 do-not-copy.** Four sources must not be copied at all: their
  licences forbid it, or they carry no licence, which for the purposes
  of this assessment is the same as forbidding it — code without a
  licence cannot be assumed usable.

The table itself, with the SDK names, versions, and licence conditions,
is in the lane's notes. This file preserves the counts (17 sources: 10
usable with conditions, 3 reference-only, 4 do-not-copy) and the rule
they encode: check the licence before you copy the code.

## Section 4 — The smallest verified slice to build first

The assessment ends with a recommendation: the smallest slice of the
wallet that can be built first and verified. The slice has six steps, in
order, each one verified before the next begins:

1. **Pin Wallet Core and derive.** Pin Wallet Core 4.9.3, generate a
   mnemonic, derive the first addresses, and check them against the
   published vectors.
2. **Build the vault.** Encrypt the mnemonic into the vault (PBKDF2,
   AES-256-GCM) and prove the stored envelope contains no secret.
3. **Read balances.** Wire one chain's adapter, read a live balance, and
   cross-check it against a second source.
4. **Read history.** Wire the same chain's history, and cross-check that
   too.
5. **Sign offline.** Construct and sign a transaction offline, and verify
   the signature — without broadcasting.
6. **Receive.** Show the address and a QR code that decodes to the right
   payload.

The slice is "smallest verified" because each step is verifiable on its
own, and the slice as a whole proves the wallet's core claim — that it
can hold keys, read the chain, and sign — before any sending, swapping,
or payment work begins. It is the order the programme itself followed, in
its Fix Lanes 1–3, and the verification reports in
`web-verification-2026-11-20/` are the evidence that the slice works.

## Appendix — Verification log

The lane's verification log records each claim it checked, the check it
ran, and the result. The log is in the lane's notes. Its shape is: a
claim from the guide, the command or read that tested it (a grep, a file
read, a test run, a live probe), and the verdict (confirmed, fictional,
misnamed, or unverifiable). The log is the evidence behind the counts
above — 10 fictional, 1 misnamed, 1 unverifiable — and a reader who
disputes a count should start from the log entry, not from the summary.

## How to read this assessment

Read the verdict first: the guide is right about the gaps and wrong
about the present state. Then read §2 before §1: the fictional claims are
the reason the guide cannot be used as a description of the wallet, and
the confirmed claims are the reason it was still worth assessing. The
licence table (§3) is a standalone reference for anyone choosing an SDK.
The six-step slice (§4) is the assessment's constructive output — the
order to build in, proven by the programme that followed it.

## Where to look next

- `../web-verification-2026-11-20/implementation-report.md` — the
  implementation report for the programme that built the six-step slice.
- `../web-verification-2026-11-20/verify-a-build.md` through
  `verify-f-secrets.md` — the six verification reports.
- `docs/adr/0001-wallet-core-pin.md` — the Wallet Core pin the slice
  starts from.
