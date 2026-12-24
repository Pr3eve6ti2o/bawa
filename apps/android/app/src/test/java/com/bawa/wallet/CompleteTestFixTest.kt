package com.bawa.wallet

import com.bawa.wallet.prices.PriceService
import com.bawa.wallet.qr.ScanRoute
import com.bawa.wallet.qr.ScanRouting
import com.bawa.wallet.ui.CleanErrors
import com.bawa.wallet.ui.NumberTweenPolicy
import java.io.File
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Complete test 18 Dec 2026: homepage regression vs 0.10.5
 * (Bawa phone verdict) + static-audit fixes. */
class CompleteTestFixTest {

    private fun file(path: String): File = listOf(
        File(path), File(path.removePrefix("app/")),
    ).first { it.exists() }

    @Test
    fun homeValuesRightEdgeAndWidePillActions() {
        val portfolio = file(
            "app/src/main/java/com/bawa/wallet/ui/screens/Portfolio.kt",
        ).readText()
        val figures = portfolio.substringAfter("fun androidx.compose.foundation.layout.RowScope.HomeAssetFigures")
            .substringBefore("fun UnifiedRowContent")
        // Anatomy: quantity Text weights fill=false INSIDE
        // the reserved figures column (ellipsis, VH-107);
        // the column itself must not weight (mid-screen).
        assertFalse(
            "mid-screen value column returned",
            figures.contains("Modifier.weight(1f, fill = false).align"),
        )
        assertTrue(portfolio.split("widePill = true").size - 1 >= 8)
        assertTrue(portfolio.contains("Mascot(SizeTokens.EmptyArtSmall)"))
        val strings = file("app/src/main/res/values/strings.xml").readText()
        assertTrue(strings.contains("<string name=\"home_deposit\">Receive</string>")) // BH-025
    }

    @Test
    fun largePriceCorrectionSnapsNeverTweens() {
        assertEquals(
            NumberTweenPolicy.Decision.SNAP,
            NumberTweenPolicy.decide(
                BigDecimal("219.79"), BigDecimal("0.0487"),
                subjectChanged = false, masked = false, animatorScale = 1f,
            ),
        )
        assertEquals(
            NumberTweenPolicy.Decision.TWEEN,
            NumberTweenPolicy.decide(
                BigDecimal("100"), BigDecimal("110"),
                subjectChanged = false, masked = false, animatorScale = 1f,
            ),
        )
    }

    @Test
    fun englishOnlyResourcesInApk() {
        val gradle = file("app/build.gradle.kts").readText()
        assertTrue(gradle.contains("resConfigs(\"en\")"))
    }

    @Test
    fun legacyChainQrRefusedHonestly() {
        val addr = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
        for (id in listOf(80094L, 250L)) {
            val route = ScanRouting.classify("$addr@eip155:$id") { _, _ -> null }
            assertTrue(
                "legacy $id must refuse, was $route",
                route is ScanRoute.Unsupported,
            )
        }
    }

    @Test
    fun brokenPoolPriceReconciledToGeckoTerminal() {
        // Measured live: DexScreener CELO $218.64 single
        // inverted pool vs GT $0.0475.
        assertEquals(
            BigDecimal("0.0475"),
            PriceService.reconciledPrice(BigDecimal("218.64"), BigDecimal("0.0475")),
        )
        assertEquals(
            BigDecimal("100"),
            PriceService.reconciledPrice(BigDecimal("100"), BigDecimal("101")),
        )
    }

    @Test
    fun scanRefusalsHonestAndCustomChainsDeduped() {
        val pk = ScanRouting.classify("a".repeat(64))
        assertTrue(pk is ScanRoute.Unsupported)
        assertFalse((pk as ScanRoute.Unsupported).reason.contains("sweep", true))
        val spl = ScanRouting.classify(
            "solana:11111111111111111111111111111111?amount=1&spl-token=EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
        )
        assertTrue(spl is ScanRoute.Unsupported)
        val c = com.bawa.wallet.chains.Chain.BUILT_INS.first()
        val custom = c.copy(chainId = 999999L, name = "Dup")
        com.bawa.wallet.chains.Chain.installCustoms(listOf(custom, custom))
        assertEquals(1, com.bawa.wallet.chains.Chain.customs.size)
        com.bawa.wallet.chains.Chain.installCustoms(emptyList())
    }

    @Test
    fun providerNamesScrubbedFromDetails() {
        for (name in listOf("Alchemy", "Infura", "dRPC", "PublicNode", "Etherscan")) {
            val details = CleanErrors.details("$name rate limit exceeded").toString()
            assertFalse("$name leaked: $details", details.contains(name, true))
        }
    }
}
