# Sol output — revised AppLayout (failed, no emit)

This file records a Sol call that failed by not emitting code. The prompt
(`sol-prompt-app-layout.md` in this folder) asked Sol for a revised
`AppLayout` — the shell component that holds the sidebar and the
workspace — but did not paste the current `AppLayout` code into the
prompt. Sol responded by asking for the current file to be pasted, instead
of emitting the revised component.

## What was asked

The prompt asked for the revised AppLayout: the imports, the shell
structure, the sidebar, the workspace, the 480px narrow cap list, and
the acceptance criteria the revision had to meet. It asked in words,
without the code the revision had to start from.

## What came back

No code. Sol asked for the current AppLayout to be pasted in, so that it
could revise it. The call is recorded as failed-no-emit: the model ran,
produced a response, and the response contained no code — only the request
for the file.

## Why it matters

This failure is the lesson the lane recorded and that later lanes
re-learned twice (in the Fix Lane 3 programme, prompts p7 and p9 failed
the same way): a prompt that does not paste the exact current code fails
by asking for the file back. Every landed retry pasted the code in. The
lesson is preserved here, with the failed output, so that a later reader
can see the failure mode rather than only reading about it.

The AppLayout revision itself was done hands-on from the prompt spec and
verified first-hand. This file is the record of the failed call, not the
revision.

## Where to look next

- `sol-prompt-app-layout.md` (this folder) — the prompt that failed.
- `sol-output-sidebar-nav.md` (this folder) — the sidebar navigation
  code that landed (its retry pasted the code in).
- `DESIGN-SPEC.md` (this folder) — the layout specification the
  AppLayout revision implements.
