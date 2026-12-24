package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave2 finer-details-only (mega 18h): token Market surface
 * keeps important figures; finer rows are one tap deeper in
 * the Details expander, same values, none deleted.
 */
class Wave2FinerDetailsTest {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    @Test
    fun marketFinerRowsBehindExpander() {
        val portfolio = File(root(), "ui/screens/Portfolio.kt").readText()
        val section = portfolio.substringAfter("fun TokenMarketSection(")
            .substringBefore("/** Supply fact rows")
        // Surface groups exist and finer groups exist.
        assertTrue(section.contains("val finerGroups"))
        assertTrue(section.contains("finerGroup {"))
        assertTrue(section.contains("token-market-details"))
        assertTrue(section.contains("HouseDetailsExpander("))
        // Important rows are in surface groups (before first finerGroup
        // that carries ratios): cap/FDV precede the ratio finer group.
        val capIdx = section.indexOf("portfolio_market_cap")
        val ratioIdx = section.indexOf("portfolio_fdv_mcap")
        assertTrue(capIdx in 0 until ratioIdx)
        // No finer fact deleted: every pre-Wave2 row label remains.
        listOf(
            "portfolio_fdv_mcap", "portfolio_liquidity_mcap",
            "portfolio_pool_composition", "portfolio_volume_6h",
            "portfolio_volume_1h", "portfolio_volume_5m",
            "portfolio_volume_liquidity", "portfolio_trades_window",
            "portfolio_buys_sells_window", "portfolio_change_5m",
            "portfolio_change_1h", "portfolio_change_6h",
            "portfolio_pool_age", "portfolio_market_cap",
            "portfolio_pool_liquidity", "portfolio_pool_volume_24h",
            "portfolio_change_24h",
        ).forEach { label ->
            assertTrue(label, section.contains(label))
        }
    }

    @Test
    fun popularFailureSilentWhenFamilyRowsPresent() {
        val search = File(root(), "ui/screens/GlobalSearch.kt").readText()
        assertTrue(
            search.contains(
                "yourTokens.isEmpty() && familyHits.isEmpty()",
            ),
        )
    }
}
