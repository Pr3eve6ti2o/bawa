# Sol prompt — desktop layout design specification

This file is the prompt Lane F sent to Sol on 2026-11-20, asking for the
desktop layout design specification. It is preserved as sent, so a reader
can see exactly what Sol was asked, and can judge the output
(`sol-output-design-spec.md` in this folder) against the asking.

## What the prompt asked for

The prompt asked for a design specification for the wallet's desktop
layout, in ten required sections:

1. **Scope** — what the specification covers and what it does not.
2. **Breakpoints** — the widths at which the layout changes shape,
   including the 430px phone frame and the desktop content caps.
3. **Shell and navigation** — the sidebar, the workspace, and the 14
   navigation links with their icons.
4. **Screen grids** — the dashboard, create, and track screens, with
   their column ratios.
5. **Other screens** — the remaining screens' grids, in table form.
6. **Mobile fallback** — what renders below the desktop breakpoint.
7. **Performance** — the budget and the measured numbers (WebP logos,
   `assetsInlineLimit`, FCP, `dist/` size).
8. **Accessibility** — the keyboard, focus, labelling, colour, and zoom
   requirements.
9. **Acceptance checklist** — the criteria the built layout must meet.
10. **References** — the wallets the shell's conventions are modelled on.

## Reference wallets

The prompt named four reference wallets whose shell conventions the
specification should follow: Rabby, Phantom, OKX, and Bitget. These are
named as models for a professional wallet shell — the sidebar, the
workspace, and the content caps — not as code to copy. A convention taken
from a reference wallet is a starting point the lane verified against
Bawa's own needs, not a requirement imported wholesale.

## What the prompt forbade

The do-not list in the prompt forbade: inventing a visual direction (the
direction was Bawa Balanced, direction-04, already decided); specifying
behaviour rather than layout; and citing a screen, link, or measurement
that does not exist. The last prohibition is the one the output broke:
the output says the Receive icon is `ArrowDownLeft`, which does not exist
in the specification's icon set for Receive. The output's error is
recorded in the archive's correction L10 and in the output file itself.

## What came back

`sol-output-design-spec.md` in this folder. The output follows the ten
required sections, and the lane used it as the research material for
`DESIGN-SPEC.md`, which is the verified specification. Where the output
and the specification disagree, the specification wins.

## Where to look next

- `sol-output-design-spec.md` (this folder) — the output.
- `DESIGN-SPEC.md` (this folder) — the verified specification built
  from it.
- `sol-prompt-sidebar-nav.md` (this folder) — the companion prompt for
  the sidebar code.
