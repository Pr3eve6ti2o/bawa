package com.bawa.wallet.prices

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

/**
 * RP2-8: the cross-pair sanity rule. The fixture case is the
 * report's measured one — Linea USDC, whose deepest pair
 * (SyncSwap, $361k) reported $3.10 while the rest of the
 * market clustered at ≈ $1.0016. The rule must rescue that
 * case, leave ordinary deepest-wins behaviour untouched, and
 * never invent a figure.
 */
class PairPriceSanityTest {

    private fun c(price: String, liquidity: String) =
        PairPriceSanity.Candidate(BigDecimal(price), BigDecimal(liquidity))

    @Test
    fun lineaBrokenPoolIsRejectedForTheCluster() {
        val candidates = listOf(
            c("3.10", "361000"), // the broken deepest pair
            c("1.0016", "200000"),
            c("1.0015", "150000"),
            c("1.0017", "120000"),
            c("1.0016", "90000"),
            c("1.0014", "50000"),
        )
        val selected = PairPriceSanity.select(candidates)!!
        // The deepest CLUSTER-consistent pair wins (200k @ 1.0016).
        assertEquals(0, BigDecimal("1.0016").compareTo(selected.price))
        assertEquals(0, BigDecimal("200000").compareTo(selected.liquidityUsd))
    }

    @Test
    fun deepestWinsWhenItAgreesWithTheCluster() {
        val candidates = listOf(
            c("3000.50", "1000000"),
            c("2999.00", "5000000"), // deepest, consistent
            c("2000", "4000000"),
        )
        val selected = PairPriceSanity.select(candidates)!!
        assertEquals(0, BigDecimal("2999.00").compareTo(selected.price))
    }

    @Test
    fun fewerThanThreeCandidatesKeepsDeepestWins() {
        // Two divergent prices: no cluster exists to judge
        // which is wrong, so the pre-RP2 behaviour stands.
        val selected = PairPriceSanity.select(
            listOf(c("1.00", "100"), c("3.00", "200")),
        )!!
        assertEquals(0, BigDecimal("3.00").compareTo(selected.price))
        val single = PairPriceSanity.select(listOf(c("42", "1")))!!
        assertEquals(0, BigDecimal("42").compareTo(single.price))
        assertNull(PairPriceSanity.select(emptyList()))
    }

    @Test
    fun splitClustersPickTheDeepestConsistentPair() {
        // B9D-02: two clusters of two. The depth-weighted
        // median sits in the $1 cluster (its log-depth votes
        // cross half the total first), so the deepest
        // pair — $1.00 at $900k, cluster-consistent — wins.
        // Pre-B9D-02 the unweighted median stranded between the
        // clusters and handed the price to the shallower $9
        // cluster. The winner is always a real pair's own
        // price, never an average of the clusters.
        val candidates = listOf(
            c("1.00", "900000"),
            c("1.01", "800000"),
            c("9.00", "700000"),
            c("9.10", "600000"),
        )
        val selected = PairPriceSanity.select(candidates)!!
        assertEquals(0, BigDecimal("1.00").compareTo(selected.price))
        assertEquals(0, BigDecimal("900000").compareTo(selected.liquidityUsd))
    }

    @Test
    fun genericSelectMapsBackToTheCallersRecords() {
        data class Row(val name: String, val price: BigDecimal, val liq: BigDecimal)
        val rows = listOf(
            Row("broken", BigDecimal("3.10"), BigDecimal("361000")),
            Row("cluster-deep", BigDecimal("1.0016"), BigDecimal("200000")),
            Row("cluster-2", BigDecimal("1.0015"), BigDecimal("150000")),
            Row("cluster-3", BigDecimal("1.0017"), BigDecimal("120000")),
        )
        val selected = PairPriceSanity.select(rows, { it.price }, { it.liq })!!
        assertEquals("cluster-deep", selected.name)
    }
}
