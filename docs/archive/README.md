# Archive — frozen 2026-11-20 evidence

This directory holds the frozen evidence captured by the 2026-11-20
programme work (web verification, Lane F layout evidence, lane
evidence, Lane D diagrams, programme reports). **Nothing in here is
live guidance, and nothing in here is edited**: the files are
verbatim-preserved historical snapshots. When a later check finds a
stale claim inside a frozen file, the correction is recorded here —
not by rewriting the frozen file.

## Folders

| Folder | Contents | Index |
| --- | --- | --- |
| `web-verification-2026-11-20/` | Web verification reports (implementation, rebuild evidence, verify-a–f) | `web-verification-2026-11-20/README.md` |
| `lane-f-layout-evidence-2026-11-20/` | Lane F desktop-layout evidence (design spec, run log, screenshots, probe logs) | `lane-f-layout-evidence-2026-11-20/README.md` |
| `lane-evidence-2026-11-20/` | Lane evidence (reports, run logs, probe data) | `lane-evidence-2026-11-20/README.md` |
| `lane-d-diagrams-2026-11-20/` | Lane D diagrams (audit + .mmd sources + SVG renders) | — |
| `programme-reports-2026-11-20/` | Programme final reports (FINAL-REPORT, ORG-FINALISATION) | — |

Plus the top-level archived records: `archival-tags.md`,
`branch-audit.md`, `branch-doc-status.md`, `bawa-env-rename-plan.md`,
`handoff-2026-11-10.md`, `mainnet-gap-assessment.md`,
`multibranch-report.md`. Total: 113 files (`git ls-files docs/archive`,
counted 2026-12-04); every one is indexed in `docs/inventory.md`
(Archive section).

## Held items

The 23 Lane F `.log` files in
`lane-f-layout-evidence-2026-11-20/` are **held**: their state is
noted only, never corrected in place. Two of them disagree with a
sibling file and the disagreement is recorded below (L7, L9) rather
than resolved. `RUN-LOG.jsonl` is not one of the 23 — it is kept as
a timeline source (see L5).

## Corrections (audit-redo L5, recorded 2026-12-02, fix-audit-3 Lane C)

Each entry names the frozen file and line, the stale claim, and the
correction. The frozen files themselves are unchanged.

- **L1 — `web-verification-2026-11-20/verify-f-secrets.md:31` and
  `web-verification-2026-11-20/implementation-report.md:100`:**
  "196 hits in 24 files" is wrong. The hit total 196 sums correctly
  from the per-file table, but the table lists **22 distinct files**
  (counted first-hand: core.ts, vault.test.ts, vault.ts,
  core.test.ts, import-wallet.test.tsx, import-wallet.tsx,
  create-wallet.tsx, wallet-context.tsx, wallet-context.test.tsx,
  create-wallet.test.tsx, wallet-context-balances.test.tsx,
  mnemonic-backup.test.tsx, boundary.ts, boundary.test.ts, app.tsx,
  types.ts, welcome.tsx, security-settings.tsx,
  mnemonic-backup.tsx, wallet-management.tsx, keccak.ts,
  confirmation-policy.ts). Read "196 hits in **22** files".
- **L2 — `web-verification-2026-11-20/verify-f-secrets.md:337–358`:**
  the block headed as the
  `fetch(|axios|WebSocket|sendBeacon|XMLHttpRequest` grep output (with
  `| grep -v test`) actually shows `getBalance` call sites,
  including test files (`btc.test.ts:36,53,60,67`,
  `ton.test.ts:42,54,61`). Presentation error only; the prose claim
  (exactly one fetch site, `apps/web/src/wallet/adapters/types.ts:104`) stands separately.
- **L3 — `web-verification-2026-11-20/implementation-report.md:111–112`:**
  Lane 3 (at `ebb30b2`) records JS 3,770.40 kB; the re-run at the
  same commit records JS 3,772.36 kB. The 1.96 kB difference (0.05%)
  is unexplained — most likely a rebuild nondeterminism (timestamps
  / chunk ordering) at the same commit, not a code change. Neither
  figure is wrong as a record of its own run.
- **L4 — `web-verification-2026-11-20/rebuild-evidence.md:533`:**
  "(yParity = v − 35 − 2·chainId)" is the legacy EIP-155 formula. For
  EIP-1559, `v` is the y-parity bit, 0 or 1. `verify-e-sign.md`
  states the correct form. The probe result itself is unaffected.
