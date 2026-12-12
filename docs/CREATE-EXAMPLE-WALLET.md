# Create the example web wallet

> **Current state (2026-12-12, UI-upgrade programme batches 0-15 — primitives, unblocks and shells, Security/API, Receive/Buy, creation, home/nav, NFT preview and real path, cons/docs, Send/Swap, Networks/Wallets, accessibility/performance/E2E, docs/CI sync, final recheck and showcase retake, payment/backup, second recheck):** batches 0-15 are merged and the live site serves the latest published build of this branch (no commit or bundle pin here by design — pins go stale on every publish; the dated record is DECISIONS §98-§114). The bundle budget is 6,000,000 bytes. Counts: 95 chains supported, 73 expanded, 71 balance-verified, 30 history-verified and payable; NFT lookup 16 chains checked, 79 named not checked. Vitest at batches 14-16: 200 files, 5,146 passed, 5 skipped; mocked E2E 37 passed (manifest E2E-20). Verify against a fresh `ls-remote` before quoting any of these pins. The dated update notes below are the record of how the live build moved; read the newest one first, then the procedure.
>
> _Last verified: 2026-11-29, from `panel-rebuild/token-gaps` at `75429bb9` (Node v22.23.4; `npm run build` exit 0, total JS 4,578,155, entry `index-Ba_-F3Kb.js` at that tip — the live site serves this build, gh-pages `4282736b`; vitest 130 files, 3,591 passed + 5 skipped). The Welcome screen render in headless Chromium (Create, Import and Watch-a-wallet options) and the preview-root / `wallet-core.wasm` 200s were verified 2026-11-27 at `33f1ff1` (not re-run in this lane — no live browser for a subagent)._
>
> **Update (2026-12-11, main `5efcbc67`):** the live site now serves main `5efcbc67` (`index-BTCoa3KF.js`, gh-pages `378b6f80`, live re-check 2026-12-11, 0 page errors at 1280/390/412); pay-create generation end to end, the H1 split line on a watched wallet, and the networks toggle 22→23→22 were re-proven on this exact bundle by the live deep check. The 2026-12-07 line below is the dated record.
> **Update (2026-12-07, docs-rewrite-w3):** the live site served main `5937f5d4` (`index-BXoaQnSf.js`); the 2026-12-06 line below is the dated record.
> **Update (2026-12-06, Deep Audit 2 follow-up, main `e3b89f10`):** the live site now serves main `e3b89f10` (`index-C4hFKQHl.js`, gh-pages `3c60b1af`, republished 2026-12-06); gates at main `e3b89f10` (Deep Audit 2, hands-on, 0 Sol calls): vitest 185 files, 4,778 passed + 5 skipped, 0 failed; bundle total JS 5,049,194 / 6,000,000 (gate build, entry `index-DueOzV9_.js`); check-links OK (263 files); secret-scan OK. The 2026-12-05 line below is the dated record.
> **Update (2026-12-05, docs-refresh-3, main `1f8bcb64`):** the live site now serves main `1f8bcb64` (`index-CePS6jUg.js`, gh-pages `b3956e10`, republished 2026-12-05); gates at main `1f8bcb64` (docs-refresh-3, hands-on, 0 Sol calls): vitest 184 files, 4,722 passed + 5 skipped, 0 failed; bundle total JS 5,022,560 / 6,000,000 (live republish build; merge-tip build 5,021,850); root 429 ok + 28 PASS register-links (457 checks); secret-scan OK. The 2026-12-04 lines below are the dated record.
> **Update (2026-12-04, docs-refresh-2):** the live site now serves main `a3a9a246` (`index-C9wBy08H.js`, gh-pages `e6c59778`, republished 2026-12-04); gates at main `a3a9a246` (follow-ups lane gates + re-runs first-hand here): vitest 178 files, 4,613 passed + 5 skipped, 0 failed; bundle total JS 4,997,569 / 6,000,000; root 429 ok + 28 PASS register-links (457 checks); Gradle 381/381 ×2 (354 app + 27 core); check-links OK (259 files); secret-scan OK. The 2026-12-04 line below is the dated record.
> **Update (2026-12-04, docs-refresh-2, rebased onto cafe6cf0):** the live site now serves main `cafe6cf0` (`index-CUfsEb2B.js`, gh-pages `d83dc134`, republished 2026-12-04); gates at main `cafe6cf0` (BSC/Base finish merge-tip gates): vitest 180 files, 4,678 passed + 5 skipped, 0 failed; bundle total JS 5,024,248 / 6,000,000 (live republish build; merge-tip build 5,023,538); secret-scan OK.
> **Update (2026-12-04, fix-remainders R1-pins lane):** the live site now serves main `d436dfe3` (`index-CIFdVPkO.js`, gh-pages `5e2b8499`, republished 2026-12-04); gates at main `d436dfe3` (CI run 47204035334 attempt 2): vitest 172 files, 4,463 passed + 5 skipped, 0 failed; bundle total JS 4,928,590 / 6,000,000; root 429 ok + 28 PASS register-links (457 checks, carried); Gradle 381/381 ×2 (354 app + 27 core); check-links OK (259 files); secret-scan OK. The 2026-12-03 line below is the dated record.
> **Update (2026-12-03, final re-pin pass):** the live site still serves main `4f9b33d9` (`index-BNPSPtru.js`, gh-pages `ba312f8f`); gates at the merged fix-audit-3 tip `9a8c5477` (verified first-hand on mild-elm, Node v22.23.4): vitest 171 files, 4,393 passed + 5 skipped, 0 failed; bundle total JS 4,908,031 / 6,000,000; root 429 ok + 28 PASS register-links (457 checks); Gradle 381/381 ×2 (354 app + 27 core); check-links 4 broken links (new at the merged tip, reported); secret-scan 10 flagged locations (new at the merged tip, reported). The branch build is `index-DIBfX5lv.js`, unpublished until the fix-audit-3 merge is republished. The 2026-12-02 line below is the dated record.
>
> **Update (2026-12-02, fix-audit-3 Lane B):** the live site now serves main `4f9b33d9` (`index-BNPSPtru.js`, gh-pages `ba312f8f`); gates at the fix-audit-3-b tip (verified first-hand on mild-elm, Node v22.23.4): vitest 164 files, 4,182 passed + 5 skipped, 0 failed; bundle total JS 4,871,797 / 6,000,000; root 455/455 (427 smoke + 28 register-links); Gradle 335/335 ×2 (317 app + 18 core); check-links OK (256 files). The branch build is `index-M2AvLWiE.js`, unpublished until the fix-audit-3 merge is republished. The 2026-12-02 line below is the dated record.
>
> **Update (2026-12-02, fix-audit-2 Lane A):** the live site now serves main `0a1963f2` (`index-4DSoDyeg.js`, gh-pages `4fd2a9ed`); gates at main (verified first-hand on mild-elm, Node v22.23.4): vitest 163 files, 4,141 passed + 5 skipped, 0 failed; bundle total JS 4,863,330 / 6,000,000; root 455/455 (427 smoke + 28 register-links); Gradle 318/318 ×2; check-links OK (255 files). The 2026-12-01 line below is the dated record.
>
> **Update (2026-12-01, docs-refresh Lane D):** the live site now serves main `41091d58` (`index-BS8f8g4v.js`); gates at main: vitest 149 files, 3,960 passed + 5 skipped, 0 failed; bundle total JS 4,752,338 / 6,000,000. The 2026-11-29 line above is the dated record.

