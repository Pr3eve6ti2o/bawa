# Security findings — deferral register

This file is the **deferral register**: accepted residual risks and deferred security findings, each with a reason, an owner, and a review date. It is not the findings file. The canonical findings register is `docs/SECURITY-FINDINGS.md` (14 items, Lane D, 2026-11-20); a finding lives there, and its deferral decision lives here, with a pointer to the finding. One home per fact: do not copy a finding into this file.

## Contents

- [What a deferral is](#what-a-deferral-is)
- [Deferrals](#deferrals)
  - [D-ecdsa-0.19.2 — ecdsa 0.19.2 (PYSEC-2026-1325 / CVE-2024-23342)](#d-ecdsa-0192--ecdsa-0192-pysec-2026-1325--cve-2024-23342)
- [Rules for this file](#rules-for-this-file)
- [Where the findings live](#where-the-findings-live)

## What a deferral is

A finding is a security issue that has been found and recorded. A deferral is the decision about a finding that is not being fixed right now. The two are kept apart on purpose: the finding stays in the canonical register with its full evidence, and the decision — accept the risk, defer the fix, or close it — lives here with the reason, the person who owns the decision, and the date it must be re-reviewed.

A deferral is not a way to make a finding disappear. It is a dated, owned statement that says: we know about this, here is why we are not fixing it now, here is what would change our minds, and here is when we look at it again. A deferral without an owner and a review date is not a deferral — it is an unowned risk, and it does not count as handled.

There are three ways a deferral ends:

- **Fixed.** The underlying issue is fixed. Record the closing decision and date here and update the finding in `docs/SECURITY-FINDINGS.md`. Do not delete the row: the history of what was deferred, and why, is the audit trail.
- **Accepted by the owner.** The owner accepts the residual risk explicitly. Record the acceptance and its date here.
- **Re-review fires.** The review date arrives, or a re-review trigger fires first. The deferral is re-examined from the finding, not from memory — the finding holds the evidence.

The one deferral on record below concerns a dependency the tools do not use for signing. Read it as the worked example of how this file is meant to be used: the finding is cited, not copied; the reason names the exact mechanism that makes the risk unreachable; the owner is a delegation with its date and its limits; the re-review triggers name the exact changes that would reopen it.

## Deferrals

### D-ecdsa-0.19.2 — ecdsa 0.19.2 (PYSEC-2026-1325 / CVE-2024-23342)

| Field | Value |
| --- | --- |
| Finding | `docs/SECURITY-FINDINGS.md` item 1 (ecdsa 0.19.2 — Minerva timing attack on P-256, `sign_digest()` nonce leak). |
| Status | Accepted residual risk, documented — accepted under the owner's 2026-11-20 delegation (see Owner row). There is no fix version; upstream considers side channels out of scope. |
| Reason | The advisory is P-256-specific and our tools never sign: `bip_utils` selects the coincurve backend for secp256k1 (verified first-hand 2026-11-20), our curves are secp256k1 (BTC/ETH/TRX) and Ed25519 (TON), and no code path in our tools reaches the P-256 classes or the ecdsa signing path. A Minerva attack needs timed signatures; we produce none. Full reachability evidence is in the finding, not repeated here. |
| Owner | Delegated — owner 2026-11-20: "As for Ecdsa that's up to you" / "Decisions still pending section I will leave those decisions for you to make" (all pending Bawa decisions delegated to Orion). The acceptance was decided under that delegation (ADR-0008). No separate direct acceptance order is on record; the owner may confirm explicitly if wished. |
| Recorded | 2026-11-20 (Lane P5, repo-study Phase 3, item 26). |
| Review date | 2027-02-20 (90 days), or sooner if the re-review trigger fires. |
| Re-review if | Crypto usage or dependencies change: a new signing path, `coincurve` dropped, `ecdsa` bumped, or a non-lockfile install without `coincurve` (which would select the ecdsa backend). |

What this means in practice: the `ecdsa` package sits in the dependency tree, but nothing in the tools can reach its vulnerable code. The advisory describes a timing attack on P-256 signatures; the tools sign nothing with `ecdsa` at all, and the curves they do use — secp256k1 for BTC/ETH/TRX, Ed25519 for TON — are not the curve the advisory concerns. The acceptance is therefore about reachability, not about the severity of the advisory: if the code ever changed so that a signing path could reach `ecdsa`, the acceptance would no longer hold, and that is exactly what the re-review triggers guard. The decision record for this acceptance is ADR-0008 (`docs/adr/0008-ecdsa-residual-risk.md`); the full reachability evidence is in the finding in `docs/SECURITY-FINDINGS.md`, not here.

## Rules for this file

- A deferral without an owner and a review date is not a deferral.
- An expiry more than 90 days out is not an expiry.
- When a deferral is closed (fixed, or accepted by the owner), record the closing decision and date here and update the finding in `docs/SECURITY-FINDINGS.md`. Do not delete the row: the history of what was deferred, and why, is the audit trail.
- A new deferral names the finding it defers (file and item number), the exact reason the risk is accepted or deferred, the owner, and the review date. A deferral that cannot name all four is not ready to be recorded.
- Never copy a finding's evidence into this file. Link to it. If the finding changes, the link still points at the current evidence; a copy would go stale.

## Where the findings live

- `docs/SECURITY-FINDINGS.md` — the canonical findings register (14 items, Lane D, 2026-11-20). Every finding lives here with its evidence.
- `docs/adr/0008-ecdsa-residual-risk.md` — the decision record for the D-ecdsa-0.19.2 acceptance.
- `SECURITY.md` — the public security policy and the vulnerability disclosure procedure.
- `docs/SECURITY.md` — the full security document: threat model, trust boundaries, secret-handling rules, known limitations.
- `CONSTRAINTS.md` — the enforced quality contract, including the no-secrets floor that keeps new findings out of the tree in the first place.
