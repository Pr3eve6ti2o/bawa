# Audit evidence trail

> **Scope:** this directory is the index of audit and review evidence for Bawa. It maps reports to the commits they were made against, the components reviewed, and the remediation evidence. It is an index, not a verdict.
>
> **The one rule that governs this page: the presence of an audit does not establish that HEAD was audited.** Every entry names the commit it covers; a report written against an older commit says nothing about the current tree until it is re-run or explicitly re-confirmed. If you need to know whether the current code is audited, find the entry whose commit matches HEAD — and if there is none, the honest answer is "not audited at this commit", however many entries the table holds.
>
> **What you will be able to do after reading this page:** find the audit evidence for any component, tell which commit each report covers, tell whether its findings were fixed and where, and add a new entry that meets the same standard.

## Contents

- [How to read an entry](#how-to-read-an-entry)
- [Entries](#entries)
- [Rules for adding an entry](#rules-for-adding-an-entry)

## How to read an entry

| Field | Meaning |
| --- | --- |
| Report | The report file (in this repo or linked). |
| Commit | The exact commit the audit ran against. |
| Components | What was reviewed, by path. |
| Verdict | What the audit concluded, in its own words. |
| Remediation | Where the fixes landed (commits), or that they are still open. |

Read the Commit column first, before the Verdict: a verdict is only as current as its commit. Then read Components to check whether the part you care about was actually in scope — "the wallet" is not a component list, and an audit of `apps/web/src/wallet/` says nothing about `apps/android/`. Then read Remediation: a finding with no fix commit is still open, however old the report is.

## Entries

| Report | Commit | Components | Verdict | Remediation |
| --- | --- | --- | --- | --- |
| `docs/SECURITY-FINDINGS.md` (Lane D, finalisation programme) | `panel-rebuild/org-security-docs` (2026-11-20) | Dependency and supply-chain surface; `tools/`, `requirements.lock` | 14 findings; ecdsa 0.19.2 recorded as accepted residual risk **without** an owner acceptance order | Update 2026-11-28 (docs-audit-b, token-gaps ceade79): the register now states §1 (ecdsa) "stands as accepted residual risk with re-review by 2027-05-20" and `npm audit` for the web app is 0 vulnerabilities at token-gaps `2205f15` (re-verified 2026-11-28). Update 2026-12-01 (docs-refresh Lane D): `npm audit` is still 0 vulnerabilities at main `41091d58` (Phase 11); the §1 ecdsa position is unchanged (accepted residual risk, re-review 2027-05-20). Update 2026-12-02 (fix-audit-2 Lane A): `npm audit` is 4 high at main `0a1963f2` (one `ws` advisory, GHSA-37g9-w4hg-h9qr, via 4 paths); the `41091d58` lockfile audits 4 high against the live advisory DB today, so the 0 figure does not reproduce now — see `docs/CAPABILITY-MAP.md`. The "owner acceptance still needed" wording above is the 2026-11-20 record; see `SECURITY-FINDINGS.md` (root deferral register) for the current state. |
| Repo-study programme, Phase 2 (Lanes A–H) + Phase 3 apply plan | Base `panel-rebuild/repo-study` at `0fd3a2e` | `apps/web/src/wallet/`, `apps/web/src/engine/`, `apps/web/src/state/`, docs, CI | 381 patterns mined; 36 consolidated APPLY items; 44 FOUND-NOT-APPLIED entries | In progress: Phase 3 lanes P1–P5 on local-only branches; nothing merged, nothing pushed. See `bawa-repo-study-consolidation/APPLY-PLAN.md` (programme lane dir, not this repo). |
| Full-repo bug hunt (Lanes A–F) | Fix commits `8247437`, `f999ccf`, `ae135f8`, `d156657`, `7efba14` (final cleanup, 2026-11-27) | `apps/web/src/` (signing, vault, prices, tokens, UI), docs, CI | 69 findings (1 blocking use, 20 visible, 38 latent, 10 cosmetic); fixed on token-gaps in the listed commits (main-branch findings excepted — see DECISIONS §35) | Fixed and pushed at `7efba14`. No standalone bug-hunt report file exists in this repo (lane reports live in the workspace programme dir `bawa-bughunt/`); the fix commits are the remediation record. Added 2026-11-28 (docs-audit-b). |

How to read the first entry's remediation column: it is a dated chain of updates, newest last, because the audit figure itself changed as the advisory database changed. The 0-vulnerability figure at `41091d58` was true on 2026-12-01 and does not reproduce against the live advisory database today — that is not an error in the original audit, it is a new advisory published after it. The current state lives in the root deferral register (`SECURITY-FINDINGS.md`), not in this table; this table records what each audit found at its own commit.

## Rules for adding an entry

- Name the commit. "Audited recently" is not a commit. Without a commit, a future reader cannot tell whether the report covers the code they are looking at, and the entry is useless.
- Name the components by path. "The wallet" is not a component list. A component list is paths: `apps/web/src/wallet/`, `apps/web/src/engine/`, and so on.
- Record remediation as commits, or as open. A fix claimed without a commit reference is unverified — the commit is the evidence, not the claim.
- Never back-date coverage: if HEAD has moved past the audited commit, say so in the entry. An entry that implies coverage it does not have is worse than no entry, because it stops someone from re-running the audit.

## Next step

For the full security-findings register behind the first entry, see [`docs/SECURITY-FINDINGS.md`](../SECURITY-FINDINGS.md). For the audit rules applied to code review, see [`docs/review-rules.md`](../review-rules.md).
