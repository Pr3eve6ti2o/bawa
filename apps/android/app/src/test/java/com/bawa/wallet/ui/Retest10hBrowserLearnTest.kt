package com.bawa.wallet.ui

import com.bawa.wallet.discover.DappIcons
import com.bawa.wallet.ui.screens.InAppBrowserPolicy
import com.bawa.wallet.ui.screens.LEARN_HEADLINE_MAX_LINES
import com.bawa.wallet.ui.screens.LEARN_SOURCE_MAX_LINES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * RETEST10H Browser/Learn batch (16 Dec 2026): VA-24 DApp
 * icon blank discs, VA-25 Browser hierarchy, VA-26 Learn
 * card crop, VA-27 in-app chrome, SA-06 WebView lifecycle,
 * SA-28 host ellipsis, SA-29 chevron label. Pure logic +
 * source pins; device proof in the programme ledger.
 */
class Retest10hBrowserLearnTest {

    private fun mainRoot(): File {
        val a = File("src/main")
        val b = File("app/src/main")
        return if (a.exists()) a else b
    }

    private fun screen(name: String): String =
        File(
            mainRoot(),
            "java/com/bawa/wallet/ui/screens/$name",
        ).readText()

    // VA-24: monogram from the first frame, never blank.
    @Test
    fun monogramLetterIsFirstLetterOrDigit() {
        assertEquals("U", DappIcons.monogram("Uniswap"))
        assertEquals("1", DappIcons.monogram("1inch"))
        assertEquals("A", DappIcons.monogram("aave"))
        assertEquals("S", DappIcons.monogram("🚀 Swap"))
        assertEquals("?", DappIcons.monogram(""))
        assertEquals("?", DappIcons.monogram("—"))
    }

    @Test
    fun monogramShowsUntilIconDecodes() {
        assertTrue(DappIcons.monogramVisible(logoReady = false))
        assertFalse(DappIcons.monogramVisible(logoReady = true))
        // Exhausted candidate chain ends at the monogram.
        assertEquals(-1, DappIcons.nextStage(2, 3))
    }

    @Test
    fun dappDiscFadesIconOverAlwaysPresentMonogram() {
        val discover = screen("Discover.kt")
        val disc = discover.substringAfter("internal fun DappDisc")
            .substringBefore("@Composable\nprivate fun DappRow")
        // Monogram is unconditional (not gated on !logoReady)
        // and the icon layer starts transparent.
        assertFalse(disc.contains("if (!logoReady)"))
        assertTrue(disc.contains(".monogram(entry.name)"))
        assertTrue(disc.contains("animateFloatAsState"))
        assertTrue(disc.contains("alpha = iconAlpha"))
        assertTrue(disc.contains("onSuccess = { logoReady = true }"))
    }

    // VA-25: search full width, scan icon button, chip fade,
    // no standing subtitle, quiet see-all.
    @Test
    fun browserHierarchy() {
        val discover = screen("Discover.kt")
        assertFalse(
            discover.contains(
                "discover_check_the_address_every_time",
            ),
        )
        assertTrue(discover.contains("HouseIconButton("))
        assertTrue(
            discover.contains(
                "contentDescription = stringResource(R.string.discover_scan_qr)",
            ),
        )
        assertTrue(discover.contains("categoryScroll.canScrollForward"))
        assertTrue(discover.contains("Brush.horizontalGradient"))
        // See-all is a text action, not a full-width pill,
        // and expanding is reversible.
        assertFalse(
            discover.contains(
                "HouseSecondaryButton(\n                label = \"See all",
            ),
        )
        assertTrue(discover.contains("\"discover-see-all\""))
        assertTrue(discover.contains("\"discover-see-less\""))
    }

    // VA-26: 2-line headline, protected source line,
    // skeleton only while loading with nothing to show.
    @Test
    fun learnCardLinesAndSkeleton() {
        assertEquals(2, LEARN_HEADLINE_MAX_LINES)
        assertEquals(2, LEARN_SOURCE_MAX_LINES)
        val learn = screen("LearnLiveUi.kt")
        assertEquals(
            2,
            Regex("maxLines = LEARN_HEADLINE_MAX_LINES")
                .findAll(learn).count(),
        )
        assertEquals(
            2,
            Regex("maxLines = LEARN_SOURCE_MAX_LINES")
                .findAll(learn).count(),
        )
        // Rows size to content (min height only, top-aligned).
        assertTrue(learn.contains("verticalAlignment = Alignment.Top"))
        // Skeleton gates on loading AND empty, everywhere.
        assertEquals(
            2,
            Regex("state\\.loading && state\\.articles\\.isEmpty\\(\\)")
                .findAll(learn).count(),
        )
        assertTrue(
            learn.contains(
                "loading = articles.isEmpty() && " +
                    "LearnLive.service.isStale",
            ),
        )
    }

