# Android crypto wallet UI resources

Design kits, code templates, design systems, real open-source wallets to study, directories, galleries and icon sets for building an Android wallet interface, with what each is for and the licence position. Compiled from the owner-supplied resource list of 2026-12-14 and fed into the guide on 2026-12-15. The machine-readable inventory of every entry, including the 363-repository bulk appendix, is [templates/android/ui-resources/manifest.json](../templates/android/ui-resources/manifest.json); [templates/android/ui-resources/README.md](../templates/android/ui-resources/README.md) explains how to fetch the licence-permitting templates for template creation. Android application code is not changed by this page — it is a resource and template reference for whoever builds the Android wallet.

## Read this first: safety and licences

- Many obscure Play Store wallets are copies or scams. A WalletScrutiny list of 362 Android Bitcoin apps includes fakes. Use unknown apps for screenshots only. Never type a real seed phrase into an app that has not been vetted, and never put real funds into a template or an unreviewed repository.
- Check each repository licence before copying UI code. Examples: Unstoppable Wallet is MIT, Zeus is AGPL-3.0, Tonkeeper and Gem are GPL-3.0. Copyleft (GPL/AGPL) material is study-only for Bawa and is never bundled. A repository with no licence grants no permission to reuse its code: "no licence shown" in the tables means do not reuse, not free to use.
- Paid kits are buy-only. They are listed so a builder can purchase a licence from the marketplace; their files are not copied into this repository, and paid licences usually forbid reselling the files as-is.
- Use these resources for original apps. Do not copy another wallet name, logo or branding. Token and network logos carry trademark terms on top of any code licence.
- Repositories with few stars are unvetted. Read the code first. Links were collected on 2026-12-14 and some pages may move; licence entries marked "check source" must be read at the source before any reuse.

## Quick picks

Start here: a free design system, a free complete kit, a native Compose design system, three real wallets, a reference sample wallet, two small code templates, real-app flows and the design guide.

