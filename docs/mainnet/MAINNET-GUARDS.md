# Mainnet guards (T25)

## What this document is, and what you will be able to do after reading it

This document describes the mainnet guards in
`tools/mainnet-guards/mainnet-guards.mjs` — the safety layer that gates
all mainnet test work (lanes T26–T36) so that temporary unfunded
credentials can never leak and no mainnet state can ever change. After
reading it you will be able to state the owner authorisation the guards
enforce, explain each of the three guards and the exact functions that
implement them, use the command-line interface to destroy a credential
file and to sweep a directory for copies, and list the known
limitations you must not work around silently.

The guards are the enforcement mechanism for a standing owner order.
They are not advisory: a lane step that a guard blocks is blocked, and
the correct response is to record the block and continue with other
work, never to weaken a control to make a test pass.

## Standing rules this enforces

These rules are quoted verbatim from the owner authorisation. They are
the rules the guards exist to enforce, and they apply to every mainnet
lane, not just to the guard module itself:

- Temporary unfunded test credentials ONLY; never reuse
  personal/production credentials; keep credentials isolated from the
  repository and source control.
- NEVER print, log, upload or expose private keys or seed phrases.
- Do NOT fund these wallets.
- Securely destroy temporary credentials after testing and verify no
  copies remain.
- STOP BEFORE BROADCASTING. ABSOLUTELY DO NOT broadcast transactions,
  transfer funds, send tokens/coins, execute smart-contract transactions,
  approve token allowances, sign/submit with personal/funded wallets, or
  perform any operation changing mainnet state or creating financial
  obligations.
- Transactions may be constructed and locally signed using temporary,
  unfunded test credentials, but they must NEVER be broadcast.
- M-35 execution is NOT authorised. Do NOT claim transaction execution
  or end-to-end payment is verified.

Implementation: `tools/mainnet-guards/mainnet-guards.mjs`. Tests:
`tests/mainnet-guards.test.mjs` (35 tests — see the test count note in
`docs/mainnet/MAINNET-SIGNING.md`, which records the re-pin history).
The guards are wired into the quality gates
(`scripts/quality-gates.mjs`, `phase9-tests`), so the full gates run
them.

## The three guards

The module implements three guards, and each one maps to a different
failure mode: a secret escaping in output, a forbidden operation being
attempted, and a credential surviving after testing. A lane that uses
all three is protected against all three; a lane that skips one is
exposed to exactly the failure that guard exists to prevent.

### 1. No-print / no-log / no-upload

`redactText(text)` replaces secret-shaped material with `[REDACTED]`:

- `xprv` / `zprv` literals (100+ base58 characters). An *xprv* is an
  extended private key in Base58Check form; a *zprv* is the same thing
  for segwit (BIP-84) keys. Either one, on its own, controls every
  address derived from it.
- WIF-shaped strings (51–52 base58 characters starting `5`, `K` or
  `L`). *WIF* (Wallet Import Format) is the standard encoding of a
  single private key; a string of that shape is treated as a key until
  proven otherwise.
- The value of a secret assignment: a field named `mnemonic`,
  `private_key` / `private-key`, `seed` / `seed_phrase`, `wif`,
  `xprv` / `zprv`, followed by `=` or `:`, then a quoted value, an
  unquoted multi-word mnemonic value, or a single token. Only the
  value is redacted; the field name stays, so a log line still shows
  *which* field was present, just not its secret content.
- A 64-hex string is redacted ONLY as such an assignment value — never
  as bare free text. The reason is in the "deliberately NOT redacted"
  paragraph below.

`containsSecret(text)` reports whether redaction would change the
text — it is the testable form of the same check, useful for
assertions and for deciding whether a string is safe to emit.
`guardedLog(logFn, ...args)` joins its arguments, redacts the result,
calls `logFn` once with the redacted string, and returns the redaction
count. All mainnet lane output (T26–T36) must go through `guardedLog`
or an equivalent redacted sink. Never use `console.log` with unredacted
mainnet output: a single unguarded log line is all it takes to put a
secret into a file that later gets committed, uploaded, or pasted into
a chat.

What is deliberately NOT redacted: public addresses and transaction
hashes. A bare 64-hex string is never redacted, because it is
indistinguishable from a transaction hash — so a 64-hex private key
must never be handled as bare free text. Keep it behind a secret field
name, or pass it to `fingerprintSecret` / `verifyNoCopies` in memory.
This is a deliberate trade-off, not an oversight: redacting every
64-hex string would destroy transaction hashes in every log, and the
correct fix is to never let a raw private key appear as bare text in
the first place.

