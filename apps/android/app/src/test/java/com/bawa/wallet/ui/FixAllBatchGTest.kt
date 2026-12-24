package com.bawa.wallet.ui

import com.bawa.wallet.discover.LearnFeedService
import com.bawa.wallet.discover.LiveArticle
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.RangeStatsPolicy
import com.bawa.wallet.qr.PaymentLinks
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FIX-ALL Batch G regression pins (bughunt6h BH-010…BH-507).
 * Pure decisions only; screens render these.
 */
class FixAllBatchGTest {

    // BH-018 allocation duplication
    @Test
    fun allocationLabelNeverRepeatsItself() {
        assertEquals("Solana", BatchGPolicy.allocationLabel("Solana", "Solana"))
        assertEquals("Solana", BatchGPolicy.allocationLabel("solana", "Solana"))
        assertEquals(
            "Ethereum · Base",
            BatchGPolicy.allocationLabel("Ethereum", "Base"),
        )
        assertEquals("Base", BatchGPolicy.allocationLabel(null, "Base"))
        assertEquals("Solana", BatchGPolicy.dedupeLabel("Solana · Solana"))
        assertEquals(
            "Ethereum · Base",
            BatchGPolicy.dedupeLabel("Ethereum · Base"),
        )
    }

    @Test
    fun allocationSliceLabelIsDeduped() {
        val result = AllocationPolicy.compute(
            listOf(
                AllocationPolicy.Holding(
                    id = "sol",
                    label = "Solana · Solana",
                    valueUsd = BigDecimal("0.03"),
                ),
            ),
        )
        assertEquals("Solana", result.slices.single().label)
    }

    // BH-020 import CTA / discard
    @Test
    fun importCtaNamesNextStepNotWordCounts() {
        val valid = setOf(12, 15, 18, 21, 24)
        assertEquals("Enter phrase", BatchGPolicy.importCtaBlocker(0, valid))
        assertEquals(
            "Check word count",
            BatchGPolicy.importCtaBlocker(11, valid),
        )
        assertNull(BatchGPolicy.importCtaBlocker(12, valid))
        assertNull(BatchGPolicy.importCtaBlocker(24, valid))
        assertTrue(BatchGPolicy.importBackNeedsConfirm("abandon ability"))
        assertFalse(BatchGPolicy.importBackNeedsConfirm("  "))
    }

    // BH-021 stale errors
    @Test
    fun errorClearsOnEdit() {
        assertNull(BatchGPolicy.errorAfterEdit("Wrong password", edited = true))
        assertEquals(
            "Wrong password",
            BatchGPolicy.errorAfterEdit("Wrong password", edited = false),
        )
    }

    // BH-022 password feedback only; policy stays 8+
    @Test
    fun passwordStrengthIsFeedbackOnly() {
        assertEquals(
            BatchGPolicy.PasswordStrength.TOO_SHORT,
            BatchGPolicy.passwordStrength("short"),
        )
        assertEquals(
            BatchGPolicy.PasswordStrength.WEAK,
            BatchGPolicy.passwordStrength("aaaaaaaa"),
        )
        assertEquals(
            BatchGPolicy.PasswordStrength.STRONG,
            BatchGPolicy.passwordStrength("Correct-Horse-9!Battery"),
        )
        // 8+ remains the only gate: a weak 8-char password
        // with matching confirm still enables the CTA.
        assertTrue(
            BatchGPolicy.passwordCtaEnabled("aaaaaaaa", "aaaaaaaa", false),
        )
        assertFalse(
            BatchGPolicy.passwordCtaEnabled("short", "short", false),
        )
        assertFalse(
            BatchGPolicy.passwordCtaEnabled(
                "longenough1", "longenough2", false,
            ),
        )
        assertEquals(
            "8+ characters",
            BatchGPolicy.passwordCtaBlocker("short", "short"),
        )
        assertEquals(
            "Confirm password",
            BatchGPolicy.passwordCtaBlocker("longenough1", ""),
        )
        assertNull(
            BatchGPolicy.passwordCtaBlocker("longenough1", "longenough1"),
        )
    }

