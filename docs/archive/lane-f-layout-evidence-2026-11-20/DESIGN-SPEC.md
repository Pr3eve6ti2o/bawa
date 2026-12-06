# Lane F desktop layout design specification — as built, 2026-11-20

This file is the design specification for the wallet's desktop layout as
it was built by Lane F on 2026-11-20, on the `panel-rebuild/desktop-layout`
branch, from the `multichain-create` base at `40d8cc5`. It specifies the
breakpoints, the frame, the shell, the screens, the performance budget,
and the verification that the layout as built met the specification.

## Status — read this first

The visual direction of this specification is **Bawa Balanced
(direction-04)**. That direction has since been superseded by style B
(polished financial), the owner's pick on 2026-11-27. The grids,
breakpoints, frame widths, and performance numbers in this specification
are engineering facts about the layout as built; the visual tokens (the
colours, the hand-drawn character) belong to the superseded direction and
are not the current specification. Read the structure as current
history, and the styling as history.

## Contents

- [Breakpoints and frame](#breakpoints-and-frame)
- [Shell](#shell)
- [Screens](#screens)
- [Performance](#performance)
- [Verification](#verification)
- [How to read this specification](#how-to-read-this-specification)

## Breakpoints and frame

A "breakpoint" is a screen width at which the layout changes shape. The
layout has one phone width and one desktop frame, with the content widths
pinned so the wallet reads the same on every desktop.

- **Phone: 430px.** The phone frame is 430px wide. Below the desktop
  breakpoint the wallet renders its mobile layout: a single column, a
  bottom navigation, and no sidebar.
- **Sidebar: 224px.** On desktop the sidebar is 224px wide, fixed on the
  left, holding the navigation links.
- **Content: 1024px and 1152px.** The content area is 1024px wide on the
  narrower desktop frame and 1152px on the wider one. The two widths are
  the content caps: content never stretches wider, so line lengths stay
  readable and the wallet never looks empty on a very wide monitor.

## Shell

The "shell" is the frame around every screen: the sidebar, the workspace,
and the rules that hold them together. The shell is the same on every
desktop screen, so a user who learns one screen has learned the frame for
all of them.

- **Sidebar.** The navigation, 224px wide, with 14 links (see the
  sidebar-nav output in this folder for the link list) and a "More" group
  holding the less-used links. The Receive link uses the `ArrowDownToLine`
  icon — not `ArrowDownLeft`, which a Sol output invented (see the
  README in this folder and the archive's correction L10).
- **Workspace.** The content area, capped at 1024px or 1152px as above,
  holding the screen's content. The workspace scrolls independently of
  the sidebar, so navigation stays visible while content scrolls.
- **Narrow cap.** Below 480px the layout applies a narrow cap: the
  content is constrained so that no element overflows the phone frame.
  The cap list names the elements the cap applies to (see the app-layout
  prompt in this folder).

## Screens

Each screen is specified as a grid: the columns it uses and their
proportions. The proportions are given as ratios, so they scale with the
content width.

- **Dashboard: 7:5 / 2:1.** The dashboard's main grid is 7:5 (the balance
  and assets area against the side area), and its lower grid is 2:1 (the
  activity area against its side area).
- **Create: 3 columns.** The create flow uses three columns: the step
  indicator, the form, and the supporting copy.
- **Track: 7:5 / 2:1.** The track screen uses the same grids as the
  dashboard: 7:5 for the main area, 2:1 for the lower area.

The other screens (asset detail, receive, send, settings) follow the
same shell and the same content caps, with their own grids recorded in
the Sol design-spec output in this folder. The grids above are the ones
the lane verified as built; the remaining screens' grids are specified in
the Sol output and were not all re-verified to the same standard, which
is why this file names the three it verified and points at the Sol output
for the rest.

## Performance

The layout work carried a performance budget, and the lane measured
against it:

- **Logos as WebP: −86%.** Chain logos were converted to WebP, cutting
  their total size by 86%. A logo is a small image, but 87 of them add
  up, and the saving is in the initial load.
- **`assetsInlineLimit: 0`.** No asset is inlined as a data URL into the
  JavaScript bundle. Inlining small assets into the bundle makes the
  bundle bigger and slower to parse; the limit of 0 forces every asset
  to load as its own file.
- **First Contentful Paint (FCP): 320ms → 216ms on home.** The time from
  navigation to the first visible content on the home screen fell from
  320 milliseconds to 216 milliseconds.
- **`dist/` size: 32,885,752 → 32,735,399 bytes.** The built output
  shrank by about 150 kilobytes. (Correction, 2026-12-02, C-M36: the
  earlier recorded figure for the new size was wrong; 32,735,399 bytes
  is the correct figure.)

## Verification

The lane verified the layout as built:

- `npx tsc --noEmit` — exit 0.
- `npx vitest run` — 564 tests passed, plus 1 skipped.
- FCP 320ms → 216ms on home, measured as above.
- `dist/` 32,885,752 → 32,735,399 bytes (corrected per C-M36).

The verification is for the layout as built on the
`panel-rebuild/desktop-layout` branch from the `multichain-create` base
at `40d8cc5`. A later branch's numbers will differ; this file's numbers
describe this build.

## How to read this specification

Read the breakpoints, frame, shell, and grids as the layout's structure
— the part that survives the direction change from Bawa Balanced to
style B. Read the colours and the visual character as history: they
belong to direction-04, and the current direction is style B. If a
number here disagrees with a later measurement, the later measurement
wins for the current wallet, and this file is the record of what the
layout measured when it was built.

## Where to look next

- `README.md` (this folder) — the evidence index, including the C-M31
  and C-M33 notes and the Receive-icon correction.
- `sol-output-design-spec.md` (this folder) — the Sol design
  specification this file was built from.
- `sol-output-sidebar-nav.md` (this folder) — the sidebar navigation
  code.
- `apps/web/UI-UX-REFERENCE.md` — the current per-screen specification.
