# Security Policy

Bawa handles wallet recovery material and is security-sensitive software. This file is the short public policy: what the repository protects, which versions receive security fixes, what must never be published, and how to report a vulnerability. The full threat model, trust boundaries, secret-handling rules and known limitations live in [docs/SECURITY.md](docs/SECURITY.md) — read that file before changing anything that touches keys, the vault, derivation or broadcast.

## Contents

- [What this policy covers](#what-this-policy-covers)
- [Supported versions](#supported-versions)
- [Never publish](#never-publish)
- [How to report a vulnerability](#how-to-report-a-vulnerability)
- [What happens after you report](#what-happens-after-you-report)
- [Where the detail lives](#where-the-detail-lives)

## What this policy covers

Bawa is a reference implementation and a builder for self-custodial wallets, not a hosted wallet, custody service or exchange. The sensitive material in scope is anything that could recreate or spend from a wallet: recovery phrases, private keys, extended private keys, vault material and the data that protects them.

The two properties this policy exists to protect are:

- **Recovery material stays local.** A mnemonic, seed, private key or vault key is generated and held on the user's own machine. It is never sent to a server, never written to a log, and never stored in plaintext. The vault is password-protected; the raw derived key is never stored. See [docs/SECURITY.md](docs/SECURITY.md) for the trust boundary that enforces this.
- **Nothing moves without an explicit tap.** Send broadcast is implemented for EVM chains only, behind the user's explicit Send tap, and nothing auto-sends. Swap execution also broadcasts signed STON.fi orders to TON mainnet; the BTC, TRX, TON and SOL Send adapters do not broadcast. No new broadcast path may be built or enabled without the owner's explicit approval. See [CONSTRAINTS.md](CONSTRAINTS.md) for the enforced rule and its single temporary devnet exception.

Auto-lock is implemented (owner order 2026-11-20): an optional setting on the `/security` page, off by default — a toggle plus a duration (Immediately / 1 minute / 5 minutes / 15 minutes / 1 hour / 1 day). When enabled, the vault locks after the chosen period and the raw derived key is NOT stored (`apps/web/src/wallet/auto-lock.ts`); see [docs/SECURITY.md](docs/SECURITY.md). If auto-lock is off, the vault stays open until the user locks it — that is the default, and changing the default is a policy change, not a drive-by edit.

## Supported versions

No versioned releases exist yet. Tags exist in the repository but are save-points, not releases (`save/mobile-2026-11-25`, `save/mobile-2026-11-26`, `save/mobile-loved-2026-11-22`). Security fixes are applied to the maintained branches (`main`; `gh-pages` carries the published live build). Report against the tip of the branch you use, and say which branch and commit you tested — a report that names no commit cannot be reproduced, and an unreproducible report cannot be fixed.

## Never publish

Never publish any of the following, in an issue, a pull request, a screenshot, a support message, a log file or a test fixture:

- mnemonics;
- private keys;
- xprv/zprv or other private extended keys;
- recovery data keys;
- production.env files;
- wallet backup artifacts;
- credentials or API secrets, including bot tokens and database or cache connection strings.

Never run untrusted wallet code — a downloaded wallet, bot or
trading tool from an unknown repository can be a stealer that
reads recovery material from the machine it runs on. Research
on flagged third-party repositories is kept out of this tree
for the same reason it is done at all: names and incident
detail belong in the audit record, not in a public wallet
repository (docs/DECISIONS.md section 180).

The reason is the same for every item: each one recreates access to a wallet or to a service account, and anything published on GitHub is public forever — deleting the post does not delete the copies. Test-only keys are the single exception: fresh, disposable, never funded with real mainnet funds. A fixture that holds real funds, or that reuses a production key, is a live secret, not a test case. See [CONSTRAINTS.md](CONSTRAINTS.md) for the enforced no-secrets floor and [AGENTS.md](AGENTS.md) for the test-key rules.

## How to report a vulnerability

A disclosure procedure is documented in [`docs/SECURITY.md`](docs/SECURITY.md#vulnerability-disclosure-procedure). GitHub private vulnerability reporting is not currently enabled for this repository and no private email contact is published, so there is no private reporting channel yet — enabling one is a pending maintainer action. Do not post exploit details publicly.

To report, until a private channel exists, open a public issue saying only that you have a security report, with no details, so a private route can be arranged; then describe what you found, which branch and commit you tested, and what an attacker would need to exploit it, with reproduction steps where you can and a plain statement of what you could and could not verify. Do not include a mnemonic, private key or other recovery material in any report — a report that contains one has to be handled as a live secret first and a vulnerability second.

## What happens after you report

Reports are triaged in severity order against the maintained
branches. No response-time guarantee is published: a small project
must not promise a security SLA it cannot staff. If a report is
confirmed, the fix and disclosure timing are coordinated with the
reporter where possible. A confirmed issue is fixed on `main` and recorded in [CHANGELOG.md](CHANGELOG.md). A deferral, an accepted residual risk, is recorded with its reason, owner and review date, not silently dropped. If your report turns out to describe intended behaviour, the answer says which documented decision covers it and where that decision lives.

## Where the detail lives

- [docs/SECURITY.md](docs/SECURITY.md) — the full security document: threat model, trust boundaries, secret-handling rules, known limitations, disclosure procedure.
- [docs/INCIDENTS.md](docs/INCIDENTS.md) — the public incident log: disclosure practice, the current record, and the failure classes the wallet is designed against.
- [CONSTRAINTS.md](CONSTRAINTS.md) — the enforced quality contract, including the no-secrets floor and the broadcast rule.
- [AGENTS.md](AGENTS.md) — repository instructions, including the evidence vocabulary for reporting what was and was not verified.
