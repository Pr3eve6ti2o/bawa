# Watch-only guide pin history (evidence)

Moved out of `docs/05-watch-only/README.md` (audit finding D-02, 2026-11-30):
the guide's instructions used to carry this pin history inline. The current
state is in the guide; the history below is the record only.

- At pin `e3b65fb832db287fdc8d54794980dd0b3456cc12` (verified 2026-11-08),
  `derive.js`, `derive-daemon.js` and `compare.js` pass `node --check`, the
  daemon starts and prints the readiness message, and `derive.js` derives
  the address with exit status `0`.
- At the former pin `082f7915` they failed `node --check` and could not run.
- File-name note: at the former pin the daemon file was named
  `derive_daemon.js` (snake_case). It was renamed to `derive-daemon.js`
  (kebab-case, the repo's JS convention); the live file on both `main` and
  `panel-rebuild/token-gaps` is `derive-daemon.js`. The old spelling survives
  in this record and in other pin-cited sentences only because it names the
  file as it was at that pin — see `NAMING-MAP.md` §3.
