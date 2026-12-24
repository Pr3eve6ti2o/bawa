package com.bawa.wallet.ui

import com.bawa.wallet.ui.screens.InAppBrowserPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * DEEPTEST fixes A (16 Dec 2026): splash/launcher inset
 * (no cropped icon), tap-to-copy phrase under Bawa's
 * explicit override, Settings reveal relock surfaced, and
 * the in-app browser connect UX (honest dialog, back
 * history, retry, clean errors, current-URL open-outside).
 */
class DeepTestFixesATest {

    private fun mainRoot(): File {
        val a = File("src/main")
        val b = File("app/src/main")
        return if (a.exists()) a else b
    }

    private fun readMain(rel: String): String =
        File(mainRoot(), rel).readText()

    @Test
    fun splashAndLauncherIconsAreInsetInsideTheirMasks() {
        val inset = readMain("res/drawable/wallet_splash_inset.xml")
        assertTrue(inset.contains("android:inset=\"16%\""))
        assertTrue(inset.contains("@drawable/wallet_splash"))
        // The shared asset itself is untouched (in-app mascot).
        assertTrue(
            File(mainRoot(), "res/drawable-nodpi/wallet_splash.webp")
                .exists(),
        )
        val themes = readMain("res/values-v31/themes.xml")
        assertTrue(
            themes.contains(
                "windowSplashScreenAnimatedIcon\">" +
                    "@drawable/wallet_splash_inset<",
            ),
        )
        listOf(
            "ic_launcher.xml",
            "ic_launcher_round.xml",
            "ic_launcher_violet.xml",
            "ic_launcher_round_violet.xml",
            "ic_launcher_midnight.xml",
            "ic_launcher_round_midnight.xml",
        ).forEach { name ->
            val icon = readMain("res/mipmap-anydpi-v26/$name")
            assertTrue("$name foreground inset", icon.contains("android:inset=\"7%\""))
            assertTrue(
                "$name foreground ref",
                icon.contains("@mipmap/ic_launcher_foreground"),
            )
        }
    }

    @Test
    fun tapToCopyPhraseUsesSensitiveClipboardOnly() {
        val onboarding = readMain(
            "java/com/bawa/wallet/ui/screens/Onboarding.kt",
        )
        val backup = onboarding.substringAfter("fun BackupContent")
            .substringBefore("fun QuizContent")
        // Bawa override: tap revealed words -> sensitive
        // copy (IS_SENSITIVE + auto-clear), never the public path.
        assertTrue(backup.contains("ClipboardGuard.copySensitive("))
        assertFalse(backup.contains("copyPublic"))
        assertTrue(backup.contains("words.joinToString(\" \")"))
        assertTrue(backup.contains("R.string.onboarding_tap_words_to_copy"))
        assertTrue(backup.contains("backup-copied"))
        assertTrue(backup.contains("R.string.onboarding_copy_recovery_phrase"))
        // The override is recorded where the old rule lived.
        val guard = readMain("java/com/bawa/wallet/ui/ClipboardGuard.kt")
        assertTrue(guard.contains("explicit override of the former no-clipboard rule"))
        assertFalse(guard.contains("never copied"))
        assertEquals(30_000L, ClipboardClearPolicy.CLEAR_AFTER_MS)
    }

    @Test
    fun settingsRevealRelockMatchesOnboarding() {
        val settings = readMain(
            "java/com/bawa/wallet/ui/screens/Settings.kt",
        )
        // 60 s auto-relock on the revealed stage (AUD-085) —
        // same RevealLatchPolicy duration onboarding uses.
        assertTrue(settings.contains("RevealLatchPolicy.RELOCK_MS"))
        assertTrue(settings.contains("if (revealStage == 3)"))
        // …and it is said out loud on the revealed stage.
        assertTrue(settings.contains("R.string.settings_words_hide_after_minute")) // SA-01: EN copy verbatim in strings.xml
        assertTrue(settings.contains("settings-reveal-relock-note"))
    }

    @Test
    fun connectAttemptsAreRecognised() {
        assertTrue(InAppBrowserPolicy.isConnectAttempt("wc:abc@2?relay-protocol=irn"))
        assertTrue(InAppBrowserPolicy.isConnectAttempt("WC:abc@2"))
        assertTrue(
            InAppBrowserPolicy.isConnectAttempt("walletconnect://wc?uri=wc%3Aabc"),
        )
        assertTrue(
            InAppBrowserPolicy.isConnectAttempt(
                "https://link.example.com/wc?uri=wc%3Aabc%402",
            ),
        )
        assertTrue(
            InAppBrowserPolicy.isConnectAttempt(
                "https://link.example.com/wc?uri=wc:abc@2",
            ),
        )
        assertFalse(
            InAppBrowserPolicy.isConnectAttempt("https://app.uniswap.org/swap"),
        )
        assertFalse(InAppBrowserPolicy.isConnectAttempt("https://aerodrome.finance"))
        // Connect copy: honest, view-only, points at Send/Swap.
        // SA-01 batch11: copy in EN/ES resources (EN verbatim
        // pinned by I18nSliceTest); source carries the refs.
        val browser = readMain(
            "java/com/bawa/wallet/ui/screens/InAppBrowser.kt",
        )
        assertTrue(browser.contains("R.string.browser_connect_title"))
        assertTrue(browser.contains("R.string.browser_connect_body"))
    }

    @Test
    fun browserErrorCopyIsClean() {
        // SA-01 batch11: the three clean error lines live in
        // resources with the host as %1$s; no raw WebView
        // error, status code or exception text in them.
        val en = readMain("res/values/strings.xml")
        for (key in listOf(
            "browser_load_error", "browser_http_error",
            "browser_ssl_error", "browser_insecure_link",
        )) {
            val line = en.lineSequence()
                .first { it.contains("\"$key\"") }
            assertFalse(line.contains("ERR_"))
            assertFalse(line.contains("403"))
            assertFalse(line.contains("SSL"))
            assertFalse(line.contains("Exception"))
        }
        assertTrue(en.contains("browser_load_error\">Couldn\\'t load %1\$s."))
        val browser = readMain(
            "java/com/bawa/wallet/ui/screens/InAppBrowser.kt",
        )
        assertTrue(browser.contains("R.string.browser_load_error"))
        assertTrue(browser.contains("R.string.browser_http_error"))
        assertTrue(browser.contains("R.string.browser_ssl_error"))
    }

    @Test
    fun browserUxPins() {
        val browser = readMain(
            "java/com/bawa/wallet/ui/screens/InAppBrowser.kt",
        )
        // Debug line gone.
        assertFalse(browser.contains("\"Loaded:"))
        assertFalse(browser.contains("inapp-browser-loaded"))
        // Back walks WebView history; error clears on new load
        // and offers Retry; connect dialog wired; open-outside
        // and retry act on the current page.
        assertTrue(browser.contains("BackHandler(enabled = canGoBack)"))
        assertTrue(browser.contains("webView?.goBack()"))
        assertTrue(browser.contains("inapp-browser-retry"))
        assertTrue(browser.contains("isConnectAttempt(target)"))
        assertTrue(browser.contains("showConnectDialog = true"))
        assertTrue(browser.contains("onReceivedSslError"))
        assertTrue(browser.contains("handler?.cancel()"))
        assertTrue(browser.contains("onReceivedHttpError"))
    }
}
