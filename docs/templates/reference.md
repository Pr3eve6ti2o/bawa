# Reference: <subject>

> **Evidence:** _the label for this reference_ — see `AGENTS.md` §5.
> **Verified at commit:** _commit_ — the commit the facts below were
> checked against, with the date.

_Facts only. No procedure, no rationale — those live in the how-to and
explanation docs this page links to._

## How to use this template

Use this template when a reader needs to **look up a fact** — a value, a field, a limit, a default — and get back to work. A reference page is not read top to bottom; it is searched. That decides its shape: tables and short fact bullets, no narrative, no steps, no reasoning. Procedure lives in a [how-to](how-to.md) and rationale in an [explanation](explanation.md); this page links to both and duplicates neither, because a fact copied into two places will be updated in one of them and go stale in the other.

Fill in the two lines at the top before writing anything else. The **Evidence** line records which evidence label the page carries under `AGENTS.md` §5. The **Verified at commit** line records the exact commit the facts were checked against, with the date. Reference facts go stale silently — a default changes, a limit moves, a chain is added — so the commit line is what lets a later reader tell whether the table below is current or whether it needs re-checking against the code.

Every fact on the page carries its source: a file and line, or a commit. A fact without a source cannot be re-checked, and a reference that cannot be re-checked is a rumour with formatting.

## <Section>

| Field | Value |
| --- | --- |
| _Field_ | _Value_ |

Use a table when the facts are a set of named fields with values — one field per row, so a reader scanning for a name finds it in the left column. Where a field has a default, a unit, or a limit, the value column states all three: a bare number without its unit is a guess waiting to happen. Add a row per field; do not fold two fields into one row to save space.

## <Section>

- _Fact, with its source (file + line, or commit)._

Use a bullet list when the facts are a flat set that does not fit a field/value table — a list of supported values, a list of endpoints, a list of status codes. Each bullet is one fact with its source in the same bullet, not a paragraph away.

## What this does not do

- What this reference deliberately leaves out, and where that lives.

A reference page's scope is the subject in the title and nothing else. Name the neighbouring facts that live elsewhere and link to them, so a reader who looked here for the wrong thing leaves with the right link.

## Security note

<!-- Delete this section only if the subject touches no secret, no
network and no signing. Otherwise state the boundary here. -->

- _State the specific boundary for this subject._

If the subject touches a secret, a network, or signing, the boundary goes here. Delete the section only when none of the three apply.
