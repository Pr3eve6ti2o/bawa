# Launch checklist (pre-B-1)

> **Scope:** this checklist is the gate for the B-1 production launch. Complete every item before launch. Each item is a check with an owner and evidence; **an unchecked item is a launch blocker, not a follow-up** — it stops the launch, it does not get carried into a post-launch list.
>
> **How to use this page.** For each item, fill in the Owner (the one person accountable for the check) and the Evidence (the artefact that proves it: a CI run URL, a commit, a rehearsal log — not a claim). Tick the box only when the evidence exists and has been looked at. Two items are already checked, with their evidence recorded inline; every other item is still open. If an item cannot be evidenced, it stays unchecked and the launch waits.
>
> **What you will be able to do after reading this page:** tell exactly what is still blocking the B-1 launch, who owns each open item, and what evidence would close it.

## Contents

- [Error budget and health](#error-budget-and-health)
- [Rollback](#rollback)
- [Gates](#gates)
- [Docs and decisions](#docs-and-decisions)
- [Devnet exception](#devnet-exception)
- [Verification](#verification)

## Error budget and health

An error budget says how much failure is tolerable before the launch is judged unhealthy; a health check says how you know whether the wallet is up at all. Without both, the first incident after launch has no agreed answer to "is this bad enough to act on".

- [ ] Error budget defined: what fraction of failed refreshes / failed unlocks / failed builds is tolerable, and over what window. Owner: ________. Evidence: ________.
- [ ] Health check defined: the endpoint or check that answers "is the wallet up", and what it does not cover. Owner: ________. Evidence: ________.
- [ ] Error boundary with reporting: the React error boundary (`apps/web/src/app/error-boundary.tsx`) is mounted, reports sanitised failures (never secrets, addresses, or balances), and has been exercised against a forced render failure. Owner: ________. Evidence: ________.

The error boundary's reporting must be sanitised: a crash report that contains a secret, an address, or a balance is a leak, not a diagnostic. "Exercised against a forced render failure" means someone deliberately broke a render and watched the boundary catch it — a boundary that has never fired in anger is unproven.

## Rollback

- [ ] Rollback plan written for the launch version, per `docs/release-procedure.md` §3 (previous good tag, exact commands, data question, trigger, verification). Owner: ________. Evidence: ________.
- [ ] Rollback rehearsed once against a non-production deployment. Owner: ________. Evidence: ________.

A rollback plan that has never been rehearsed is a guess: the rehearsal is what proves the exact commands work, the previous good tag exists, and the data question (what happens to data written by the bad version) has an answer. Rehearse against a non-production deployment, never against production — the rehearsal itself must not be the incident.

## Gates

- [ ] CI green on the launch commit, including the `apps/web` job (vitest, typecheck, build, audit, lint, bundle-size gate) and the E2E job. Owner: ________. Evidence: CI run URL.
- [ ] `npm audit` 0 for `apps/web` and for the root. Owner: ________. Evidence: ________.
- [ ] Dependency-version check green (`scripts/check-pinned-dependencies.js`); WASM SHA-256 verified against ADR-0001. Owner: ________. Evidence: ________.

The bundle-size gate is part of the `apps/web` job: the JavaScript bundle has a 6,000,000-byte budget, and a build over budget fails the gate. The WASM check verifies the shipped WebAssembly binary's SHA-256 against ADR-0001, so a wrong or tampered WASM build cannot pass silently.

## Docs and decisions

- [ ] Docs drift check green; `docs/inventory.md` freshness current for every doc the launch touches. Owner: ________. Evidence: ________.
- [x] ecdsa 0.19.2 deferral: owner acceptance obtained, or the launch explicitly records that it ships without it. See `SECURITY-FINDINGS.md`. Owner acceptance recorded in `DECISIONS.md` §1 ("accept the residual risk", ADR-0008, re-review by 2027-05-20). Checked 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F29.
- [x] Broadcast decision made (2026-11-29): EVM broadcast is enabled via the single Send tap; the first live mainnet send succeeded 2026-11-29 ~21:52 IST (OP Mainnet, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`). Non-EVM chains still cannot broadcast. No new broadcast path ships without the owner's explicit approval. Owner: ________. Evidence: `docs/DECISIONS.md` §73.

The ecdsa item is checked because the owner acceptance is recorded, with a re-review date (2027-05-20) — a deferral with a date is a decision; a deferral without one is a hole. The broadcast item is checked because the decision was made and proven by a real mainnet send, not just designed: the transaction hash above is the evidence, and the boundary is explicit (EVM only, single Send tap, no new broadcast path without the owner's approval).

## Devnet exception

- [ ] Devnet exception E1: expires 2027-02-20. Either the owner renews it before that date, or the removal checklist in `docs/DECISIONS.md` is run (delete the devnet files, the devnet branches, the six temporary `connect-src` origins, and exception E1 itself). An exception with an expiry date and no renewal owner is how a temporary test mode becomes a permanent hole. Owner: ________. Evidence: ________.

This is the one item with a calendar deadline rather than a launch condition: it does not block launch, but it blocks forgetting. If 2027-02-20 passes with neither a renewal nor the removal checklist run, the devnet test mode is still in the tree with no owner and no expiry — that is the failure mode this item exists to prevent.

## Verification

- [ ] Fresh-reader test passed for the launch-critical docs: a fresh agent given only the doc performed its task. Owner: ________. Evidence: ________.
- [ ] Live browser check of the launch build at desktop and phone width, with console clean. Owner: ________. Evidence: ________.
- [ ] No real crypto moved during any launch verification; all test wallets disposable. Owner: ________. Evidence: ________.

The fresh-reader test is the check that the docs work: a reader who has never seen the task before, given only the doc, must be able to perform it. If they cannot, the doc is the defect, not the reader. The last item is a safety rule, not a formality: launch verification that moves real crypto has already failed, however clean the rest of the checks look.

## Next step

The rollback plan referenced above lives in [the release procedure](release-procedure.md) §3. The ecdsa deferral and the broadcast decision live in [the decisions record](DECISIONS.md) (§1 and §73). When every box on this page is checked with evidence, the launch is unblocked.
