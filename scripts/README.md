# `scripts/`

Build, test and validation entry points for the repo: the wallet builder pipeline, the registry validator, the doc/AI-entry generators, and the gates CI runs. 25 tracked files: 18 build/gate/generator scripts, 5 test files, and 2 files under `generate-templates/`.

Builder pipeline:

- `build-wallet.mjs` — one prompt: classify → generate → verify → report.
- `build-platforms.mjs`, `generate-project.mjs` — platform builds; scaffold `generated/<profile-id>`.
- `classify-request.mjs`, `plan-build.mjs`, `request-safety.mjs`, `gate-verdict.mjs`, `build-verdict.mjs` — request classification, planning and verdicts.

Gates and checks (see `docs/DOCUMENTATION.md` and `CONTRIBUTING.md` for the conventions):

- `validate-registry.mjs` — registry JSON against schemas + cross-checks; prints `OK: 10 files, 149 entries validated`.
- `quality-gates.mjs` — the web quality gates.
- `check-wallet-cycles.mjs` — import-graph cycles + layer rules for `apps/web/src`.
- `secret-scan.mjs` — no secrets in the staged diff.
- `check-live-claim.mjs` — no present-tense live-build claim carries a stale build hash.
- `check-live-prices.mjs`, `check-lockfiles.mjs`, `check-pinned-dependencies.js` — price-feed, lockfile and pinned-dependency checks.
- `verify-token-bitget.mjs` — Bitget token verification.

Generators:

- `generate-llms-txt.mjs` — generates `apps/web/public/llms.txt` + `llms-full.txt`; `--check` is the freshness gate (never hand-edit the generated files).
- `generate-templates/` — template generation.

Tests in this directory: `build-wallet.test.mjs`, `plan-build.test.mjs`, `validate-registry.test.mjs`, `verify-token-bitget.test.mjs`, `crypto-architecture.test.js`. `scripts/setup.mjs` and `scripts/run-test-suites.mjs` no longer exist (removed 2026-12-02 as dead code).
