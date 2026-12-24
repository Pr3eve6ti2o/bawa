# Credits

## What this file is

The full credits list for Bawa. The root README links
here.

Bawa stands on open-source work. The repositories below are the ones
the repo survey of 2026-11-29 surfaced as what Bawa uses, builds on,
or learns from. Licences were read from each repo's licence file or
the survey's licence verification. The tables distinguish four kinds
of relationship, and the distinction matters: a repo Bawa *uses* is a
dependency or a called service; a repo Bawa *learns from* is a
reference whose patterns were studied; a repo marked *study-only* was
read and never bundled; and a repo marked *NOT adopted* was evaluated
and deliberately not taken. GPL and AGPL entries in the tables below
are study-only and are never bundled into the wallet — with one
disclosed exception outside these tables: the `captcha/` folder kept
in the tree contains third-party GPL-3.0/AGPL-3.0 code (licence texts
in `captcha/licenses/`); it is not part of the web or Android wallet
build and the MIT licence does not cover it (see
`THIRD-PARTY-NOTICES`). Repos with no licence file are not reused — a
repository without a licence grants no permission to reuse its code,
so "no licence file" is treated as "do not reuse", not as "free to
use".

### Web wallet

| Repo | What Bawa uses / learns | Licence |
| --- | --- | --- |
| [ethereum-lists/chains](https://github.com/ethereum-lists/chains) | Canonical EVM registry; Bawa validates its EVM entries and RPCs against it | MIT |
| [ethereum/clear-signing-erc7730-registry](https://github.com/ethereum/clear-signing-erc7730-registry) | Upstream ERC-7730 clear-signing metadata | CC0-1.0 |
| [LedgerHQ/clear-signing-erc7730-builder](https://github.com/LedgerHQ/clear-signing-erc7730-builder) | Dev tool for building ERC-7730 metadata | Apache-2.0 |
| [sourcifyeth/erc7730-spec-tests](https://github.com/sourcifyeth/erc7730-spec-tests) | Dev tool, ERC-7730 spec tests | CC0-1.0 |
| [VeloraDEX/sdk](https://github.com/VeloraDEX/sdk) | No-key EVM swap source | MIT |
| [Uniswap/token-lists](https://github.com/Uniswap/token-lists) | Token-list standard for Bawa's registry | MIT |
| [1inch/spot-price-aggregator](https://github.com/1inch/spot-price-aggregator) | Study/reference only — NOT called by the web app (spec §27.6: "Not in this programme"); no 1inch spot-price call in `apps/web/src` | MIT |
| [toolcrypto/crypto-qr](https://github.com/toolcrypto/crypto-qr) | Correct per-chain payment URIs (EIP-681 / BIP-21 / Solana Pay / TON) | MIT |
| [Rabbit-Company/QRCode-JS](https://github.com/Rabbit-Company/QRCode-JS) | QR generation engine | MIT |
| [filipsobol/sonda](https://github.com/filipsobol/sonda) | Bundle analysis — what is inside the bundle | MIT |
| [nonzzz/vite-bundle-analyzer](https://github.com/nonzzz/vite-bundle-analyzer) | Vite bundle analysis | MIT |
| [adelzemzemi/CryptoBox](https://github.com/adelzemzemi/CryptoBox) | Browser vault hardening patterns | MIT |
| [LevCodeLab/browser-encrypted-vault](https://github.com/LevCodeLab/browser-encrypted-vault) | Browser encrypted-vault patterns | MIT |
| [iamnotstatic/multichain-crypto-wallet](https://github.com/iamnotstatic/multichain-crypto-wallet) | Multi-chain wallet reference | MIT |
| [getkenning/kenning](https://github.com/getkenning/kenning) | Address-poisoning detection rules + 17 test cases; address-book model | MIT |
| [jup-ag/jupiter-swap-api-client](https://github.com/jup-ag/jupiter-swap-api-client) | Solana swap API — Bawa uses the API, not the client (no licence file in the repo) | No licence file |
| GoPlus Security API (via the goplus-okx-plugin) | Study/reference only — NOT called by the web app; no GoPlus call in `apps/web/src` (only this row, a MAINNET-GUIDE research line, a DECISIONS "not reused" note, and one comment in `scripts/verify-token-bitget.mjs`) | No licence file |

Reading notes for the web-wallet table. *ERC-7730* is the clear-signing
standard: metadata that lets a wallet show a human-readable
description of what a contract call will do, instead of raw hex. The
1inch spot-price aggregator and the GoPlus Security API are both
explicitly study-only — the survey checked the web app's source and
found no call to either, and the rows say so precisely so that a
future reader does not assume a dependency that does not exist. The
Jupiter entry is the opposite case: Bawa uses the Jupiter swap *API*
(the HTTP service), not the client library, and the client repo has
no licence file — so the client is not reused. GoPlus likewise has no
licence file, which is one more reason it stays study-only.

### Android wallet

| Repo | What Bawa uses / learns | Licence |
| --- | --- | --- |
| [horizontalsystems/unstoppable-wallet-android](https://github.com/horizontalsystems/unstoppable-wallet-android) | Whole-app reference; kit architecture and fee services | MIT |
| [bitcoindevkit/bdk-ffi](https://github.com/bitcoindevkit/bdk-ffi) | BTC stack candidate: descriptors, coin selection, PSBT | MIT / Apache-2.0 |
| [Kr1ptal/ethers-kt](https://github.com/Kr1ptal/ethers-kt) | EVM fee history + Solana fee RPCs in Kotlin | Apache-2.0 |
| [norsehorse-dev/QuorumPonyAndroid](https://github.com/norsehorse-dev/QuorumPonyAndroid) | Kotlin Shamir backup reference | Apache-2.0 |
| [muun/apollo](https://github.com/muun/apollo) | BIP-21 parsers; `BitcoinUri.kt` is the port source | MIT |

*PSBT* (Partially Signed Bitcoin Transaction) is the standard format
for passing a Bitcoin transaction between a watch-only builder and a
separate signer. *Shamir backup* is the scheme that splits a secret
into shares, any threshold of which can reconstruct it. The bdk-ffi
entry is a *candidate*, not an adopted dependency — it is credited
because it was evaluated as the BTC stack option, and the evaluation
itself is part of the record.

### Bot API

| Repo | What Bawa uses / learns | Licence |
| --- | --- | --- |
| [grammyjs/grammY](https://github.com/grammyjs/grammY) | Telegram bot framework | MIT |
| [grammyjs/awesome-grammY](https://github.com/grammyjs/awesome-grammY) | Curated index of the grammY ecosystem | CC0-1.0 |
| [EdJoPaTo/grammy-inline-menu](https://github.com/EdJoPaTo/grammy-inline-menu) | Inline menus for grammY | MIT |
| [Telegram-Mini-Apps/tma.js](https://github.com/Telegram-Mini-Apps/tma.js) | Mini App SDK + server-side init-data auth | MIT |
| [telegram-mini-apps-dev/TelegramUI](https://github.com/telegram-mini-apps-dev/TelegramUI) | Mini App UI kit | MIT |
| [telegram-mini-apps-dev/awesome-telegram-mini-apps](https://github.com/telegram-mini-apps-dev/awesome-telegram-mini-apps) | Index of Mini App resources | CC0-1.0 |
| [ton-connect/sdk](https://github.com/ton-connect/sdk) | Non-custodial TON wallet connection | Apache-2.0 |
| [ton-connect/demo-telegram-bot](https://github.com/ton-connect/demo-telegram-bot) | Reference TON Connect handshake | Apache-2.0 |
| [fastify/fastify](https://github.com/fastify/fastify) | API server for the bot API | MIT |
| [honojs/hono](https://github.com/honojs/hono) | API server, serverless / edge alternative | MIT |
| [taskforcesh/bullmq](https://github.com/taskforcesh/bullmq) | Queue: idempotent sends, retried alerts | MIT |
| [tdlib/telegram-bot-api](https://github.com/tdlib/telegram-bot-api) | Self-hosted Bot API server | BSL-1.0 (Boost, permissive) |
| [binwiederhier/ntfy](https://github.com/binwiederhier/ntfy) | Push fallback + self-hosted alerts | Apache-2.0 |
| [nikoksr/notify](https://github.com/nikoksr/notify) | Multi-channel send library | MIT |
| [aiogram/aiogram](https://github.com/aiogram/aiogram) | Bot framework if the bot is Python | MIT |
| [Tishka17/aiogram_dialog](https://github.com/Tishka17/aiogram_dialog) | Dialogs / state machines for aiogram | Apache-2.0 |
| [go-telegram/bot](https://github.com/go-telegram/bot) | Bot framework if the bot is Go | MIT |
| [nessshon/aiogram-tonconnect](https://github.com/nessshon/aiogram-tonconnect) | TON Connect for a Python bot | MIT |
| [xep1x/telegram-bot-payments](https://github.com/xep1x/telegram-bot-payments) | Telegram Stars payments reference | MIT |

The bot-API table lists alternatives as well as adoptions: fastify
and hono are both API-server options, grammY / aiogram / go-telegram
are the same framework choice in three languages. Crediting an
alternative is not claiming it is used — the "What Bawa uses / learns"
column says which role each entry played, and the conditional
wording ("if the bot is Python", "if the bot is Go") marks the ones
that were evaluated but not chosen.

### Future features

| Repo | What Bawa uses / learns | Licence |
| --- | --- | --- |
| [1inch/fusion-sdk](https://github.com/1inch/fusion-sdk) | NOT adopted — keyed, MEV-protected swaps; needs an owner-approved key (spec §27.6) | MIT |
| [1inch/cross-chain-sdk](https://github.com/1inch/cross-chain-sdk) | NOT adopted — keyed cross-chain swaps; needs an owner-approved key (spec §27.6) | MIT |
| [blockaid-official/blockaid-client-node](https://github.com/blockaid-official/blockaid-client-node) | NOT adopted — keyed transaction simulation for the Review screen; needs an owner-approved key (spec §20) | Apache-2.0 |
| [Tenderly/tenderly-sdk](https://github.com/Tenderly/tenderly-sdk) | NOT adopted — keyed simulation, second option to Blockaid; needs an owner-approved key (spec §20) | MIT |
| [pimlicolabs/permissionless.js](https://github.com/pimlicolabs/permissionless.js) | Account-abstraction base | MIT |
| [zerodevapp/sdk](https://github.com/zerodevapp/sdk) | AA session-key / permission design | MIT |
| [alchemyplatform/aa-sdk](https://github.com/alchemyplatform/aa-sdk) | AA alternative SDK | MIT |
| [safe-global/safe-core-sdk](https://github.com/safe-global/safe-core-sdk) | Smart accounts (Safe) | MIT |
| [safe-fndn/safe-modules](https://github.com/safe-fndn/safe-modules) | Guardian social recovery (call-the-contracts, not bundled) | LGPL-3.0 |
| [safe-global/safe-modules-deployments](https://github.com/safe-global/safe-modules-deployments) | Safe module deployments | MIT |
| [stellar/passkey-kit](https://github.com/stellar/passkey-kit) | Passkey wallets (Stellar) | MIT |
| [aave/aave-sdk](https://github.com/aave/aave-sdk) | DeFi: lending | MIT |
| [morpho-org/sdks](https://github.com/morpho-org/sdks) | DeFi: yield vaults, the first DeFi screen | MIT |
| [lidofinance/lido-ethereum-sdk](https://github.com/lidofinance/lido-ethereum-sdk) | DeFi: one-tap ETH staking | MIT |
| [marinade-finance/marinade-ts-sdk](https://github.com/marinade-finance/marinade-ts-sdk) | DeFi: Solana liquid staking | ISC |
| [Kamino-Finance/klend-sdk](https://github.com/Kamino-Finance/klend-sdk) | DeFi: Solana lending | MIT |
| [metaplex-foundation/umi](https://github.com/metaplex-foundation/umi) | NFTs: Solana metadata / token standards | MIT |
| [helius-labs/helius-sdk](https://github.com/helius-labs/helius-sdk) | NFTs + Solana data (DAS API) | MIT |
| [wormhole-foundation/wormhole](https://github.com/wormhole-foundation/wormhole) | Cross-chain messaging / second bridging rail | Apache-2.0 |
| [debridge-finance/desdk](https://github.com/debridge-finance/desdk) | Cross-chain: deBridge SDK | LGPL-3.0 |
| [OffchainLabs/arbitrum-sdk](https://github.com/OffchainLabs/arbitrum-sdk) | L2: Arbitrum tooling | Apache-2.0 |
| [zksync-sdk/zksync-ethers](https://github.com/zksync-sdk/zksync-ethers) | L2: zkSync tooling | Apache-2.0 / MIT |
| [fluidkey/fluidkey-stealth-account-kit](https://github.com/fluidkey/fluidkey-stealth-account-kit) | Privacy: stealth receiving | MIT |
| [ScopeLift/stealth-address-erc-contracts](https://github.com/ScopeLift/stealth-address-erc-contracts) | Privacy: stealth-address contracts | CC0 |
| [LedgerHQ/ledger-live](https://github.com/LedgerHQ/ledger-live) | Hardware: `@ledgerhq/hw-transport-webhid` | MIT / Apache-2.0 |
| [swapkit/SwapKit](https://github.com/swapkit/SwapKit) | Hardware: Trezor / KeepKey in one package | Apache-2.0 |
| [KeystoneHQ/keystone-sdk-web](https://github.com/KeystoneHQ/keystone-sdk-web) | Hardware: Keystone web SDK | ISC |
| [foundry-rs/foundry](https://github.com/foundry-rs/foundry) | Test tooling: contract dev + fork testing | Apache-2.0 |
| [NomicFoundation/hardhat](https://github.com/NomicFoundation/hardhat) | Test tooling: contract dev | MIT |
| [crytic/slither](https://github.com/crytic/slither) | Test tooling: static analysis, CI only, not bundled | AGPL-3.0 |
| [trailofbits/echidna](https://github.com/trailofbits/echidna) | Test tooling: fuzzing, CI only, not bundled | AGPL-3.0 |
| [Reservoir SDK](https://www.npmjs.com/package/@reservoir0x/reservoir-sdk) | NFTs: display + actions (npm package only; repo not locatable) | MIT |

The "NOT adopted" rows in this table are decisions, not gaps. The
1inch fusion and cross-chain SDKs, Blockaid and Tenderly are all
*keyed* services: they need an owner-approved API key before they can
be used, and no such key has been approved. Until the owner approves a
key, they stay not adopted — and the spec sections cited (§27.6, §20)
are where the key requirement is recorded. The slither and echidna
rows carry the AGPL-3.0 licence with an explicit "CI only, not
bundled" note: an AGPL tool may be run in CI, but its code must never
be bundled into the shipped wallet, because AGPL's copyleft would
then apply to the bundle. The safe-modules row is LGPL-3.0 with
"call-the-contracts, not bundled": the wallet calls the deployed
contracts, it does not ship the library. The Reservoir SDK row notes
that only the npm package could be located, not the repository — so
the licence is recorded from npm, and the repo link is absent rather
than guessed.

### Study references — read, not used

These repos were read for patterns only. Their code is not in Bawa and
their licences would block use, so they are credited here as study
references, not as dependencies. The distinction is the point of this
section: a reader who sees a repo named in a credits file reasonably
assumes its code is in the product. For these six, it is not, and the
section exists to say so explicitly.

| Repo | What was learned | Licence |
| --- | --- | --- |
| [RabbyHub/Rabby](https://github.com/RabbyHub/Rabby) | Security-engine reference (GitHub says NOASSERTION; the LICENSE text is MIT + brand reservation) | MIT + brand reservation |
| [freqtrade/freqtrade](https://github.com/freqtrade/freqtrade) | Remote-control pattern for a bot | GPL-3.0 |
| [python-telegram-bot/python-telegram-bot](https://github.com/python-telegram-bot/python-telegram-bot) | Bot framework patterns (GitHub says GPL-3.0, its docs say LGPL-3.0 — verify before any use) | GPL-3.0 / LGPL-3.0 disputed |
| [eternnoir/pyTelegramBotAPI](https://github.com/eternnoir/pyTelegramBotAPI) | Bot framework patterns | GPL-2.0 |
| [localzet/grammy-nestjs](https://github.com/localzet/grammy-nestjs) | grammY + NestJS patterns | AGPL-3.0 |
| [n8n-io/n8n](https://github.com/n8n-io/n8n) | Automation patterns | Sustainable Use Licence (not OSI) |

Two licence notes need care. The Rabby licence is MIT *plus a brand
reservation* — the code is MIT-licensed, but the brand (name, logo)
is reserved, so reusing the code does not grant the right to present
it as Rabby. The python-telegram-bot licence is disputed: GitHub
says GPL-3.0 and its own docs say LGPL-3.0. That disagreement is
recorded rather than resolved, with "verify before any use" as the
instruction — because GPL-3.0 and LGPL-3.0 impose different
obligations, and picking the wrong one would be a licensing error.
The n8n licence is a Sustainable Use Licence, which is not an
OSI-approved open-source licence; it is credited as a study reference
and nothing more.

### Studied threats — not credits

Two repos the survey flagged are deliberately **not** listed in the tables in this file as
credits. Bawa does not use them, and listing them would mislead readers
into thinking Bawa uses or endorses them:

- `cryst4linqq/TurkoRat` — a wallet stealer, studied defensively only.
 That note was removed in the 2026-12-14 docs cleanup; the decision record remains in DECISIONS.md.
- `Xbener/TonTradingBot` — leaked a live bot token and a Redis URL in a
 public commit; recorded as a security finding in
 the removed security-research note. The values were
 never used and are not recorded anywhere in this repo.

These two are named here only so that a reader who finds them in the
survey or in that note understands why they are absent
from the credits tables. TurkoRat is malware, a wallet stealer, and
it was studied only to understand what it does, so Bawa can defend
against it. TonTradingBot is a cautionary example: a live bot token
and a Redis URL leaked in a public commit. The leaked values were
never used and are not recorded anywhere in this repo, and they must
never be added — recording a leaked credential, even in a finding,
would spread it further.

## Captcha folder

`captcha/` is third-party material kept separate from the MIT-licensed wallet; the root MIT licence does not cover it. Full credits, limits and authorised-use rules are in [captcha/README.md](../captcha/README.md) and [THIRD-PARTY-NOTICES](../THIRD-PARTY-NOTICES).

| Source | What is in the tree | Licence |
| --- | --- | --- |
| [trawl](https://github.com/germondai/trawl) (`dev`) | 6 vendored solver files in `captcha/vendors/trawl/` | AGPL-3.0, text in `captcha/licenses/AGPL-3.0-TRAWL.txt` |
| [YTDLnis](https://github.com/deniscerri/ytdlnis) (`main`) | 17 vendored app fragments in `captcha/vendors/ytdlnis/`; not standalone | GPL-3.0, text in `captcha/licenses/GPL-3.0-YTDLNIS.txt` |
| [Super Video Downloader](https://github.com/alexch33/super-video-downloader) (`master`) | 9 vendored app fragments in `captcha/vendors/super-video-downloader/`; not standalone | GPL-3.0, text in `captcha/licenses/GPL-3.0-SVD.txt` |
| [FuckCaptcha](https://github.com/vsmutok/FuckCaptcha) (@fcukcaptcha, commit `410c4cab`) | 41 field-guide files in `captcha/guides/fuckcaptcha/` plus 38 header SVGs, copied verbatim | CC0 1.0, text in `captcha/guides/fuckcaptcha/LICENSE` |

## Android UI resources

The Android crypto wallet UI resource list supplied by the owner on 2026-12-15 is credited in [ANDROID-UI-RESOURCES.md](ANDROID-UI-RESOURCES.md), with every resource named to its author or marketplace and its licence position, and the full inventory in [templates/android/ui-resources/manifest.json](../templates/android/ui-resources/manifest.json). Those resources are references for template creation; none of their code or design files is bundled into Bawa, paid kits are buy-only, copyleft material is study-only, and no-licence repositories are not reused.
