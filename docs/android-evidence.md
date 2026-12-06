# Android evidence (Phase 7)

> **Scope:** this page is the dated first-hand record of the Phase 7 Android evidence run: toolchain, pins, build and unit-test results, and the emulator run. It is evidence, not a guide — read it to learn what was proven and what was not, and do not treat a dated record as a current claim. Updates that supersede parts of this record are at the bottom, under [Update 2026-11-28](#update-2026-11-28-docs-currency-lane-b-corrected-2026-11-28-by-lane-a-docs-audit).
>
> **Recorded first-hand on muse-vm, 2026-11-10.** Toolchain lives OUTSIDE the repo at `/home/boxd/workspace/android-tooling/` (Temurin JDK 17.0.21+9; Android SDK cmdline-tools 11076708; platform-tools 37.0.1; platforms;android-35 rev 2; build-tools 35.0.0; emulator 37.2.13; system-images;android-35;google_apis;x86_64 rev 9; licences accepted). Builds use `JAVA_HOME=<tooling>/jdk17` and `ANDROID_HOME=<tooling>/sdk`.
>
> **What you will be able to do after reading this page:** name the exact toolchain and pins the Phase 7 run used, quote the build and unit-test results, explain why the on-device Add button is still NOT VERIFIED, and tell which parts of this record have since been superseded.
>
> **Terms used here.** An *APK* is the Android installable package. An *AVD* is an Android Virtual Device — an emulator configuration. *KVM* is the Linux kernel's hardware virtualisation; *TCG* is QEMU's software emulation, used when KVM is unavailable. An *ANR* ("Application Not Responding") dialog is Android's warning that a process has stopped responding to input. An *AAR* is Android's library package format.

## Contents

- [Pins](#pins-all-from-the-wdk-starter-pin-a4fa2172-apache-20)
- [Build + unit tests](#build--unit-tests)
- [Emulator (AVD bawa-pixel, API 35, x86_64)](#emulator-avd-bawa-pixel-api-35-x86_64)
- [Engine-policy parity](#engine-policy-parity)
- [Not done / open](#not-done--open)
- [Update 2026-11-28](#update-2026-11-28-docs-currency-lane-b-corrected-2026-11-28-by-lane-a-docs-audit)

## Pins (all from the WDK Starter, pin a4fa2172, Apache-2.0)

Gradle 8.7 (wrapper), AGP 8.2.2, Kotlin 1.9.22, Compose BOM 2024.02.00, compileSdk 35, minSdk 33, targetSdk 35, JVM 17, ZXing core 3.5.3, JUnit 4.13.2. Gradle 8.7 was chosen over the draft's 8.9 because 8.7 is the foundation's wrapper; the draft's 8.9 is unproven and its `:core` assumes a Trust Wallet Core AAR that does not exist for any version. No Trust Wallet Core AAR exists for any version, so on-device derivation is OPEN: the starter validates extended public keys and shows the derivation path, but derives no address on-device.

The pin list matters because an Android build is only reproducible against the exact toolchain that built it: a different Gradle or AGP version can change the build output, and a different Kotlin version can change what compiles. "No AAR exists for any version" is the key limitation of this phase — it is what makes on-device derivation OPEN rather than done.

## Build + unit tests

- `./gradlew testDebugUnitTest` — BUILD SUCCESSFUL. 17/17, 0 failures: ExtendedKeyValidatorTest 10/10 (valid BTC/ETH/TRX fixtures; bad checksum, wrong version, private-key, invalid-point, invalid-base58, invalid-length rejections; whitespace trimmed), DerivationPolicyTest 7/7 (paths, index range, M-38 confirmation policy, testnet-only, engine 4.8.4 + binding unavailable).
- `./gradlew assembleDebug` — BUILD SUCCESSFUL in 47 s. app-debug.apk, 52,456,212 bytes.

The unit tests prove the validator and the derivation policy on the JVM: the validator rejects exactly the bad inputs it should reject (a private key where a public key belongs, a bad checksum, a wrong version byte) and accepts exactly the good fixtures. What they do not prove is anything on a device — that is the emulator section below, and its limits are stated there.

## Emulator (AVD bawa-pixel, API 35, x86_64)

- KVM: `/dev/kvm` exists but boxd was not in the kvm group — fixed with `sudo usermod -aG kvm boxd`. The first launch with KVM engaged crashed muse-vm within ~8 s (VM went FAILED, cold-booted; the working copy, APK and toolchain survived — the workspace persists, `/tmp` was wiped). The emulator was therefore run with `-accel off` (TCG software emulation, no KVM): very slow (first boot ~21 min to `boot_completed=1`; load average ~9 on 8 vCPUs) and system processes ANR repeatedly. The crash is recorded because it constrains everything after it: every emulator result below was obtained under software emulation, not hardware virtualisation, and the slowness that caused is an environment artefact, not an app property.
- First boot's package service never registered (install failed with "Broken pipe (32)"; `service check package` returned "not found"). After `adb reboot`, the package service registered and the install succeeded: `adb install -r app-debug.apk` → Success; `pm list packages` shows `package:com.bawa.wallet`.
- Launch: `am start -n com.bawa.wallet/.MainActivity` → app process started (pid 2175, still alive at the end of the session). Logcat shows NO fatal error for com.bawa.wallet (the only FATALs are the emulator's Bluetooth stack, SIGABRT in droid.bluetooth — unrelated). A clean logcat for the app's own process is the positive evidence here: the app launched and stayed alive without crashing.
- Screenshots (kept in the lane evidence dir, not the repo): welcome5.png — the welcome screen fully rendered (Bawa Wallet, Testnet badge, watch-only copy, Create / Import / Networks / Manage wallets / Security, "Testnet by default; mainnet is out of scope"); import2.png — the Import screen (warning copy, BTC/ETH/TRX selector, xpub + label fields, Add, Imported wallets); imported3.png — the xpub field holding typed input. Two system ANR dialogs ("Process system isn't responding", "System UI isn't responding") appeared and were dismissed with Wait; they are emulator-environment load artefacts, not app defects — the app rendered correctly behind them. The ANR distinction matters: an ANR on the *system* process under TCG load says the emulator is overloaded; an ANR on the *app* process would say the app is at fault. These were the former.
- On-device import (Add button): NOT VERIFIED. The xpub field accepted typed input (verified via uiautomator: the field held the typed text), chain selection worked (ETH selected), but the Add button tap did not register despite repeated taps with long settles — input injection is intermittently swallowed under TCG load. The validator itself is proven by the JVM unit tests above (same fixtures, same rejection reasons); the on-device Add path needs a real device or a KVM-backed emulator to verify. The failure is in the test harness's ability to inject a tap under software emulation, not in the app: the field held the text, the chain was selected, and the tap simply never arrived. That is why the verdict is NOT VERIFIED rather than FAILED — nothing about the app was shown to be wrong.

## Engine-policy parity

The Kotlin validator mirrors the Node implementation (`tools/hdwallet-gen/extended-key.js`) and the Web boundary (`apps/web/src/engine/boundary.ts`): same base58check, checksum, private rejection, per-chain version allow-list and R-01 point validation. The JVM tests use the same published fixtures (BTC zpub, ETH xpub, TRX xpub) and the same runtime-constructed negative vectors. Derivation policy constants match Doc 4 / M-38 (BTC 6, ETH finalised + 12 extra minimum, TRX 19 of 27, TON 1).

Parity is the point: three implementations of the same validation (Kotlin, Node, Web) must accept and reject the same inputs, or a key that one side accepts and another rejects becomes a support incident. The shared fixtures are what makes the parity checkable — the same published xpub must pass in all three.

## Not done / open

- On-device address derivation: OPEN (no AAR for any version).
- On-device Add-button acceptance path: NOT VERIFIED (see above).
- KVM-backed emulator run: NOT attempted again after the VM crash; needs a host where nested KVM is known-good, or a real device.
- The M-39 desktop GUI watch-only test is a separate item and is NOT this emulator run.

## Update 2026-11-28 (docs-currency Lane B, corrected 2026-11-28 by Lane A docs audit)

- Android Step 3 is done (`e20cee6`, 2026-11-28): data layer from the versioned JSON export — 87 chains, 174 RPCs, 4 testnets, 22 tokens, 77 unit tests, APK 53,712,159 bytes. The 'no data layer / no chain registry' lines above are the Phase 7 record, superseded for the data layer. (Counts corrected 2026-12-02, fix-audit-2 Lane B: was 169 RPCs / 21 tokens; 174 RPCs / 22 tokens since the Lane B regen `ccad793e` — see CREATE-THIS-SPEC §2.)
- Step 4 is DONE (`f9f312b`, 2026-11-28): the Trust Wallet Core 4.8.4 AAR is built from source and in-tree (`apps/android/core/libs/wallet-core-4.8.4.aar`; see `apps/android/TWC-AAR.md`), `ENGINE_BINDING_AVAILABLE` is `true` (`apps/android/core/src/main/java/com/bawa/wallet/core/DerivationPolicy.kt:201`) — on-device derivation is bound, not stubbed. Execution on-device is now verified (Phase 1C fixture gate PASSED on-device). The 'no AAR for any version' lines above are the Phase 7 record, superseded for the AAR's existence; the open item — the on-device execution proof — is now closed. (Correction 2026-12-01, Phase 4 Lane 4E.)
- The Phase 7 evidence above (17/17 unit tests, 52,456,212-byte APK, TCG emulator run, Add NOT VERIFIED) is unchanged as a dated record. The updates supersede the claims about what exists; they do not rewrite what the Phase 7 run observed.

## Next step

For the current Android wallet guide, see [the Android wallet guide](android-wallet/ANDROID-GUIDE.md). For the AAR build record, see `apps/android/TWC-AAR.md`. For the watch-only workflow this emulator run relates to, see [the GUI watch-only workflow](05-watch-only/gui-watch-only-workflow.md).
