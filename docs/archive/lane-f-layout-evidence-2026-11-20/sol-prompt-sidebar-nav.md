# Sol prompt — sidebar navigation code (`sidebar-nav.tsx`)

This file is the prompt Lane F sent to Sol on 2026-11-20, asking for the
sidebar navigation component. It is preserved as sent, so a reader can
see exactly what Sol was asked, and can judge the output
(`sol-output-sidebar-nav.md` in this folder) against the asking.

## What the prompt asked for

The prompt asked for the `sidebar-nav.tsx` component: the sidebar's
navigation for the desktop shell. It specified:

- **14 links, with icons.** The main navigation list, in order, each with
  its Lucide icon. The list is the sidebar's content: Home, Assets,
  Receive, Send, Activity, Swap, Buy, Settings, Security, Wallet
  management, Network, Alerts, Help, and More.
- **Receive keeps `ArrowDownToLine`.** The prompt states this explicitly:
  the Receive link's icon is `ArrowDownToLine`, and it is not to be
  changed. This is the instruction the design-spec output in this folder
  broke (it says `ArrowDownLeft`), and the instruction this prompt's
  output followed.
- **`MORE_LINKS` export.** The "More" group's 10 links are exported as
  `MORE_LINKS`, separately from the main list, so the mobile navigation
  and the More menu can reuse the same list.
- **Acceptance criteria.** The component renders the 14 links with their
  icons in the 224px sidebar, the More group holds its 10 links, the
  lists are exported for reuse, and the component typechecks with the
  existing tests passing.

## What the prompt did

Unlike the app-layout prompt in this folder, this prompt pasted the
current code in. That is why it landed: Sol had the file to revise,
rather than a description to guess from. The contrast between the two
prompts is the lesson this folder preserves — paste the code, then ask
for the change.

## What came back

`sol-output-sidebar-nav.md` in this folder. The output defines
`SIDEBAR_LINKS` (14 links, Receive with `ArrowDownToLine`) and
`MORE_LINKS` (10 links), and was used as the basis for the sidebar
navigation as landed. The landed code may have been corrected hands-on
after it arrived; to see what shipped, read the component in the
repository.

## Where to look next

- `sol-output-sidebar-nav.md` (this folder) — the output.
- `sol-prompt-app-layout.md` (this folder) — the prompt that did not
  paste the code and failed.
- `DESIGN-SPEC.md` (this folder) — the layout specification this
  navigation implements.
- `README.md` (in `docs/archive/`) — correction L10, the Receive icon.
