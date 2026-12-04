# Constraints

Last reviewed: 2026-12-03 by the final re-pin pass (hands-on, 0 Sol calls).
Base: `main` at `d436dfe3` (updated 2026-12-04 by the fix-remainders R1-pins lane; was `fix-audit-3` at `9a8c5477`, updated 2026-12-03 by the final re-pin pass; was `main` at `0a1963f2`, updated 2026-12-02 by fix-audit-2 Lane E; was `panel-rebuild/token-gaps` at `2675504a` — that line is fully merged into `main`, tip `f386105f`, zero unique commits, and is kept only as a remote branch by owner order).

This is Bawa's written quality contract. It outlives any single session:
a number here is a decision, not an aspiration. Every enforced row names
the exact command that produces the verdict. A dimension with a number
and no command is an aspiration, not a constraint.

Read this file before writing code. **Do not weaken it to make a change
pass.** Tightening the bar is silent; loosening it is loud (see
"Guard the bar").

## Floor (always enforced, no setup required)

- No new suppression comments: `@ts-ignore`, `@ts-expect-error`, `@ts-nocheck`,
  `eslint-disable`, `biome-ignore`, `# noqa`, `# type: ignore`,
  `istanbul ignore`, `nosemgrep`, `gitleaks:allow`, `Stryker disable`.
- No unimplemented stubs: `throw new Error("Not implemented")`, empty
  `catch {}`, `TODO` standing where the implementation should be.
- No skipped or deleted tests without a reason in the commit message.
- No secrets in source: no mnemonic, seed, private key, xprv, vault key,
  password, or token in code, tests, logs, or fixtures. Test-only keys
  are fresh, disposable, and never funded.
- No fake data: no fabricated balances or prices. A missing value is
  `unavailable` with a reason, never `$0.00`.
- No NEW broadcast path built or enabled without the owner's explicit approval (standing owner order). EVM mainnet broadcast exists behind the user's explicit Send tap (§73, owner-ordered 2026-11-29; the first live mainnet send succeeded 2026-11-29); non-EVM mainnet broadcast still throws. Exception E1 (temporary devnet only) applies — see Exceptions below.
- This file does not get weakened to make a change pass.

## Enforced with numbers

| Dimension | Rule | Checked by | Runs at |
| --- | --- | --- | --- |
| Types (web) | Zero type errors | `npm run typecheck` in `apps/web` (`tsc --noEmit`) | every edit, CI |
| Lint (web) | Zero errors from the repo config | `npm run lint` in `apps/web` (`eslint src vite.config.ts vitest.config.ts`) | every edit, CI |
| Tests (web) | All pass; no skipped or deleted test without a reason in the commit message | `npm run test` in `apps/web` (`vitest run`) | every edit, CI |
| Build (web) | Zero errors | `npm run build` in `apps/web` | CI |
| Audit (web) | Zero vulnerabilities | `npm audit` in `apps/web` | CI |
| Bundle size (web) | Total JS in `dist/assets` ≤ 6,000,000 bytes; largest single JS chunk ≤ 3,050,000 bytes | CI bundle-size step (sums `dist/assets/*.js` after `npm run build`; budgets in `PERF.md`) | CI |
| E2E (web) | Critical-path harness green (create / unlock / balance / send-disabled / lock) | `npx playwright test` in `apps/web` (CI job) | CI |
| Secrets | No secrets in the staged diff | `node scripts/secret-scan.mjs` (pre-commit check; also the `secret-scan` gate in `scripts/quality-gates.mjs` and the `secret-scan` job in CI). The CI floor-guard job does NOT scan for secrets — it greps the diff for new suppression comments, skipped tests, stubs/TODOs, deleted tests and CONSTRAINTS.md weakening only. | pre-commit + CI |
| Docs links | All internal documentation links resolve | `python tools/check-links.py` (CI `docs-checks` job) | CI |
| Docs drift | No doc older than its code (see `docs/inventory.md`) | CI `docs-checks` drift step (code-versus-doc last-change comparison) | CI |
| Root checks | Generator checks pass | `npm run check` and `npm test` at the repo root | CI |
| Python | Reference tests pass | `python test/test_make_wallet.py`, `python test/test_decrypt_seed.py` | CI |

## Measured, not yet enforced