    // SA-29: chevron (and row thumbnail) carry no label.
    @Test
    fun learnChevronHasNoContentDescription() {
        val learn = screen("LearnLiveUi.kt")
        assertFalse(learn.contains("\"Open article\""))
    }

    // VA-27 + SA-28: compact host bar, dismissible chip;
    // batch2 VA-03: host wraps to two lines (trust fact in
    // full), full host in semantics.
    @Test
    fun viewOnlyChipVisibility() {
        assertTrue(
            InAppBrowserPolicy.showViewOnlyChip("View only", false),
        )
        assertFalse(
            InAppBrowserPolicy.showViewOnlyChip("View only", true),
        )
        assertFalse(InAppBrowserPolicy.showViewOnlyChip(null, false))
        assertFalse(InAppBrowserPolicy.showViewOnlyChip("  ", false))
    }

    @Test
    fun inAppChromeIsCompactHostBar() {
        val browser = screen("InAppBrowser.kt")
        // No stacked title bar above the host row any more.
        assertFalse(browser.contains("HouseTopBar"))
        assertTrue(browser.contains("\"inapp-browser-close\""))
        assertTrue(browser.contains("\"inapp-browser-note-dismiss\""))
        assertTrue(browser.contains("\"inapp-browser-external\""))
        // SA-28 host, batch2 VA-03 / B13-04: uncapped wrap
        // (the 2-line cap still cut a long host at fontScale
        // 2.0); full host stays in semantics.
        val host = browser.substringAfter("\"inapp-browser-host\"")
            .substringBefore("\"inapp-browser-external\"")
        assertTrue(browser.contains("maxLines = Int.MAX_VALUE"))
        assertFalse(browser.contains("maxLines = 2"))
        assertFalse(
            browser.substringBefore("inapp-browser-webview")
                .contains("maxLines = 1"),
        )
        assertTrue(browser.contains("TextOverflow.Ellipsis"))
        assertTrue(
            browser.contains(
                "contentDescription = \"\$title, \$currentHost\"",
            ),
        )
        assertTrue(host.isNotEmpty())
    }

    // SA-06: textZoom from font scale; destroy on release;
    // documented cookie/storage decision + lock helper.
    @Test
    fun textZoomFollowsFontScale() {
        assertEquals(100, InAppBrowserPolicy.textZoomFor(1f))
        assertEquals(130, InAppBrowserPolicy.textZoomFor(1.3f))
        assertEquals(200, InAppBrowserPolicy.textZoomFor(2f))
        assertEquals(85, InAppBrowserPolicy.textZoomFor(0.85f))
        assertEquals(200, InAppBrowserPolicy.textZoomFor(3f))
        assertEquals(85, InAppBrowserPolicy.textZoomFor(0.5f))
        assertEquals(100, InAppBrowserPolicy.textZoomFor(0f))
        assertEquals(100, InAppBrowserPolicy.textZoomFor(Float.NaN))
    }

    @Test
    fun webViewLifecycleAndStorageDecision() {
        val browser = screen("InAppBrowser.kt")
        assertTrue(browser.contains("onRelease = { view ->"))
        assertTrue(browser.contains("view.stopLoading()"))
        assertTrue(browser.contains("view.clearHistory()"))
        assertTrue(browser.contains("view.destroy()"))
        assertTrue(
            browser.contains(
                "InAppBrowserPolicy.textZoomFor(fontScale)",
            ),
        )
        assertFalse(browser.contains("settings.textZoom = 100"))
        assertTrue(browser.contains("fun clearInAppBrowserStorage()"))
        assertTrue(browser.contains("removeAllCookies"))
        assertTrue(browser.contains("deleteAllData"))
    }

    // VA-27: Discover/Learn report WebView occupancy so the
    // scaffold can hide the bottom nav (AppRoot wiring is
    // the coordinator's; the callback contract lives here).
    @Test
    fun webViewOccupancyIsReported() {
        val discover = screen("Discover.kt")
        assertTrue(discover.contains("onWebViewOpenChange"))
        assertTrue(
            discover.contains(
                "onWebViewOpenChange(browsing != null || browsingUrl != null)",
            ),
        )
        val learn = screen("LearnLiveUi.kt")
        assertTrue(learn.contains("onWebViewOpenChange(readingSource != null)"))
    }
}
