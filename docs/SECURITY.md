# Security & Threat Model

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

Trusted/offline generation is an operating requirement. A controlling terminal and a public-only hand-off do not themselves establish host trust or network isolation.

## Assets to protect

Highest sensitivity:

1. BIP-39 mnemonic and passphrase;
2. private keys / private extended keys;
3. recovery data key;
4. encrypted recovery artifacts before controlled backup.

Privacy-sensitive:

- account xpub/zpub;
- derived address inventories;
- payment/order associations.

## Threat model

Bawa assumes the online application may be monitored, logged, restarted or compromised. The architecture therefore avoids sending seed material to the watch-only runtime.

Generation requires a controlling terminal. At startup, `generate.js` opens `/dev/tty` and exits with a fatal error and status 1 if no controlling terminal is available. The generator writes the mnemonic and data key only to that terminal's file descriptor, keeping them out of normal stdout/stderr. This reduces accidental logging through stdout/stderr, but terminal output can still be captured or recorded, for example by `script` or through `tmux` capture or logging. Writing to the controlling terminal does not guarantee protection from a compromised OS, debugger, core dump, swap, memory capture or malicious terminal.

## Filesystem rules

`generate.js` sets its secrets directory to mode 0700, and `make_wallet.py` uses mode 0700 for its secrets and backup directories. Recovery output is separate: `decrypt_seed.py` writes the recovered mnemonic to `/dev/tty` by default, to standard output with `--stdout`, or as plaintext to the file specified by `--output`. The `--output` file is written using a mode-0600 temporary file followed by `os.replace` and chmod to 0600. The primary encrypted seed bundle in `generate.js` is written to a mode-0600 temporary file and installed atomically with `fs.renameSync`. Backups made by `generate.js --force` and `make_wallet.py`'s `_copy_0600` are non-atomic copies followed by chmod to 0600. Symlink checks differ by tool. `make_wallet.py` checks the secrets directory, `.env`, backup directory and `_copy_0600` source/destination paths. `decrypt_seed.py` checks the encrypted artefact and `--output` paths. `generate.js` does not check `secretsDir`, `encPath`, `tmpPath` or the `--force` `.bak` path, and `compare.js` does not check `.env` before reading it.

`.env` must not be used to store mnemonics or private keys. `make_wallet.py` writes public xpub values into `.env` using mode 0600. Treat extended public keys as privacy-sensitive.

Recovery encryption uses AES-256-GCM with the additional authenticated data (AAD) string `nova-shop-seed-v1`. This is a legacy Nova Shop identifier used by the current code. `generate.js` and `decrypt_seed.py` use the same AAD bytes, and the recovery bundle records the value in its `aad` field. AAD is authenticated context, not an encryption secret; recovery must use the AAD used for encryption.

## Per-phrase API key (`bwk_`)

The example web wallet issues one API key per seed phrase, for generating payment pages (`/pay`); the full specification is `docs/CREATE-THIS-SPEC.md` §32 and the implementation is `apps/web/src/wallet/api-key.ts`.

- **Derived, never stored.** The key is derived one-way from the BIP-39 seed with HKDF-SHA256, domain-separated per generation (`bawa/api-key/v1`; salt = SHA-256 of the domain, info = `bawa/api-key/v1/generation:<n>`): 32 bytes rendered as 43 base64url characters with the `bwk_` prefix. The HKDF output reveals nothing about the seed, and the key is never the phrase, the xpub, or a substring of either. The only stored record is a per-phrase `{ generation, createdAt }` pair in localStorage (`bawa-api-key:v1`), keyed by the SHA-256 fingerprint of the seed — a hash, not the seed.
- **Rotation revokes.** Regenerating bumps the stored generation, so a new key is derived and the old one stops verifying (constant-time comparison at the stored generation). Verification fails closed: a key for a seed with no stored record does not verify.
- **Display.** The key is shown persistently on the Security page, masked by default (`bwk_` + dots + last 4 characters) with an eye reveal and copy (clipboard auto-clears after 60 seconds). It is never logged, put in a URL, or printed by a test; seed bytes are wiped as soon as derivation returns.
- **Scope.** One key, one job: generating payment pages. There is no server API, so there are no scopes and no rate limit to enforce.

## Dependency and supply chain

