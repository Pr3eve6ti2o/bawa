# Vault design

## What this document is, and what you will be able to do after reading it

This document states the design of Bawa's web wallet vault: the
envelope format, the threat boundary, the plaintext lifetime, the
backup and migration rules, the key-derivation-function (KDF)
evaluation, and the error codes. After reading it you will be able to
explain how the vault encrypts the mnemonic, what it does and does not
protect against, how long plaintext secrets live in memory, how the
backup works and when it is safe to restore from it, how envelope
versions migrate, what each error code means, and why the KDF is
PBKDF2-600,000 rather than scrypt or Argon2.

The code is `apps/web/src/wallet/vault.ts` and its tests are
`apps/web/src/wallet/vault.test.ts`. This document is the home for
vault facts; if a fact here and the code disagree, the code is the
authority and this document needs a correction, not the other way
round.

## The vault in one paragraph

Bawa's web wallet keeps one password-protected encrypted vault in the
browser. A *vault* here is a single encrypted envelope stored in
`localStorage` under the key `bawa-vault`: it holds the wallet's
mnemonic (the 24 words that are the root of every key the wallet
derives) encrypted under a key derived from the user's password. The
vault is locked by default; unlocking it decrypts the mnemonic into
memory for as long as the wallet needs it, and locking it drops every
reference. There is no password recovery: if the password is forgotten,
the only way back is to restore from the 24 words.

## Envelope

The vault is one JSON envelope in `localStorage` under the key
`bawa-vault`:

```json
{
  "version": 1,
  "kdf": { "name": "PBKDF2", "hash": "SHA-256", "iterations": 600000, "saltB64": "..." },
  "ivB64": "...",
  "ciphertextB64": "...",
  "profileIds": ["bawa-evm-bip44-v1", "bawa-btc-bip84-v1"],
  "provenance": { "source": "created", "isTesting": false }
}
```

Each field has a job, and the envelope holds nothing else:

- `version` is the envelope format version (currently 1). It is what
  the migration dispatcher reads — see "Migration" below.
- `kdf` records the key-derivation parameters that were used to derive
  the encryption key from the password: the algorithm name (PBKDF2),
  the hash (SHA-256), the iteration count (600,000), and the salt
  (base64, random 16 bytes per envelope). The iteration count is
  stored in the envelope so an unlock honours the count the vault was
  created with, rather than assuming the current default — a vault
  created with a different count still unlocks correctly.
- `ivB64` is the initialisation vector (base64, random 12 bytes per
  envelope). The IV is what makes the same plaintext encrypt to
  different ciphertext each time; it is public and is stored alongside
  the ciphertext.
- `ciphertextB64` is the encrypted mnemonic (base64).
- `profileIds` lists the recovery profiles the vault covers (the
  derivation-path profiles, such as `bawa-evm-bip44-v1` for Ethereum
  and `bawa-btc-bip84-v1` for Bitcoin). These are needed at restore
  time so the wallet knows which derivation paths to use; they are
  recovery metadata, not secrets.
- `provenance` records where the vault's key came from. `source` is
  `'created'` (generated in this app), `'imported'` (restored from
  words), `'test'` (a test-only identity), or `'unknown'` (an envelope
  written before provenance existed). `isTesting` marks a test-only
  identity.

Two facts about the envelope matter most, and both are deliberate:

- **Encryption is AES-GCM-256 with a random 12-byte IV per envelope.**
  AES-GCM is an *authenticated* encryption mode: it does not just
  encrypt, it also produces an authentication tag that proves the
  ciphertext has not been tampered with. A wrong password and a
  tampered ciphertext are indistinguishable by design, and both fail
  with one fixed message. There is no oracle that tells an attacker
  which one happened — and that matters, because an oracle that
  distinguished "wrong password" from "tampered ciphertext" would leak
  information an attacker could use to test password guesses.
- **The envelope holds only version, KDF parameters, salt, IV,
  ciphertext, recovery `profileIds`, and provenance metadata — never a
  mnemonic, seed, key, or password.** If you read the raw
  `localStorage` value, you will find nothing that can spend funds.
  That is the whole point of the envelope: the secret is inside the
  ciphertext, and the ciphertext is useless without the password.

The KDF is PBKDF2-SHA-256 with 600,000 iterations and a random 16-byte
salt per envelope. A *KDF* (key derivation function) is the function
that turns a human password into a cryptographic key; the iteration
count is how many times it hashes, which is what makes brute-forcing
the password expensive. The salt is random per envelope so that two
vaults with the same password still derive different keys. See "KDF
evaluation" below for why PBKDF2-600,000 was chosen over scrypt and
Argon2.

One caution about `provenance.isTesting`: the flag alone is **not**
enforcement. Nothing in the vault blocks a test-marked account from
signing. The send boundary enforces that; see `docs/custody.md`. Do
not rely on the vault flag to prevent a test identity from signing —
rely on the send boundary, which is where that check actually lives.

## Threat boundary

A threat boundary is a statement of what a mechanism protects against
and what it does not. The vault's boundary is:

