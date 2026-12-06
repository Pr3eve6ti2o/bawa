# Verify A — build and tests at `fe6fd76`, 2026-11-19: PASS

This file is the Verify A report: the build and test verification for the
web wallet at commit `fe6fd76`, on 2026-11-19. Verify A is the first of
six verifies (A–F) that together prove the wallet works. Its question is
the most basic one: does the code build, typecheck, and pass its tests?
A wallet that does not build cannot be verified further, so Verify A runs
first and its PASS is the precondition for the other five.

## Verdict: PASS

## What was checked

The verification ran on the `panel-rebuild/fix-adapters` work at commit
`fe6fd76`, on 2026-11-19, with Node 22.23.4 via nvm (the repository
enforces Node >= 22 and < 23). Four checks ran, in order:

1. **Typecheck.** `npx tsc --noEmit` in `apps/web`. The typechecker
   checks every TypeScript file without emitting output. Exit 0, zero
   errors. A single type error would have failed the verify, because a
   type error is a bug the compiler found and the lane did not fix.
2. **Tests.** `npx vitest run` in `apps/web`. 281 of 281 tests passed, in
   29 test files. (The count of 29 files is confirmed first-hand from
   `fe6fd76`: `git ls-tree -r --name-only fe6fd76 -- apps/web/src` lists
   29 `*.test.ts` / `*.test.tsx` files — 9 screen tests, 5 engine tests,
   5 adapter tests, 10 wallet/app tests. The "22" that appears in
   `rebuild-evidence.md` §6 item 9 for this same run is corrected in that
   file's amendment, C-M34.)
3. **Build.** `npm run build` in `apps/web`. Exit 0, built in 6.10
   seconds. The JavaScript chunk is 3,595.96 kB. (Correction L3: a second
   figure for a JS chunk, 3,772.36 kB, appears in another note; the
   3,770.40 kB figure is the correct one for the chunk the implementation
   report's run produced. The 3,595.96 kB figure here is this run's
   measured chunk.)
4. **Audit.** `npm audit`. 0 vulnerabilities. The audit checks the
   dependency tree for known vulnerabilities; zero means none were found
   at the run date, not that none will ever be found.

## What the numbers mean

- **281 of 281** is the full suite at this commit: every test the wallet
  had, passing. The count includes the Fix Lane 1 and Fix Lane 2 tests
  (191, then 281 cumulative). A single failure would have failed the
  verify.
- **29 test files** is the count of test files in `apps/web/src` at this
  commit. The breakdown (9 screen, 5 engine, 5 adapter, 10 wallet/app)
  shows the coverage is spread across the wallet, not concentrated in one
  area.
- **6.10 seconds** is the build time on the verification machine. It is
  a measurement, not a budget: the build is fast enough to run on every
  change, which is what matters.
- **3,595.96 kB** is the JavaScript chunk size. It carries a chunk-size
  warning from Vite (the chunk is large because Wallet Core's WASM and
  viem ship in one chunk), which is advisory, not a failure. The bundle
  budget (6,000,000 bytes for the `dist/assets` JavaScript total) is a
  separate gate, measured separately.

## Sol calls: 0

No Sol calls were made for this verify. The checks were run hands-on, and
the numbers above are the recorded outputs of those runs.

## What this verify does not prove

Verify A proves the code builds, typechecks, and passes its tests. It
does not prove the wallet derives correctly (Verify B), produces valid
addresses (Verify C), reads real balances (Verify D), signs correctly
(Verify E), or keeps secrets safe (Verify F). Each of those has its own
report in this folder, and Verify A's PASS is their precondition, not
their proof.

## Where to look next

- `verify-b-derive.md` (this folder) — Verify B.
- `implementation-report.md` (this folder) — the final report, §6 item 1.
- `rebuild-evidence.md` (this folder) — the lane evidence, including
  the C-M34 amendment correcting the file count.
- `README.md` (this folder) — the evidence index and the corrections.
