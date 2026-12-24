import java.util.Properties

// JOB5-PRACTICES #33: versionCode/versionName are read from the
// project-root version.properties (the canonical source) — never
// hardcoded in this script again.
// JOB5-VERIFY1 fix: `java.util.Properties` does not resolve in the
// Gradle Kotlin DSL (`java` binds to the project extension), so the
// class is imported and used unqualified.
val appVersion = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
    // JOB5-PRACTICES #46: Spotless/ktlint, CONFIG ONLY in this wave —
    // no spotlessApply pass has been run over the tree and
    // spotlessCheck is not part of the delivery gate yet (it is hooked
    // into `check` by the plugin; scripts/verify.sh deliberately does
    // not run `check`). Staged plan: deep-level/JOB5-PRACTICES.md.
    alias(libs.plugins.spotless)
}
android {
    namespace = "com.bawa.wallet"
    compileSdk = 36  // FINAL: Play requires API 36
    defaultConfig {
        applicationId = "com.bawa.wallet"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersion.getProperty("versionCode").toInt()
        versionName = appVersion.getProperty("versionName")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // COMPLETE-TEST: English only (Bawa 17 Dec) — the
        // shipped APK carries English resources only, whatever
        // the phone system locale; no half-translation surface.
        resConfigs("en")
    }
    // JOB1 (DEEP-LEVEL, 8 Dec 2026): ONE pinned debug signing identity for ALL
    // deliveries, stored in the project tree at keystore/bawa-debug.keystore
    // and backed up with the project. Debug credentials follow the AOSP debug
    // convention (alias androiddebugkey, passwords "android") — public and
    // non-secret by design; this key signs DEBUG builds only. The release
    // keystore remains owner-held and is never part of this tree.
    // Certificate SHA-256: 6a4801327f4d2a17a2fdf628da9b114621d786d7ec959cd298ad73b39fc70329
    signingConfigs {
        create("pinnedDebug") {
            storeFile = rootProject.file("keystore/bawa-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    // JOB1: AGP ABI splits replace the retired hand-slim zipfile recipe.
    // The universal APK measures 145,293,225 B (four ABIs of native libs);
    // the arm64-v8a split is the deliverable (~62 MB). universalApk stays on
    // so the x86_64 emulator artefact is produced alongside.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a")
            isUniversalApk = true
        }
    }
    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("pinnedDebug")
        }
        release {
            // B12: minified + resource-shrunk release. No signing config:
            // the release keystore is created and held by the owner only;
            // assembleRelease produces an unsigned APK for him to sign.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    // JOB5-PRACTICES #29: packaging excludes. Contents checked against
    // the delivered wallet-debug-arm64.apk (Job 1 record) before adding:
    // the APK carries NO /META-INF/{AL2.0,LGPL2.1} or licence-md files
    // today, so the NiA-pattern excludes are pure future-proofing and
    // remove nothing the runtime uses. Deliberately NOT excluded:
    // META-INF/services/* (Bouncy Castle's java.security.Provider entry
    // and the coroutines MainDispatcherFactory are load-bearing),
    // META-INF/*.version (AndroidX version checks), *.proto files at
    // the APK root (ML Kit descriptors — unproven as
    // dead weight, kept per the doubt = keep rule).
    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/LICENSE.md",
                "/META-INF/LICENSE-notice.md",
            )
        }
        jniLibs {
            // Non-Android native artefacts only; no .so is matched.
            excludes += setOf("**/*.dll", "**/*.dylib")
        }
    }
    // JOB5-PRACTICES #45 + RECHECK F5: Android Lint with the
    // checked-in baseline (generated, never hand-written).
    // F5 flipped abortOnError to true: the baseline exists
    // and lint is green in verify.sh, so a NEW lint error
    // now fails the delivery gate instead of scrolling past.
    // warningsAsErrors stays false (warnings are triaged in
    // the baseline, not build-breaking by default).
    lint {
        baseline = file("lint-baseline.xml")
        checkDependencies = true
        abortOnError = true
        warningsAsErrors = false
    }
    // PRACTICES #37 (F5): managed-device definitions for
    // multi-API instrumented runs. Config only — no device
    // is provisioned by verify.sh; `gradle pixel6Api36DebugAndroidTest`
    // (etc.) is the opt-in invocation on a machine with the
    // emulator images. minSdk 26 is covered by the API 30
    // device, targetSdk 36 by pixel6Api36 (the android-36
    // platform is installed on the build machine; its system image
    // is not yet, so that device cannot boot there today).
    testOptions {
        unitTests.isIncludeAndroidResources = true
        managedDevices {
            localDevices {
                create("pixel6Api30") {
                    device = "Pixel 6"
                    apiLevel = 30
                    systemImageSource = "google"
                }
                create("pixel6Api35") {
                    device = "Pixel 6"
                    apiLevel = 35
                    systemImageSource = "google"
                }
                create("pixel6Api36") {
                    device = "Pixel 6"
                    apiLevel = 36
                    systemImageSource = "google"
                }
            }
        }
    }
    buildFeatures { compose = true }
    // F5 PRACTICES #34: exported Room schemas as androidTest
    // assets (MigrationTestHelper reads <version>.json).
    sourceSets {
        getByName("androidTest") {
            assets.srcDirs("$projectDir/schemas")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
// JOB5-PRACTICES #34: Room schema export location (standard place —
// app/schemas/<database-class>/<version>.json, generated at build
// time by KSP; the schema JSON itself is never hand-written).
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
// JOB5-PRACTICES #46: Spotless/ktlint configuration (see the plugins
// block note — config only, no formatting pass in this wave).
spotless {
    // RETEST10H R-08: ktlint's no-consecutive-comments rule is a
    // parse-level error that aborts the whole spotlessCheck on
    // the first offending file (AUDFBatchRunnerTest, fixed by
    // merging its stacked KDocs into one). The same stacked-KDoc
    // pattern still exists in ~40 other files (incl. frozen /
    // excluded surfaces), so spotlessCheck remains config-only
    // until that mechanical merge is done tree-wide; do not
    // weaken the rule or narrow the target to fake a pass.
    kotlin {
        target("src/**/*.kt")
        ktlint(libs.versions.ktlint.get())
    }
    kotlinGradle {
        target("*.gradle.kts")
        ktlint(libs.versions.ktlint.get())
    }
}
// QG-04: dependency locking for reproducible resolution and
// OSV scanning. Locking is enabled for every configuration;
// the lock state itself (app/gradle.lockfile) is generated,
// never hand-written, with:
//   ./gradlew :app:dependencies --write-locks
// and checked in alongside this file. Until that first
// generation lands, Gradle's default (non-STRICT) lock mode
// lets a missing lockfile through, so this block alone does
// not break the build; once app/gradle.lockfile exists,
// resolution that drifts from it fails. After the lockfile
// is committed, consider lockMode = STRICT so a missing
// lock state also fails. Regenerate after any dependency
// change, then OSV-scan the committed app/gradle.lockfile
// (QUALITY-GATES-1 §3) instead of generating coordinates
// from the resolved graph by hand.
dependencyLocking {
    lockAllConfigurations()
}

dependencies {
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    // B19: real tab icons (the nav bar previously used each tab's first letter).
    implementation(libs.androidx.compose.material.icons.extended)
    // B20: token icon loading (Trust Wallet assets CDN), initials fallback.
    implementation(libs.coil.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    // Trust Wallet Core 4.8.4 is not published to Maven Central. The AAR + proto
    // JAR in app/libs are the built-from-source artefacts from the audited bawa
    // tree (apps/android/core/libs), SHA-256 pinned in libs/PROVENANCE.md and
    // re-verified on the build machine before every build that matters (B12).
    implementation(files("libs/wallet-core-4.8.4.aar"))
    implementation(files("libs/wallet-core-proto-4.8.4.jar"))
    // The WalletCore proto JAR references the protobuf-lite runtime but
    // does not bundle it (found by the B12 release build: R8 reported
    // 2,000+ missing com.google.protobuf.* references). Debug builds
    // never noticed because the EVM paths we use don't touch proto.
    implementation(libs.protobuf.javalite)
    implementation(libs.bouncycastle)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.zxing.core)
    // Makeover VI: qrcode-kotlin (MIT) styled QR for Receive.
    implementation(libs.qrcode.kotlin)
    testImplementation(libs.junit)
    // PEPE search fix: contract tests for the DexScreener /
    // GeckoTerminal search legs over real HTTP (test only).
    testImplementation(libs.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.mlkit.barcode.scanning)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.espresso.core)
    // F5 PRACTICES #34: MigrationTestHelper (see
    // MigrationHelperTest); schemas are exposed as test
    // assets below so the helper can read 9.json.
    androidTestImplementation(libs.androidx.room.testing)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    // JOB5-PRACTICES #21 (dependency only): Baseline Profile support.
    // 1.3.1 is the version already resolved transitively in today's
    // APK (see gradle/libs.versions.toml), so this changes no resolved
    // version; it makes the runtime explicit ahead of a generated
    // profile. NO baseline-prof.txt is shipped in this wave — profile
    // generation is a device task, owed to a future device session
    // (recorded in deep-level/JOB5-PRACTICES.md). The explicit
    // ProfileInstallReceiver wiring lives in AndroidManifest.xml.
    implementation(libs.androidx.profileinstaller)
    // JOB5-PRACTICES #30: dependency constraints with written reasons
    // (Pocket Casts pattern). The implementation constraints pin the
    // versions the catalog already resolves — they change no resolved
    // version; they stop a future transitive from silently drifting
    // these off the audited values. The Guava constraints below are
    // the exception: they deliberately raise a transitive version
    // (see their because() text), scoped to non-runtime buckets only.
    constraints {
        implementation(libs.protobuf.javalite) {
            because(
                "WalletCore's proto JAR references protobuf-lite but does not bundle it; " +
                    "the B12 release build reported 2,000+ missing com.google.protobuf.* " +
                    "references without this runtime. It must never drift or drop out.",
            )
        }
        implementation(libs.bouncycastle) {
            because(
                "Bouncy Castle is on the vault/keystore crypto surface; its version is " +
                    "part of the audited build and must not change via a transitive.",
            )
        }
        implementation(libs.androidx.room.runtime) {
            because(
                "Migrations 1 to 9 and the exported schema (#34) are written against " +
                    "Room 2.6.1's generated code; a silent drift invalidates both.",
            )
        }
        // QG2-02 (QUALITY-GATES-2 §3, OSV on app/gradle.lockfile):
        // Guava is NOT a runtime dependency — no guava entry exists
        // for debugCompile/debugRuntime/androidTest classpaths and
        // app source imports no com.google.common.*. It arrives only
        // transitively on host-JVM classpaths: 31.1-jre via
        // ksp(androidx.room:room-compiler:2.6.1) ->
        // room-compiler-processing, and 33.3.1-jre via
        // testImplementation(org.robolectric:robolectric:4.14.1).
        // Both are vulnerable (31.1-jre: CVE-2020-8908,
        // CVE-2023-2976, CVE-2026-102554; 33.3.1-jre:
        // CVE-2026-102554); 33.7.2 is the first fixed release.
        // These constraints are scoped to the ksp and
        // testImplementation buckets only — a constraint never adds
        // a dependency where none was present, and neither bucket
        // feeds any runtime classpath, so the shipped APK graph is
        // unchanged. The -jre flavour is kept (not -android) because
        // both classpaths run on the build host JVM, never on
        // device. After any change here, regenerate
        // app/gradle.lockfile (see dependencyLocking above) and
        // re-run the OSV scan; until then the lockfile mismatch
        // fails resolution by design.
        ksp("com.google.guava:guava:33.7.2-jre") {
            because(
                "Room 2.6.1's KSP processor pulls Guava 31.1-jre, vulnerable to " +
                    "CVE-2020-8908, CVE-2023-2976 and CVE-2026-102554; 33.7.2-jre " +
                    "is the first fixed release (QUALITY-GATES-2 QG2-02).",
            )
        }
        testImplementation("com.google.guava:guava:33.7.2-jre") {
            because(
                "Robolectric 4.14.1 pulls Guava 33.3.1-jre, vulnerable to " +
                    "CVE-2026-102554; 33.7.2-jre is the first fixed release " +
                    "(QUALITY-GATES-2 QG2-02).",
            )
        }
    }
}

// PRACTICES #12 (RECHECK F5): Compose stability config —
// trusted-immutable value types live in the root
// compose_compiler_config.conf (NiA pattern).
composeCompiler {
    stabilityConfigurationFile.set(
        rootProject.layout.projectDirectory.file("compose_compiler_config.conf"),
    )
}
