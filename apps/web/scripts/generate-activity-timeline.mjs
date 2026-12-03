// Generate the development-activity data in
// src/wallet/activity-timeline-data.ts from this repository's git
// history (Lane H, second deep-audit programme).
//
// Usage (from apps/web):
//   node scripts/generate-activity-timeline.mjs           rewrite the data file
//   node scripts/generate-activity-timeline.mjs --check   exit 1 when the file drifts
//
// The generator runs as an explicit step of `npm run build` (and
// `build:e2e`) — see the `build` script, which invokes it directly
// after `copy-wasm.mjs`. It is NOT run via the `prebuild` hook: the
// repo's `.npmrc` sets `ignore-scripts=true`, which suppresses npm
// pre/post hooks, so the `prebuild` script below is inert under a
// normal `npm run build` and is kept only for explicit
// `npm run prebuild` runs. The bundled data is always regenerated
// from the history being built, never hand-edited. There is no
// runtime dependency on .git — the app imports the generated module
// only. The data lives in wallet/ (not a src/data/ directory) because
// the import-layer gate (scripts/check-wallet-cycles.mjs) lets screens
// import wallet, state, engine, screens and ui only — the same home as
// the other generated data module, the chain facts in wallet/chains.ts.
//
// What the data holds, per calendar day (author date, ascending):
// date, commit count, distinct files changed, insertions, deletions,
// and up to four short feature labels derived from the commit subjects
// (see deriveLabel). Merge commits count as commits but carry no
// file/line counts: git reports no diff for them, so inventing churn
// for them would be fabrication. Binary files count as changed files
// with zero lines. The output is deterministic for a given checkout:
// days sort ascending, labels sort by commit count then alphabetically,
// and the provenance recorded is the newest commit the data reflects
// (generatedFrom) plus the last day it covers (generatedAt) — see
// buildTimeline. A regeneration commit that touches nothing but this
// data file is not history, so it is excluded and the provenance stays
// at the newest real commit; generatedAt is the last covered day's
// author date, never the wall clock, so a regeneration with no new
// history renders byte-identical output.
// When .git is unavailable at build time (source tarball), an existing
// generated file is kept with a warning; a missing file fails loudly.
// --check is the exception: it exists to verify the file against git
// history, and with no git there is nothing to compare against —
// passing would be a vacuous pass, so --check fails instead (1E-F22).
//
// No network access, no new dependency: node:fs + node:child_process only.

import { execFileSync } from "node:child_process";
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const SCRIPT_DIR = dirname(fileURLToPath(import.meta.url));
const APP_DIR = join(SCRIPT_DIR, "..");
const REPO_DIR = join(APP_DIR, "..", "..");
const OUTPUT_PATH = join(APP_DIR, "src", "wallet", "activity-timeline-data.ts");

const REGENERATE_COMMAND = "node scripts/generate-activity-timeline.mjs";
const MAX_LABELS_PER_DAY = 4;
const MAX_FALLBACK_LABEL_LENGTH = 48;

// Ordered first-match rules: a commit subject contributes at most one
// label, the first rule whose pattern matches. Specific features come
// before the generic buckets (docs, tests, wallet) so a subject like
// "Swap: fix STON.fi quote" reads as Swap, not as a test or a doc.
// Merge subjects are classified on what was merged (see deriveLabel),
// not on the word "Merge".
const LABEL_RULES = [
  [/\bDA-\d/, "Audit fixes"],
  [/\bQR\b/i, "QR cards"],
  [/\bswap\b/i, "Swap"],
  [/\bsend\b/i, "Send"],
  [/receive/i, "Receive"],
  [/\bwatch-only\b/i, "Watch-only wallets"],
  [/price alert/i, "Price alerts"],
  [/\bprice/i, "Prices"],
  [/\btoken\b/i, "Token verification"],
  [/\bchain\b/i, "Chain support"],
  [/android/i, "Android app"],
  [/captcha/i, "Captcha guides"],
  [/walletconnect|reown/i, "WalletConnect"],
  [/security|vault|seed|mnemonic|signing|backup/i, "Security"],
  [/\bdocs?\b|documentation|readme|decisions|\bguide\b/i, "Documentation"],
  [/\btest/i, "Tests"],
  [/bundle|performance|cold load|\bloading\b/i, "Performance"],
  [/\bui\b|\bux\b|design|layout|mobile|desktop|redesign/i, "Interface polish"],
  [/\bwallet\b/i, "Wallet"],
  [/history/i, "History"],
  [/provider/i, "Providers"],
  [/buy|onramp|ramp|moonpay|banxa|transak/i, "Buy providers"],
];

