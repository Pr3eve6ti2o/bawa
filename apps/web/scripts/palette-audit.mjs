// palette-audit.mjs — built-CSS palette audit (brand-colour gate).
//
// Usage: node apps/web/scripts/palette-audit.mjs (run from apps/web;
// scans the built dist CSS in the project that owns this script).
// Every colour literal in the built CSS must be in the approved
// palette (plus the one allowed functional form); any other literal is
// printed with its file and the run exits 1 ("Palette audit failed:
// N offending literals; M files scanned"). Exit 0 prints
// "Palette audit passed: M files scanned, N approved colour literals."

// apps/web/scripts/palette-audit.mjs
import { readdir, readFile } from 'node:fs/promises';
import { dirname, extname, relative, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const scriptDir = dirname(fileURLToPath(import.meta.url));
// W-04 (2026-11-30): resolve dist relative to the project that owns
// this script, not the repository root. The one-prompt builder copies
// apps/web into generated/<profile>/, so the old
// resolve(scriptDir, '../../..') + 'apps/web/dist' made the generated
// copy audit the repo's own apps/web/dist (ENOENT on a clean checkout
// where it was never built) instead of the generated project's dist.
const projectRoot = resolve(scriptDir, '..');
const distDir = resolve(projectRoot, 'dist');

const extensions = new Set(['.css', '.svg', '.html']);
export const allowed = new Set([
  '#FFFDF7', // Paper
  '#2B2B2B', // Ink
  '#FF6B4A', // Coral
  '#F76847', // Coral-dark (S4, UI/UX next-phase, 2026-12-02; decision
  // in docs/DECISIONS.md, S4 section): the primary hover fill, one
  // step darker than coral — ink on it is 4.74:1, the darkest coral
  // that still clears AA for ink text. Hover only, never body text.
  '#C23A1D', // Deep coral link text (Lane T2 F1/F4, 2026-11-28;
  // decision in docs/DECISIONS.md §41). Link text and destructive
  // text only — the CTA button keeps #FF6B4A. No other screen may
  // use it as a fill or background.
  '#FFD93B', // Sun
  // P3-B semantic colours (style B, 2026-11-28; decision in
  // docs/DECISIONS.md §42). The 4-colour cap is lifted for semantic
  // colour only: green success / up, red error / down, grey
  // secondary text, light-green success surface. All ratios computed
  // first-hand on paper #FFFDF7 (green 5.85:1, red 6.46:1, grey
  // 6.98:1; green on the tint 5.22:1).
  '#177245', // Success green — success text, up-moves, confirmed
  '#B42318', // Error red — error text, down-moves, failed
  '#5B5850', // Secondary grey — muted / secondary text
  '#3F3D37', // Iter68 prefers-contrast muted (DECISIONS section 219)
  '#A32E16', // Iter68 prefers-contrast link
  '#0F5A33', // Iter68 prefers-contrast success
  '#8F1D12', // Iter68 prefers-contrast error
  '#E7F3EA', // Success surface tint — success badge / toast bg
  // QR-card template colours (QR-cards programme, Lane E,
  // 2026-11-25; design/DESIGN.md in bawa-qr-cards). The one
  // confined exception to the 4-colour cap: named --qr-* tokens in
  // src/ui/styles/globals.css, used only by the Receive QR card's
  // seven templates and its PNG exporter. No other screen may use
  // them, and no further literal may be added without a recorded
  // decision in docs/DECISIONS.md.
  '#023139', // QR Dark Teal page (PNG exporter's outer backdrop;
  // the in-app card no longer uses it — QR-colour fix Lane B, 2026-11-29)
  '#011F29', // QR Dark Teal QR band (now the single flat card field)
  '#2A4A52', // QR Dark Teal hairline above the address band (Lane B;
  // dE 19.47 from #011F29 — clearly a line, never a surface)
  '#A7C4C1', // QR Dark Teal secondary text (Lane B; 9.20:1 on #011F29,
  // was #7A9491 at 5.27:1)
  '#6B7280', // QR Minimal secondary text
  '#9CA3AF', // QR Minimal wordmark
  '#111111', // QR Minimal ink
  '#111', // QR Minimal ink, minified form (Tailwind shortens #111111)
  // Tailwind v4 framework internals: no visible colour in this app.
  '#0000', // Transparent: shadow/ring defaults and the preflight button reset.
  '#0000001A', // Default shadow colour in the unused `.shadow` utility rule.
  '#FFF', // Default `--tw-ring-offset-color`; no element uses a ring offset.
  '#000', // --pay-black root token (Lane A); used only via .pay-page rules.
  '#201C18', // --pay-backdrop root token (Lane A); used only via .pay-page rules.
  '#FFFFFFB3', // Tailwind white/70 opacity utility, minified alpha form.
  '#00000040', // Tailwind shadow-2xl default shadow colour.
  '#00000014', // Tailwind shadow default shadow colour.
]);

// `rgb(from red r g b)` is a feature-detection placeholder inside a
// `@supports not (color: ...)` block, never a rendered colour.
export const allowedFunctional = new Set(['rgb(from red r g b)']);

// Payment-page literals (2026-12-24, decision-safe dark boundary):
// the payer page (.pay-page) carries its own light/dark literals,
// enumerated exactly here and pinned in globals.test.ts. They are
// allowed ONLY inside .pay-page rules in the built CSS; the same
// literal in a wallet-shell rule still fails. Whether dark ships
// as-is is a pending owner decision — this gate neither keeps nor
// removes it, it stops the literals spreading.
export const payPageAllowed = new Set([
  '#14110D', '#14120F', '#1D130B', '#1E3325', '#211D17', '#211E1A',
  '#5FC98B', '#B9B3A8', '#C9BFA9', '#F6F1E7', '#FF9B8A', '#FFA184',
  // Alpha forms the minifier emits for pay-page rgb() overlays.
  '#1111112E', '#201C189E', '#201C1894', '#000000B3', '#0000008C',
]);

// Pay-page color-mix() tints: a var(--bawa-*) token mixed toward
// white (light) or the dark card #211e1a. Anything else fails.
export function isAllowedPayPageColorMix(literal) {
  if (!/^color-mix\(/i.test(literal)) return false;
  const inner = literal.slice(literal.indexOf('(') + 1, -1);
  const stripped = inner
    .replace(/\bin\s+srgb\b/gi, '')
    .replace(/var\((?:[^()]|\([^()]*\))*\)/gi, '')
    .replace(/#211e1a\b/gi, '')
    .replace(/\bwhite\b/gi, '')
    .replace(/[\d.]+%?/g, '')
    .replace(/[,()\s]/g, '');
  return stripped === '';
}

// Split built CSS into .pay-page rule bodies and everything else,
// recursing through @media/@supports wrappers.
export function splitPayPageCss(source) {
  const pay = [];
  const rest = [];
  const walk = (text) => {
    let i = 0;
    while (i < text.length) {
      const open = text.indexOf('{', i);
      if (open < 0) {
        rest.push(text.slice(i));
        break;
      }
      const selector = text.slice(i, open).trim();
      let depth = 1;
      let k = open + 1;
      while (k < text.length && depth > 0) {
        if (text[k] === '{') depth += 1;
        else if (text[k] === '}') depth -= 1;
        k += 1;
      }
      const body = text.slice(open + 1, k - 1);
      if (selector.startsWith('@')) walk(body);
      else if (/\.pay-/.test(selector)) pay.push(body);
      else rest.push(body);
      i = k;
    }
  };
  walk(source.replace(/\/\*[\s\S]*?\*\//g, ''));
  return { pay: pay.join('\n'), rest: rest.join('\n') };
}

function decodePercentEscapes(source) {
  // Decode URI escapes, including %23, without choking on bare CSS percentages.
  return source.replace(/(?:%[0-9a-f]{2})+/gi, (encoded) => {
    try {
      return decodeURIComponent(encoded);
    } catch {
      // Preserve ASCII escapes even if a run contains invalid UTF-8 bytes.
      return encoded.replace(/%([0-9a-f]{2})/gi, (_, byte) =>
        String.fromCharCode(Number.parseInt(byte, 16)),
      );
    }
  });
}

async function* filesUnder(directory) {
  const entries = await readdir(directory, { withFileTypes: true });
  entries.sort((a, b) => a.name.localeCompare(b.name));

  for (const entry of entries) {
    const path = resolve(directory, entry.name);
    if (entry.isDirectory()) {
      yield* filesUnder(path);
    } else if (
      entry.isFile() &&
      extensions.has(extname(entry.name).toLowerCase())
    ) {
      yield path;
    }
  }
}

// 1E-F28: a color-mix() over only var(--...) / currentcolor /
// transparent — Tailwind opacity modifiers — or the @supports
// feature-detection placeholder `color-mix(in lab, red, red)` carries
// no literal colour of its own, so it is allowed. Any hex literal
// anywhere inside, or any other named colour, fails: it must be added
// to the allow-set with a recorded decision first. (Other modern
// functions — oklch(), lab(), ... — have no such blanket allowance: a
// literal in one must be allow-listed explicitly.)
export function isAllowedColorMix(literal) {
  if (!/^color-mix\(/i.test(literal)) return false;
  if (/#[a-f\d]{3,8}\b/i.test(literal)) return false;
  const inner = literal.slice(literal.indexOf('(') + 1, -1);
  const stripped = inner
    .replace(/\bin\s+(oklab|oklch|lab|lch|srgb|srgb-linear|hsl|hwb|display-p3|a98-rgb|prophoto-rgb|rec2020|xyz|xyz-d50|xyz-d65)\b/gi, '')
    .replace(/var\((?:[^()]|\([^()]*\))*\)/gi, '')
    .replace(/\b(currentcolor|transparent)\b/gi, '')
    .replace(/[\d.]+%?/g, '')
    .replace(/[,()\s]/g, '');
  return stripped === '' || stripped.toLowerCase() === 'redred';
}

export function* colourLiterals(source) {
  // Keywords such as transparent, currentColor and inherit do not match.
  // 1E-F28: modern CSS colour functions are matched too — oklch(),
  // oklab(), lab(), lch(), hwb(), color() and color-mix() used to be
  // invisible to the audit, so a literal colour inside one passed
  // unaudited. (Tailwind v4 emits color-mix() for its opacity
  // modifiers and @supports feature detection; see
  // isAllowedColorMix for which of those carry no literal colour.)
  const starts = /#(?:[a-f\d]{8}|[a-f\d]{6}|[a-f\d]{4}|[a-f\d]{3})(?![\w-])|\b(?:rgba?|hsla?|oklch|oklab|lab|lch|hwb|color-mix|color)\s*\(/gi;

  for (const match of source.matchAll(starts)) {
    if (match[0].startsWith('#')) {
      yield match[0].toUpperCase();
      continue;
    }

    // Capture the complete call, including nested calc()/var() parentheses.
    let end = match.index + match[0].length;
    let depth = 1;
    while (end < source.length && depth > 0) {
      const character = source[end++];
      if (character === '(') depth++;
      else if (character === ')') depth--;
    }
    yield source.slice(match.index, end);
  }
}

async function main() {
  let fileCount = 0;
  let colourCount = 0;
  let offendingCount = 0;

  for await (const file of filesUnder(distDir)) {
    fileCount++;
    const source = decodePercentEscapes(await readFile(file, 'utf8'));
    const displayPath = relative(projectRoot, file).replaceAll('\\', '/');

    const isCss = extname(file).toLowerCase() === '.css';
    const parts = isCss
      ? splitPayPageCss(source)
      : { pay: '', rest: source };
    const scoped = [
      ...[...colourLiterals(parts.rest)].map((literal) => [literal, false]),
      ...[...colourLiterals(parts.pay)].map((literal) => [literal, true]),
    ];
    for (const [literal, inPayPage] of scoped) {
      colourCount++;
      // DA-148: the allow-set is the 22 approved hex literals below
      // (four Bawa colours + coral-dark + deep coral + four P3-B
      // semantic colours + nine QR-card template colours + three
      // Tailwind framework internals), not "only the four" — that
      // comment predates the semantic, deep-coral and QR additions.
      // 1E-F28: the count was 17 here (eight QR colours, no
      // coral-dark, no Tailwind internals) — the set has 22 entries
      // (verified 2026-12-02) plus the one allowed functional form.
      // Functional forms fail unless in the one allowed functional
      // form or allowed by isAllowedColorMix.
      const payPageOk =
        inPayPage &&
        (payPageAllowed.has(literal) || isAllowedPayPageColorMix(literal));
      if (!payPageOk && !allowed.has(literal) && !allowedFunctional.has(literal.toLowerCase()) && !isAllowedColorMix(literal)) {
        offendingCount++;
        console.error(`${displayPath}: ${JSON.stringify(literal)}`);
      }
    }
  }

  // DA-148: a vacuous pass — if dist exists but holds no
  // .css/.svg/.html files, the loop above scans nothing and the audit
  // used to pass having audited 0 files. (A missing dist already
  // fails: filesUnder throws ENOENT.) Zero files scanned is a failure.
  if (fileCount === 0) {
    console.error(
      'Palette audit failed: no .css/.svg/.html files found under dist — nothing was audited.',
    );
    process.exitCode = 1;
    return;
  }

  if (offendingCount > 0) {
    console.error(
      `Palette audit failed: ${offendingCount} offending literals; ${fileCount} files scanned.`,
    );
    process.exitCode = 1;
    return;
  }

  console.log(
    `Palette audit passed: ${fileCount} files scanned, ${colourCount} approved colour literals.`,
  );
  process.exitCode = 0;
}

// 1E-F28: the audit used to run at import time (top-level await
// main()), so the matcher could not be unit-tested without auditing
// the real dist. The CLI runs only behind the import.meta.url guard
// (the timeline generator's pattern); importing the module is
// side-effect-free.
const isMain =
  process.argv[1] !== undefined &&
  import.meta.url === pathToFileURL(resolve(process.argv[1])).href;
if (isMain) {
  try {
    await main();
  } catch (error) {
    console.error(`Palette audit failed: ${error.message}`);
    process.exitCode = 1;
  }
}
