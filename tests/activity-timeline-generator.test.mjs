// Tests for apps/web/scripts/generate-activity-timeline.mjs (Lane H).
// The generator reads git history and emits the bundled timeline data;
// these tests pin its parsing, labelling and determinism on a small
// hand-written fixture log, so a change to the rules fails here first
// instead of silently reshaping the shipped timeline.
import { describe, it } from "node:test";
import assert from "node:assert/strict";
import {
  aggregateDays,
  buildTimeline,
  deriveLabel,
  parseGitLog,
  renderModule,
} from "../apps/web/scripts/generate-activity-timeline.mjs";

const RS = "\x1e";
const US = "\x1f";
const HASH_A = "a".repeat(40);
const HASH_B = "b".repeat(40);
const HASH_C = "c".repeat(40);
const HASH_D = "d".repeat(40);

// One record: separator, hash, date, subject, then numstat lines.
function record(hash, date, subject, numstat = "") {
  return `${RS}${US}${hash}${US}${date}${US}${subject}\n${numstat}`;
}

const FIXTURE_LOG =
  record(
    HASH_A,
    "2026-11-17",
    "DA-012: wire post-sign verification into the EVM send flow",
    "10\t2\tapps/web/src/screens/send-review.tsx\n4\t1\tapps/web/src/wallet/signing-intent.ts\n",
  ) +
  record(
    HASH_B,
    "2026-11-17",
    "Swap: fix STON.fi quote when the pool is empty",
    "3\t0\tapps/web/src/wallet/stonfi-quotes.ts\n-\t-\tapps/web/src/assets/logo.png\n",
  ) +
  record(HASH_C, "2026-11-18", "Merge panel-rebuild/token-gaps into main") +
  record(
    HASH_D,
    "2026-11-18",
    "Merge Lane F: subfolder READMEs refresh",
    "1\t1\tapps/web/README.md\n",
  );

describe("generate-activity-timeline — parseGitLog", () => {
  it("parses commits, numstat lines and binary files", () => {
    const commits = parseGitLog(FIXTURE_LOG);
    assert.equal(commits.length, 4);
    assert.equal(commits[0].hash, HASH_A);
    assert.equal(commits[0].date, "2026-11-17");
    assert.equal(
      commits[0].subject,
      "DA-012: wire post-sign verification into the EVM send flow",
    );
    assert.deepEqual(commits[0].files, [
      { path: "apps/web/src/screens/send-review.tsx", insertions: 10, deletions: 2 },
      { path: "apps/web/src/wallet/signing-intent.ts", insertions: 4, deletions: 1 },
    ]);
    // Binary file: counts as a changed file with zero lines.
    assert.deepEqual(commits[1].files[1], {
      path: "apps/web/src/assets/logo.png",
      insertions: 0,
      deletions: 0,
    });
    // Merge commit: no numstat lines at all.
    assert.deepEqual(commits[2].files, []);
  });

  it("rejects a bad hash, a bad date and a malformed numstat line", () => {
    assert.throws(
      () => parseGitLog(record("xyz", "2026-11-17", "Something")),
      /40-character commit hash/,
    );
    assert.throws(
      () => parseGitLog(record(HASH_A, "17 Nov 2026", "Something")),
      /expected an ISO date/,
    );
    assert.throws(
      () =>
        parseGitLog(
          record(HASH_A, "2026-11-17", "Something", "not-a-numstat-line\n"),
        ),
      /malformed numstat line/,
    );
  });
});

describe("generate-activity-timeline — deriveLabel", () => {
  it("classifies specific features before generic buckets", () => {
    assert.equal(
      deriveLabel("DA-012: wire post-sign verification into the EVM send flow"),
      "Audit fixes",
    );
    assert.equal(deriveLabel("Swap: fix STON.fi quote"), "Swap");
    assert.equal(deriveLabel("QR card: template picker"), "QR cards");
    assert.equal(deriveLabel("README Showcase round 5: hero fix"), "Documentation");
    assert.equal(
      deriveLabel("Documentation fixes: apply all 200 audit findings"),
      "Documentation",
    );
    assert.equal(
      deriveLabel("Lane F: template-aware app shell tests"),
      "Tests",
    );
  });

  it("classifies merges on what was merged, and bare merges as Merge", () => {
    assert.equal(
      deriveLabel("Merge Lane F: subfolder READMEs refresh"),
      "Documentation",
    );
    assert.equal(
      deriveLabel("Merge panel-rebuild/token-gaps into main"),
      "Merge",
    );
  });

  it("falls back to the cleaned subject, truncated at a word boundary", () => {
    assert.equal(
      deriveLabel("write-access probe (delete after)"),
      "write-access probe (delete after)",
    );
    assert.equal(
      deriveLabel("feat: add AI entry and routing layer (Phase 2)"),
      "add AI entry and routing layer (Phase 2)",
    );
    assert.equal(
      deriveLabel(
        "Lane X: a very long unclassified subject that keeps going past the limit",
      ),
      "a very long unclassified subject that keeps…",
    );
  });
});

describe("generate-activity-timeline — aggregateDays", () => {
  it("aggregates per day, ascending, with distinct files and top labels", () => {
    const days = aggregateDays(parseGitLog(FIXTURE_LOG));
    assert.deepEqual(
      days.map((day) => day.date),
      ["2026-11-17", "2026-11-18"],
    );
    const first = days[0];
    assert.equal(first.commits, 2);
    assert.equal(first.filesChanged, 4);
    assert.equal(first.insertions, 17);
    assert.equal(first.deletions, 3);
    assert.deepEqual(first.labels, [
      { label: "Audit fixes", commits: 1 },
      { label: "Swap", commits: 1 },
    ]);
    const second = days[1];
    assert.equal(second.commits, 2);
    assert.equal(second.filesChanged, 1);
    assert.deepEqual(second.labels, [
      { label: "Documentation", commits: 1 },
      { label: "Merge", commits: 1 },
    ]);
  });

  it("keeps at most four labels per day, most commits first, ties alphabetical", () => {
    const subjects = [
      "Swap: one",
      "Swap: two",
      "QR card: one",
      "Android app: one",
      "Docs: one",
      "Tests: one",
    ];
    const log = subjects
      .map((subject, index) =>
        record(String(index).repeat(40).slice(0, 40), "2026-11-19", subject),
      )
      .join("");
    const [day] = aggregateDays(parseGitLog(log));
    assert.deepEqual(
      day.labels.map((entry) => entry.label),
      ["Swap", "Android app", "Documentation", "QR cards"],
    );
  });
});

describe("generate-activity-timeline — buildTimeline and renderModule", () => {
  it("is deterministic: the same log renders byte-identical output", () => {
    const sha = "e".repeat(40);
    const first = renderModule(buildTimeline(FIXTURE_LOG, sha));
    const second = renderModule(buildTimeline(FIXTURE_LOG, sha));
    assert.equal(first, second);
    assert.match(first, new RegExp(`Source: git history at ${sha}`));
    assert.match(first, /"date": "2026-11-17"/);
    assert.match(first, /"generatedFrom": "e{40}"/);
    assert.match(first, /export const ACTIVITY_TIMELINE/);
  });

  it("rejects a bad HEAD sha", () => {
    assert.throws(() => buildTimeline(FIXTURE_LOG, "short"), /HEAD sha/);
  });
});