function isRecord(value) {
  return value !== null && typeof value === "object" && !Array.isArray(value);
}

// The git log format below emits one record per commit: a record
// separator, then unit separators around hash/date/subject, then the
// --numstat lines. Subjects cannot realistically contain \x1f or
// \x1e, so the split is unambiguous; anything else is rejected loudly.
export function parseGitLog(output) {
  if (typeof output !== "string") {
    throw new Error("generate-activity-timeline: git log output: expected a string");
  }
  const commits = [];
  for (const chunk of output.split("\x1e")) {
    if (chunk.trim() === "") continue;
    const withoutLeadingSeparator = chunk.startsWith("\x1f")
      ? chunk.slice(1)
      : chunk;
    const fields = withoutLeadingSeparator.split("\x1f");
    if (fields.length !== 3) {
      throw new Error(
        "generate-activity-timeline: git log output: expected hash, date and subject per commit",
      );
    }
    const [hash, date, rest] = fields;
    if (!/^[0-9a-f]{40}$/.test(hash ?? "")) {
      throw new Error(
        "generate-activity-timeline: git log output: expected a 40-character commit hash",
      );
    }
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date ?? "")) {
      throw new Error(
        `generate-activity-timeline: git log output: expected an ISO date, got ${date ?? ""}`,
      );
    }
    const lines = (rest ?? "").split("\n");
    const subject = lines[0] ?? "";
    const files = [];
    for (const line of lines.slice(1)) {
      if (line === "") continue;
      const parts = line.split("\t");
      if (parts.length !== 3) {
        throw new Error(
          `generate-activity-timeline: git log output: malformed numstat line ${JSON.stringify(line)}`,
        );
      }
      const [insertionsText, deletionsText, path] = parts;
      // Binary files report "-" for both counts: the file changed,
      // the line counts are unknown, so they stay zero.
      const insertions =
        insertionsText === "-" ? 0 : Number.parseInt(insertionsText ?? "", 10);
      const deletions =
        deletionsText === "-" ? 0 : Number.parseInt(deletionsText ?? "", 10);
      if (!Number.isSafeInteger(insertions) || insertions < 0) {
        throw new Error(
          `generate-activity-timeline: git log output: bad insertion count ${JSON.stringify(insertionsText)}`,
        );
      }
      if (!Number.isSafeInteger(deletions) || deletions < 0) {
        throw new Error(
          `generate-activity-timeline: git log output: bad deletion count ${JSON.stringify(deletionsText)}`,
        );
      }
      files.push({ path: path ?? "", insertions, deletions });
    }
    commits.push({ hash, date, subject, files });
  }
  return commits;
}

// Classify one commit subject. Merge subjects are read for what was
// merged: "Merge <branch>: <text>" classifies on <text>, and a bare
// "Merge <branch> into <branch>" is just a merge. Everything else
// classifies on the subject itself. The fallback is the subject with
// its programme prefix stripped ("Lane F: …", "Phase 11: …",
// "Docs refresh: …"), truncated at a word boundary.
export function deriveLabel(subject) {
  let text = subject.trim();
  if (/^merge\s/i.test(text)) {
    const afterMerge = text.replace(/^merge\s+/i, "");
    if (/^\S+\s+into\s+\S+$/i.test(afterMerge)) return "Merge";
    const colon = afterMerge.indexOf(":");
    text = colon === -1 ? afterMerge : afterMerge.slice(colon + 1).trim();
    if (text === "") return "Merge";
  }
  for (const [pattern, label] of LABEL_RULES) {
    if (pattern.test(text)) return label;
  }
  const cleaned = text
    .replace(/^(lane\s+[A-Za-z0-9-]+|phase\s+\d+|round\s+\d+\s+item\s+\d+|docs refresh|documentation fixes|docs?|readme showcase[^:]*|feat|fix|chore|refactor):\s*/i, "")
    .trim();
  const fallback = cleaned === "" ? subject.trim() : cleaned;
  if (fallback.length <= MAX_FALLBACK_LABEL_LENGTH) return fallback;
  const cut = fallback.slice(0, MAX_FALLBACK_LABEL_LENGTH);
  const lastSpace = cut.lastIndexOf(" ");
  return `${lastSpace > 0 ? cut.slice(0, lastSpace) : cut}…`;
}