- **It protects** the mnemonic at rest in this browser against anyone
  who can read `localStorage` but does not know the password. That is
  the realistic attacker for a browser vault: someone (or some other
  origin's code, or a stolen profile) who can read the stored data but
  cannot run code in the wallet's page.
- **It does not protect** against code running in the page (a
  compromised script or extension with page access can read the
  mnemonic while the vault is unlocked), against a compromised device,
  or against the user giving the password or the words away. No
  browser-side encryption can protect against code that runs inside
  the page while the vault is unlocked — that code can simply read the
  decrypted mnemonic from memory. If you need protection against
  those attackers, you need a different mechanism (a hardware wallet,
  a separate device), not a stronger vault password.
- **The password, when one was set, is the only secret that unlocks
  the vault** — the password is optional (owner order 2026-11-28); a
  passwordless vault has no password to require or forget. There is
  no password recovery: a forgotten password means the vault can only
  be replaced by restoring from the 24 words. (Corrected by
  fix-audit-3 Lane F, 2026-12-02, audit-redo finding 1F-F17.) That
  means the 24 words are the ultimate recovery path, and losing both
  the password and the words loses the wallet permanently.
- **The backup (below) is a second copy of the same encrypted envelope
  in the same browser's `localStorage`.** It protects against a
  damaged primary envelope, not against whole-profile loss, device
  loss, or theft of the browser profile. A backup in the same browser
  cannot help if the browser profile itself is gone — for that, the
  user needs the 24 words written down somewhere safe.

## Plaintext lifetime

The decrypted mnemonic lives only transiently in the vault module's
closure while the vault is unlocked. It is never held in React state,
component refs, `localStorage`, or logs. `lock()` drops every
reference to the key and the mnemonic. JavaScript strings are
immutable, so "zeroing" means dropping every reference, not
overwriting bytes; no copy is retained anywhere after `lock()`. That
distinction matters: in a language with mutable byte buffers you
could overwrite the secret in place, but in JavaScript a string, once
created, cannot be changed — the only way to make it unreachable is
to drop every reference to it and let the garbage collector reclaim
it. The vault's discipline is therefore about references, not about
overwriting: never store the mnemonic where a reference can survive
`lock()`.

(An earlier draft of this document cited a single-use secret-handoff
module at `apps/web/src/wallet/secret-handoff.ts`; no such file exists
at token-gaps `ceade79` — the module is gone, so the sentence about it
was removed 2026-11-28.)

## Backup and restore

- The backup key is `bawa-vault-backup` and holds a verbatim copy of
  the primary envelope string — the same encrypted envelope, never
  plaintext. The backup is a copy of the *ciphertext*, so it is no
  more useful to an attacker than the primary: it still needs the
  password.
- `createVault` and `changePassword` refresh the backup after the
  primary write succeeds, so the backup always matches the current
  primary. The order matters: the backup is refreshed *after* the
  primary write succeeds, so a failed primary write never leaves a
  backup that claims to be current when it is not.
- `restoreVaultFromBackup(password)` first proves the backup decrypts
  with the given password without touching the primary or changing
  locked state. Only on success does it overwrite the primary envelope
  with the backup and unlock. A wrong password, a missing backup, or a
  corrupt backup leaves the primary exactly as it was. That
  verify-before-overwrite order is what makes restore safe to attempt:
  a failed restore cannot damage a working primary.
- Restoring from backup does not change the password: the backup was
  encrypted under the same password as the primary it copies. If the
  user changed their password after the backup was written, the backup
  is refreshed by `changePassword` (above), so the two stay in sync.

## Migration

`VAULT_VERSION` is 1. `migrateEnvelope` is the dispatcher every read
goes through — every time the app reads the vault, it passes through
this function, so no read can accidentally skip the version check:

- Version 1 passes through after the existing shape checks.
- Any other version number fails loudly with error code 1006
  (`UNKNOWN_VERSION`, "Vault version is not supported."). It is never
  silently treated as version 1, and never coerced. A future envelope
  format might be incompatible in ways a silent fallback would hide,
  so the failure is loud and explicit.
- A malformed envelope fails with code 1002 (`CORRUPTED`).
- A future version adds one migrator function to `VAULT_MIGRATORS`,
  keyed by version number. Version 1 needs no migrator. The design is
  deliberately boring: one function per version, keyed by the version
  number, so adding a format version is a small, reviewable change.

## Errors

Vault failures are `VaultError` (an `Error` with a numeric `code`).
Message text is kept separate from codes; the messages below are the
current text, not part of the code contract. Code that catches vault
errors should switch on `code`, not on the message string, because the
message text may change while the code stays stable.

| Code | Name | Meaning | What the user sees / what to do |
|---|---|---|---|
| 1001 | `WRONG_PASSWORD` | Incorrect password. (Also the message for a tampered ciphertext — see above.) | One fixed message; the user retries the password or restores from the 24 words. |
| 1002 | `CORRUPTED` | Vault is corrupted. | The envelope does not parse or fails shape checks; restore from backup or from the 24 words. |
| 1003 | `NOT_FOUND` | No vault exists. | There is nothing to unlock; the user creates or imports a wallet. |
| 1004 | `LOCKED` | Vault is locked. | Unlock first; the operation requires the decrypted mnemonic. |
| 1005 | `EXISTS` | A vault already exists. | Creation was attempted when a vault is already present; unlock or delete first. |
| 1006 | `UNKNOWN_VERSION` | Vault version is not supported. | The envelope is a newer (or unknown) format; do not coerce it — this needs a code update. |
| 1007 | `BACKUP_MISSING` | No vault backup exists. | There is no backup to restore from; restore from the 24 words instead. |
| 1008 | `BACKUP_CORRUPTED` | Vault backup is corrupted. | The backup does not parse or decrypt; the primary is untouched — restore from the 24 words. |

These codes are the vault's contract, defined in the shared error
catalogue (`apps/web/src/wallet/errors.ts`): codes 1001–1005 match the
catalogue exactly as P1 defined it, and 1006–1008 — proposed additions
when this document was written — have since been adopted by the
catalogue, so the vault imports all eight codes from it instead of
defining them locally. The empty-mnemonic and empty-password failures
keep their existing plain `Error` messages (`'Mnemonic must not be
empty.'`, `'Password must not be empty.'`): the catalogue has no
distinct code for them, and changing their messages would break
existing callers for no diagnostic gain.

## KDF evaluation (item 14)

Measured 2026-11-20 on gray-pinee, Node v22.23.4, server CPU, one
process per case, peak memory by `/usr/bin/time -v`. These are
server-CPU numbers: a phone browser will be several times slower for
every case, so treat the ratios as the finding, not the absolute
milliseconds. The question being answered is: for the same unlock-time
budget, which KDF gives the most resistance to password guessing, and
at what cost in memory and unlock latency?

| KDF | Time | Peak RSS | Note |
|---|---|---|---|
| PBKDF2-SHA-256, 600,000 iters (WebCrypto — the current vault) | 82–96 ms | ~47 MB (baseline) | CPU-hard, not memory-hard |
| scrypt Weak, N=2^14, r=8, p=1 (wallet-core `StoredKey` Default) | 57–61 ms | ~62 MB | **Faster than PBKDF2-600k — weaker overall, not stronger** |
| scrypt N=2^15, r=8, p=1 | 89–111 ms | ~79 MB | Same CPU cost as PBKDF2-600k, +32 MB memory |
| scrypt Standard, N=2^18, r=8, p=1 (~256 MB) | 736–818 ms | ~308 MB | ~9x the CPU cost, +261 MB memory |

A note on the terms: *CPU-hard* means the cost of guessing a password
is dominated by processor time; *memory-hard* means it is also
dominated by memory, which matters because an attacker with custom
hardware (GPUs, ASICs) can parallelise CPU work far more cheaply than
memory-heavy work. A memory-hard KDF is stronger against a
well-funded attacker, but only if the memory cost does not break the
legitimate user's device.

Decision: **keep PBKDF2-600,000 / AES-GCM-256; do not switch.**

- The `StoredKey` Default preset maps to Weak scrypt, which measured
  faster than the current PBKDF2 — adopting it would weaken the vault.
  The wallet-core default is tuned for a different trade-off (fast
  unlock on mobile) and is not a security upgrade for Bawa.
- Standard scrypt is genuinely stronger (~9x CPU, memory-hard), but
  at +261 MB per unlock it risks tab out-of-memory failures and
  multi-second unlocks on low-memory phones, and it was measured in
  Node, not in a real browser tab. Adoption would require in-browser
  benchmarking on representative phones first. A vault that crashes
  the tab on unlock is worse than a vault that unlocks in 90 ms.
- N=2^15 is a wash on CPU for a small memory-hardness gain; not worth
  a format migration on its own. Migrating the envelope format is a
  real cost (migration code, testing, the risk of locking users out),
  and a wash does not justify it.
- Argon2 was not measured: no argon2 implementation is available in
  the app without a new dependency, which would need its own audit.
  It is not adopted by this evaluation. Argon2 is the current
  best-practice KDF, but adopting it means adding and auditing a new
  dependency, and that work has not been done.

The `StoredKey` format is not adopted either: Bawa's authenticated
AES-GCM envelope is the better cipher choice, and the vault keeps its
own format. Revisit the KDF only with in-browser measurements on real
devices, or if a reviewed argon2/scrypt implementation lands in the
app's dependencies. Until then, the current parameters stand, and any
proposal to change them must bring the same kind of measurement —
same machine class, same methodology, ratios not absolutes — before
it is accepted.

## Where to go next

- For the send boundary that enforces the test-identity rule the vault
  flag alone does not enforce, read `docs/custody.md`.
- For the wallet lifecycle (creation, unlock, lock, restore) in the
  user's terms, read `docs/wallet-lifecycle.md`.
- For the derivation profiles listed in the envelope (`profileIds`),
  read `docs/wallet-reference-map.md`.
