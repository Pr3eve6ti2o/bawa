# Templates branch

This branch is the home for Bawa UI template material for both UIs.
It is not merged into `main`; `main` keeps the product, the guide
text and small template pointers, and this branch keeps the heavy
reference material.

## Contents

- Web UI: `templates/web/UPSTREAM.md` (foundation adoption record),
  `docs/WALLET-UI-TEMPLATES.md` (screen templates T1–T27).
- Android UI: `templates/android/UPSTREAM.md`,
  `templates/android/ui-resources/` (manifest and fetch script),
  `docs/WALLET-UI-TEMPLATES-ANDROID.md`, `docs/ANDROID-UI-RESOURCES.md`.
- Screenshots: `docs/wallet-ui-templates/screenshots/` — 71 PNGs,
  about 24 MB, all 1920×1080, all unique, every one referenced by
  name from the template docs.

## Screenshot verdict (2026-12-16)

Useful as pattern evidence: each screenshot is cited by the template
it supports, none is a duplicate, and all are full-resolution.
Not useful on `main`: they are third-party wallet captures, not Bawa
product assets, they add about 24 MB to every clone, and their
licence position is reference-only. They therefore live only on
this branch; `main` links here instead of embedding the files.

Own-product preview screenshots (`docs/preview/`) stay on `main`
because the README and guide show the actual wallet. E2E
`test-results/` screenshots are regenerated artifacts, not
reference material.

## Skills and keys

The wallet-builder skill (`docs/WALLET-BUILD-SKILL.md` and
`docs/wallet-build-skill/`) stays on `main`; it is the only skill in
the repository. General skills live in the workspace/VM only.

No API key value belongs in any branch. A key shipped in a public
repository or a browser bundle can always be extracted, however it
is encoded, split or obfuscated; the only unbreakable hiding place
is not shipping it. Keys stay in the workspace and reach builds
through environment variables (see `apps/web/.env.example`).