function compareStrings(a, b) {
  return a < b ? -1 : a > b ? 1 : 0;
}

// Aggregate parsed commits into ascending per-day rows. Labels are the
// top four per day by commit count, ties broken alphabetically, so the
// output is stable regardless of log order.
export function aggregateDays(commits) {
  const byDate = new Map();
  for (const commit of commits) {
    if (!isRecord(commit)) {
      throw new Error("generate-activity-timeline: commit: expected an object");
    }
    let day = byDate.get(commit.date);
    if (day === undefined) {
      day = {
        date: commit.date,
        commits: 0,
        files: new Set(),
        insertions: 0,
        deletions: 0,
        labelCounts: new Map(),
      };
      byDate.set(commit.date, day);
    }
    day.commits += 1;
    for (const file of commit.files ?? []) {
      day.files.add(file.path);
      day.insertions += file.insertions;
      day.deletions += file.deletions;
    }
    const label = deriveLabel(commit.subject ?? "");
    day.labelCounts.set(label, (day.labelCounts.get(label) ?? 0) + 1);
  }
  return [...byDate.values()]
    .sort((a, b) => compareStrings(a.date, b.date))
    .map((day) => ({
      date: day.date,
      commits: day.commits,
      filesChanged: day.files.size,
      insertions: day.insertions,
      deletions: day.deletions,
      labels: [...day.labelCounts.entries()]
        .map(([label, labelCommits]) => ({ label, commits: labelCommits }))
        .sort(
          (a, b) => b.commits - a.commits || compareStrings(a.label, b.label),
        )
        .slice(0, MAX_LABELS_PER_DAY),
    }));
}

// Repo-relative path of the generated data file (git log paths are
// relative to the repo root). A commit touching only this file is a
// regeneration commit, not history — see buildTimeline.
const DATA_FILE_PATH = "apps/web/src/wallet/activity-timeline-data.ts";

/** True when a parsed commit touches nothing but the generated data file. */
export function isDataOnlyCommit(commit) {
  return (
    Array.isArray(commit.files) &&
    commit.files.length > 0 &&
    commit.files.every((file) => file.path === DATA_FILE_PATH)
  );
}

export function buildTimeline(logOutput, headSha) {
  if (!/^[0-9a-f]{40}$/.test(headSha ?? "")) {
    throw new Error(
      "generate-activity-timeline: HEAD sha: expected a 40-character commit hash",
    );
  }
  // The generated data file itself is not history: a commit that touches
  // nothing but it (a regeneration commit) is excluded from the days and
  // from the provenance sha, or the file could never be fresh at its own
  // tip — committing it creates a new HEAD and a new day row, so --check
  // would always fail at the tip that carries fresh data (that is why
  // --check exited 1 at e146f460 in the second deep audit). The
  // provenance is the newest commit the data actually reflects: the
  // first commit in log order (newest first) that is not a
  // data-only commit, falling back to HEAD when there is none. A commit
  // that touches the data file alongside other files still counts
  // exactly as before, so no published day figure changes.
  // generatedAt is the last day the data covers (the newest author date
  // among the reflected commits) — the calendar date the timeline screen
  // shows next to the commit sha, so a stale snapshot is obvious without
  // comparing shas. It is never the wall clock: a regeneration with no
  // new history renders byte-identical output, which --check depends on.
  // When nothing is reflected (empty log, or every commit data-only),
  // generatedAt falls back to the newest parsed commit's date, and only
  // with no commits at all to today's UTC date.
  const parsed = parseGitLog(logOutput);
  const commits = parsed.filter((commit) => !isDataOnlyCommit(commit));
  const generatedFrom = commits.length > 0 ? commits[0].hash : headSha;
  const days = aggregateDays(commits);
  const generatedAt =
    days.length > 0
      ? days[days.length - 1].date
      : (parsed[0]?.date ?? new Date().toISOString().slice(0, 10));
  return { generatedFrom, generatedAt, days };
}

