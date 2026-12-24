package com.bawa.wallet.ui

import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Phone-verdict batch (Bawa, 15 Dec 2026): extras removed
 * entirely, Receive copy copies the full public address, and
 * density grew so sections no longer read zoomed out.
 */
class PhoneVerdictTest {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test
    fun extrasAreRemovedEntirely() {
        // C2 rescope (20 Dec 2026): Additional features returns
        // ONLY for Mini features (Send to many/News/Positions/
        // NFTs). Every other extra below stays removed.
        listOf(
            "ui/WidgetFeatures.kt",
            "ui/screens/Alerts.kt",
            "ui/screens/GasTracker.kt",
            "ui/screens/PaperSweep.kt",
            "ui/screens/OfflineQrChunks.kt",
            "send/OfflineSigning.kt",
            "send/PaperWalletSweep.kt",
            "widget/WatchlistWidgetProvider.kt",
            "alerts/PriceAlerts.kt",
        ).forEach { assertFalse("$it must be gone", File(root(), it).exists()) }
        val more = read("ui/screens/More.kt")
        assertTrue(more.contains("more-additional-features"))
        val additional = read("ui/screens/AdditionalFeatures.kt")
        listOf(
            "mini-send-to-many", "mini-news",
            "mini-positions", "mini-nfts",
        ).forEach { assertTrue(it, additional.contains(it)) }
        listOf(
            "Price alerts", "Watchlist", "Gas tracker",
            "Token safety", "Converter", "Paper wallet",
            "offline", "Widget",
        ).forEach {
            assertFalse(it, additional.contains(it, ignoreCase = true))
        }
        assertFalse(more.contains("WidgetFeature"))
        // The password switch Bawa asked for stays.
        assertTrue(more.contains("more-password-unlock"))
        val settings = read("ui/screens/Settings.kt")
        assertFalse(settings.contains("widget-feature-"))
        assertFalse(settings.contains("setWidgetFeature"))
        val appRoot = read("ui/AppRoot.kt")
        assertFalse(appRoot.contains("WidgetFeature"))
        assertFalse(appRoot.contains("Destination.Alerts"))
        assertEquals(
            listOf(
                "accounts", "approvals", "discover", "contacts",
                "security", "appearance", "currency", "networks",
                "advanced",
            ),
            SettingsHubPolicy.HUB_KEYS,
        )
    }

    @Test
    fun receiveCopyCopiesFullPublicAddress() {
        // Public identifiers must not use the sensitive path:
        // its IS_SENSITIVE flag masks the clipboard preview as
        // bullets and its 30 s auto-clear empties a later paste.
        listOf(
            "ui/screens/Receive.kt",
            "ui/screens/AddressBlock.kt",
            "ui/screens/NonEvm.kt",
        ).forEach { rel ->
            val src = read(rel)
            assertTrue("$rel copies publicly", src.contains("copyPublic"))
            assertFalse("$rel must not copy sensitively", src.contains("copySensitive"))
        }
        val guard = read("ui/ClipboardGuard.kt")
        val publicBody = guard.substringAfter("fun copyPublic")
            .substringBefore("fun copySensitive")
        assertFalse(publicBody.contains("IS_SENSITIVE"))
        assertFalse(publicBody.contains("postDelayed"))
        assertTrue(publicBody.contains("ClipData.newPlainText(label, text)"))
    }

    @Test
    fun densityTokensAreMainstreamSized() {
        assertEquals(12f, Spacing.md.value)
        assertEquals(16f, Spacing.lg.value)
        assertEquals(24f, Spacing.xl.value)
        assertEquals(54f, SizeTokens.ButtonHeight.value) // RETEST10H VA-01 density
        assertEquals(64f, SizeTokens.RowMinHeight.value) // RETEST10H VA-01 density
        assertEquals(68f, SizeTokens.ThumbRowHeight.value) // REDO
        assertEquals(44f, SizeTokens.IconDisc.value) // VA-01
        assertEquals(44f, SizeTokens.TokenDisc.value)
        assertEquals(26f, SizeTokens.NavGlyph.value) // Anatomy W7a
        // Touch floor unchanged.
        assertEquals(48f, SizeTokens.TouchTarget.value)
        val theme = read("ui/theme/Theme.kt")
        assertTrue(theme.contains("bodyMedium = TextStyle(fontFamily = InterFamily, fontSize = 16.sp"))
        assertTrue(theme.contains("fontSize = 16.sp, lineHeight = 22.sp"))
        assertTrue(theme.contains("labelSmall = TextStyle(fontFamily = InterFamily, fontSize = 12.sp"))
    }

    @Test
    fun tokenMoreHasNoPriceAlertAction() {
        val actions = TokenMorePolicy.actions(
            hasContract = true,
            hasExplorer = true,
            canSetPortfolioHidden = true,
            portfolioHidden = false,
            canRemoveCustomToken = true,
        )
        assertFalse(actions.any { it.title.contains("alert", ignoreCase = true) })
        assertTrue(TokenMorePolicy.Action.COPY_CONTRACT in actions)
    }
}
