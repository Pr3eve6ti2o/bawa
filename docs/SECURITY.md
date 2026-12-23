# Security & Threat Model

## What this document is, and what you will be able to do after reading it

This document states Bawa's security posture: the intended deployment
trust boundary, the assets to protect, the threat model, the
self-custody hard rules, the filesystem rules, the per-phrase API key design, the dependency and
supply-chain rules, the known limitations, and the vulnerability
disclosure procedure. After reading it you will be able to explain
what Bawa trusts and what it assumes is hostile, list the assets in
order of sensitivity, state the filesystem and permission rules the
tools follow, explain how the per-phrase API key is derived and
rotated, and report a vulnerability through the right channel without
posting exploit details publicly.

## Intended deployment trust boundary

Bawa's intended deployment trust boundary is:

~~~
trusted/offline generation
        │
        ├── mnemonic / seed / private material
        │
        └── account-level public roots
                    │
                    ▼
             online watch-only
                    │
                    ▼
             RPC / indexer
~~~

Read the diagram top to bottom as a one-way flow. The mnemonic, the
seed and all private material live only in the trusted, offline
generation step, at the top. What crosses the boundary downward is
only account-level public roots — extended public keys and derived
addresses — which the online watch-only side uses to track balances
and history. The online side talks to RPCs and indexers, and it never
receives seed material. That separation is the architecture: the
online application may be monitored, logged, restarted or compromised,
and the design must still hold, because the secrets were never sent to
it in the first place.

Trusted/offline generation is an operating requirement, not a
suggestion. A controlling terminal and a public-only hand-off do not
themselves establish host trust or network isolation. That sentence is
a warning against a common misreading: the fact that generation runs
on a terminal and only hands off public data does not prove the host
is trustworthy or the network is isolated. Host trust and network
isolation have to be established independently — by the operator, on
the machine they control — and this document does not claim they are.

## Assets to protect

Assets are listed in order of sensitivity, because the controls scale
with the sensitivity. The highest-sensitivity assets are the ones
whose loss is total and irreversible; the privacy-sensitive ones are
the ones whose exposure does not spend funds but does reveal what the
user owns and does.

Highest sensitivity:

1. BIP-39 mnemonic and passphrase;
2. private keys / private extended keys;
3. recovery data key;
4. encrypted recovery artifacts before controlled backup.

Privacy-sensitive:

- account xpub/zpub;
- derived address inventories;
- payment/order associations.

A note on the distinction: an *xpub* (extended public key) cannot
spend funds, but it can derive every address in an account — so
whoever holds it can see every payment the account ever receives.
That is why xpubs and zpubs are privacy-sensitive even though they
are not spending authority. Payment/order associations are the link
between a payment and the order it paid for; exposing them reveals
what the user bought, from whom, and when. The encrypted recovery
artifacts are highest-sensitivity *before controlled backup* because
an encrypted bundle that has not yet been backed up under controlled
conditions is a single point of failure: lose it, and the recovery
path is gone; expose it, and the only thing standing between an
attacker and the seed is the encryption password.

## Threat model

Bawa assumes the online application may be monitored, logged, restarted or compromised. The architecture therefore avoids sending seed material to the watch-only runtime. Every design decision in this document follows from that one assumption: if the online side is assumed hostile, then the only safe design is one in which the online side has nothing worth stealing.

Generation requires a controlling terminal. At startup, `generate.js` opens `/dev/tty` and exits with a fatal error and status 1 if no controlling terminal is available. The generator writes the mnemonic and data key only to that terminal's file descriptor, keeping them out of normal stdout/stderr. This reduces accidental logging through stdout/stderr, but terminal output can still be captured or recorded, for example by `script` or through `tmux` capture or logging. Writing to the controlling terminal does not guarantee protection from a compromised OS, debugger, core dump, swap, memory capture or malicious terminal. The `/dev/tty` discipline is a reduction in accidental exposure, not a security boundary: it stops the mnemonic from landing in a log file by default, and it does nothing at all against an attacker who can read the terminal, the process memory, or the swap file. Do not present it as more than that.

## Self-custody hard rules (2026-12-11)

These rules are the properties the whole self-custody claim rests on. They are stated here so a future change cannot silently break one. The behaviour rules that sit on top of them (scam warnings, approvals, recovery drills, fee transparency) are in `docs/CREATE-THIS-SPEC.md` §15.8; the maturity ladder they belong to is §33.

