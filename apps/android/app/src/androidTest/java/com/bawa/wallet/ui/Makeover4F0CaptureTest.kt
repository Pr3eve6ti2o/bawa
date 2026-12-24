package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test

/**
 * MAKEOVER IV F0 captures (test code only): Welcome, Home,
 * Send and Defense (frozen; Theme/Widgets move it indirectly)
 * in light, then Home/Send/Defense after switching the app to
 * Dark in Appearance. The file prefix comes from the
 * instrumentation argument `prefix` (before-f0 / after-f0 /
 * after-f0-loop1) so the same drive produces paired
 * before/after shots. Run after pm clear; imports the public
 * test mnemonic only, never real funds. FLAG_SECURE-safe via
 * in-test captureToImage (Makeover3CaptureBase.save).
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4F0CaptureTest : Makeover3CaptureBase() {

    private val prefix: String =
        InstrumentationRegistry.getArguments().getString("prefix") ?: "after-f0"

    @Test
    fun captureWelcomeHomeSendDefenseLightAndDark() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_500)
        save("$prefix-welcome.png")
        log("OK $prefix-welcome")

        importWallet()
        Thread.sleep(2_000)
        save("$prefix-home.png")
        log("OK $prefix-home")

        section("send-light") {
            clickText("Send")
            Thread.sleep(2_000)
            passGate()
            Thread.sleep(1_000)
            save("$prefix-send.png")
            clickText("Portfolio")
        }

        section("defense-light") {
            openSettingsHub()
            clickTag("settings-hub-security")
            Thread.sleep(1_000)
            clickText("Safety report")
            Thread.sleep(2_000)
            save("$prefix-defense.png")
            back()
            back()
            clickText("Portfolio")
        }

        section("dark") {
            openSettingsHub()
            clickTag("settings-hub-appearance")
            clickText("Dark")
            back()
            clickText("Portfolio")
            unlockIfNeeded()
            Thread.sleep(2_000)
            save("$prefix-home-dark.png")
            clickText("Send")
            Thread.sleep(2_000)
            passGate()
            Thread.sleep(1_000)
            save("$prefix-send-dark.png")
            clickText("Settings")
            clickTag("settings-hub-security")
            Thread.sleep(1_000)
            clickText("Safety report")
            Thread.sleep(2_000)
            save("$prefix-defense-dark.png")
            back()
            back()
        }
        log("DONE $prefix")
    }
}

/**
 * Dark Welcome: run after pm clear with the emulator in
 * night mode (adb shell cmd uimode night yes) so the
 * System appearance resolves dark before any wallet exists.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4F0DarkWelcomeCaptureTest : Makeover3CaptureBase() {

    private val prefix: String =
        InstrumentationRegistry.getArguments().getString("prefix") ?: "after-f0"

    @Test
    fun captureWelcomeDark() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_500)
        save("$prefix-welcome-dark.png")
        log("OK $prefix-welcome-dark")
    }
}
