# Bawa documentation system

How the docs are organised, written and checked. Added 2026-11-29 by the
bughunt fix-phase Lane D (docs) — the adoption of the useful parts of the
documentation teaching resource (Lane F). What was adopted and what was
not, with reasons, is recorded in `docs/DECISIONS.md` (dated Lane D
(docs) note; the coordinator assigns the section number at merge).

## The spine: Diátaxis

The docs are organised by purpose, after Diátaxis — four quadrants,
one question each:

| Quadrant | Answers | Lives in |
| --- | --- | --- |
| Tutorials | How do I learn by doing? | `docs/index.md` — "Tutorials" |
| How-to guides | How do I accomplish this task? | `docs/index.md` — "How-to guides" |
| Reference | What is true? (exact facts) | `docs/index.md` — "Reference" |
| Explanation | Why is it this way? | `docs/index.md` — "Explanation" |

`docs/index.md` is the map: it labels the quadrants and links every doc
into one of them. Files are NOT moved into quadrant directories — the map
labels the quadrants without a cosmetic re-organisation (see DECISIONS
note for why).

The canonical spec is `docs/CREATE-THIS-SPEC.md` (§0–§32): every
capability as explicit, ordered, machine-readable instructions, each
section traced to repo evidence. Decisions are `docs/DECISIONS.md`
(dated sections; a new note never claims a section number — the
coordinator assigns numbers at merge).

## Entry points

- **Humans:** `docs/index.md` first, then the doc it points at.
- **Agents:** `AGENTS.md` (repo rules) → `apps/web/public/llms.txt`
  (agent-readable map, generated — never hand-edited) →
  `docs/index.md` → `docs/CREATE-THIS-SPEC.md`. `CLAUDE.md` is one
  line: `@AGENTS.md`.
- **Per-package rules:** `apps/web/AGENTS.md`, `apps/android/AGENTS.md`,
  `registry/AGENTS.md` — short, package-local, plus pointers back here.

## Context engineering (governing principle)

Smallest high-signal set first, detail just-in-time, never the whole
corpus up front. An agent reads `AGENTS.md`, the map, then only the
doc its task names. A doc that tries to carry everything is a doc
nobody reads.

## Writing rules

- **en-GB throughout** (owner rule): organise, customise, behaviour,
  colour, centre. See `docs/STYLE-GUIDE.md` for the full list.
- **Voice:** direct and professional. No warmth that presumes
  closeness; no borrowed bluntness.
- **Evidence vocabulary** (`AGENTS.md` §5):
  `IMPLEMENTED_AND_VERIFIED`, `STARTER_IMPLEMENTED_AND_VERIFIED`,
  `DOCUMENTED_NOT_TESTED`, `PROPOSED`, `OPEN`,
  `EXTERNALLY_DEPENDENT`, `UNVERIFIED`. Use the exact label; never
  soften one into another.
- **Docs are never implementation evidence.** A doc states what was
  verified, with counts, commands and the commit it was verified at.
  A claim without a commit and a count is a claim, not evidence.
- **One home per fact** (`docs/inventory.md`): a fact lives in exactly
  one doc; other docs link to it instead of copying it.
- **Dated records are left unchanged.** A dated record (a §21/§22/§24
  style correction note, a verification record, a programme bullet)
  describes the tip it was written at. When it drifts, add a new
  dated note or correct the live body — never rewrite the record to
  pretend it was always right.
- **Line citations are only valid at the tip they were traced against.**
  After any merge that touches the cited files, re-trace before
  trusting the numbers (`docs/CREATE-THIS-SPEC.md` §25 records the
  2026-11-29 re-trace).
- **No filler:** cut `simply`, `easily`, `obviously`, `easy`. ("just"
  and "clearly" are legitimate in this repo's voice — "just now",
  "just-locked", "clearly marked" — so they are style-guide advice,
  not a CI rule.)
- **No unresolved markers:** no `TODO` / `FIXME` / `XXX` in docs. Resolve
  it or file it as an issue with a link.

## Templates

New docs start from `docs/templates/` — one per quadrant. Each template
carries an evidence-label line, a "verified at commit" line, a security
note where one applies, and a "what this does not do" section. Fill
those in; do not delete them.

## Docs-as-code workflow

1. A feature change lists its affected docs as `docs:affected` in the
   change description and updates them in the same change. **A feature
   PR without its doc update does not merge.**
2. A new file under `docs/` must be added to `docs/inventory.md` —
   CI fails otherwise.
3. Run the docs checks before submitting (see below). CI runs them on
   every push in the `docs-checks` job.

## Checks (all in CI, `.github/workflows/ci.yml`, `docs-checks` job)

| Check | Command | What it enforces |
| --- | --- | --- |
| Internal links | `python tools/check-links.py` | Every internal link resolves (255 files, checked 2026-12-02 on `main` `0a1963f2`, fix-audit-2 Lane A; the 459 figure it replaced was never the script's file count — the script reports 256 tracked `*.md` minus the single `docs/README-FULL.md` exclusion). |
| Live-claim pins | `node scripts/check-live-claim.mjs` | No present-tense live-build claim carries a stale build hash. |
| Drift | `docs-checks` drift step | `WALLET_BUILDER.md` capability section is not older than `chains.ts`; every `docs/*.md` is named in `docs/inventory.md`. |
| Markdown style | `npx markdownlint-cli2 "**/*.md"` (config `.markdownlint.jsonc`) — in CI, scoped to the live docs list in the `docs-checks` job (see below) | Headings, lists, code fences, bare URLs. Long lines are allowed (house style); table-pipe spacing, list numbering, bold-as-heading and blank `>` lines are deliberate relaxations — see the config. `CLAUDE.md` is out of scope (one-line include pointer, not a document). MD038 quirk: a bare `$` earlier in a paragraph can false-flag a clean line — fence the amount in backticks. The rest of the tree is grandfathered (3,420 pre-existing issues at 2026-11-29, mostly table/list style in the big guides) and is not linted in CI; a lane that substantially rewrites a grandfathered file adds it to the scope list in `ci.yml`. |
| Prose style | `vale` (config `.vale.ini`, style `styles/Bawa/`, pinned v3.12.0) | en-GB spellings (except the proper nouns `gray-pinee`, Help Center, TON Center), banned filler, no unresolved markers. Rules are `error` level, so Vale fails the job on a violation. `docs/archive/` is excluded (frozen). |
| llms.txt freshness | `node scripts/generate-llms-txt.mjs` + `git diff --exit-code` | The generated `apps/web/public/llms.txt` + `llms-full.txt` match the generator output. |
| Agent-entry files | `docs-checks` named-files step | `AGENTS.md`, `CLAUDE.md`, `apps/web/AGENTS.md`, `apps/android/AGENTS.md`, `registry/AGENTS.md` all exist. |

Run Vale and markdownlint locally before pushing: `vale docs/ README.md
AGENTS.md CONTRIBUTING.md` and `npx markdownlint-cli2 "**/*.md"`.
Both must be clean — a red docs job is a red build.
