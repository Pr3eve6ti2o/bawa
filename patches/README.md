# patches/

Recorded dependency modifications, as replayable patches — not
undocumented local edits.

## Convention

- One file per modification: `<package>-<short-reason>.patch`.
- Every patch starts with this header (enforced by the publish-time
  check `scripts/check-pinned-dependencies.js` while the rule exists —
  see the note under "Current patches" below):

  ```
  # Target: <package>@<version>
  # Reason: <why the patch exists, in one line>
  # Recorded: <YYYY-MM-DD>
  ```

- The target must still be at that version in the relevant lockfile.
  A patch whose target moved fails the check until it is updated or
  removed.
- A patch is a record of a modification that was actually made, with
  its reason. A patch without a reason is not a patch.

## Current patches

None. No dependency is currently patched. The first patch must follow
the convention above.

> Note (2026-12-02, fix-audit-3 1E-F16): the rule-5 check that
> enforced the header above was dropped from
> `scripts/check-pinned-dependencies.js`, because with no `.patch`
> file in this directory the rule verified nothing — a vacuous pass.
> The convention still stands as a human rule, but nothing enforces
> it until the rule is restored. **Restore rule 5 in the script when
> the first real patch lands** (the removed code is in git history);
> do not seed a patch just to have one — a patch is a record of a
> modification that was actually made.

Vendored copy note (2026-12-26, A099): packages/bigint-buffer is a vendored, renamed copy (1.1.6) rather than a patch in this directory. Because the rename breaks name/version advisory matching, watch bigint-buffer advisories manually. Its toBigIntBE accepts Buffer input; passing a plain Uint8Array throws, and callers wrap accordingly.
