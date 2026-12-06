# Release procedure — tagged baseline and rollback

> **Scope:** this is the release procedure for Bawa. Only the baseline + rollback core is in force now. The full ceremony (release branches, signed/DCO commits, draft-release CI chain, post-release metadata PR, bilingual notes) is deferred until the B-1 production launch — see [Deferred until B-1](#5-deferred-until-b-1) below.
>
> **What you will be able to do after reading this page:** cut a release from a tagged baseline, run the pre-release gates, write a rollback plan before deploying, and record the release afterwards — and know which parts of the ceremony are deliberately not done yet.
>
> **Terms used here.** The *baseline* is the latest published non-draft semver GitHub Release, verified by its tag. *Semver* is semantic versioning (`MAJOR.MINOR.PATCH`): a new version must be strictly greater than the baseline. A *rollback plan* is the written plan for returning to the baseline if the release fails.

## Contents

- [1. Tagged baseline](#1-tagged-baseline)
- [2. Pre-release gates (all must pass)](#2-pre-release-gates-all-must-pass)
- [3. Rollback plan (written before the deploy)](#3-rollback-plan-written-before-the-deploy)
- [4. After the release](#4-after-the-release)
- [5. Deferred until B-1](#5-deferred-until-b-1)

## 1. Tagged baseline

- The baseline is the latest published non-draft semver GitHub Release, verified by its tag. A version number in a file is not a baseline; a tag is. A number in a file can be edited without releasing anything; a tag is the act of releasing.
- A new version is strictly greater by semver than the baseline. A version that is not greater is not a release, it is a re-tag, and it does not happen.
- Before drafting, reconcile net changes against the baseline: inspect the endpoint diff, not commit wording. Changes introduced and fully undone in-cycle are omitted. The notes describe only the final outcome versus the baseline. The endpoint diff — baseline tree versus release tree — is the truth; commit messages describe intent, and intent that was later undone is not a change.
- Update version files and generated history via a script, never by hand-editing generated files. A hand-edited generated file is a drift bug, not a release step: the next regeneration will either overwrite the edit or conflict with it.

## 2. Pre-release gates (all must pass)

Every gate must pass. There is no "mostly green" release — a gate that is red is either fixed or recorded as a named exception with an owner decision, never silently skipped.

- `CONSTRAINTS.md` checks green on the release commit (see the `Checked by` column for the exact commands).
- `apps/web`: typecheck 0 errors, build 0 errors, vitest all passing, `npm audit` 0, bundle-size gate green, E2E harness green. Exception (recorded 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F30): the `npm audit` 0 gate cannot pass on the current tree — the web audit is 4 high, one `ws` advisory (GHSA-37g9-w4hg-h9qr) via 4 paths, re-checked 2026-12-02. Remediation is a separate owner decision (see `docs/CAPABILITY-MAP.md`); until it lands, a release may proceed with the 4-high `ws` advisory recorded here as the known exception, and no other `npm audit` finding. The exception is narrow by design: it names one advisory, and any other audit finding still blocks the release.
- Root suite exit 0 (register-links checks and any root checks).
- Python reference tests, if touched: `test_make_wallet` 108 OK, `test_decrypt_seed` 37 OK. Run them in a venv with the pinned `requirements.txt` deps (`bip-utils==2.12.3` etc.) — the system python3 has no `bip_utils`, so the suites error there without it (re-run 2026-12-02, fix-audit-3 Lane C; was 89/30, counted before the suites grew).
- Docs drift check green; every code change in the release lists its affected docs. A code change with no listed docs is either undocumented or its docs were missed — either way the gate catches it.
- No NEW broadcast path without the owner's explicit approval (EVM broadcast is built and enabled since 2026-11-29, first live mainnet send tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250); no real crypto moved; no fake data in the release notes or the build.
- The dependency-version check (`scripts/check-pinned-dependencies.js`) passes: the Trust Wallet Core 4.9.3 WASM pin is verified, and any recorded patch in `patches/` still applies cleanly. The WASM check exists because of the November 2026 incident in which a 4.8.4 WASM binary was served with 4.9.3 glue — the pin check is what prevents that class of failure from shipping again.

## 3. Rollback plan (written before the deploy)

Every release writes its rollback plan before it deploys, not after something breaks. The plan names:

- **The previous good version:** the baseline tag to return to.
- **The rollback action:** the exact commands (e.g. re-point the deployment at the baseline tag, re-run the deploy from that tag).
- **The data question:** whether anything the release wrote (storage format, vault envelope version, persisted state) needs migrating back, and what happens if it does not migrate. A release that changes a persisted format without a backwards-compatible read path does not ship until that question has an answer. This is the most commonly skipped item and the most expensive to improvise during an incident: a new vault envelope version that old code cannot read is a lockout, not a rollback.
- **The trigger:** who decides to roll back, on what signal (error budget spent, error boundary firing, health check failing), and within what time.
- **The verification:** how to confirm the rollback worked (same gates as §2, run against the rolled-back deployment).

A rollback is a re-deploy of a known-good tag, not a hot-fix committed under pressure. If the baseline tag cannot be re-deployed cleanly, the release does not ship. The release procedure's test of the rollback is the re-deploy itself: if the tag does not deploy, there is no rollback, and a release with no rollback is a release that cannot be undone.

## 4. After the release

- Record the release in `CHANGELOG.md` by appending a dated entry. Never rewrite or collapse earlier entries. The changelog is a record, not a summary: rewriting history in it destroys the audit trail of what shipped when.
- Record the release in `docs/audits/README.md` if any audit evidence covers it (report → commit → components → remediation).
- If the release changed the engine pin, record the new WASM SHA-256 in ADR-0001's successor (a new ADR supersedes; the old one is kept). ADRs are never edited in place — a changed pin is a new decision, recorded as a new ADR that supersedes the old one.

## 5. Deferred until B-1

Release branches, signed/DCO commits, the draft-release CI chain, the post-release metadata PR, and bilingual release notes. Deferring them is a decision, not an oversight: the tagged-baseline + rollback core above is what a bad WASM pin (the 4.8.4 served with 4.9.3 glue, November 2026) showed was missing, and it is what this procedure fixes first. The deferred items are ceremony — valuable, but they do not prevent the failure mode that actually happened. When B-1 approaches, this section is the list of what to add; until then, it is the list of what is deliberately absent.

## Next step

For the launch checklist that gates B-1, see [launch checklist](launch-checklist.md). For the audit trail a release is recorded in, see [the audits index](audits/README.md).
