# Amendment (2026-12-02, fix-audit-3 C-M28)

The lane-D snapshots in this directory were the 2026-11-20 state of the four
embedded Mermaid diagrams. By 2026-12-02 the live docs had drifted and
`verify-diagrams.py` failed 3 of 4 cases at main `4f9b33d9`:

- Case 1 (`ARCHITECTURE.md` vs `repository-architecture-diagram-1.mmd`):
  the doc no longer carries any Mermaid fence — the diagram was removed from
  `ARCHITECTURE.md` after lane D. The snapshot is left as the 2026-11-20
  record; the checker now records this case as a known SKIP. The diagram is
  NOT re-added to the doc just to satisfy the checker.
- Case 2 (`docs/13-wallet-app-architecture/README.md` vs
  `web-wallet-components-diagram-2.mmd`): live block 4,955 chars vs archived
  4,236. Drift is real content change, not corruption: EVM broadcast live
  (first mainnet send 2026-11-29), swap/track/address-book/alerts screens,
  87 chains, password-only vault unlock, `balance-providers.ts` rename.
  The snapshot was re-baselined to the live block verbatim.
- Case 3 (`docs/12-chain-registry-and-assets/README.md` vs
  `chain-support-overview-diagram-3.mmd`): live block 1,650 chars vs
  archived 1,358. Drift is the token-gaps 87-chain registry (was the
  13-chain multichain-create state). The snapshot was re-baselined to the
  live block verbatim.
- Case 4 (`ai/request-routing.md` vs
  `one-prompt-wallet-build-workflow-diagram-4.mmd`): unchanged, 1,602 chars,
  still matches.

The original 2026-11-20 snapshots survive in git history (prior to the
re-baseline commit). The re-baselined snapshots are the new drift baseline:
the checker compares the live docs against them, so future drift fails the
check again instead of passing silently.

Checker change in the same commit: the `mmdc` render step is now skipped
(not failed) when the `mmdc` binary is absent — `/tmp/mmd` does not survive
VM restarts, so a fresh machine has no renderer. On a machine with `mmdc`
installed the render step still runs and must pass.
