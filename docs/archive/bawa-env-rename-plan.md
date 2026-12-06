# Bawa environment rename plan: `NOVA_*` to `BAWA_*`

This file is the plan for renaming the environment variables from their
`NOVA_*` names to `BAWA_*` names, and the record of how the rename was
executed. It is a historical record, frozen as written: the rename was
executed on 2026-11-10/11, and the plan below is the plan that was
followed. A note dated 2026-12-02, at the end of the file, records the
one step that was not yet done at that date.

## Contents

- [Why the rename happened](#why-the-rename-happened)
- [The renames](#the-renames)
- [What was not renamed](#what-was-not-renamed)
- [The migration steps](#the-migration-steps)
- [Execution record](#execution-record)
- [Note, 2026-12-02: step 6 not yet done](#note-2026-12-02-step-6-not-yet-done)

## Why the rename happened

The project was once called Nova, and its environment variables carried
the `NOVA_*` prefix: the file that holds the environment, the directory
that holds the secrets, and the names the code reads. The project is now
called Bawa, and the old prefix was a lie in every shell, every script,
and every error message that printed it. A new reader who saw `NOVA_ENV`
would reasonably conclude the project was Nova, or that two projects were
involved. The rename fixes the names to match the project.

A rename of environment variables is riskier than a rename of code
identifiers, because the variables live outside the repository: in shell
profiles, in CI configuration, in the secrets directory, and in the
operator's memory. The plan below is written to survive that risk. Its
central device is the guarded dual-read: during the migration, the code
reads the new name first and falls back to the old name, with a warning,
so nothing breaks while the outside world catches up.

## The renames

| Old name | New name | What it is |
| --- | --- | --- |
| `NOVA_ENV` | `BAWA_ENV_FILE` | The path to the file holding the environment |
| `NOVA_SECRETS_DIR` | `BAWA_SECRETS_DIR` | The directory holding the secrets |

Only these two names were renamed. Every other `NOVA_*` name in the
repository was checked and found to be either already gone or not an
environment variable; the rename is exactly these two.

## What was not renamed

One thing was deliberately not renamed: the frozen AAD (additional
authenticated data) value `nova-shop-seed-v1`. AAD is a string baked into
the encryption of the seed vault: changing it would make the vault
undecryptable, because the decryption would check the new AAD against
ciphertext that was sealed with the old one. The value is frozen — it
stays `nova-shop-seed-v1` forever, whatever the project is called — and
this plan records that explicitly so no later rename attempt touches it.
A reader who finds `nova-shop-seed-v1` in the code is looking at a frozen
cryptographic constant, not an overlooked rename.

## The migration steps

The plan has six steps. Steps 1–5 were executed on 2026-11-10/11. Step 6
was not yet done on 2026-12-02 (see the note at the end).

1. **Add the new names.** Introduce `BAWA_ENV_FILE` and
   `BAWA_SECRETS_DIR` alongside the old names, in the code and the
   documentation. Nothing reads them yet.
2. **Add the guarded dual-read.** Change the code to read the new name
   first and fall back to the old name, logging a warning when the
   fallback is used. The warning is the mechanism that finds every
   remaining old-name user: each warning names a place that still sets
   the old variable.
3. **Update the known users.** Change the shell profiles, scripts, CI
   configuration, and documentation that set the old names to set the new
   ones. Each change is verified by watching the fallback warnings stop
   for that user.
4. **Verify no fallback remains in normal operation.** Run the full test
   suite and the normal operating flows, and confirm no fallback warning
   appears. A warning that still appears names a user that step 3 missed.
5. **Record the rename.** Write this plan file, so the rename, its
   reason, and its frozen exception are all findable.
6. **Remove the dual-read.** Once the fallback has been silent for long
   enough that no outside user still sets the old names, remove the
   fallback and read only the new names. This step was not yet done on
   2026-12-02.

## Execution record

The rename was executed on 2026-11-10/11, following steps 1–5 above. The
dual-read was added, the known users were updated, the test suite and the
normal flows ran without fallback warnings, and this plan was written.
No incident was recorded during the execution: nothing broke, no secret
was exposed, and no vault became undecryptable — the frozen AAD was not
touched, as the plan requires.

## Note, 2026-12-02: step 6 not yet done

As of 2026-12-02, step 6 — removing the dual-read — had not been done.
The dual-read is still present in the code: the old names still work as a
fallback, with a warning. This is safe but untidy: the old names remain
usable indefinitely, and the rename is incomplete until the fallback is
removed. Removing it is a deliberate act that needs its own check that no
outside user still sets the old names, because the day the fallback is
removed is the day an un-updated user breaks. Until then, this plan stays
open at step 6.

## Where to look next

- The code that performs the dual-read, and the warning it logs, is the
  authority for the current state — not this plan, which records the
  intent.
- `README.md` (this directory) — the archive's corrections, including
  any that touch this plan.