    // BH-115 total floor marker
    @Test
    fun homeTotalPrefixWhileRefreshing() {
        assertEquals("", BatchGPolicy.homeTotalPrefix(0, refreshing = true)) // spec 23 Dec
        assertEquals("", BatchGPolicy.homeTotalPrefix(2, refreshing = false)) // spec 23 Dec
        assertEquals("", BatchGPolicy.homeTotalPrefix(0, refreshing = false))
    }

    // BH-011 MAX feedback + fee tier speed + CTA priority
    @Test
    fun maxAndFeeFeedback() {
        assertEquals(
            "No ETH to send yet",
            BatchGPolicy.maxFeedback(balanceIsZero = true, symbol = "ETH"),
        )
        assertNull(BatchGPolicy.maxFeedback(balanceIsZero = false, symbol = "ETH"))
        assertEquals("Slower", BatchGPolicy.feeTierSpeed("SLOW"))
        assertEquals("Usual speed", BatchGPolicy.feeTierSpeed("STANDARD"))
        assertEquals("Faster", BatchGPolicy.feeTierSpeed("FAST"))
    }

    @Test
    fun sendShortfallOutranksMissingRecipient() {
        assertEquals(
            "Not enough ETH",
            MoneyScreensPolicy.sendCtaLabel(
                hasAsset = true,
                hasRecipient = false,
                amountAboveZero = true,
                shortfallSymbol = "ETH",
            ),
        )
        assertEquals(
            "Enter recipient",
            MoneyScreensPolicy.sendCtaLabel(
                hasAsset = true,
                hasRecipient = false,
                amountAboveZero = false,
                shortfallSymbol = null,
            ),
        )
    }

    // BH-012 SOL payment link + selector order + copy window
    @Test
    fun solPaymentLinkBuilds() {
        val system = "11111111111111111111111111111111"
        assertTrue(PaymentLinks.isValidAddress("SOL", system))
        assertEquals(
            "solana:$system",
            PaymentLinks.build("SOL", system),
        )
        assertEquals(
            "solana:$system?amount=1.5",
            PaymentLinks.build("SOL", system, "1.5"),
        )
        assertNull(PaymentLinks.build("SOL", "not-an-address"))
        assertTrue(BatchGPolicy.COPY_FEEDBACK_MS >= 2_000L)
    }

    @Test
    fun receiveSelectorHeldAndMajorsFirst() {
        val minor = ReceiveAsset.Evm(
            chainId = 999_999L,
            contract = null,
            symbol = "ETH",
            name = "Ether",
            networkName = "Minor",
        )
        val eth = ReceiveAsset.Evm(
            chainId = 1L,
            contract = null,
            symbol = "ETH",
            name = "Ether",
            networkName = "Ethereum",
        )
        val heldToken = ReceiveAsset.Evm(
            chainId = 8453L,
            contract = "0x0000000000000000000000000000000000000001",
            symbol = "DAI",
            name = "Dai",
            networkName = "Base",
            held = true,
        )
        val btc = ReceiveAsset.NonEvm(
            kind = "BTC", mint = null, symbol = "BTC",
            name = "Bitcoin", networkName = "Bitcoin",
        )
        val sol = ReceiveAsset.NonEvm(
            kind = "SOL", mint = null, symbol = "SOL",
            name = "Solana", networkName = "Solana",
        )
        val ordered = ReceiveAssets.order(
            evm = listOf(minor, eth, heldToken),
            nonEvm = listOf(btc, sol),
        )
        assertEquals(5, ordered.size)
        assertEquals(heldToken, ordered[0])
        // Majors (ETH/BTC/SOL) all precede the minor network.
        assertTrue(ordered.indexOf(minor) == ordered.lastIndex)
        assertTrue(ordered.containsAll(listOf(eth, btc, sol)))
    }