## Contents

- [What you will have](#what-you-will-have)
- [Prerequisites](#prerequisites)
- [Steps](#steps)
- [Verify it works](#verify-it-works)
- [Troubleshooting](#troubleshooting)
- [Safety](#safety)
- [What to read next](#what-to-read-next)

## What you will have

A running copy of the Bawa example web wallet on your machine. It is a fully functional example wallet built using this guide, and it runs entirely in the browser. You can create a wallet, import one, or add a watch-only wallet, and see real balances for its 22 curated chains (71 chains have balance adapters). Broadcast is live for EVM chains via the single Send tap, so the wallet can send funds on EVM chains; non-EVM chains still cannot broadcast. Never fund it with real money.

"Fully functional example wallet" means the wallet works end to end on real mainnet data, real balances from public providers, real signing offline, but it is an example built from the guide, not a production product with support. The 22 curated chains are the ones shown by default; the 71 with balance adapters are the ones the wallet can read balances for, whether or not they are on the default dashboard. (Balance count corrected 66 → 71, 2026-12-11 — five more EVM balance chains added 2026-12-09, `wallet/chains.test.ts:366`.)

## Prerequisites

| Requirement | Version | Check |
| --- | --- | --- |
| Node.js | 22 (`22.23.4` verified) | `node --version` |
| npm | bundled with Node 22 | `npm --version` |
| Git | any recent version | `git --version` |
| A modern browser | Chrome, Firefox, Safari, or Edge | Open any website |

No account, no API key, and no funds are needed. Everything runs locally; balances come from public read-only endpoints. Node 22 is a hard requirement, not a suggestion: the next step fails with `EBADENGINE` on any other major version (see [Troubleshooting](#troubleshooting)).

## Steps

### Step 1: Clone the repository

Listing 1: Cloning the repository and entering it.

```sh
git clone --branch main https://github.com/Pr3eve6ti2o/bawa.git
cd bawa
```

Expected: a `bawa` directory with `apps/web` inside it. If the clone fails, the network or the URL is the problem — no later step can proceed without the tree.

### Step 2: Install the dependencies

Listing 2: Installing the web wallet's dependencies.

```sh
cd apps/web
npm ci
```

Expected: npm installs with no errors. Node other than 22 fails here with `EBADENGINE`, because `apps/web/.npmrc` sets `engine-strict=true`. `npm ci` installs exactly what the committed lockfile pins — never `npm install`, which can resolve newer versions and drift the tree.

### Step 3: Build the wallet

Listing 3: Building the wallet.

```sh
npm run build
```

Expected: the build passes (type check, then Vite build) and creates `dist/`. The build also copies the wallet-core WASM file and checks its SHA-256 against the pinned `@trustwallet/wallet-core` 4.9.3 release. The WASM hash check is a gate, not a nicety: a wrong WASM binary would derive wrong addresses, so the build refuses to complete with one.

### Step 4: Run it

Listing 4: Serving the built wallet.

```sh
npm run preview
```

Expected: Vite preview serves the built app at `http://localhost:4173`. For development with hot reload, run `npm run dev` instead and open `http://localhost:5173`. Note (2026-11-28): wallet creation under `npm run dev` was broken — the wallet-core WASM 404d in dev (dev serves `public/` under `/bawa/` while `<base href="/">` made the loader request `/wallet-core.wasm`) — and is fixed at token-gaps `ae07a45` (2026-11-28); `npm run dev` now serves the WASM under `/bawa/` and wallet creation works.

### Step 5: Open it in the browser

Open `http://localhost:4173`. You should see the Welcome screen, with options to create a wallet, import one, or add a watch-only wallet. Create a fresh wallet, write the 24-word phrase down on paper, and the dashboard opens with 22 native assets plus 22 default tokens (22 grouped rows for the default token set — a funded wallet shows more rows for tokens it holds). A balance shows as unavailable when its provider cannot be reached; it is never shown as an invented figure.

## Verify it works

| Check | Command | Expected result |
| --- | --- | --- |
| Build passes | `npm run build` | Exit `0`, `dist/index.html` exists |
| Preview serves the app | `curl -s -L -o /dev/null -w "%{http_code}" http://localhost:4173/` | `200` (the preview root redirects to `/bawa/`, so follow it with `-L`) |
| App mounts | Open `http://localhost:4173` in a browser | Welcome screen with Create, Import, and watch-only options |
| Wallet engine loads | `curl -s -o /dev/null -w "%{http_code}" http://localhost:4173/bawa/wallet-core.wasm` | `200` |

Run the checks in order: the build must pass before the preview can serve anything, and the WASM must load before the wallet can create or import anything. A 200 on the preview root with a 404 on the WASM means the app mounts but the engine is missing — wallet creation will fail, and the fix is the WASM path, not the app.

## Troubleshooting

### `EBADENGINE` when running `npm ci`

Node is not version 22. Switch to Node `22.23.4` and run `npm ci` again.

### Port `4173` is already in use

Stop the other preview server, or run the preview on another port and open that port instead:

```sh
npm run preview -- --port 4174
```

### `npm ci` fails on the network

Check your network connection and run `npm ci` again. No other step can proceed until the install succeeds.

## Safety

- Never fund this wallet with real money — the Send tap broadcasts on EVM chains. Non-EVM chains still cannot broadcast.
- Never import a phrase that holds real funds. Create a fresh wallet for testing and delete the vault afterwards. The lifecycle is documented in [docs/wallet-lifecycle.md](wallet-lifecycle.md).
- Secrets never leave the browser.

## What to read next

- [README](../README.md) — what Bawa is, and the note on the 95 chains this wallet supports versus the 168 chains the guide covers.
- [Guide index](index.md) — the full guide.
- [Web starter README](../apps/web/README.md) — what works, what is mock, and the security notes.
- [Wallet lifecycle](wallet-lifecycle.md) — cold-test the wallet safely, then delete the vault.
