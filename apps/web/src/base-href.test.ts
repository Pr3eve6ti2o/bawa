// Regression test for the wallet-core WASM deep-route failure (T21).
//
// The Trust Wallet Core Emscripten loader fetches `wallet-core.wasm` from a
// bare relative URL, resolved against the document URL. Without a root base
// element, a full page load on a two-segment route (for example /assets/btc
// or /transactions/:id) fetched /assets/wallet-core.wasm, which the static
// host answers with index.html, so WASM initialisation failed and every
// derivation broke. Single-segment routes only worked by accident, because
// their directory is the site root.
//
// This test guards the HTML invariant only: exactly one <base href="/"> in
// <head>, before every other URL-bearing element. It does not assert any
// runtime WASM fetching, initialisation or navigation behaviour.
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import viteConfig from '../vite.config';

const indexHtml = readFileSync(
  join(dirname(fileURLToPath(import.meta.url)), '..', 'index.html'),
  'utf8',
);

// Strip HTML comments so apparent tags inside comments are not counted.
const withoutComments = indexHtml.replace(/<!--[\s\S]*?-->/g, '');

const headMatch = withoutComments.match(/<head[^>]*>([\s\S]*?)<\/head>/i);
if (headMatch === null) {
  throw new Error('apps/web/index.html has no <head> element');
}
const head = headMatch[1]!;

const baseTags = [...head.matchAll(/<base\b[^>]*>/gi)];

