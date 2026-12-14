// Regression guard (owner screenshots 2026-12-14, DECISIONS §135):
// a unicode escape written as JSX *text* — <span>Slippage \u00b7
// 1%</span> — renders literally ("Slippage \u00b7 1%") because JSX
// text is not a JS string. Escapes inside string/template literals
// ({'\u25be'}, `a \u00b7 b`) are fine and stay allowed. This scan
// flags the JSX-text shapes only:
//   >text \uXXXX        (escape after a tag close, before any {)
//   } \uXXXX {          (escape between two expressions)
//   > \uXXXX <          (escape alone between tags)
import { readdirSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';

const srcDir = join(dirname(fileURLToPath(import.meta.url)), '..');

function tsxFiles(dir: string): string[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) return tsxFiles(path);
    return entry.name.endsWith('.tsx') && !entry.name.includes('.test.')
      ? [path]
      : [];
  });
}

const JSX_TEXT_ESCAPE =
  />[^<{\n'"]*\\u[0-9a-fA-F]{4}|\}\s*\\u[0-9a-fA-F]{4}\s*\{|^\s*[^<{\n'"`=]*\\u[0-9a-fA-F]{4}/;

describe('JSX text unicode escapes', () => {
  it('no .tsx renders a literal \\uXXXX escape as JSX text', () => {
    const offenders: string[] = [];
    for (const file of tsxFiles(srcDir)) {
      const lines = readFileSync(file, 'utf8').split('\n');
      lines.forEach((rawLine, index) => {
        // Strip string/template literals first: escapes inside them
        // are real JS escapes and render as the character.
        const line = rawLine
          .replace(/`[^`]*`/g, '')
          .replace(/'[^']*'/g, '')
          .replace(/"[^"]*"/g, '');
        if (JSX_TEXT_ESCAPE.test(line)) {
          offenders.push(`${file.slice(srcDir.length + 1)}:${index + 1}`);
        }
      });
    }
    expect(offenders).toEqual([]);
  });
});
