# Explanation: <concept>

> **Evidence:** _the label for this explanation_ — see `AGENTS.md` §5.
> **Verified at commit:** _commit_ — the commit the claims below were
> checked against, with the date.

_One paragraph: what this concept is and why it matters here._

## How to use this template

Use this template when a reader needs to **understand** something — why a decision was made, why a mechanism works the way it does, what the trade-offs are — rather than to **do** something. If the reader's goal is to run a procedure, use [how-to.md](how-to.md) instead; if the goal is to look up a fact, use [reference.md](reference.md); if the goal is to learn by doing from scratch, use [tutorial.md](tutorial.md). One page, one reader, one purpose: an explanation never also teaches the procedure.

Before you write, fill in the two lines at the top. The **Evidence** line records which evidence label the page carries under `AGENTS.md` §5 — the vocabulary that says whether the claims below were verified by running something or only documented. The **Verified at commit** line records the exact commit the claims were checked against, with the date, so a later reader can tell whether the explanation still matches the code. An explanation with no commit is a claim nobody can check; an explanation with a stale commit is a claim that may have quietly become wrong.

## Why it is this way

_Context, constraints and the reasoning behind the decision. Link the
decision record (`docs/DECISIONS.md` §N) rather than copying it._

Write this section as reasoning, not as a repeat of the opening paragraph. State the constraints that forced the choice, the options that were genuinely available, and why the chosen one wins under those constraints. When a decision record already exists, link to its section (`docs/DECISIONS.md` §N) instead of copying the reasoning here — two copies of the same reasoning will drift apart, and the decision record is the one that gets updated. If no decision record exists and the reasoning is load-bearing, write the record first, then link it.

## Alternatives considered

- _Alternative_ — why it was not chosen (one line each).

List only alternatives that were actually considered, with the specific reason each one lost. A one-line reason that names the failing constraint ("needs a paid key; the free path has no key") is useful; a vague reason ("too complex") is not, because the next reader cannot tell whether the constraint still holds. If an alternative was never considered, do not invent one for symmetry — an empty list with a sentence saying so is more honest.

## What this does not do

- What this explanation deliberately leaves out, and where that lives.

Scope is part of the explanation. Name the neighbouring questions this page does not answer, and point at the page that does — a reader who followed a link here and finds the wrong scope should leave with the right link, not a dead end.

## Security note

<!-- Delete this section only if the concept touches no secret, no
network and no signing. Otherwise state the boundary here. -->

- _State the specific boundary for this concept._

The security note is not optional decoration: if the concept touches a secret (a mnemonic, a private key, a seed), a network (an RPC endpoint, a provider API), or signing (any step that authorises movement of funds), the boundary goes here — what must never be pasted, committed, sent, or logged. Delete the section only when none of the three apply, and only then.
