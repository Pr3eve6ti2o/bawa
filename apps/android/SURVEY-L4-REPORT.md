# Survey follow-through, Lane 4 — Android: payment-URI port + Tatum Fantom gateway + TON SDK gap

Date: 2026-11-29. Branch `survey-l4-android`, base `token-gaps` 6d60fb53.
Hands-on Muse on loud-stone, 0 Sol calls, 0 external-model calls.
No crypto moved. No push — commit locally; the coordinator merges.

## 1. Kotlin port of the web's parsePaymentUri

- **Port:** `apps/android/app/src/main/java/com/bawa/wallet/ui/scanner/PaymentUri.kt`
  (pure Kotlin, no Android imports, JVM-unit-testable like QrCodeCodec).
  Ports `apps/web/src/wallet/payment-links.ts` parsePaymentUri — Bawa's
  own code, so no licence question. Covers BIP-21 (bitcoin/litecoin/
  dogecoin), EIP-681 (native + ERC-20 transfer), Solana Pay (native +
  SPL), TON deep link (native + Jetton). TRON is refused, exactly as
  on the web: no tron: scheme is invented.
- **Tests:** `apps/android/app/src/test/java/com/bawa/wallet/ui/scanner/PaymentUriTest.kt`
  — 42 tests, mirroring the web's parsePaymentUri block.
- **Deliberate differences from the web:** BIP-21 (and Solana Pay)
  label/message are KEPT (the web drops them; survey lane-b §5 says
  the Kotlin port should keep them); an unknown `req-*` BIP-21
  parameter fails the parse (BIP-21 rule; bitcoinj behaviour).
- **Oracles read, never copied:** muun/apollo `BitcoinUri.kt` (MIT —
  a thin wrapper over a Go libwallet + bitcoinj, so the parse itself
  lives in bitcoinj, not that file); horizontalsystems/
  bitcoin-kit-android README (verified 2026-11-29: "BIP21 URI schemes
  with payment address, amount, label and other parameters", parsed
  via `parsePaymentAddress`). No EIP-681 library exists in Kotlin
  (survey §B, re-confirmed) — the EIP-681 half is a straight port,
  including the strict-decimal chain-id rule.
- **Wiring:** `WalletViewModel.onScanned` parses Send-target scans
  against ChainRegistry/TokenRepository; on success the recipient
  fills from the parsed request and the request is kept in
  `scannedPayment` (shown in the Send review card via
  `scannedPaymentSummary()`); anything else keeps the old verbatim
  behaviour, and Receive-check scans never parse. A hand edit to the
  recipient clears the scanned request. Tests:
  `apps/android/app/src/test/java/com/bawa/wallet/ui/WalletViewModelScanTest.kt`
  — 7 tests against the real bundled registry.
- **Deep links:** the app has no intent-filter for payment URIs
  (MainActivity has no ACTION_VIEW handling); the scanner is the
  entry point today. Adding OS-level bitcoin:/ethereum: handling is
  a separate job, not done here.

## 2. Tatum free Fantom gateway as RPC supplement

- **Live probe (loud-stone, 2026-11-29, keyless, no headers):**
  `eth_chainId` → `0xfa`; `eth_blockNumber` → live tip.
  `eth_getLogs` over 148 blocks → error -16412 "Requested range is
  over limit of 100"; over 68 blocks → real Transfer logs. The
  100-block cap is confirmed first-hand, not taken from the survey.
- **Wiring:** `https://fantom-mainnet.gateway.tatum.io` added as a
  third Fantom RPC endpoint in `apps/web/src/wallet/chains.ts`
  (commit 4bee1a5c), registry regenerated with
  `node apps/web/scripts/generate-android-registry.mjs` (87 chains,
  **171 RPC endpoints**, 4 testnets, 22 tokens; sourceCommit
  4bee1a5c, not dirty) and copied to
  `apps/android/app/src/main/assets/registry/` (byte-identical;
  this also fixed a pre-existing drift at base, where registry/
  and the bundled copy differed only in generatedAt/sourceCommit).
