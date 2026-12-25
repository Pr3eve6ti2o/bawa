import { test } from "node:test";
import assert from "node:assert/strict";
import { evaluateGate, evaluateWorkflowRun } from "./publish-gate.mjs";

const SHA = "a".repeat(40);
const run = (status, conclusion, extra = {}) => ({
  id: 1, name: "CI", path: ".github/workflows/ci.yml",
  head_sha: SHA, status, conclusion,
  created_at: "2026-12-25T00:00:00Z", ...extra,
});

test("success CI allows publish", () => {
  assert.equal(evaluateGate({ sha: SHA, runs: [run("completed", "success")] }).ok, true);
});
test("red CI refuses", () => {
  assert.equal(evaluateGate({ sha: SHA, runs: [run("completed", "failure")] }).ok, false);
});
test("in-progress CI refuses", () => {
  assert.equal(evaluateGate({ sha: SHA, runs: [run("in_progress", null)] }).ok, false);
  assert.equal(evaluateGate({ sha: SHA, runs: [run("queued", null)] }).ok, false);
});
test("cancelled CI refuses", () => {
  assert.equal(evaluateGate({ sha: SHA, runs: [run("completed", "cancelled")] }).ok, false);
});
test("missing CI refuses", () => {
  assert.equal(evaluateGate({ sha: SHA, runs: [] }).ok, false);
  assert.equal(evaluateGate({ sha: SHA, runs: [run("completed", "success", { head_sha: "b".repeat(40) })] }).ok, false);
});
test("invalid SHA refuses", () => {
  assert.equal(evaluateGate({ sha: "abc", runs: [run("completed", "success")] }).ok, false);
});
test("latest run decides: rerun success after failure allows", () => {
  const runs = [run("completed", "failure"),
    run("completed", "success", { id: 2, created_at: "2026-12-25T01:00:00Z" })];
  assert.equal(evaluateGate({ sha: SHA, runs }).ok, true);
});
test("workflow_run non-success refuses", () => {
  assert.equal(evaluateWorkflowRun({ sha: SHA, conclusion: "failure", headSha: SHA }).ok, false);
  assert.equal(evaluateWorkflowRun({ sha: SHA, conclusion: "success", headSha: "b".repeat(40) }).ok, false);
  assert.equal(evaluateWorkflowRun({ sha: SHA, conclusion: "success", headSha: SHA }).ok, true);
});
