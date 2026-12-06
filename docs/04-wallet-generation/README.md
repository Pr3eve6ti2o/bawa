
# Wallet generation

## Contents

- [Who this chapter is for](#who-this-chapter-is-for)
- [Terminology](#terminology)
- [1. What generation is](#1-what-generation-is)
- [2. Install pointer](#2-install-pointer)
- [3. Generating the wallet safely](#3-generating-the-wallet-safely)
- [4. What gets written to disk](#4-what-gets-written-to-disk)
- [5. First-run checklist](#5-first-run-checklist)
- [6. One trusted, offline session](#6-one-trusted-offline-session)
- [7. Backup acceptance and failed runs](#7-backup-acceptance-and-failed-runs)
- [8. Launch wallet generation](#8-launch-wallet-generation)
- [9. Generation exports and launch refusals](#9-generation-exports-and-launch-refusals)
- [10. Record recovery data and check generated files](#10-record-recovery-data-and-check-generated-files)
- [11. Backup acceptance and generation failures](#11-backup-acceptance-and-generation-failures)
- [12. Recovery drill and pre-funding gate](#12-recovery-drill-and-pre-funding-gate)
- [13. Sources](#13-sources)
- [14. Wallet templates (Phase 8, 2026-12-01)](#14-wallet-templates-phase-8-2026-12-01)

## Who this chapter is for

This chapter is for the person who generates a Bawa wallet — once, on a trusted offline machine — and needs every step, check, refusal and failure mode stated before the secrets appear on screen. After reading it you will be able to run `make_wallet.py` safely, explain what each of the ten generation steps does, verify what was written to disk (and what was deliberately not written), handle every launch refusal correctly, and prove recovery separately before funding the wallet.

**Prerequisites.** A Unix-like environment with a usable `/dev/tty` is required — there is no PowerShell activation, and generation refuses to proceed without a controlling terminal. You need Node matching the `engines` requirement in `package.json`, npm, Python 3.11+ and a venv. Read [docs/01](../01-fundamentals/README.md) first: generation is the moment the foundations (entropy, mnemonic, seed, derivation paths, empty passphrase) become a real wallet, and this chapter does not re-teach them.

**Scope.** This chapter covers generation only: the ten steps, the surrounding tools, the seed bundle format, the backup acceptance stages, the launch refusals, and the pre-funding gate. It does not cover derivation per chain ([docs/02](../02-chains/README.md)), watch-only operation ([docs/05](../05-watch-only/README.md)), or recovery procedures ([RECOVERY.md](../RECOVERY.md) and [docs/08](../08-security-recovery/README.md)). The recovery drill in §12 has never been executed and remains an open item — the chapter says so plainly rather than implying otherwise. Never generate a wallet in a random online shell or on a CI runner: generation is a one-time trusted operation on an offline or trusted machine.

## Terminology

- **Seed bundle (`seed.enc.json`):** the application-specific encrypted file holding the mnemonic, encrypted with AES-256-GCM under a random 256-bit data key. It is not a universal backup standard.
- **Data key:** the random 256-bit key that encrypts the seed bundle. It is stored separately from the bundle and is not the BIP-39 passphrase.
- **BIP-39 passphrase:** the passphrase mixed into the PBKDF2 salt. Bawa policy is empty (`""`). It is not the vault unlock passphrase and not the data key — three different secrets, three different roles.
- **Public root (xpub/zpub):** the extended public key exported per chain (BTC `zpub`, ETH `xpub`, TRX `xpub`). It is a watch-only capability, never a backup.
- **Controlling terminal (`/dev/tty`):** the terminal the generator displays secrets on. Generation refuses without one, because secrets must never go to stdout, a log or a pipe.
- **Atomic write:** a write that either lands complete or not at all, so a crash cannot leave a half-written seed bundle.
- **Recovery drill:** a restore performed on a clean machine from the backup copy, comparing derived public addresses with the recorded originals. Copy integrity is not a recovery drill.

## 1. What generation is

In this section you will learn what generation does in ten steps, which tool owns each part of the job, and which two policies — empty passphrase, 24-word mnemonic — are fixed and why.

Generation is a one-time trusted operation. When you generate a wallet, Bawa’s `generate.js` performs ten steps:

1. Opens your controlling terminal first.
2. Initialises Trust Wallet Core.
3. Runs deterministic checks before generating a fresh wallet.
4. Creates a 256-bit BIP-39 wallet with an empty BIP-39 passphrase.
5. Exports BTC, ETH and TRON public roots, plus the configured TON address.
6. Performs public derivation and address round trips.
7. Encrypts your mnemonic with AES-256-GCM.
8. Shows your mnemonic and the separate data key only on the terminal.
9. Waits for your confirmations.
10. Writes the seed bundle with restrictive permissions.

The surrounding tools have distinct roles:

- `make_wallet.py` orchestrates filesystem and environment work and protects the public-output boundary.
- `derive.js` performs one-shot watch-only derivation. The xpub goes over stdin, deliberately **not** in argv. Chain and index are arguments; the output is one derived address.
- `derive-daemon.js` provides persistent watch-only derivation using newline-delimited JSON. It loads Wallet Core once and reuses it.
- `compare.js` gives you a diagnostic cross-check of derived addresses against the parent application’s expectations.
- `decrypt_seed.py` is your recovery utility for the application-specific seed bundle.

At `e3b65fb832db287fdc8d54794980dd0b3456cc12`, the npm `test` script targets `test/smoke.test.js`, which is in this tree; the smoke suite is now 429 checks (TESTING.md; re-run 2026-12-03 at the merged fix-audit-3 tip `9a8c5477` on mild-elm — 429 smoke + 28 register-links = 457 total; was 427, re-run 2026-12-02 at `0a1963f2`; was 412, corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1G-F23). (The 28-check figure is the dated 2026-11-08 record.) At the former pin `082f7915` the file was absent and the suite belonged only to an unpushed local repair copy.

Keep the empty BIP-39 passphrase and the 24-word mnemonic: both are fixed policy. A non-empty passphrase or a different word count gives you a different wallet. The confirmations exist because you have no second chance to record the mnemonic.


Next: §2 gives the installation prerequisites and the two pre-generation checks.
## 2. Install pointer

In this section you will learn the installation prerequisites and the two repository checks to run before generating — commit-signature verification and the Wallet Core version check.

Follow the root README Quickstart (§2) as the single canonical installation procedure.

You need:

- A Unix-like environment with a usable /dev/tty is required for wallet generation. There is no PowerShell activation.
- Node matching the `engines` requirement in `package.json`, and npm.
- Python 3.11+ and a venv.
- Disk space.
- An **offline or trusted machine** for actual generation. Never generate a wallet in a random online shell or on a CI runner.

Run the following repository-specific checks from the repository root.

For a signed commit, verify its signature using a maintainer key you already trust:

```sh
git verify-commit HEAD
```

> **Expected result**
>
> Expected result for a signed commit: The commit signature verifies using a maintainer key you already trust. At the pinned head 754721cd, HEAD is unsigned, so `git verify-commit HEAD` fails because there is no commit signature to verify. Printing a key ID alone is not verification.

Check the installed Wallet Core version:

```sh
npm --prefix tools/hdwallet-gen ls @trustwallet/wallet-core
```

> **Expected result**
>
> The dependency listing shows `@trustwallet/wallet-core@4.9.3`.

**Lockfile warning**

> Before calling the repository production-ready, commit the lockfile generated from a clean install.
>
> Version pins are not a lockfile; until a lockfile generated from a clean install is committed, no install reproduces the exact dependency graph that was tested.

**Resolved 2026-11-26 (re-checked 2026-11-28, token-gaps `734cfef`):** the root lockfile now exists (`package-lock.json`, `npm ci` exit 0, 0 vulnerabilities) — see `docs/03` §9. The warning above is retained as the rule that produced it, not as a current blocker.

**Environment note:** A differential-test scratch result passed with Node v24.22.1 and Python 3.12.3. Python met the requirement; Node did not. That pass does **not** validate a supported installation. Repeat the differential check with Node 22.


Next: §3 runs the safe generation command and lists what to record.
## 3. Generating the wallet safely

In this section you will learn the safe generation command, what you should see, and the five things you must record and retain before you confirm anything.

On your offline or trusted Unix-like machine, run this from the repository root:

```sh
python3 tools/make_wallet.py
```

> **Expected result**
>
> With a controlling terminal and successful checks, you see the mnemonic and separate data key only on that terminal. You are asked to confirm your backup before the seed bundle is written atomically with restrictive permissions and public material is saved for runtime.
>
> Without a controlling terminal, generation refuses to proceed. That refusal is a security boundary, not a bug.

See section 6 for the 120-second limit on the entire generator subprocess.

The flow is:

Terminal check → Wallet Core self-checks → 256-bit wallet creation → mnemonic validation → public-root export → public address cross-check → AES-GCM encryption in-process → your backup confirmation → atomic seed bundle write → public material saved for runtime.

**Record and retain all of the following:**

1. Your mnemonic.
2. The BIP-39 passphrase policy: **empty**. Do not confuse the BIP-39 passphrase with a vault unlock passphrase.
3. The exact derivation paths and policies for each chain.
4. Any chain-specific wallet configuration needed for recovery.
5. The seed bundle and its key, stored separately from each other.

An xpub is **not** a wallet backup. It is a watch-only capability.


Next: §4 states exactly what the seed bundle contains.
## 4. What gets written to disk

In this section you will learn exactly what the seed bundle contains, what it does not contain, and why it is application-specific encryption at rest rather than a universal backup standard.

Your encrypted file is an application-specific **seed bundle**. Its conceptual structure is:

```json
{
  "alg": "AES-256-GCM",
  "kdf": "none - random 256-bit data key",
  "nonce_b64": "...",
  "ciphertext_b64": "...",
  "aad": "nova-shop-seed-v1"
}
```

The generated bundle contains alg, kdf, nonce_b64, ciphertext_b64, created, aad and note. The aad value is "nova-shop-seed-v1" and is required by decrypt_seed.py for recovery.

Generation does not write your plaintext mnemonic to disk. Keep the random data-encryption key separately from the seed bundle.

This is application-specific encryption at rest, **not** a universal replacement for a proper wallet backup standard. Recovery interoperability depends on your mnemonic, BIP-39 passphrase policy, derivation paths and chain-specific wallet configuration. Pay particular attention to the wallet configuration you need for TON.

Next: §5 is the ten-item first-run checklist.
## 5. First-run checklist

In this section you will find the ten-item checklist to complete before the first run — trusted machine, verified source, passing tests, recorded mnemonic, independent address verification, and a recovery drill.

- [ ] Use a trusted machine.
- [ ] Verify the source revision.
- [ ] Review the dependency graph.
- [ ] Confirm that deterministic tests pass.
- [ ] Record your mnemonic offline.
- [ ] Record your vault unlock passphrase policy.
- [ ] Record your exact chain and derivation-path policy.
- [ ] Verify addresses independently.
- [ ] Complete a recovery drill on a clean machine.
- [ ] Move only verified public/watch-only material online.


Next: §6 walks the full trusted offline session in six steps.
## 6. One trusted, offline session

In this section you will learn the full session in six steps, including the 120-second limit, the scrollback risk, and the exact modes and contents to inspect after the write.

1. **Prepare the machine.**

   Use your trusted machine offline, with an interactive `/dev/tty` available.

2. **Establish the launch procedure.**

   Follow the launch procedure defined by `make_wallet.py`. It uses Node.js to run `tools/hdwallet-gen/generate.js`.

   If a wallet already exists, the launcher refuses to proceed unless you use `--force` or `--regenerate`. Verify a backup before using either option.

   `tools/make_wallet.py` does not implement `--help`: that argument is ignored and the launcher attempts normal wallet generation. Do not use it merely to inspect usage. The recognised regeneration flags are `--force` and `--regenerate`; the usual existing-wallet refusal still applies.

3. **Start and check the ordering.**

   Start through that launch procedure and check the order:

   Open `/dev/tty` → initialise Core → run deterministic checks → generate a fresh 256-bit BIP-39 wallet with an empty BIP-39 passphrase → produce public exports → run public round trips → encrypt with AES-256-GCM → show the mnemonic plus data key on the terminal only → request your confirmations → atomically write the encrypted seed bundle at `0600`.

   No seed material appears in the generator’s stdout; `make_wallet.py` checks this. Silence is not proof that the checks passed: use the completion check in step 6.

4. **Verify what is exported.**

   Check the BTC, ETH and TRON public roots and the configured TON address. For TON, verify the address; do not expect a fourth public-root export.

   Match the four public environment entries to the generator’s exports:

   | `.env` entry | Export field |
   | --- | --- |
   | `XPUB_BTC` | `btc_zpub` |
   | `XPUB_ETH` | `eth_xpub` |
   | `XPUB_TRX` | `trx_xpub` |
   | `TON_DEPOSIT_ADDRESS` | `ton_address` |

5. **Record recovery data before confirming.**

   Record your mnemonic and the separate data key from `/dev/tty` only. Keep both offline.

   Your BIP-39 passphrase is **EMPTY**. The data key is a separate recovery key, not that passphrase.

   Check your records before answering the confirmation prompts. Re-enter the full mnemonic (all words, in order), then re-enter the data key. If either re-entry does not match, `seed.enc.json` is not written (`generate.js:727` full re-entry confirmation; `:730` data-key re-entry). The 120-second limit applies to the entire generator subprocess, including time spent recording, checking and answering confirmations. If it expires, the generator is killed and generation fails, even if the mnemonic and data key have already been displayed.

   **Scrollback risk (M-10).** The seed phrase and data key appear on the controlling terminal, and the generator clears the screen and scrollback before showing them and again after the bundle is written. Clearing cannot retract what a session recorder already captured: scrollback, tmux logs and `script` recordings keep a copy of both secrets together. Confirm a private, unrecorded session with screen sharing off before the secrets appear, and never run generation in a recorded or shared terminal.

6. **Confirm, then inspect the write.**

   After confirming, check these locations and conditions:

   - **Secrets directory:** the directory set by `BAWA_SECRETS_DIR`, or `secrets/` at the repository root, has mode `0700`. It contains the seed bundle, `seed.enc.json`, at `0600`. Symlinked paths are refused.
   - **Backup directory:** the directory set by `BAWA_BACKUP_DIR`, or `seed-backup/` at the repository root, has mode `0700`. It contains a `0600` copy of `seed.enc.json`, plus `decrypt_seed.py` and `RECOVERY.md`; the latter is copied from `docs/RECOVERY.md` to the backup directory's top level.
   - **Public environment file:** the file set by `BAWA_ENV_FILE`, or the repository-root `.env`, is written atomically with mode 0600. The four public wallet values from step 4 are updated; all other lines from the existing file, or from `.env.example` when the target file does not exist, are preserved.

   For completion, check for the message below **plus** all four public values, the seed bundle’s artefact path with mode `0600` and the backup bundle path:

   > Wallet generation and public configuration update completed.

For recovery, use `tools/decrypt_seed.py` and follow `docs/RECOVERY.md`. Generation checks and backup-copy integrity do **not** prove successful decryption or recovery. Test a restore separately before funding.

> Only verified public material belongs online. Never put mnemonic, private keys, data keys or recovery files in source control, issues, chat, CI logs or test fixtures.


Next: §7 gives the acceptance stages and the failure table.
## 7. Backup acceptance and failed runs

In this section you will learn the acceptance stages in order, what each kind of evidence can and cannot conclude, and what to do for each class of failure.

**Backup acceptance stages (not commands)**

Check the stages in this order:

Open `/dev/tty` → initialise Core → deterministic checks → fresh 256-bit BIP-39 wallet with an empty BIP-39 passphrase → BTC/ETH/TRON public roots plus the configured TON address → public round trips → encrypt with AES-256-GCM → show the mnemonic plus data key on the terminal only → operator confirmations → atomic write of the encrypted seed bundle at `0600`.

TON is an address export, not a fourth public root. Round trips check generation and export; they do **not** test backup restoration.

**Backup checks**

Check the layout defined by `make_wallet.py`: the backup directory has mode `0700` and contains a `0600` copy of the seed bundle, `seed.enc.json`, plus `decrypt_seed.py` and `RECOVERY.md`; the latter is copied from `docs/RECOVERY.md` to the backup directory's top level.

The orchestrator checks that the original seed bundle has mode `0600` and that its bytes match the backup copy.

**What verified can mean here**

| Evidence | What you can conclude |
| --- | --- |
| Deterministic checks plus public round trips | The documented generation and export checks completed. |
| Artefact at `0600` | The documented disk-write condition was met; this is not a restore result. |
| Backup matches the original | You have copy integrity, not proof of successful decryption or recovery. |
| Recovery from the saved copy | A successful, separate restore test with `decrypt_seed.py` establishes recovery from that copy. |

**Failed runs**

If a stage fails, stop before confirming. Keep recovery material offline and do not redirect secrets into logs.

| Failure | What you should do |
| --- | --- |
| Terminal unavailable or your records do not match | Stop before confirming. |
| Deterministic or public check fails | Hold public release and investigate with a maintainer. Treat exact diagnostics and exit codes as unspecified. |
| Write fails, is interrupted, or permissions differ | Keep completion unverified and retain recovery material offline. File presence alone is not recovery proof. |
| Recovery fails or the procedure is unavailable | Keep recovery marked unverified. `make_wallet.py` places `decrypt_seed.py` and `RECOVERY.md` (copied from `docs/RECOVERY.md` to the backup directory's top level) in the backup directory; test a restore separately before funding. |

**After a crash**

Make no assumptions about what remains, clean-up behaviour or the safety of retries or overwrites. Check the implementation or ask a maintainer before retrying or overwriting. Atomic writing does not specify a recovery or rollback procedure.

Next: §8 walks the launch sequence step by step.
## 8. Launch wallet generation

In this section you will learn the launch sequence step by step — terminal check, self-checks, wallet creation, public-material checks, encryption, confirmation, and the two saves in order.

1. **Use an interactive terminal.** From the repository root, run:

   ```sh
   python3 tools/make_wallet.py
   ```

   > **Expected result**
   >
   > The generator checks terminal access first. With a usable terminal, it proceeds to the self-checks; without one, it refuses. That refusal is a security boundary, not something to bypass.

2. **Let the wallet-core self-checks finish.** These include:
   - `coin_tron_195` and `coin_ton_607`;
   - the published BTC fixture `bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd`;
   - the published ETH fixture `0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7`;
   - `zpub`/`xpub` prefix checks and public round-trip checks for BTC, ETH and TRX.

   The published addresses are **test fixtures, not your new wallet’s addresses**.

3. **Let wallet creation and mnemonic validation finish.** Generation uses 256-bit BIP-39 with an empty BIP-39 passphrase. Mnemonic validation must finish before public-root export. Keep your mnemonic private.

4. **Let the public-material checks finish.** The order is public-root export, public-address cross-check, then encryption.

5. **Let in-process encryption finish.** AES-GCM encryption happens within the running process, before backup confirmation. The encrypted seed bundle is written later.

6. **Check your backup, then confirm it.** Your backup of the displayed recovery material must be securely stored and readable before you confirm. The next operation commits the seed bundle to disk.

7. **Let both saves finish.** The atomic seed bundle write comes first, followed by the public runtime material, in that order.


Next: §9 lists the four exports and the three launch refusals.
## 9. Generation exports and launch refusals

In this section you will learn the four exports (BTC, ETH, TRON public roots plus the TON address), the launch guards, and the three refusals — missing terminal, existing wallet, failed guard — with the exact evidence for each.

| Chain | Field | .env name | What it is |
| --- | --- | --- | --- |
| BTC | btc_zpub | XPUB_BTC | Public root |
| ETH | eth_xpub | XPUB_ETH | Public root |
| TRON | trx_xpub | XPUB_TRX | Public root |
| TON | ton_address | TON_DEPOSIT_ADDRESS | Configured TON address |

**Launch guards.** `make_wallet.py` captures only the generator’s public JSON stdout. Seed material in that stream causes a refusal, as does any failed self-check. Before writing public material, it checks that the seed bundle exists with mode exactly `0600`. A failed guard must stop the write. Do not treat a startup message as evidence that these checks passed.

**Missing-terminal refusal.** The disposable check directed `NOVA_SECRETS_DIR`, `BAWA_ENV_FILE` and `BAWA_BACKUP_DIR` into a disposable directory, with stdin from `/dev/null`. It printed these startup lines, quoted verbatim including the legacy wording:

```text
Generating wallet with Trust Wallet Core ...
Seed phrase + data key are displayed only on the controlling terminal.
```

The run then exited with status `1` and:

```text
wallet-core generation failed; stderr suppressed
```

The cause was confirmed: stdin was not a terminal and `/dev/tty` could not be opened. `generate.js` refused at its first step, exactly as intended. Those startup lines did not mean a wallet had been created.

No `seed.enc.json`, `.env` or backup directory was created. Only an empty secrets directory at `0700` remained. The disposable directory was then deleted. **No live wallet was created [in this scratch run].** Live wallet creation has since been performed end to end on the pushed head (2026-11-08, under a real pty; see docs/14-wallet-app-implementation/README.md, “Live validation so far”). (Correction 2026-12-01, Phase 4 Lane 4E: the rewritten root README has 16 ## sections; there is no §18.)

**Existing-wallet refusal.** This protects an existing wallet against replacement; it is not a housekeeping error. Stop and check which wallet location you selected. Do not delete or rename wallet files to make generation run. Keep the existing wallet and its backups intact, and use a separate disposable location for a fresh test.


Next: §10 gives the five checks to run after generation.
## 10. Record recovery data and check generated files

In this section you will learn the five checks to run after generation: recovery record, both confirmations, seed bundle and backup, public environment file, and the completion report.

1. **Make your recovery record before confirming.** Record:
   - your mnemonic;
   - the BIP-39 passphrase policy: **empty**;
   - the exact derivation path and policy for each chain;
   - the chain-specific wallet configuration;
   - the intended location of the `seed.enc.json` seed bundle.

   Your recovery set needs that seed bundle and its separately stored data key. Save the key now. The seed bundle is written only after both terminal confirmations.

2. **Complete both terminal confirmations.** Re-enter the full mnemonic, then re-enter the data key (`generate.js:727`, `:730`). Do not confirm storage until you have stored and checked your recovery material. If either re-entry does not match, no write happens.

3. **Check the seed bundle and backup bundle.** Check that:
   - the secrets directory has mode `0700`;
   - `seed.enc.json` has mode `0600`;
   - the backup directory has mode `0700`;
   - the backup bundle contains a `0600` copy of the seed bundle, plus `decrypt_seed.py` and `RECOVERY.md`; the latter is copied from `docs/RECOVERY.md` to the backup directory's top level.

   Symlinked paths are refused. The seed bundle uses AES-256-GCM, and the generator never writes the plaintext mnemonic to disk. Store the data key separately. Treat this as application-specific encryption at rest, not a universal backup standard.

4. **Check the public environment file.** The `.env` write is atomic, with mode `0600`. Check that XPUB_BTC, XPUB_ETH, XPUB_TRX and TON_DEPOSIT_ADDRESS contain the generated public values. Comments, blank lines and other preserved content may also be present.

   ```dotenv
   XPUB_BTC=<btc-xpub>
   XPUB_ETH=<eth-xpub>
   XPUB_TRX=<trx-xpub>
   TON_DEPOSIT_ADDRESS=<ton-deposit-address>
   ```

   It must contain no mnemonic, private key or data key. An xpub is a watch-only capability, **not a wallet backup**.

5. **Read the completion report and keep recovery material private.** Look for `Wallet generation and public configuration update completed.` together with:
   - the four public values;
   - the seed bundle path with mode `0600`;
   - the backup bundle path.

   Compare the reported paths with your recorded locations. Keep the data key separate from both the seed bundle and the backup bundle. Never put secret recovery material in source control, issues, chat, CI logs or test fixtures.


Next: §11 states the five acceptance rules and the failure classes.
## 11. Backup acceptance and generation failures

In this section you will learn the five rules that decide whether a generated wallet is accepted — and why a matching copy and a passing check are still not proof of recovery.

1. **Record and compare before confirming.** Your recovery records must agree with the terminal display. If the terminal is unavailable or anything differs, stop before confirming. Never redirect secrets into logs. If the 120-second limit expires, the generator is killed and generation fails.

2. **Respect the generation checks.** The deterministic checks and public round trips establish that the documented checks completed, not that recovery works. If a check fails, hold public release and investigate with a maintainer. Exact diagnostics and exit codes for failed checks are not documented.

3. **Check the write, and pause after a crash.** A seed bundle at `0600` meets the disk-write condition; it is not a restore test. After a write failure, interruption or permission mismatch, treat completion as unverified and keep recovery material offline. Check crash, retry and overwrite safety before trying again.

4. **Back up the actual seed bundle.** Use the file actually created, not a guessed filename. Make a protected offline copy and check it against the original. Store the data key separately. A matching copy establishes copy integrity only.

5. **Prove recovery separately.** Only a successful, separate restore test with `decrypt_seed.py`, using the backup copy, proves recovery from that copy. If recovery fails or the procedure is unavailable, keep recovery marked **unverified**.


Next: §12 is the recovery drill and the pre-funding gate — the step that must happen before any funding.
## 12. Recovery drill and pre-funding gate

In this section you will learn the recovery drill that must be run before funding — and the honest status that it has never been executed and remains an open item.

**This drill has NEVER been executed. It remains an open item.** (V1's decrypt round trip on 2026-11-08 is not this drill.) It must also be runnable on a clean install with disposable fixtures drawn only from published test vectors, with expected addresses, a testnet signing check, pass criteria and a sanitised record.

1. **Gather your recovery pack.** You need:
   - the BIP-39 mnemonic, or the `seed.enc.json` seed bundle plus its separate 32-byte data key;
   - the exact BIP-39 passphrase policy, currently **empty**;
   - the chain derivation paths and address policy;
   - the network and chain configuration;
   - the TON wallet configuration, where applicable;
   - the recorded original public addresses for comparison.

   An xpub or zpub cannot recover the wallet.

2. **Recover on a clean, trusted machine.** Keep screen sharing and terminal recording off. From the repository root in an interactive terminal, run the following command and enter the recorded path to your seed bundle:

   ```sh
   printf 'Path to seed.enc.json: ' && IFS= read -r seed_bundle_path && python3 tools/decrypt_seed.py "$seed_bundle_path"
   ```

   > **Expected result**
   >
   > After you enter the file path, `decrypt_seed.py` can take the data key from the `BAWA_DATA_KEY` environment variable instead of prompting for it. Treat `BAWA_DATA_KEY` as secret material: keep it out of the public .env and logged or saved configuration. Prefer the interactive prompt. With a valid seed bundle and matching key, it displays the mnemonic on the controlling terminal by default.

   Use `--stdout` only for an explicit, controlled pipeline. The `--output` option writes an atomic plaintext file at `0600`; keep any such file offline, outside shared folders and the development tree. If you backed up the mnemonic directly, use that offline copy instead.

3. **Restore the original settings.** Verify the mnemonic and BIP-39 passphrase policy against your recovery records. The BIP-39 passphrase is empty: do not add one during the drill or substitute a vault unlock passphrase.

   Apply the recorded derivation paths, address policy, and network and chain configuration. For TON, preserve the original wallet contract and version, derivation convention, workchain, network presentation, wallet ID and subwallet ID.

4. **Compare public outputs.** Derive known public addresses from the restored wallet for each chain. Compare them with your recorded originals using the original address and network presentation. Investigate any mismatch. Do not fund the wallet until the public outputs match.

5. **Verify the retained backup and separate the key.** Restore from **the backup copy you will keep** and repeat the address comparison. A file merely existing is not enough. Keep the data key stored separately, and keep secret material out of online and development channels.

**Pre-funding gate — tick every box before funding:**

- [ ] Restore tested.
- [ ] Public addresses match the recorded originals.
- [ ] Retained backup copy verified by restoring from that copy.
- [ ] Data key stored separately from the seed bundle and backup bundle.
- [ ] No secret material in any online or development channel.


Next: §13 lists the sources for this chapter.
## 13. Sources

In this section you will find the sources for the testnet guides, the Wallet Core HDWallet API, and the derivation and oracle sources the wallet is built from.

- [Wasabi Testnet guide](https://docs.wasabiwallet.io/using-wasabi/Testnet.html).
- [BitPay testnet wallet guide](https://support.bitpay.com/hc/en-us/articles/360015463612-How-to-Create-a-Testnet-Wallet) — returned `403` to an automated check on 8 November 2026; existence confirmed via the Zendesk public API. Keep this dated check note with the link.
- [Trust Wallet Core HDWallet API](https://github.com/trustwallet/wallet-core/blob/master/src/HDWallet.h).
- Derivation and oracle sources the wallet is built from (Lane C, 2026-11-24 — full entries in [docs/11](../11-trust-wallet-and-independent-verification/README.md#derivation-and-oracle-sources-the-wallet-is-built-from)): Trust Wallet Core 4.9.3 WASM (the mnemonic, derivation and signing engine); `tools/hdwallet-gen` (the repo's offline generation and watch-only derivation tools on Core 4.9.3); bip_utils 2.12.3 (independent verification only, `requirements.txt`); @scure/bip39 2.4.0 (validation and test vectors only); bip39 3.1.2 (devDependency test oracle only).


Next: §14 covers the Phase 8 wallet templates.
## 14. Wallet templates (Phase 8, 2026-12-01)

In this section you will learn what the four wallet templates are, how the generator builds one, what `allowedChains` actually restricts, and how to verify a generated template.

A template is a build-time configuration of the web wallet: which chains
a fresh vault enables by default (`chains`), which chains the build may
show or use at all (`allowedChains`), and which features exist at all.
The four templates are registry profiles (`registry/profiles.json`) and
are generated by the existing generator — they are not hand-placed copies.

| Template | Profile | Chains | Allowed chains | Features off |
| --- | --- | --- | --- | --- |
| Minimal starter (T1) | `web-minimal-starter` | Ethereum only | Ethereum only | Swap, Price alerts, Address book, Wallets |
| Multi-chain portfolio (T2) | `web-multichain-portfolio` | 22 curated | 22 curated | Swap, Price alerts, Address book, Wallets |
| Merchant / receive-only (T3) | `web-merchant-receive` | 22 curated | 22 curated | Send, Swap, Price alerts, Address book, Wallets |
| Power user (T4) | `web-power-user` | All 87 | All 87 | None |

The T1–T4 tags are the template labels used in the guide (§1); the definitions are the nested `template` objects in `registry/profiles.json` (T1 :747, T2 :876, T3 :999, T4 :1194).

Generate one with:

```sh
node scripts/generate-project.mjs web-minimal-starter
```

The generator copies `apps/web`, then writes the profile's `template`
object into the generated copy as `template.json` (replacing the
starter default, which is the full wallet). The app reads that file at
build time (`apps/web/src/wallet/template.ts`): a fresh vault enables
the template chains by default, and each switched-off feature is hidden
from the sidebar, the mobile bottom nav and the dashboard, with its
route rendering the template notice instead of the screen. A stored
enabled-chains list still wins over the template default.

`allowedChains` is what makes the narrowing real rather than a default
(Phase 8C): the receive/send chain pickers, the Add Token and
watch-only chain lists, the Networks toggles and the enabled-chains
state are all restricted to it — a minimal-starter build offers
Ethereum and nothing else anywhere, and a vault imported from a wider
build is clamped to it. The full wallet declares `allowedChains: "all"`,
so its pickers still offer all 87 chains exactly as before. A template
never changes derivation, signing or broadcast policy.

Verify a generated template the same way as the starter: `npm ci`,
`npm run build` (exit 0), then the flows in a real browser with a
disposable vault — create/import, balance load, receive QR renders,
send flow reaches review without a broadcast (except the merchant
template, where `/send` renders the template notice), swap reaches a
quote (power user only). The one-prompt flow routes template requests
too: `node scripts/build-wallet.mjs "Create a minimal web wallet"`.
