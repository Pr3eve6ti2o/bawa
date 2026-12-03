// :app — Bawa Android wallet, watch-only. Mainnet data layer (Step 3):
// the 87-chain registry + 22 tokens load from the generated export
// bundled under src/main/assets/registry/. Step 5 added the live
// network stack (prices, balances, history, QR scanner); Step 6 wires
// the UI to it, including watch-only address derivation through the
// Trust Wallet Core 4.8.4 AAR in core/libs/ (Step 4, Lane A). Signing
// exists in the engine (CoreWalletEngine.signFrozenPayload) but has no
// call sites; no broadcast; no transaction-construction code remains.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.bawa.wallet"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bawa.wallet"
        minSdk = 33
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            // Phase 4, F26: release ships minified (R8). The default
            // rules plus :core's consumer rules (JNI keeps) apply.
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        // 1D-F20: explicit — HttpTransport derives its User-Agent
        // from BuildConfig.VERSION_NAME, so the generated class must
        // exist even if a future AGP changes the app default.
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.8"
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    // Step 4: the Trust Wallet Core binding module. Step 6 wires the
    // engine into the UI for watch-only address derivation only
    // (MainActivity's factory -> CoreAddressDeriver); no signing,
    // broadcast or transaction-construction call sites exist.
    implementation(project(":core"))

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    // Provides the ComponentActivity entry createComposeRule launches under Robolectric.
    testImplementation("androidx.compose.ui:ui-test-manifest")

    implementation(platform("androidx.compose:compose-bom:2024.02.00"))
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("com.google.zxing:core:3.5.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")

    // Step 3 data layer: the generated registry export is parsed with
    // kotlinx.serialization (JVM-safe, so the parsing is unit-tested
    // without Robolectric).
    // 1.6.3 is the last release supporting Kotlin 1.9.x (1.7.x needs
    // Kotlin 2.0+); do NOT upgrade without upgrading Kotlin first.
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
}