### 2. No-broadcast gate

`assertOperationAllowed(op, options)` returns `true` or throws
`MainnetGuardError`. It is the gate that must be called before every
mainnet operation in a lane. A thrown `MainnetGuardError` is a hard
stop for that lane step, not something to catch and continue past —
catching it and proceeding would defeat the entire purpose of the gate.

The read-only allowlist — the only operations that may proceed — is:
`getBalance`, `getChainId`, `call` (unsigned, non-persistent only),
`estimateGas` (unsigned RPC simulation only: no signing, no
broadcasting, no persistent state change). Each of these reads state
or simulates without changing anything. `call` and `estimateGas` are
allowed only in their unsigned, non-persistent forms; a `call` that
would write state is not the same operation and is not allowlisted.

Forbidden, each with a message starting `STOP BEFORE BROADCASTING:`
and ending `M-35 execution NOT authorised.`: `sendTransaction`,
`sendRawTransaction`, `broadcast`, `broadcastTransaction`,
`transfer`, `sendToken`, `transferFrom`, `safeTransferFrom`,
`approve`, `permit`, `setApprovalForAll`, `increaseAllowance`,
`decreaseAllowance`, `deploy`, `createContract`, `execute`,
`writeContract`, `sendUserOperation`, `sendCalls`. Any other
operation — including anything routed through `request`, `send` or
`batch` — is forbidden as not allowlisted. The allowlist is closed:
anything not named on it is forbidden, so a new operation name cannot
slip through by being unfamiliar.

Signing (`sign`, `signTransaction`, `signMessage`, `signTypedData`,
`signAuthorization`) is allowed ONLY when `options` is exactly
`{ credentialKind: 'temporary-unfunded', localOnly: true }`, i.e.
local signing in an isolated test environment with temporary unfunded
credentials, for a signature that is never broadcast. Every other
signing attempt is forbidden. Signing with a personal or funded wallet
is always forbidden — there is no option combination that permits it.
The exact-object requirement matters: an options object with extra
fields, or with a different `credentialKind`, does not match, and the
signing attempt throws.

### 3. Destruction + no-copy verification

This guard answers the question "after testing, is the credential
really gone, everywhere?" in two parts: a destruction function that
wipes the file, and a sweep function that proves no copy survives.

`destroyCredentialFile(filePath)` wipes one credential file. It opens
the file with `O_NOFOLLOW` (so a symlink cannot redirect the wipe onto
a different file), requires a regular file with exactly one hard link
(so the bytes being wiped are the only copy at that path), overwrites
the full length three times (CSPRNG bytes, then zeros, then CSPRNG
bytes, with `fsync` after every pass so the writes actually reach the
device rather than sitting in a cache), rechecks that the pathname
still names the same inode at the same size (so the file was not
swapped mid-wipe), then unlinks and `fsync`s the parent directory.
Any failure leaves the file in place and throws `MainnetGuardError` —
a half-wiped credential is never silently dropped, because a
half-wiped file that is then forgotten is worse than a file that is
still visibly present and known to need handling. Files over 64 MiB
are refused (a credential file is small; refuse rather than guess).

`fingerprintSecret(secret)` returns `{ sha256, length, format }` for
a secret held in memory: the SHA-256 hash, byte length and a coarse
format label (`mnemonic`, `hex64`, `extended-private`, `wif`,
`opaque`). Only the hash ever leaves memory; the secret itself is
never stored, printed or written. The fingerprint is what lets a lane
prove *which* credential was destroyed without ever writing the
credential down: the hash recorded before destruction can be compared
with the hash of the destroyed file's recorded metadata.

`verifyNoCopies({ scopeDirs, secrets, credentialPath, excludeDirs })`
sweeps a declared scope and returns `{ passed, findings,
scannedFiles, skipped, coverageComplete }`. It reports a finding
(`{ file, line }`, locations only, never matching text) when a file
contains an in-memory secret or one of its JSON-escaped, URL-encoded
or base64 variants, or any secret-shaped pattern, or when the
credential pathname still exists. Symlinks are never followed, binary
files and files over 5 MiB are recorded as skipped, and `passed` is
true only with zero findings AND zero skipped — incomplete coverage is
a failure, not a pass. That last rule is the important one: a sweep
that skipped files it could not read must not be reported as clean,
because the skipped files are exactly where a copy could be hiding.

## CLI

The guards are also usable from the command line, which is how a lane
destroys credentials and verifies the sweep without writing its own
driver code:

```sh
node tools/mainnet-guards/mainnet-guards.mjs destroy --file "$CRED" [--manifest-out "$FP"]
node tools/mainnet-guards/mainnet-guards.mjs verify --scope "$SCOPE" [--scope ...] [--credential-path "$CRED"] [--manifest "$FP"]
```

`destroy` exits 0 when destroyed, 2 on any error. `verify` exits 0
for a clean scoped sweep, 1 for findings, 2 for usage errors, I/O
errors or incomplete coverage (2 overrides 1 when both apply — an
error in the sweep itself outranks a finding, because a broken sweep
cannot be trusted to have found everything). Success is silent;
findings and errors print locations only (`path:line`), never secret
material. The manifest (`--manifest-out` / `--manifest`) holds only
the destroyed file's SHA-256, length and format — never a secret —
and `verify` additionally flags any in-scope file whose bytes hash
equals the destroyed file's hash, which catches an exact byte-for-byte
copy even if its contents do not match any secret pattern.

## Rules for lanes T26–T36

The table below is the per-lane checklist: for each thing that must
not happen, how it is enforced, and how the lane proves it did not
happen.

| What is forbidden | How it is enforced | How destruction is verified |
|---|---|---|
| Printing, logging, uploading or exposing a private key or seed phrase | All output through `guardedLog`; `redactText` scrubs xprv/zprv, WIF, and secret-assignment values before anything is emitted | `verifyNoCopies` sweeps the lane work dir, logs and temp paths for secret patterns and in-memory secret variants; findings are `path:line` only |
| Reusing personal / production credentials | Lanes generate fresh temporary credentials only; `assertOperationAllowed` signing allowance requires `credentialKind: 'temporary-unfunded'` | `fingerprintSecret` records only the hash; no personal credential ever enters a lane |
| Funding a test wallet | No funding operation exists in the allowlist; any transfer/send is forbidden | Balance checks are read-only (`getBalance`); a non-zero balance on a test wallet is itself a finding to report, not to use |
| Broadcasting, transferring, sending tokens, executing contracts, approving allowances, any state-changing operation | `assertOperationAllowed` throws `MainnetGuardError` (`STOP BEFORE BROADCASTING … M-35 execution NOT authorised.`) for every non-allowlisted operation | No broadcast path exists in the guards; lanes stop before broadcasting by construction, and the gate is asserted before every operation |
| Signing with a personal / funded wallet | Signing is allowed only with `{ credentialKind: 'temporary-unfunded', localOnly: true }` | Signing calls are logged (redacted) with their credential kind; any other signing throws |
| Leaving credential copies behind | `destroyCredentialFile` (3-pass overwrite + fsync + unlink + dir fsync) runs at the end of every lane; never unlink after a failed overwrite | `verifyNoCopies` must return `passed: true` (zero findings, complete coverage) over the declared scope; CLI `verify` must exit 0 |
| Claiming execution is verified | Nothing in the guards can broadcast, so nothing can produce execution evidence; M-35 stays a separate gate | The lane report records the `verify` exit code and the scope swept — not a claim of execution |

## Known limitations (do not work around them silently)

These limitations are part of the design. If one of them blocks a lane
step, record the block and continue with other work — do not weaken a
control, widen a scope, or invent a workaround to make the step pass:

- The sweep establishes scoped detection results, not universal
  absence. Declare the scope completely (lane work dir, log files,
  temp dirs, any path a credential touched). Copies outside the
  declared scope are not covered — and a scope that omits a directory
  a credential touched is a gap in the evidence, not a clean result.
- Destruction cannot certify physical erasure on SSD, copy-on-write,
  journaled or snapshotted storage. Where the storage may retain
  blocks, note it in the lane report as erasure-unverified.
- Bare BIP-39 phrases are not pattern-matched as free text (no
  wordlist is bundled; word runs false-positive). Cover them via the
  mnemonic/seed assignment form and via `verifyNoCopies` with the
  phrase supplied in memory.
- Bare 64-hex private keys are never redacted (indistinguishable
  from transaction hashes). Never handle one as bare free text.
- The guards do not weaken any security control to make a test pass.
  If a guard blocks a lane step, the step is blocked: record it and
  continue with other work.

## Where to go next

- For the unsigned-transaction builders the guards protect, read
  `docs/mainnet/MAINNET-UNSIGNED-TX.md` (T33).
- For the local-signing module that runs inside the isolation the
  guards enforce, read `docs/mainnet/MAINNET-SIGNING.md` (T35).
- For the full mainnet procedure, including the rehearsal steps and
  the safety rules in their operational context, read
  `docs/mainnet/MAINNET-GUIDE.md`.
