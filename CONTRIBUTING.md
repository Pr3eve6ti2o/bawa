# Contributing

Thank you for considering contributing to Bawa. It is people like you that make Bawa such a useful reference. This guide covers the practical steps; the repository instructions in `AGENTS.md` cover how the work itself is done.

Keep wallet generation/recovery separate from the online watch-only and payment layers.

## Issues

Report bugs and propose changes at [github.com/Pr3eve6ti2o/bawa/issues](https://github.com/Pr3eve6ti2o/bawa/issues). Open an issue before starting substantial work, so the approach can be agreed first.

For bug reports, include reproduction steps, expected behaviour and actual behaviour. Link the relevant issue in the pull request where applicable. Do not include secrets or real recovery material.

## Branch workflow

Create your change branch from `main`, the working line (currently `5752aa86`, 2026-12-05; was `a3a9a246`, 2026-12-04; `panel-rebuild/token-gaps` is preserved at `4668d8bd` and is not the working line). Name the branch after the work, for example `fix-audit-3-b`. Target the pull request at the branch the work belongs to; ask in the issue if you are unsure. One short-lived branch per programme, deleted right after the merge.

The repo's branches are `main`, `panel-rebuild/token-gaps`, `survey-followthrough-merge` and `gh-pages`, plus the 15 `dependabot/*` branches (bot-managed) and one short-lived branch per programme. There are no `redesign/*` or `usable-*` branches. (Corrected 2026-12-02, fix-audit-3 C-M11; re-verified 2026-12-05, docs-restructure Lane E: the five programme branches named in the 2026-12-05 completeness audit — `docs-followups`, `g02-presend-simulation`, `payment-allowlist-bscbase`, `registry-regen`, `starknet-poll-10s` — were deleted after their merges; `git ls-remote origin refs/heads/<name>` returns no ref for any of them, while `main` is at `5752aa86`, `panel-rebuild/token-gaps` at `4668d8bd`, `survey-followthrough-merge` and `gh-pages` still exist, and the `dependabot/*` count is still 15.)

## Code style

Match the conventions of the surrounding code in the language you are changing. Keep unrelated formatting changes out of the pull request. Run the checks below before requesting review.

## Local setup and checks

To match CI, use Node.js 22 and Python 3.13. Before running the checks, install the Node dependencies with `npm ci` in `tools/hdwallet-gen` (CI uses `npm ci`, not `npm install`). Run the checks below from the repository root.

Before opening a pull request:

~~~bash
npm run check
npm test
node --test tests/*.test.mjs
node scripts/validate-registry.mjs
node scripts/secret-scan.mjs
python3 -m py_compile tools/make_wallet.py tools/decrypt_seed.py
python3 test/differential_test.py
~~~

For the web wallet (`apps/web`), also run `npm ci`, `npm run typecheck`, `npm run lint`, `npm run test`, and `npm run build` there. The quality bar for all of this is `CONSTRAINTS.md`; do not weaken it to make a change pass.

## Publishing the live demo

The live demo at <https://pr3eve6ti2o.github.io/bawa/> serves the latest published `main` build from the `gh-pages` branch. To publish a new build:

1. Build the web wallet from the `main` tip (`apps/web`: `npm ci`, then the web gates — typecheck, lint, test, build).
2. Publish the built output to the `gh-pages` branch with a message naming the source commit and the served bundle, for example: `Publish Bawa from main <commit> (..., index-<hash>.js)`.
3. Verify first-hand with curl that the live root returns 200 and serves the published bundle (`curl -s https://pr3eve6ti2o.github.io/bawa/` — the page references `assets/index-<hash>.js`).
4. Run `node scripts/check-live-claim.mjs` — it fails if any README pins a live build hash. The publish is recorded by the build-time timeline regeneration (`apps/web/src/wallet/activity-timeline-data.ts`, regenerated from git history at build time) and in `docs/DEVELOPMENT-TIMELINE.md` (source commit, `gh-pages` commit, served bundle, gates) — never in `README.md` (Project history was removed from the README by owner order 2026-12-05).
5. Re-verify pins, citations, and index counts at the merge tip — not the branch tip. Every refresh's verification stamp lags the merge tip by one commit unless this step runs after the merge lands:
   - Base pins: `git rev-parse --short HEAD` on `main` after the merge; CONTRIBUTING.md, AGENTS.md, and ARCHITECTURE.md must name that commit, not the branch tip.
   - Line citations: re-trace the citations in `docs/CREATE-THIS-SPEC.md` (§0–§32), `docs/HOW-IT-WORKS.md`, `docs/sample-requests.md`, and `docs/14-…/README.md` against the merged files; prefer function names over line numbers where the file drifts every merge.
   - Index counts: re-measure the project-structure counts in `docs/index.md`, the row dates in `docs/inventory.md` (`git log -1` per file, IST dates), the check-links file count in `docs/DOCUMENTATION.md`, and the validator totals in `docs/registry-maintenance.md` (`node scripts/validate-registry.mjs` prints the current totals).
   - Gates: re-run the docs checks at the merge tip (`python tools/check-links.py`, `node scripts/generate-llms-txt.mjs --check`, `node scripts/check-live-claim.mjs`, markdownlint, Vale) — a green run on the branch tip does not cover what the merge changed.

Never pin the live build in a present-tense claim: the README live-site claim always says "the latest published build of this branch", with no commit or bundle hash, so there is nothing to go stale. Bundle hashes belong only in the dated build record in `docs/DEVELOPMENT-TIMELINE.md`, which records what was live, when — never in `README.md`.

## Adopting a dependency

Every new dependency is a decision, recorded, not a silent addition.
Before adding a dependency, complete this checklist and record it in
the pull request (or the lane report):

- [ ] **Source link.** The exact repository/package URL and the pinned
  version (or revision). An abbreviated name is not a source.
- [ ] **Warning.** What the dependency costs: size, maintenance,
  licence, supply-chain surface, and what breaks if it goes
  unmaintained. If you cannot name a cost, you have not inspected it.
- [ ] **Owner confirmation.** Who owns the dependency going forward
  (a person, not a team), and who re-reviews it when it changes.
- [ ] **One real use case.** The single concrete use in this repo that
  justifies the dependency. "Might need it later" is not a use case.
  A dependency with no consumer is not added.
- [ ] **Licence check.** The licence is MIT, Apache-2.0, or ISC — or
  the dependency is patterns-only (study the idea, write fresh code)
  because its licence blocks adaptation. Per-file verification for
  mixed-licence sources (MetaMask, Aptos, Sui); the two-year FSL→MIT
  conversion checked for safe-transaction-service.
- [ ] **Lockfile.** The lockfile diff is reviewed, never hand-edited.
  A version range is never used where an exact pin is the policy
  (notably `@trustwallet/wallet-core` 4.9.3 — see ADR-0001).
- [ ] **Pin recorded.** The pin and its reason are recorded where the
  dependency is used (package.json comment, ADR, or
  `scripts/check-pinned-dependencies.js`).

## Documentation

- A feature change without its doc update does not merge: update the affected doc in the same change and list it as `docs:affected`.
- Docs live in `docs/`, mapped by `docs/index.md` (Diátaxis: tutorials, how-to, reference, explanation). The system is `docs/DOCUMENTATION.md`; the style rules are `docs/STYLE-GUIDE.md`; new docs start from `docs/templates/`.
- A new file under `docs/` must be added to `docs/inventory.md` — CI fails otherwise.
- Before submitting, run the docs checks locally: `python tools/check-links.py`, `node scripts/check-live-claim.mjs`, markdownlint and Vale (see `docs/DOCUMENTATION.md`).

## Review and approval

Request review from the repository owner (Pr3eve6ti2o). Merge only after the checks above pass and the owner approves.

## Derivation changes and deterministic public fixtures

For derivation changes, update the relevant standards/chain documentation and add deterministic public fixtures. Document the exact path, curve, address format, network assumptions and compatibility effects.

A deterministic public fixture is a deliberately public, non-secret test case with fixed inputs and expected public outputs that can be reproduced under the documented assumptions. Use `docs/11-trust-wallet-and-independent-verification` as the canonical fixture home (see `docs/README-FULL.md` §5.3). Record the inputs, expected outputs and the steps needed to reproduce the result.

The "Never commit" rule below also applies to fixtures.

Never commit .env, secrets/, seed-backup/, mnemonics, private keys, production xpubs/zpubs or real recovery material.
