# Lane F layout evidence archive — 2026-11-20

Archived working records from the desktop-layout lane (Lane F,
2026-11-20). Moved here from `lane-f/` during the Phase 4 layout-makeover
rename lane; nothing was deleted or rewritten. `RUN-LOG.jsonl` keeps the
old `lane-f/` paths as the historical record of the run.

## The `sol-prompt-*` / `sol-output-*` naming

The six `o*`/`p*` files were renamed to drop the cryptic prefixes:

- `sol-prompt-*.md` (formerly `p01`/`p02`/`p03`) — the brief sent to
  gpt-6.1-sol for that step.
- `sol-output-*.md` (formerly `o01`/`o02`/`o03`) — what Sol returned.

Note the exception: `sol-output-app-layout.md` (formerly `o03`) is not
finished output. Sol asked for the current `AppLayout`/tabs paste instead
of emitting (`failed-no-emit` in `RUN-LOG.jsonl`); the AppLayout was
assembled hands-on from the spec plus the exact current file.

## Other contents

- `DESIGN-SPEC.md` — the desktop layout design spec (the finished spec;
  distinct from `sol-output-design-spec.md`, the Sol output of the same
  step).
- `after-*.png` / `after-*.json`, `baseline-*.png` / `baseline-*.json` —
  before/after screenshots and probe results at 390 px and 1440 px.
- `*.log` — run artefacts, not repo content: numbered build logs
  (`build-2.log` … `build-6.log`), `chrome2.log`, `pinggy.log`,
  `baseline-npm-ci.log`, `baseline-home-390.log`, plus `baseline-build.log`,
  `serve-baseline.log`, `typecheck-*.log`, `vitest-*.log`, `sol-p*.log`.
  Kept on the coordinator decision to archive, not delete.
- `cdp-check.mjs`, `probe-create.mjs`, `serve.mjs` — probe/serve scripts.

## Note (2026-12-02, fix-audit-3 C-M31 + C-M33)

### C-M31 — the "after" probes span three builds, and one probe double-navigated

The `after-*.json` probes were not all taken against one build. The build
identity is recorded only in the resource names inside each JSON (no build
hash, no `--vault` / `--click-more` flags, no run order in the JSONs or in
`RUN-LOG.jsonl`):

| Build (entry JS + CSS) | Probes |
| --- | --- |
| `index-Gh5wZ3zf.js` + `index-BIkPY78m.css` (build 6, per the RUN-LOG `preview-pinggy` entry) | `after-create-1440` |
| `index-Dc8VolR7.js` + `index-oWtvFz6u.css` | `after-create-390`, `after-dash-1440`, `after-home-1440`, `after-home-390-more`, `after-home-390`, `after-track-1440`, `after-track-390`, `after-welcome-390` |
| `index-DXG8KY-L.js` + `index-BIkPY78m.css` | `after-welcome-1440`, `after-welcome-390-more` |

Do not compare request counts or byte totals across probes from different
builds as if they were one run. In particular `after-dash-1440.json`
(38 requests / 27,857 KB, vs ~13–18 requests / ~13,900 KB for the other
probes) is not a slower page: `cdp-check.mjs` navigates once (`:94`),
then with `--vault` seeds the locked-vault fixture in localStorage and
navigates AGAIN (`:100–102`), so the 10.4 MB `wallet-core.wasm` is
fetched twice (`largestRequests` lists it twice at 10,180 KB each).
The double navigation is the cause, not the dashboard.

A fresh single-build re-probe is planned at the fix-audit-3 final tip
(Chrome is available: `~/.cache/ms-playwright/chromium-1255/chrome-linux64/chrome`);
until then the figures above stand with this caveat, not as a single run.

### C-M33 — `after-home-390-more.png` does not show the More menu open

Verified by viewing both captures (2026-12-02): `after-home-390-more.png`
shows a plain dashboard — portfolio card, Send / Receive / Activity,
Assets list, bottom nav with the More button — the menu is NOT open,
despite the filename. The "More-open 390" evidence is
`after-welcome-390-more.png`, which DOES show the menu open with all 10
destinations (Wallets, Transactions, Track a transaction, Import wallet,
Create wallet, Create, Security, Networks, Mnemonic backup, Welcome)
above the bottom bar. The home capture is mislabelled, not missing
evidence: a re-capture of the home screen at 390 px with the menu open
is planned with the C-M31 re-probe above. Until then, cite the welcome
capture for More-open at 390 px, not the home one.
