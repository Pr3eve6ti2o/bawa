package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Spec 23 Dec 20:41 IST (Bawa): no ≥ on price numbers,
 * unified token page (CELO template), smooth Send (image
 * anatomy), Swap crop fix, News swipe-up reels.
 */
class AnatomySpecTest {

    private fun read(rel: String): String {
        val a = File("src/main")
        val b = File("app/src/main")
        val r = if (a.exists()) a else b
        return File(r, "java/com/bawa/wallet/$rel").readText()
    }

    private fun strings(): String {
        val a = File("src/main")
        val b = File("app/src/main")
        val r = if (a.exists()) a else b
        return File(r, "res/values/strings.xml").readText()
    }

    @Test fun noGreaterEqualOnPriceNumbers() {
        assertEquals("", HomeTotalPolicy.floorPrefix(true, false))
        assertEquals("", HomeTotalPolicy.floorPrefix(true, true))
        assertEquals("", BatchGPolicy.homeTotalPrefix(3, true))
        assertEquals(
            "",
            CoverageHonestyPolicy.figurePrefix(
                CoverageHonestyPolicy.State.INCOMPLETE,
            ),
        )
        // No ≥ string literal in UI/policy sources (comments
        // excluded by scanning quoted literals only).
        val files = listOf(
            "ui/screens/Portfolio.kt", "ui/screens/Accounts.kt",
            "ui/ManageWalletPolicy.kt", "ui/HomeTotalPolicy.kt",
            "ui/BatchGPolicy.kt", "ui/CoverageHonestyPolicy.kt",
        )
        for (f in files) {
            assertFalse(f, read(f).contains("\"≥\""))
        }
        assertFalse(strings().contains("≥"))
        // Honesty survives one tap away, no Partial return.
        assertTrue(
            ManageWalletPolicy.totalExplanation(
                ManageWalletPolicy.TotalState(
                    figureUsd = java.math.BigDecimal.TEN,
                    partial = true, includedAccounts = 1,
                    totalAccounts = 1, unpricedHoldings = 1,
                    includesCurrentNonEvm = true, watchExcluded = false,
                ), 0,
            ).any { it.contains("aren't counted") },
        )
    }

    @Test fun smoothSendAnatomyEvm() {
        val send = read("ui/screens/Send.kt")
        assertTrue(send.contains("R.string.send_title_symbol"))
        assertTrue(send.contains("R.string.send_address_or_domain"))
        assertTrue(send.contains("R.string.send_search_or_enter"))
        assertTrue(send.contains("R.string.send_amount_label"))
        assertTrue(send.contains("R.string.send_amount_placeholder"))
        assertTrue(send.contains("R.string.send_next"))
        assertTrue(send.contains("AppIcons.Users"))
        assertTrue(send.contains("AppIcons.QrCode"))
        assertTrue(send.contains("HouseOutlinedField("))
        // Keypad on tap, hidden at rest.
        assertTrue(send.contains("if (showKeypad && !amountLocked)"))
        // Diagnosis slot + review/swipe intact.
        assertTrue(send.contains("send-recipient-invalid"))
        assertTrue(send.contains("send-review-cta"))
    }

    @Test fun smoothSendAnatomyNonEvm() {
        val nonEvm = read("ui/screens/NonEvm.kt")
        assertEquals(13, Regex("SendRecipientField\\(").findAll(nonEvm).count() - 1)
        assertEquals(13, Regex("SendAmountField\\(").findAll(nonEvm).count() - 1)
        assertEquals(13, Regex("SendFormTitle\\(item\\.symbol\\)").findAll(nonEvm).count())
        assertTrue(nonEvm.contains("R.string.send_next"))
        assertFalse(nonEvm.contains("nonevm_review_send"))
    }

    @Test fun swapKeypadOnTapNoCrop() {
        val swap = read("ui/screens/Swap.kt")
        assertTrue(swap.contains("var showKeypad"))
        assertTrue(swap.contains("if (showKeypad) {"))
        assertTrue(swap.contains("Arrangement.Center"))
        assertTrue(swap.contains("swap-amount-hero"))
        // Chips/slippage 48dp reservation retained.
        assertTrue(swap.contains("swap-slippage-row"))
    }

    @Test fun unifiedTokenPageOrder() {
        val nonEvm = read("ui/screens/NonEvm.kt")
        val price = nonEvm.indexOf("TokenMarketPart.PRICE_CHART")
        val actions = nonEvm.indexOf("nonevm-send-open")
        val position = nonEvm.indexOf("portfolio_your_position")
        val details = nonEvm.indexOf("TokenMarketPart.DETAILS")
        assertTrue(price in 0 until actions)
        assertTrue(actions < position)
        assertTrue(position < details)
        // Tinted wide pills like CELO.
        assertEquals(3, Regex("tinted = true").findAll(nonEvm).count())
    }

    @Test fun newsReelsPagerAndKeyPoints() {
        val learn = read("ui/screens/LearnLiveUi.kt")
        assertTrue(learn.contains("VerticalPager"))
        assertTrue(learn.contains("news-reels-pager"))
        assertTrue(learn.contains("news_key_points"))
        assertTrue(learn.contains("news_swipe_hint"))
        assertFalse(learn.contains("news-reader-list"))
        val feed = read("discover/LearnFeed.kt")
        assertTrue(feed.contains("MAX_SUMMARY_LENGTH = 900"))
        // Key points: own sentences only, short = none.
        val summary = "First sentence here is the lead. " +
            "Second sentence carries a real fact for readers. " +
            "Third sentence adds the market consequence clearly. " +
            "Fourth sentence names what happens next for holders."
        val points = NewsReelsPolicy.keyPoints(summary)
        assertEquals(3, points.size)
        assertTrue(points.all { summary.contains(it) })
        assertTrue(NewsReelsPolicy.keyPoints("Only one. Two.").isEmpty())
    }
}