- **Account portability.** Standards-compliant BIP-39 + BIP-32 + BIP-44 derivation, with an exportable seed phrase or private key. Bawa already has this shape (24-word phrase, Trust Wallet Core WASM paths, exportable seed + private key) — the rule exists so a future change cannot silently break it. No non-standard derivation without an owner decision.
- **Account unruggability.** On-device key control only. No external party, developer included, can take over the account without consent: no keys on external servers, no provider-side reconstruction, no unencrypted seed backup on any provider platform, ever. Pre-approved transactions with explicit user-set limits (time / amount / destination-bound) still count as self-sovereign.
- **Key-storage floor.** OS CSPRNG only (Node `crypto.randomBytes`); a standardised-KDF-encrypted vault; no key material generated off-device. Minimal-permissions rule for Android: declare only the permissions the wallet needs, with reasons. The secure-enclave / passkey path is OPTIONAL (see §33.3); the KDF-encrypted vault remains the floor.
- **Privacy hygiene.** Analytics and crash reporting are opt-in only, off by default. Never send connected domains, visited apps or address lists without explicit consent. Never put key material in any outbound payload, including crash reports. Publish the data-collection policy in the repo. The traffic audit in `docs/TESTING.md` is the check that proves this instead of asserting it.
- **Address correlation.** By default, no external entity can link an address to personal information. Unproxied requests inherently reveal IP + address together; proxy or decouple where feasible. Full proxying is OPTIONAL (it needs a relay / proxy; the relay proxy is already an open owner decision).
- **Orderflow.** No pre-inclusion transaction data leaves the wallet by default except to the user's chosen RPC for broadcast. If any swap / bridge path shares transaction data pre-inclusion, disclose it in the UI next to the fees and name the recipient.
- **Funding transparency.** Bawa charges no fees and has no funding or revenue — state that plainly. Any future revenue (for example swap fees) must be disclosed with its proportion.
- **Licence.** MIT (`LICENSE` in the repo root). The licence is stated explicitly so the open-source claim is checkable, not assumed.

## Filesystem rules

The tools enforce filesystem discipline with permissions, atomic
writes, and symlink checks — and the checks differ by tool, which is
recorded here so that a reader does not assume a check exists in a
tool that does not have it.

`generate.js` sets its secrets directory to mode 0700, and `make_wallet.py` uses mode 0700 for its secrets and backup directories. Mode 0700 means only the owning user can read, write or enter the directory; no group or other user has any access. Recovery output is separate: `decrypt_seed.py` writes the recovered mnemonic to `/dev/tty` by default, to standard output with `--stdout`, or as plaintext to the file specified by `--output`. The `--output` file is written using a mode-0600 temporary file followed by `os.replace` and chmod to 0600. Mode 0600 means only the owning user can read or write the file. The primary encrypted seed bundle in `generate.js` is written to a mode-0600 temporary file and installed atomically with `fs.renameSync`. Backups made by `generate.js --force` and `make_wallet.py`'s `_copy_0600` are non-atomic copies followed by chmod to 0600. The atomicity distinction matters: an atomic install (write to a temp file, then rename into place) means a reader never sees a half-written bundle, while a non-atomic copy has a window in which the destination is incomplete — which is why the non-atomic cases are called out here rather than silently assumed safe.

Symlink checks differ by tool. `make_wallet.py` checks the secrets directory, `.env`, backup directory and `_copy_0600` source/destination paths. `decrypt_seed.py` checks the encrypted artefact and `--output` paths. `generate.js` does not check `secretsDir`, `encPath`, `tmpPath` or the `--force` `.bak` path, and `compare.js` does not check `.env` before reading it. A *symlink check* is a test that a path is a real file or directory, not a symbolic link pointing elsewhere: without it, an attacker who can plant a symlink can redirect a write (or a read) to a file they control. The gaps above — `generate.js` and `compare.js` not checking — are recorded as known gaps, not as acceptable states; a reader who assumes every tool checks every path would be wrong.

`.env` must not be used to store mnemonics or private keys. `make_wallet.py` writes public xpub values into `.env` using mode 0600. Treat extended public keys as privacy-sensitive. The `.env` rule is absolute for secrets and permissive only for public values: xpubs may go in `.env` (at mode 0600), and nothing more secret than an xpub ever may.