describe('web document base (T21 WASM deep-route regression)', () => {
  it('has exactly one <base> element in <head>', () => {
    expect(baseTags).toHaveLength(1);
  });

  it('sets the base href to exactly "/"', () => {
    const tag = baseTags[0]![0];
    const href = tag.match(/href\s*=\s*("[^"]*"|'[^']*'|[^\s>]+)/i)?.[1];
    expect(href).toBe('"/"');
  });

  it('places <base> before every other URL-bearing element', () => {
    const baseIndex = withoutComments.search(/<base\b[^>]*>/i);
    expect(baseIndex).toBeGreaterThanOrEqual(0);
    // Nothing URL-bearing (link[href], script[src]) may precede the base tag.
    const before = withoutComments.slice(0, baseIndex);
    expect(before).not.toMatch(/<link\b[^>]*href/i);
    expect(before).not.toMatch(/<script\b[^>]*src/i);
    // And at least one URL-bearing element exists after it (the app script),
    // so the ordering assertion is not vacuous.
    const after = withoutComments.slice(baseIndex);
    expect(after).toMatch(/<script\b[^>]*src/i);
  });
});

// Regression test for the `vite dev` wallet-creation failure (2026-11-28):
// vite.config's transformIndexHtml used to early-return when ctx.server was
// set, so the <base> rebase to the served base (/bawa/) only ran at build
// time. In dev the served page kept <base href="/"> while Vite served
// public/ (wallet-core.wasm) under /bawa/, so the Emscripten loader
// requested /wallet-core.wasm (404) and wallet creation failed with "The
// wallet could not be generated". The rebase must run in dev too; the CSP
// meta and build stamp stay build-only (a dev CSP would block Vite's
// inline react-refresh preamble and break HMR).
describe('vite config base rewrite (dev WASM regression)', () => {
  // The inline plugin is the third plugin (after react() and tailwindcss()).
  const plugin = (
    viteConfig.plugins as Array<{ name?: string } | Array<{ name?: string }>>
  )
    .flat()
    .find((p) => p?.name === 'bawa-csp-meta') as unknown as {
    configResolved: (config: unknown) => void;
    transformIndexHtml: (html: string, ctx: { server?: unknown }) => string;
  };

  it('finds the bawa-csp-meta plugin in vite.config', () => {
    expect(plugin).toBeDefined();
    expect(typeof plugin.transformIndexHtml).toBe('function');
  });

  it('rewrites <base> and the favicon to /bawa/ in dev (ctx.server set)', () => {
    plugin.configResolved({ base: '/bawa/' });
    const out = plugin.transformIndexHtml(indexHtml, { server: {} });
    expect(out).toContain('<base href="/bawa/" />');
    expect(out).toContain('href="/bawa/favicon.svg"');
    // Build-only injections stay out of dev.
    expect(out).not.toContain('Content-Security-Policy');
    expect(out).not.toContain('data-bawa-build');
  });

  it('rewrites <base> and injects the CSP meta at build (no ctx.server)', () => {
    plugin.configResolved({ base: '/bawa/' });
    const out = plugin.transformIndexHtml(indexHtml, {});
    expect(out).toContain('<base href="/bawa/" />');
    expect(out).toContain('href="/bawa/favicon.svg"');
    expect(out).toContain('Content-Security-Policy');
    expect(out).toContain('data-bawa-build');
  });

  it('leaves a root base (vite build --base /) as "/"', () => {
    plugin.configResolved({ base: '/' });
    const out = plugin.transformIndexHtml(indexHtml, {});
    expect(out).toContain('<base href="/" />');
    expect(out).toContain('href="/favicon.svg"');
  });

  // 1E-F27: the <base> / favicon / <html lang> replaces used to fail
  // silently when index.html drifted — the build shipped with the
  // wrong base or no stamp. Each now throws instead.
  it('throws when <base href="/" /> is absent (drifted index.html)', () => {
    plugin.configResolved({ base: '/bawa/' });
    const drifted = indexHtml.replace(
      '<base href="/" />',
      '<base href="/other/" />',
    );
    expect(() => plugin.transformIndexHtml(drifted, { server: {} })).toThrow(
      /<base href="\/" \/> not found/,
    );
  });

  it('throws when <html lang="en-GB"> is absent at build', () => {
    plugin.configResolved({ base: '/bawa/' });
    const drifted = indexHtml.replace('<html lang="en-GB">', '<html lang="fr">');
    expect(() => plugin.transformIndexHtml(drifted, {})).toThrow(
      /<html lang="en-GB"> not found/,
    );
  });

  it('throws when </head> is absent at build (CSP meta has nowhere to go)', () => {
    plugin.configResolved({ base: '/bawa/' });
    const drifted = indexHtml.replace('</head>', '');
    expect(() => plugin.transformIndexHtml(drifted, {})).toThrow(
      /<\/head> not found/,
    );
  });

  // 1E-F27: Vite rewrites <link href> asset URLs to the served base
  // BEFORE user transformIndexHtml hooks run, so in a real build the
  // hook receives the favicon already rebased to /bawa/favicon.svg —
  // the source form never matches there. That form must be accepted
  // (left alone), not thrown on.
  it('accepts the favicon already rebased by Vite (real-pipeline form)', () => {
    plugin.configResolved({ base: '/bawa/' });
    const preprocessed = indexHtml.replace(
      'href="/favicon.svg"',
      'href="/bawa/favicon.svg"',
    );
    const out = plugin.transformIndexHtml(preprocessed, { server: {} });
    expect(out).toContain('href="/bawa/favicon.svg"');
    expect(out).toContain('<base href="/bawa/" />');
  });

  it('throws when the favicon href is absent in both forms', () => {
    plugin.configResolved({ base: '/bawa/' });
    const drifted = indexHtml.replace('href="/favicon.svg"', 'href="/other.svg"');
    expect(() => plugin.transformIndexHtml(drifted, { server: {} })).toThrow(
      /href="\/favicon\.svg" not found/,
    );
  });
});

// 1E-F27: SW_VERSION was the constant 'bawa-sw-v1', so the shell/WASM
// cache names never changed and activate never cleaned an old cache.
// The version is now a content hash of the precache manifest + worker
// template: same content, same version; different shell, different
// version.
describe('vite config service worker version', () => {
  const plugin = (
    viteConfig.plugins as Array<{ name?: string } | Array<{ name?: string }>>
  )
    .flat()
    .find((p) => p?.name === 'bawa-sw') as unknown as {
    configResolved: (config: unknown) => void;
    generateBundle: (
      this: { emitFile: (file: unknown) => void },
      options: unknown,
      bundle: Record<string, unknown>,
    ) => void;
  };

  function entryChunk(fileName: string, imports: string[] = []) {
    return { type: 'chunk', isEntry: true, imports, fileName };
  }

  function emitSw(bundle: Record<string, unknown>): string {
    const emitted: Array<{ fileName?: string; source?: string }> = [];
    plugin.configResolved({
      base: '/bawa/',
      root: '/tmp/bawa-sw-test',
      build: { outDir: 'dist' },
    });
    plugin.generateBundle.call(
      { emitFile: (file) => emitted.push(file as never) },
      {},
      bundle,
    );
    expect(emitted).toHaveLength(1);
    expect(emitted[0]!.fileName).toBe('sw.js');
    return emitted[0]!.source as string;
  }

  function swVersion(source: string): string {
    const match = /const SW_VERSION = ["']([^"']+)["'];/.exec(source);
    if (match === null) throw new Error('SW_VERSION not found in emitted sw.js');
    return match[1]!;
  }

  it('finds the bawa-sw plugin in vite.config', () => {
    expect(plugin).toBeDefined();
    expect(typeof plugin.generateBundle).toBe('function');
  });

  it('derives a content-hashed version, not the constant bawa-sw-v1', () => {
    const source = emitSw({ 'assets/index-abc.js': entryChunk('assets/index-abc.js') });
    const version = swVersion(source);
    expect(version).not.toBe('bawa-sw-v1');
    expect(version).toMatch(/^bawa-sw-[0-9a-f]{12}$/);
    expect(source).not.toContain('__BAWA_SW_VERSION__');
    expect(source).not.toContain('__BAWA_WASM_VERSION__');
    expect(source).not.toContain('__BAWA_PRECACHE_URLS__');
    // Iter66: the WASM cache version is a hash of the wasm bytes,
    // stable across shell-only changes.
    const wasm = /const WASM_VERSION = ["']([^"']+)["'];/.exec(source);
    expect(wasm?.[1]).toMatch(/^[0-9a-f]{12}$/);
  });

  it('is stable for the same shell and changes when the shell changes', () => {
    const bundle = { 'assets/index-abc.js': entryChunk('assets/index-abc.js') };
    const first = swVersion(emitSw(bundle));
    const second = swVersion(emitSw(bundle));
    expect(second).toBe(first);
    const changed = swVersion(
      emitSw({
        'assets/index-abc.js': entryChunk('assets/index-abc.js', [
          'assets/shared-def.js',
        ]),
        'assets/shared-def.js': {
          type: 'chunk',
          isEntry: false,
          imports: [],
          fileName: 'assets/shared-def.js',
        },
      }),
    );
    expect(changed).not.toBe(first);
  });
});

describe('web document head browser hints (iter67)', () => {
  it('declares light colour scheme and no telephone linkifying', () => {
    expect(head).toMatch(/<meta name="color-scheme" content="light" \/>/);
    expect(head).toMatch(
      /<meta name="format-detection" content="telephone=no" \/>/,
    );
  });

  it('lets an iOS home-screen install open standalone', () => {
    expect(head).toMatch(
      /<meta name="apple-mobile-web-app-capable" content="yes" \/>/,
    );
    expect(head).toMatch(
      /<meta name="apple-mobile-web-app-title" content="Bawa" \/>/,
    );
  });
});
