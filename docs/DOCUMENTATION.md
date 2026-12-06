# Bawa documentation system

> **Scope:** how the docs are organised, written and checked. Added 2026-11-29 by the bughunt fix-phase Lane D (docs) — the adoption of the useful parts of the documentation teaching resource (Lane F). What was adopted and what was not, with reasons, is recorded in [`docs/DECISIONS.md`](DECISIONS.md) (dated Lane D (docs) note; the coordinator assigns the section number at merge).
>
> **What you will be able to do after reading this page:** place a new doc in the right Diátaxis quadrant, write it in the repo's voice with the right evidence label, add it to the inventory so CI passes, and fix a failing docs gate from the failure paths in the last section.
>
> **Terms used here.** *Diátaxis* is the documentation framework that organises docs by purpose into four quadrants: tutorials, how-to guides, reference, and explanation. *Drift* is a doc disagreeing with the code it describes. *llms.txt* is the generated agent-readable map of the docs.

## Contents

- [The spine: Diátaxis](#the-spine-diátaxis)
- [Entry points](#entry-points)
- [Context engineering (governing principle)](#context-engineering-governing-principle)
- [Writing rules](#writing-rules)
- [Templates](#templates)
- [Docs-as-code workflow](#docs-as-code-workflow)
- [Checks (all in CI, `.github/workflows/ci.yml`, `docs-checks` job)](#checks-all-in-ci-githubworkflowsciyml-docs-checks-job)
- [Gate failure paths](#gate-failure-paths)

## The spine: Diátaxis

The docs are organised by purpose, after Diátaxis — four quadrants, one question each:

| Quadrant | Answers | Lives in |
| --- | --- | --- |
| Tutorials | How do I learn by doing? | `docs/index.md` — "Tutorials" |
| How-to guides | How do I accomplish this task? | `docs/index.md` — "How-to guides" |
| Reference | What is true? (exact facts) | `docs/index.md` — "Reference" |
| Explanation | Why is it this way? | `docs/index.md` — "Explanation" |

`docs/index.md` is the map: it labels the quadrants and links every doc into one of them. Files are NOT moved into quadrant directories — the map labels the quadrants without a cosmetic re-organisation (see DECISIONS note for why). Moving files would break every link and every lane's mental map for no reader benefit; the quadrant is a label on the map, not a directory.

The canonical spec is `docs/CREATE-THIS-SPEC.md` (§0–§32): every capability as explicit, ordered, machine-readable instructions, each section traced to repo evidence. Decisions are `docs/DECISIONS.md` (dated sections; a new note never claims a section number — the coordinator assigns numbers at merge).

## Entry points

- **Humans:** `docs/index.md` first, then the doc it points at.
- **Agents:** `AGENTS.md` (repo rules) → `apps/web/public/llms.txt` (agent-readable map, generated — never hand-edited) → `docs/index.md` → `docs/CREATE-THIS-SPEC.md`. `CLAUDE.md` is one line: `@AGENTS.md`.
- **Per-package rules:** `apps/web/AGENTS.md`, `apps/android/AGENTS.md`, `registry/AGENTS.md` — short, package-local, plus pointers back here.

The agent entry chain is ordered by shrinking scope: repo rules first, then the generated map, then the human map, then the canonical spec. An agent that starts at the spec without reading `AGENTS.md` first has skipped the rules that govern the work — which is why the chain is stated as an order, not a menu.

## Context engineering (governing principle)

Smallest high-signal set first, detail just-in-time, never the whole corpus up front. An agent reads `AGENTS.md`, the map, then only the doc its task names. A doc that tries to carry everything is a doc nobody reads.

## Writing rules

- **en-GB throughout** (owner rule): organise, customise, behaviour, colour, centre. See [`docs/STYLE-GUIDE.md`](STYLE-GUIDE.md) for the full list.
- **Voice:** direct and professional. No warmth that presumes closeness; no borrowed bluntness.
- **Evidence vocabulary** (`AGENTS.md` §5): `IMPLEMENTED_AND_VERIFIED`, `STARTER_IMPLEMENTED_AND_VERIFIED`, `DOCUMENTED_NOT_TESTED`, `PROPOSED`, `OPEN`, `EXTERNALLY_DEPENDENT`, `UNVERIFIED`. Use the exact label; never soften one into another. A label is a claim about evidence; softening it into a vaguer word destroys the information it carries.
- **Docs are never implementation evidence.** A doc states what was verified, with counts, commands and the commit it was verified at. A claim without a commit and a count is a claim, not evidence.
- **One home per fact** (`docs/inventory.md`): a fact lives in exactly one doc; other docs link to it instead of copying it. Two copies of a fact will disagree eventually, and the disagreement will be discovered by a reader at the worst moment.
- **Dated records are left unchanged.** A dated record (a §21/§22/§24 style correction note, a verification record, a programme bullet) describes the tip it was written at. When it drifts, add a new dated note or correct the live body — never rewrite the record to pretend it was always right.
- **Line citations are only valid at the tip they were traced against.** After any merge that touches the cited files, re-trace before trusting the numbers (`docs/CREATE-THIS-SPEC.md` §25 records the 2026-11-29 re-trace).
- **No filler:** cut `simply`, `easily`, `obviously`, `easy`. ("just" and "clearly" are legitimate in this repo's voice — "just now", "just-locked", "clearly marked" — so they are style-guide advice, not a CI rule.)
- **No unresolved markers:** no `TODO` / `FIXME` / `XXX` in docs. Resolve it or file it as an issue with a link. An unresolved marker in a doc is a task nobody owns, and it stays that way until someone files it.

## Templates

New docs start from `docs/templates/` — one per quadrant. Each template carries an evidence-label line, a "verified at commit" line, a security note where one applies, and a "what this does not do" section. Fill those in; do not delete them. The templates are the mechanism by which the writing rules above get applied to new pages: a new doc that starts from the template cannot forget its evidence label or its scope statement.

## Docs-as-code workflow

1. A feature change lists its affected docs as `docs:affected` in the change description and updates them in the same change. **A feature PR without its doc update does not merge.**
2. A new file under `docs/` must be added to `docs/inventory.md` — CI fails otherwise.
3. Run the docs checks before submitting (see below). CI runs them on every push in the `docs-checks` job.

## Checks (all in CI, `.github/workflows/ci.yml`, `docs-checks` job)

| Check | Command | What it enforces |
| --- | --- | --- |
| Internal links | `python tools/check-links.py` | Every internal link resolves (256 files, checked 2026-12-02 at the fix-audit-3-b tip, fix-audit-3 Lane B; the script reports 257 tracked `*.md` minus the single `docs/README-FULL.md` exclusion). |
| Live-claim pins | `node scripts/check-live-claim.mjs` | No present-tense live-build claim carries a stale build hash. |
| Drift | `docs-checks` drift step | `WALLET_BUILDER.md` capability section is not older than `chains.ts`; every `docs/*.md` is named in `docs/inventory.md`. |
| Markdown style | `npx markdownlint-cli2 "**/*.md"` (config `.markdownlint.jsonc`) — in CI, scoped to the live docs list in the `docs-checks` job (see below) | Headings, lists, code fences, bare URLs. Long lines are allowed (house style); table-pipe spacing, list numbering, bold-as-heading and blank `>` lines are deliberate relaxations — see the config. `CLAUDE.md` is out of scope (one-line include pointer, not a document). MD038 quirk: a bare `$` earlier in a paragraph can false-flag a clean line — fence the amount in backticks. The rest of the tree is grandfathered (3,420 pre-existing issues at 2026-11-29, mostly table/list style in the big guides) and is not linted in CI; a lane that substantially rewrites a grandfathered file adds it to the scope list in `ci.yml`. |
| Prose style | `vale` (config `.vale.ini`, style `styles/Bawa/`, pinned v3.12.0) | en-GB spellings (except the proper nouns `gray-pinee`, Help Center, TON Center), banned filler, no unresolved markers. Rules are `error` level, so Vale fails the job on a violation. `docs/archive/` is excluded (frozen). |
| llms.txt freshness | `node scripts/generate-llms-txt.mjs` + `git diff --exit-code` | The generated `apps/web/public/llms.txt` + `llms-full.txt` match the generator output. |
| Agent-entry files | `docs-checks` named-files step | `AGENTS.md`, `CLAUDE.md`, `apps/web/AGENTS.md`, `apps/android/AGENTS.md`, `registry/AGENTS.md` all exist. |

Run Vale and markdownlint locally before pushing: `vale docs/ README.md AGENTS.md CONTRIBUTING.md` and `npx markdownlint-cli2 "**/*.md"`. Both must be clean — a red docs job is a red build.

## Gate failure paths

Three gates had no documented fix path (completeness audit 2026-12-05, finding #17). The conventions below are traced to the scripts and CI steps themselves; the script is the source of truth where they disagree. If a convention below and a script disagree, trust the script and fix this page.

### check-wallet-cycles layer rules

Command: `node scripts/check-wallet-cycles.mjs` from the repository root (CI `web` job, "Wallet dependency-cycle check"). Exit 0 when the graph is clean; exit 1 listing every violation.

Layers are the first path segment under `apps/web/src`, and what each may import (`scripts/check-wallet-cycles.mjs:1-50`):

| Layer | May import |
| --- | --- |
| `engine` | `engine` |
| `wallet` | `engine`, `wallet`, `ui` |
| `state` | `engine`, `wallet`, `state`, `ui` |
| `screens` | `engine`, `wallet`, `state`, `screens`, `ui` |
| `app` | `engine`, `wallet`, `state`, `screens`, `ui`, `app`, `assets` |
| `ui` | `ui` |
| `assets` | `assets` |
| (root) | anything (`main.tsx` is the composition entry point) |

Files under any other top-level directory have no layer rule and are only checked for cycles. Scope: relative imports only — package imports are outside this check, and asset imports (`.png` / `.css` / `.svg` / …) are not module edges. Test files (`*.test.*`) are skipped: test-only cycles do not ship.

Type-only imports (`import type` / `export type`, or a braced list whose every specifier is `type`-prefixed) are not cycle edges — TypeScript erases them, so they cannot form a runtime module cycle. But the layer check still sees every import, type-only or not: turning an import into `import type` fixes a cycle, never a layer violation.

What a failure looks like:

- `path/to/file.ts:<line>: layer violation: <from> imports <to>` — the import breaks the table above.
- `CYCLE: a -> b -> a` — a runtime import cycle (type-only edges excluded).

How to fix one: remove the import, move the code to a layer the importer may use, or move the imported symbol to a layer the importer may reach. Do not weaken the check to make a change pass.

### secret-scan failure path

Command: `node scripts/secret-scan.mjs` from the repository root (CI `secret-scan` job, every push/PR; the same tool the pre-commit hook runs). Exit 0 prints `secret-scan: OK (no secrets found)`; exit 1 on any hit.

What counts as a hit (`scripts/secret-scan.mjs`, `secretPatterns` — six patterns, indices 0–5): private extended keys (`xprv` / `yprv` / `zprv` / `Yprv` / `Zprv` / `tprv` / `uprv` / `vprv` plus 100 or more Base58 characters); WIF private keys (51 or 52 Base58 characters); seed-material assignment spellings (`mnemonic` / `recovery phrase` / `seed phrase` / `private key` / `passphrase` and aliases, with a literal value); PEM private-key block headers; a 64-or-longer hex value next to a key or seed name; a run of 12 or more consecutive BIP-39 words.

Deliberately not flagged: a bare 64-hex string (hex length alone cannot tell a secret from a hash), bare public addresses and hashes, and generic credential words (`password`, `api_key`, `token`, bare `secret`) — the gate's contract is wallet seed material. Published test vectors are scrubbed before matching. The gate is line-based and literal-based, so multiline values (key on one line, value on the next) and indirect references (`const mnemonic = getMnemonic()`) are not detected.

What a failure looks like: locations only — indented `<file>:<line>` on stderr, never the matching text. An unreadable file fails at `<file>:0`. Scope is the tracked tree; tracked files are always scanned, even under build or dependency trees.

How to clear a failure:

1. If it is real secret material, remove it from the file — never commit it. If it is already committed, purge it from history as well: the scanner sees the working tree only, so history alone does not fail the gate, but the secret is still published.
2. If it is a published test vector or fixture, add an allowlist entry to `secretAllowlist` in `scripts/secret-scan.mjs` — one entry per file + pattern + exact line (`linePrefix` only for dependency-name lines whose version moves) — with a comment recording why the line is not a real secret.
3. There is no CLI flag to suppress a hit; the allowlist is the only escape hatch. Do not reword a secret to dodge the pattern — that hides the secret, it does not remove it.

### Activity-timeline `--check` failure path

Command: `node apps/web/scripts/generate-activity-timeline.mjs --check` from the repository root (CI `web` job, "Activity-timeline drift check (C-H01)"). Exit 1 when `apps/web/src/wallet/activity-timeline-data.ts` drifts from the checkout's git history.

How to fix it: regenerate in the same change — from `apps/web`, run `node scripts/generate-activity-timeline.mjs` (no `--check`), which rewrites the data file from git history, and commit the regenerated file. Never hand-edit the data file. The file is also regenerated as an explicit step of `npm run build` in `apps/web`, so a build produces a fresh file — but the committed file is what `--check` verifies, so regenerate and commit it in the change. Note: `--check` fails, rather than passing vacuously, when `.git` is unavailable.

### Drift marker semantics

The drift step extracts the marker from the FIRST line in `WALLET_BUILDER.md` containing `Generated` (with a trailing space), with a greedy `sed` (`.github/workflows/ci.yml`, `docs-checks` job):

```text
marker=$(grep -F "Generated " WALLET_BUILDER.md | head -1 | sed -n 's/.*from chains.ts at \([0-9a-f]*\).*/\1/p')
```

Because `.*` is greedy, the LAST `from chains.ts at <hex>` on that line is the operative marker. At the 2026-12-05 tip there is exactly one such line (`WALLET_BUILDER.md:140`), and the extraction yields `7741792d` — the newest re-verification on the line.

Rule: when recording a re-verification, append the new `from chains.ts at <hex>` AFTER the newest one on the line — at the end, never before it. A note naming an older commit placed after the newest one silently regresses the marker, and the drift check would then compare against the older commit. Do not add a second `Generated` line: `head -1` takes the first one and ignores the rest.

## Next step

For the writing rules this system enforces, see [style guide](STYLE-GUIDE.md). For the inventory every new doc must join, see `docs/inventory.md` (Lane W1 owns it in this programme — the rule itself is unchanged). For the canonical spec this system organises, see `docs/CREATE-THIS-SPEC.md` (Lane W2 owns it in this programme).
