# registry — agent notes

Package-local rules for the registries. Repo-wide rules live in the root
`AGENTS.md`; the docs system lives in `docs/DOCUMENTATION.md`.

## Rules

- Never hand-edit the generated JSON (`registry/chains.json`,
  `registry/capabilities.json`, `registry/tokens.json`,
  `registry/profiles.json`). Regenerate from the web wallet data
  (`node apps/web/scripts/generate-android-registry.mjs`) and commit
  the regeneration with its `sourceCommit`.
- `sourceCommit` is the commit the JSON was generated from;
  `sourceDirty` must be false at commit time.
- `chainSupport` I&V semantics (`capabilities.json`, `iv-semantics`):
  `IMPLEMENTED_AND_VERIFIED` means verified in at least one explicitly
  identified profile in that chain's profiles list — not repo-wide.
- `profiles.json` is the routing source for the builder
  (`scripts/build-wallet.mjs`). A profile that names a capability the
  code does not have is a bug, not an open item.
- Registry changes update `docs/CAPABILITY-MAP.md` and the guide
  section they belong to in the same change (`docs:affected`).
