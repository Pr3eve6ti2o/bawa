// generate-spa-route-fallbacks.mjs — Lane D3 (Lane C F4).
//
// GitHub Pages serves a static site: a direct load of a deep SPA route
// (/bawa/assets, /bawa/send, ...) has no file behind it, so Pages
// answers with the 404.html fallback and an HTTP 404 document status.
// The app still boots (404.html is a copy of index.html), so users see
// nothing wrong — but link previews, crawlers and any status-based
// check see a 404.
//
// Fix: after `vite build`, copy dist/index.html into a directory for
// every STATIC route, so Pages serves the app shell with HTTP 200 at
// those paths. The route list is parsed from the router itself
// (src/app/app.tsx) — single source, no checked-in list to drift.
// Skipped: "/" (dist/index.html already), "*" (catch-all), and dynamic
// segments (assets/:chain, assets/:chain/:token, transactions/:id —
// no literal directory can cover a parameter; those keep the 404.html
// fallback, which is the correct behaviour for an unbounded path).
//
// Asset paths in index.html are absolute under the Vite base (/bawa/),
// so the copies load the same bundle from any route depth. The 404.html
// copy the publish step makes is unchanged: unknown routes still fall
// back through it.
//
// Usage: node scripts/generate-spa-route-fallbacks.mjs (runs as the
// last step of `npm run build` / `npm run build:e2e`).
import { cpSync, existsSync, mkdirSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const dist = join(root, 'dist');
const indexHtml = join(dist, 'index.html');
const routerSrc = join(root, 'src', 'app', 'app.tsx');

if (!existsSync(indexHtml)) {
  console.error('generate-spa-route-fallbacks: dist/index.html missing — run vite build first');
  process.exit(1);
}

const src = readFileSync(routerSrc, 'utf-8');
const found = [...src.matchAll(/<Route\s+path="([^"]+)"/g)].map((m) => m[1]);
// Filter BEFORE normalising: "*" normalises to "/*", which a post-hoc
// '*' check would miss (first version of this script wrote a literal
// dist/*/index.html). Dynamic segments are filtered here too.
const staticRaw = found.filter((p) => p !== '*' && !p.includes(':'));
// Nested routes are relative ("assets", "pay/create"); the one top-level
// route is absolute ("/pay"). Normalise to absolute paths.
const routes = staticRaw.map((p) => (p.startsWith('/') ? p : `/${p}`));
const staticRoutes = routes.filter((p) => p !== '/');
const unique = [...new Set(staticRoutes)].sort();

if (unique.length < 20) {
  console.error(
    `generate-spa-route-fallbacks: parsed only ${unique.length} static routes from app.tsx (expected >= 20) — the Route syntax may have changed; refusing to guess`,
  );
  process.exit(1);
}

for (const route of unique) {
  const dir = join(dist, route);
  mkdirSync(dir, { recursive: true });
  cpSync(indexHtml, join(dir, 'index.html'));
}
console.log(`generate-spa-route-fallbacks: wrote ${unique.length} route fallbacks (${unique.join(', ')})`);
