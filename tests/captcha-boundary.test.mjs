import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

// DA-161: the AGPL-3.0 trawl code vendored under captcha/ must stay
// separated from the MIT product code. apps/web must never import the
// runner or the trawl solvers, and nothing outside captcha/ may import
// trawl at all. The captcha README states this boundary in prose;
// prose drifts, so this test is its machine-enforced form (CI runs
// `node --test tests/*.test.mjs`).
const ROOT = join(fileURLToPath(import.meta.url), '..', '..');
const CODE_EXTS = new Set(['.ts', '.tsx', '.js', '.mjs', '.cjs', '.kt']);
const SKIP_DIRS = new Set(['node_modules', '.git', 'dist', 'coverage', '.next', 'build', '.gradle']);

function walk(dir, out = []) {
  for (const entry of readdirSync(dir)) {
    if (SKIP_DIRS.has(entry)) continue;
    const path = join(dir, entry);
    if (statSync(path).isDirectory()) walk(path, out);
    else out.push(path);
  }
  return out;
}

function importLines(path) {
  const src = readFileSync(path, 'utf-8');
  return src.split('\n').filter((line) =>
    /(^|[^a-zA-Z0-9_])(from|import|require)\s*\(?\s*['"][^'"]*(captcha|trawl)/.test(
      line,
    ),
  );
}

test('apps/web never imports captcha/ or trawl', () => {
  const hits = [];
  for (const path of walk(join(ROOT, 'apps', 'web'))) {
    if (!CODE_EXTS.has(path.slice(path.lastIndexOf('.')))) continue;
    for (const line of importLines(path)) hits.push(`${path}: ${line.trim()}`);
  }
  assert.deepEqual(hits, []);
});

test('nothing outside captcha/ imports the vendored trawl code', () => {
  const hits = [];
  for (const path of walk(ROOT)) {
    if (path.includes(`${join('captcha', '')}`)) continue;
    if (!CODE_EXTS.has(path.slice(path.lastIndexOf('.')))) continue;
    const src = readFileSync(path, 'utf-8');
    src.split('\n').forEach((line, i) => {
      if (/vendors\/trawl/.test(line)) hits.push(`${path}:${i + 1}: ${line.trim()}`);
    });
  }
  assert.deepEqual(hits, []);
});
