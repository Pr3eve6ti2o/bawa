# Bawa

> **Android — 2026-12-24 merge (canonical, supersedes starter text):**
> `apps/android` is now the full Bawa Android wallet — native
> Kotlin/Compose, package `com.bawa.wallet`, app name **Bawa wallet**,
> 0.11.0 / versionCode 66, self-custodial (create/import, vault, send,
> swap, history, prices, NFTs, approvals, watch-only), no backend, no
> embedded keys. It replaced the watch-only starter; starter-era
> claims below (watch-only, no on-device creation, SDK 35, bundled
> 95-chain registry copy, 381 tests) are history. Android counts are
> its own: 29 EVM built-ins + custom networks, the non-EVM set in
> `apps/android/README.md`, 377 main Kotlin, 3,863 unit `@Test`,
> 1,358 androidTest `@Test`, 49 files in `ui/screens/`. Limits: ZEC receive-only,
> BTC broadcast unproven, no funded mainnet proof claimed for the
> merge. Build: JDK 17 + SDK 36, `cd apps/android && ./gradlew
> :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` or
> `bash scripts/verify.sh`. Canonical skill:
> `.agents/skills/perfect-android-wallet/SKILL.md`. Map:
> `apps/android/CODEBASE-GUIDE.md`; state: `apps/android/README.md`.

