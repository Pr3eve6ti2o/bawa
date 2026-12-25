# Bundled font provenance

Stale note (2026-12-25): only `jetbrains_mono_regular.ttf` of the
three JetBrains Mono files below is bundled; medium/semibold are
listed but not shipped. Every font shipped in `app/src/main/res/font/` is recorded here:
family, upstream source, licence, and the SHA-256 of each file
as bundled. Licence texts live in
`app/src/main/assets/licences/`.

## Inter (V11, pre-existing)

- Source: rsms/inter v4.1 official release.
- Licence: SIL Open Font License 1.1 (`Inter-OFL-1.1.txt`).
- Files: `inter_regular.ttf`, `inter_medium.ttf`,
  `inter_semibold.ttf`, `inter_bold.ttf`.

## JetBrains Mono (MK-1 — monospace for money data)

- Source: the official JetBrains/JetBrainsMono repository
  (master), `fonts/ttf/` — downloaded 2026-12-05 from
  raw.githubusercontent.com/JetBrains/JetBrainsMono.
- Licence: SIL Open Font License 1.1
  (`JetBrainsMono-OFL-1.1.txt`, the repo's own `OFL.txt`).
- Files and SHA-256:
  - `jetbrains_mono_regular.ttf`
    `e6fd0d7e91550b3ed2b735d4312474362c4716edc4fc0577a0f61ed782d5aed1`
  - `jetbrains_mono_medium.ttf`
    `d16e6dc99672734698d629705f617c79f6eb6040f5113efe3a145204dc988109`
  - `jetbrains_mono_semibold.ttf`
    `12d4b18fe6e1af528e4bea69cb0997aeff22f9e52fccffcf66342dd88aa32ab8`

## Poppins (MK-2 — display face, hero + onboarding headlines only)

- Source: the official google/fonts repository, `ofl/poppins/`
  (upstream: itfoundry/Poppins) — downloaded 2026-12-05 from
  raw.githubusercontent.com/google/fonts.
- Licence: SIL Open Font License 1.1
  (`Poppins-OFL-1.1.txt`, the directory's own `OFL.txt`).
- Files and SHA-256:
  - `poppins_semibold.ttf`
    `d3bf1bdaf0550e83da9ac0b1d1d9fe6db086835a83aa28578e609a394b9a0286`
  - `poppins_bold.ttf`
    `983676516167748b74de6f4771fb384c664fd913acb8b471122ecacf5da5ea6c`
