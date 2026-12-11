#!/usr/bin/env node
// Citation checker for docs/CREATE-THIS-SPEC.md (guide §33.7).
//
// Pinned method (do not change casually — §33.7 quotes these counts):
// - A citation is `path.ext:line` or `path.ext:start-end` where ext is one
//   of ts, tsx, mjs, js, json, md. Shorthand `:line` tokens are not counted.
// - A citation is broken when no file in the repo matches the cited path
//   (exact repo-relative suffix match preferred, else unique basename),
//   and out-of-range when the start line exceeds the file length.
// - A citation is checkable when a camelCase, PascalCase or CONSTANT
//   identifier in backticks appears within 140 characters of it on the
//   same guide line (hash-like tokens and the file's own basename are
//   excluded).
// - It lands when any nearby identifier appears on the cited line range
//   (exact) or within 20 lines either side (near); it has drifted when an
//   identifier exists elsewhere in the cited file but not near the range;
//   it is absent when no nearby identifier exists in the cited file.
//
// Gate behaviour: broken or out-of-range citations fail (exit 1).
// Drifted/absent counts are warnings only (exit 0) so drift is visible
// without blocking docs work; §33.7 records the counts after each pass.
//
// Usage:
//   node scripts/check-guide-citations.mjs           counts + examples
//   node scripts/check-guide-citations.mjs --list    every drifted/absent
//   node scripts/check-guide-citations.mjs --fix     mechanical rewrites:
//     a drifted citation with exactly one checkable identifier whose
//     definition site (function/const/let/var/class/interface/type/enum
//     declaration, or `name =` / `name:` at line start) is unique in the
//     cited file is rewritten to that line, range length preserved.
//     Anything ambiguous, multi-identifier, or absent is left untouched.
//     Dated re-trace records (lines recording what a citation used to say)
//     and lines citing the same identifier at several sites are also
//     left untouched: rewriting either would falsify the record or
//     collapse distinct render/use sites onto the definition.
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const specPath = path.join(root, 'docs/CREATE-THIS-SPEC.md');
const mode = process.argv[2] ?? '';

const SKIP_DIRS = new Set(['node_modules', '.git', 'dist', 'generated']);
const byBase = new Map();
function walk(dir) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    if (entry.isDirectory()) {
      if (!SKIP_DIRS.has(entry.name)) walk(path.join(dir, entry.name));
    } else if (entry.isFile()) {
      const list = byBase.get(entry.name) ?? [];
      list.push(path.join(dir, entry.name));
      byBase.set(entry.name, list);
    }
  }
}
walk(root);

const lineCache = new Map();
function linesOf(file) {
  if (!lineCache.has(file)) {
    lineCache.set(file, fs.readFileSync(file, 'utf8').split('\n'));
  }
  return lineCache.get(file);
}

const CITATION_RE = /([A-Za-z0-9_./-]+\.(?:tsx?|mjs|js|json|md)):(\d+)(?:\s*[-–]\s*(\d+))?/g;

function isIdentifier(s) {
  if (s.length < 3) return false;
  if (/^[0-9a-f]{7,40}$/.test(s)) return false;
  return (
    /[a-z][A-Z]|[A-Z][a-z].*[A-Z]|^[A-Z][A-Z0-9_]{2,}$|^[A-Z][a-z]+[A-Z]/.test(s) ||
    s.includes('_')
  );
}

function definitionSites(lines, name) {
  const sites = [];
  const decl = new RegExp(
    `\\b(?:function|const|let|var|class|interface|type|enum)\\s+${name}\\b`,
  );
  const assign = new RegExp(`^\\s*(?:export\\s+)?${name}\\s*[:=]`);
  lines.forEach((line, i) => {
    if (decl.test(line) || assign.test(line)) sites.push(i + 1);
  });
  return sites;
}