[![CI build status for main](https://github.com/Pr3eve6ti2o/bawa/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Pr3eve6ti2o/bawa/actions/workflows/ci.yml?query=branch%3Amain) [![MIT licence](https://img.shields.io/github/license/Pr3eve6ti2o/bawa)](LICENSE) [![Live demo](https://img.shields.io/badge/demo-live-brightgreen)](https://pr3eve6ti2o.github.io/bawa/)

Bawa is an open-source kit for building a self-custodial, multi-chain HD wallet. Self-custodial means the keys stay with you. HD means one recovery phrase creates many addresses.

It contains a build guide, an example web wallet, an Android wallet and builder scripts that scaffold a new project from one plain request (the scaffold copies a validated starter profile; the guide sequence in `docs/BUILD-WITH-PROMPTS.md` turns it into a finished wallet).

[Try the example web wallet](https://pr3eve6ti2o.github.io/bawa/). It is the latest published build of this branch. You do not need an account, an API key or funds.

![Home screen of the Bawa example web wallet on desktop](docs/preview/home-desktop.png)

> Bawa is a builder guide with functional example wallets: study the guide, run the examples, and adapt them into your own wallet.

## Who it is for

- Developers who are building a wallet.
- People who use an AI agent to build one.
- Anyone who wants to learn how a self-custodial wallet works.

| Part | What it is |
| --- | --- |
| Guide (`docs/`) | How to build the wallet, step by step |
| Web wallet (`apps/web`) | Working example that runs in the browser. Create, import, watch, receive, send, swap and payment pages |
| Android wallet (`apps/android`) | Full self-custodial wallet (`com.bawa.wallet`); see the canonical merge note above |
| Builder (`scripts/build-wallet.mjs`) | Scaffolds a starter project from a request such as "Create a Web wallet"; generated output keeps its `file:../../packages` workspace links and parent-repo tools, so it builds inside this repository layout |

## Chain support

The web wallet lists 95 chains: 22 enabled by default and 73 expanded, reachable through Networks and Add Token. Verification is per operation, not one number: 94 chains are balance-verified as declared, 34 are history-verified, 33 are payable and 69 support offline signing as defined in the [capability map](docs/CAPABILITY-MAP.md). What works differs by chain, so check that map before you rely on one.

The web registry export is 95 chains, 191 RPC endpoints, 56 testnets and 23 default tokens. The Android wallet carries its own chain set (29 EVM built-ins + custom networks + non-EVM; `apps/android/README.md`) and does not bundle that export.

What the web wallet does today, in short:

- Create or import a wallet, watch-only wallets, and EVM private-key import.
- Balances, prices and history from public endpoints. A loading balance never shows a false $0.00.
- Receive with a QR card. Send with offline signing on 69 chains; sending to the network (broadcast) works on the 65 EVM chains only. The other 4 signing chains (BTC, TRX, TON, SOL) are sign-only.
- Swap quotes from LI.FI, Velora and STON.fi, with offline signing. A funded swap is not verified yet.
- Payment pages on 33 payable chains, with a fresh address per page. Of those 33, 23 also sign and broadcast; that 23 is a payable subset, not the Send total (69 sign, 65 EVM broadcast). The payer needs no wallet. There is no Bawa server, no server API and no webhooks: nothing calls your system back. The API key identifies your phrase for your records and a future server API; it gates nothing server-side today, is never inside a payment link, and regenerating it does not revoke links already shared. New payment links are Ed25519-signed: the signature proves link integrity and key consistency, not merchant identity, so anyone with a link can still open it and the merchant name on a page proves nothing. Legacy unsigned links still work; no sunset date is set. A merchant can publish an identity record (name and recipient addresses bound to their signing key) where payers already trust them, and a payer device that pins it refuses unsigned or differently-signed claims to that identity.
- 56 devnet chains for testing.

Details, limits and what is not checked are in the [capability map](docs/CAPABILITY-MAP.md).

## Quick start

To run the web wallet you need Git and Node 22.

```sh
git clone https://github.com/Pr3eve6ti2o/bawa.git
cd bawa/apps/web
npm ci
npm run build
npm run preview
```

Open the address that the last command prints.

To scaffold a new project, run this from the repository root:

```sh
node scripts/build-wallet.mjs "Create a Web wallet"
```

The project is written to `generated/<profile-id>`, with a JSON report. See [WALLET_BUILDER.md](WALLET_BUILDER.md).

For Android, run `node scripts/generate-project.mjs android-wallet`. You need JDK 17 and Android SDK 36 to build it.

A purchase link can carry its details as URL parameters, and the create flow auto-detects them: `amount`, `label` and `ref` for a single amount, `item` + `price` + `qty` for one line, or `items=Name:price:qty;...` for several lines summed with exact decimal arithmetic. Merchant options are `name` (bounded branding), `redirect` (an https return URL; the payer returns after confirmed payment with `bawa_id`, `bawa_ref`, `bawa_tx` and `bawa_status` appended, labelled unverified), `support` (a contact shown when a payment is partial, expired or overpaid), `tol` (underpayment tolerance 0/0.5/1/2%, parse cap 5%) and `auto=1` to generate the page immediately once unlocked. Confirmation counts stay pinned by policy, never a merchant dial. Full detail: [specification section 32.6](docs/CREATE-THIS-SPEC.md).

Payment pages work on the **33 payable chains** — the chains the payer page can actually check. Other chains can receive, but a page that cannot be checked would leave the payer staring at an error, so they are named as unavailable instead of listed. Token payments are watched by token history on EVM chains and Starknet, by confirmed balance for SPL / Jetton / TRC-20 tokens (a weaker proof than a confirmed transaction — the guide says never to call it confirmation). Balance-detected token payments (SPL, Jetton and TRC-20) are never marked complete: detection from a balance is not confirmation, so the payer page shows "Detected — verify on-chain" (never Paid, and no return redirect) and you verify those on-chain yourself before fulfilling. Native-only on BTC, LTC, DOGE, Aptos, Sui and Provenance. In devnet, pages are limited to BTC, Ethereum Sepolia, TRON Nile and TON testnet, and are labelled test pages — never share one as a real payment.

If you use an AI agent, give it the prompts in [Build with prompts](docs/BUILD-WITH-PROMPTS.md).

## Free vs Paid

Bawa is free under the MIT licence. Some features need a key from another company. Those companies set their own limits and prices.

| Feature | What you need |
| --- | --- |
| Balances, prices and most history | No key. Public services limit how often you can ask |
| LI.FI and Velora swap quotes | No key. Network gas and swap fees still apply |
| STON.fi swap quotes | No key, but switched off by default: its counterparty cannot be verified here. A build must set `VITE_ENABLE_UNVERIFIED_PATHS=1` |
| BNB Smart Chain payment history | Free NodeReal key |
| Base payment history and some NFT lookups | Free Ankr key |
| Solana NFTs | Helius key and a feature flag. Off by default |
| Relay swap quotes | Secret Relay API key held by a proxy server that you run, named in `VITE_RELAY_PROXY_URL`. Neither is set up in the public build, so Relay quotes do not run there |
| Buy with a card | A provider account. Hidden until you set one up |
| Hosting | Static hosting. It can be free or paid |

The keys are optional. Details and provider limits are in the [Free and Paid guide](docs/FREE-PAID-GUIDE.md). Check the provider's own page for current prices.

Key names are in [apps/web/.env.example](apps/web/.env.example). Any `VITE_*` value is visible to everyone who opens your site. Do not put a secret in one.

## Folder map

| Folder | Contents |
| --- | --- |
| `apps/` | Web wallet and Android wallet |
| `docs/` | Guide, specification and reference |
| `ai/`, `registry/` | Prompts, profiles, and chain and capability data for agents and scripts |
| `scripts/`, `tools/` | Builder, checks and command-line tools |
| `templates/`, `packages/`, `patches/` | Project templates, shared code and dependency patches |
| `test/`, `tests/` | Tests |
| `captcha/` | Separate captcha toolkit |

## Documentation

| You want to | Read |
| --- | --- |
| Find any document | [Documentation index](docs/index.md) |
| Understand how it works | [How Bawa works](docs/HOW-IT-WORKS.md) |
| Build with an AI agent | [Build with prompts](docs/BUILD-WITH-PROMPTS.md) |
| Read the full specification | [Specification](docs/CREATE-THIS-SPEC.md) |
| Use payment pages and the API key | [Specification, section 32](docs/CREATE-THIS-SPEC.md) |
| Read the code map | [Architecture](ARCHITECTURE.md) |
| Report a security problem | [Security policy](SECURITY.md) |

## Security and limits

- Bawa is not a hosted wallet, custody service or exchange.
- The recovery phrase is encrypted in your browser. **A password is optional. Without one, the encryption gives no real protection.** Creating or importing without one now needs an explicit acknowledgement that anyone with the device, or a copy of its browser storage, can open the wallet and spend from it.
- **Passphrase policy:** BIP-39, 24 words, empty BIP-39 passphrase. The same phrase with a different passphrase is a different wallet — record the recorded BIP-39 passphrase policy with the phrase. If a restored wallet looks empty, re-derive your recorded first address with the recorded path and policy; do not conclude the funds were never sent to that address, and never re-fund a guess.
- Watch-only wallets cannot sign.
- Copied secrets clear themselves: copying the API key or recovery phrase schedules a clipboard auto-clear after 60 seconds (`apps/web/src/ui/components/copy-text.ts`), and any later copy supersedes the pending clear so it never wipes something you copied afterwards. The API key is shown masked by default (`bwk_` + dots + last 4) with an eye reveal; it is never logged or put in a URL.
- Signing works on 69 chains. Send broadcast works only on the 65 EVM chains (Ethereum and compatible chains), and only when you press Send. Do not quote 23 as the Send total: 23 is only the sign-and-broadcast subset within the 33 payable payment chains. Swap execution can also broadcast a TON order through STON.fi.
- One live mainnet send is recorded, on OP Mainnet on 2026-11-29. Funded swaps and card purchases are not verified. Disposable testnet signing (Sepolia, Bitcoin testnet4 with a synthetic UTXO, TRON Nile shape) is proven offline in tests; funded broadcast and mainnet funded proof are NOT-RUN.
- A recovery-rehearsal test landed 2026-12-24 (`apps/web/src/wallet/recovery-rehearsal.test.ts`); a real-funds or physical-device recovery rehearsal has not been done.

Report security problems [privately](https://github.com/Pr3eve6ti2o/bawa/security/advisories/new). Never share a recovery phrase or private key.

## Screenshots

Taken on 2026-12-12 with an unfunded test wallet. The live demo may be newer. More are in [docs/preview](docs/preview/README.md).

<!-- Keep the raw HTML tables with one tbody per row: Markdown tables
     gain a blank header strip and striped rows on GitHub. -->

<table>
<tbody><tr><td><sub><sub><strong>Home</strong></sub></sub><br><a href="docs/preview/home-desktop.png"><img src="docs/preview/home-desktop-thumb.png" alt="Home dashboard of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Assets</strong></sub></sub><br><a href="docs/preview/assets-desktop.png"><img src="docs/preview/assets-desktop-thumb.png" alt="Assets list of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Receive</strong></sub></sub><br><a href="docs/preview/receive-desktop.png"><img src="docs/preview/receive-desktop-thumb.png" alt="Receive QR card of the Bawa web wallet on desktop" width="270"></a></td></tr></tbody>
<tbody><tr><td><sub><sub><strong>Send</strong></sub></sub><br><a href="docs/preview/send-desktop.png"><img src="docs/preview/send-desktop-thumb.png" alt="Send flow of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Swap</strong></sub></sub><br><a href="docs/preview/swap-desktop.png"><img src="docs/preview/swap-desktop-thumb.png" alt="Swap screen of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Add Token</strong></sub></sub><br><a href="docs/preview/add-token-desktop.png"><img src="docs/preview/add-token-desktop-thumb.png" alt="Add Token dialog of the Bawa web wallet on desktop" width="270"></a></td></tr></tbody>
<tbody><tr><td><sub><sub><strong>Wallets</strong></sub></sub><br><a href="docs/preview/wallets-desktop.png"><img src="docs/preview/wallets-desktop-thumb.png" alt="Wallet management of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Security</strong></sub></sub><br><a href="docs/preview/security-desktop.png"><img src="docs/preview/security-desktop-thumb.png" alt="Security settings of the Bawa web wallet on desktop" width="270"></a></td><td><sub><sub><strong>Activity</strong></sub></sub><br><a href="docs/preview/activity-desktop.png"><img src="docs/preview/activity-desktop-thumb.png" alt="Activity history of the Bawa web wallet on desktop" width="270"></a></td></tr></tbody>
</table>

<table align="center">
<tbody><tr><td><sub><sub><strong>Home</strong></sub></sub><br><a href="docs/preview/home-mobile.png"><img src="docs/preview/home-mobile-thumb.png" alt="Home dashboard of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Assets</strong></sub></sub><br><a href="docs/preview/assets-mobile.png"><img src="docs/preview/assets-mobile-thumb.png" alt="Assets list of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Receive</strong></sub></sub><br><a href="docs/preview/receive-mobile.png"><img src="docs/preview/receive-mobile-thumb.png" alt="Receive QR card of the Bawa web wallet on mobile" width="150"></a></td></tr></tbody>
<tbody><tr><td><sub><sub><strong>Send</strong></sub></sub><br><a href="docs/preview/send-mobile.png"><img src="docs/preview/send-mobile-thumb.png" alt="Send flow of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Swap</strong></sub></sub><br><a href="docs/preview/swap-mobile.png"><img src="docs/preview/swap-mobile-thumb.png" alt="Swap screen of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Add Token</strong></sub></sub><br><a href="docs/preview/add-token-mobile.png"><img src="docs/preview/add-token-mobile-thumb.png" alt="Add Token dialog of the Bawa web wallet on mobile" width="150"></a></td></tr></tbody>
<tbody><tr><td><sub><sub><strong>Wallets</strong></sub></sub><br><a href="docs/preview/wallets-mobile.png"><img src="docs/preview/wallets-mobile-thumb.png" alt="Wallet management of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Security</strong></sub></sub><br><a href="docs/preview/security-mobile.png"><img src="docs/preview/security-mobile-thumb.png" alt="Security settings of the Bawa web wallet on mobile" width="150"></a></td><td><sub><sub><strong>Activity</strong></sub></sub><br><a href="docs/preview/activity-mobile.png"><img src="docs/preview/activity-mobile-thumb.png" alt="Activity history of the Bawa web wallet on mobile" width="150"></a></td></tr></tbody>
</table>

## Contributing and licence

Read [CONTRIBUTING.md](CONTRIBUTING.md) and report bugs in [Issues](https://github.com/Pr3eve6ti2o/bawa/issues).

MIT, see [LICENSE](LICENSE). Licence completeness caveat: the Android dependency audit (`apps/android/DEPENDENCY-LICENCES.md`) maps the 40 declared dependencies; it is not a transitive-closure or bundled-asset audit, so do not read it as proof every shipped byte is licence-mapped. The `captcha/` folder holds third-party code under GPL-3.0 and AGPL-3.0 and field guides under CC0 1.0; the MIT licence does not cover that folder. See [third-party notices](THIRD-PARTY-NOTICES), [captcha credits](captcha/README.md) and [credits](docs/CREDITS.md). The wallet engine is [Trust Wallet Core](https://github.com/trustwallet/wallet-core).