    @Test
    fun receiveBackDependsOnChoice() {
        assertEquals(
            BatchGPolicy.ReceiveBack.HOME,
            BatchGPolicy.receiveBack(userChose = false),
        )
        assertEquals(
            BatchGPolicy.ReceiveBack.PICKER,
            BatchGPolicy.receiveBack(userChose = true),
        )
    }

    // BH-012 address grouping has no orphan last chunk
    @Test
    fun groupedAddressBalancesLines() {
        // 42-char BTC-style address: 11 chunks -> 4/4/3,
        // never 5/5/1.
        val address = "bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq"
        val lines = AddressFormat.grouped(address).split("\n")
        val counts = lines.map { it.split(" ").size }
        assertTrue(counts.all { it >= 2 })
        assertEquals(
            AddressFormat.chunks(address).joinToString(" "),
            lines.joinToString(" "),
        )
    }

    // BH-507 blank stats + flat range
    @Test
    fun statValueNeverBlank() {
        assertEquals("—", BatchGPolicy.statValue(null))
        assertEquals("—", BatchGPolicy.statValue("  "))
        assertEquals("$1.2B", BatchGPolicy.statValue(" $1.2B "))
    }

    @Test
    fun flatSeriesHasNoRange() {
        val flat = listOf(
            ChartPoint(1L, BigDecimal("2.16")),
            ChartPoint(2L, BigDecimal("2.16")),
            ChartPoint(3L, BigDecimal("2.16")),
        )
        assertNull(RangeStatsPolicy.extremes(flat, emptyList()))
        val real = listOf(
            ChartPoint(1L, BigDecimal("2.00")),
            ChartPoint(2L, BigDecimal("2.50")),
        )
        val extremes = RangeStatsPolicy.extremes(real, emptyList())
        assertEquals(BigDecimal("2.50"), extremes?.high)
        assertEquals(BigDecimal("2.00"), extremes?.low)
    }

    // BH-113 stale news + same-story dedupe
    @Test
    fun newsStaleness() {
        val now = 1_000_000_000L
        assertFalse(BatchGPolicy.newsIsStale(now - 60_000L, now))
        assertTrue(
            BatchGPolicy.newsIsStale(
                now - BatchGPolicy.NEWS_STALE_MS - 1, now,
            ),
        )
        assertTrue(BatchGPolicy.newsIsStale(null, now))
    }

    @Test
    fun sameStoryReheadlinedDedupes() {
        fun article(id: String, title: String, at: Long) = LiveArticle(
            id = id,
            title = title,
            summary = "",
            source = "Wire $id",
            host = "example.com",
            url = "https://example.com/$id",
            imageUrl = null,
            publishedAtMillis = at,
            category = "News",
        )
        val merged = LearnFeedService.mergeArticles(
            listOf(
                article(
                    "1",
                    "Paribu launches new crypto trading platform in Turkey",
                    300L,
                ),
                article(
                    "2",
                    "Paribu launches crypto trading platform in Turkey",
                    200L,
                ),
                article(
                    "3",
                    "Bitcoin miners report record hash rate this week",
                    100L,
                ),
            ),
            nowMillis = 1_000L,
        )
        assertEquals(listOf("1", "3"), merged.map { it.id })
    }

    // BH-402 worst-combo chrome collapse
    @Test
    fun collapseChromeOnlyAtWorstCombo() {
        assertTrue(
            BatchGPolicy.collapseListChrome(320, 2.0f, keyboardUp = true),
        )
        assertTrue(
            BatchGPolicy.collapseListChrome(411, 2.0f, keyboardUp = true),
        )
        assertFalse(
            BatchGPolicy.collapseListChrome(411, 1.0f, keyboardUp = true),
        )
        assertFalse(
            BatchGPolicy.collapseListChrome(320, 2.0f, keyboardUp = false),
        )
    }
}
