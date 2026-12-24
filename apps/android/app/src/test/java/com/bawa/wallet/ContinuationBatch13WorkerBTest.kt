package com.bawa.wallet

import com.bawa.wallet.ui.FullyDrawnPolicy
import com.bawa.wallet.ui.Gate
import com.bawa.wallet.ui.HomeRowStability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Continuation batch 13, Worker B (visual): home row
 * reorder-while-updating fix (stable order until settle,
 * batch-12 perf finding), baseline-profile /
 * reportFullyDrawn safe slice, and the hardcoded
 * content-description i18n list closed via existing strings.
 * No strings.xml / policy-i18n (Worker A) files touched,
 * frozen four untouched, no APK.
 */
class ContinuationBatch13WorkerBTest {

    private fun mainFile(path: String): File = listOf(
        File("app/src/main/java/com/bawa/wallet/$path"),
        File("src/main/java/com/bawa/wallet/$path"),
    ).first { it.isFile }

    private fun resFile(path: String): File = listOf(
        File("app/src/main/res/$path"),
        File("src/main/res/$path"),
    ).first { it.isFile }

    // ---------- Home row stability ----------

    @Test
    fun freezeCapturesRefreshStartOrderAndHoldsIt() {
        val start = listOf("eth", "btc", "sol")
        val frozen = HomeRowStability.nextFrozen(start, refreshing = true, frozenIds = null)
        assertEquals(start, frozen)
        // Later publishes during the same refresh never
        // recapture, whatever order values now sort into.
        assertEquals(
            start,
            HomeRowStability.nextFrozen(
                listOf("btc", "sol", "eth"), refreshing = true, frozenIds = frozen,
            ),
        )
    }

    @Test
    fun displayOrderStableWhileValuesResortUnderneath() {
        // The batch-12 drive: APT/BTC swapped under the tap
        // as legs landed. Sorted order flips twice; the
        // displayed order must not move while refreshing.
        val frozen = listOf("eth", "apt", "btc")
        for (sorted in listOf(
            listOf("eth", "apt", "btc"),
            listOf("btc", "eth", "apt"),
            listOf("apt", "btc", "eth"),
        )) {
            assertEquals(
                frozen,
                HomeRowStability.displayOrder(sorted, refreshing = true, frozenIds = frozen),
            )
        }
    }

    @Test
    fun newRowsAppendRemovedRowsDropUnhideReturnsToSlot() {
        val frozen = listOf("eth", "btc", "sol")
        // A newly read chain appends in sorted order; it
        // never inserts into (and shifts) the frozen rows.
        assertEquals(
            listOf("eth", "btc", "sol", "apt", "xrp"),
            HomeRowStability.displayOrder(
                listOf("apt", "eth", "xrp", "btc", "sol"),
                refreshing = true, frozenIds = frozen,
            ),
        )
        // Hidden/removed mid-refresh drops out...
        assertEquals(
            listOf("eth", "sol"),
            HomeRowStability.displayOrder(
                listOf("sol", "eth"), refreshing = true, frozenIds = frozen,
            ),
        )
        // ...and unhiding returns it to its frozen slot.
        assertEquals(
            frozen,
            HomeRowStability.displayOrder(
                listOf("sol", "btc", "eth"), refreshing = true, frozenIds = frozen,
            ),
        )
    }

    @Test
    fun settleReleasesFreezeAndTrueOrderLandsInOneMove() {
        val frozen = listOf("eth", "apt", "btc")
        val settledSorted = listOf("btc", "eth", "apt")
        assertNull(
            HomeRowStability.nextFrozen(settledSorted, refreshing = false, frozenIds = frozen),
        )
        assertEquals(
            settledSorted,
            HomeRowStability.displayOrder(settledSorted, refreshing = false, frozenIds = frozen),
        )
        // No freeze captured (settled throughout) is the
        // plain sorted order, refreshing or not.
        assertEquals(
            settledSorted,
            HomeRowStability.displayOrder(settledSorted, refreshing = true, frozenIds = null),
        )
    }

    @Test
    fun coldLoadWithNoRowsCapturesFirstNonEmptyOrder() {
        // Refresh starts over a skeleton: nothing to freeze
        // yet, and an empty freeze must not stick.
        assertNull(HomeRowStability.nextFrozen(emptyList(), refreshing = true, frozenIds = null))
        val firstRows = listOf("eth", "btc")
        val frozen = HomeRowStability.nextFrozen(firstRows, refreshing = true, frozenIds = null)
        assertEquals(firstRows, frozen)
        // The non-EVM leg landing later appends, not inserts.
        assertEquals(
            listOf("eth", "btc", "sol"),
            HomeRowStability.displayOrder(
                listOf("sol", "eth", "btc"), refreshing = true, frozenIds = frozen,
            ),
        )
    }

