# Bawa style guide

The Bawa subset of the Google developer documentation style guide,
adapted to en-GB. Added 2026-11-29 by the bughunt fix-phase Lane D
(docs). The Google guide is the source; where it conflicts with the
en-GB owner rule or with this repo's house style, this file wins.
Enforced by Vale (`styles/Bawa/`) and markdownlint
(`.markdownlint.jsonc`) — see `docs/DOCUMENTATION.md` for the checks.

## 1. Language: en-GB first

This is the owner rule and the first divergence from the Google guide
(which is en-US). Use en-GB spellings everywhere in prose, including
headings and table cells:

- organise, organised, customise, customised, behaviour, colour,
  centre, favour, honour, realise, recognise, optimise, minimise,
  standardise, analyse, authorise, initialise, utilise, catalogue,
  grey, travelling, cancelled, modelling, labelled.
- "programme" for a work programme (the fix programme, the providers
  programme); "program" only for a software program, and then only in
  code spans.
- Dates are ISO (`2026-11-29`) or written out (`29 November 2026`);
  never `11/29/2026`. Times carry the zone (`~14:07 IST`).
- "licence" is the noun (MIT licence), "license" the verb.

Vale enforces the spelling list above (`styles/Bawa/EnGB.yml`). Code
spans and code blocks are out of scope, so identifiers are never
flagged.

## 2. Voice

Direct and professional. Say what was done, with counts and commits.
No "Great question!", no "I'd be happy to help!", no warmth that
presumes closeness, no borrowed bluntness. Never re-label the owner's
wording as a typo. When the owner corrects in small points, restate
the points back and work through them one by one.

## 3. Procedures

- Numbered steps, one action per step.
- Each step names the exact command, file or button — no "go to the
  settings" without saying which settings page.
- State the expected result after the step ("exit 0", "BUILD
  SUCCESSFUL", "3,591 passed + 5 skipped"), so the reader knows
  whether it worked.
- If a step needs a decision, say whose decision and what happens
  while it is unmade. Never write a procedure that silently assumes
  an approval.

## 4. Code font

Files, paths, commands, values and identifiers go in backticks:
`apps/web/src/wallet/send.ts`, `npm run build`, `75429bb9`,
`broadcastSigned`. Commit hashes are backticked and short (7 chars)
unless a full SHA is the pin (ANDROID-GUIDE pins are full SHAs).
Do not put prose in code font to emphasise it — use bold for that.

## 5. Word list (wallet terms)

Use the term the app uses, everywhere:

| Use | Not |
| --- | --- |
| recovery phrase | seed phrase (in user-facing copy; "seed" is fine in code, e.g. `seed.enc.json`) |
| watch-only | watch only, watchonly |
| Send (button) | Send now, Send Now, send-now (in prose) |
| mainnet, testnet, devnet | Mainnet, Testnet (lowercase in prose) |
| vault | keystore, wallet file |
| account (a sub-wallet) | wallet (when the screen says Account) |
| chain | network (when the code says chain) |
| 24th UX-standard point | 24th point (unqualified — say what it is: price alerts / notifications) |

## 6. Banned filler

Cut these — they add no information:

- `simply`, `easily`, `obviously`, `easy` (CI-enforced by Vale).
- Avoid as intensifiers, but not CI-enforced (they are legitimate
  elsewhere in this repo): just ("just now", "just-locked"), clearly
  ("clearly marked", "clearly intentional"), very, really.

## 7. Numbers, counts, gates

- A count is stated with its scope and its commit: "vitest 130 files /
  3,591 passed + 5 skipped, 0 failed (98.43 s), at `75429bb9`".
- A gate figure without a commit is a stale figure waiting to happen.
  When the tip moves, the figure moves with it — or gains a dated
  note saying which tip it was measured at.
- Never round a gate figure to make it read better. 4,578,155 is
  4,578,155, not "about 4.6M".

## 8. Links

- Internal links are relative and must resolve (`tools/check-links.py`
  enforces this).
- No bare URLs in prose — linkify them or fence them in code spans.
- A link to a live build (GitHub Pages) is a dated claim: name the
  Pages commit and the entry file, and never state a build hash in
  present tense (`scripts/check-live-claim.mjs` enforces this).

## 9. Headings

- Headings use the file's existing case (Title Case in the guide and
  programme records). Do not re-case a file's headings to match a
  rule the tree does not follow.
- A heading names its subject, not its status: "Send-flow fix", not
  "Send-flow fix (done)". Status goes in the body with a date.
- One H1 per file (markdownlint enforces this outside
  `docs/archive/`).

## 10. What this guide does not do

- It does not replace the evidence vocabulary (`AGENTS.md` §5) or the
  docs-as-code workflow (`docs/DOCUMENTATION.md`).
- It does not govern code comments or UI copy in the app — those
  follow the app's own rules (`apps/web/README.md`, `DESIGN-SYSTEM.md`).
- It is not the Google guide verbatim: en-GB wins wherever the two
  disagree, and the relaxations in `.markdownlint.jsonc` are deliberate.
