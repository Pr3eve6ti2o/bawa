# Contributing

Thank you for considering contributing to Bawa. It is people like you that make Bawa such a useful reference. This guide covers the practical steps; the repository instructions in `AGENTS.md` cover how the work itself is done.

After reading this file you will be able to open a useful issue, create a branch from the right line, run the checks CI will run, publish the live demo correctly, adopt a dependency the right way, and get a change reviewed and merged. If you only need one of those, use the contents list below and skip the rest.

Keep wallet generation/recovery separate from the online watch-only and payment layers. That separation is the repository's central safety boundary: offline tools hold secrets, online layers hold only public data, and a contribution that mixes the two is wrong however well it builds.

## Contents

- [Issues](#issues)
- [Branch workflow](#branch-workflow)
- [Code style](#code-style)
- [Local setup and checks](#local-setup-and-checks)
- [Publishing the live demo](#publishing-the-live-demo)
- [Adopting a dependency](#adopting-a-dependency)
- [Documentation](#documentation)
- [Review and approval](#review-and-approval)
- [Derivation changes and deterministic public fixtures](#derivation-changes-and-deterministic-public-fixtures)
- [Never commit](#never-commit)

## Issues

Report bugs and propose changes at [github.com/Pr3eve6ti2o/bawa/issues](https://github.com/Pr3eve6ti2o/bawa/issues). Open an issue before starting substantial work, so the approach can be agreed first.

For bug reports, include reproduction steps, expected behaviour and actual behaviour. A report without reproduction steps cannot be verified, and an unverified report cannot be fixed — the steps are what let someone else see the same failure on their own machine. Link the relevant issue in the pull request where applicable. Do not include secrets or real recovery material: a bug report that contains a mnemonic or a private key has to be handled as a live secret first and a bug second, and anything published on GitHub is public forever.

If you are unsure whether your idea fits the repository, a new chain, a new provider, a new feature, open the issue first and ask. The answer will name the profile, the registry entry or the guide section your work belongs to, or say plainly that it does not fit. That conversation is cheaper before the code exists than after it.

## Branch workflow

Create your change branch from `main`, the working line (currently `5937f5d4`, 2026-12-07, receive-fit merge; was `5752aa86`, 2026-12-05; was `a3a9a246`, 2026-12-04; `panel-rebuild/token-gaps` is preserved at `4668d8bd` and is not the working line). Name the branch after the work, for example `fix-audit-3-b`. Target the pull request at the branch the work belongs to; ask in the issue if you are unsure. One short-lived branch per programme, deleted right after the merge.

The repo's branches are `main`, `panel-rebuild/token-gaps`, `survey-followthrough-merge` and `gh-pages`, plus the 16 `dependabot/*` branches (bot-managed) and one short-lived branch per programme. There are no `redesign/*` or `usable-*` branches. (Corrected 2026-12-02, fix-audit-3 C-M11; re-verified 2026-12-07, docs-rewrite Lane W1: `git ls-remote origin` returns `panel-rebuild/token-gaps` at `4668d8bd` and 16 `dependabot/*` refs; the five programme branches named in the 2026-12-05 completeness audit — `docs-followups`, `g02-presend-simulation`, `payment-allowlist-bscbase`, `registry-regen`, `starknet-poll-10s` — were deleted after their merges and return no ref.)

Why this matters: `main` is the only line the guide is written against. Branching from `panel-rebuild/token-gaps` gives you a tree that is fully merged into `main` already (tip `f386105f`, zero unique commits) and kept only as a remote branch by owner order — work started there would be work started on a dead line. Branching from a programme branch gives you work that no longer exists. If `git branch -a` shows a branch you do not recognise, check it against this paragraph before building on it.

## Code style

Match the conventions of the surrounding code in the language you are changing. Keep unrelated formatting changes out of the pull request. Run the checks below before requesting review.

The practical consequence is small and strict: a pull request that reformats files it does not otherwise touch makes review harder and hides the real change in the diff. If the surrounding code uses kebab-case filenames, two-space indentation and a particular import order, your new code does the same. If you find a style problem worth fixing on its own, that is a separate change with its own issue and branch.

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

What each command checks, and what a failure means:

- `npm run check` — syntax and static checks at the repo root. A failure here is a broken tree, not a style nit.
- `npm test` — the root suite (457 checks: 429 smoke + 28 register-links, `tools/hdwallet-gen`). A failure here means the generator or its checks regressed.
- `node --test tests/*.test.mjs` — the Node suites for `scripts/` and `registry/` (registry, derivation vectors, mainnet guards/fees/signing, failure modes, lockfiles, secret scan, gate verdicts).
- `node scripts/validate-registry.mjs` — the machine-readable registries are valid against their schemas. At `main` `5937f5d4` this validates 149 entries with exit 0.
- `node scripts/secret-scan.mjs` — no secret in the staged diff. A hit here stops the change, not the scan.
- `python3 -m py_compile tools/make_wallet.py tools/decrypt_seed.py` — the Python tools compile.
- `python3 test/differential_test.py` — the differential test: derivation against the independent `bip_utils` reference (BTC/ETH/TRX index 0 and 1, BTC change 0, TON).

For the web wallet (`apps/web`), also run `npm ci`, `npm run typecheck`, `npm run lint`, `npm run test`, and `npm run build` there. The quality bar for all of this is `CONSTRAINTS.md`; do not weaken it to make a change pass. A check that fails on your branch and passes on `main` is a finding about your change, not a reason to edit the bar — see "Guard the bar" in `CONSTRAINTS.md` for the five cheap roads to green that CI watches for.

## Publishing the live demo

The live demo at <https://pr3eve6ti2o.github.io/bawa/> serves the latest published `main` build from the `gh-pages` branch. To publish a new build:

1. Build the web wallet from the `main` tip (`apps/web`: `npm ci`, then the web gates — typecheck, lint, test, build). If any gate fails, the publish stops here: a red build is never published.
2. Publish the built output to the `gh-pages` branch with a message naming the source commit and the served bundle, for example: `Publish Bawa from main <commit> (..., index-<hash>.js)`. The message is the record of what is live; a publish without it cannot be traced back to its source.
3. Verify first-hand with curl that the live root returns 200 and serves the published bundle (`curl -s https://pr3eve6ti2o.github.io/bawa/` — the page references `assets/index-<hash>.js`). A publish that is not verified live is not done — the check is what proves the new bundle is served, not the old one.
4. Run `node scripts/check-live-claim.mjs` — it fails if any README pins a live build hash. The publish is recorded by the build-time timeline regeneration (`apps/web/src/wallet/activity-timeline-data.ts`, regenerated from git history at build time) and in the programme record (removed 2026-12-14) (source commit, `gh-pages` commit, served bundle, gates) — never in `README.md` (Project history was removed from the README by owner order 2026-12-05).
5. Re-verify pins, citations, and index counts at the merge tip — not the branch tip. Every refresh's verification stamp lags the merge tip by one commit unless this step runs after the merge lands:

- Base pins: `git rev-parse --short HEAD` on `main` after the merge; CONTRIBUTING.md, AGENTS.md, and ARCHITECTURE.md must name that commit, not the branch tip.
- Line citations: re-trace the citations in `docs/CREATE-THIS-SPEC.md` (§0–§32), `docs/HOW-IT-WORKS.md`, `docs/sample-requests.md`, and `docs/14-…/README.md` against the merged files; prefer function names over line numbers where the file drifts every merge.
- Index counts: re-measure the project-structure counts in `docs/index.md`, the row dates in `docs/inventory.md` (`git log -1` per file, IST dates), the check-links file count in `docs/DOCUMENTATION.md`, and the validator totals in `docs/registry-maintenance.md` (`node scripts/validate-registry.mjs` prints the current totals).
- Gates: re-run the docs checks at the merge tip (`python tools/check-links.py`, `node scripts/generate-llms-txt.mjs --check`, `node scripts/check-live-claim.mjs`, markdownlint, Vale) — a green run on the branch tip does not cover what the merge changed.

Never pin the live build in a present-tense claim: the README live-site claim always says "the latest published build of this branch", with no commit or bundle hash, so there is nothing to go stale. Bundle hashes belong only in the dated build record in the programme record (removed 2026-12-14), which records what was live, when — never in `README.md`.

## Adopting a dependency

Every new dependency is a decision, recorded, not a silent addition. Before adding a dependency, complete this checklist and record it in the pull request (or the lane report):

- [ ] **Source link.** The exact repository/package URL and the pinned version (or revision). An abbreviated name is not a source.
- [ ] **Warning.** What the dependency costs: size, maintenance, licence, supply-chain surface, and what breaks if it goes unmaintained. If you cannot name a cost, you have not inspected it.
- [ ] **Owner confirmation.** Who owns the dependency going forward (a person, not a team), and who re-reviews it when it changes.
- [ ] **One real use case.** The single concrete use in this repo that justifies the dependency. "Might need it later" is not a use case. A dependency with no consumer is not added.
- [ ] **Licence check.** The licence is MIT, Apache-2.0, or ISC — or the dependency is patterns-only (study the idea, write fresh code) because its licence blocks adaptation. Per-file verification for mixed-licence sources (MetaMask, Aptos, Sui); the two-year FSL→MIT conversion checked for safe-transaction-service.
- [ ] **Lockfile.** The lockfile diff is reviewed, never hand-edited. A version range is never used where an exact pin is the policy (notably `@trustwallet/wallet-core` 4.9.3 — see ADR-0001).
- [ ] **Pin recorded.** The pin and its reason are recorded where the dependency is used (package.json comment, ADR, or `scripts/check-pinned-dependencies.js`).

A dependency that fails any row is not added. The commonest failure is the missing use case: a library that would be nice to have, with no consumer in the tree. That library waits until a real use exists, because every dependency is supply-chain surface and maintenance burden from the day it lands.

## Documentation

- A feature change without its doc update does not merge: update the affected doc in the same change and list it as `docs:affected`.
- Docs live in `docs/`, mapped by `docs/index.md` (Diátaxis: tutorials, how-to, reference, explanation). The system is `docs/DOCUMENTATION.md`; the style rules are `docs/STYLE-GUIDE.md`; new docs start from `docs/templates/`.
- A new file under `docs/` must be added to `docs/inventory.md` — CI fails otherwise.
- Before submitting, run the docs checks locally: `python tools/check-links.py`, `node scripts/check-live-claim.mjs`, markdownlint and Vale (see `docs/DOCUMENTATION.md`).

The `docs:affected` rule exists because a code change that outruns its docs leaves the guide describing a repository that no longer exists. The reviewer checks whether the prose changed, and says so either way — a source-prefix match is a mandatory review prompt, not proof the prose needs a diff. See `docs/inventory.md` for the conventions, including the drift check that fails CI when a doc is older than its code.

## Review and approval

Request review from the repository owner (Pr3eve6ti2o). Merge only after the checks above pass and the owner approves.

Approval is the owner's, not the reviewer's: a green CI run and a clean review are the preconditions, and the owner's go-ahead is the merge. The fix-review rule applies — the owner sees each fix first, then the fix is applied only on their go-ahead. Nothing is pushed on the strength of a green suite alone.

## Derivation changes and deterministic public fixtures

For derivation changes, update the relevant standards/chain documentation and add deterministic public fixtures. Document the exact path, curve, address format, network assumptions and compatibility effects.

A deterministic public fixture is a deliberately public, non-secret test case with fixed inputs and expected public outputs that can be reproduced under the documented assumptions. Use `docs/11-trust-wallet-and-independent-verification` as the canonical fixture home (see `docs/README-FULL.md` §5.3). Record the inputs, expected outputs and the steps needed to reproduce the result.

A derivation change without a fixture is unverifiable: nobody can tell whether the new path derives the same addresses as before, or whether a wallet created under the old path still restores. The fixture is what makes the change checkable, and the documentation is what makes it understandable. Both ship with the change, not after it.

## Never commit

Never commit.env, secrets/, seed-backup/, mnemonics, private keys, production xpubs/zpubs or real recovery material.

The "Never commit" rule also applies to fixtures. A fixture that contains a real key is not a test case — it is a published secret, and publishing it on GitHub makes it public forever. Fixtures use the published test vectors in `docs/11-trust-wallet-and-independent-verification` or fresh disposable keys that are never funded with real mainnet funds.