- Trust Wallet Core is pinned to an exact tested package version.
- bip_utils is pinned and used only for independent verification.
- Do not treat a version range as a tested dependency graph.
- The tools lockfile is committed and records Core `4.9.3` exactly. A root lockfile is committed too (`package-lock.json`, since the 2026-11-26 lockfile repair); the root `package.json` still has no dependencies. Before a production release, verify and document the lockfiles' clean-install origin and reproducibility.
- The current `ci.yml` runs `npm audit` for the web app (0 vulnerabilities at main `41091d58`, re-verified 2026-12-01, Phase 11; correction 2026-12-02, fix-audit-2 Lane A: at main `0a1963f2` the web audit is 4 high — one `ws` advisory, GHSA-37g9-w4hg-h9qr, via 4 paths — and the `41091d58` lockfile audits 4 high against the live advisory DB today, so the 0 figure does not reproduce now; see `docs/CAPABILITY-MAP.md`) and a `secret-scan` job running the repo's own scanner (`node scripts/secret-scan.mjs`, the same tool the pre-commit hook and the quality-gates `secret-scan` gate run) on every push/PR — added 2026-11-30 (still-open lane, DECISIONS §75 item (10)), verified first-hand on the internal VM: exit 0, no findings on the worktree at token-gaps `177d4b0b` (correction 2026-12-01, Phase 4 Lane 4E: that verification was vacuous — the scanner had no CLI main then, so it exited 0 with no output while failing with 168 hits; the closure stands on the Phase 1D fix, not on the 2026-11-30 run). The pre-commit-only gap is closed; CI secret-scanning evidence is no longer `blocked-unverified`. Gitleaks is deliberately NOT the CI tool: its `generic-api-key` rule fires on the public token-contract addresses in the tests and docs — a one-time gitleaks v8.28.0 history scan run 2026-11-30 (1,501 commits, ~70.89 MB scanned) found 64 findings, all triaged first-hand as false positives on public data (token contract addresses such as the USDC contracts, Solana/TRON/BTC public addresses in tests, docs and the 2026-11-20 derivation-probe fixture, doc "private key:" labels, and three minified historical `assets/boundary-*.js` bundles); a `gitleaks dir` scan of the current tree finds the same 53. No credential value was found or recorded (file + line only, values redacted). Re-run and re-triage the gitleaks history scan by hand before any future gitleaks-in-CI step.
- `ecdsa` 0.19.2 carries PYSEC-2026-1325 / CVE-2024-23342 (Minerva P-256 timing) with no fix version; it is an accepted residual risk, not a silently dropped finding. Reachability was adjudicated first-hand (coincurve backend active at runtime, our tools never sign, P-256 unreached). Full record: `docs/SECURITY-FINDINGS.md` §1 and `docs/SECURITY-AUDIT-TOOLCHAIN.md` §6. See also ADR-0008 (`docs/adr/0008-ecdsa-residual-risk.md`), which records the accepted residual risk and the 2027-05-20 re-review date.
- Prefer signed/tagged releases. No release checksums or provenance are recorded in the repository. Record checksums and provenance where practical.

## Known limitations

JavaScript/WebAssembly memory cannot provide a cryptographic guarantee of perfect zeroization. Encryption at rest protects stored ciphertext but does not eliminate plaintext exposure while a mnemonic is being generated or recovered. (A-7: the `generate.js` mnemonic is held as a JS string and cannot be zeroed; best-effort wiping only. Record only; no code change.)

An external security review is required before treating this as production custody infrastructure.

A vulnerability-disclosure procedure is documented in the Vulnerability disclosure procedure section below. No private email contact is published; publishing one remains an open maintainer action. Do not post exploit details publicly.

The vault unlocks by password only, and the password itself is optional (owner order 2026-11-28, `a606beb`): a password vault boots locked and unlocks with the password; a passwordless vault derives its envelope key from the empty password, so it is effectively unprotected and the UI says so plainly. Auto-lock is an optional setting on the /security page: a toggle plus a duration — Immediately / 1 minute / 5 minutes / 15 minutes / 1 hour / 1 day. When enabled on a password vault, the vault locks after the chosen period and unlocking needs the password; on a passwordless vault auto-lock is inert — there is nothing to lock. Key-storage invariant: the derived key is never stored — no `bawa-vault-key`, no `autoUnlock()`; any legacy entry is deleted on boot, never read (`removeLegacyStoredKey()`, `vault.ts:374`). The derived key lives in memory only while the vault is open. Current implementation (token-gaps `bcf180e`, 2026-11-29; `auto-lock.ts` last changed at `a606beb`, unchanged since — verified first-hand by `git log` (correction 2026-12-01, docs-refresh Lane D; `7efba14` was the 2026-11-29 state)): auto-lock is implemented (`apps/web/src/wallet/auto-lock.ts`, owner order 2026-11-20); the stored-key mechanism the pre-`a606beb` text above described was removed by owner order 2026-11-28 (`a606beb`, DECISIONS §54). The 120-second subprocess timeout in `make_wallet.py` applies to generation, not inactivity; the daemon has no timeout.

The 1,000-digit input cap for `formatFeePreview` is in this tree (`apps/web/src/wallet/money.ts:22`, asserted by the cap tests in `money.test.ts`); the 100-display-decimal cap is in this branch (`money.ts:17`). See `docs/SECURITY-FINDINGS.md` §2–§3.

## Vulnerability disclosure procedure

1. Report security issues privately. Never post exploit details, proof-of-concept code, mnemonics, private keys or recovery material in a public issue, discussion, pull request or chat.
2. Include the affected component and the repository commit where you found the issue; a plain description of the issue; steps to reproduce it; the impact (what an attacker could do and what they could not); and whether the issue is already publicly known.
3. Submit the report privately through GitHub's private vulnerability reporting for the `Pr3eve6ti2o/bawa` repository. If that channel is unavailable, contact the maintainer privately and do not post details publicly.
4. The maintainer confirms receipt, assesses the report, prepares a fix, and coordinates disclosure of the fix.
5. No private email contact is published in this procedure; publishing one remains an open maintainer action. This procedure does not authorise testing against any live service or funded wallet, and it does not change the real-funds gates.
