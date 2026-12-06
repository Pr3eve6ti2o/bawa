# Bawa style guide

> **Scope:** the Bawa subset of the Google developer documentation style guide, adapted to en-GB. Added 2026-11-29 by the bughunt fix-phase Lane D (docs). The Google guide is the source; where it conflicts with the en-GB owner rule or with this repo's house style, this file wins.
>
> **Enforcement.** Enforced by Vale (`styles/Bawa/`) and markdownlint (`.markdownlint.jsonc`) — see [`docs/DOCUMENTATION.md`](DOCUMENTATION.md) for the checks. A rule in this file that no check enforces is still a rule; a check that flags something this file does not cover is a check to read, not a rule to invent.
>
> **What you will be able to do after reading this page:** write a doc that passes Vale and markdownlint, use the right wallet term in the right place, and state a count or a gate figure in the form that stays true when the tip moves.

## Contents

- [1. Language: en-GB first](#1-language-en-gb-first)
- [2. Voice](#2-voice)
- [3. Procedures](#3-procedures)
- [4. Code font](#4-code-font)
- [5. Word list (wallet terms)](#5-word-list-wallet-terms)
- [6. Banned filler](#6-banned-filler)
- [7. Numbers, counts, gates](#7-numbers-counts-gates)
- [8. Links](#8-links)
- [9. Headings](#9-headings)
- [10. What this guide does not do](#10-what-this-guide-does-not-do)

## 1. Language: en-GB first

This is the owner rule and the first divergence from the Google guide (which is en-US). Use en-GB spellings everywhere in prose, including headings and table cells:

- organise, organised, customise, customised, behaviour, colour, centre, favour, honour, realise, recognise, optimise, minimise, standardise, analyse, authorise, initialise, utilise, catalogue, grey, travelling, cancelled, modelling, labelled.
- "programme" for a work programme (the fix programme, the providers programme); "program" only for a software program, and then only in code spans.
- Dates are ISO (`2026-11-29`) or written out (`29 November 2026`); never `11/29/2026`. Times carry the zone (`~14:07 IST`).
- "licence" is the noun (MIT licence), "license" the verb.

Vale enforces the spelling list above (`styles/Bawa/EnGB.yml`). Code spans and code blocks are out of scope, so identifiers are never flagged. The rule covers prose only: a code identifier spelled the American way is not a style violation, and "fixing" it would break the code.

## 2. Voice

Direct and professional. Say what was done, with counts and commits. No "Great question!", no "I'd be happy to help!", no warmth that presumes closeness, no borrowed bluntness. Never re-label the owner's wording as a typo. When the owner corrects in small points, restate the points back and work through them one by one.

The voice rule is about register, not about coldness: a direct sentence with a count and a commit is warmer to a reader than a friendly paragraph with neither, because it respects the reader's time.

## 3. Procedures

- Numbered steps, one action per step.
- Each step names the exact command, file or button — no "go to the settings" without saying which settings page.
- State the expected result after the step ("exit 0", "BUILD SUCCESSFUL", "3,591 passed + 5 skipped"), so the reader knows whether it worked.
- If a step needs a decision, say whose decision and what happens while it is unmade. Never write a procedure that silently assumes an approval.

A procedure that cannot be followed without guessing is not a procedure — it is a hint. The expected-result line is what turns a list of commands into something checkable: without it, the reader discovers the failure three steps later, if at all.

## 4. Code font

Files, paths, commands, values and identifiers go in backticks: `apps/web/src/wallet/send.ts`, `npm run build`, `75429bb9`, `broadcastSigned`. Commit hashes are backticked and short (7 chars) unless a full SHA is the pin (ANDROID-GUIDE pins are full SHAs). Do not put prose in code font to emphasise it — use bold for that.

## 5. Word list (wallet terms)

Use the term the app uses, everywhere. The table is the vocabulary: the left column is the term, the right column is what not to write. A doc that calls the same thing three different names forces the reader to prove they are the same thing.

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
- Avoid as intensifiers, but not CI-enforced (they are legitimate elsewhere in this repo): just ("just now", "just-locked"), clearly ("clearly marked", "clearly intentional"), very, really.

The distinction is deliberate: the first list is banned outright because those words never add information in this repo's docs; the second list is context-dependent ("just now" is a time, "just-locked" is a state), so it is guidance for the writer, not a check.

## 7. Numbers, counts, gates

- A count is stated with its scope and its commit: "vitest 130 files / 3,591 passed + 5 skipped, 0 failed (98.43 s), at `75429bb9`".
- A gate figure without a commit is a stale figure waiting to happen. When the tip moves, the figure moves with it — or gains a dated note saying which tip it was measured at.
- Never round a gate figure to make it read better. 4,578,155 is 4,578,155, not "about 4.6M". Rounding a gate figure destroys the one property that makes it a gate: that the same command on the same commit reproduces the same number.

## 8. Links

- Internal links are relative and must resolve (`tools/check-links.py` enforces this).
- No bare URLs in prose — linkify them or fence them in code spans.
- A link to a live build (GitHub Pages) is a dated claim: name the Pages commit and the entry file, and never state a build hash in present tense (`scripts/check-live-claim.mjs` enforces this). A live build changes on every republish; a hash stated in present tense is wrong the moment the next publish lands.

## 9. Headings

- Headings use the file's existing case (Title Case in the guide and programme records). Do not re-case a file's headings to match a rule the tree does not follow.
- A heading names its subject, not its status: "Send-flow fix", not "Send-flow fix (done)". Status goes in the body with a date.
- One H1 per file (markdownlint enforces this outside `docs/archive/`).

## 10. What this guide does not do

- It does not replace the evidence vocabulary (`AGENTS.md` §5) or the docs-as-code workflow (`docs/DOCUMENTATION.md`).
- It does not govern code comments or UI copy in the app — those follow the app's own rules (`apps/web/README.md`, `DESIGN-SYSTEM.md`).
- It is not the Google guide verbatim: en-GB wins wherever the two disagree, and the relaxations in `.markdownlint.jsonc` are deliberate.

## Next step

For the checks that enforce this guide, see [Documentation](DOCUMENTATION.md). For the evidence vocabulary this guide does not replace, see `AGENTS.md` §5.
