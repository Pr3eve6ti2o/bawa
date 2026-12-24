# Create the example web wallet

> **Current state (2026-12-16):** the example web wallet is the fully
> functional proof of this guide — 95 chains, 94 balance-verified, 34
> history-verified, 33 payable, wallet-core 4.11.1 on web, private-key
> import enabled (EVM only), automatic payment pages with invoice, NFT
> lookup wired on 40 chains. Build and verify it with the steps below;
> the live site serves the latest published build. Dated build pins that
> used to stack here were removed so they are not read as current.

## Contents

- [What you will have](#what-you-will-have)
- [Prerequisites](#prerequisites)
- [Steps](#steps)
- [Verify it works](#verify-it-works)
- [Troubleshooting](#troubleshooting)
- [Safety](#safety)
- [What to read next](#what-to-read-next)

## What you will have

A running copy of the Bawa example web wallet on your machine. It is a fully functional example wallet built using this guide, and it runs entirely in the browser. You can create a wallet, import one, or add a watch-only wallet, and see real balances for its 22 curated chains (71 chains have balance adapters). Broadcast is live for EVM chains via the single Send tap, so the wallet can send funds on EVM chains; the non-EVM Send adapters do not broadcast (STON.fi swap orders broadcast to TON mainnet when the unverified paths are enabled). Never fund it with real money.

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

Expected: the build passes (type check, then Vite build) and creates `dist/`. The build also copies the wallet-core WASM file and checks its SHA-256 against the pinned `@trustwallet/wallet-core` 4.11.1 release. The WASM hash check is a gate, not a nicety: a wrong WASM binary would derive wrong addresses, so the build refuses to complete with one.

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

- Never fund this wallet with real money — the Send tap broadcasts on EVM chains. The non-EVM Send adapters do not broadcast (STON.fi swap orders broadcast to TON mainnet when the unverified paths are enabled).
- Never import a phrase that holds real funds. Create a fresh wallet for testing and delete the vault afterwards. The lifecycle is documented in [docs/wallet-lifecycle.md](wallet-lifecycle.md).
- Secrets never leave the browser.

## What to read next

- README — what Bawa is, and the note on the 95 chains this wallet supports versus the 168 chains the guide covers.
- [Guide index](index.md) — the full guide.
- Web starter README — what works, what is mock, and the security notes.
- [Wallet lifecycle](wallet-lifecycle.md) — cold-test the wallet safely, then delete the vault.
