# Watch-only guide pin history (evidence)

> **Scope:** this file is the historical record only. It exists because the watch-only guide (`docs/05-watch-only/README.md`) used to carry this pin history inline, and an audit finding (D-02, 2026-11-30) moved it here so the guide itself stays readable. **The current state is in the guide** — do not follow the instructions below as if they were current. This file records what was true at two specific commits, so a future reader can tell what changed and when.
>
> **Terms used here.** A *pin* is a single commit hash: the exact state of the repository at one moment. "Verified at pin X" means the checks listed were run against the repository checked out at that commit. `node --check` is Node's syntax check: it parses a file and reports syntax errors without running any of it — a file that fails `node --check` cannot run at all. Exit status `0` means the command succeeded.
>
> **What you will be able to do after reading this file:** tell, for each of the two pins below, whether the watch-only derivation scripts were runnable, what the failure was at the older pin, and why the daemon file has its current name.

## Contents

- [At pin `e3b65fb8` (verified 2026-11-08)](#at-pin-e3b65fb8-verified-2026-11-08)
- [At the former pin `082f7915`](#at-the-former-pin-082f7915)
- [File-name note: `derive_daemon.js` → `derive-daemon.js`](#file-name-note-derive_daemonjs--derive-daemonjs)

## At pin `e3b65fb8` (verified 2026-11-08)

At pin `e3b65fb832db287fdc8d54794980dd0b3456cc12` (verified 2026-11-08), all three watch-only derivation scripts passed their checks and ran:

- `derive.js`, `derive-daemon.js` and `compare.js` pass `node --check` — that is, all three files are syntactically valid JavaScript and can be loaded by Node at all.
- The daemon (`derive-daemon.js`) starts and prints the readiness message — the message that tells the operator the daemon is up and listening, rather than having died during startup.
- `derive.js` derives the address with exit status `0` — the derivation runs to completion and produces the expected address.

Passing `node --check` is the weakest meaningful check: it proves the files parse, not that they derive the right address. The exit-status-`0` derivation is the stronger claim, and the readiness message is the check that the long-running daemon actually started. All three held at this pin.

## At the former pin `082f7915`

At the former pin `082f7915`, the same three scripts failed `node --check` and could not run. A syntax error in any one of them is enough to stop the whole set: Node refuses to load a file that does not parse, so no derivation could happen at all at that pin, and the daemon could not start either. This is the "before" state that the `e3b65fb8` verification above is measured against — the fix between the two pins was making the scripts parse and run, not a change in what they derive.

## File-name note: `derive_daemon.js` → `derive-daemon.js`

At the former pin the daemon file was named `derive_daemon.js` (snake_case, with an underscore). It was renamed to `derive-daemon.js` (kebab-case, with a hyphen), which is the repository's JavaScript naming convention. The live file on both `main` and `panel-rebuild/token-gaps` is `derive-daemon.js`.

The old spelling survives in this record and in other pin-cited sentences only because it names the file as it was at that pin — quoting the old name is accurate history, not a live reference. If you are looking for the file today, use `derive-daemon.js`; if you are reading a sentence that cites the old pin, expect `derive_daemon.js` there and do not "fix" it, because the fix would make the historical citation wrong. The naming rule itself is recorded in `NAMING-MAP.md` §3.

## Next step

For the current watch-only procedure, go to [the watch-only guide](../05-watch-only/README.md). For the naming convention behind the rename, see `NAMING-MAP.md` §3.
