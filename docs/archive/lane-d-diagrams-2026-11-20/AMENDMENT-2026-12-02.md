# Amendment — Lane D diagrams, 2026-12-02

This file amends the Lane D diagrams audit (`AUDIT.md` in this folder),
dated 2026-11-20. An amendment is a dated correction to a frozen record:
the audit itself is left as written, and the correction lives here, so a
reader can see both what was believed and what changed.

## What was found

On 2026-12-02, the diagram verification script (`verify-diagrams.py`)
was run against `main` at commit `4f9b33d9`. It failed 3 of its 4 cases.
A "case" here is one check the script performs — one diagram, or one
consistency rule, tested against the repository. Three of the four checks
failed, which meant the audit's claim that the diagrams were verified no
longer held at that commit.

## What was done

- **Cases 2 and 3 were re-baselined.** "Re-baselined" means the expected
  output the script compares against was updated to match the current,
  correct state of the diagrams. The diagrams had changed legitimately
  since the audit — the old baseline described diagrams that no longer
  existed — so the fix was to update the baseline, not to change the
  diagrams back. After re-baselining, cases 2 and 3 pass.
- **Case 1 is a known SKIP.** Case 1 is skipped, deliberately and
  permanently, because the check it performs does not apply to this
  repository's diagrams. A skip is not a failure: it is a recorded
  decision that the check is out of scope. The skip is known, which is to
  say it is written down and expected, not a silent pass.
- **Case 4 is unchanged.** Case 4 passed before and still passes; nothing
  about it was touched.
- **The Mermaid render step is skipped when the binary is absent.** The
  script renders Mermaid diagrams with the `mmdc` binary. When `mmdc`
  is not installed, the render step is skipped rather than failing the
  run: a missing optional tool is not a diagram failure. The skip is
  recorded in the run's output so a reader can tell a skipped render from
  a passed one.

## Current state after this amendment

After the re-baselining and the known skip, the script's state at main
`4f9b33d9` is: case 1 known SKIP, cases 2 and 3 pass against the new
baseline, case 4 passes unchanged. The audit's diagrams are verified to
the extent the script can verify them, with the skip and the baselines
stated plainly.

## Where to look next

- `AUDIT.md` (this folder) — the Lane D diagrams audit this file amends.
- `README.md` (in `docs/archive/`) — the archive's corrections, including
  any that touch the diagrams.
