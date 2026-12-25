#!/usr/bin/env node
// generate-llms-txt.mjs — generate apps/web/public/llms.txt + llms-full.txt.
//
// Bawa adopts llms.txt as the agent-readable map (Lane F teaching
// resource, adopted 2026-11-29 by the bughunt fix-phase Lane D (docs)).
// The files are GENERATED: never hand-edit them. Regenerate with
// `node scripts/generate-llms-txt.mjs` from the repo root; check
// freshness with `node scripts/generate-llms-txt.mjs --check`,
// which compares the generated output with the committed files
// instead of writing (CI runs --check).
//
// Output is deterministic: no timestamps, no commit hashes. Links are
// absolute GitHub blob URLs on the canonical branch
// `main` (the line the guide is written against; `panel-rebuild/token-gaps`
// is fully merged into `main` — re-pointed 2026-12-02, fix-audit-2 Lane A).
// llms-full.txt is the concatenation of the four highest-signal docs,
// each under a file marker, in read order.

import { readFileSync, writeFileSync, mkdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const BRANCH = "main";
const GH = `https://github.com/Pr3eve6ti2o/bawa/blob/${BRANCH}`;

const read = (rel) => readFileSync(join(root, rel), "utf8");

// Error-fix 2026-12-25: the Decisions range is derived from
// DECISIONS.md itself — the hardcoded §1–§140 went stale as
// sections were added (§176 by 2026-12-25).
const decisionsMaxSection = Math.max(
  ...[...read("docs/DECISIONS.md").matchAll(/^## §(\d+)/gm)].map((m) =>
    Number(m[1]),
  ),
);

const llmsTxt = `# Bawa

> Bawa is the AI Wallet Builder's wallet-engine and canonical-guide repository: one plain request should produce a real, buildable crypto wallet project. It is not a demonstrated full transaction wallet. Offline signing exists for 69 chains (65 EVM-transaction chains plus BTC, TRX, TON and SOL); mainnet Send broadcast is implemented for EVM chains behind the user's explicit Send tap, and Swap execution broadcasts signed STON.fi orders to TON mainnet. Watch-only is mainnet-only. Never describe documentation as implemented or untested features as working.

## Start here

- [AGENTS.md](${GH}/AGENTS.md): Repository instructions — read first. Honesty state, routing table, fixed policy, evidence vocabulary, definition of done.
- [Documentation index](${GH}/docs/index.md): The single entry point for Bawa documentation; Diátaxis map (tutorials, how-to, reference, explanation).
- [Build with prompts](${GH}/docs/BUILD-WITH-PROMPTS.md): The ordered copy-paste prompt sequence for building the web or Android wallet, with per-step inputs, expected outputs and gates. Start here to build.
- [Create-this spec](${GH}/docs/CREATE-THIS-SPEC.md): The canonical guide (§0–§33) — every capability as explicit, ordered, machine-readable instructions, each section traced to repo evidence. §32 covers payment pages (/pay) and the per-phrase API key (bwk_, HKDF-SHA256-derived, one per phrase); §33 covers the maturity ladder, hard rules and optional features.
- [Documentation system](${GH}/docs/DOCUMENTATION.md): How the docs are organised, written and checked (Diátaxis spine, context engineering, docs-as-code, the checks).

## Reference

- [WALLET_BUILDER.md](${GH}/WALLET_BUILDER.md): Route a request through the builder.
- [CONSTRAINTS.md](${GH}/CONSTRAINTS.md): The written quality bar. Do not weaken it to make a change pass.
- [Decisions](${GH}/docs/DECISIONS.md): Dated decision log (§1–§${decisionsMaxSection} and later dated notes).
- [Capability map](${GH}/docs/CAPABILITY-MAP.md): What the wallet can and cannot do, by capability.
- [Free or Paid guide](${GH}/docs/FREE-PAID-GUIDE.md): Free and Paid paths side by side for every chain and service — per-chain decision table for the 33 payable chains, copy-pasteable setup, and the BSC/Base lesson.
- [Testing guide](${GH}/docs/TESTING.md): Test commands, scope and dated verification records.
- [Style guide](${GH}/docs/STYLE-GUIDE.md): Bawa writing style (Google developer docs style guide, adapted to en-GB).

## How-to

- [Create the example web wallet](${GH}/docs/CREATE-EXAMPLE-WALLET.md): Install and build the example wallet on Node 22.
- [Send-flow reference](${GH}/docs/SEND-FLOW.md): The Send flow at AI-usable depth, including the live-send record (§11.7).
- [Android wallet skill](${GH}/.agents/skills/perfect-android-wallet/SKILL.md): Canonical Android build skill. The full Bawa Android wallet is in apps/android (merged 2026-12-24, com.bawa.wallet, 29 EVM built-ins plus custom networks); state/stack in [apps/android/README.md](${GH}/apps/android/README.md). docs/android-wallet/ANDROID-GUIDE.md is the historical starter guide.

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

// Phase 4, F-30: --check compares the generated output with the
// committed files instead of writing (CI runs this; a stale
// committed file fails the check rather than being silently
// rewritten by the check itself).
const checkMode = process.argv.slice(2).includes("--check");
const outDir = join(root, "apps/web/public");
const targets = [
  [join(outDir, "llms.txt"), llmsTxt],
  [join(outDir, "llms-full.txt"), llmsFull],
];
if (checkMode) {
  let stale = false;
  for (const [path, expected] of targets) {
    let actual;
    try {
      actual = readFileSync(path, "utf8");
    } catch {
      console.error(`llms-txt --check: ${path} is missing; run without --check to regenerate`);
      stale = true;
      continue;
    }
    if (actual !== expected) {
      console.error(`llms-txt --check: ${path} is stale; run node scripts/generate-llms-txt.mjs to regenerate`);
      stale = true;
    }
  }
  if (stale) process.exit(1);
  console.log("llms-txt --check: llms.txt and llms-full.txt are fresh");
} else {
  mkdirSync(outDir, { recursive: true });
  for (const [path, content] of targets) {
    writeFileSync(path, content);
    console.log(`wrote ${path} (${content.length} bytes)`);
  }
}
