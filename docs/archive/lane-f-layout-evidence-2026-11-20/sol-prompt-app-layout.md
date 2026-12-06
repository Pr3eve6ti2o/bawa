# Sol prompt — revised AppLayout

This file is the prompt Lane F sent to Sol on 2026-11-20, asking for a
revised `AppLayout` — the shell component that holds the sidebar and the
workspace. It is preserved as sent, so a reader can see exactly what Sol
was asked, and why the call failed.

## What the prompt asked for

The prompt asked for the revised AppLayout: the imports, the shell
structure, the sidebar, the workspace, the 480px narrow cap list, and the
acceptance criteria the revision had to meet. It described the layout in
words — the 224px sidebar, the content caps of 1024px and 1152px, the
narrow cap below 480px — and asked Sol to produce the revised component
from that description.

## What the prompt did not do

It did not paste the current `AppLayout` code into the prompt. That is the
whole failure: without the code, Sol could not revise it, and responded by
asking for the current file to be pasted (see `sol-output-app-layout.md`
in this folder, which records the failed-no-emit).

## The lesson

A prompt that does not paste the exact current code fails by asking for
the file back. Every landed retry pasted the code in — the sidebar-nav
retry in this folder did exactly that, and landed. The lesson was
re-learned twice in the Fix Lane 3 programme (prompts p7 and p9 failed
the same way) before it stuck as a standing rule: paste the code, then
ask for the change.

## The acceptance criteria the prompt stated

- The shell renders the 224px sidebar and the workspace with the content
  caps (1024px / 1152px).
- The narrow cap applies below 480px, for every element in the cap list.
- The workspace scrolls independently of the sidebar.
- The component typechecks and the existing tests pass.

The AppLayout revision itself was done hands-on from this prompt's spec
and verified first-hand. This file is the prompt, not the revision.

## Where to look next

- `sol-output-app-layout.md` (this folder) — the failed response.
- `sol-prompt-sidebar-nav.md` (this folder) — the prompt that pasted
  the code in and landed.
- `DESIGN-SPEC.md` (this folder) — the layout specification the
  AppLayout revision implements.