function analyse(specLines) {
  const result = {
    total: 0, broken: 0, outOfRange: 0, checkable: 0,
    exact: 0, near: 0, drifted: [], absent: [],
  };
  specLines.forEach((line, idx) => {
    for (const m of line.matchAll(CITATION_RE)) {
      result.total += 1;
      const [, cited, startS, endS] = m;
      const start = Number(startS);
      const end = Number(endS ?? startS);
      const base = path.posix.basename(cited);
      const candidates = byBase.get(base) ?? [];
      const preferred = candidates.filter((c) =>
        path.relative(root, c).split(path.sep).join('/').endsWith(cited),
      );
      const target = (preferred.length ? preferred : candidates)[0];
      if (!target) { result.broken += 1; continue; }
      const targetLines = linesOf(target);
      if (start > targetLines.length) result.outOfRange += 1;
      const window = line.slice(Math.max(0, m.index - 140), m.index + m[0].length + 140);
      const ids = [...window.matchAll(/`([A-Za-z_$][A-Za-z0-9_$]*)`/g)]
        .map((x) => x[1])
        .filter((x) => isIdentifier(x) && x !== base);
      if (!ids.length) continue;
      result.checkable += 1;
      const segment = targetLines.slice(start - 1, end).join('\n');
      const nearSegment = targetLines
        .slice(Math.max(0, start - 21), Math.min(targetLines.length, end + 20))
        .join('\n');
      const whole = targetLines.join('\n');
      const entry = {
        specLine: idx + 1, cited, start, end, ids,
        target: path.relative(root, target).split(path.sep).join('/'),
      };
      if (ids.some((i) => segment.includes(i))) result.exact += 1;
      else if (ids.some((i) => nearSegment.includes(i))) result.near += 1;
      else if (ids.some((i) => whole.includes(i))) result.drifted.push(entry);
      else result.absent.push(entry);
    }
  });
  return result;
}

let specText = fs.readFileSync(specPath, 'utf8');
let result = analyse(specText.split('\n'));

if (mode === '--fix') {
  const specLines = specText.split('\n');
  let fixed = 0;
  // Apply from the bottom up so earlier line numbers stay valid.
  const DATED_RECORD = /Drifted since|re-traced|Findings closed|were `:/;
  const perLineId = new Map();
  for (const e of result.drifted) {
    if (e.ids.length === 1) {
      const key = `${e.specLine}:${e.ids[0]}`;
      perLineId.set(key, (perLineId.get(key) ?? 0) + 1);
    }
  }
  const fixable = [...result.drifted]
    .filter((e) => e.ids.length === 1)
    .filter((e) => perLineId.get(`${e.specLine}:${e.ids[0]}`) === 1)
    .filter((e) => !DATED_RECORD.test(specLines[e.specLine - 1]))
    .sort((a, b) => b.specLine - a.specLine);
  for (const entry of fixable) {
    const sites = definitionSites(linesOf(path.join(root, entry.target)), entry.ids[0]);
    if (sites.length !== 1) continue;
    const span = entry.end - entry.start;
    const oldRef = span > 0
      ? `${entry.cited}:${entry.start}-${entry.end}`
      : `${entry.cited}:${entry.start}`;
    const newRef = span > 0
      ? `${entry.cited}:${sites[0]}-${sites[0] + span}`
      : `${entry.cited}:${sites[0]}`;
    const line = specLines[entry.specLine - 1];
    if (!line.includes(oldRef)) continue;
    specLines[entry.specLine - 1] = line.replace(oldRef, newRef);
    fixed += 1;
    console.log(`fixed SPEC:${entry.specLine} ${oldRef} -> ${newRef} (${entry.ids[0]})`);
  }
  if (fixed > 0) {
    specText = specLines.join('\n');
    fs.writeFileSync(specPath, specText);
    result = analyse(specLines);
  }
  console.log(`mechanical fixes applied: ${fixed}`);
}

const land = result.exact + result.near;
console.log(
  `citations total=${result.total} broken=${result.broken} out-of-range=${result.outOfRange} ` +
  `checkable=${result.checkable} exact=${result.exact} near=${result.near} land=${land} ` +
  `drifted=${result.drifted.length} absent=${result.absent.length} ` +
  `drifted+absent=${result.drifted.length + result.absent.length}`,
);
const show = mode === '--list' ? Number.POSITIVE_INFINITY : 10;
for (const e of result.drifted.slice(0, show)) {
  console.log(`DRIFTED SPEC:${e.specLine} ${e.cited}:${e.start} ids=${e.ids.slice(0, 3).join(',')}`);
}
for (const e of result.absent.slice(0, show)) {
  console.log(`ABSENT SPEC:${e.specLine} ${e.cited}:${e.start} ids=${e.ids.slice(0, 3).join(',')}`);
}
if (result.broken > 0 || result.outOfRange > 0) {
  console.error('FAIL: broken or out-of-range citations must be fixed.');
  process.exit(1);
}
if (result.drifted.length + result.absent.length > 0) {
  console.log('warning: drifted/absent citations remain (see guide §33.7); not a gate failure.');
}
