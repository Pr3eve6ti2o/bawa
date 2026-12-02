# Web verification — frozen 2026-11-20 evidence

This folder holds the web-verification reports captured 2026-11-19/20
(Lane A–C verification of the web wallet: build, derivation,
addresses, balances, signing, secrets). **Nothing in here is live
guidance, and nothing in here is edited**: the files are
verbatim-preserved historical snapshots. When a later check finds a
stale claim inside a frozen file, the correction is recorded in
`docs/archive/README.md` — not by rewriting the frozen file.

## Files

| File | What it is |
| --- | --- |
| `implementation-report.md` | Lane 3 implementation report (build, tests, sizes at `ebb30b2`) |
| `rebuild-evidence.md` | Rebuild evidence (derivation, signing, EIP-1559 probes) |
| `verify-a-build.md` | Verify A: build |
| `verify-b-derive.md` | Verify B: derivation |
| `verify-c-addrs.md` | Verify C: addresses |
| `verify-d-balances.md` | Verify D: balances |
| `verify-e-sign.md` | Verify E: signing |
| `verify-f-secrets.md` | Verify F: secrets (196-hit secret-pattern grep) |

## Known corrections (audit-redo L5, recorded 2026-12-02, fix-audit-3 Lane C)

Full entries live in `docs/archive/README.md` (L1–L4). Summary:

- **L1:** `verify-f-secrets.md:31` and
  `implementation-report.md:100` say "196 hits in 24 files" — the
  per-file table lists **22** distinct files. The 196 total is
  correct; the file count is 22.
- **L2:** `verify-f-secrets.md:337–358` — the block headed as the
  `fetch(`/`axios`/`XMLHttpRequest`/`WebSocket`/`sendBeacon` grep
  output actually shows `getBalance` call sites, including test
  files. Presentation error only; the prose claim (exactly one fetch
  site, `apps/web/src/wallet/adapters/types.ts:104`) stands separately.
- **L3:** `implementation-report.md:111–112` — Lane 3 records JS
  3,770.40 kB; the re-run at the same commit records 3,772.36 kB.
  The 1.96 kB difference (0.05%) is unexplained; neither figure is
  wrong as a record of its own run.
- **L4:** `rebuild-evidence.md:533` — "(yParity = v − 35 −
  2·chainId)" is the legacy EIP-155 formula; for EIP-1559, `v` is
  the y-parity bit, 0 or 1. `verify-e-sign.md` states the correct
  form. The probe result itself is unaffected.
