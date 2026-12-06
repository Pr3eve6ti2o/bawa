# apps/web — agent notes

Package-local rules for the example web wallet. These rules apply to work
inside `apps/web/` only. Repo-wide rules live in the root `AGENTS.md`;
the documentation system lives in `docs/DOCUMENTATION.md`. When a rule
here and a rule there disagree, the more specific one — this file, for
work in this package — wins, and the conflict should be raised rather
than silently resolved.

## What this package is

`apps/web` is the working example web wallet: a self-custodial,
multi-chain HD wallet that runs in the browser. It supports 87 chains
(see `src/wallet/chains.ts` for the registry), derives addresses from a
BIP-39 seed phrase with Wallet Core 4.9.3, reads balances and history from
public mainnet endpoints, and broadcasts EVM sends on mainnet behind the
user's explicit Send tap. It is also the reference implementation the
guide describes, so its code must stay readable as an example, not just
correct. For the full picture — what works, what is mock, and what is
unavailable — read `README.md` in this directory.

## Gates

Run these on Node 22 only. Version 22.23.4 is the verified version — use
the machine's Node 22 install, not the system default if that is a
different major version. (A known environment deviation: some machines
have Node 24 as the default, and `npm ci` fails on the engine check there.
Use the Node 22 install; do not bypass the engine check with `--force`
except as a recorded, one-off deviation.)

- `npm ci` if `node_modules` is missing. This is a fresh install from the
  lockfile; it installs exactly the pinned versions.
- `npx tsc --noEmit` — 0 errors.
- `npm run lint` — clean.
- `npm run build` — exit 0. The build includes a palette audit that must
  pass: 22 approved hex literals plus 1 functional form in the allow-set.
  A colour outside the allow-set fails the build, by design.
- Full vitest suite: report passed plus skipped. Do not report passed
  alone; the skipped count is part of the result.
- Bundle size: the JavaScript total in `dist/assets` must stay under
  6,000,000 bytes (owner order, 2026-11-26). This is a hard budget, not a
  guideline — a build that exceeds it fails the gate even if everything
  else passes.
- Root `npm test` must pass: 457 checks in total, made of the smoke suite
  (429 checks) plus the register-links suite (28 checks).
- `python tools/check-links.py` must be OK, and
  `node scripts/check-live-claim.mjs` must be OK. The first checks that
  every link the docs and code cite resolves; the second checks that the
  live claims the docs make (bundle hash, chain counts, and similar) still
  match the live site.

## Rules

- **Never sign or broadcast during verification, on any network.** No
  real crypto moves. Mainnet broadcast exists for EVM chains behind the
  user's explicit Send tap (`broadcastSigned`, single-tap flow) — the
  two-step "Sign offline" then "Send now" flow is gone. Nothing
  auto-sends, and signing stays offline. Verification that needs a
  signature uses disposable test mnemonics and offline signing only, and
  never broadcasts.
- **`apps/web/public/llms.txt` and `llms-full.txt` are generated.** They
  are produced by `scripts/generate-llms-txt.mjs` — never hand-edit them.
  A hand edit would be overwritten by the next generation and would drift
  from the source the script reads. The build copies `public/` to
  `dist/`, so the files serve at `/bawa/llms.txt` on the live site.
- **Web doc changes update `apps/web/README.md` in the same change.**
  The change is tagged `docs:affected`, and the guide section the change
  belongs to is updated in the same commit. A code change whose docs
  update lands separately is a change that can be merged with stale docs.
- **Price alerts are the 24th UX-standard point (owner-named).** Price
  alerts V1 is implemented as foreground alerts (survey follow-through,
  2026-11-29): an `/alerts` screen, a Money link in the sidebar, and a
  'Set alert' action on the asset-detail screen. V1 fires only while
  Bawa is open — there is no server and no background push. Do not claim
  background push exists, in code, copy, or docs.

## Where to look next

- `README.md` (this directory) — the web starter guide: setup, what
  works, what is mock, what is unavailable, the file map, and the
  dated evidence blocks.
- `UI-UX-REFERENCE.md` (this directory) — the per-screen specification.
- `src/wallet/README.md` — the wallet core logic directory.
- `src/wallet/adapters/README.md` — the chain adapters.
- `src/engine/confirmation-policy.md` — how Tron and TON transactions
  are confirmed.
- `src/ui/NOTICE.md` — the vendored token-ui provenance.
