import { createHash } from 'node:crypto'
import { execSync } from 'node:child_process'
import { existsSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'
import {
  CONTENT_SECURITY_POLICY_META,
  SECURITY_HEADERS,
} from './src/app/security-headers'

// Security headers (T47). The CSP is enforced two ways for the built app:
// 1. `preview.headers` below — HTTP headers on `vite preview` responses.
// 2. A <meta> CSP injected into dist/index.html at BUILD time only (see the
//    transformIndexHtml plugin). It is NOT in source index.html and NOT
//    injected in dev: Vite dev injects an inline react-refresh preamble that
//    a script-src 'self' policy would block, breaking `npm run dev` / HMR.
//    The meta carries CONTENT_SECURITY_POLICY_META: the header policy minus
//    frame-ancestors, which a <meta> tag cannot set (browsers ignore it and
//    log a console error). Production hosts serving dist/ statically must
//    send the same headers (see README.md "Security and honest limits").
// Dev server headers are deliberately minimal (no CSP): localhost dev is not
// a deployment target, and a dev CSP would break HMR without protecting users.
// GitHub Pages (panel-rebuild/pages-base): the <base> tag must match the
// served base, in dev as well as at build, or relative URLs (e.g.
// wallet-core.wasm) resolve to the domain root instead of /bawa/.
// Captured from the resolved config.
let resolvedBase = '/'
let resolvedOutDir = 'dist'

// G-9 (Lane T2, 2026-11-28): build stamp — the source commit + build
// time, injected into dist/index.html so the served artifact identifies
// itself. Generated at build time from git; falls back to 'unknown'
// when git is unavailable (e.g. a source tarball). Never hardcoded.
function buildStamp(): { commit: string; time: string } {
  let commit = 'unknown'
  try {
    commit = execSync('git rev-parse --short HEAD', {
      encoding: 'utf-8',
    }).trim()
  } catch {
    commit = 'unknown'
  }
  return { commit, time: new Date().toISOString() }
}
const { commit: buildCommit, time: buildTime } = buildStamp()

// 1E-F27: a String.replace that matches nothing returns its input
// unchanged, so a drifted <base>, favicon href or <html> tag used to
// ship a build with the wrong base (wallet creation 404s under dev)
// or no build stamp — silently. Fail the build instead: the same
// fail-loud rule the bawa-sw plugin already applies to its
// placeholders.
function replaceOrThrow(html: string, search: string, replacement: string, what: string): string {
  if (!html.includes(search)) {
    throw new Error(
      `bawa-csp-meta: ${what} not found in index.html — index.html drifted from vite.config.ts`,
    )
  }
  return html.replace(search, replacement)
}

// 1E-F27: Vite rewrites <link href> asset URLs to the served base
// BEFORE user transformIndexHtml hooks run, so at hook time the favicon
// is already href="/bawa/favicon.svg" (verified first-hand in a real
// build) and the source form never matches — the old replace was a
// silent no-op in the real pipeline, accidentally correct because Vite
// had already done the rebase. Accept either form: rebase the source
// form, leave the already-rebased form, throw if neither is present.
// (The <base> tag is NOT rewritten by Vite — verified first-hand — so
// its rebase genuinely runs here; the already-rebased form is accepted
// for the same robustness.)
function rebaseBase(html: string): string {
  if (html.includes('<base href="/" />')) {
    return html.replace('<base href="/" />', `<base href="${resolvedBase}" />`)
  }
  if (html.includes(`<base href="${resolvedBase}" />`)) {
    return html
  }
  throw new Error(
    'bawa-csp-meta: <base href="/" /> not found in index.html — index.html drifted from vite.config.ts',
  )
}

function rebaseFavicon(html: string): string {
  if (html.includes('href="/favicon.svg"')) {
    return html.replace('href="/favicon.svg"', `href="${resolvedBase}favicon.svg"`)
  }
  if (html.includes(`href="${resolvedBase}favicon.svg"`)) {
    return html
  }
  throw new Error(
    'bawa-csp-meta: href="/favicon.svg" not found in index.html — index.html drifted from vite.config.ts',
  )
}

export default defineConfig({
  // GitHub Pages (panel-rebuild/pages-base): served under /bawa/ —
  // Vite rewrites asset URLs to this prefix (the plugin below rewrites <base>).
  base: '/bawa/',
  resolve: {
    // Lane C (bundle-size gate): 'long' shipped twice — long/index.js
    // (send.ts) and long/umd/index.js (protobufjs via wallet-core).
    // One copy: every importer gets the package's main entry.
    alias: [
      {
        find: /^long$/,
        // The ESM source; the UMD build is generated from it, so the
        // two copies were the same library twice.
        replacement: fileURLToPath(
          new URL('./node_modules/long/index.js', import.meta.url),
        ),
      },
    ],
  },
  plugins: [
    react(),
    tailwindcss(),
    {
      name: 'bawa-csp-meta',
      configResolved(config) {
        resolvedBase = config.base
      },
      transformIndexHtml(html, ctx) {
        // The <base> tag must match the served base in BOTH dev and build:
        // Vite serves the app (and public/, i.e. wallet-core.wasm) under
        // config.base (/bawa/), while source index.html hardcodes
        // <base href="/" />. The Emscripten loader resolves the bare
        // relative URL `wallet-core.wasm` against the document base, so
        // with the dev base left at "/" it requested /wallet-core.wasm
        // (404) instead of /bawa/wallet-core.wasm, and wallet creation
        // failed under `vite dev` ("The wallet could not be generated").
        // This hook used to early-return when ctx.server was set, so the
        // rebase only ever ran at build time. The favicon href is rebased
        // the same way as <base>, so dev serves /bawa/favicon.svg too.
        const withBase = rebaseFavicon(rebaseBase(html))
        // Build only from here: the CSP meta stays out of dev (Vite dev
        // injects an inline react-refresh preamble that a script-src
        // 'self' policy would block, breaking `npm run dev` / HMR), and
        // the build stamp identifies the built artifact.
        if (ctx.server) return withBase
        const meta =
          `<meta http-equiv="Content-Security-Policy" content="${CONTENT_SECURITY_POLICY_META}">`
        // G-9 build stamp (Lane T2): source commit + build time, as an
        // HTML comment and a data attribute on <html> (readable in the
        // DOM as document.documentElement.dataset.bawaBuild).
        const withStamp = replaceOrThrow(
          withBase,
          '<html lang="en-GB">',
          `<html lang="en-GB" data-bawa-build="${buildCommit} ${buildTime}">`,
          '<html lang="en-GB">',
        )
        const stampComment = `<!-- Bawa build: ${buildCommit} ${buildTime} -->`
        // Insert before the LAST </head>: a first-occurrence replace breaks
        // if any earlier literal (e.g. a comment) contains the string.
        // A missing </head> used to return the page without the CSP meta
        // at all — same silent failure as the replaces above, so it
        // throws too.
        const headClose = withStamp.lastIndexOf('</head>')
        if (headClose === -1) {
          throw new Error(
            'bawa-csp-meta: </head> not found in index.html — index.html drifted from vite.config.ts',
          )
        }
        return withStamp.slice(0, headClose) + meta + '\n  ' + stampComment + '\n  ' + withStamp.slice(headClose)
      },
    },
    {
      // Lane 3D (Rank 4): app-shell service worker. Emits dist/sw.js as a
      // separate static file (never in dist/assets/*.js, so it is outside
      // the bundle-size gate) with the shell precache manifest injected
      // into scripts/sw-template.mjs. Precached: the entry chunk and
      // every chunk it statically imports (the whole boot path),
      // hashed CSS/fonts/logos, favicon, index.html and the offline
      // fallback. NEVER precached: wallet-core.wasm (10.4 MB), the
      // lazy engine/adapters/jsQR chunks and lazy route chunks —
      // they load on demand (Lane J) and the worker runtime-caches the
      // WASM after its first use. The build fails loudly if the template
      // placeholders are not replaced, or if a manifest-listed shell
      // file is missing from dist/ (closeBundle guard below).
      name: 'bawa-sw',
      configResolved(config) {
        resolvedBase = config.base
        resolvedOutDir = join(config.root, config.build.outDir)
      },
      generateBundle(_options, bundle) {
        const manifest: string[] = []
        // The boot path is the entry chunk PLUS every chunk it
        // statically imports (Rolldown splits React, the runtime and
        // shared modules into separate chunks). ALL of them must be
        // precached: the first page loads before the worker activates,
        // so its chunk fetches bypass the worker and never populate
        // the runtime cache — precaching only the entry would leave
        // the cached shell unable to boot offline (diagnosed
        // 2026-11-29: all boot chunks failed offline with
        // net::ERR_FAILED while the shell itself was served).
        const bootChunks = new Set<string>()
        const queue = Object.entries(bundle)
          .filter(([, entry]) => entry.type === 'chunk' && entry.isEntry)
          .map(([fileName]) => fileName)
        while (queue.length > 0) {
          const fileName = queue.pop()
          if (fileName === undefined || bootChunks.has(fileName)) continue
          bootChunks.add(fileName)
          const chunk = bundle[fileName]
          if (chunk !== undefined && chunk.type === 'chunk') {
            for (const dep of chunk.imports) queue.push(dep)
          }
        }
        for (const fileName of bootChunks) {
          manifest.push(`${resolvedBase}${fileName}`)
        }
        for (const [fileName, entry] of Object.entries(bundle)) {
          if (
            entry.type !== 'chunk' &&
            fileName.startsWith('assets/') &&
            /\.(?:css|woff2|webp|svg|png)$/.test(fileName)
          ) {
            manifest.push(`${resolvedBase}${fileName}`)
          }
        }
        // The shell files are not in the bundle object at
        // generateBundle time (index.html is emitted by the HTML
        // plugin after this hook; offline.html, offline.js and
        // favicon.svg are public/ files copied to dist/ in
        // writeBundle), so they are listed unconditionally — the
        // closeBundle hook below fails the build if any of them is
        // missing from dist/. offline.js is precached with the
        // offline page (1E-F29): the retry button's script must be
        // available while offline, or the button does nothing.
        // Iter66: the manifest and PWA icons are precached too;
        // an installed/offline launch could not fetch them.
        for (const extra of [
          'favicon.svg',
          'index.html',
          'offline.html',
          'offline.js',
          'manifest.webmanifest',
          'icon-192.png',
          'icon-512.png',
          'icon-maskable-512.png',
        ]) {
          manifest.push(`${resolvedBase}${extra}`)
        }
        const template = readFileSync(
          fileURLToPath(
            new URL('./scripts/sw-template.mjs', import.meta.url),
          ),
          'utf-8',
        )
        // 1E-F27: SW_VERSION was the constant 'bawa-sw-v1', so the shell
        // and WASM cache names never changed across builds and activate
        // never cleaned an old cache — a file dropped from the precache
        // manifest lingered in the same-named cache forever. The version
        // is now a content hash of the precache manifest plus the worker
        // template: it changes exactly when the shell content or the
        // worker logic changes, and stays put when a rebuild changes
        // nothing. (The manifest is hashed sorted, so chunk iteration
        // order cannot churn the version.)
        const swVersion = `bawa-sw-${createHash('sha256')
          .update(JSON.stringify([...manifest].sort()))
          .update(template)
          .digest('hex')
          .slice(0, 12)}`
        // Iter66: the WASM cache name is a hash of the wasm
        // bytes, so a shell-only deploy keeps the 10.36 MB
        // runtime cache instead of deleting it on activate.
        // Hash the pinned package bytes, not public/: the public
        // copy is a gitignored build artifact that does not exist
        // yet when CI runs vitest before copy-wasm (the first
        // version of this read public/ and failed CI with
        // ENOENT). The package file exists after npm ci, and
        // copy-wasm integrity-checks it against the same pin.
        const wasmPath = [
          './node_modules/@trustwallet/wallet-core/dist/lib/wallet-core.wasm',
          './public/wallet-core.wasm',
        ]
          .map((rel) => fileURLToPath(new URL(rel, import.meta.url)))
          .find((candidate) => existsSync(candidate))
        if (wasmPath === undefined) {
          throw new Error(
            'bawa-sw: wallet-core.wasm not found — run npm ci (and copy-wasm) before building',
          )
        }
        const wasmVersion = createHash('sha256')
          .update(readFileSync(wasmPath))
          .digest('hex')
          .slice(0, 12)
        const source = template
          .replace(
            "// __BAWA_SW_VERSION__: replaced at build time\nconst SW_VERSION = 'dev';",
            `const SW_VERSION = ${JSON.stringify(swVersion)};`,
          )
          .replace(
            "// __BAWA_WASM_VERSION__: replaced at build time\nconst WASM_VERSION = 'dev';",
            `const WASM_VERSION = ${JSON.stringify(wasmVersion)};`,
          )
          .replace(
            '// __BAWA_PRECACHE_URLS__: replaced at build time\nconst PRECACHE_URLS = [];',
            `const PRECACHE_URLS = ${JSON.stringify(manifest)};`,
          )
        if (
          source.includes('__BAWA_SW_VERSION__') ||
          source.includes('__BAWA_WASM_VERSION__') ||
          source.includes('__BAWA_PRECACHE_URLS__')
        ) {
          throw new Error(
            'bawa-sw: placeholder replacement failed — scripts/sw-template.mjs drifted from vite.config.ts',
          )
        }
        this.emitFile({ type: 'asset', fileName: 'sw.js', source })
      },
      closeBundle() {
        // Guard the unconditional manifest entries above: the shell
        // files must actually exist in dist/ after the build writes.
        for (const file of [
          'favicon.svg',
          'index.html',
          'offline.html',
          'offline.js',
          'manifest.webmanifest',
          'icon-192.png',
          'icon-512.png',
          'icon-maskable-512.png',
          'sw.js',
        ]) {
          if (!existsSync(join(resolvedOutDir, file))) {
            throw new Error(`bawa-sw: expected dist file missing: ${file}`)
          }
        }
      },
    },
  ],
  server: {
    headers: {
      'X-Content-Type-Options': 'nosniff',
      'Referrer-Policy': 'no-referrer',
    },
  },
  build: {
    // Lane F (2026-11-20): never inline images as base64 data URIs. The
    // 10 chain/token logos are WebP, 1.2–3.5 KB each — under Vite's 4 KB
    // default, so they were inlined into the first-paint JS chunk
    // (+32.5 KB, including 6 ERC-20 logos no screen displays yet).
    // As separate files they are fetched on demand, only when an asset
    // row renders them; the first-paint chunk stays logo-free.
    assetsInlineLimit: 0,
  },
  preview: {
    headers: SECURITY_HEADERS,
  },
})
