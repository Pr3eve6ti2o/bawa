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
  isAllowedPayPageColorMix,
  payPageAllowed,
  splitPayPageCss,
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

test('1E-F28: the allow-set is 30 hex literals + 1 functional form', () => {
  // 22 -> 21 in 7ffd85a8 (gated UI decisions), which removed the
  // #FFE9E4 QR Poster subtitle literal; this pin was not moved with
  // it and failed in CI (run 48851317367). 21 -> 25 in iteration 68
  // (DECISIONS section 219): the four prefers-contrast text literals,
  // used only inside that media query. 25 -> 28 in Lane C
  // (2026-12-24): Tailwind white/70 and shadow alpha forms the
  // minifier emits (#FFFFFFB3, #00000040, #00000014), framework
  // internals in the same class as #FFF and #0000001A.
  // 28 -> 30 in the Lane A merge (2026-12-24): the --pay-black
  // (#000) and --pay-backdrop (#201C18) root tokens; the literals
  // sit in :root, their uses stay inside .pay-page rules.
  assert.equal(allowed.size, 30);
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

test('Lane C: pay-page literals are confined to .pay- rules', () => {
  assert.equal(payPageAllowed.size, 17);
  const css =
    '.shell{color:#14110D}.pay-page{color:#14110D}' +
    '@media (prefers-color-scheme: dark){.pay-alert-error{color:#FF9B8A}.shell{color:#FF9B8A}}';
  const { pay, rest } = splitPayPageCss(css);
  assert.ok(pay.includes('#14110D') && pay.includes('#FF9B8A'));
  assert.ok(rest.includes('#14110D') && rest.includes('#FF9B8A'));
  assert.equal(isAllowedPayPageColorMix('color-mix(in srgb, var(--bawa-ink) 6%, white)'), true);
  assert.equal(isAllowedPayPageColorMix('color-mix(in srgb, var(--bawa-coral) 16%, #211e1a)'), true);
  assert.equal(isAllowedPayPageColorMix('color-mix(in srgb, red 50%, white)'), false);
});
