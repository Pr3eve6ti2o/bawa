// Tests for apps/web/scripts/palette-audit.mjs (1E-F28).
// The matcher and the allow predicate are imported directly —
// importing the module runs nothing (1E-F28 main guard); the last
// test spawns the real audit against the real dist as a control.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import {
  allowed,
  allowedFunctional,
  colourLiterals,
  isAllowedColorMix,
} from '../apps/web/scripts/palette-audit.mjs';

const repoRoot = join(dirname(fileURLToPath(import.meta.url)), '..');

// The 10 color-mix forms in the current built CSS (enumerated
// first-hand 2026-12-02): the @supports placeholder plus Tailwind
// opacity modifiers over CSS variables / currentcolor.
const REAL_COLOR_MIXES = [
  'color-mix(in lab, red, red)',
  'color-mix(in oklab, currentcolor 50%, transparent)',
  'color-mix(in oklab, var(--bawa-ink) 10%, transparent)',
  'color-mix(in oklab, var(--bawa-ink) 60%, transparent)',
  'color-mix(in oklab, var(--bawa-ink) 70%, transparent)',
  'color-mix(in oklab, var(--bawa-sun) 20%, transparent)',
  'color-mix(in oklab, var(--bawa-sun) 40%, transparent)',
  'color-mix(in oklab, var(--bawa-sun) 50%, transparent)',
  'color-mix(in oklab, var(--foreground) 28%, transparent)',
  'color-mix(in oklab, var(--ring) 50%, transparent)',
];

test('1E-F28: the allow-set is 42 hex literals + 1 functional form', () => {
  // 22 -> 21 in 7ffd85a8 (gated UI decisions), which removed the
  // #FFE9E4 QR Poster subtitle literal; this pin was not moved with
  // it and failed in CI (run 48851317367). 21 -> 25 in iteration 68
  // (DECISIONS section 219): the four prefers-contrast text literals,
  // used only inside that media query. 25 -> 42 in Lane A
  // (2026-12-24): the P3 payer page shipped a scoped dark palette
  // and white/grey system without moving this pin or the audit
  // allowlist, so the build's palette audit failed on 49 literals.
  // The 17 additions are the --pay-* fixed colours, the
  // .pay-page-only dark values, and three Tailwind alpha forms
  // (shadow defaults, white/70) — see palette-audit.mjs. The app
  // stays light-only; owner dark decision pending (DECISIONS 153).
  assert.equal(allowed.size, 42);
  assert.equal(allowedFunctional.size, 1);
  assert.ok(allowedFunctional.has('rgb(from red r g b)'));
});

test('1E-F28: the matcher yields modern CSS colour functions', () => {
  const css = [
    '.a{color:#FF6B4A}',
    '.b{color:rgb(1, 2, 3)}',
    '.c{color:oklch(0.7 0.1 240)}',
    '.d{color:oklab(0.6 0.05 -0.1)}',
    '.e{color:lab(50% 20 -30)}',
    '.f{color:lch(50% 30 120)}',
    '.g{color:hwb(120 10% 20%)}',
    '.h{color:color(display-p3 1 0 0)}',
    '.i{color:color-mix(in oklab, red 50%, blue)}',
  ].join('\n');
  const literals = [...colourLiterals(css)];
  assert.equal(literals.length, 9);
  assert.ok(literals.some((l) => l.startsWith('oklch(')));
  assert.ok(literals.some((l) => l.startsWith('oklab(')));
  assert.ok(literals.some((l) => l.startsWith('lab(')));
  assert.ok(literals.some((l) => l.startsWith('lch(')));
  assert.ok(literals.some((l) => l.startsWith('hwb(')));
  assert.ok(literals.some((l) => l.startsWith('color(')));
  assert.ok(literals.some((l) => l.startsWith('color-mix(')));
});

test('1E-F28: the real color-mix forms carry no literal colour, so they are allowed', () => {
  for (const literal of REAL_COLOR_MIXES) {
    assert.equal(isAllowedColorMix(literal), true, literal);
  }
});

test('1E-F28: a color-mix carrying a literal colour is not allowed', () => {
  assert.equal(isAllowedColorMix('color-mix(in oklab, #FF0000 50%, white)'), false);
  assert.equal(isAllowedColorMix('color-mix(in oklab, blue 50%, transparent)'), false);
  assert.equal(isAllowedColorMix('color-mix(in oklab, var(--x, #fff) 50%, transparent)'), false);
});

test('1E-F28: other modern-function literals are not blanket-allowed', () => {
  assert.equal(isAllowedColorMix('oklch(0.7 0.1 240)'), false);
  assert.equal(isAllowedColorMix('lab(50% 20 -30)'), false);
  assert.equal(isAllowedColorMix('rgb(1, 2, 3)'), false);
});

test('1E-F28: importing the audit runs nothing', () => {
  const auditPath = join(repoRoot, 'apps', 'web', 'scripts', 'palette-audit.mjs');
  const result = spawnSync(
    process.execPath,
    ['-e', `import(${JSON.stringify(auditPath)}).then(() => console.log('imported'))`],
    { cwd: repoRoot, encoding: 'utf8' },
  );
  assert.equal(result.status, 0, result.stdout + result.stderr);
  assert.match(result.stdout, /imported/);
  assert.doesNotMatch(result.stdout, /Palette audit/);
});

test('1E-F28: the real audit still passes on the real dist', () => {
  const result = spawnSync(
    process.execPath,
    [join(repoRoot, 'apps', 'web', 'scripts', 'palette-audit.mjs')],
    { cwd: join(repoRoot, 'apps', 'web'), encoding: 'utf8' },
  );
  assert.equal(result.status, 0, result.stdout + result.stderr);
  // File count not pinned: SPA route fallbacks took dist from 4 to
  // 24 scanned files; the gate is that the audit passes on real dist.
  assert.match(result.stdout, /Palette audit passed: \d+ files scanned, \d+ approved colour literals\./);
});
