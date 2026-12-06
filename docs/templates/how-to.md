# How to <accomplish one task>

> **Evidence:** `DOCUMENTED_NOT_TESTED` (until the steps below have been
> run and the run is recorded — then update this line).
> **Verified at commit:** _not run yet_ — record the commit, the runner
> and the result when you run it.

_One sentence: the task, and when you need it._

## How to use this template

Use this template when a reader needs to **accomplish one task** and already knows why — the procedure, nothing else. If the reader needs the reasoning behind the steps, that belongs in an [explanation](explanation.md) this page links to, not inline here; if the reader is learning from scratch, use a [tutorial](tutorial.md); if the reader needs facts to look up, use a [reference](reference.md). One task per page: if the procedure forks into two different tasks halfway through, split it into two how-tos and link between them.

The two lines at the top are the honesty mechanism. A how-to starts life as `DOCUMENTED_NOT_TESTED` — the steps are written down but nobody has run them — and that label stays until someone runs the steps end to end and records the commit, the runner, and the result in the **Verified at commit** line. Under `AGENTS.md` §5, `DOCUMENTED_NOT_TESTED` means "documented design or procedure without execution evidence", and a reader who sees it knows to run the steps carefully rather than trusting them blindly. Never remove the label on the strength of reading the steps through; only a run removes it.

## Steps

1. **<Step>.** Exact command, file or button.
   Expected result: _what you should see_.
2. **<Step>.** Exact command, file or button.
   Expected result: _what you should see_.

Number the steps in the order they run. Each step names the exact command, file, or button — never "open the settings" when the setting has a name, and never a bare command without the directory it runs in when the directory matters. The **Expected result** line after each step is what makes the procedure checkable: the exit code, the output line, or the screen state the reader should see. If the reader's result differs, they know immediately, at that step, instead of discovering three steps later that something silently went wrong. Show the real output where it fits; where output is long, show the lines that prove success and say how many lines there are in total.

## If it fails

- _Symptom_ → _cause_ → _fix_. One bullet per known failure, each
  verified (not guessed).

One bullet per failure that has actually been seen, in symptom → cause → fix order: what the reader sees, why it happens, and the exact command or change that fixes it. Only list failures that have been verified by reproducing them — a guessed fix in this section is worse than no entry, because a reader will follow it during an incident. If a failure is known but its cause is not yet proven, say so in the bullet rather than presenting a guess as a fix.

## What this does not do

- What this how-to deliberately leaves out, and where that lives.

Name what is out of scope and where it lives, so a reader who needs the neighbouring task does not improvise it from this page's steps.

## Security note

<!-- Delete this section only if the task touches no secret, no network
and no signing. Otherwise state the boundary here. -->

- _State the specific boundary for this task._

If the task touches a secret, a network, or signing, the boundary goes here — what must never be pasted, committed, sent, or logged while following these steps. Delete the section only when none of the three apply.
