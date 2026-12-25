// publish-gate.mjs — structural publish gate: refuse to publish unless
// CI for the exact commit being published has completed successfully.
// Red, in-progress, queued, cancelled, missing or unverifiable CI all
// refuse (exit 1). Fail-closed: any error refuses.
//
// Usage:
//   node scripts/publish-gate.mjs --sha <40-hex> [--repo owner/name]
// Env: GITHUB_TOKEN (optional for public repo; required in Actions),
//      GITHUB_REPOSITORY (owner/name), PUBLISH_SHA.
// In the publish workflow (workflow_run) the triggering CI run's
// conclusion/head_sha are passed via CI_CONCLUSION / CI_HEAD_SHA and
// checked first, then re-verified against the API for the same SHA.
import { pathToFileURL } from "node:url";

export function evaluateGate({ sha, runs }) {
  if (!/^[0-9a-f]{40}$/i.test(sha ?? "")) {
    return { ok: false, reason: "missing or invalid publish SHA" };
  }
  const ci = (runs ?? []).filter(
    (r) => r.head_sha?.toLowerCase() === sha.toLowerCase() &&
      (r.name === "CI" || r.path === ".github/workflows/ci.yml"));
  if (ci.length === 0) {
    return { ok: false, reason: `no CI run found for ${sha.slice(0, 8)}` };
  }
  // Latest run per workflow decides; any non-success refuses.
  const latest = ci.sort((a, b) =>
    String(b.created_at).localeCompare(String(a.created_at)))[0];
  if (latest.status !== "completed") {
    return { ok: false, reason: `CI ${latest.status} for ${sha.slice(0, 8)} — refusing to publish` };
  }
  if (latest.conclusion !== "success") {
    return { ok: false, reason: `CI conclusion=${latest.conclusion} for ${sha.slice(0, 8)} — refusing to publish` };
  }
  return { ok: true, reason: `CI success for ${sha.slice(0, 8)} (run ${latest.id})` };
}

export function evaluateWorkflowRun({ sha, conclusion, headSha }) {
  if (!conclusion && !headSha) return { ok: true, reason: "no workflow_run context" };
  if (headSha && sha && headSha.toLowerCase() !== sha.toLowerCase()) {
    return { ok: false, reason: "workflow_run head_sha does not match publish SHA" };
  }
  if (conclusion !== "success") {
    return { ok: false, reason: `workflow_run conclusion=${conclusion} — refusing to publish` };
  }
  return { ok: true, reason: "workflow_run conclusion=success" };
}

async function main() {
  const args = process.argv.slice(2);
  const get = (flag) => {
    const i = args.indexOf(flag);
    return i >= 0 ? args[i + 1] : undefined;
  };
  const sha = get("--sha") ?? process.env.PUBLISH_SHA ?? process.env.CI_HEAD_SHA;
  const repo = get("--repo") ?? process.env.GITHUB_REPOSITORY ?? "Pr3eve6ti2o/bawa";

  const wr = evaluateWorkflowRun({
    sha, conclusion: process.env.CI_CONCLUSION, headSha: process.env.CI_HEAD_SHA,
  });
  if (!wr.ok) { console.error(`publish-gate: REFUSED — ${wr.reason}`); process.exit(1); }

  let runs;
  try {
    const headers = { accept: "application/vnd.github+json" };
    if (process.env.GITHUB_TOKEN) headers.authorization = `Bearer ${process.env.GITHUB_TOKEN}`;
    const res = await fetch(
      `https://api.github.com/repos/${repo}/actions/workflows/ci.yml/runs?head_sha=${sha}&per_page=20`,
      { headers });
    if (!res.ok) throw new Error(`GitHub API ${res.status}`);
    runs = (await res.json()).workflow_runs;
  } catch (e) {
    console.error(`publish-gate: REFUSED — cannot verify CI (${e.message})`);
    process.exit(1);
  }
  const verdict = evaluateGate({ sha, runs });
  if (!verdict.ok) { console.error(`publish-gate: REFUSED — ${verdict.reason}`); process.exit(1); }
  console.log(`publish-gate: OK — ${verdict.reason}`);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  await main();
}
