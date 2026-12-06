# Lane B multichain-registry evidence — 2026-11-20

This file is the index of the evidence Lane B produced on 2026-11-20 for
the multichain registry: the registry that records, for each chain, its
identifiers, derivation paths, recovery profiles, and capabilities. The
evidence files are the raw material behind the Lane B report
(`report-b.md` in this folder). This file tells you what each evidence
file is, so you can check a claim in the report against the data it rests
on.

## The evidence files

| File | What it is |
| --- | --- |
| `el-*.json` | Extracts from the ethereum-lists registry: the chain records Lane B used as a source for chain ids, names, and native currencies |
| `wc-registry-extract.json` | An extract from the Trust Wallet registry: the chain and token records Lane B used as a source |
| `probe-2026-11-20.jsonl` | The derivation probe log, 14 lines: one JSON object per line, recording each probe's inputs and outputs (see the report for the results) |
| `report-b.md` | The Lane B report itself: what the registry contains, how it was verified, and what is still open |
| `run-log-a.jsonl` … `run-log-e.jsonl` | The run logs for the lane's five runs (a through e): what ran, in what order, and what each run produced |

## How to use this evidence

The JSONL files (`.jsonl`) are one JSON object per line. Read them with a
JSON tool, not by eye: each line is a record, and the records are meant to
be counted and filtered, not read as prose. The probe log's 14 lines are
the 14 probes Lane B ran — each one deriving addresses from a mnemonic and
checking them against the expected values. The run logs a–e are the lane's
five runs in order; a run that appears in the report can be traced to its
log here.

## Provenance

All files in this folder were produced by Lane B on 2026-11-20, on the
multichain-registry work, and frozen as part of the archival programme.
They are evidence, not live data: the registry has grown since (from 13
chains to 87), and the extracts here describe the sources as they were on
that date. Do not use an extract here as a current source — use the
registry itself (`apps/web/src/wallet/chains.ts`) and its current sources.

## Where to look next

- `report-b.md` (this folder) — the Lane B report this evidence
  supports.
- `../programme-reports-2026-11-20/LANE-C-REPORT.md` — the Lane C
  requirements report, which verified the dependency files the registry
  rests on.
- `README.md` (in `docs/archive/`) — the archive's corrections.