| Resource | What it is for | Licence |
| --- | --- | --- |
| [Bitcoin Wallet UI Kit](https://github.com/GBKS/bitcoin-wallet-ui-kit)  | open Figma design system made by the Bitcoin Design community | No licence shown — do not reuse |
| [Whollet](https://www.lapa.ninja/freebies/whollet-crypto-wallet-free-ui-kit)  | complete free wallet kit, ~15 screens | Check source licence before reuse |
| [Coinbase Design System](https://github.com/coinbase/cds)  | has a native Kotlin/Jetpack Compose package and an Android demo app | Apache-2.0 |
| [Bitkit Android](https://github.com/synonymdev/bitkit-android)  | Kotlin, MIT, Bitcoin + Lightning | MIT |
| [Gem Wallet](https://github.com/gemwalletcom/wallet)  | open-source multi-chain wallet | GPL-3.0 |
| [Unstoppable Wallet Android](https://github.com/horizontalsystems/unstoppable-wallet-android)  | Kotlin, MIT | MIT |
| [Reown (WalletConnect) Kotlin sample wallet](https://github.com/reown-com/reown-kotlin/tree/develop/sample/wallet)  | reference Android wallet with connect/sign flows | Check source licence before reuse |
| [Compose wallet template](https://github.com/lucas-cordeiro/Crypto-Wallet-App)  | MVVM, MIT | No licence shown — do not reuse |
| [Flutter wallet UI challenge](https://github.com/kalismeras61/flutter_wallet_ui)  |  | BSD-2-Clause |
| [Mobbin crypto app screens (real app flows)](https://mobbin.com/explore/mobile/app-categories/crypto-web-3)  |  | Check source licence before reuse |
| [Bitcoin Design Guide](https://bitcoin.design/guide/)  | flows for onboarding, backup, send, receive | Check source licence before reuse |
| [ethereum.org wallet directory (filter by Android)](https://ethereum.org/wallets/find-wallet)  |  | Check source licence before reuse |

## Free design kits (Figma, XD, Sketch)

| Resource | What it is for | Licence |
| --- | --- | --- |
| [Bitcoin Wallet UI Kit](https://github.com/GBKS/bitcoin-wallet-ui-kit) [www.figma.com](https://www.figma.com/community/file/916680391812923706) | design system + UI kit for bitcoin wallet apps; the repo links to its Figma Community file Figma file linked from that page: | No licence shown — do not reuse |
| [Whollet](https://www.lapa.ninja/freebies/whollet-crypto-wallet-free-ui-kit) [mockplus.com](https://mockplus.com/example/rp/82) | free crypto wallet kit by MVP Workshop Mockplus copy (15 screens: welcome, login, onboarding, password reset, ID verification, personal info, wallet, deposit): | Check source licence before reuse |
| [Ghost](https://statsstudio.gumroad.com/l/free-ghost-crypto-ui-kit)  | 10 mobile screens, Figma | Check source licence before reuse |
| [Crypto and Finance Template for Figma](https://www.producthunt.com/posts/crypto-and-finance-template-for-figma)  | 100+ screens/components, built with Tokens Studio (check page for price) | Check source licence before reuse |
| [Neutrade AI UI Kit](https://dribbble.com/UI8/tags/free)  | Mobile by UI8 (crypto dashboard style) | Check source licence before reuse |
| [Cooin](https://blog.adobe.com/en/publish/2018/04/03/free-adobe-xd-ui-kit-next-level-ux-digital-currency-experiences) [blog.adobe.com](https://blog.adobe.com/en/publish/2018/04/16/create-digital-currency-app-adobe-xd) | Adobe XD kit: buy/sell flows, line charts, wallet UI, send/request screens (2018, iOS/web elements) How-to for the same kit: | Check source licence before reuse |

## Paid design kits and marketplaces (buy-only, not copied)

Creative Market, ThemeForest/Envato, TemplateMonster, Gumroad and similar listings. Purchase and licence terms are the marketplace's; nothing from this section is saved in the repository.

| Resource | What it is for | Licence |
| --- | --- | --- |
| [CryptoWallet App UI kit (70+ screens, 450+ coin icons)](https://creativemarket.com/Zhenya_ux/92083596-CryptoWallet-App-UI-kit)  |  | Paid — buy a licence; not copied |
| [Crypto Wallet Mobile App UI Kit (ofspace)](https://creativemarket.com/ofspace/6528107-Crypto-Wallet-Mobile-App-UI-Kit)  |  | Paid — buy a licence; not copied |
| [Crypto Wallet iOS UI Kit (artcoaststudio)](https://creativemarket.com/artcoaststudio/3981729-Crypto-Wallet-iOS-UI-Kit)  |  | Paid — buy a licence; not copied |
| [Crypto Wallet App UI Kit (betush)](https://creativemarket.com/betush/6430352-Crypto-Wallet-App-UI-Kit)  |  | Paid — buy a licence; not copied |
| [Crypto Mobile App UI Kit (betush, Sketch/Figma/XD/PSD)](https://creativemarket.com/betush/35930570-Crypto-Mobile-App-UI-Kit) [creativemarket.com](https://creativemarket.com/betush/10912973-Crypto-Mobile-App-UI-Kit) [creativemarket.com](https://creativemarket.com/betush/8446384-Crypto-Mobile-App-UI-Kit) | 3 versions | Paid — buy a licence; not copied |
| [Cryptocurrency App UI Kit (betush)](https://creativemarket.com/betush/7006194-Cryptocurrency-App-UI-Kit)  |  | Paid — buy a licence; not copied |
| [Crypto Exchanging Mobile App UI Kit (betush / uicube)](https://creativemarket.com/betush/31379789-Crypto-Exchanging-Mobile-App-UI-Kit) [creativemarket.com](https://creativemarket.com/uicube/14484247-Crypto-Exchanging-Mobile-App-UI-Kit) |  | Paid — buy a licence; not copied |
| [Crypto & Blockchain Platform UI Kit (uicube)](https://creativemarket.com/uicube/68772434-Crypto-Blockchain-Platform-UI-Kit)  |  | Paid — buy a licence; not copied |
| [Crypto Wallet App UI Kit (Diatu)](https://creativemarket.com/Diatu/42185302-Crypto-Wallet-App-UI-Kit)  |  | Paid — buy a licence; not copied |
| [Keyra](https://creativemarket.com/productype1/292078866-Keyra-Calm-Control-Crypto-Wallet-UI)  | Calm Control Crypto Wallet UI | Paid — buy a licence; not copied |
| [Curium](https://creativemarket.com/hoangpts/4360007-Curium-Financial-UI-Kit)  | Financial UI Kit | Paid — buy a licence; not copied |
| [Fintech Mobile App UI Kit](https://creativemarket.com/SimonaMeleca/291590184-Fintech-Mobile-App-UI-Kit)  |  | Paid — buy a licence; not copied |
| [Crypro](https://themeforest.net/item/crypro-crypto-wallet-mobile-app-kit/46187713)  | 30+ iOS + Android screens in Figma. Screen list: My Wallet, asset detail, Convert, Transfer, Success, QR Scanner, Card, Select Asset to Buy, Send, Select a Token, Receive, Notification, Transaction History, Profile, Settings | Paid — buy a licence; not copied |
| [Hashed Crypto Wallet UI Kit (40+ components)](https://themeforest.net/item/hashed-crypto-wallet-ui-kit/26275702)  |  | Paid — buy a licence; not copied |
| [Wallet kits search (Cointex 90+ mobile screens, Kripton, Bitex, DeGe)](https://themeforest.net/category/ui-templates?term=send)  |  | Paid — buy a licence; not copied |
| [Envato Elements](https://elements.envato.com/crypto-wallet-mobile-apps-62ZQTLK)  | Crypto Wallet Mobile Apps (Figma) | Paid — buy a licence; not copied |
| [Envato Elements](https://elements.envato.com/crypto-wallet-mobile-app-ERUMLR8)  | Crypto Wallet Mobile App | Paid — buy a licence; not copied |
| [Envato Elements](https://elements.envato.com/relyon-secure-asset-management-app-ui-kit-D8QXWXT)  | Relyon secure asset management kit | Paid — buy a licence; not copied |
| [Cryptonix](https://artisanukraine.gumroad.com/l/cryptonix) [www.figma.com](https://www.figma.com/community/file/1174322286049550738) | 70+ screens, $35 Figma Community demo (linked from that page): | Paid — buy a licence; not copied |
| [Wiipay](https://yellowimages.com/stock/wiipay-crypto-blockchain-exchange-wallet-mobile-app-ui-ux-design-ui-kit-96043)  | crypto exchange wallet mobile UI kit (Yellow Images) | Paid — buy a licence; not copied |
| [Crypto Wallet App UI Kit shots](https://dribbble.com/K_Sukhov/shots)  | K_Sukhov (widgets, QR, settings) | Paid — buy a licence; not copied |

## Design systems, UX guides and wallet SDK UI

| Resource | What it is for | Licence |
| --- | --- | --- |
| [Coinbase Design System (CDS)](https://github.com/coinbase/cds) [cds.coinbase.com](https://cds.coinbase.com) [coinbase.com](https://coinbase.com/blog/Coinbase-has-open-sourced-its-design-system) | cross-platform component library: React, React Native, plus native Kotlin/Jetpack Compose and Swift/SwiftUI packages; dev apps include an Android app. 100+ components, themeable tokens. | Apache-2.0 |
| [MetaMask Design System](https://github.com/MetaMask/metamask-design-system)  | React + React Native component packages with Storybook (includes a "Wallet Home" example screen) | MIT |
| [Bitcoin Design Guide](https://bitcoin.design/guide/) [bitcoin.design](https://bitcoin.design/guide/designing-products/common-user-flows/) [github.com](https://github.com/BitcoinDesign/Guide) | flows for first use, backup, send, request, contacts; reference designs for daily-spending, shared, upgradeable and inheritance wallets | Apache-2.0 OR MIT (images CC-BY-4.0) |
| [Reown WalletKit for Android (docs)](https://docs.reown.com/walletkit/android/usage)  | how to build the wallet side of WalletConnect (sessions, sign requests) | Check source licence before reuse |
| [Reown AppKit Android options (wallet picker modal for dApps)](https://docs.reown.com/appkit/android/core/options.md)  |  | Check source licence before reuse |
| [Coinbase Mobile Wallet Protocol SDK (Kotlin)](https://github.com/MobileWalletProtocol/wallet-mobile-sdk)  |  | Apache-2.0 |
| [Trust Wallet Core (cross-platform wallet library, has Android sample)](https://github.com/trustwallet/wallet-core)  |  | Apache-2.0 |
| [Ant Design Web3](https://github.com/ant-design/ant-design-web3)  | React wallet-connect UI components (web) Wallet-style apps | MIT |

## Code templates: Kotlin and Jetpack Compose

| Resource | What it is for | Licence |
| --- | --- | --- |
| [Crypto-Wallet-App](https://github.com/lucas-cordeiro/Crypto-Wallet-App)  | Compose, Clean Architecture, MVVM, MIT; built from a published design | No licence shown — do not reuse |
| [ktwallet](https://github.com/iamonuwa/ktwallet)  | create/import wallet, pay, copy address, QR (Compose) | No licence shown — do not reuse |
| [Trustathon (TrusToken)](https://github.com/Saurav1375/Trustathon)  | login, home, payment, details, PIN screen | No licence shown — do not reuse |
| [pocket-node](https://github.com/RaheemJnr/pocket-node)  | Nervos CKB wallet; Compose + Material 3; Home, Send, Receive | MIT |
| [CryptoWallet](https://github.com/Hassan-Ghasemzadeh/CryptoWallet)  | Kotlin, MVVM, Compose wallet | GPL-3.0 |
| [ESM-Wallet](https://github.com/EsmaeeilMoradi/ESM-Wallet)  | modern Compose wallet | MIT |
| [AndroidCryptoWallet](https://github.com/GunnarKarlsson/AndroidCryptoWallet)  | non-custodial Bitcoin + EVM wallet | MIT |
| [CryptoWalletTemplate](https://github.com/Pekwerike/CryptoWalletTemplate)  | wallet UI/UX template for Android | No licence shown — do not reuse |
| [android-eth-wallet](https://github.com/ibrahimsn98/android-eth-wallet)  | clean-architecture ETH wallet Tracker / portfolio / market UIs | MIT |
| [DashCoin](https://github.com/MathRoda/DashCoin)  | light, modern crypto tracker in Compose (300+ stars) | Apache-2.0 |
| [CoinTrend](https://github.com/CoinTrend/CoinTrend)  | open-source crypto monitor, MVVM/MVI (270+ stars) | GPL-3.0 |
| [crypto-portfolio-jetpack-compose](https://github.com/kursatkumsuz/crypto-portfolio-jetpack-compose)  | multi-module portfolio app | Apache-2.0 |
| [kotlin-android-crypto-app](https://github.com/teasec4/kotlin-android-crypto-app)  | home, details, portfolio, settings | No licence shown — do not reuse |
| [CryptoApp_Compose](https://github.com/bosankus/CryptoApp_Compose)  | Compose app on the Coinpaprika API | No licence shown — do not reuse |
| [jetpack-compose-crypto](https://github.com/nimblehq/jetpack-compose-crypto)  | sample market-prices app (Nimble) | MIT |
| [CryptoUIJetpackCompose](https://github.com/srivathsanvenkateswaran/CryptoUIJetpackCompose)  | crypto app UI toolkit in Compose Tutorial | No licence shown — do not reuse |
| [Kriptofolio series (freeCodeCamp)](https://www.freecodecamp.org/news/kriptofolio-app-series)  | Kotlin + MVVM crypto app, step by step, with source on GitHub Free (GitHub) | Check source licence before reuse |

## Code templates: Flutter

| Resource | What it is for | Licence |
| --- | --- | --- |
| [flutter_wallet_ui](https://github.com/kalismeras61/flutter_wallet_ui)  | "Flutter Wallet APP UI Challenge" (550+ stars) | BSD-2-Clause |
| [FlutterCryptoUI](https://github.com/JideGuru/FlutterCryptoUI)  | crypto app concept UI (190+ stars) | WTFPL |
| [wallet_app_workshop](https://github.com/Roaa94/wallet_app_workshop)  | wallet app UI workshop (170+ stars) | No licence shown — do not reuse |
| [flutter-crypto-wallet](https://github.com/JErazo7/flutter-crypto-wallet)  | multiplatform wallet example | MIT |
| [WalletUiApp](https://github.com/iamEtornam/WalletUiApp)  | implementation of an UpLabs design | Apache-2.0 |
| [crypto-dashboard](https://github.com/olayemii/crypto-dashboard)  | Flutter crypto dashboard UI | No licence shown — do not reuse |
| [Crypto-App-UI-Flutter](https://github.com/MonsieurZbanowanYY/Crypto-App-UI-Flutter)  | dark + light mode | Apache-2.0 |
| [NFT-Marketplace-App-UI-Flutter](https://github.com/MonsieurZbanowanYY/NFT-Marketplace-App-UI-Flutter)  | dark mode NFT UI | Apache-2.0 |
| [banking-app-demo](https://github.com/andreykuzovlevv/banking-app-demo)  | banking/crypto UI showcase | No licence shown — do not reuse |
| [Flutter-UI-Template](https://github.com/AgnelSelvan/Flutter-UI-Template)  |  | No licence shown — do not reuse |
| [Flutter-Crypto-App](https://github.com/Faiz-rhm/Flutter-Crypto-App)  | sample crypto wallet UI | No licence shown — do not reuse |
| [safe_wallet](https://github.com/ascenx/safe_wallet)  | security-focused multichain wallet (Android/iOS) | MIT |
| [onchain_wallet](https://github.com/mrtnetwork/onchain_wallet)  | open-source decentralized wallet | Apache-2.0 |
| [crypto_wallet_app](https://github.com/cscoderr/crypto_wallet_app)  | wallet that works like MetaMask / Trust | MIT |
| [voult-ui-kit-flutter](https://github.com/mah-shamim/voult-ui-kit-flutter)  | 15+ screen UI kit | No licence shown — do not reuse |
| [rwa-kit-flutter](https://github.com/globalmpc/rwa-kit-flutter)  | recovery-phrase screens for wallets (reusable) | MIT |
| [wallet_template](https://github.com/chadiayari/wallet_template)  | wallet/shares template | No licence shown — do not reuse |
| [crypto-ui topic (browse many)](https://github.com/topics/crypto-ui)  |  | No licence shown — do not reuse |
| [my_wallet_app_ui](https://github.com/singh-saheb/my_wallet_app_ui)  | Paid (CodeCanyon) | No licence shown — do not reuse |
| [Viper (30+ screens)](https://codecanyon.net/item/viper-crypto-wallet-flutter-app-ui-kit/38193759)  |  | Check source licence before reuse |
| [CryptoPouch](https://codecanyon.net/item/cryptopouch-a-crypto-wallet-flutter-ui-kit/39538391)  | onboarding, OTP, ID verification, dashboard, portfolio, buy, sell, fiat withdraw, statistics, settings | Check source licence before reuse |
| [Crypto Wallet UI](https://codecanyon.net/item/crypto-wallet-ui-flutter-app-android-ios/32149455)  | Android/iOS | Check source licence before reuse |
| [E-Wallet App UI Template (Material 3)](https://codecanyon.net/item/e-wallet-app-ui-template-flutter/48685149)  |  | Check source licence before reuse |
| [Wallet App UI Template](https://codecanyon.net/item/wallet-app-ui-template-flutter/34251311)  |  | Check source licence before reuse |
| [Fintech](https://codecanyon.net/item/fintech-finance-banking-app-ui-kit/40388499)  | Finance and Banking App UI Kit Real Flutter wallets to study: Cake Wallet, Breez (see section 9). Free | Check source licence before reuse |

## Code templates: React Native

| Resource | What it is for | Licence |
| --- | --- | --- |
| [react-native-wallet-ui](https://github.com/Krishnanand2517/react-native-wallet-ui)  | RN 0.73, TypeScript, bottom sheet | No licence shown — do not reuse |
| [wallet-ui-react](https://github.com/Aman035/wallet-ui-react)  | React Native build of the Bitcoin UI kit (WIP) | MIT |
| [wallet (byteab)](https://github.com/byteab/wallet)  | demo wallet app | No licence shown — do not reuse |
| [react-native-crypto-wallet-app](https://github.com/fatihcandev/react-native-crypto-wallet-app)  | example wallet (MIT) | MIT |
| [rn-crypto-wallet (MIT)](https://github.com/vinnyhoward/rn-crypto-wallet)  |  | MIT |
| [aura-wallet](https://github.com/sovnari/aura-wallet)  | open-source self-custody Bitcoin wallet | MIT |
| [crypto-wallet](https://github.com/ThalesBMC/crypto-wallet)  | EVM wallet, RN + Expo + TypeScript | No licence shown — do not reuse |
| [react-native-web3-wallet](https://github.com/heroims/react-native-web3-wallet)  | ethers.js based | No licence shown — do not reuse |
| [walletkit](https://github.com/crypblizz8/walletkit)  | wallet UI kit for React Native | MIT |
| [react-native-crypto](https://github.com/benschlegel/react-native-crypto)  | UI demo of a crypto wallet | No licence shown — do not reuse |
| [react-native-crypto-wallet-ui](https://github.com/bloomverga/react-native-crypto-wallet-ui)  |  | No licence shown — do not reuse |
| [react-native-crypto-wallet-app](https://github.com/ClickHere0521/react-native-crypto-wallet-app)  | TypeScript starter | No licence shown — do not reuse |
| [walletCryptocurrency](https://github.com/sidm033/walletCryptocurrency)  | UI template tutorial project | No licence shown — do not reuse |
| [NativeBase Startup+ wallet template (React / RN, dark mode)](https://startup.nativebase.io/build-your-own/wallet-app)  |  | Check source licence before reuse |
| [wdk-uikit-react-native](https://github.com/tetherto/wdk-uikit-react-native)  | stateless RN wallet UI parts | Apache-2.0 |
| [mallory](https://github.com/darkresearch/mallory)  | RN crypto x AI chat boilerplate with embedded wallet Paid | Apache-2.0 |
| [Cryptox](https://codecanyon.net/item/cryptox-crypto-wallet-app-react-native-cli-ui-kit/56549531)  | RN CLI wallet UI kit (auth, balances, history, charts, send/receive) | Check source licence before reuse |
| [Wallo / Keyra / CoinSafe / Chainex](https://codecanyon.net/category/mobile?term=chain)  | multi-chain wallet UI (RN, Expo versions too; roughly $58-$148) Real React Native wallets: BlueWallet, Zeus, OneKey, Edge, BitPay, Yoroi, Tonkeeper, eNuts (see section 9). | Check source licence before reuse |

## Paid code templates (buy-only, not copied)

CodeCanyon and similar listings. A bought template is usually navigation-only UI; keys, signing, node/API access and security work still have to be built.

| Resource | What it is for | Licence |
| --- | --- | --- |
| [CryptWallet](https://codecanyon.net/item/cryptwallet-crypto-currency-mobile-wallet-pro/25583702)  | Mobile Wallet Pro (Android, Kotlin, MVP architecture) | Paid — buy a licence; not copied |
| [Android app templates for "nft" search](https://codecanyon.net/category/mobile/android?term=nft)  | includes CryptoWallet PRO | Paid — buy a licence; not copied |
| [Full search: "crypto currency wallet" (50+ results: CoinWallet](https://codecanyon.net/search/crypto%20currency%20wallet)  | Android template [OLD], BNB Wallet BEP20 (Kotlin/Java), WalletPay multi-wallet, De-Crypto Wallet RN, Ionic trading app templates, CryptoPay Flutter kit with virtual + physical cards) | Paid — buy a licence; not copied |
| [Multi-chain wallet UI/UX (Expo / RN): Wallo, Keyra, CoinSafe,](https://codecanyon.net/category/mobile?term=chain)  | Chainex | Paid — buy a licence; not copied |

## Real open-source Android wallets to study

Finished interfaces to study, grouped in the source list as multi-chain, Bitcoin/Lightning/ecash, privacy coins, other chains, hardware/air-gapped signers, and libraries with small clear demo UIs. Study the patterns; respect each licence before reusing code, and never reuse branding.

| Resource | What it is for | Licence |
| --- | --- | --- |
| [Gem Wallet](https://github.com/gemwalletcom/wallet) [github.com](https://github.com/gemwalletcom/gem-android) | open-source iOS + Android wallet (Rust core) (older native Kotlin repo, archived and moved: | GPL-3.0 |
| [Unstoppable Wallet](https://github.com/horizontalsystems/unstoppable-wallet-android)  |  | MIT |
| [OneKey app-monorepo](https://github.com/OneKeyHQ/app-monorepo)  | RN/TypeScript wallet | No licence shown — do not reuse |
| [Edge Wallet](https://github.com/EdgeApp/edge-react-gui)  | React Native GUI | BSD-3-Clause |
| [AlphaWallet](https://github.com/AlphaWallet/alpha-wallet-android)  | ERC-20/NFT wallet + dApp browser | MIT |
| [Cake Wallet](https://github.com/cake-tech/cake_wallet)  | multi-coin, privacy-focused | MIT |
| [Stack Wallet](https://stackwallet.com/)  | open-source multi-coin (Android, iOS, desktop) | Check source licence before reuse |
| [Vultisig Android](https://github.com/vultisig/vultisig-android)  | seedless MPC wallet | Apache-2.0 |
| [Mixin Network Android](https://github.com/MixinNetwork/android-app)  | messenger + wallet | GPL-3.0 |
| [WALLETH](https://github.com/walleth/walleth)  | native Android Ethereum wallet | GPL-3.0 |
| [BitPay app (ex-Copay)](https://github.com/bitpay/bitpay-app)  |  | MIT |
| Blockchain.com wallet v3 Android (repository gone, HTTP 404 checked 2026-12-16)  |  | Check source licence before reuse |
| [OpenWallet (Coinomi fork)](https://github.com/openwalletGH/openwallet-android)  |  | No licence shown — do not reuse |
| [Status legacy app](https://github.com/status-im/status-legacy)  |  | MPL-2.0 |
| [MEWconnect Android](https://github.com/MyEtherWallet/MEWconnect-Android)  |  | MIT |
| [Bitcoin Wallet (Schildbach)](https://github.com/bitcoin-wallet/bitcoin-wallet)  |  | No licence shown — do not reuse |
| [BlueWallet](https://github.com/BlueWallet/BlueWallet)  |  | MIT |
| [Mycelium](https://github.com/mycelium-com/wallet-android)  |  | No licence shown — do not reuse |
| [Bitkit Android](https://github.com/synonymdev/bitkit-android) [github.com](https://github.com/synonymdev/bitkit-react-native) | self-custodial BTC + Lightning Older RN version [ARCHIVED]: | MIT |
| [Zeus](https://github.com/ZeusLN/zeus)  | mobile wallet for your own LN node | No licence shown — do not reuse |
| Breez (breez/breezmobile repository gone, HTTP 404 checked 2026-12-16)  | Lightning | Check source licence before reuse |
| [Phoenix (ACINQ)](https://github.com/ACINQ/phoenix)  |  | Check source licence before reuse |
| [Muun](https://github.com/muun)  |  | MIT |
| [Ibis Wallet](https://github.com/aeonBTC/IbisWallet)  | customisable BTC wallet | MIT |
| [Nunchuk Android](https://github.com/nunchuk-io/nunchuk-android)  | multisig focused | GPL-3.0 |
| [Blockstream Green Android](https://github.com/Blockstream/green_android)  |  | Check source licence before reuse |
| [LaWallet Android](https://github.com/lawalletio/android-wallet)  | Lightning Address + Nostr Wallet Connect | MIT |
| [Lightning Piggy](https://github.com/LightningPiggy/lightning-piggy-mobile)  | family Lightning wallet | MIT |
| [eNuts](https://github.com/cashubtc/eNuts)  | Cashu ecash wallet | No licence shown — do not reuse |
| [Bitcoin Tribe classic](https://github.com/bithyve/bitcointribe-classic)  |  | MIT |
| [HODL Wallet Android](https://github.com/hodlwallet/hodl-wallet-android)  |  | MIT |
| [Sentinel watch-only wallet (maintained fork)](https://github.com/Sentinel-Watch-OSP/sentinel-android)  |  | Unlicense |
| [Samourai Wallet Android](https://github.com/Samourai-Wallet/samourai-wallet-android)  |  | Unlicense |
| [Bither](https://github.com/bither/bither-android)  |  | Apache-2.0 |
| [Monerujo](https://github.com/m2049r/xmrwallet)  | Android Monero wallet | Apache-2.0 |
| [Monero One Android](https://github.com/bwgh0/MoneroOne.Android)  |  | MIT |
| [WooKey Monero wallet](https://github.com/WooKeyWallet/monero-wallet-android-app)  |  | MIT |
| [Anonero](https://github.com/daviduhden/ANONERO)  |  | Check source licence before reuse |
| [MyMonero mobile](https://github.com/mymonero/mymonero-mobile)  |  | BSD-3-Clause |
| [Zodl (Zcash) Android](https://github.com/zodl-inc/zodl-android)  |  | MIT |
| [Zcash Android wallet SDK](https://github.com/zcash/zcash-android-wallet-sdk)  |  | MIT |
| [Nighthawk Zcash Android](https://github.com/nighthawk-apps/nighthawk-wallet-android)  |  | Apache-2.0 |
| [Nova Wallet Android (Polkadot / Kusama)](https://github.com/novasamatech/nova-wallet-android)  |  | Apache-2.0 |
| [Fearless Wallet Android (Substrate)](https://github.com/soramitsu/fearless-Android)  |  | Apache-2.0 |
| [Polkadot Android community prototype](https://github.com/paritytech/polkadot-android-community)  |  | GPL-3.0 |
| [Cosmostation Android (Cosmos)](https://github.com/cosmostation/cosmostation-android)  |  | MIT |
| [Yoroi (Cardano)](https://github.com/Emurgo/yoroi)  |  | Apache-2.0 |
| Tonkeeper (TON) (tonkeeper/wallet repository gone, HTTP 404 checked 2026-12-16) [github.com](https://github.com/tonkeeper/android) | RN monorepo; native Kotlin repo | GPLv3 |
| [TkTonWallet (TON)](https://github.com/kazei92/TkTonWallet)  |  | GPL-3.0 |
| [TON Wallet Challenge entry](https://github.com/asnov/TONWallet)  |  | MIT |
| [Concordium Android wallet](https://github.com/Concordium/cryptox-android)  |  | Apache-2.0 |
| [Chia Green wallet Android source](https://github.com/Green-App-Development/green-wallet-android-source)  |  | GPL-3.0 |
| [DeFiChain wallet](https://github.com/BirthdayResearch/defichain-wallet)  |  | MIT |
| [ScPrime wallet Android](https://github.com/paolo96/scp-wallet-android)  |  | Check source licence before reuse |
| [Solar wallet (Solana, native Android)](https://github.com/dlgrech/solar-wallet)  |  | Apache-2.0 |
| [LockWallet (Solana, Android)](https://github.com/ChristopherKirstusCamargo/LockWallet)  |  | Apache-2.0 |
| [Tron wallets: https://github.com/james19870606/TronWallet](https://github.com/lky1001/tron-android-wallet)  |  | Apache-2.0 |
| [Tangem app (card wallet) Android](https://github.com/tangem/tangem-app-android) [github.com](https://github.com/tangem/tangem-binaries) |  | Check source licence before reuse |
| [MetroVault](https://github.com/gorunjinian/MetroVault)  | offline Bitcoin signer app | GPL-3.0 |
| [AirVault](https://github.com/al-shukran/airvault)  | air-gapped wallet for Android | Apache-2.0 |
| [Keycard Pal](https://github.com/mmlado/keycard-pal)  | air-gapped wallet for Status Keycard | MIT |
| [Reown WalletKit sample wallet (Kotlin)](https://github.com/reown-com/reown-kotlin/tree/develop/sample/wallet)  |  | Check source licence before reuse |
| [Trust Wallet Core (Android sample inside)](https://github.com/trustwallet/wallet-core)  |  | Apache-2.0 |
| [Horizontal Systems kits: bitcoin / ethereum / solana for Android](https://github.com/horizontalsystems/bitcoin-kit-android) [github.com](https://github.com/horizontalsystems/ethereum-kit-android) [github.com](https://github.com/horizontalsystems/solana-kit-android) |  | MIT |
| [bitcoindevkit demo wallet](https://github.com/thunderbiscuit/devkit-wallet)  |  | Apache-2.0 |
| [uMlando (Lightning Dev Kit Android demo wallet)](https://github.com/ConorOkus/uMlando-wallet)  |  | No licence shown — do not reuse |
| [Coinbase Mobile Wallet Protocol SDK (Kotlin)](https://github.com/MobileWalletProtocol/wallet-mobile-sdk)  |  | Apache-2.0 |

## Wallet directories

| Resource | What it is for | Licence |
| --- | --- | --- |
| [ethereum.org "Find a wallet"](https://ethereum.org/wallets/find-wallet)  | reviewed listings; filter by NFT, staking, swaps, hardware, open source, platform (Android) Android wallets seen there: Safe, Edge, Unstoppable, Railway Wallet, Loopring wallet, MEW wallet, Bridge wallet, Ready Wallet, Uniswap Wallet, 1inch | Check source licence before reuse |
| [Solana wallet directory (161 wallets)](https://solana.com/wallets) [solana.com](https://solana.com/developers/guides/intro/wallets-explained) [solanacompass.com](https://solanacompass.com/solana/wallets) | Backpack, Solflare, Phantom, Jupiter Mobile, Samui, Helium wallet, Seeker Seed Vault Wallet and many smaller ones | Check source licence before reuse |
| [Monero wallet downloads (community mobile wallets: Cake,](https://getmonero.org/downloads/) [beta.getmonero.org](https://beta.getmonero.org/downloads/community/) [guides.monero.com](https://guides.monero.com/docs/app-support/app-support) [gist.github.com](https://gist.github.com/anhdres/1844db6826941faa3d1e30f708f89ba5) | Monerujo, Monfluo, Stack, Unstoppable, Feather for desktop) | Check source licence before reuse |
| [WalletConnect WalletGuide (wallet explorer for connectable wallets)](https://walletguide.walletconnect.network/)  |  | Check source licence before reuse |
| [WalletScrutiny](https://walletscrutiny.com/methodology/) [gitlab.com](https://gitlab.com/walletscrutiny/walletScrutinyCom/-/work_items/306) | security verdicts on 3,000+ mobile/hardware wallets List of 362 Android BTC apps (includes fakes/scams - screenshots | Check source licence before reuse |
| [bitcoin.org Android wallet pages](https://bitcoin.org/en/wallets/mobile/android/unstoppable/)  |  | Check source licence before reuse |
| [F-Droid + IzzyOnDroid (look for the "Wallet" category)](https://f-droid.org/en/packages/io.horizontalsystems.bankwallet) [apt.izzysoft.de](https://apt.izzysoft.de/ftp/repo/fdroid/index/apk/io.horizontalsystems.bankwallet?repo=main) [docs.cakewallet.com](https://docs.cakewallet.com/get-started/android/fdroid/) |  | Check source licence before reuse |
| [AlternativeTo](https://alternativeto.net/software/metamask/?p=4)  | MetaMask alternatives, page 4 (SAI Wallet, Lumo, SwiftEx, Plain Wallet ...) | Check source licence before reuse |
| [AlternativeTo](https://alternativeto.net/software/rabby-wallet/?p=2)  | Rabby alternatives, page 2 | Check source licence before reuse |
| [AlternativeTo](https://alternativeto.net/software/simplehold)  | SimpleHold alternatives | Check source licence before reuse |
| [AlternativeTo](https://alternativeto.net/feature/non-custodial) [alternativeto.net](https://alternativeto.net/software/mesh-usdt-wallet/about/) [alternativeto.net](https://alternativeto.net/software/minipay-wallet/about/) [alternativeto.net](https://alternativeto.net/software/noone-web3-wallet/about/) [alternativeto.net](https://alternativeto.net/software/lumo-wallet/about/) [alternativeto.net](https://alternativeto.net/software/tronoxa/about/) [alternativeto.net](https://alternativeto.net/software/muun-1/about/) | "non-custodial" tag (2,900+ apps; filter Android + Open Source). New names seen: MiniPay Wallet, Mesh Wallet (MIT), Muun, Noone Wallet, Lumo Wallet, TRONOXA (mostly new/unvetted) | Check source licence before reuse |
| [AlternativeTo](https://alternativeto.net/browse/all/?tag=monero) [alternativeto.net](https://alternativeto.net/software/monerujo/) [alternativeto.net](https://alternativeto.net/software/monero-com) [alternativeto.net](https://alternativeto.net/software/mymonero) | Monero tag / Monerujo / Monero.com / MyMonero | Check source licence before reuse |
| [Lightning wallet list (Lightning Address support)](https://github.com/fiatjaf/lightning-address)  |  | Check source licence before reuse |
| [Lightning Labs community resource list](https://docs.lightning.engineering/community-resources/resource-list.md)  |  | Check source licence before reuse |
| [Non-custodial BTC + Lightning wallets for Android](https://monierate.com/blog/7-great-non-custodial-bitcoin-lightning-wallets-for-android-now)  |  | Check source licence before reuse |
| [CryptoSlate lists](https://cryptoslate.com/crypto-wallets/decentralized-self-custodial/) [cryptoslate.com](https://cryptoslate.com/crypto-wallets/anonymous-wallets/) [cryptoslate.com](https://cryptoslate.com/crypto-wallets/monero-wallets/) |  | Check source licence before reuse |
| [CryptoPotato non-custodial list](https://cryptopotato.com/best-non-custodial-crypto-wallets-list/)  |  | Check source licence before reuse |
| [CoinTracker top wallets](https://cointracker.io/blog/top-crypto-wallets)  |  | Check source licence before reuse |
| [Awesome lists](https://github.com/awesomelistsio/awesome-crypto-wallets) [github.com](https://github.com/MoneroEcosystem) [github.com](https://github.com/cashubtc/awesome-cashu) |  | Check source licence before reuse |

## UI galleries and inspiration

| Resource | What it is for | Licence |
| --- | --- | --- |
| [Crypto / Web3 apps (11 apps)](https://mobbin.com/explore/mobile/app-categories/crypto-web-3)  |  | Check source licence before reuse |
| [Crypto onboarding flows](https://mobbin.com/explore/mobile/flows/crypto-onboarding)  |  | Check source licence before reuse |
| [Wallet balance screens (mobile)](https://mobbin.com/explore/mobile/screens/wallet-balance)  |  | Check source licence before reuse |
| [Wallet balance screens (web)](https://mobbin.com/explore/web/screens/wallet-balance)  |  | Check source licence before reuse |
| [rzaytan "crypto" collection](https://dribbble.com/rzaytan/collections/6732020-crypto?page=1) [dribbble.com](https://dribbble.com/rzaytan/collections/6732020-crypto?page=2) |  | Check source licence before reuse |
| [sajiburdesign "Crypto"](https://dribbble.com/sajiburdesign/collections/7356865-Crypto)  |  | Check source licence before reuse |
| [ArtShevDesign "Crypto"](https://dribbble.com/ArtShevDesign/collections/6498571-Crypto)  |  | Check source licence before reuse |
| [paolospazzini "Crypto Wallets"](https://dribbble.com/paolospazzini/collections/6073226-Crypto-Wallets)  |  | Check source licence before reuse |
| [mohmedi "Wallet App"](https://dribbble.com/mohmedi/collections/7584362-Wallet-App)  |  | Check source licence before reuse |
| [joniko "MP"](https://dribbble.com/joniko/collections/1842905-MP)  |  | Check source licence before reuse |
| [maxim_synyava "UI Inspiration"](https://dribbble.com/maxim_synyava/collections/6110793-UI-Inspiration)  |  | Check source licence before reuse |
| [gantzdesign "Bol"](https://dribbble.com/gantzdesign/collections/4035483-Bol)  |  | Check source licence before reuse |
| [extej](https://dribbble.com/extej/tags/crypto-app) [dribbble.com](https://dribbble.com/extej/tags/crypto-dashboard-website) [dribbble.com](https://dribbble.com/extej/tags/mobile-banking-app) | crypto-app tag, crypto dashboards, mobile banking | Check source licence before reuse |
| [K_Sukhov](https://dribbble.com/K_Sukhov/shots) [dribbble.com](https://dribbble.com/K_Sukhov?page=2) | wallet UI kit shots (price alerts, DeFi pool tracking, NFTs, widgets, QR scan/share, settings, theme switching) | Check source licence before reuse |
| [Faith-olohijere3](https://dribbble.com/Faith-olohijere3)  | recovery phrase management, token pairs, cross-chain bridge, crypto debit card | Check source licence before reuse |
| [maxusweb](https://dribbble.com/maxusweb)  | wallet concept | Check source licence before reuse |
| [Contra](https://contra.com/p/mBPNeOcU-kraster-crypto-wallet-app-full-case-study)  | Kraster crypto wallet app full case study | Check source licence before reuse |
| [Speckyboy](https://speckyboy.com/crypto-inspired-design-concepts.md)  | crypto-inspired mobile + web UI concepts | Check source licence before reuse |
| [InVision](https://www.invisionapp.com/blog/cryptocurrency-app-design/)  | 7 crypto app + wallet interfaces on Dribbble | Check source licence before reuse |
| [Fireart](https://fireart.studio/blog/15-best-crypto-web-design-inpirations/)  | crypto design inspirations | Check source licence before reuse |
| [Best crypto wallet features for startups in 2026 (DEV)](https://dev.to/dappfort/best-crypto-wallet-features-for-startups-in-2026-1loh)  |  | Check source licence before reuse |
| [10 essential features every modern wallet must have in 2026](https://blockexplorer.one/news/blockexplorer/2394167-10-essential-features-every-modern-crypto-wallet-must-have-in-2026)  |  | Check source licence before reuse |
| [What features to look for in a crypto wallet app (DEV)](https://dev.to/elaniewilliams/what-features-should-you-look-for-in-a-crypto-wallet-app-15ic)  | Tip: for real Android screenshots of any wallet, open its Play Store page or its AlternativeTo page (section 10). | Check source licence before reuse |

## Icons and token logo assets

Check trademark and licence terms for each logo before shipping it.

| Resource | What it is for | Licence |
| --- | --- | --- |
| [cryptocurrency-icons (spothq)](https://github.com/spothq/cryptocurrency-icons)  | CC0 icon set, many coins | CC0-1.0 |
| [Token Icons](https://github.com/0xa3k5/token-icons) [npmjs.com](https://npmjs.com/package/@token-icons/core) | 2,500+ optimised SVG token + network icons (npm too) | MIT |
| [Trust Wallet assets](https://github.com/trustwallet/assets)  | large token logo repo used by Trust Wallet | MIT |
| [Cryptofonts](https://www.alchemy.com/dapps/cryptofonts)  | 1,500+ SVG crypto logos + token data API | Check source licence before reuse |
| [cryptocurrency-logos](https://github.com/iaremarkus/cryptocurrency-logos)  | 200+ SVG logos | No licence shown — do not reuse |
| [Kitzen assets](https://github.com/kitzen-io/assets)  | token data + 36x36 SVG logos | MIT |
| [tokenassets](https://github.com/0xbebis/tokenassets)  | token logo CDN (SVG + PNG) | MIT |
| [Web3 Icons vector set (Framer)](https://www.framer.com/community/marketplace/vectors/web3-icons/)  | Always check trademark and license terms for each logo. ONBOARDING + ACCOUNT watch-only address) options (manual, cloud, split/Shamir) HOME + PORTFOLIO SEND + RECEIVE links; Lightning invoices, LNURL, Lightning Address, NFC SWAP / BUY / EAR | Check source licence before reuse |

## Screens and features checklist

What a full wallet interface covers, from the source list. Use it as a completeness check when creating a template; Bawa scope decisions still decide which of these a given build includes.

- **Onboarding and account:** splash, welcome, terms/risk acknowledgement; create and import (seed phrase, private key, watch-only); seed reveal with blur or hold-to-reveal, confirmation quiz, backup options; PIN/passcode, biometrics, auto-lock; seedless/MPC/passkey options; identity verification only where fiat, cards or earn are included; multi-wallet switcher, names, avatars.
- **Home and portfolio:** total balance with hide-balance toggle, fiat currency, 24-hour change; token list with search, sort, hide-small-balances and add-custom-token; price chart and sparklines; NFT gallery and detail; network/account selector and testnet toggle.
- **Send and receive:** address entry by paste, QR scan, address book and name services, memo/tag where the chain needs one; amount with fiat toggle and max; fee presets or custom fee; review, biometric sign, pending/success/failed states; receive QR, copy, share, network picker, request amount and payment links.
- **Swap, buy and earn:** swap route, slippage, price impact and fees, cross-chain bridge; fiat on-ramp and off-ramp; staking and earn where supported.
- **Connections:** dApp browser or WalletConnect scan/paste, session list; sign-request screens for messages, typed data and transaction preview/simulation; token-approval manager, scam and phishing warnings, address risk checks.
- **Activity:** history with filters, detail page, explorer link, speed-up/cancel where the chain supports it, notifications and price alerts.
- **Security and settings:** backup-status reminders, change PIN, auto-lock, hide in app switcher, screenshot protection, privacy mode; hardware and air-gapped signing, multisig, watch-only; node/server choice and proxy options; language, currency, theme, widgets; support, about, legal, version, reset/wipe.
- **Chain extras:** Bitcoin on-chain/Lightning toggle, channel screens, coin control and UTXO list; Monero/Zcash subaddresses, node selection, view-only wallets and restore height.
- **Empty and error states:** no balance, offline or node down, failed transaction, low fee, insufficient funds, rooted-device warning, backup missing. Design these, do not leave them as spinners.
- **Android parts:** Material 3 with dynamic colour, edge-to-edge, predictive back; BiometricPrompt, screenshot blocking on secret screens, autofill; camera permission flow for QR scanning; home-screen widgets, notification channels, share sheet and NFC where used.

## Bulk appendix: 363 repositories

The source list appendix auto-collected 363 GitHub repositories (native Android, Flutter/Dart, React Native/TypeScript/JavaScript, and other languages), sorted by stars within each group, forks and repositories under three stars left out. It is not vetted. Every entry, with its URL and the licence the collection recorded, is in the [manifest](../templates/android/ui-resources/manifest.json) rather than dumped into this page. Language split: Kotlin 111, Dart 107, TypeScript 38, JavaScript 37, Java 36, C++ 5, Python 4, Objective-C 4, C# 3, Swift 3, Scala 2, Rust 2, HTML 2, Clojure 1, C 1, Go 1, None 1, CMake 1. Licence split: No licence shown — do not reuse 158, MIT 105, Apache-2.0 53, GPL-3.0 29, AGPL-3.0 5, BSD-3-Clause 4, Unlicense 3, BSD-2-Clause 3, WTFPL 1, MPL-2.0 1, LGPL-3.0 1. Read the code and licence before running or reusing anything from it.

## Using these to create templates

1. Pick from the quick picks or the template tables for the stack being built (Kotlin/Compose, Flutter or React Native).
2. Fetch only licence-permitting sources: [templates/android/ui-resources/fetch-templates.sh](../templates/android/ui-resources/fetch-templates.sh) shallow-clones the permissively licensed template, design-system and icon repositories into a local folder, each keeping its own licence file. Copyleft and no-licence repositories are named in the manifest and are not fetched for reuse.
3. Credit the source in the new template (name, link, licence) and keep licence notices with any copied code. Paid kits require a purchased licence and are never redistributed as files.
4. Replace all branding, names and logos with the new wallet's own, wire real key handling and signing behind the UI, and test empty, error and offline states from the checklist above before calling a template done.

## Credits

Resource list compiled 2026-12-14 and supplied by the owner. Each resource is credited to its author or marketplace in the tables above and in the manifest; licences are as recorded there and must be re-read at the source before reuse. Nothing in this page bundles third-party code or design files into Bawa.