    // ---------- reportFullyDrawn safe slice ----------

    @Test
    fun fullyDrawnLockedAndOnboardingReportAsDrawn() {
        // Password-typing time is not app time: the unlock /
        // onboarding surface is the fully drawn initial
        // display, refresh state irrelevant.
        for (gate in listOf(Gate.LOCKED, Gate.NEEDS_WALLET)) {
            assertTrue(FullyDrawnPolicy.shouldReport(gate, refreshing = false, refreshSettled = false))
            assertTrue(FullyDrawnPolicy.shouldReport(gate, refreshing = true, refreshSettled = false))
        }
    }

    @Test
    fun fullyDrawnHomeWaitsForFirstRefreshToSettle() {
        for (gate in listOf(Gate.UNLOCKED, Gate.WATCH)) {
            // Skeleton / Updating… paint is not fully drawn.
            assertFalse(FullyDrawnPolicy.shouldReport(gate, refreshing = true, refreshSettled = false))
            assertFalse(FullyDrawnPolicy.shouldReport(gate, refreshing = false, refreshSettled = false))
            // Still refreshing after an earlier settle: the
            // in-flight figures are not the drawn state.
            assertFalse(FullyDrawnPolicy.shouldReport(gate, refreshing = true, refreshSettled = true))
            // Settled (success stamp or honest failure flag —
            // AppRoot folds both into refreshSettled) reports.
            assertTrue(FullyDrawnPolicy.shouldReport(gate, refreshing = false, refreshSettled = true))
        }
    }

    // ---------- Hardcoded CD i18n list ----------

    @Test
    fun skeletonLoadingCdUsesExistingString() {
        val skeleton = mainFile("ui/screens/Skeleton.kt").readText()
        assertTrue(skeleton.contains("stringResource(R.string.positions_loading)"))
        assertFalse(skeleton.contains("contentDescription = \"Loading\""))
        // The reused string already exists in both locales;
        // no new resource was added for this fix.
        assertTrue(
            resFile("values/strings.xml").readText()
                .contains("<string name=\"positions_loading\">Loading</string>"),
        )
        // BH-S15: English-only catalogue.
    }

    @Test
    fun batch12HardcodedCdListAllResolvesThroughStrings() {
        // The six from batch12-perf.md: Skeleton (this batch)
        // plus the five batch-12 i18n already landed. None of
        // the six files carries a literal contentDescription.
        val expected = mapOf(
            "ui/screens/Skeleton.kt" to "R.string.positions_loading",
            "ui/screens/PullToRefresh.kt" to "R.string.pull_refreshing",
            "ui/screens/HouseKit.kt" to "R.string.house_clear_search",
            "ui/screens/About.kt" to "R.string.about_back",
            "ui/screens/Widgets.kt" to "R.string.widgets_wallet_logo",
            "ui/screens/XpubAddresses.kt" to "R.string.xpub_receive_qr",
        )
        for ((path, key) in expected) {
            val text = mainFile(path).readText()
            assertTrue("$path must use $key", text.contains("stringResource($key)"))
            assertFalse(
                "$path still has a literal contentDescription",
                Regex("contentDescription\\s*=\\s*\"[A-Z]").containsMatchIn(text),
            )
        }
    }

    // ---------- Wiring pins ----------

    @Test
    fun portfolioAndAppRootWiringPins() {
        val portfolio = mainFile("ui/screens/Portfolio.kt").readText()
        assertTrue(portfolio.contains("HomeRowStability.nextFrozen("))
        assertTrue(portfolio.contains("HomeRowStability.displayOrder("))
        // Account switch / explicit re-sort recaptures: the
        // freeze state is keyed on both.
        assertTrue(portfolio.contains("remember(address, effectiveSort)"))
        assertTrue(portfolio.contains("itemsIndexed(displayedMainRows"))

        val appRoot = mainFile("ui/AppRoot.kt").readText()
        assertTrue(appRoot.contains("ReportDrawnWhen {"))
        assertTrue(appRoot.contains("FullyDrawnPolicy.shouldReport("))
        // Baseline-profile install wiring stays as shipped
        // (receiver + profileinstaller); the profile file
        // itself is device-generated, never hand-written.
        val manifest = listOf(
            File("app/src/main/AndroidManifest.xml"),
            File("src/main/AndroidManifest.xml"),
        ).first { it.isFile }.readText()
        assertTrue(manifest.contains("androidx.profileinstaller.ProfileInstallReceiver"))
    }
}
