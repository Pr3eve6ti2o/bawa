# Bawa wallet — Android spec (current)

Supersedes SPEC v1 (EVM-only, targetSdk 35), which described the first
build and is kept only as programme history in git. Current:
0.11.0 / versionCode 66, package `com.bawa.wallet`, app name
Bawa wallet, merged into the Bawa repo 2026-12-24.

Rule inherited from the audit: **no capability is claimed until
verified by a performed check.**

## Product

Self-custodial native Android wallet (Kotlin/Compose). Create/import
on device, vault (Argon2id + Keystore AES-GCM envelope, StrongBox if
available, biometric unlock, auto-lock), send, swap, history, prices,
NFTs, approvals, positions, discover, accounting, watch-only, mini
features. No backend, no analytics, no embedded API keys; public endpoints only, with two named exceptions: OpenSea reads use a per-device minted instant key (minted on the device, not embedded), and one Alchemy public endpoint (World Chain) is used keylessly.
In-app browser https-only: Discover catalogue DApp links and NFT marketplace buy pages get a token-bound EIP-1193 provider bridge, and the provider follows https navigation within that visit. A repeat connect to an origin with a persisted per-origin permission is silent; sign/transaction approval is required every time. Arbitrary typed addresses, Learn and explorer pages are view-only with no bridge.
No WalletConnect. Certificate pins enforced for two hosts
(`mainnet.base.org`, `arb1.arbitrum.io`; review by 25 Mar 2027,
fail-open after); every other host is unpinned.

## Chains (this app's own counts)

29 EVM built-ins + custom networks. Non-EVM from one mnemonic: BTC,
SOL, UTXO family, Cosmos, TON, Tron, Sui, Aptos, XRP, NEAR, Stellar,
Algorand, Polkadot, Cardano. Limits: ZEC receive-only; BTC broadcast
unproven. These counts are Android's; the web wallet's 95-chain
registry is a separate app and must not be quoted for Android.

## Platform

compile/target SDK 36, minSdk 26, JDK 17, AGP 8.9.3, Kotlin 2.0.21,
Gradle wrapper 8.11.1, Compose BOM 2024.12.01. English-only resources.
5 permissions (INTERNET, VIBRATE, CAMERA, POST_NOTIFICATIONS,
DETECT_SCREEN_CAPTURE); allowBackup=false; cleartext off.

## Gates

Unit 3,858 `@Test`, androidTest 1,358 `@Test` (device/emulator),
lint with baseline + abortOnError, assembleDebug (arm64 + universal),
full gate `scripts/verify.sh` (frozen-four hashes, forbidden-endpoint
grep, registry digest pin, secret scan, unit, lint, assemble,
certificate attestation). Debug signing: pinned public debug identity.
Release: owner-held keystore, unsigned in-tree.

## Docs

`README.md` (state/stack/build), `ARCHITECTURE.md`,
`CODEBASE-GUIDE.md` (full map), `DESIGN.md`,
`DEPENDENCY-LICENCES.md`, `AGENTS.md` (package rules), canonical skill
`.agents/skills/perfect-android-wallet/SKILL.md` at the repo root.
