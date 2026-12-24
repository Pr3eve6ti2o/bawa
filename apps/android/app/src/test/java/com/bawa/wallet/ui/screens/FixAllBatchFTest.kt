package com.bawa.wallet.ui.screens

import com.bawa.wallet.LiveAnvilGuard
import com.bawa.wallet.discover.DiscoverCatalog
import com.bawa.wallet.ui.AboutPolicy
import com.bawa.wallet.ui.FiatCurrency
import com.bawa.wallet.ui.FiatMoney
import com.bawa.wallet.ui.LicencesPolicy
import java.io.File
import java.math.BigDecimal
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Batch F regression guards (bughunt6h clusters). */
class FixAllBatchFTest {

    private fun mainFile(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    private fun resFile(rel: String): File {
        val a = File("src/main/res/$rel")
        val b = File("app/src/main/res/$rel")
        return if (a.exists()) a else b
    }

    @Test fun browserUrlEntryNormalisesAddressesOnly() {
        assertEquals("https://example.com", browserUrlForQuery("example.com"))
        assertEquals(
            "https://app.uniswap.org/swap",
            browserUrlForQuery("https://App.Uniswap.org/swap"),
        )
        assertEquals("https://example.com:8443/x", browserUrlForQuery("example.com:8443/x"))
        assertNull(browserUrlForQuery("uniswap"))
        assertNull(browserUrlForQuery("two words.com"))
        assertNull(browserUrlForQuery("http://example.com"))
        assertNull(browserUrlForQuery("user@example.com"))
        assertNull(browserUrlForQuery("example.c"))
        assertNull(browserUrlForQuery(""))
    }

    @Test fun currencyIndianGroupingJpyAndMajors() {
        // BH-712: Indian grouping, not Western.
        assertEquals(
            "₹2,37,391.68",
            FiatMoney.formatAmount(BigDecimal("237391.68"), FiatCurrency.INR, BigDecimal.ONE),
        )
        assertEquals(
            "¥15,000",
            FiatMoney.formatAmount(BigDecimal("100"), FiatCurrency.JPY, BigDecimal("150")),
        )
        assertEquals(FiatCurrency.JPY, FiatCurrency.fromCode("JPY"))
        assertTrue(FiatCurrency.entries.size >= 11)
    }

    @Test fun aboutHasNoPackageRowAndLicenceNoteHasNoInternalPath() {
        val entries = AboutPolicy.screenEntries(
            AboutPolicy.Facts("0.10.40", 62L, "com.bawa.wallet", false),
            licenceCount = LicencesPolicy.ENTRIES.size,
        )
        assertFalse(entries.any { it.id == "package" })
        assertFalse(entries.any { it.subtitle.contains("com.bawa") })
        assertFalse(LicencesPolicy.ENTRIES.any { it.note.contains("app/libs/") })
    }

    @Test fun aerodromeReviewIsExpiredNotClaimedCurrent() {
        val aero = DiscoverCatalog.ENTRIES.single { it.id == "aerodrome" }
        // 23 Dec 2026 hunt epoch day is past the marked review.
        assertFalse(DiscoverCatalog.reviewCurrent(aero, 20810L))
    }

    @Test fun liveAnvilGuardDetectsAbsentNode() {
        assertFalse(LiveAnvilGuard.isListening(59999))
    }

    private fun ratio(fg: Int, bg: Int): Double {
        fun lum(c: Int): Double {
            val ch = listOf(c shr 16 and 0xFF, c shr 8 and 0xFF, c and 0xFF)
                .map { it / 255.0 }
                .map { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
            return 0.2126 * ch[0] + 0.7152 * ch[1] + 0.0722 * ch[2]
        }
        val (hi, lo) = maxOf(lum(fg), lum(bg)) to minOf(lum(fg), lum(bg))
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test fun contrastPairsClearFloor() {
        // BH-S24 segment inactive light on surfaceVariant track.
        assertTrue(ratio(0x595959, 0xDEDEDE) >= 4.5)
        // BH-S24 white on swap Continue dark.
        assertTrue(ratio(0xFFFFFF, 0x257A4B) >= 4.5)
        // BH-S25 switch unchecked ink on track, all themes.
        assertTrue(ratio(0x595959, 0xDEDEDE) >= 3.0)
        assertTrue(ratio(0x9A9A9A, 0x2A2A44) >= 3.0)
        assertTrue(ratio(0xB3B3B3, 0x262626) >= 3.0)
        val theme = mainFile("ui/theme/Theme.kt")
        assertTrue(theme.contains("InactiveLight = Color(0xFF595959)"))
        assertTrue(theme.contains("ContinueDark = Color(0xFF257A4B)"))
        // Golden+ (batch H): primary body at the 16sp
        // floor; secondary bodySmall/titleSmall 15/20.
        assertTrue(theme.contains("bodyMedium = TextStyle(fontFamily = InterFamily, fontSize = 16.sp"))
        assertTrue(theme.contains("bodySmall = TextStyle(fontFamily = InterFamily, fontSize = 15.sp, lineHeight = 20.sp"))
        assertTrue(theme.contains("titleSmall = TextStyle(fontFamily = InterFamily, fontFeatureSettings = \"tnum\", fontSize = 15.sp, lineHeight = 20.sp"))
    }

    @Test fun browserViewportAndNavGuards() {
        val browser = mainFile("ui/screens/InAppBrowser.kt")
        assertTrue(browser.contains("Modifier.weight(1f).fillMaxWidth()"))
        assertTrue(browser.contains("settings.loadWithOverviewMode = false"))
        val root = mainFile("ui/AppRoot.kt")
        assertTrue(root.contains("key(navEpoch)"))
        assertTrue(root.contains("navEpoch += 1"))
        assertTrue(root.contains("WindowInsets.ime"))
        assertFalse(root.contains("explorerUrl!!"))
        // BH-S22 nav icon carries no duplicate description.
        assertTrue(root.contains("contentDescription = null,\n                            )"))
    }

    @Test fun newsOfflineScrollHeroAndHeaderGuards() {
        val learn = mainFile("ui/screens/LearnLiveUi.kt")
        assertTrue(learn.contains("var offline by mutableStateOf(false)"))
        assertTrue(learn.contains("learn_offline_saved"))
        assertTrue(learn.contains("listState: androidx.compose.foundation.lazy.LazyListState?"))
        assertTrue(learn.contains("if (article.imageUrl != null)"))
        assertTrue(learn.contains("onOpenLearn(false)"))
        val discover = mainFile("ui/screens/Discover.kt")
        assertTrue(discover.contains("listState = newsListState"))
        assertTrue(discover.contains("discover-open-url"))
        assertTrue(discover.contains("enableProvider = false"))
    }

    @Test fun a11yMergeAndSearchDuplicateGuards() {
        assertTrue(mainFile("ui/screens/Settings.kt").contains("BH-S20/218"))
        assertTrue(mainFile("ui/screens/HouseKit.kt").contains("BH-S20: label + checked"))
        assertTrue(mainFile("ui/screens/HouseKit.kt").contains("clearAndSetSemantics"))
        assertTrue(mainFile("ui/screens/Discover.kt").contains("BH-S21: name/host merge"))
        assertTrue(mainFile("ui/screens/LearnLiveUi.kt").contains("BH-S21: headline/source merge"))
        assertTrue(mainFile("ui/screens/Activity.kt").contains("BH-S21: row words merge"))
        assertTrue(mainFile("ui/screens/Receive.kt").contains("BH-S21: chain name"))
    }

    @Test fun staticClusterGuards() {
        val ton = mainFile("ui/screens/NonEvmHistory.kt")
        assertFalse(ton.contains("error = it.message"))
        assertTrue(mainFile("swap/RelayClient.kt").contains("mainValue == null"))
        assertTrue(mainFile("swap/SwapCatalogueService.kt").contains("lastCacheWriteError"))
        val licences = mainFile("ui/screens/Licences.kt")
        assertTrue(licences.contains("fillMaxHeight(0.85f)"))
        assertTrue(licences.contains("licences-detail-close"))
        // BH-S15 English-only.
        assertFalse(resFile("values-es/strings.xml").exists())
        // BH-S16 comment truth.
        assertFalse(mainFile("ui/SegmentedControl.kt").contains("36dp"))
        // Golden+ spacing is sm 8 / md 12 (integration §1);
        // the comment must state the shipped values.
        assertTrue(mainFile("ui/theme/Theme.kt").contains("sm 8, md 12"))
    }
}