export function renderModule(timeline) {
  return [
    "// GENERATED — do not hand-edit. Regenerate with: node scripts/generate-activity-timeline.mjs",
    `// Source: git history at ${timeline.generatedFrom} (through ${timeline.generatedAt}). Days are calendar days (author date);`,
    "// merges count as commits but carry no file/line counts (git reports no diff for them).",
    "export type ActivityTimelineLabel = { label: string; commits: number };",
    "export type ActivityTimelineDay = {",
    "  date: string;",
    "  commits: number;",
    "  filesChanged: number;",
    "  insertions: number;",
    "  deletions: number;",
    "  labels: ActivityTimelineLabel[];",
    "};",
    "export type ActivityTimeline = { generatedFrom: string; generatedAt: string; days: ActivityTimelineDay[] };",
    `export const ACTIVITY_TIMELINE: ActivityTimeline = ${JSON.stringify(timeline, null, 2)};`,
    "",
  ].join("\n");
}

function readGitHistory() {
  const logOutput = execFileSync(
    "git",
    [
      "-C",
      REPO_DIR,
      "log",
      "--numstat",
      "--date=short",
      "--format=%x1e%x1f%H%x1f%ad%x1f%s",
    ],
    { encoding: "utf8", maxBuffer: 64 * 1024 * 1024 },
  );
  const headSha = execFileSync("git", ["-C", REPO_DIR, "rev-parse", "HEAD"], {
    encoding: "utf8",
  }).trim();
  return { logOutput, headSha };
}

function main() {
  const args = process.argv.slice(2);
  const check = args.includes("--check");
  if (args.some((arg) => arg !== "--check")) {
    throw new Error(
      `generate-activity-timeline: unknown argument; usage: ${REGENERATE_COMMAND} [--check]`,
    );
  }
  let history;
  try {
    history = readGitHistory();
  } catch (error) {
    if (check) {
      // 1E-F22: --check verifies the file against git history. With no
      // git there is nothing to compare against, so a pass would be a
      // vacuous pass — fail loudly instead of warning and returning 0.
      // (The regenerate path below still keeps the existing file with
      // a warning: a source tarball has no .git by design.)
      console.error(
        `generate-activity-timeline: cannot verify ${OUTPUT_PATH} — git history unavailable: ${error.message}`,
      );
      process.exitCode = 1;
      return;
    }
    if (existsSync(OUTPUT_PATH)) {
      console.warn(
        `generate-activity-timeline: git history unavailable (${error.message}); keeping the existing generated file.`,
      );
      return;
    }
    throw new Error(
      `generate-activity-timeline: git history unavailable and no generated file exists: ${error.message}`,
    );
  }
  const timeline = buildTimeline(history.logOutput, history.headSha);
  const content = renderModule(timeline);
  if (check) {
    const current = existsSync(OUTPUT_PATH)
      ? readFileSync(OUTPUT_PATH, "utf8")
      : "";
    if (current !== content) {
      console.error(
        `generate-activity-timeline: ${OUTPUT_PATH} is stale; regenerate with ${REGENERATE_COMMAND}`,
      );
      process.exitCode = 1;
    }
    return;
  }
  writeFileSync(OUTPUT_PATH, content);
  console.log(
    `generate-activity-timeline: wrote ${OUTPUT_PATH} (${timeline.days.length} days)`,
  );
}

const isMain =
  process.argv[1] !== undefined &&
  import.meta.url === pathToFileURL(resolve(process.argv[1])).href;
if (isMain) {
  main();
}