Recovery encryption uses AES-256-GCM with the additional authenticated data (AAD) string `nova-shop-seed-v1`. This is a legacy Nova Shop identifier used by the current code. `generate.js` and `decrypt_seed.py` use the same AAD bytes, and the recovery bundle records the value in its `aad` field. AAD is authenticated context, not an encryption secret; recovery must use the AAD used for encryption. The legacy name is a historical fact, not a mistake to fix silently: the AAD string is part of the encryption, so changing it would make existing recovery bundles undecryptable. The AAD is not a secret, it is recorded in the bundle itself, but it must match exactly, because AES-GCM authentication covers the AAD as well as the ciphertext.

## Per-phrase API key (`bwk_`)

The example web wallet issues one API key per seed phrase, for generating payment pages (`/pay`); the full specification is `docs/CREATE-THIS-SPEC.md` §32 and the implementation is `apps/web/src/wallet/api-key.ts`. A *per-phrase API key* is a credential derived from the seed phrase that authorises exactly one job, generating payment pages, and nothing else. There is no server API, so the key is verified locally, in the browser, against a stored record.

- **Derived, never stored.** The key is derived one-way from the BIP-39 seed with HKDF-SHA256, domain-separated per generation (`bawa/api-key/v1`; salt = SHA-256 of the domain, info = `bawa/api-key/v1/generation:<n>`): 32 bytes rendered as 43 base64url characters with the `bwk_` prefix. The HKDF output reveals nothing about the seed, and the key is never the phrase, the xpub, or a substring of either. The only stored record is a per-phrase `{ generation, createdAt }` pair in localStorage (`bawa-api-key:v1`), keyed by the SHA-256 fingerprint of the seed — a hash, not the seed. *HKDF* (HMAC-based Key Derivation Function) is the standard way to derive a key from a secret: it is one-way, so the derived key cannot be reversed into the seed, and the domain separation (the `bawa/api-key/v1` label and the per-generation info string) means the same seed derives a different key for a different purpose or generation. The `bwk_` prefix is a human-readable marker, like Stripe's `sk_` — it tells a reader what kind of key this is at a glance.
- **Rotation revokes.** Regenerating bumps the stored generation, so a new key is derived and the old one stops verifying (constant-time comparison at the stored generation). Verification fails closed: a key for a seed with no stored record does not verify. *Fails closed* means the default outcome of an unknown or ambiguous case is refusal, not acceptance. If there is no stored record for a seed, there is no generation to compare against, and the key does not verify — the wallet does not fall back to accepting it.
- **Display.** The key is shown persistently on the Security page, masked by default (`bwk_` + dots + last 4 characters) with an eye reveal and copy (clipboard auto-clears after 60 seconds). It is never logged, put in a URL, or printed by a test; seed bytes are wiped as soon as derivation returns. The 60-second clipboard auto-clear is a small but real control: a copied key that sits in the clipboard indefinitely is a key that any other app can read.
- **Scope.** One key, one job: generating payment pages. There is no server API, so there are no scopes and no rate limit to enforce. The scope statement is deliberately narrow: the key authorises payment-page generation and nothing else, and because verification is local, there is no server-side rate limit to configure or bypass.

## Dependency and supply chain

- Trust Wallet Core is pinned to an exact tested package version.
- bip_utils is pinned and used only for independent verification.
- Do not treat a version range as a tested dependency graph. A range
 (`^4.9.3`, `>=2.12`) is a promise that future versions will work;
 a pin is a statement about the version that was actually tested.
 Only the pin is evidence.
