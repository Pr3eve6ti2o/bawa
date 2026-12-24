# :core module — engine + pure policy

## What lives here

- Pure Kotlin (no Android imports, JVM-testable): `DerivationPolicy`
  (merged — see below), `Keccak`, `Validation`, `Redaction`,
  `TonConfig`, `Fixtures`, `EngineError`,
  `WalletEngine` (interface + `FrozenPayload`).
- `CoreWalletEngine`: the ONLY file importing `wallet.core.jni`,
  `wallet.core.java`, or `wallet.core.jni.proto` (Trust Wallet Core
  4.8.4). Everything else in the app talks to the `WalletEngine`
  interface.

## This tree (not the reference)

- No version catalogue and no GitHub Packages repo. `core/build.gradle.kts`
  uses literal versions (AGP 8.2.2, Kotlin 1.9.22, matching the root
  `build.gradle.kts`), `compileSdk 35`, `minSdk 33`, Java 17.
- The 4.8.4 AAR + proto JAR come ONLY from `core/libs/` (flatDir).
  (Update 2026-11-28, docs-audit-b: Step 4, f9f312b, built both artefacts from source — `wallet-core-4.8.4.aar`, 29,994,177 bytes, SHA-256 `0a231bfe938c63d79cefe9e65e82819f5f04e785c7ecec7c9044d2f307ee055b`, and the proto JAR, 3,408,348 bytes — and they are in `core/libs/` now; `core/libs/` is no longer empty. Do not put anything else in `core/libs/`.)
- flatDir carries no transitive metadata, so `core/build.gradle.kts`
  declares `protobuf-javalite:3.22.3` explicitly — verified first-hand
  from the 4.8.4 source (`android/wallet-core-proto/build.gradle`).
  The generated proto classes are lite-runtime; `protobuf-java` (full)
  is the wrong artefact.
- `consumer-rules.pro` is written for this tree (the reference module
  had none): keep rules for `wallet.core.jni`, `wallet.core.java`,
  `wallet.core.jni.proto`, and native methods.
- UI call sites wired in Step 6: `:app` depends on `:core`
  (`implementation(project(":core"))`) and `MainActivity` constructs
  `CoreAddressDeriver(CoreWalletEngine())` (`f0a85aa`, merged `5d0bdc0`)
  for on-device derivation. Signing (`signFrozenPayload`) still has no UI call sites.
  The on-device fixture gate passed on emulator p1c (API 35) in the Phase 1 verification (2026-12-01).

## DerivationPolicy merge (Step 4, Lane B)

The reference core and `:app` each defined
`com.bawa.wallet.core.DerivationPolicy` and a top-level `Chain` in the
same package — a duplicate class at APK dex time. They are merged into
one `DerivationPolicy.kt` in `:core`:

- Reference engine API, verbatim: `Chain` (BTC/ETH/TRX/TON with
  slip44, purpose, path template, account origin, export kind,
  testnet), `ExportKind`, engine constants (`ACCOUNT`,
  `RECEIVING_BRANCH`, `MAX_INDEX`, `MNEMONIC_WORDS`, `PASSPHRASE`,
  `MAX_XPUB_LENGTH`, `checkIndex`, `checkChainForWatchOnly`).
- App/UI policy, verbatim from `:app`: `{index}` path templates,
  `pathFor`, confirmation thresholds (BTC 6, ETH finalised + 12 extra
  minimum, TRX 19/27, TON 1), `TESTNETS`, `ENGINE_VERSION`,
  `ENGINE_BINDING_AVAILABLE`.
- `:app`'s `DerivationPolicy.kt` was deleted (moved here) and the bare
  `enum class Chain { BTC, ETH, TRX }` was removed from
  `ExtendedKeyValidator.kt` (it now resolves `Chain` from `:core`).