- **L5 — `lane-f-layout-evidence-2026-11-20/RUN-LOG.jsonl` (11 rows):**
  five rows (hands-on fixes, gate-4, preview-pinggy) are all stamped
  `2026-11-20T04:03:00+05:30`, before p03 launched at 04:20. Those
  are placeholder timestamps, not the real run times. The file is
  kept as a timeline source; do not treat its timestamps as exact.
- **L6 — `lane-f-layout-evidence-2026-11-20/DESIGN-SPEC.md:112` vs
  `RUN-LOG.jsonl:10` (gate-4):** the spec records dist 32,735,399
  bytes; the gate-4 run-log row records 32,735,413 bytes. The 14-byte
  mismatch is unexplained; the gate-4 figure (32,735,413) is the one
  recorded at the build that ran.
- **L7 — `lane-f-layout-evidence-2026-11-20/baseline-home-1440.log`
  vs `baseline-home-1440.json` (held; state noted only):** the two
  files are 2,900 and 2,902 bytes, same keys, different
  timing/network values (domContentLoaded 87 vs 53, loadEvent 87 vs
  66, first-paint 64 vs 320) — a separate probe run of the same page.
  Undocumented which is canonical; neither is corrected.
- **L8 — `lane-f-layout-evidence-2026-11-20/` duplicates:** four
  `typecheck-*.log` files are byte-identical (md5 `3c9a94…`, 11 bytes
  `TSC_EXIT:0`); `after-dash-1440.png` == `after-home-1440.png`
  (md5 `7aecc5…`); `after-home-390.png` == `after-welcome-390.png`
  == `baseline-home-390.png` (md5 `fc635b…`). The duplication is
  unnoted in the folder; the files are kept as captured (the
  identical screenshots are the same rendered state, not distinct
  evidence).
- **L9 — `lane-f-layout-evidence-2026-11-20/pinggy.log` (held; state
  noted only):** the log holds two tunnel URLs
  (`https://bmyhs-185-209-179-229.free.pinggy.net` and
  `https://majah-185-209-179-229.run.pinggy-free.link`);
  `RUN-LOG.jsonl` names only the majah one. Both tunnels were live
  during the session; the run log's single URL is incomplete, not
  wrong about the tunnel it names.
- **L10 — `lane-f-layout-evidence-2026-11-20/sol-output-design-spec.md:61`
  vs `sol-prompt-sidebar-nav.md:10`:** the design spec says Receive
  → `ArrowDownLeft`; the sidebar-nav prompt says Receive
  (`/receive`) → `ArrowDownToLine`. `sol-output-sidebar-nav.md` is
  correct and the shipped code is correct (the icon comes from the
  sidebar-nav config). The contradiction lives only inside archived
  Sol output.
- **L16 — `programme-reports-2026-11-20/FINAL-REPORT.md:55` vs
  `ORG-FINALISATION.md:22,40,54,73,92`:** FINAL-REPORT says "Lane
  B's baseline was 381/382"; ORG-FINALISATION says "root tests
  380/382" at `e493720` (:22) and "381/382" after the M-31 fix
  (:40/:54/:73/:92). The two wordings disagree because they were
  written at different points: 380/382 was the count at `e493720`,
  381/382 after the M-31 fix. Both are correct as records of their
  own moment; neither is the current count.
- **L18 — `lane-evidence-2026-11-20/report-b.md:40`:** still cites
  `lane/evidence/probe-2026-11-20.jsonl`, the pre-archive path. The
  rename is recorded in `docs/RENAME-MAP.md:55`; live references
  were updated (`registry/profiles.json:628`,
  `ai/profiles/multichain-extended-wallet.md:50` both point at the
  archive path). The archived citation itself is unchanged.
- **L19 — `lane-evidence-2026-11-20/run-log-b.jsonl` (21 rows):**
  calls 6, 9 and 10 are all stamped `02:20:00` (rows 13–21: calls 7,
  7, 8, 8, 9, 9, 10, 10 all `2026-11-20T02:20:00+05:30`).
  Placeholder timestamps, same pattern as L5. Do not treat them as
  exact run times.
- **L20 — backticked path citations:** `tools/check-links.py` now
  checks backticked path citations in live docs, but the frozen
  files in this directory are exempt from that check (their
  citations rot as files move and must not be rewritten). Known-stale
  backticked citations in here: `lane/evidence/probe-2026-11-20.jsonl`
  (`lane-evidence-2026-11-20/report-b.md:40`, see L18 above).
