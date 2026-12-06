# Tutorial: <title>

> **Evidence:** `DOCUMENTED_NOT_TESTED` (until the steps below have been
> run end to end and the run is recorded — then update this line).
> **Verified at commit:** _not run yet_ — record the commit, the runner
> and the result when you run it.

_What the reader will have at the end, in one sentence._

## How to use this template

Use this template when a reader is **learning by doing from scratch** — they have nothing yet and will have a working result by the end. A tutorial differs from a [how-to](how-to.md) in its reader: the how-to reader already knows why and just needs the steps, while the tutorial reader is new and needs the goal, the prerequisites, and a check at the end that proves the result is real. If the reader already has a working setup and needs one task done, write a how-to instead; if the reader needs to understand why something works, write an [explanation](explanation.md).

The two lines at the top are the honesty mechanism. A tutorial starts life as `DOCUMENTED_NOT_TESTED` — written but never run end to end — and that label stays until someone runs every step, in order, from a clean starting point, and records the commit, the runner, and the result in the **Verified at commit** line. Under `AGENTS.md` §5, `DOCUMENTED_NOT_TESTED` means "documented design or procedure without execution evidence". A tutorial that was never run is the most dangerous kind of untested doc, because its reader is the least able to tell where it went wrong — so the label matters here more than anywhere else.

## What you need

- Prerequisite 1 (with the exact version or path).
- Prerequisite 2.

List everything the reader must have before step 1, with the exact version or path — not "Node" but "Node 22", not "the repository" but the path to it. A prerequisite discovered in step 3 is a tutorial that wastes the reader's time; a prerequisite stated up front with its version lets the reader check in one minute whether they can start at all. If a prerequisite is itself a procedure, link to its how-to rather than pasting the steps here.

## Steps

### 1. <First thing>

Do this. State the exact command, file or button.

Expected result: _what the reader should see_ (exit code, output,
screen state).

### 2. <Second thing>

Do this.

Expected result: _what the reader should see_.

Number the steps in the order they run, one numbered subsection per step, so a reader can link to step 2 from anywhere. Each step states the exact command, file, or button, and the **Expected result** line states what the reader should see — exit code, output, or screen state — so a wrong result is detectable at that step, not three steps later. Show the real output where it fits; where output is long, show the lines that prove success and say how many lines there are in total. Keep each step to one action: if a step does two things, it is two steps.

## Check your work

- How the reader confirms the end state (command + expected output).
- What "done" looks like, in one line.

The check is the part that proves the tutorial worked. Give the reader a command and its expected output — or a screen state to look for — that distinguishes "finished correctly" from "finished without an error message". End with one line stating what "done" looks like, so the reader knows whether to stop or keep debugging.

## What this does not do

- What the tutorial deliberately leaves out, and where that lives.

Name the neighbouring work this tutorial does not cover and where it lives, so a reader who finishes and wants more leaves with the right link instead of improvising the next step.

## Security note

<!-- Delete this section only if the tutorial touches no secret, no
network and no signing. Otherwise state the boundary here: what must
never be pasted, committed or sent. -->

- Never paste a real mnemonic, private key or production xpub here.
- _State the specific boundary for this tutorial._

This section is never deleted from a tutorial that touches a wallet: a tutorial reader is the most likely person in the whole documentation set to paste a real secret into a command, a file, or a chat message while following along. The first bullet is fixed — real mnemonics, private keys, and production extended public keys never appear in a tutorial — and the second bullet states the boundary specific to this tutorial: what must never be pasted, committed, or sent while following these steps.
