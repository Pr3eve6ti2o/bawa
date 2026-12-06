# Bawa bundle: what is inside it (sonda analysis)

**Date:** 2026-11-29 · **Lane:** survey follow-through, Lane 1 · **Tool:** [sonda](https://github.com/filipsobol/sonda) 0.14.0 (MIT) · **Base:** token-gaps `6d60fb53` · **Branch:** `survey-l1-registry`

> **Scope: analysis only.** No bundle code was changed. The performance programme owns bundle fixes; this file is the evidence base it works from. The numbers below describe the bundle at token-gaps `6d60fb53` on 2026-11-29 — they are a dated record, not the current bundle. For the current bundle (budget 6,000,000; live bundle `index-BXoaQnSf.js` at main `5937f5d4`), see the live gates, not this file.
>
> **What you will be able to do after reading this page:** name the biggest contributor to the bundle and its share, explain why the wire size and the parse cost tell different stories, list the surprises the analysis found, and reproduce the analysis yourself.
>
> **Terms used here.** The *bundle* is the JavaScript the build outputs — the files the browser downloads and parses. A *chunk* is one output file. *Minified* means whitespace and names stripped for size; *gzip* is the compressed size actually sent over the wire. The *budget* is the maximum total JavaScript the gate allows (6,000,000 bytes, re-baselined by owner order 2026-11-26 — see the expansion programme record for the history).

## Contents

- [Method](#method)
- [Headline numbers](#headline-numbers)
- [Top 15 chunks (minified bytes / gzip)](#top-15-chunks-minified-bytes--gzip)
- [The one big fact: the boundary chunk is one generated file](#the-one-big-fact-the-boundary-chunk-is-one-generated-file)
- [What is inside the other big chunks](#what-is-inside-the-other-big-chunks)
- [Top packages by source size (pre-minification, from sourcemaps)](#top-packages-by-source-size-pre-minification-from-sourcemaps)
- [Surprises](#surprises)
- [Issues reported by sonda (17 warnings, 0 errors)](#issues-reported-by-sonda-17-warnings-0-errors)
- [What this lane did NOT do](#what-this-lane-did-not-do)

## Method

sonda is a bundler plugin, not a standalone CLI (its only bin is `sonda-angular`), so it was run as a one-off Vite-plugin build that does **not** touch the shipped build:

- `sonda@0.14.0` installed with `npm install --no-save` (dev-only; `package.json` / `package-lock.json` untouched, nothing bundled).
- A temporary script (`.sonda-analysis.mjs` in `apps/web`, deleted after the run) called Vite's `build()` with the project's own `vite.config.ts`, plus `SondaVitePlugin({ format: ['html','json'], open: false, gzip: true, deep: true, sources: true })`, with `build.sourcemap: true` and output to a scratch directory so the real `dist/` is untouched.
- The production build was run separately first (`npm run build`, exit 0, palette audit passed). The analysis build's chunk hashes are identical to the production build's, and its JS total differs by only 2,343 bytes (sourcemap build), so the attribution below describes the shipped bundle.

To reproduce: `npm install --no-save sonda`, re-create the one-off script above (Vite `build()` + `SondaVitePlugin`, sourcemaps on, scratch `outDir`), run it with Node 22, and read the JSON report. The full interactive HTML report is not committed (multi-MB); the numbers that matter are in this file. The identical chunk hashes are what make the reproduction trustworthy: if your analysis build's hashes differ from the production build's, the attribution does not describe the shipped bundle, and the run must be redone.

## Headline numbers

| | bytes |
|---|---:|
| Total JS, production build (`dist/assets/*.js`) | 4,578,664 |
| Total JS, sonda analysis build | 4,581,007 |
| Total JS, gzip (sonda) | 797,102 |
| Budget | 6,000,000 |
| Headroom vs budget | 1,421,336 |
| Script assets | 52 |
| Modules attributed | 1,870 |

The bundle passes the budget with ~1.42 MB headroom. The wire size is small (797 KB gzip) — the cost of this bundle is parse/compile time on load, not bytes on the wire. That distinction drives the whole analysis: a bundle can be cheap to download and expensive to start, and this one is.

## Top 15 chunks (minified bytes / gzip)

| Chunk | Uncompressed | Gzip | What it is |
|---|---:|---:|---|
| `boundary-T9AT3IfI.js` | 2,906,662 | 285,260 | Trust Wallet Core engine boundary |
| `index-BVqGHzqc.js` | 483,164 | 143,994 | App entry: React + dashboard |
| `adapters-IVk7DzPy.js` | 285,680 | 82,155 | Chain adapters (viem-heavy, 259 modules) |
| `jsQR-DKN-3Dyy.js` | 130,028 | 46,678 | QR scanning (lazy chunk) |
| `dist-z10VmA_n.js` | 122,718 | 23,035 | STON.fi Omniston SDK |
| `send-BHE5rPJF.js` | 67,190 | 17,983 | Send screens |
| `import-wallet-UO9QyFLG.js` | 56,005 | 20,466 | Import wallet |
| `address-book-Bfh1E4jw.js` | 54,275 | 16,308 | Address book |
| `receive-CJvbdQpi.js` | 53,265 | 14,404 | Receive screens |
| `chains-Dq7lM7nC.js` | 38,696 | 9,831 | Chain data |
| `swap-CpGPCSEJ.js` | 37,223 | 10,507 | Swap screens |
| `prices-Dtt1X3GO.js` | 32,433 | 10,838 | Prices |
| `wallet-context-DV9lwbgZ.js` | 28,818 | 8,778 | Wallet state |
| `secp256k1-cUrgEfIM.js` | 26,634 | 10,315 | secp256k1 |
| `wallet-management-CXdFAr6y.js` | 20,932 | 5,956 | Wallet management |

## The one big fact: the boundary chunk is one generated file

`boundary-T9AT3IfI.js` is **63.5% of all JS** (2,906,662 of 4,581,007). Inside it (29 modules, fully attributed):

| Module | Bytes | Share of chunk |
|---|---:|---:|
| `node_modules/@trustwallet/wallet-core/dist/generated/core_proto.js` | 2,793,925 | 96.1% |
| `node_modules/@trustwallet/wallet-core/dist/lib/wallet-core.js` | 60,373 | 2.1% |
| `src/engine/boundary.ts` | 11,732 | 0.4% |
| `node_modules/long/index.js` | 10,305 | 0.4% |
| protobufjs reader/writer/minimal + the rest | ~20,000 | 0.7% |

So **one generated protobuf file — `core_proto.js` — is ~61% of the entire JS bundle**. It gzips 11.5:1 (243 KB), so it is cheap on the wire and expensive at parse/compile. Any serious bundle reduction starts here (e.g. generating a pruned protobuf surface, or loading the core lazily) — that is the performance programme's call, not this lane's. Bawa's own boundary code is 11,732 bytes (0.4% of the chunk): the weight is the generated definitions, not the wallet's code.

## What is inside the other big chunks

- **index (483 KB):** `react-dom` production client 174,647 (36%); `react-router` 39,123; then Bawa's own code — `dashboard.tsx` 25,889, `payment-links.ts` 25,581, `asset-rows.tsx` 24,475, `asset-detail.tsx` 24,143, `create-wallet.tsx` 12,643, `adapters/ton.ts` 10,083, `app.tsx` 10,057.
- **adapters (286 KB, 259 modules):** viem dominates — `viem/constants/contracts.ts` 16,840, `viem/errors/*` ~30,000 across files, `viem/actions/*` ~25,000, `ox/core/internal/abiParameters.ts` 5,976; Bawa's own adapters are small beside it (`evm.ts` 9,840, `trx.ts` 7,367, `sol.ts` 7,285).
- **jsQR (130 KB):** 99.9% `jsQR.js` (129,892) in its own lazy chunk — good splitting; it loads only for QR scanning.
- **dist / STON.fi (123 KB):** `@ston-fi/omniston-sdk` 86,693 (71%), `json-rpc-2.0` ~13,000, `rxjs` ~10,000, `tslib` 3,957.
- **send (67 KB):** `send.tsx` 45,854, `send-review.tsx` 7,532, `qr-scanner.tsx` 5,555, `clear-signing.ts` 2,144.

## Top packages by source size (pre-minification, from sourcemaps)

These are source sizes, not minified contributions — they show where the weight originates, not what ships byte-for-byte. A package with a large source size and a small minified contribution is mostly tree-shaken away; a package large in both is genuinely in the bundle.

| Package | Source bytes |
|---|---:|
| `@trustwallet/wallet-core` | 10,919,139 |
| `viem` | 2,633,413 |
| `ox` | 769,985 |
| `react-dom` | 545,403 |
| `react-router` | 461,818 |
| `jsqr` | 256,885 |
| `rxjs` | 220,668 |
| `@noble/curves` | 174,293 |
| `@noble/hashes` | 144,368 |
| `@ston-fi/omniston-sdk` | 142,096 |
| `protobufjs` | 55,586 |
| `qrcode.react` | 44,840 |
| `long` | 44,190 |
| `abitype` | 41,673 |

Bawa's own largest sources: `src/screens/send.tsx` 87,632, `src/wallet/send.ts` 86,922, `src/wallet/chains.ts` 68,163, `src/wallet/payment-links.ts` 58,529, `src/screens/swap.tsx` 54,032, `src/state/wallet-context.tsx` 52,652.

## Surprises

1. **The "4.5 MB bundle" is mostly one generated file.** `core_proto.js` (Trust Wallet Core protobuf definitions) is 61% of all JS. The wallet's own code and React are a minority.
2. **viem's chain/ABI tables are the second weight.** viem is 2.63 MB of source, including `tempo/Abis.js` (330,580), `tempo/actions/token.js` (117,561), `op-stack/abis.js` (59,841), `tempo/actions/dex.js` (66,598), `tempo/actions/accessKey.js` (53,381) and `chains/index.js` (45,072). The Tempo + OP-Stack ABI surface ships whether or not the wallet uses it.
3. **jsQR is well split** (own lazy chunk, 130 KB) — but it is still 130 KB for one feature; worth knowing when the QR scanner loads.
4. **The STON.fi SDK chunk is named `dist-*.js`** (122 KB, 71% Omniston SDK) — the opaque chunk name hides what it is; a rename would help future readers.
5. **Duplicated dependencies (4):** `@noble/hashes` ships from two paths (`node_modules/@scure/bip39/node_modules/@noble/hashes` and `node_modules/@noble/hashes`); `@scure/bip39` from two (`node_modules/@scure/bip39` and `node_modules/ox/node_modules/@scure/bip39`); `@radix-ui/react-primitive` from two (nested under `react-label`); `@radix-ui/react-slot` from three (nested under `react-primitive` and `react-collection`). Small today, but a dedupe pass (overrides / hoisting) removes real duplicates.
6. **13 circular imports, all inside dependencies** — `ox` (3), `protobufjs` (1), `viem` (9, including one 4-module cycle in `tempo/actions`). None in Bawa's own `src/`. They are warnings, not errors, and they belong to the upstream packages.
7. **Vite also warns** `[INEFFECTIVE_DYNAMIC_IMPORT]`: `src/screens/asset-list.tsx` is dynamically imported by `app.tsx` but statically imported by `dashboard.tsx`, so the dynamic import moves nothing into a separate chunk.
8. **gzip tells a different story than bytes:** the boundary chunk gzips to 285 KB (9.8% of its size) while the index chunk gzips to 144 KB (29.8%). The bundle's wire cost (797 KB total gzip) is dominated by the index + adapters chunks, not by the giant protobuf file.

## Issues reported by sonda (17 warnings, 0 errors)

- 13 circular imports (see surprise 6 for the full list; all in `ox`, `protobufjs`, `viem`).
- 4 duplicated dependencies (see surprise 5).

## What this lane did NOT do

No bundle code was changed. No dependency was added to `package.json`, no chunk was re-split, no import was touched. The findings above are handed to the performance programme (§72), which owns bundle fixes.

## Next step

For the performance programme that owns the fixes, see [DECISIONS.md](DECISIONS.md) §72. For the release procedure's bundle-size gate, see [release procedure](release-procedure.md) §2.
