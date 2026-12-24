// @vitest-environment node

import * as fs from 'node:fs';
import { describe, expect, it } from 'vitest';

const css = fs.readFileSync(new URL('./globals.css', import.meta.url), 'utf8');

function containingAll(...patterns: RegExp[]): RegExp {
  return new RegExp(
    `^${patterns.map(({ source }) => `(?=[\\s\\S]*${source})`).join('')}`,
  );
}

describe('globals.css', () => {
  it('uses exactly the permitted palette colours, case-insensitively', () => {
    // The four Bawa colours, plus the seven QR-card template colours
    // (QR-cards programme, Lane E, 2026-11-25; design/DESIGN.md in
    // bawa-qr-cards). The --qr-* tokens are the one confined
    // exception to the 4-colour cap, used only by the Receive QR
    // card's seven templates and its PNG exporter; see the --qr-*
    // note in :root and scripts/palette-audit.mjs. Plus deep coral
    // #C23A1D (Lane T2 F1/F4, 2026-11-28; decision in
    // docs/DECISIONS.md §41) — link text and destructive text only.
    // Plus the four P3-B semantic colours (style B, 2026-11-28;
    // decision in docs/DECISIONS.md §42): green #177245 (success /
    // up, 5.85:1 on paper), red #B42318 (error / down, 6.46:1),
    // grey #5B5850 (secondary text, 6.98:1) and the light-green
    // success surface #E7F3EA (green on it 5.22:1). Plus #F76847
    // (S4, UI/UX next-phase, 2026-12-02; decision in docs/DECISIONS.md,
    // S4 section): the primary hover fill, one step darker than coral
    // #FF6B4A — ink on it is 4.74:1, the darkest coral that still
    // clears AA for ink text. Plus the four iter68
    // prefers-contrast literals (#3F3D37 muted, #A32E16 link,
    // #0F5A33 success, #8F1D12 error; DECISIONS section 219),
    // used only inside that media query. Plus the payment-surface
    // fixed colours and scoped payer dark palette (P3 clean payer
    // UI, 2026-12-24): --pay-white #FFF, --pay-black #000 and
    // --pay-backdrop #201C18, and the .pay-page-only dark values
    // (#14110D/#14120F page, #211D17/#211E1A paper, #F6F1E7 ink,
    // #C9BFA9/#B9B3A8 muted, #5FC98B success, #1E3325 success
    // surface, #FF9B8A error, #FFA184 coral-deep, #1D130B error
    // glyph). The app stays light-only; the owner dark-theme
    // decision is still pending (DECISIONS section 153) — this
    // pins the shipped scoped exception, it does not approve
    // dark elsewhere. No further literal may be added without a
    // recorded decision in docs/DECISIONS.md.
    const hexLiterals = css.match(/#[0-9a-f]+\b/gi) ?? [];
    const palette = [...new Set(hexLiterals.map((hex) => hex.toUpperCase()))]
      .sort()
      .join(' ');

    expect(palette).toMatch(
      /^#000 #011F29 #023139 #0F5A33 #111111 #14110D #14120F #177245 #1D130B #1E3325 #201C18 #211D17 #211E1A #2A4A52 #2B2B2B #3F3D37 #5B5850 #5FC98B #6B7280 #8F1D12 #9CA3AF #A32E16 #A7C4C1 #B42318 #B9B3A8 #C23A1D #C9BFA9 #E7F3EA #F6F1E7 #F76847 #FF6B4A #FF9B8A #FFA184 #FFD93B #FFF #FFFDF7$/,
    );
  });

  it('defines the four palette variables with their exact values in :root', () => {
    const rootBlocks = (css.match(/:root\s*\{[^}]*\}/g) ?? []).join('\n');

    expect(rootBlocks).toMatch(
      containingAll(
        /--bawa-paper\s*:\s*#FFFDF7\s*[;}]/,
        /--bawa-ink\s*:\s*#2B2B2B\s*[;}]/,
        /--bawa-coral\s*:\s*#FF6B4A\s*[;}]/,
        /--bawa-sun\s*:\s*#FFD93B\s*[;}]/,
      ),
    );
  });

  it('declares the light-only colour scheme (iter67)', () => {
    expect(css).toMatch(/color-scheme:\s*light\s*;/);
  });

  it('contains no .dark selector; prefers-color-scheme is payer-scoped only', () => {
    // The app is light-only (iter67). The one shipped exception
    // is the P3 payer page: every prefers-color-scheme block
    // must open with a .pay-page-scoped selector, so dark can
    // never leak into the wallet app while the owner dark-theme
    // decision is pending (DECISIONS section 153).
    expect(css).not.toMatch(/\.dark(?![\w-])/i);
    const lines = css.split('\n');
    const darkBlocks = lines
      .map((line, index) => ({ line, index }))
      .filter(({ line }) => /prefers-color-scheme/i.test(line));
    expect(darkBlocks.length).toBeGreaterThan(0);
    for (const { index } of darkBlocks) {
      const firstRule = lines
        .slice(index + 1, index + 6)
        .find((line) => line.includes('{'));
      expect(firstRule ?? '').toMatch(/\.pay-page/);
    }
  });

  it('keeps paper free of screen controls (iter73)', () => {
    const print = css.slice(css.indexOf('@media print'));
    expect(print).toMatch(/\[role='dialog'\]/);
    expect(print).toMatch(/\.bawa-shell-frame/);
    expect(print).toMatch(/#root label/);
    expect(print).toMatch(/summary::after/);
    expect(print).toMatch(/details:not\(\[open\]\)::details-content/);
    expect(print).toMatch(/\.bawa-print-full/);
    expect(print).toMatch(/a\[target='_blank'\]::after/);
  });

  it('gradients, shadows and rgb/hsl stay inside .pay-page rules', () => {
    // Flat, no-shadow, no-gradient is the app rule. The P3 payer
    // page is the scoped exception (card shadow, chooser-sheet
    // mask fade): every such declaration must sit in a rule
    // whose selector is .pay-page-scoped. rgb()/hsl() literals
    // are gone entirely — payer colours go through --pay-*
    // tokens and color-mix.
    expect(css).not.toMatch(/rgba?\s*\(|hsl\s*\(/i);
    const lines = css.split('\n');
    const offenders: string[] = [];
    lines.forEach((line, index) => {
      if (!/gradient|box-shadow|text-shadow/i.test(line)) return;
      if (line.trim().startsWith('/*') || line.trim().startsWith('*')) return;
      // Nearest preceding selector line (a rule opener or a
      // selector-list continuation) within 6 lines.
      let scoped = line.includes('.pay-page');
      for (let back = index - 1; back >= Math.max(0, index - 6) && !scoped; back -= 1) {
        const prev = lines[back] ?? '';
        if (prev.includes('.pay-page')) scoped = true;
        else if (prev.includes('}')) break;
      }
      if (!scoped) offenders.push(`${index + 1}: ${line.trim()}`);
    });
    expect(offenders).toEqual([]);
  });

  it('defines a desktop: breakpoint at 980px for the shell switch', () => {
    // Chrome/Brave desktop mode forces the layout viewport to 980px,
    // below Tailwind lg (1024px) — the shell switches on this custom
    // breakpoint instead, so a phone in desktop mode gets the sidebar.
    // Ported from desktop-layout-v2 bf00f54 (Fix-All Lane I).
    expect(css).toMatch(/--breakpoint-desktop\s*:\s*61\.25rem\s*;/);
  });

  it('defines --radius-bawa and --radius-bawa-sm', () => {
    expect(css).toMatch(
      containingAll(
        /--radius-bawa\s*:/,
        /--radius-bawa-sm\s*:/,
      ),
    );
  });

  // DA-134/DA-135: no custom property is defined twice in :root —
  // the --positive / --tx-failed duplicates this test pins were the
  // editor trap the audit found.
  it('defines no custom property twice in :root', () => {
    const rootBlock = css.match(/:root\s*\{[^}]*\}/)?.[0] ?? '';
    const defs = [...rootBlock.matchAll(/^\s*(--[\w-]+)\s*:/gm)].map(
      (match) => match[1],
    );
    const dupes = defs.filter((def, index) => defs.indexOf(def) !== index);
    expect(dupes).toEqual([]);
  });

  // DA-134/DA-135: every var() inside @theme resolves to a custom
  // property defined in the file — a @theme colour mapped from a
  // never-defined variable silently resolves to nothing.
  it('resolves every @theme var() to a defined custom property', () => {
    const themeBlock = css.match(/@theme\s*\{[\s\S]*?\n\}/)?.[0] ?? '';
    const defined = new Set(
      [...css.matchAll(/^\s*(--[\w-]+)\s*:/gm)].map((match) => match[1]),
    );
    const refs = [
      ...new Set(
        [...themeBlock.matchAll(/var\((--[\w-]+)\)/g)].map(
          (match) => match[1],
        ),
      ),
    ];
    expect(refs.filter((ref) => !defined.has(ref))).toEqual([]);
  });

  // DA-135: the suite used to assert nothing about the flat
  // utilities or the focus rule.
  it('defines the flat radius utilities and the focus-visible rule', () => {
    expect(css).toMatch(
      containingAll(
        /--radius-flat\s*:/,
        /\.btn-flat\s*\{/,
        /:focus-visible\s*\{/,
      ),
    );
  });

  it('uses Baloo 2 for --font-display and imports @fontsource-variable/baloo-2', () => {
    expect(css).toMatch(
      containingAll(
        /--font-display\s*:[^;{}]*\bBaloo 2\b/,
        /@import\s+[^;{}]*@fontsource-variable\/baloo-2(?=[/'"\s);])/,
      ),
    );
  });

  it('defines the S4 primary hover fill and its theme utilities', () => {
    // --bawa-coral-dark #F76847: the darkest coral that still clears
    // AA for ink text (4.74:1) — the primary hover fill, one step
    // darker than coral. --color-coral-deep is the same deep coral
    // as --color-link, spelled for fills/borders (switch track,
    // step-card active border).
    expect(css).toMatch(
      containingAll(
        /--bawa-coral-dark\s*:\s*#F76847\s*[;}]/,
        /--primary-hover\s*:\s*var\(--bawa-coral-dark\)\s*[;}]/,
        /--color-coral-dark\s*:\s*var\(--bawa-coral-dark\)\s*[;}]/,
        /--color-coral-deep\s*:\s*var\(--bawa-coral-deep\)\s*[;}]/,
      ),
    );
  });

  it('answers the OS accessibility modes (iter68)', () => {
  // Forced colours: pressed, selected, current and checked
  // states keep a visible fill (Highlight) once the sun and
  // green fills are stripped.
  expect(css).toMatch(/@media \(forced-colors: active\)/);
  expect(css).toMatch(/\[aria-pressed='true'\]/);
  expect(css).toMatch(/\[aria-selected='true'\]/);
  expect(css).toMatch(/\[aria-current='page'\]/);
  expect(css).toMatch(
    /\[data-slot='switch'\]\[data-state='checked'\] \[data-slot='switch-track'\]/,
  );
  expect(css).toMatch(/background-color: Highlight;/);
  expect(css).toMatch(/color: HighlightText;/);
  // QR plates stay dark-on-light under forced and inverted
  // colours.
  expect(css).toMatch(
    /svg\[aria-label\^='QR code'\] \{[^}]*forced-color-adjust: none;/,
  );
  expect(css).toMatch(/@media \(inverted-colors: inverted\)/);
  // More contrast darkens only the text tokens.
  expect(css).toMatch(/@media \(prefers-contrast: more\)/);
  expect(css).toMatch(/--bawa-muted: #3F3D37;/);
  expect(css).toMatch(/--bawa-coral-deep: #A32E16;/);
  // Reduced transparency makes the overlays solid and unblurred.
  expect(css).toMatch(/@media \(prefers-reduced-transparency: reduce\)/);
  expect(css).toMatch(/\[data-slot='dialog-overlay'\]/);
  expect(css).toMatch(/backdrop-filter: none;/);
  });

  it('renders headings in Inter on the 12/14/16/20/24 scale (S4)', () => {
    // h1 was 28px Baloo 2, h2 24px Baloo 2 — above the brief's scale
    // and the wrong face for a financial product. Baloo 2 survives
    // only where a call site asks for it explicitly (font-display).
    expect(css).toMatch(/h1,\s*h2,\s*h3\s*\{[^}]*font-family:\s*var\(--font-sans\)/);
    expect(css).toMatch(/h1\s*\{[^}]*font-size:\s*var\(--text-title-md\)/);
    expect(css).toMatch(/h2\s*\{[^}]*font-size:\s*var\(--text-title-sm\)/);
    expect(css).toMatch(/h3\s*\{[^}]*font-size:\s*var\(--text-body-lg\)/);
  });
});

describe('link colour contrast (DECISIONS section 85)', () => {
  function luminance(hex: string): number {
    const channel = (value: number) => {
      const c = value / 255;
      return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
    };
    const r = channel(parseInt(hex.slice(1, 3), 16));
    const gg = channel(parseInt(hex.slice(3, 5), 16));
    const b = channel(parseInt(hex.slice(5, 7), 16));
    return 0.2126 * r + 0.7152 * gg + 0.0722 * b;
  }
  function contrast(a: string, b: string): number {
    const hi = Math.max(luminance(a), luminance(b));
    const lo = Math.min(luminance(a), luminance(b));
    return (hi + 0.05) / (lo + 0.05);
  }

  it('link text (coral-deep on paper) passes WCAG AA; coral text would not', () => {
    expect(contrast('#C23A1D', '#FFFDF7')).toBeGreaterThanOrEqual(4.5);
    expect(contrast('#C23A1D', '#FFFDF7')).toBeCloseTo(5.27, 1);
    expect(contrast('#FF6B4A', '#FFFDF7')).toBeLessThan(4.5);
    expect(css).toMatch(/--link:\s*var\(--bawa-coral-deep\)/);
  });

  it('no text-primary remains in app source (links use text-link)', async () => {
    const fsPromises = await import('node:fs/promises');
    const path = await import('node:path');
    const root = new URL('../../', import.meta.url).pathname;
    let offenders = 0;
    async function walk(dir: string): Promise<void> {
      for (const entry of await fsPromises.readdir(dir, { withFileTypes: true })) {
        const full = path.join(dir, entry.name);
        if (entry.isDirectory()) await walk(full);
        else if (/\.tsx$/.test(entry.name) && !entry.name.includes('.test.')) {
          const text = await fsPromises.readFile(full, 'utf8');
          offenders += text.split('text-primary').length - 1;
        }
      }
    }
    await walk(root);
    expect(offenders).toBe(0);
  });
});
