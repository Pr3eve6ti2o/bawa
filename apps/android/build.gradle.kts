// JOB5-PRACTICES #1: plugin versions now come from the version catalog
// (gradle/libs.versions.toml) — values byte-identical to the literals
// this file carried before (AGP 8.7.3, Kotlin 2.0.21, KSP
// 2.0.21-1.0.28). Spotless is declared here (apply false) for #46.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.spotless) apply false
}