- `Chain` gaining TON required three exhaustive-`when` branches in
  `:app`, each mechanical: `ExtendedKeyValidator` (TON has no xpub, so
  no extended key is valid for it), `BawaTheme.ChainTint` (new
  `TonTint`, TON brand blue `#0098EA`, matching the file's
  brand-colour convention), `PortfolioScreens.chainName` (`"TON"`).
  UI pickers still list BTC/ETH/TRX explicitly; `Chain.values()` maps
  in `WalletViewModel` gain an (undisplayed) TON entry.
- Two values are carried over UNCHANGED and flagged in the file for
  the coordinator to resolve at integration: `ENGINE_VERSION`
  ("4.9.3", the app's recorded repo pin — Step 4 pins Core 4.8.4) and
  `ENGINE_BINDING_AVAILABLE` (false until the AAR lands and the
  fixture gate passes; the test
  `DerivationPolicyTest.engineBindingIsUnavailable` asserted both —
  it is now `engineBindingIsAvailable`, asserting 4.8.4 and binding available).
  (Update 2026-11-28, docs-audit-b, Step 4 f9f312b: RESOLVED — `ENGINE_VERSION` is now `4.8.4` and `ENGINE_BINDING_AVAILABLE` is `true`; the AAR has landed. The fixture gate passed on-device in the Phase 1 verification (emulator p1c, API 35, 2026-12-01), so on-device derivation is verified.)

No other overlaps: `Validation` (reference, light xpub/address checks)
and `ExtendedKeyValidator` (app, deep extended-key checks) are
different classes and coexist; no other reference top-level name
(`EngineError`, `TonConfig`, `Redaction`, `Keccak`,
`Fixtures`, `WalletEngine`, `CoreWalletEngine`)
exists in `:app`.

## Compile gate (read before building)

`CoreWalletEngine.kt` compiles ONLY when the
4.8.4 AAR (`wallet-core-4.8.4.aar`) and proto JAR
(`wallet-core-proto-4.8.4.jar`) are in `core/libs/`. (Update 2026-11-28, docs-audit-b, Step 4 f9f312b: the artefacts are in `core/libs/` and `:core` compiles — `./gradlew assembleDebug` BUILD SUCCESSFUL, 77 unit tests pass at Step 4. Update 2026-11-29, bughunt fix-phase Lane D: 148 unit tests pass at Step 6, `f0a85aa`, merged `5d0bdc0`. Update 2026-11-29, bug-hunt fix phase Lane C: 175 unit tests pass. Update 2026-12-01, Phase 4 Lane 4C: 295 unit tests pass, 0 failures. Update 2026-12-02, fix-audit-2 Lane A: 318 unit tests pass, 0 failures (303 app + 15 core, main `0a1963f2`). The "ready for AAR" state below is the 2026-11-02 record.)

Verified 2026-11-02 against the 4.8.4 tag (NOT substitute versions):

- No Android AAR ships in the 4.8.4 GitHub release assets
  (kdoc, Package.swift, Swift tarball + xcframeworks only).
- GitHub Packages metadata requires auth (401 without it).
- Maven Central republish `io.github.xemniz:trustwallet-core-android`
  has only 4.6.0 — REJECTED, would break the exact 4.8.4 pin.
- JitPack for 4.8.4 returns "No access token" — unusable.
- Entry points verified from the 4.8.4 source tree (C headers,
  codegen, Android tests): HDWallet create/import, getKey,
  getAddressForCoin, getExtendedPublicKey(/Account),
  getPublicKeyFromExtended, CoinType deriveAddress/
  deriveAddressFromPublicKey/validate, AnySigner sign/plan,
  TransactionCompiler pre-image/compile, coin values BTC 0 /
  ETH 60 / TRX 195 / TON 607.

Status: entry points VERIFIED; artefact acquisition DONE (Step 4, f9f312b, 2026-11-28 — the 4.8.4 AAR + proto JAR are built from source and in `core/libs/`). The app is structured around the
`WalletEngine` interface, and the fixture gate blocks all wallet
actions until a real Core build passes it. Derivation is NEVER
re-implemented in Kotlin.

## Open verification items for the builder with the AAR — TO-VERIFY

Items 1 and 2 are resolved (see the update under each). Item 3 is a current limit.

1. Whether the 4.8.4 generated `HDWallet` class exposes an
   explicit `delete()`/close for prompt native disposal.
   The phantom-reference cleanup itself is CONFIRMED from the
   4.8.4 source (`jni/java/GenericPhantomReference.java`: a
   `WCFinalizingDaemon` thread runs native onDelete callbacks on
   collection) — safe, but promptness of collection-driven cleanup
   is unverified, hence the open question about an explicit call.
   (Update 2026-12-02, fix-audit-2 L-20: RESOLVED — `javap` on the
   in-tree 4.8.4 AAR shows NO public `delete()` on `HDWallet`: only
   a static native `nativeDelete(long)` on a private handle with no
   accessor, so no prompt-disposal call is possible through the
   public binding. `dropReference` stays a reference drop; the
   `WalletEngine` doc now says so instead of claiming disposal on
   every exit path. Auto-lock remains a separate owner decision.)
2. `HDWallet.create(strength, passphrase)` static name and
   `CoinType.validate(address)` instance method (both follow
   standard codegen naming from the verified C API, but have not
   been compiled against the real AAR yet).
   (Update 2026-11-28, docs-audit-b, Step 4 f9f312b: RESOLVED — `HDWallet.create(256, "")` does not exist in the 4.8.4 binding; the constructors `HDWallet(256, "")` are used instead. `CoinType.validate` compiles against the real AAR and is used in the fixture gate.)
3. TON: `getAddressForCoin(TON)` returns Core's default TON
   address. The recorded `TonConfig` (contract version, wallet_id,
   workchain) is the user's chosen wallet contract; this build
   does NOT claim Core's default equals any particular contract
   version. TON signing is unimplemented (no TON.proto at 4.8.4).

## Tests

Pure-module JVM harness (no Android, no AAR) — **2026-11-02 validation draft, not a checked-in path:** the harness below ran from a draft layout outside this repo (`app-android/jvmtests/PureModuleTests.kt` and `app/src/main/java/com/bawa/wallet/storage/VaultEnvelope.kt` do not exist in the repo — do not run these commands as written). It recorded 55 checks, all passing 2026-11-02 (kotlinc 2.1.0, JDK 21). (Update 2026-11-28, docs-audit-b: the Gradle gate now also exists — `./gradlew testDebugUnitTest`, 77 unit tests pass at Step 4, f9f312b. Update 2026-11-29, bughunt fix-phase Lane D: 148 unit tests pass at Step 6, `f0a85aa`, merged `5d0bdc0` — run that gate, not the draft harness. Update 2026-11-29, bug-hunt fix phase Lane C: 175 unit tests pass. Update 2026-12-01, Phase 4 Lane 4C: 295 unit tests pass. Update 2026-12-02, fix-audit-2 Lane A: 318 unit tests pass, 0 failures (303 app + 15 core, main `0a1963f2`).) Draft commands, for the record only:

```
kotlinc $(ls core/src/main/java/com/bawa/wallet/core/*.kt | grep -v CoreWalletEngine) \
  app/src/main/java/com/bawa/wallet/storage/VaultEnvelope.kt \
  jvmtests/PureModuleTests.kt -d /tmp/pure-tests.jar
java -cp /tmp/pure-tests.jar:<kotlinc>/lib/kotlin-stdlib.jar PureModuleTestsKt
```

(`CoreWalletEngine.kt` is excluded: it needs the AAR. Use absolute
paths — a `~` after `:` in `-cp` is not tilde-expanded.)

Fixture gate (needs a device or emulator):
run the app's fixture gate; it must print all Core checks passing
(coin values, purposes, Core-validates-fixtures, fresh-wallet-24-words,
probe-addresses-validate, probe-xpub-prefixes). Any failure blocks all
wallet actions by design — do not bypass it, and do not "fix" a
failure by changing a fixture.