- The tools lockfile is committed and records Core `4.9.3` exactly. A root lockfile is committed too (`package-lock.json`, since the 2026-11-26 lockfile repair); the root `package.json` still has no dependencies. Before a production release, verify and document the lockfiles' clean-install origin and reproducibility. A lockfile whose origin is unknown, one that was hand-edited, or generated on a machine nobody can identify, is not a reproducibility guarantee; the clean-install check (install from the lockfile on a fresh machine and confirm the same tree) is what makes it one.
- The current `ci.yml` runs `npm audit` for the web app (0 vulnerabilities at main `41091d58`, re-verified 2026-12-01, Phase 11; correction 2026-12-02, fix-audit-2 Lane A: at main `0a1963f2` the web audit is 4 high — one `ws` advisory, GHSA-37g9-w4hg-h9qr, via 4 paths — and the `41091d58` lockfile audits 4 high against the live advisory DB today, so the 0 figure does not reproduce now; see `docs/CAPABILITY-MAP.md`) and a `secret-scan` job running the repo's own scanner (`node scripts/secret-scan.mjs`, the same tool the pre-commit hook and the quality-gates `secret-scan` gate run) on every push/PR — added 2026-11-30 (still-open lane, DECISIONS §75 item (10)), verified first-hand on the internal VM: exit 0, no findings on the worktree at token-gaps `177d4b0b` (correction 2026-12-01, Phase 4 Lane 4E: that verification was vacuous — the scanner had no CLI main then, so it exited 0 with no output while failing with 168 hits; the closure stands on the Phase 1D fix, not on the 2026-11-30 run). The pre-commit-only gap is closed; CI secret-scanning evidence is no longer `blocked-unverified`. The correction chain on the secret-scan verification is worth reading carefully, because it is a cautionary tale about exit codes: a tool that exits 0 without doing anything looks exactly like a tool that ran clean. The 2026-11-30 verification was vacuous for exactly that reason — the scanner had no CLI entry point, so it exited 0 having scanned nothing, while the same scanner invoked properly reported 168 hits. The closure now stands on the Phase 1D fix, not on that run. Gitleaks is deliberately NOT the CI tool: its `generic-api-key` rule fires on the public token-contract addresses in the tests and docs — a one-time gitleaks v8.28.0 history scan run 2026-11-30 (1,501 commits, ~70.89 MB scanned) found 64 findings, all triaged first-hand as false positives on public data (token contract addresses such as the USDC contracts, Solana/TRON/BTC public addresses in tests, docs and the 2026-11-20 derivation-probe fixture, doc "private key:" labels, and three minified historical `assets/boundary-*.js` bundles); a `gitleaks dir` scan of the current tree finds the same 53. No credential value was found or recorded (file + line only, values redacted). Re-run and re-triage the gitleaks history scan by hand before any future gitleaks-in-CI step. The gitleaks numbers (64 in history, 53 in the current tree) are false positives on public data, not findings — but they are recorded, with the triage, so that a future auditor does not re-triage them from scratch and does not mistake them for a clean bill of health either. And the `npm audit` correction is the same lesson as in the toolchain document: an audit result is a statement about a lockfile against the advisory database on the day it ran, and the 0 from 2026-12-01 does not reproduce against the live database today.
- `ecdsa` 0.19.2 carries PYSEC-2026-1325 / CVE-2024-23342 (Minerva P-256 timing) with no fix version; it is an accepted residual risk, not a silently dropped finding. Reachability was adjudicated first-hand (coincurve backend active at runtime, our tools never sign, P-256 unreached). Full record: `docs/SECURITY-AUDIT-TOOLCHAIN.md` §6. See also ADR-0008 (`docs/adr/0008-ecdsa-residual-risk.md`), which records the accepted residual risk and the 2027-05-20 re-review date. An *accepted residual risk* is a risk that has been adjudicated, recorded, and accepted by someone authorised to accept it — with a re-review date. It is the opposite of a finding that was dropped silently: the finding, the adjudication, and the expiry are all on record.
- Prefer signed/tagged releases. No release checksums or provenance are recorded in the repository. Record checksums and provenance where practical. This is an open gap, stated as one: the repo does not currently record release checksums or provenance (the signed attestations that a release artifact came from a given source), and it should, where practical.

## Known limitations

JavaScript/WebAssembly memory cannot provide a cryptographic guarantee of perfect zeroization. Encryption at rest protects stored ciphertext but does not eliminate plaintext exposure while a mnemonic is being generated or recovered. (A-7: the `generate.js` mnemonic is held as a JS string and cannot be zeroed; best-effort wiping only. Record only; no code change.) JavaScript strings are immutable, once created, they cannot be overwritten, so "wiping" a mnemonic held as a JS string means dropping every reference and hoping the garbage collector reclaims it. That is best effort, not a guarantee, and it is recorded as a limitation rather than fixed by a code change, because there is no code change that makes an immutable string mutable.

