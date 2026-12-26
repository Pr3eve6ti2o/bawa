// 1E-F29: the offline page's retry button used an inline onclick,
// which script-src 'self' (no 'unsafe-inline', no hash for this
// page) blocks whenever the page is served with headers — the page
// only worked on GitHub Pages, where no headers are delivered. The
// handler now lives in the external same-origin offline.js, which the
// service worker precaches with the page so the button works offline.
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';

const publicDir = join(
  dirname(fileURLToPath(import.meta.url)),
  '..',
  '..',
  'public',
);
const offlineHtml = readFileSync(join(publicDir, 'offline.html'), 'utf8');
const offlineJs = readFileSync(join(publicDir, 'offline.js'), 'utf8');

describe('offline page (CSP-safe retry)', () => {
  it('has no inline event handler attributes', () => {
    expect(offlineHtml).not.toMatch(/\son\w+\s*=/i);
  });

  it('has no inline <script> block', () => {
    expect(offlineHtml).not.toMatch(/<script(?![^>]*\bsrc=)/i);
  });

  it('loads the retry handler from the external same-origin offline.js', () => {
    expect(offlineHtml).toContain('<script src="offline.js"></script>');
  });

  it('keeps the Try again button, wired by id', () => {
    expect(offlineHtml).toContain('<button type="button" id="retry-button">Try again</button>');
    expect(offlineJs).toContain("getElementById('retry-button')");
    expect(offlineJs).toContain("addEventListener('click'");
    expect(offlineJs).toContain('window.location.reload()');
  });
  it('carries its own CSP meta (static hosting sets no headers)', () => {
    expect(offlineHtml).toContain('http-equiv="Content-Security-Policy"');
    expect(offlineHtml).toContain("default-src 'none'");
    expect(offlineHtml).toContain("script-src 'self'");
    expect(offlineHtml).toContain("base-uri 'none'");
  });
});
