# Credits

The full credits list for Bawa. The root [README](../README.md) links here.

Bawa stands on open-source work. The repositories below are the ones the
repo survey of 2026-11-29 surfaced as what Bawa uses, builds on, or learns
from. Licences were read from each repo's licence file or the survey's
licence verification. GPL and AGPL entries are study-only and are never
bundled; repos with no licence file are not reused.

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

### Android wallet

| Repo | What Bawa uses / learns | Licence |
| --- | --- | --- |
| [horizontalsystems/unstoppable-wallet-android](https://github.com/horizontalsystems/unstoppable-wallet-android) | Whole-app reference; kit architecture and fee services | MIT |
| [bitcoindevkit/bdk-ffi](https://github.com/bitcoindevkit/bdk-ffi) | BTC stack candidate: descriptors, coin selection, PSBT | MIT / Apache-2.0 |
| [Kr1ptal/ethers-kt](https://github.com/Kr1ptal/ethers-kt) | EVM fee history + Solana fee RPCs in Kotlin | Apache-2.0 |
| [norsehorse-dev/QuorumPonyAndroid](https://github.com/norsehorse-dev/QuorumPonyAndroid) | Kotlin Shamir backup reference | Apache-2.0 |
| [muun/apollo](https://github.com/muun/apollo) | BIP-21 parsers; `BitcoinUri.kt` is the port source | MIT |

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

### Study references — read, not used

These repos were read for patterns only. Their code is not in Bawa and
their licences would block use, so they are credited here as study
references, not as dependencies.

| Repo | What was learned | Licence |
| --- | --- | --- |
| [RabbyHub/Rabby](https://github.com/RabbyHub/Rabby) | Security-engine reference (GitHub says NOASSERTION; the LICENSE text is MIT + brand reservation) | MIT + brand reservation |
| [freqtrade/freqtrade](https://github.com/freqtrade/freqtrade) | Remote-control pattern for a bot | GPL-3.0 |
| [python-telegram-bot/python-telegram-bot](https://github.com/python-telegram-bot/python-telegram-bot) | Bot framework patterns (GitHub says GPL-3.0, its docs say LGPL-3.0 — verify before any use) | GPL-3.0 / LGPL-3.0 disputed |
| [eternnoir/pyTelegramBotAPI](https://github.com/eternnoir/pyTelegramBotAPI) | Bot framework patterns | GPL-2.0 |
| [localzet/grammy-nestjs](https://github.com/localzet/grammy-nestjs) | grammY + NestJS patterns | AGPL-3.0 |
| [n8n-io/n8n](https://github.com/n8n-io/n8n) | Automation patterns | Sustainable Use Licence (not OSI) |

### Studied threats — not credits

Two repos the survey flagged are deliberately **not** listed in the tables in this file as
credits. Bawa does not use them, and listing them would mislead readers
into thinking Bawa uses or endorses them:

- `cryst4linqq/TurkoRat` — a wallet stealer, studied defensively only.
  See [SECURITY-RESEARCH.md](SECURITY-RESEARCH.md).
- `Xbener/TonTradingBot` — leaked a live bot token and a Redis URL in a
  public commit; recorded as a security finding in
  [SECURITY-RESEARCH.md](SECURITY-RESEARCH.md). The values were
  never used and are not recorded anywhere in this repo.