An external security review was run on 2026-11-30 (`docs/DECISIONS.md` §81) — the earlier wording here ("until one happens") was stale and is corrected 2026-12-11. That review does not make this production custody infrastructure: the threat-model gate stays open, no release gate has passed, and nothing in this repo should be read as claiming production-custody readiness. A further independent external review is required before treating this as production custody infrastructure.

A vulnerability-disclosure procedure is documented in the Vulnerability disclosure procedure section below. No private email contact is published; publishing one remains an open maintainer action. Do not post exploit details publicly.

The vault unlocks by password only, and the password itself is optional (owner order 2026-11-28, `a606beb`): a password vault boots locked and unlocks with the password; a passwordless vault derives its envelope key from the empty password, so it is effectively unprotected and the UI says so plainly. Auto-lock is an optional setting on the /security page: a toggle plus a duration — Immediately / 1 minute / 5 minutes / 15 minutes / 1 hour / 1 day. When enabled on a password vault, the vault locks after the chosen period and unlocking needs the password; on a passwordless vault auto-lock is inert — there is nothing to lock. Key-storage invariant: the derived key is never stored — no `bawa-vault-key`, no `autoUnlock()`; any legacy entry is deleted on boot, never read (`removeLegacyStoredKey()`, `vault.ts:374`). The derived key lives in memory only while the vault is open. Current implementation (token-gaps `bcf180e`, 2026-11-29; `auto-lock.ts` last changed at `a606beb`, unchanged since — verified first-hand by `git log` (correction 2026-12-01, docs-refresh Lane D; `7efba14` was the 2026-11-29 state)): auto-lock is implemented (`apps/web/src/wallet/auto-lock.ts`, owner order 2026-11-20); the stored-key mechanism the pre-`a606beb` text above described was removed by owner order 2026-11-28 (`a606beb`, DECISIONS §54). The 120-second subprocess timeout in `make_wallet.py` applies to generation, not inactivity; the daemon has no timeout. The auto-lock paragraph is dense because it records a real change of mechanism: before `a606beb`, the design stored a key for auto-unlock; after it, the derived key is never stored, and auto-lock is a lock timer, not an unlock mechanism. A passwordless vault with auto-lock enabled is a vault that locks and then unlocks without a password — which is to say, auto-lock does nothing there, and the UI says so rather than pretending otherwise.

The 1,000-digit input cap for `formatFeePreview` is in this tree (`apps/web/src/wallet/money.ts:22`, asserted by the cap tests in `money.test.ts`); the 100-display-decimal cap is in this branch (`money.ts:17`). These caps are input-validation limits: a fee preview that accepts an unbounded number of digits is a denial-of-service vector (a huge number can hang the formatter), so the input is capped before it is formatted.

## Vulnerability disclosure procedure

1. Report security issues without posting details publicly (see step 3: no private channel is enabled yet). Never post exploit details, proof-of-concept code, mnemonics, private keys or recovery material in a public issue, discussion, pull request or chat.
2. Include the affected component and the repository commit where you found the issue; a plain description of the issue; steps to reproduce it; the impact (what an attacker could do and what they could not); and whether the issue is already publicly known.
3. GitHub private vulnerability reporting is not currently enabled for the `Pr3eve6ti2o/bawa` repository and no private email contact is published, so there is no private reporting channel yet — enabling one is a pending maintainer action. Until it exists, open a public issue saying only that you have a security report, with no details, so a private route can be arranged. Do not post details publicly.
4. The maintainer confirms receipt, assesses the report, prepares a fix, and coordinates disclosure of the fix.
5. No private email contact is published in this procedure; publishing one remains an open maintainer action. This procedure does not authorise testing against any live service or funded wallet, and it does not change the real-funds gates.

Step 5's last sentence is a boundary, not boilerplate: reporting a
vulnerability does not grant permission to test it against a live
service or a funded wallet, and it does not authorise any real-funds
use. The disclosure procedure and the real-funds gates are separate
controls, and one does not override the other.

## Where to go next

- For the release gates that decide whether a finding blocks a
 release, read `docs/SECURITY-RELEASE-GATES.md`.
- For the audit toolchain that produced the findings, read
 `docs/SECURITY-AUDIT-TOOLCHAIN.md`.
- For the vault design, read `docs/vault-design.md`.
