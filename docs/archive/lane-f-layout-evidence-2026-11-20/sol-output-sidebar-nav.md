# Sol output — sidebar navigation code (`sidebar-nav.tsx`)

This file is Sol's sidebar navigation code, as returned by the Sol call
recorded in the Lane F programme on 2026-11-20. It is a Sol output,
preserved as received: the lane used it as the basis for the sidebar
navigation, and the code as landed in the repository — not this file — is
the verified work. Where this file and the landed code disagree, the
landed code wins.

## Provenance and status

- **Source:** Sol, called by Lane F on 2026-11-20 for the sidebar
  navigation component.
- **Prompt:** `sol-prompt-sidebar-nav.md` in this folder.
- **Status:** Research output that landed. The retry that produced this
  output pasted the current code into the prompt — the lesson of the
  failed app-layout call in this folder (`sol-output-app-layout.md`) —
  and the output was used.
- **Direction:** Bawa Balanced (direction-04), since superseded by style
  B (owner pick, 2026-11-27). The link structure survives; the visual
  tokens belong to the superseded direction.

## What the code contains

The component defines the sidebar's navigation links and renders them in
the desktop shell's 224px sidebar.

### `SIDEBAR_LINKS` — the 14 links

The main navigation list, 14 links in order, each with a Lucide icon.
The links are: Home, Assets, Receive, Send, Activity, Swap, Buy,
Settings, Security, Wallet management, Network, Alerts, Help, and More.
The Receive link uses the `ArrowDownToLine` icon — this is the correct
icon, matching the prompt (which said Receive keeps `ArrowDownToLine`)
and the landed code. The Sol design-spec output in this folder says
`ArrowDownLeft` for Receive; that output is wrong, and this file is the
evidence that the correct icon was specified and produced.

### `MORE_LINKS` — the 10 links

The "More" group, 10 links holding the less-used destinations, so the
sidebar stays scannable. The group is exported separately so the mobile
bottom navigation and the More menu can reuse the same list rather than
carrying their own copy.

## How the component is used

The app shell (`AppLayout`) renders this component in the sidebar on
desktop. On mobile the sidebar is not rendered; the bottom navigation
covers the primary links and the More menu covers the rest. The link
lists are the single source of truth for navigation: a link is added,
removed, or reordered here, not in each place that renders it.

## What to check before relying on this file

This file is a frozen Sol output. It shows the code as Sol returned it.
The landed code may have been corrected hands-on after it arrived — the
implementation report's Sol-call record notes that landed calls often
needed small corrections (a wrong field, a wrong type, a redundant map).
To see what actually shipped, read the sidebar component in the
repository, not this file.

## Where to look next

- `sol-prompt-sidebar-nav.md` (this folder) — the prompt that produced
  this output.
- `DESIGN-SPEC.md` (this folder) — the layout specification this
  navigation implements.
- `sol-output-design-spec.md` (this folder) — the design specification
  output, which wrongly says Receive is `ArrowDownLeft`.
- `README.md` (in `docs/archive/`) — correction L10, the Receive icon.
