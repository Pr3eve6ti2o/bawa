package com.bawa.wallet.ui

import com.bawa.wallet.en
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * RETEST10H (16 Dec 2026) phase batch: SA-13 hero clip,
 * SA-14 home-row trust fact, SA-15 swipe label/RTL,
 * SA-19 raw Details text, SA-21 daily-cap attempt counting,
 * SA-23 LoadDeadline CancellationException, SA-34 fetch-start
 * freshness stamps. Compose surfaces are source-pinned (the
 * device captures are the coordinator's re-drive); every
 * policy decision is exercised directly.
 */
class Retest10hHeroSwipeErrorTest {

    private fun mainFile(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    // ---- SA-13 ----

    @Test
    fun heroStepsBelowTitleFloorForLongFiguresAtLargeFont() {
        // Long grouped INR at fontScale 2.0: pressure 30.
        assertEquals(
            HeroPricePolicy.Size.COMPACT,
            HeroPricePolicy.size("₹1,23,45,678.90", 2.0f),
        )
        // Extreme figure: pressure 40 -> smallest step.
        assertEquals(
            HeroPricePolicy.Size.SMALL,
            HeroPricePolicy.size("₹1,23,45,678.901234", 2.0f),
        )
        // Ordinary figures unchanged.
        assertEquals(
            HeroPricePolicy.Size.LARGE,
            HeroPricePolicy.size("₹1,400.99", 1.0f),
        )
        assertEquals(
            HeroPricePolicy.Size.MEDIUM,
            HeroPricePolicy.size("₹1,400.99", 2.0f),
        )
        assertEquals(
            HeroPricePolicy.Size.TITLE,
            HeroPricePolicy.size("₹1,23,45,678.9", 2.0f), // pressure 28
        )
    }

    @Test
    fun heroTextWrapsInsteadOfClipping() {
        val src = mainFile("ui/screens/Portfolio.kt")
        // Both hero branches wrap to 2 lines; the only
        // softWrap=false left in the file is the tab label
        // and a text measurer, never the price.
        // Connect3h: ladder lives in HouseKit.heroFigureStyle.
        assertTrue(src.contains("heroFigureStyle(priceText)"))
        assertTrue(src.contains("heroFigureStyle(totalText)"))
        val hero = src.substringAfter("HeroPricePolicy.stackChange")
            .substringBefore("freshness-price")
        assertTrue(hero.contains("maxLines = 2"))
        assertFalse(hero.contains("softWrap = false"))
        assertFalse(hero.contains("maxLines = 1"))
    }

    // ---- SA-14 ----

    @Test
    fun homeRowTrustFactOrderedFirstAndMetadataWraps() {
        val src = mainFile("ui/screens/Portfolio.kt")
        assertTrue(
            src.contains(
                "listOfNotNull(asset.chain.name, disambiguator, priceText)",
            ),
        )
        assertTrue(
            src.contains(
                "listOfNotNull(asset.chain.name, disambiguator, priceSpoken)",
            ),
        )
        // Unified row: price before chain count (0.10.5 anatomy).
        val unified = src.substringAfter("fun UnifiedRowContent")
            .substringBefore("fun UnifiedTokenScreen")
        assertTrue(
            unified.indexOf("priceText,") <
                unified.indexOf("portfolio_chains_count"),
        )
        // Anatomy package (VH-102): metadata is ONE line —
        // the 2-line box was the tall row species.
        val figures = src.substringAfter("fun androidx.compose.foundation.layout.RowScope.HomeAssetFigures")
            .substringBefore("UnifiedRowContent")
        assertTrue(figures.contains("maxLines = 1"))
    }

    // ---- SA-15 ----

    @Test
    fun swipeTravelMirrorsInRtlAndGatesUnchanged() {
        // LTR: physical right = logical travel.
        assertEquals(10f, SwipeConfirmPolicy.logicalDrag(10f, rtl = false), 0f)
        assertEquals(10f, SwipeConfirmPolicy.physicalOffset(10f, rtl = false), 0f)
        // RTL: physical left = logical travel; thumb offset
        // renders leftwards from the right-hand start.
        assertEquals(10f, SwipeConfirmPolicy.logicalDrag(-10f, rtl = true), 0f)
        assertEquals(-10f, SwipeConfirmPolicy.logicalDrag(10f, rtl = true), 0f)
        assertEquals(-10f, SwipeConfirmPolicy.physicalOffset(10f, rtl = true), 0f)
        // Threshold contract untouched.
        assertEquals(0.90f, SwipeConfirmPolicy.COMPLETION_FRACTION, 0f)
        assertTrue(SwipeConfirmPolicy.completes(0.90f))
        assertFalse(SwipeConfirmPolicy.completes(0.89f))
    }

    @Test
    fun swipeLabelStepsDownAndEllipsises() {
        assertFalse(SwipeConfirmPolicy.labelCompact("Swipe to send", 1.0f))
        assertTrue(
            SwipeConfirmPolicy.labelCompact(
                "Swipe to send 0.123456 ETH", 1.0f,
            ),
        )
        assertTrue(SwipeConfirmPolicy.labelCompact("Swipe to send", 2.0f))
        val src = mainFile("ui/screens/SwipeConfirm.kt")
        assertTrue(src.contains("TextOverflow.Ellipsis"))
        assertTrue(src.contains("ChevronLeftOutline"))
        assertTrue(src.contains("LocalLayoutDirection"))
        // Armed gate still controls the gesture detector.
        assertTrue(src.contains("if (armed) {"))
    }

    // ---- SA-19 ----

    @Test
    fun detailsScrubStripsRawMarkers() {
        val corpus = listOf(
            "HTTP 503 from https://base-mainnet.example.com/rpc out of gas",
            "failed to connect to api.opensea.io/203.0.113.7:443 seqno mismatch",
            "java.net.UnknownHostException: rpc.ankr.com",
            "Cosmos broadcast rejected (code 11): out of gas {\"codespace\":\"sdk\"}",
            "status code 429 too many requests",
            "rejected for 0x1111111111111111111111111111111111111111 insufficient funds",
        )
        for (raw in corpus) {
            val out = CleanErrors.details(raw).en()
            assertFalse(out, out.contains("http", ignoreCase = true))
            assertFalse(out, out.contains("503"))
            assertFalse(out, out.contains("429"))
            assertFalse(out, out.contains("opensea"))
            assertFalse(out, out.contains("ankr"))
            assertFalse(out, out.contains("203.0.113.7"))
            assertFalse(out, out.contains("Exception"))
            assertFalse(out, out.contains("{"))
            assertFalse(out, out.contains("0x1111"))
        }
        // The node's plain reason survives.
        assertTrue(
            CleanErrors.details(corpus[3]).en().contains("out of gas"),
        )
        assertTrue(
            CleanErrors.details(corpus[5]).en().contains("insufficient funds"),
        )
    }

    @Test
    fun detailsPlainCopyPassesAndEmptyIsGeneric() {
        val plain = "Not enough ATOM for that amount plus the network fee. " +
            "Lower the amount and try again."
        assertEquals(plain, CleanErrors.details(plain).en())
        assertEquals(
            CleanErrors.GENERIC_DETAILS.en(), CleanErrors.details(null).en(),
        )
        assertEquals(
            CleanErrors.GENERIC_DETAILS.en(), CleanErrors.details("  ").en(),
        )
        assertEquals(
            CleanErrors.GENERIC_DETAILS.en(),
            CleanErrors.details("https://rpc.example.com").en(),
        )
        // Length cap.
        assertTrue(CleanErrors.details("word ".repeat(200)).en().length <= 241)
    }

    @Test
    fun detailsSurfacesUseScrub() {
        for (rel in listOf(
            "ui/screens/Positions.kt", "ui/screens/NonEvmHistory.kt",
        )) {
            val src = mainFile(rel)
            assertTrue(rel, src.contains("CleanErrors.details(errorRaw)"))
            assertFalse(rel, src.contains("errorRaw!!"))
        }
    }

    // ---- SA-21 ----

    @Test
    fun dailyCapCopyStatesAttemptCountingHonestly() {
        assertTrue(
            StepUpPolicy.DAILY_CAP_SUBTITLE.contains(
                "Each confirmed attempt counts",
            ),
        )
        assertTrue(
            StepUpPolicy.DAILY_CAP_SUBTITLE.contains(
                "even if it doesn't go through",
            ),
        )
        assertTrue(
            StepUpPolicy.DAILY_CAP_SUBTITLE.contains(
                "a retry counts again",
            ),
        )
    }

    // ---- SA-23 ----

    @Test
    fun innerCancellationSettlesAsFailureCallerStaysActive() = runBlocking {
        val result = LoadDeadlinePolicy.bounded(5_000) {
            throw CancellationException("inner timeout")
        }
        assertTrue(result.isFailure)
        // Caller coroutine was not cancelled by the block's CE.
        assertEquals(42, async { 42 }.await())
    }

    @Test
    fun callerCancellationStillPropagates() = runBlocking {
        val job = async {
            LoadDeadlinePolicy.bounded(60_000) {
                delay(60_000)
                "never"
            }
        }
        delay(50)
        job.cancel()
        try {
            job.await()
            fail("caller cancellation must propagate")
        } catch (e: CancellationException) {
            // expected
        }
    }

    @Test
    fun boundedSuccessAndFailureUnchanged() = runBlocking {
        assertEquals(
            "ok",
            LoadDeadlinePolicy.bounded(5_000) { "ok" }.getOrNull(),
        )
        assertTrue(
            LoadDeadlinePolicy.bounded(5_000) {
                throw IllegalStateException("boom")
            }.isFailure,
        )
    }

    // ---- SA-34 ----

    @Test
    fun freshnessStampsAreFetchStart() {
        val src = mainFile("ui/WalletViewModel.kt")
        // Token + SPL + native (batch 1) loaders.
        assertEquals(
            3,
            src.split("val fetchStartedAt = System.currentTimeMillis()")
                .size - 1,
        )
        assertEquals(
            2,
            src.split("val fetchedAt = fetchStartedAt").size - 1,
        )
        assertFalse(src.contains("val fetchedAt = System.currentTimeMillis()"))
    }
}
