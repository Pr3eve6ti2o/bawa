# ADR-0008: Accept the residual risk of the unpatched `ecdsa` advisory, with a guard test and a review date

- **Status:** Accepted
- **Date:** 2026-11-20
- **Review by:** 2027-05-20
- **Deciders:** Repository owner (under delegation) and the security lane

## Context

A dependency audit found a security advisory against `ecdsa` version
0.19.2, the Python library for elliptic-curve signatures. The advisory is
recorded as PYSEC-2026-1325 and as CVE-2024-23342. It describes a Minerva
timing attack against P-256 signatures: an attacker who can measure the
time a signing operation takes, over many observations, could in principle
learn information about the private key. The word "timing attack" matters
here: the attack does not break the mathematics, and it does not work from
a single observation. It needs precise timing measurements of many signing
operations, which means it needs an attacker who can observe signing
happening repeatedly in a measurable way.

Three facts decide how seriously this advisory bears on Bawa. First,
there is no fixed version: upstream has marked the issue as a permanent
won't-fix, so waiting for a patch is not an option. Second, `ecdsa` is a
transitive dependency only — Bawa does not depend on it directly, and it
arrives only through `bip-utils`, a library the Python tooling uses. Third,
and decisively, Bawa never signs in Python. All signing happens in the
wallet itself, through Wallet Core (ADR-0001), using its coincurve backend.
The Python code that pulls in `ecdsa` never performs a signing operation
with it, so the timing attack has no signing operation to measure. The
reachability trace — the check that follows the code path from the
dependency to any actual use — confirms this: the vulnerable function is
unreachable from anything Bawa runs.

The decision was taken on 2026-11-20 under the owner's delegation, which
is to say the owner had delegated this class of dependency decision to the
security lane rather than deciding it personally. The acceptance is
time-bounded: it must be reviewed again by 2027-05-20.

## Decision

Accept the residual risk of `ecdsa` 0.19.2 (PYSEC-2026-1325 /
CVE-2024-23342) and keep the dependency, on these conditions:

- A guard test, `test/test_ecdsa_guard.py`, exists and passes. The test
  pins the version and asserts the conditions of this acceptance — that
  `ecdsa` stays transitive-only and that no Bawa Python code signs with
  it.
- The acceptance is reviewed again by 2027-05-20. The review re-checks
  whether a fix version exists, whether the reachability trace still
  holds, and whether the decision still stands.
- If any of the flip conditions below becomes true before the review date,
  the acceptance is revisited immediately, not at the review date.

## Flip conditions

Any one of these ends the acceptance and forces a fresh decision:

1. A fixed version of `ecdsa` is released.
2. Bawa's Python code starts signing with `ecdsa`, or any code path
   makes the vulnerable function reachable.
3. `ecdsa` becomes a direct dependency of Bawa rather than a transitive
   one.
4. New evidence shows the Minerva attack is practical against Bawa's
   actual use, rather than theoretical.

## Options considered

- **Accept the risk with a guard test and a review date (chosen).**
  Matches the facts: the vulnerability is unfixable upstream, the code is
  unreachable, and Bawa never signs in Python. The guard test and the
  review date keep the acceptance honest instead of open-ended.
- **Drop `bip-utils` to remove the transitive dependency.** Rejected.
  `bip-utils` is used by the Python tooling for purposes that have
  nothing to do with signing, and dropping it would mean rewriting that
  tooling to avoid a vulnerability that cannot reach it.
- **Fork `ecdsa` and patch it.** Rejected. Forking a cryptographic
  library to patch a timing side-channel is high-risk work — a wrong
  patch can introduce a worse flaw — and it would leave Bawa maintaining
  a private fork of a library it does not even use for signing.
- **Constrain the install to block `ecdsa` entirely.** Rejected. The
  dependency arrives transitively through `bip-utils`; blocking it would
  break the install of a tool Bawa needs, to guard against an
  unreachable function.
- **Follow the dYdX or KIVOX precedents.** Two other projects had faced
  the same advisory and taken their own decisions. Their precedents were
  examined and did not transfer: their Python code used `ecdsa`
  differently from Bawa's, so their reasoning did not apply here.

## Consequences

- `ecdsa` 0.19.2 stays in the dependency tree, as a transitive
  dependency via `bip-utils` only. The audit will continue to flag it,
  and the flag is answered by pointing at this record, not by upgrading
  a version that has no fix.
- The guard test `test/test_ecdsa_guard.py` runs in the Python test
  suite. If the version changes, or the reachability conditions change,
  the test fails and the acceptance is visibly broken rather than
  silently stale.
- The acceptance expires in practice on 2027-05-20: the review must
  happen by then, and it must re-verify the fix status, the reachability
  trace, and the signing posture.
- No Bawa Python code may sign with `ecdsa`. Any future Python code that
  needs to sign must use a different path, and must record that decision
  separately.

## Related records

- `test/test_ecdsa_guard.py` — the guard test that pins this acceptance.
- The dependency audit that surfaced the advisory is recorded in
  `docs/archive/programme-reports-2026-11-20/DIAGNOSTICS.md` (dependency
  health section, including the reachability trace).
- [ADR-0001](0001-wallet-core-pin.md) — signing happens in Wallet Core,
  never in Python, which is the fact this acceptance rests on.