| Metric | Today (2026-12-03, this tree) | Direction |
| --- | --- | --- |
| Web vitest | 172 files — PASSES in CI (4,463 passed + 5 skipped, 0 failed, at main `d436dfe3`, 2026-12-04, fix-remainders merge, CI web job run 47204035334 attempt 2; was 171 files — 4,393 passed + 5 skipped at the merged fix-audit-3 tip `9a8c5477`, 2026-12-03, final re-pin pass, first-hand on mild-elm, Node v22.23.4, 90.43 s; was 164 files — 4,182 passed + 5 skipped at the fix-audit-3-b tip, 2026-12-02, fix-audit-3 Lane B; 86.89 s; was 163 files — 4,141 passed + 5 skipped at main `0a1963f2`, 2026-12-02, fix-audit-2 Lane A; 101.81 s; was 149 files — 3,960 passed + 5 skipped at main `41091d58`, 2026-12-01; 137 files — PASSES on the internal VM (3,728 passed + 5 skipped, 0 failed, Node v22.23.4, at token-gaps `2675504a`, 2026-11-30, swap programme §74; 32 sandbox timeout failures, proven environment artefacts by reference comparison against pristine `9ff381eb` — see DECISIONS §74; the 3,692-passed figure was the survey tip at `9ff381eb` on loud-stone; the 3,591-passed figure was the bug-hunt fix-phase tip at `75429bb9`; the 3,573-passed figure was the Lane C tip at fix-c `c747db43`; the 3,479-passed figure was the gates at token-gaps `bcf180e`, 2026-11-29; the 3,477-passed figure was the gates at `658937d`, the 3,459-passed figure the gates at `65daa64`, the 3,437-passed figure the gates at `1a85258`, the 3,429-passed figure the gates at `1253bf6`, the 3,416-passed figure the gates at `7f24ef1`, the 3,351-passed figure the publish gates at `734cfef`). Loud-stone is STOPPED (free credits used up, 2026-11-29); the sandbox FAILS on Node 22 in the same timeout-dominated way (2026-11-26): 104 failed / 2,841 passed + 5 skipped (guide-update tip), 79 failed / 2,866 passed + 5 skipped (pristine token-gaps `7a170f4`); timeout-dominated, varies run to run — environment artefacts, not code defects | must not fall |
| Web bundle JS | 4,997,569 bytes total (measured 2026-12-04, follow-ups build at main `a3a9a246`, dist sum re-measured first-hand on mild-elm; was 4,928,590 at main `d436dfe3`, CI build, run 47204035334 attempt 2, fix-remainders merge; was 4,908,031 at the merged fix-audit-3 tip `9a8c5477`, measured 2026-12-03, fresh `npm run build`, Node v22.23.4, first-hand on mild-elm, final re-pin pass — merged-tip build 4,908,016, +15 bytes from the re-pin commit's Dec 3 timeline row; was 4,871,797 at the fix-audit-3-b tip, 4,863,330 at main `0a1963f2`, 4,862,488 at `4f9b33d9`, 4,788,351 at `a6267666`, 4,752,338 at `41091d58`, 4,687,695 at `2675504a`, 4,608,696 at `9ff381eb`, 4,578,155 at `75429bb9`, 4,565,391 at fix-c `c747db43`, 4,565,386 at token-gaps `0b787f8`, 4,536,948 at `bcf180e`, 4,536,937 at `658937d`, 4,532,436 at `65daa64`, 4,509,960 at `1a85258`, 4,509,662 at `1253bf6`, 4,509,097 at `7f24ef1`, 4,508,592 at `4adbd30`); largest chunk (boundary) 2,906,626 bytes (re-measured 2026-12-04 at main `a3a9a246`, unchanged from the 2026-12-03 measurement at the merged fix-audit-3 tip `9a8c5477`; was 2,906,418 at `0a1963f2`/fix-audit-3-b tip; was 2,906,616 at `2675504a`/`bcf180e`); passes the 6,000,000 budget by 1,002,431 bytes | must not grow (ratchet: budgets above are the owner-ordered 6,000,000) |
| Web test duration | 86.89 s (`vitest run`, 2026-12-02, at the fix-audit-3-b tip; was 101.81 s at main `0a1963f2`, ~93 s, 92.66 s at token-gaps `33f1ff1`, 2026-11-27) | must not grow without a reason |
| Root smoke checks | 457 checks pass, 0 fail (429 smoke + 28 register-links, re-verified 2026-12-04 at main `a3a9a246`, first-hand on mild-elm, Node v22.23.4; was re-verified 2026-12-03 on the merged fix-audit-3 tree, tip `9a8c5477`, first-hand on mild-elm, Node v22.23.4; was re-verified 2026-12-02 on the fix-audit-3 Lane E tree, base `4f9b33d9` — run twice, exit 0 both times; was 455 at main `0a1963f2`, 2026-12-02, fix-audit-2 Lane A on mild-elm, Node v22.23.4 — run twice, exit 0 both times; was 449 at main `41091d58`, 2026-12-01; 440 checks, 412 smoke + 28 register-links, re-verified 2026-11-30 at token-gaps `2675504a` on the internal VM, Node v22.23.4, first-hand by the docs update — run twice, exit 0 both times; re-verified 2026-11-29 at token-gaps `bcf180e` on loud-stone by docs-currency Lane B; re-verified again 2026-11-29 at fix-c `c747db43` by bug-hunt fix phase Lane C — still 412 + 28 = 440; the 734cfef figure was the previous measurement) | must not fall |

When a number improves, update it here. When it drops, that is the
finding — not a reason to edit this file.

## Exceptions

| ID | Rule | Path | Reason | Owner | Expires |
| --- | --- | --- | --- | --- | --- |
| E1 | No broadcast path built or enabled | `apps/web/src/wallet/send.ts` (`broadcastSignedDevnet`), devnet adapter `broadcast()` implementations, `apps/web/src/screens/send.tsx` (devnet broadcast stage) | TEMPORARY devnet mode only (owner order 2026-11-22): broadcast is enabled for the four devnet networks only — Bitcoin testnet4, Ethereum Sepolia, TRON Nile, TON testnet. `broadcastSignedDevnet` asserts devnet mode plus a devnet networkId before any network write. Mainnet EVM broadcast is NOT under this exception — it exists separately behind the user's explicit Send tap (§73, owner order 2026-11-29; the first live mainnet send succeeded 2026-11-29); non-EVM mainnet `broadcast()` still throws. | Owner (2026-11-22) | 2027-02-20 |

An exception with no owner, or an expiry more than 90 days out, is not
an exception — it is a deleted rule.

## Shortcut markers and the debt ledger

A deliberate deferral is marked in code with a greppable marker so it
can be found again, and is recorded in the ledger below. The marker
format is `DEFER(<id>): <what is deferred> — ceiling: <condition that
forces the work> — trigger: <event that re-opens it>`.

```sh
# Find every recorded deferral:
grep -rn "DEFER(" -- apps/web/src scripts tools | grep -v node_modules
```

### Ledger (known deferrals at 2026-11-20)

| ID | Deferral | Ceiling / trigger |
| --- | --- | --- |
| D1 | Single-attempt `fetchJson` (ADR-0009). No retry in the transport; retries live in callers under a budget. | Ceiling: retries stay caller-side, bounded, reads-only. Trigger: a caller retries a broadcast, or an unbounded retry appears. |
| D2 | Broadcast enabled for EVM only, behind the user's explicit Send tap (§73, owner order 2026-11-29; the first live mainnet send succeeded 2026-11-29). Non-EVM mainnet broadcast still throws. | Ceiling: no NEW broadcast path is enabled without the owner's explicit approval. Trigger MET for devnet (owner order 2026-11-22, exception E1, expires 2027-02-20): a devnet-only broadcast path exists (`broadcastSignedDevnet`); trigger MET for EVM mainnet (§73): `broadcastSigned` behind the single Send tap. |
| D3 | Price-feed absence on this checkout — CLOSED 2026-11-26 (guide-update pass). The CoinGecko client exists (`apps/web/src/wallet/prices.ts`, `PRICE_IDS` covers all 87 chains) with CoinLore / Coinbase / DexScreener / TonAPI fallbacks (`price-fallbacks.ts`); balances carry fiat values from real sources, never invented. See ADR-0007 and `docs/CREATE-THIS-SPEC.md` §7. | Closed: feed implemented; the ceiling (no fiat value ever invented) still stands as §0.4 of the spec. |
| D4 | `toBalanceProvider` legacy shim (`adapters/types.ts`) — REMOVED 2026-11-22 (P5 C1, merge 85ba72a). `balance-providers.ts` deleted; zero references to `toBalanceProvider`, `getBalanceProvider`, or `balance-providers` remain in the tree. Trigger met: last consumer removed. | Closed: shim and file deleted; new code uses `getAdapter`. |
| D5 | ecdsa 0.19.2 accepted residual risk (PYSEC-2026-1325 / CVE-2024-23342). Accepted under the owner's 2026-11-20 delegation to Orion ("As for Ecdsa that's up to you"); ADR-0008. No separate direct acceptance order is on record. | Ceiling: the acceptance is a delegated decision (owner 2026-11-20), not a direct owner acceptance. Trigger: owner's explicit confirmation, a new signing path, `coincurve` dropped, or `ecdsa` bumped. See `SECURITY-FINDINGS.md`. |

## Guard the bar

A change that lowers the bar is reviewed as a bar change, not as a
code change. Watch the diff for these five cheap roads to green
(enforced by the CI `floor-guard` job, adapted from the
constraint-driven-development skill's floor-guard reference):

1. **The threshold moved.** A budget lowered, a severity dropped, a
   check removed from the fast stage. Compare `CONSTRAINTS.md` against
   its state at the branch point.
2. **A test got easier.** `.skip` added, a test file deleted, assertions
   pulled out of tests that stayed.
3. **A checker got silenced.** A new suppression comment (see the Floor
   list above).
4. **Work is unfinished.** A stub that throws, an empty `catch` turning
   a failure into silence, a `TODO` standing where the implementation
   should be.
5. **An exception appeared.** A new row in the Exceptions table nobody
   discussed.

Tightening the bar should be silent; loosening it should be loud. A
loosening without a tracked exception is a failed check.

The CI job checks roads 2–4 on code files only (`*.ts`, `*.tsx`,
`*.js`, `*.mjs`, `*.py`, and the other compiled-language extensions):
a document describing a suppression — this file names every marker —
is not a suppression.
