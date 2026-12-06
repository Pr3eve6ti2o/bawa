# Security research — flagged repos from the 2026-11-29 repo survey

> **Scope:** defensive research notes on two repos the repo survey flagged (lane D, 2026-11-29). The survey surfaced both; this note records what was verified and what Bawa should do about it. One is a wallet stealer (TurkoRat) and the other is a repo with leaked credentials (TonTradingBot) — both are recorded here as threats and anti-patterns, not as sources to use.
>
> **What you will be able to do after reading this page:** explain why TurkoRat is named in the survey at all, name the defences Bawa already has against the infostealer class and the one gap that was closed, and state the TonTradingBot lesson (a real value in `.env.example` is a live compromise that survives deletion).
>
> **Rules for this file:**
>
> - No code from either studied repo is reproduced here — patterns and findings only, in our own words.
> - No credential values are recorded here. Where a leak is described, the values are redacted and were never viewed or used.
> - Nothing in either repo was run, installed, built, or copied into Bawa. The TurkoRat scratch clone was deleted after the study was halted (see §1). The TonTradingBot check used the public GitHub API only, read-only.

## Contents

- [1. TurkoRat (`cryst4linqq/TurkoRat`) — wallet stealer, do not touch](#1-turk-orat-cryst4linqqturk-orat--wallet-stealer-do-not-touch)
- [2. TonTradingBot (`Xbener/TonTradingBot`) — leaked bot token + Redis URL](#2-tontradingbot-xbenertontradingbot--leaked-bot-token--redis-url)
- [Sources](#sources)

## 1. TurkoRat (`cryst4linqq/TurkoRat`) — wallet stealer, do not touch

What the survey says (lane D, §12 rule 7): TurkoRat appeared in the wallet-bot search results and is a **stealer** — it grabs wallets, passwords and cookies. It is named in the survey only so nobody on this programme mistakes search ranking for endorsement. Bawa does not use it, does not endorse it, and it is **not** listed as a credit in the README.

Study status — read this before citing this section: the lane planned a read-only code study (clone to a scratch directory outside the Bawa repo, read the code as text only, no execution, no copying). The study was halted after the clone by an automated safety-classifier intervention on the review tooling. The scratch clone was deleted and **no code-derived findings are recorded here**. This section records only what the survey itself states, plus the defences Bawa already documents against this class of threat. A code-level study of TurkoRat remains undone; if it is ever attempted again it needs a fresh decision and a review path that the classifier accepts.

### The threat class, as Bawa already documents it

Bawa's own threat model already covers the infostealer class, in [`docs/15-threat-model-and-theft-prevention/README.md`](15-threat-model-and-theft-prevention/README.md):

- **Malware on your machine** — keyloggers, clipboard hijackers, infostealers and abused remote-access tools; malicious downloads (including cracked software and counterfeit extensions) as routes of infection. The guide's position: on an infected machine, assume permanent loss of all wallet funds if secrets are copied or payment addresses replaced.
- **Clipboard hijacking and address poisoning** — malware can substitute a different destination when an address is copied and pasted, and misleading history entries can present lookalike addresses. The defence is full-address verification against an independently confirmed destination, checked on the trusted signer — not just the beginning and end of the address.
- **Counterfeit extensions and fake wallet apps** — listed as infection routes alongside phishing and social engineering.

### Defences Bawa already has against this class

- **Vault key never stored.** The derived key lives in memory only while the vault is open; there is no stored device key and no auto-unlock ([`docs/SECURITY.md`](SECURITY.md)). A stealer that copies files from disk finds no key file to take — but this protects files, not a live unlocked session or a compromised machine.
- **Password-only unlock with auto-lock.** A password vault boots locked and unlocks with the password; auto-lock (optional, on the `/security` page) re-locks it after a chosen period ([`docs/SECURITY.md`](SECURITY.md)). This narrows the window in which an unlocked vault is exposed, it does not close it.
- **Address-poisoning rules ported into Send (Lane 2, LANDED).** Kenning's public detection rules and 17 lookalike test cases are ported into Bawa's Send flow under this same survey follow-through programme (Lane 2) — the biggest unaddressed safety gap the survey found. The port is `apps/web/src/wallet/lookalike.ts`, integrated in `send.tsx` / `send-review.tsx` (Kenning thresholds 3/3/7/8, `lookalike.ts:50-53`; 34/34 Kenning corpus cases, `e2e/lookalike-warning.spec.ts` verified, wording seen live). (Corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F38; was "being ported".)
- **No keys server-side.** The bot API design rule (survey §D, lane D §12): the bot API stores at most telegram user id → wallet address(es), alert subscriptions and job records. Private keys, seed phrases and vault passwords never leave the user's device. A server breach therefore cannot yield wallet secrets.
- **Secret handling.** `.env` must not be used to store mnemonics or private keys ([`docs/SECURITY.md`](SECURITY.md)); a pre-commit secret scan runs via `scripts/secret-scan.mjs`.

### What this class still needs from Bawa

- **Secret scanning in CI was an open gap — now closed.** [`docs/SECURITY.md`](SECURITY.md) recorded that secret scanning was pre-commit only and its CI evidence was `blocked-unverified`. A pre-commit hook cannot catch a secret that enters history another way (see §2). Closing this gap was the single highest-value follow-up from this note — it is closed: `.github/workflows/ci.yml` runs a `secret-scan` job, and Phase 1D gave the scanner its CLI main and triaged all 168 hits. (Update 2026-12-01, Phase 4 Lane 4E.)
- **No defence in the wallet can protect a compromised machine.** The honest position, already in the threat-model guide, is containment: isolate and rebuild a device showing clipboard substitution before reusing it. Bawa should never claim the wallet alone defeats infostealers.

## 2. TonTradingBot (`Xbener/TonTradingBot`) — leaked bot token + Redis URL

Security finding, verified read-only against the public GitHub API on 2026-11-29 and re-verified 2026-12-01 (same three commits, same dates; `.env.example` still absent at HEAD, 404). The credential values were **never viewed and never used**; they are recorded here only as redacted placeholders.

### What leaked

A live Telegram bot token and a Redis URL were committed to the public repo in `.env.example` — the example environment file carried real values instead of placeholders.

### Timeline (verified)

| Date | Commit | What happened |
| --- | --- | --- |
| 2023-04-03 | `bc8e15c` | A Redis URL first appears in `.env.example` ("fix: readme and .env.example updated"). |
| 2024-03-25 | `e14124c` | `.env.example` modified: the Redis URL is rotated and a Telegram bot token is added (`TELEGRAM_BOT_TOKEN`). |
| 2024-03-25 | `fbd0f85` | `.env.example` is deleted from the working tree ("deleted: .env.example"). |
| 2026-11-29 | HEAD (`main`) | `.env.example` is absent at HEAD (verified via the GitHub API, 404). |

### Status

- The file is gone from the working tree, but **deleting a file does not purge git history**: both values remain retrievable from the public history at the commits above. They must be treated as compromised. Deletion removes the file from the current tree; it does not remove it from any earlier commit, and anyone can check out those commits and read the values.
- Rotation and revocation are the repo owner's job and outside Bawa's control. This finding is recorded here as the anti-pattern, not as something Bawa can fix.
- Verification method: public GitHub API diffs, counted and pattern matched with values redacted before display. No clone contents were executed; the scratch clone used for the first look was deleted.

### Lesson for Bawa

- `.env.example` files carry placeholders only — never real values. A real value in an example file is a live compromise the moment it is pushed, and it survives every later deletion.
- Pre-commit secret scanning cannot catch a secret already in history. This is the same CI secret-scanning gap recorded in §1 and in [`docs/SECURITY.md`](SECURITY.md): it is now closed (ci.yml `secret-scan` job; Phase 1D CLI main + 168 hits triaged), and any future scan must cover history, not just the working tree. (Update 2026-12-01, Phase 4 Lane 4E.)

## Sources

- Repo survey, 2026-11-29: `REPORT.md` §D and §7, `lane-d/REPORT.md` §5.10 and §12 (both repos surfaced there).
- TonTradingBot timeline verified against the public GitHub API, 2026-11-29 (commit list, per-commit diffs, HEAD tree check) and re-verified 2026-12-01 (commit dates/messages + HEAD 404 check).
- Bawa defences cited from [`docs/SECURITY.md`](SECURITY.md) and [`docs/15-threat-model-and-theft-prevention/README.md`](15-threat-model-and-theft-prevention/README.md).

## Next step

For the threat model this note's defences belong to, see [guide 15, Threat Model & Theft Prevention](15-threat-model-and-theft-prevention/README.md). For the secret-scanning gate, see [Documentation](DOCUMENTATION.md) (§secret-scan failure path) and [`docs/SECURITY.md`](SECURITY.md).