- **Documented limit (in the chains.ts comment and here):** the
  gateway is an RPC node for the eth_getLogs supplement (token
  transfers only, native transfers invisible, curated contracts
  only, no status, 100-block pages) — NOT a history source. Fantom
  history stays blocked: no keyless indexer covers it (ftmscan/
  ftmscout dead, Etherscan V2 dropped the chain id; Ledger PR #21580
  moved Fantom to explorer type "none").
- **Tests pinning it:** `RegistryParsingTest.fantomHasTatumGatewayAsThirdRpc`
  (exact endpoint list + no explorer URL);
  `LiveHistoryRepositoryTest.fantomHistoryStaysUnavailableWithTatumRpc`
  (history still Unavailable with "no keyless indexer", zero
  transport calls — the RPC must not change history).
- **CSP consequence (web):** the new origin must be allowed by the
  web app's Content-Security-Policy, or the browser would refuse
  the fetch. Added `https://fantom-mainnet.gateway.tatum.io` to
  `connect-src` in `apps/web/src/app/security-headers.ts` (pinned
  provider origins 202 → 203, 213 → 214 https: origins in the
  policy) with the probe evidence in the comment, and updated the
  pins in `security-headers.test.ts`, `chains.test.ts` and
  `chain-registry.test.ts` the same way.
- **Count updates from 170 → 171 RPCs:** RegistryParsingTest (plus
  sourceCommit pin → 4bee1a5c…), RegistryModels.kt comment,
  apps/android README + AGENTS.md. `docs/CREATE-THIS-SPEC.md` still
  says 170 — left for the guide lane (Lane 5).

## 3. TON SDK gap — documented, not coded

- **Doc:** `apps/android/TON-SDK-DECISION.md`.
- **Verified first-hand 2026-11-29 (GitHub API):**
  ton-blockchain/ton-kotlin (moved from andreypfau) is archived,
  last push 2025-11-11, Apache-2.0; ton-blockchain/ton4j is
  maintained (last push 2026-10-08) but GPL-3.0 — reference only,
  never bundled, nothing copied; TegroTON builds on the archived
  SDK (its README links TON integration to andreypfau/ton-kotlin).
- **Chosen approach (standing):** hand-rolled TonCenter HTTP
  (`getTransactions` primary, TonAPI fallback — already in
  LiveHistoryRepository) + hand-rolled `estimateFee`/`sendBoc`/
  `runGetMethod` over OkHttp following ton4j's request shapes as
  reference only (Vultisig Android is the single production
  precedent) + TON Connect for signing flows + Trust Wallet Core
  for derivation (`TonConfig`).

## Gates (loud-stone, 2026-11-29)

- `./gradlew testDebugUnitTest` — BUILD SUCCESSFUL, **226 tests,
  0 failed, 0 skipped** (base was 175; +42 PaymentUriTest,
  +7 WalletViewModelScanTest, +1 RegistryParsingTest, +1
  LiveHistoryRepositoryTest).
- `./gradlew assembleDebug` — BUILD SUCCESSFUL in 10 s,
  APK 133,213,068 bytes.
- Web (loud-stone, 2026-11-29): full suite `npx vitest run` —
  **130 files passed, 3,599 tests passed, 5 skipped, 0 failed**.

## Incidents / notes for the coordinator

- **loud-stone disk hit 100% (0 bytes free) mid-lane** (dozens of
  worktrees × ~500 MB node_modules each). It freed itself to
  ~714 MB–1.8 GB while other lanes' work completed; nothing of
  other lanes' was deleted. My worktree's `apps/web/node_modules`
  (464 MB, installed for the registry regeneration) is still on
  disk — safe to remove after merge (`rm -rf` it; `npm ci`
  restores it). Gradle + registry work both completed despite this.
- The base 6d60fb53 already drifted: `registry/chains.json`
  (sourceCommit ccad793e) vs the bundled copy (7637f5b0) differed
  only in generatedAt/sourceCommit. The regeneration in this lane
  makes them byte-identical again.

## Sol calls: 0. External-model calls: 0.
