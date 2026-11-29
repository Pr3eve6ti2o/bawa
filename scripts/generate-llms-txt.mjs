#!/usr/bin/env node
// generate-llms-txt.mjs — generate apps/web/public/llms.txt + llms-full.txt.
//
// Bawa adopts llms.txt as the agent-readable map (Lane F teaching
// resource, adopted 2026-11-29 by the bughunt fix-phase Lane D (docs)).
// The files are GENERATED: never hand-edit them. Regenerate with
// `node scripts/generate-llms-txt.mjs` from the repo root; CI checks
// they are fresh (`git diff --exit-code` after regenerating).
//
// Output is deterministic: no timestamps, no commit hashes. Links are
// absolute GitHub blob URLs on the canonical branch
// `panel-rebuild/token-gaps` (the line the guide is written against).
// llms-full.txt is the concatenation of the four highest-signal docs,
// each under a file marker, in read order.

import { readFileSync, writeFileSync, mkdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const BRANCH = "panel-rebuild/token-gaps";
const GH = `https://github.com/Pr3eve6ti2o/bawa/blob/${BRANCH}`;

const read = (rel) => readFileSync(join(root, rel), "utf8");

const llmsTxt = `# Bawa

> Bawa is the AI Wallet Builder's wallet-engine and canonical-guide repository: one plain request should produce a real, buildable crypto wallet project. It is not a demonstrated full transaction wallet. Offline signing exists for BTC/ETH/TRX/TON/SOL plus 61 EVM chains; mainnet broadcast is implemented for EVM chains behind the user's explicit Send-now tap. Watch-only is mainnet-only. Never describe documentation as implemented or untested features as working.

## Start here

- [AGENTS.md](${GH}/AGENTS.md): Repository instructions — read first. Honesty state, routing table, fixed policy, evidence vocabulary, definition of done.
- [Documentation index](${GH}/docs/index.md): The single entry point for Bawa documentation; Diátaxis map (tutorials, how-to, reference, explanation).
- [Create-this spec](${GH}/docs/CREATE-THIS-SPEC.md): The canonical guide (§0–§25) — every capability as explicit, ordered, machine-readable instructions, each section traced to repo evidence.
- [Documentation system](${GH}/docs/DOCUMENTATION.md): How the docs are organised, written and checked (Diátaxis spine, context engineering, docs-as-code, the checks).

## Reference

- [WALLET_BUILDER.md](${GH}/WALLET_BUILDER.md): Route a request through the builder.
- [CONSTRAINTS.md](${GH}/CONSTRAINTS.md): The written quality bar. Do not weaken it to make a change pass.
- [Decisions](${GH}/docs/DECISIONS.md): Dated decision log (§1–§70 and later dated notes).
- [Capability map](${GH}/docs/CAPABILITY-MAP.md): What the wallet can and cannot do, by capability.
- [Testing guide](${GH}/docs/TESTING.md): Test commands, scope and dated verification records.
- [Style guide](${GH}/docs/STYLE-GUIDE.md): Bawa writing style (Google developer docs style guide, adapted to en-GB).

## How-to

- [Create the example web wallet](${GH}/docs/CREATE-EXAMPLE-WALLET.md): Install and build the example wallet on Node 22.
- [Send-flow reference](${GH}/docs/SEND-FLOW.md): The Send flow at AI-usable depth, including the live-send record (§11.7).
- [Android guide](${GH}/docs/android-wallet/ANDROID-GUIDE.md): The Android wallet how-to guide (Sections A–K).

## Optional

- [llms-full.txt](/bawa/llms-full.txt): The full text of AGENTS.md, docs/index.md, docs/DOCUMENTATION.md and docs/STYLE-GUIDE.md in one file, in read order.
`;

const fullParts = [
  ["AGENTS.md", read("AGENTS.md")],
  ["docs/index.md", read("docs/index.md")],
  ["docs/DOCUMENTATION.md", read("docs/DOCUMENTATION.md")],
  ["docs/STYLE-GUIDE.md", read("docs/STYLE-GUIDE.md")],
];
const llmsFull = fullParts
  .map(([name, body]) => `<!-- BEGIN ${name} -->\n${body.trimEnd()}\n<!-- END ${name} -->`)
  .join("\n\n") + "\n";

const outDir = join(root, "apps/web/public");
mkdirSync(outDir, { recursive: true });
writeFileSync(join(outDir, "llms.txt"), llmsTxt);
writeFileSync(join(outDir, "llms-full.txt"), llmsFull);
console.log(`wrote ${join(outDir, "llms.txt")} (${llmsTxt.length} bytes)`);
console.log(`wrote ${join(outDir, "llms-full.txt")} (${llmsFull.length} bytes)`);
