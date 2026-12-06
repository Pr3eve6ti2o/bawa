# token-ui — vendored components

This file records the provenance of the UI components vendored into the
web wallet from token-ui. "Vendored" means the components were copied into
this repository, rather than installed as a dependency: Bawa owns its copy
now, upstream changes do not flow in automatically, and any change to a
vendored component is a change to Bawa's code.

## Source

- **Project:** token-ui
- **Licence:** MIT
- **Vendored commit:** `6380d5d4…` (2026-05-14)
- **Components copied:** 65

The vendored commit is the exact upstream state the copy was taken from.
If a component's behaviour needs checking against its origin, that commit
is the reference — not the current upstream, which has moved on.

## What was removed

12 components were removed on 2026-11-23. They were removed because the
wallet did not use them, and an unused vendored component is a liability:
it is code Bawa owns, must keep building, and must keep secure, for no
benefit. The removals are recorded here so a later reader does not
re-vendor them thinking they were merely forgotten.

## Current state

Verified first-hand against the code at main `5937f5d4`: **22 components**
remain in `src/ui/components/`, and the `hooks/` directory is gone (it was
removed with the components that used it). The count was 21 at
2026-11-28; the 22nd component was added since. The current components
are:

address-identicon, alert, asset-row, badge, button, card, checkbox,
copy-button, dialog, icons, inline-copy-button, input, label, loading,
number-ticker, recovery-phrase-grid, skeleton, sonner, step-card, switch,
tabs, toast.

## Rules for working with vendored components

- **Do not re-vendor a removed component without a reason.** The 12
  removals were deliberate. If a removed component is needed again, record
  why, and re-vendor it from the pinned commit above — not from current
  upstream, which may have changed its API.
- **Do not hand-edit a component to match upstream.** A vendored
  component is Bawa's code now. Change it when Bawa needs the change, and
  record the change as a Bawa change, not as an upstream sync.
- **New components go through the same judgement.** A new component
  belongs in the vendored set only if the wallet uses it; an unused
  component is removed, as the 12 above were.
- **The count in this file is a fact, not a target.** If the component
  count changes, update the count here and date the update. A stale count
  is worse than no count, because it tells a reader the set is stable
  when it is not.
