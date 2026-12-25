# Icon provenance (MK-3, 5 Dec 2026)

Stale note (2026-12-25): this record covers the original 20-icon
set; `AppIcons.kt` has since grown well beyond 20 vectors and the
added icons are not provenance-recorded here.

The app's own icon set lives in
`ui/icons/AppIcons.kt` as Compose `ImageVector`s on the
24-unit grid. Two sources, one family:

## Heroicons (MIT) — 19 of the 20 vectors

- **Upstream:** Heroicons by Tailwind Labs, Inc. —
  https://github.com/tailwindlabs/heroicons (v2, `24/outline`
  and `24/solid` sets). Licence: MIT — the licence text is
  bundled at `app/src/main/assets/licences/Heroicons-MIT.txt`
  (the fonts' precedent) and in `icon-src/heroicons/LICENSE`.
- **Verification (5 Dec 2026):** the repo's README states
  "The MIT License"; LICENSE reads "MIT License / Copyright
  (c) Tailwind Labs, Inc."; package.json declares
  `"license": "MIT"`.
- **Adaptation:** the official SVG path data is converted
  mechanically to `ImageVector` path commands by
  `icon-src/convert.py` (sources kept in `icon-src/heroicons/`).
  Outline icons keep Heroicons' own geometry — 1.5-unit
  stroke, round caps/joins; solid icons are fill paths
  (even-odd where the source path self-overlaps, detected
  from the path data). No path was redrawn or restyled. The
  conversion drops the SVGs' presentation attributes
  (fill/stroke colours); tint comes from the call site,
  exactly like Material icons.

| AppIcons name | Heroicon | Style | SVG SHA-256 |
|---|---|---|---|
| SendOutline / SendSolid | arrow-up | outline/solid | 96d0150f… / 9c0105a5… |
| SwapOutline / SwapSolid | arrows-right-left | outline/solid | eab48554… / 79581292… |
| ReceiveOutline / ReceiveSolid | arrow-down | outline/solid | 5236ac3f… / 29c6792a… |
| SettingsOutline / SettingsSolid | cog-6-tooth | outline/solid | aee6f966… / 8f0c9fff… |
| WalletSolid | wallet | solid | d2821968… |
| ShieldCheck | shield-check | outline | db8ceec9… |
| QrCode | qr-code | outline | 52d238d5… |
| Bolt | bolt | outline | b0023bf0… |
| Eye | eye | outline | 8675cdf8… |
| Key | key | outline | 126ab32e… |
| Clock | clock | outline | 373d9798… |
| Collectibles | squares-2x2 | outline | 45f2eac7… |
| ChartBar | chart-bar | outline | 544fcc11… |
| Users | users | outline | 67b51394… |
| CheckBadge | check-badge | outline | 07e01228… |

(Full hashes in `icon-src/`; `sha256sum icon-src/heroicons/*.svg`
reproduces them.)

## Bespoke — 1 of the 20

- **WalletOutline** (`icon-src/wallet-outline-bespoke.svg`,
  SHA-256 5e92b1e3…): drawn for this app in Heroicons'
  geometry (24 grid, 1.5 stroke, round caps/joins) — a card
  body with a flap line and the card dot — because the set
  needs an outline wallet to pair with Heroicons' solid one
  and no upstream outline fetch was used for it. Same visual
  language, our drawing; it is NOT a Heroicons asset and is
  not represented as one.

## What the set is for

Matched outline/solid pairs carry the five bottom-nav tabs
(outline at rest, solid selected — AppRoot) and the
token-page quick actions (outlines). Wired singles:
shield-check (Settings hub + Defense screening row),
check-badge (hub Token approvals + Defense approvals row),
users (hub Contacts + All contacts), wallet outline (hub
Accounts). Drawn but deliberately not placed in MK-3:
qr-code (Scan keeps its Material glyph — the hero scan
action and the Scan screen were not part of this pass),
bolt (the speed-up actions are text buttons; an icon-only
change there is a separate call), eye, key, clock,
squares-2x2 (collectibles), chart-bar — they complete the
family for the surfaces that will take them, and the
MK-3 branch file records them as available-not-placed
rather than pretending coverage. Everything else keeps
Material icons — the set is ~20 by design (the Scallop
deep teardown's R2 rescope), not a wholesale replacement.
