# Sol output — desktop layout design specification

This file is Sol's design specification for the desktop layout, as
returned by the Sol call recorded in the Lane F programme on 2026-11-20.
It is a Sol output, preserved as received: the lane used it as research
material for the design specification (`DESIGN-SPEC.md` in this folder),
and the specification — not this file — is the lane's verified work.
Where this file and the specification disagree, the specification wins.

## Contents

- [Provenance and status](#provenance-and-status)
- [Scope](#scope)
- [Breakpoints](#breakpoints)
- [Shell and navigation](#shell-and-navigation)
- [Screen grids](#screen-grids)
- [Other screens](#other-screens)
- [Mobile fallback](#mobile-fallback)
- [Performance](#performance)
- [Accessibility](#accessibility)
- [Acceptance checklist](#acceptance-checklist)
- [A known error in this output](#a-known-error-in-this-output)

## Provenance and status

- **Source:** Sol, called by Lane F on 2026-11-20 for the desktop layout
  design specification.
- **Prompt:** `sol-prompt-design-spec.md` in this folder.
- **Status:** Research output. It was used to build `DESIGN-SPEC.md`,
  which is the verified specification. This file is preserved so the
  reasoning behind the specification can be traced — not as a
  specification in its own right.
- **Direction:** Bawa Balanced (direction-04). That direction has since
  been superseded by style B (owner pick, 2026-11-27). The structure in
  this file survives as engineering; the visual tokens belong to the
  superseded direction.

## Scope

The specification covers the wallet's desktop layout: the screens as
they appear on a desktop browser, with a sidebar, a workspace, and the
content widths that make the wallet readable at desktop sizes. It does
not cover the phone layout, except for the mobile fallback in its own
section below, and it does not cover the wallet's behaviour — only its
layout.

## Breakpoints

| Width | Layout |
| --- | --- |
| Below 480px | Phone layout: single column, bottom navigation, no sidebar; the narrow cap applies |
| 430px | The phone frame width the mobile layout is designed against |
| Desktop | Sidebar 224px, content capped at 1024px or 1152px |

The content caps (1024px and 1152px) are the widths the wallet's content
never exceeds, so line lengths stay readable on wide monitors.

## Shell and navigation

The shell is the frame around every screen: a sidebar on the left and a
workspace holding the screen's content. The sidebar holds 14 links, each
with a Lucide icon:

| Link | Icon |
| --- | --- |
| Home | Home |
| Assets | Wallet (or Layers) |
| Receive | ArrowDownLeft (see the known error below — the code uses `ArrowDownToLine`) |
| Send | ArrowUpRight |
| Activity | Clock (or History) |
| Swap | ArrowLeftRight |
| Buy | Plus (or ShoppingCart) |
| Settings | Settings |
| Security | Shield |
| Wallet management | KeyRound (or Users) |
| Network | Globe |
| Alerts | Bell |
| Help | HelpCircle |
| More | MoreHorizontal |

The "More" group holds the less-used links so the sidebar stays
scannable. The reference wallets for the shell's conventions are Rabby,
Phantom, OKX, and Bitget — the wallets the prompt named as models for a
professional wallet shell.

## Screen grids

- **Dashboard: 7:5 / 2:1.** The main grid is 7:5 (balance and assets
  against the side area); the lower grid is 2:1 (activity against its
  side area).
- **Create: 3 columns.** The step indicator, the form, and the supporting
  copy.
- **Track: 7:5 / 2:1.** The same grids as the dashboard.

The proportions are ratios, so they scale with the content width (1024px
or 1152px).

## Other screens

| Screen | Grid |
| --- | --- |
| Asset detail | Single column, balance hero on top, history below |
| Receive | Centred card, QR code prominent, address below |
| Send | Stepped form, one step visible at a time |
| Settings | Single column, sections stacked |
| Lock | Full-screen, centred card |
| Wallet management | Card list, one card per wallet or account |

These grids are specified in this output and were not all re-verified to
the same standard as the three in the section above. `DESIGN-SPEC.md`
names the three the lane verified as built and points here for the rest.

## Mobile fallback

Below the desktop breakpoint the wallet renders its mobile layout: a
single column, a bottom navigation with icons and text (Home, Assets,
Receive, Send, More), and no sidebar. The narrow cap applies below 480px
so no element overflows the phone frame. The mobile layout is a fallback
in this specification — the specification's subject is the desktop — and
the mobile screens are specified in their own right in
`apps/web/UI-UX-REFERENCE.md`.

## Performance

- **Logos as WebP: −86%.** Converting the chain logos to WebP cuts their
  total size by 86%.
- **`assetsInlineLimit: 0`.** No asset is inlined into the JavaScript
  bundle as a data URL.
- **First Contentful Paint: 320ms → 216ms on home.** The measured
  improvement from the layout work.
- **`dist/` size: 32,885,752 → 32,735,399 bytes.** The measured shrink
  (corrected per C-M36, 2026-12-02).

## Accessibility

The specification requires: every interactive element reachable by
keyboard, with a visible focus state; every icon accompanied by text or
an accessible label, so a screen reader does not announce a bare icon;
colour never the only signal (a state shown in colour is also shown in
text or shape); and the layout usable at 200% zoom without horizontal
scrolling. These are requirements on the built layout, and the build's
verification — not this output — is what proves them.

## Acceptance checklist

The specification's acceptance criteria, as returned:

- [ ] The sidebar is 224px and the content caps are 1024px / 1152px.
- [ ] All 14 sidebar links render with their icons.
- [ ] The dashboard, create, and track grids match the ratios above.
- [ ] The phone layout renders at 430px with no horizontal overflow.
- [ ] FCP on home is at or below 216ms.
- [ ] The `dist/` size is at or below the measured figure.
- [ ] Logos are WebP and no asset is inlined into the bundle.

## A known error in this output

This output says the Receive icon is `ArrowDownLeft`. That is wrong. The
prompt it was answering said Receive keeps `ArrowDownToLine`, the
sidebar-nav output in this folder uses `ArrowDownToLine`, and the code
uses `ArrowDownToLine`. The `ArrowDownLeft` here is a Sol invention that
contradicts its own prompt. It is preserved as received — this file is a
frozen Sol output, and the error is part of the evidence — and it is
corrected in the archive's correction L10 (see `README.md` in
`docs/archive/`). Do not build from it.

## Where to look next

- `DESIGN-SPEC.md` (this folder) — the verified specification built
  from this output.
- `sol-prompt-design-spec.md` (this folder) — the prompt that produced
  this output.
- `sol-output-sidebar-nav.md` (this folder) — the sidebar code, which
  uses the correct Receive icon.
