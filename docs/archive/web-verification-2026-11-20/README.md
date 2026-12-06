# Web verification evidence — 2026-11-19/20

This file is the index of the web verification evidence frozen on
2026-11-19/20: the reports that prove the web wallet works, lane by lane,
check by check. The verification programme tested the wallet in six
verifies (A–F), rebuilt it in three fix lanes, and recorded the whole
thing in the implementation report. This file tells you what each evidence
file is, so you can find the proof for any claim about the wallet as it
stood then.

## Contents

- [What the verification proved](#what-the-verification-proved)
- [The files](#the-files)
- [Known corrections](#known-corrections)
- [How to read this evidence](#how-to-read-this-evidence)

## What the verification proved

The verification programme proved, hands-on and against the live network
where the claim required it, that the web wallet:

- **Builds and tests (Verify A).** The build passes, the typecheck passes,
  and the test suite passes.
- **Derives correctly (Verify B).** Wallet creation, recovery, and
  derivation reproduce the published vectors.
- **Produces valid mainnet addresses (Verify C).** The addresses are
  valid, checksummed, and on the right network — checked three ways each.
- **Reads real balances and history (Verify D).** Balances and history come
  from live mainnet endpoints and are cross-checked against a second source.
- **Signs offline and verifies (Verify E).** Transactions are constructed
  and signed offline for all four chains, and the signatures verify.
- **Keeps secrets out of requests, logs, and storage (Verify F).** No
  mnemonic, seed, or private key appears in any request, log, or plaintext
  storage.

Each verify is a separate report in this folder. Each one says PASS or
FAIL, and each one records its evidence — the commands, the outputs, and
the dates — so the verdict can be re-checked.

## The files

| File | What it is |
| --- | --- |
| `implementation-report.md` | The final implementation report (§7): the diagnosis, the rebuild lane by lane, the §6 verification items, the boundary, the remaining risks, and the Sol call counts |
| `rebuild-evidence.md` | The Fix Lane 3 rebuild evidence: the capability registry, the pinned recovery profiles, the Phase 0–1 verifications, the SDK pick, the working generation proof, and the Phase 2–5 verifications |
| `verify-a-build.md` | Verify A: build and tests at `fe6fd76` — PASS |
| `verify-b-derive.md` | Verify B: creation, recovery, and derivation at `fe6fd76` — PASS |
| `verify-c-addrs.md` | Verify C: valid mainnet addresses — PASS |
| `verify-d-balances.md` | Verify D: read-only mainnet balances and history — PASS |
| `verify-e-sign.md` | Verify E: offline construction, signing, and verification — PASS |
| `verify-f-secrets.md` | Verify F: no secrets in requests, logs, or plaintext storage — PASS |

## Known corrections

The corrections that touch this folder are recorded in the archive's
README (`docs/archive/README.md`), entries L1–L4 and L6–L8, and in the
amendment notes attached to the affected files. The ones a reader of this
folder is most likely to trip over:

- **L1 — Verify F hit count.** `verify-f-secrets.md` says the secrets
  grep found 196 hits in 24 files. The correct file count is 22, not 24.
  The hit count and the classification (zero leaks) are unchanged.
- **L2 — Verify F mislabelled block.** A grep output block in
  `verify-f-secrets.md` is mislabelled: it shows the secrets grep's
  results under a heading that says it is the fetch-site grep.
- **L3 — JS chunk size.** The implementation report says 3,770.40 kB;
  another note says 3,772.36 kB. The correct figure is 3,770.40 kB.
- **L4 — EIP-155 yParity formula.** The correct formula is
  yParity = v − 35 − 2 × chainId.
- **Rebuild evidence, §6 item 9.** The file count is wrong: it says 22
  test files where the implementation report says 29. The correct count
  is 29 (counted first-hand from `fe6fd76`). The amendment at the end of
  `rebuild-evidence.md` records this.

## How to read this evidence

Read the implementation report first: it is the narrative — the diagnosis,
the rebuild, and the verification items with their evidence. Then read the
verify reports for the detail behind any item: each verify report is the
proof for one claim, with its commands and outputs. Read the rebuild
evidence for the lane-by-lane record of how the wallet was rebuilt to pass
the verifies. And check the corrections above before citing any number:
the frozen files contain the errors the corrections record, and a
citation that repeats a corrected error is a citation of a known mistake.

All six verifies passed. That is the headline. The evidence below is the
proof, and the corrections above are the proof's own corrections.

## Where to look next

- `implementation-report.md` (this folder) — start here.
- `README.md` (in `docs/archive/`) — the full corrections list.
- `../programme-reports-2026-11-20/FINAL-REPORT.md` — the programme
  this verification belonged to.
- `apps/web/README.md` — the current state of the web wallet.
