# Bawa Web starter

This is the Web starter for Bawa AI Wallet Builder, built on the vendored
token-ui foundation. It supports in-browser wallet generation and recovery,
watch-only import, offline signing with broadcast for EVM chains via a
single Send tap, and read-only balances and transaction history via chain
adapters. Prices come from CoinGecko, with DexScreener, TonAPI,
DefiLlama, GeckoTerminal and Jupiter among the fallbacks for tokens
CoinGecko does not list, so there is a portfolio fiat
total. Secrets never leave the browser.

It ships with 95 chains (22 enabled by default); the list is
`SUPPORTED_CHAINS` in `src/wallet/chains.ts`. The guide covers the full
Trust Wallet Core registry of 168 chains, and this wallet supports 95 of
them.

## Contents

- [Install, develop, build and test](#install-develop-build-and-test)
- [What works](#what-works)
- [Derivation policy](#derivation-policy)
- [What works, what is mock, and what is unavailable](#what-works-what-is-mock-and-what-is-unavailable)
- [Security notes](#security-notes)
- [File map](#file-map)
- [Evidence](#evidence)
- [Where to look next](#where-to-look-next)

## Install, develop, build and test

Use Node.js `>=22 <23`. The range is enforced: `apps/web/.npmrc` sets
`engine-strict=true`, so `npm ci` fails with `EBADENGINE` on any other
Node release. The package is `@bawa/web` and is private. Run these
commands from the repository root:

```bash
cd apps/web
npm ci
npm run dev     # development server; stop it before the next command
npm run build
npm test
```

`build` runs `copy-wasm` (serves `wallet-core.wasm` from `public/`),
`tsc --noEmit`, `vite build` and the palette audit; `test` runs
`vitest run`. Also available: `npm run preview`, `npm run typecheck` and
`npm run clean`.

The stack is React 19, react-router 7, Vite 8, Tailwind 4, TypeScript 5.9
and Vitest 4. Keep the repository checkout intact: `@bawa/contracts` is a
local `file:` dependency.

## What works

- Import one extended public key (xpub) per chain for any secp256k1 chain
 (61 of the 73 expanded chains export one; the original three — BTC, ETH
 and TRX — work the same way). Keys are validated before storage.
- Import a TON public address for watch-only access.
- Derive the first five addresses per xpub-imported chain, at
 indices 0–4, in the browser. The engine is `@trustwallet/wallet-core`
 4.11.1, loaded as WASM. Derivation uses
 `HDWallet.getPublicKeyFromExtended` and
 `CoinTypeExt.deriveAddressFromPublicKey`.
- Display a derived address on the Receive screen with a QR code using
 `qrcode.react`.
- Receive rotation with discovery (W-03, 2026-11-30): "New address" on
 Receive derives the next HD receive index; the dashboard total, history
 and token totals aggregate the main address and every discovered receive
 address, and Send offers a From-address picker so a send can spend from
 any of them (one address funds one send). "Check for payments to older
 addresses" scans past the highest known index up to the BIP-44 gap
 limit of 20 unused addresses. Discovery is mainnet-only.
- Navigate all 22 screens, with mock data and unavailable actions labelled
 as such.

The screens are `dashboard`, `welcome`, `create-wallet`, `import-wallet`,
`mnemonic-backup`, `asset-list`, `asset-detail`, `receive`, `send`, `swap`,
`transaction-history`, `transaction-detail`, `track-transaction`,
`network-selection`, `wallet-management`, `address-book`, `price-alerts`,
`security-settings`, `lock`, `activity-timeline`, `payment-page` and
`payment-create`.

`src/app/app.tsx` declares 26 `<Route>` elements (25 with a `path`),
counted at main `e0a03008` on 2026-12-10. `backup-shares` redirects to
`mnemonic-backup` and is not a separate screen. For the later screens, see
`docs/DECISIONS.md` §75 and `docs/CREATE-THIS-SPEC.md` §32. A screen's
presence does not mean its wallet operation is implemented.

## Derivation policy

Where `i` is the address index:

| Chain | Path |
| --- | --- |
| BTC | `m/84'/0'/0'/0/i` |
| ETH | `m/44'/60'/0'/0/i` |
| TRX | `m/44'/195'/0'/0/i` |

TON is derived at `m/44'/607'/0'` (V4 R2) — see the TON entry below.

## What works, what is mock, and what is unavailable

- **Balances and transaction history:** live data from the pinned
 providers, not mock values; they surface as unavailable or error when a
 provider cannot be reached, never as invented figures. **Prices:** live
 from CoinGecko, with DexScreener and TonAPI as fallback for tokens
 CoinGecko does not list, so there is a portfolio fiat total.
- **Sending:** offline signing is implemented for the EVM chains (ETH,
 BSC and the other EVM chains), BTC, TRX and TON using the vault key via
 Trust Wallet Core `AnySigner.sign`, and for SOL and SPL tokens via
 `@solana/web3.js`. Broadcast is implemented for EVM chains
 (`broadcastSigned`, tapped via a single Send tap on the Review screen —
 the two-step "Sign offline" → "Send now" flow is gone,
 `docs/DECISIONS.md` §73); the non-EVM Send adapters do not broadcast (STON.fi swap orders broadcast to TON mainnet when the unverified paths are enabled).
 Nothing auto-sends; no secrets leave the browser. The first live
 mainnet send succeeded 2026-11-29 (OP Mainnet, 0.000048964274351392 ETH,
 tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`,
 block 160,185,250 — see `docs/DECISIONS.md` §73 "Live validation").
 EVM sends sign EIP-1559 (type 2) with the picked tier's max fee and
 priority fee — legacy type 0 only on chains the registry flags
 legacy-only (Theta) or when the fee market reports no priority fee —
 and the fee preview calls `eth_estimateGas` (plus a 20% margin, capped
 at 10,000,000 gas) instead of a fixed 21,000/100,000 limit, so the fee
 shown is the max the transaction can pay (see
 `docs/web-wallet/WEB-GUIDE.md` §F).
- **Swaps:** the `/swap` screen executes real swaps (`docs/DECISIONS.md`
 §74): LI.FI cross-chain + same-chain quotes and Velora same-chain EVM
 quotes, exact-amount ERC-20 approval, offline signing, broadcast →
 submitted → confirmed with an explorer link, and STON.fi TON broadcast
 through TonCenter. Velora's router/approval spender is pinned in the
 library to the AugustusSwapper verified from live fixtures on its 7
 offered chains (Fantom is no longer offered — the live Velora API
 refuses network 250); LI.FI's router and approval spender are
 pinned in the library to the published LiFiDiamond for the
 source chain (44 chains, `wallet/lifi-diamond.ts`, verified
 against live quotes 2026-12-24) and a quote naming any other
 router is display-only. Calldata is still not decoded.
 STON.fi signing requires the reviewed amount bound, intent and
 mainnet signer address in the library, and its broadcast refuses
 test-provenance accounts and devnet mode there too; gas.zip refuel is now a real deposit transaction,
 not quotes-only. **Default-off unverified paths (P2.4):**
 gas.zip and STON.fi name their counterparty (deposit address,
 TON message target) in the provider response and cannot be
 pinned, and TON devnet signing is unverified, so those paths
 are switched off at the library level in a default build —
 quotes, deposit building, signing and broadcast all refuse
 before any network call or key use — and only run when the
 build sets `VITE_ENABLE_UNVERIFIED_PATHS=1`. TON devnet also
 derives from a separate devnet key (S4), so a devnet signature
 cannot replay on the mainnet wallet. The pinned Velora route,
 LI.FI (router pinning is a separate step) and quote-only Relay
 are not gated. Swap recognises watch-only wallets for quoting
 (execution stays vault-only) and refreshes the token balance on Swap.
 The Add Token flow is a two-step add with a pre-add preview (name, icon,
 ticker, verification state, chain, full contract, live price, real
 on-chain balance). Relay quotes-first stays behind a configurable proxy
 and is "Not set up yet" until the owner supplies a key. Pair
 coverage now says the same thing: with no `VITE_RELAY_PROXY_URL`
 configured, Relay reads not-covered and names the absent proxy
 and its server-side secret Relay API key (never in the app);
 STON.fi needs no key but stays off unless the build sets
 `VITE_ENABLE_UNVERIFIED_PATHS=1`. Mocked Relay/STON.fi quote
 fixtures are in their test files; no live Relay quote exists
 without the owner's proxy/key, and no funded swap is claimed.
- **Vault password choice (2026-12-25):** still optional, but no
 longer a silent default. Create and phrase-import require an
 explicit acknowledgement to proceed with both password fields
 empty, naming that anyone with the device or a copy of its
 browser storage can open the wallet and spend from it
 (`src/ui/vault-password-choice.ts`). Existing vaults are
 untouched — the check runs only while a new vault is created.
- **Signing proof (2026-12-25):** `src/wallet/signing-testnet-proof.test.ts`
 signs Sepolia (chain 11155111, sender verified, mainnet verify
 refused), Bitcoin testnet4 against a synthetic UTXO, and a
 TRON Nile-shaped transfer from a disposable phrase, offline
 with fetch stubbed to throw; TON devnet refuses by default and
 Solana devnet signing is refused by design. Live read-only:
 Sepolia RPC answered chain 11155111 at block 12409583 on
 2026-12-25. Funded broadcast on any network, and mainnet
 funded proof, are NOT-RUN — no real funds.
- **Payment identity, sunset, webhook core (2026-12-25):** a
 publishable merchant identity record (name + recipients bound
 to the signing kid, kid must recompute from the public key)
 can be pinned on a payer device, so a first-seen unsigned
 claim or impostor key hard-stops; where a merchant publishes
 it is their choice — no hosting or directory is built. Legacy
 unsigned sunset is a pure evaluator defaulting to accept;
 warn / reject-issued-after / reject-all dates are the owner's
 to set, and any payer-page warning is a UI change needing the
 payment preview verdict first. The unreachable webhook core
 now also refuses credential/fragment/private-host webhook
 URLs (SSRF), xprv/PEM material, zero amounts and empty
 signing secrets. No server, hosting or webhook delivery is
 built or claimed.
- **Error-fix (2026-12-25):** a null `eth_getTransactionReceipt`
  from one RPC endpoint no longer reads as mempool-only — the
  client sweeps every endpoint before concluding that (public
  RPCs prune old receipts; payments stuck at Detected). Signed
  payment links now sign v2 canonical bytes (length-prefixed
  keys; v1 links still verify, control-character keys read
  altered). Velora/LI.FI slippage is bounds-checked at the
  library level (0–5000 bps / 0–0.5). No payment-page UI change;
  the legacy no-iat residual stays decision-gated.
- **Wallet creation in the browser:** available. The create-wallet screen
 generates a mnemonic, and the mnemonic-backup screen shows it for
 write-down. The repository tools
 [`tools/make_wallet.py`](../../tools/make_wallet.py) or
 [`tools/hdwallet-gen/generate.js`](../../tools/hdwallet-gen/generate.js)
 remain alternatives outside the browser; import only their extended
 public keys, never secret output. No secrets leave the browser; signing
 stays offline and nothing is sent until you tap Send.
- **TON:** derived at `m/44'/607'/0'` (V4 R2), with balance/history
 adapters and offline signing; watch-only public-address import remains
 an option. Send broadcast on TON is not implemented; a TON swap order can be broadcast through STON.fi. No secrets leave the
 browser.
- **WalletConnect:** removed in the providers programme (2026-11-26).
 Connecting Bawa to dApps needs a free Reown Cloud project ID, which has
 not been set up — without one the relay never connects, so the screen,
 its client modules and the `@walletconnect/*` dependencies were removed
 rather than shipped dead. No keys or funds are affected. To bring it
 back later: create a free account at <https://cloud.reown.com>, create a
 project, restore the WalletConnect files from git history, and
 re-add the `VITE_WALLETCONNECT_PROJECT_ID` variable those files read
 (it was removed from `.env.example` with the feature, so setting it
 in the current build has no effect). The Security screen
 carries the same note in the app.
- **Buying with fiat (Coinbase Onramp, Lane D 2026-11-25):** the dashboard
 Buy tile and the Receive Buy panel (`/receive?buy=1`, the
 `/send?scan=1` precedent) wire Coinbase Onramp: the widget opens as a
 pop-up for the wallet's addresses on the ten Coinbase destination
 networks (Bitcoin, Ethereum, Solana, Base, Optimism, Arbitrum, Polygon,
 Avalanche, BNB Chain, TRON); Coinbase sets the price, fees, payment
 methods and regional availability. The panel shows the first
 deliverable address the purchase lands on by default — the widget
 itself is the network picker. There is deliberately no in-app
 success/exit feedback: a message listener plus its outcome states cost
 ~1 KB against 976,462 B of headroom (2026-12-04, cafe6cf0), and the purchase is
 completed and confirmed inside the Coinbase pop-up, with the delivery
 showing up as a normal incoming transaction. The widget URL is built in
 [`src/wallet/onramp.ts`](src/wallet/onramp.ts) as a faithful port of
 the SDK's `generateOnRampURL` (`@coinbase/cbpay-js` 2.4.0, MIT) — the
 SDK itself is NOT bundled, because its whole 7.3 KB survives the build
 (no `sideEffects: false`, and Vite's per-module override defeats both a
 treeshake rule and a `resolveId` plugin; three builds proved it)
 against 976,462 B of headroom (2026-12-04, cafe6cf0), and a separate `/buy`
 route is not built — the Buy UI lives in the Receive screen reusing its
 components. A second entry point on the Receive details step was cut —
 the dashboard tile is the one entry point. Parity tests mirror the
 SDK's own URL vectors. **Not live yet:** buying needs Coinbase Onramp
 onboarding and the public project ID as `VITE_COINBASE_ONRAMP_APP_ID`
 at build time — without it the Buy panel says so plainly and offers no
 purchase. A live purchase has not been verified (no onboarding/keys
 exist yet). The Buy panel now also offers a provider picker (Ramp,
 MoonPay, Onramper, Banxa Referral, Transak, Mercuryo), each row stating
 which keys it needs and where they live; providers whose keys the owner
 has not provided show as not set up yet.

## Security notes

- The app passes public data only to the engine boundary, never secrets.
- Before any WASM call, [`src/engine/boundary.ts`](src/engine/boundary.ts)
 validates Base58Check encoding and checksum, rejects private extended
 keys, enforces a per-chain version allow-list and validates the
 secp256k1 point.
- [`src/state/wallet-context.tsx`](src/state/wallet-context.tsx) stores
 xpubs in `localStorage`: public data only. Xpubs can still link
 addresses, so treat them as privacy-sensitive. Derived addresses remain
 in memory.
- The vault is a password-only encrypted local vault (BIP-39 24 words,
 AES-256-GCM, PBKDF2 600k), and the lock is real when auto-lock is
 enabled. Auto-lock is optional and OFF by default — a toggle plus a
 duration on `/security`; when enabled the vault locks after the chosen
 period and unlocking needs the password. The password itself is
 optional: a vault created without one opens at boot with no prompt and
 never locks, and anyone with the device can open it. No derived key is
 ever stored — the old auto-unlock mechanism that persisted the raw key
 in `localStorage` was removed (owner order 2026-11-28). The
 create/import screens also offer an optional BIP-39 passphrase
 (sometimes called the 25th word): it is never stored, it is not the
 vault password, and the same 24 words with a different passphrase — or
 none — open a different wallet (`docs/CREATE-THIS-SPEC.md` §4).
- No secrets reach any provider, and there is no telemetry.
- Mainnet-first in direction (ADR-0003), with read-only mainnet data via
 adapters. Broadcast is implemented for EVM chains via a single Send tap
 (`docs/DECISIONS.md` §73); the non-EVM Send adapters do not broadcast (STON.fi swap orders broadcast to TON mainnet when the unverified paths are enabled), and
 nothing auto-sends. Mainnet use requires separate approval and
 real-funds gates. The derivation paths are not a network-enforcement
 mechanism.
- Content-Security-Policy (T47): `src/app/security-headers.ts` is the
 single source of truth. The strict policy (`script-src 'self'
 'wasm-unsafe-eval'`, no inline scripts except the frame-buster in
 `index.html`, `object-src 'none'`, `frame-ancestors 'none'`) is served
 as an HTTP header by `vite preview` and injected as a `<meta>` tag into
 `dist/index.html` at build time only — Vite dev injects an inline
 react-refresh preamble, so a source-level meta tag would break
 `npm run dev`. The meta carries the same policy minus
 `frame-ancestors 'none'`, which a `<meta>` tag cannot set (browsers
 ignore it and log a console error). Any production host serving `dist/`
 must send the same `Content-Security-Policy` header (plus
 `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`); GitHub
 Pages sends no custom headers, so the Pages deployment has no
 enforceable `frame-ancestors`. Its only framing defence is the
 frame-buster: under meta-only delivery the inline script runs (a meta
 CSP does not govern a script above it) and, when framed, hides the whole
 page — the bust-out itself no longer works in current Chrome, which
 blocks a cross-origin top-level navigation with no user gesture
 (DECISIONS §50). Where headers are served the header CSP blocks the
 inline script instead (one console error per load under `vite preview`)
 and framing is blocked by `frame-ancestors` / `X-Frame-Options`.
- Service worker (app shell, `scripts/sw-template.mjs` →
 `dist/sw.js`): navigations serve the cached shell unless the network
 shell body differs, in which case the fresh shell serves at once — a
 user never runs the previous shell once after a security fix while
 online (the wait for that proof is bounded at 2 s; past it, or offline,
 the cached shell serves). Hashed assets are cache-first; no API data is
 cached.
- WASM integrity (T47): `scripts/copy-wasm.mjs` refuses to copy a
 wallet-core.wasm whose SHA-256 differs from the published
 @trustwallet/wallet-core@4.11.1 pin in `scripts/wasm-integrity.mjs`.
 Bump the pin from the new published tarball only.

## File map

Paths are relative to `apps/web/` unless marked otherwise.

- `src/ui/` — vendored `consenlabs/token-ui`, commit `6380d5d4`, MIT; see
 [`NOTICE.md`](src/ui/NOTICE.md).
- `src/assets/chains/` — native chain logos; see [Chain logos](#chain-logos).
- `src/engine/` — public-key validation boundary and browser wallet-core
 WASM address derivation.
- `src/state/` — wallet context, xpub persistence, in-memory addresses
 and UI lock state.
- `src/screens/` — **49 non-test files** holding the 22 screens and their
 available, mock or unavailable states (counted first-hand at main
 `cc8004c2`, 2026-12-09, Lane D redo-2; was 49 at main `5937f5d4`,
 2026-12-07, receive-fit; the source text said 47, counted at main
 `a3a9a246`, docs-refresh-2, 2026-12-04 — the 22 screens plus
 `payment-page-multi` and `payment-status-dot`, added since `d436dfe3`;
 was 45 files at main `d436dfe3`, re-verified 2026-12-04; was 41 files at
 41091d58). `backup-shares` is a redirect to `mnemonic-backup`, not a
 separate screen.
- `src/app/` — application shell and routing.
- [`packages/contracts/`](../../packages/contracts/) (repository root) —
 shared types, imported as `@bawa/contracts` via a `file:` dependency.

### Chain logos

The native chain logos in `src/assets/chains/` are copied from
[`trustwallet/assets`](https://github.com/trustwallet/assets), MIT licence,
Copyright (c) 2019-2023 Trust Wallet, pinned at commit
`e8f61783ac6451fa8b7b1b4f72bf4a9607f6872e`. The four original logos
(Bitcoin, Ethereum, TRON, TON) live under `blockchains/<chain>/info/logo.png`.
The nine token-discovery logos (Solana, BNB Smart Chain, Polygon, Arbitrum,
Optimism, Base, Avalanche C-Chain, Litecoin, Dogecoin) use the same source
with one directory correction each: BNB Smart Chain is
`blockchains/smartchain` (not `blockchains/binance`, which is the BNB
Beacon Chain mark), Avalanche C-Chain is `blockchains/avalanchec` (not
`avalanche`), and Dogecoin is `blockchains/doge` (not `dogecoin`). Each
logo's upstream `info.json` name was verified at fetch time. They are
rendered by the chain-keyed `chainLogoFor` map in
`src/screens/token-logo.tsx` (so Arbitrum, Optimism and Base no longer
all fall back to the Ethereum logo) and by the `ChainLogo` component
(`src/screens/token-logo.tsx`) in place of ticker-letter chips.
Each logo is stored once, as a 96 px WebP at quality 85 — the tree carries
WebP only (95 files, 167,716 bytes total); no PNG chain logos are bundled. Lane G (2026-11-23) adds
the nine late-registry chain logos from the same source and pinned
commit (Gnosis, Celo, Linea, Mantle, Scroll, opBNB, Metis, Aurora,
Fantom), with one directory correction: Gnosis is `blockchains/xdai`
(not `blockchains/gnosis`, which does not exist). Each logo's upstream
`info.json` name was verified at fetch time. Lane 80-APP (2026-11-24)
adds the thirty-four expanded-chain logos from the same source and
pinned commit (87 chain logos at that point — 95 today), with directory
corrections where the Bawa key differs from the Trust Wallet directory
(Kava `kavaevm`, Sei EVM `seievm` vs Sei Cosmos `sei`, IoTeX
`iotexevm`, Conflux `cfxevm`, Ethereum Classic `classic`, ZetaChain
`zetaevm`, XRP `ripple`, Injective `nativeinjective`). Each logo's
upstream `info.json` name was verified at fetch time. The chain strip and the
receive/send pickers use `ChainLogo` now too — the hand-drawn blob
with the ticker text inside rendered as a crossed-out logo, so it is
gone from every screen. Lane E (token-verify programme, 2026-11-24)
adds the twenty-eight remaining chain logos — the ones with no Trust
Wallet Assets directory at the pin, or at HEAD (checked 2026-11-24).
Their real marks come from DefiLlama chain icons (22: Zora, Mode,
Fraxtal, Berachain, Arbitrum Nova, Unichain, Ink, Abstract, Soneium,
ApeChain, Immutable zkEVM, Fuse, X Layer, Taiko, Telos, Core,
PulseChain, Chiliz, Flare, Hemi, BOB, dYdX), CoinGecko coin images (5:
Astar, Songbird, Velas, World Chain via the Worldcoin mark, Celestia
via the TIA mark) and the Tatum chain-logo CDN (1: Flow EVM, SVG
rendered to PNG). Each was viewed by eye before bundling; the
per-chain source is recorded in the canonical dataset
`chains-expanded.ts` (iconPath / iconUrl); the production chain data
lives in `chains.ts`. Same convention as the rest: original PNG plus 96 px WebP at
quality 85 (28 logos, 56 files, 1,146,342 bytes PNG, 50,208 bytes
WebP) — the PNGs from those lanes are not in the current tree, which carries
WebP only (see above). The three logos from the expansion to 87 chains (Cardano, Kaspa, Starknet, 2026-11-25) come from the same Trust Wallet Assets pin and complete the set. All 95 registry chains now have a real logo. The Flare source
had a checkerboard baked into its corners; the bundled PNG has those
corners made transparent instead. The fallback for a logo that fails
to load is an initials identicon (Batch A, 2026-12-13): a disc with
the asset initials on a deterministic palette fill and an ink ring.
The earlier generic chain-link mark read as a broken/wrong icon next
to real logos. A verified token (curated default, CoinGecko id or
trusted-list source) may wear its bundled symbol logo; an unverified
token sharing a symbol never does — it wears its initials. Stored
icon URLs on hosts outside the CSP `img-src` pins are skipped before
render, never fetched-and-failed. The Add chain rows show each chain's
real logo too (ChainLogo, Lane E).

### Token logos

Token logos live in `src/assets/tokens/` and are rendered by the `TokenLogo`
component (`src/screens/token-logo.tsx`); `ChainLogo` in the same file
is a thin wrapper over `TokenLogo`, so the asset rows, asset detail and
wallet management all share one logo path.
The four native assets (BTC, ETH, TRX, TON) reuse the chain logos above.
The six ERC-20 logos (USDC, USDT, DAI, LINK, UNI, WBTC) are copied from
[`trustwallet/assets`](https://github.com/trustwallet/assets),
`blockchains/ethereum/assets/<contract>/logo.png`, MIT licence,
Copyright (c) 2019-2023 Trust Wallet. The contracts are the canonical
Ethereum mainnet addresses (USDC 0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48,
USDT 0xdAC17F958D2ee523a2206206994597C13D831ec7,
DAI 0x6B175474E89094C44Da98b954EedeAC495271d0F,
LINK 0x514910771AF9Ca656af840dff83E8264EcF986CA,
UNI 0x1f9840a85d5aF5bf1D1762F925BDADdC4201F984,
WBTC 0x2260FAC5E5542a773Aa44fBCfeDf7C193bc2C599), each verified against
its upstream `info.json` name at fetch time. Lane G (2026-11-23) adds
WETH (`blockchains/ethereum/assets/0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2/logo.png`,
upstream name WETH) and USDT0 (`blockchains/arbitrum/assets/0xFd086bC7CD5C481DCC9C85ebE478A1C0b69FCbb9/logo.png`,
upstream name Tether USD, symbol USDT — the USDT0 contract on Arbitrum),
plus a symbol-alias map for the on-chain spellings the registry reports
(`USD₮` → USDT, `USD₮0` → USDT0; `USDt` already uppercases to USDT).
Trust Wallet resolves logos by contract address, not by symbol; the
symbol map plus aliases is this wallet's simplification of that. The 23 default tokens (across 11 chains: Ethereum, TRON, Base, Solana,
TON, Polygon, Arbitrum, Optimism, Avalanche, BNB Smart Chain and
Starknet — Starknet ETH joined 2026-12-04 with the payment-chain
allowlist expansion; no logo asset was added for it, so it renders
with the TokenLogo fallback rather than a Trust Wallet logo —
`DEFAULT_TOKENS` in `src/wallet/tokens.ts`, `registry/tokens.json`) are
displayed in the asset rows with real balances from
`src/wallet/adapters/token-balances.ts` (ERC-20 `balanceOf` via viem,
TRC-20 `balanceOf` via TronGrid) and real prices from the CoinGecko
token feed (`src/wallet/token-prices.ts`); they must never be shown with
a fabricated balance. The original seven (USDC, USDT, DAI, LINK, UNI,
WBTC on Ethereum; USDT on TRON) are the first entries; the other
fifteen arrived with the token-discovery work (2026-11-24) — fourteen
discovery tokens plus WETH, which arrived with Lane G (2026-11-23). A token with no registered logo renders an
honest empty state (a plain ring, no fill, no ticker text), never a
broken image and never a yellow text square (Lane B, 2026-11-24 —
the yellow ticker badge read as a broken logo).

Lane A (token-verify, 2026-11-24): a user-added token's icon is
resolved at add time, in order — Trust Wallet Assets at the pinned
commit (`blockchains/<dir>/assets/<contract>/logo.png`, HEAD-checked;
only 30 chains have an Assets directory, the rest fall through),
the CoinGecko token image (`image.small` from the contract
endpoint), then the verifying list's `logoURI` — but only when its
host is an allowed image origin (`raw.githubusercontent.com`,
`assets.coingecko.com`, `coin-images.coingecko.com`,
`tokens.1inch.io`, `tokens.pancakeswap.finance`). The URL and its
source are stored on the token record (`iconUrl`, `iconSource`) and
shown on the asset detail ("Icon from …"). A token with no icon from
any source keeps the empty ring. The bundled symbol logo is shown
for a user-added token only when it is a curated default — a custom
token that shares a symbol with a known token must not wear that
token's mark. Verification itself is membership in a trusted list
checked by exact chain + contract (`src/wallet/token-verification.ts`):
curated defaults, a CoinGecko listing, Jupiter Strict (Solana),
1inch, Uniswap Default, or PancakeSwap Extended. A memecoin with a
real listing is Verified; a copycat contract with the same
name/symbol is not. The verified mark names its source ("✓ Verified
(CoinGecko)") on the asset detail and in the row detail, and the
Add Token result does the same. Raydium and DexScreener are NOT
verification sources (any token with a pool is listable; pair
existence proves a pool, not the real token) — they stay price /
existence sources only. Lane A also fixed the SPL metadata read
that blocked every Solana add: `fetchSplTokenMetadata` used
`getProgramAccounts`, which the wallet's primary Solana RPC
(PublicNode) refuses ("Indexed requests require a personal token",
-32602), so no SPL token could ever be added by contract — real
BONK included. It now reads the Metaplex metadata account by its
program-derived address with a plain `getAccountInfo` (the same
pure-PDA math as the ATA derivation, `deriveMetaplexMetadataAddress`
in `src/wallet/adapters/token-balances.ts`, verified against the
live chain for BONK). The CoinGecko platform map
(`COINGECKO_PLATFORM_FOR_CHAIN` in `src/wallet/tokens.ts`) covers
64 of the 95 chains — 61 EVM platforms + Solana + TRON + TON; the
other 24 chains have no platform entry in this map (Bob among them) —
and corrects the old Metis slug
(`metis-andromeda`, not `metis`).

### Design tokens and UI patterns (Lane G research, 2026-11-23)

Sources: a research note kept outside this repository, not included here
(13 sources, all fetched and read). What Lane G applied, and where:

- **Card treatment** — instalanding.ai `systems/oishi` (cream paper, ink
 borders, hard offset shadows) and `systems/linework` (dot-grid paper,
 66 tokens; the closest match to Bawa's drawing-illustration style).
 Bawa's tokens are formalised on Linework's roles in
 `src/ui/styles/globals.css` (paper / ink / coral + sun accents / mono
 for technical annotations) with a new `--bawa-shadow` token
 (`4px 4px 0 var(--bawa-ink)`, Tailwind `shadow-bawa`). The Popular
 chains cards use it, with a press state (translate + shadow off, the
 OJO 8-state active state). No new colours: the 4-colour cap holds. [Superseded 2026-11-27: the owner picked style B (polished financial style), which restores semantic colours and retires the 4-colour cap — see docs/DECISIONS.md §34.]
- **Row anatomy** — Ivy Wallet `feature/accounts` (patterns only;
 Kotlin/Compose, GPL-3.0, no code copied): icon + name + balance, no
 Retry. Bawa's no-wallet rows follow it (zero balance, real logo, real
 price state). Ivy `feature/exchange-rates` (price with source +
 freshness) is the strip's price + "per BTC" + CoinGecko attribution.
- **Hero number** — Magic UI Number Ticker (MIT; re-implemented, not
 copied) in `src/ui/components/number-ticker.tsx`: the dashboard hero
 total counts to its value on load and ticks to a new value on change.
 Number Flow (UI Vault registry) was the alternative; one was picked,
 not both. Static under `prefers-reduced-motion` and when no
 `matchMedia` API exists.
- **Empty state** — Aceternity Empty States (structure only, re-skinned
 to ink): illustration + one plain line + one action. The no-vault
 asset list shows it above the zero rows; locked and unlocked vaults
 never see it.
- **Gate** — ui-ux-pro-max-skill pre-delivery checklist (Fintech/Crypto
 rule): SVG icons only (token logos are real imagery, not icons —
 OJO-Design-Skills real-imagery rule, which is what kills the yellow
 text-square badges), 4.5:1 text contrast (ink on paper measures
 13.92:1), `prefers-reduced-motion` respected, responsive check at
 375 / 390 / 1440 px.
- **Not used** — Aureon Wealth Dashboard sparklines/allocation card
 (dashboard rework, out of this lane); shop-app (5 years stale);
 liquid-glass/aurora/neon styling and OJO pixel-paper-editorial
 (clash with the hand-drawn ink look); Ivy Wallet code (GPL-3.0).

## Evidence

The boundary tests derive the published fixture addresses exactly for BTC, ETH and TRX at
indices 0 and 1. They also reject private extended keys and keys with bad checksums, wrong
versions or invalid secp256k1 points. Run `npm test` to see them pass.

Verified on this tree on 2026-12-04 (main `cafe6cf0`, BSC/Base finish — gates at the merge tip `98c49ee1`, finish coordinator first-hand, 0 Sol calls): Vitest 180 files,
4,678 passed + 5 skipped (4,683 total, exit 0); `tsc --noEmit` 0 errors;
`eslint` 0 errors; `vite build` passes; JS bundle 5,023,538 / 6,000,000
budget (976,462 B headroom) at the merge tip; republish build 5,024,248 / 6,000,000. The live site
(<https://pr3eve6ti2o.github.io/bawa/>) serves main `cafe6cf0` (gh-pages `d83dc134`, republished 2026-12-04).

Verified on this tree on 2026-12-04 (main `a3a9a246`, docs-refresh-2): Vitest 178 files,
4,613 passed + 5 skipped (4,618 total, exit 0, 88.60 s); `tsc --noEmit` 0 errors;
`eslint` 0 errors; `vite build` passes (follow-ups lane gate — dist total JS 4,997,569
re-measured first-hand); JS bundle 4,997,569 / 6,000,000
budget (1,002,431 B headroom).

Verified on this tree on 2026-12-04 (main `d436dfe3`, fix-remainders merge, CI run 47204035334 attempt 2): Vitest 172 files,
4,463 passed + 5 skipped (4,468 total, exit 0); `tsc --noEmit` 0 errors;
`eslint` 0 errors; `vite build` passes; JS bundle 4,928,590 / 6,000,000
budget (1,071,410 B headroom). The live site
(<https://pr3eve6ti2o.github.io/bawa/>) serves main `d436dfe3` (gh-pages `5e2b8499`, republished 2026-12-04).

Verified on this tree on 2026-12-02 (fix-audit-3-b tip, Node v22.23.4, first-hand on mild-elm, fix-audit-3 Lane B): Vitest 164 files,
4,182 passed + 5 skipped (4,187 total, exit 0, 86.89 s); `tsc --noEmit` 0 errors;
`eslint` 0 errors; `vite build` passes; JS bundle 4,871,797 / 6,000,000
budget (1,128,203 B headroom). The branch build at the fix-audit-3-b tip is unpublished; the live site
(<https://pr3eve6ti2o.github.io/bawa/>) serves the latest published build of this branch until the fix-audit-3 merge is republished.

Verified on this tree on 2026-12-02 (HEAD `0a1963f2`, Node v22.23.4, first-hand on mild-elm, fix-audit-2 Lane A): Vitest 163 files,
4,141 passed + 5 skipped (4,146 total, exit 0, 101.81 s); `tsc --noEmit` 0 errors;
`eslint` 0 errors; `vite build` passes; JS bundle 4,863,330 / 6,000,000
budget (1,136,670 B headroom). The live site
(<https://pr3eve6ti2o.github.io/bawa/>) served the published main build at that tip.

## Where to look next

- `AGENTS.md` (this directory) — the package-local agent rules and
 gates.
- `UI-UX-REFERENCE.md` (this directory) — the per-screen specification.
- `src/wallet/README.md` — the wallet core logic directory.
- `src/wallet/adapters/README.md` — the chain adapters.
- `src/engine/confirmation-policy.md` — how Tron and TON transactions
 are confirmed.
- `src/ui/NOTICE.md` — the vendored token-ui provenance.
