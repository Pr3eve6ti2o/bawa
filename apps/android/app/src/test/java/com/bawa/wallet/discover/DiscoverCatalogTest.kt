package com.bawa.wallet.discover

import com.bawa.wallet.chains.Chain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G21: the Discover catalogue policy (GPT-05 §3.1). Search
 * and category filters are local and total; the review window
 * is exactly 90 days (a future-dated review is not current);
 * the bundled entries are internally consistent — canonical
 * hosts match their launch URLs and every listed chain is a
 * built-in this wallet actually supports.
 */
class DiscoverCatalogTest {

    @Test
    fun searchMatchesNameAndHost() {
        assertEquals(listOf("uniswap"), DiscoverCatalog.filter(query = "uniswap", category = null).map { it.id })
        assertEquals(listOf("uniswap"), DiscoverCatalog.filter(query = "app.uniswap", category = null).map { it.id })
        assertEquals(listOf("aave"), DiscoverCatalog.filter(query = "AAVE", category = null).map { it.id })
        assertTrue(DiscoverCatalog.filter(query = "no-such-dapp", category = null).isEmpty())
        assertEquals(DiscoverCatalog.ENTRIES.size, DiscoverCatalog.filter(query = "", category = null).size)
    }

    @Test
    fun categoryFilterNarrows() {
        val lending = DiscoverCatalog.filter(query = "", category = DappCategory.LEND)
        assertEquals(setOf("aave", "compound", "morpho", "spark", "venus"), lending.map { it.id }.toSet())
        val bridges = DiscoverCatalog.filter(query = "", category = DappCategory.BRIDGE)
        assertEquals(listOf("jumper", "across", "stargate"), bridges.map { it.id })
        // Jumper is dual-categorised: it also appears under Swap.
        assertTrue(DiscoverCatalog.filter(query = "", category = DappCategory.SWAP).any { it.id == "jumper" })
    }

    @Test
    fun categoriesPresentCoversAllFour() {
        assertEquals(
            listOf(DappCategory.SWAP, DappCategory.LEND, DappCategory.BRIDGE, DappCategory.TOOLS),
            DiscoverCatalog.categoriesPresent(),
        )
    }

    @Test
    fun reviewWindowIsNinetyDaysInclusive() {
        val entry = DiscoverCatalog.ENTRIES.first()
        val reviewed = entry.lastReviewedEpochDay
        assertTrue(DiscoverCatalog.reviewCurrent(entry, reviewed))
        assertTrue(DiscoverCatalog.reviewCurrent(entry, reviewed + 90))
        assertFalse(DiscoverCatalog.reviewCurrent(entry, reviewed + 91))
        // Clock skew: a review dated in the future is not current.
        assertFalse(DiscoverCatalog.reviewCurrent(entry, reviewed - 1))
    }

    @Test
    fun catalogueEntriesAreConsistent() {
        val builtInIds = Chain.BUILT_INS.map { it.chainId }.toSet()
        for (entry in DiscoverCatalog.ENTRIES) {
            assertTrue("launch URL host for ${entry.id}", entry.launchUrl.startsWith("https://${entry.host}"))
            assertTrue("categories for ${entry.id}", entry.categories.isNotEmpty())
            assertTrue("chains for ${entry.id}", entry.chainIds.isNotEmpty())
            assertTrue("chains built-in for ${entry.id}", entry.chainIds.all { it in builtInIds })
            assertTrue("task for ${entry.id}", entry.task.isNotBlank())
        }
        assertEquals(
            DiscoverCatalog.ENTRIES.size,
            DiscoverCatalog.ENTRIES.map { it.id }.distinct().size,
        )
    }

    @Test
    fun reviewedLabelNamesTheDate() {
        val entry = DiscoverCatalog.ENTRIES.first()
        assertTrue(DiscoverCatalog.reviewedLabel(entry).startsWith("Link reviewed · "))
        assertTrue(DiscoverCatalog.reviewedLabel(entry).contains("2026"))
    }

    @Test
    fun entriesCarryTheBugfixB1Review() {
        // BUGFIX B1 (DSGN-338, 11 Dec 2026): every entry was
        // re-probed from the build VM and carries that review
        // day (20798). EigenLayer stays dropped (app host
        // still HTTP 500; no successor dapp host resolves),
        // and the canonical-host corrections are pinned in
        // the host test below / here for Curve.
        assertEquals(27, DiscoverCatalog.ENTRIES.size)
        for (entry in DiscoverCatalog.ENTRIES) {
            // Aerodrome's review is deliberately expired
            // (batch F): it must not claim the B1 day.
            val expected = if (entry.id == "aerodrome") {
                20798L - DiscoverCatalog.REVIEW_WINDOW_DAYS - 1L
            } else {
                20798L
            }
            assertEquals("review day for ${entry.id}", expected, entry.lastReviewedEpochDay)
        }
        assertEquals(
            "www.curve.finance",
            DiscoverCatalog.ENTRIES.first { it.id == "curve" }.host,
        )
        assertTrue(DiscoverCatalog.ENTRIES.none { it.id.contains("eigen") })
        assertTrue(DiscoverCatalog.ENTRIES.none { it.host.contains("eigen") })
    }

    @Test
    fun dapps2HostsAreTheReviewedCanonicalSet() {
        // The DAPPS2 hosts, pinned explicitly: a host change
        // is a re-review, never an edit that slips through.
        val expected = mapOf(
            "pancake" to "pancake.xyz",
            "cow" to "swap.cow.fi",
            "sushi" to "www.sushi.com",
            "aerodrome" to "aerodrome.finance",
            "gmx" to "app.gmx.io",
            "morpho" to "app.morpho.org",
            "spark" to "app.spark.finance",
            "venus" to "venus.io",
            "across" to "across.to",
            "stargate" to "stargate.finance",
            "rocketpool" to "app.rocketpool.net",
            "safe" to "app.safe.global",
            "snapshot" to "snapshot.box",
            "pendle" to "app.pendle.finance",
            "ethena" to "app.ethena.fi",
            "yearn" to "yearn.fi",
            "polymarket" to "polymarket.com",
            "revoke" to "revoke.cash",
        )
        val byId = DiscoverCatalog.ENTRIES.associateBy { it.id }
        for ((id, host) in expected) {
            assertEquals("host for $id", host, byId.getValue(id).host)
        }
    }

    @Test
    fun catalogueCoversTheOriginalTwelveAndClaimsNoUnshippedChain() {
        // UPSTREAM-DATA Batch 2 (A2): the nineteen new
        // built-ins are NOT covered by any catalogue entry
        // yet — extending coverage needs a per-dapp
        // re-review (a DAPPS3 pass), not a wiring batch's
        // say-so. The pin is therefore: the original twelve
        // stay covered, and no entry claims a chain the
        // wallet does not ship (the "Checked on" line stays
        // honest by omission for the new chains).
        val covered = DiscoverCatalog.ENTRIES.flatMap { it.chainIds }.toSet()
        val originalTwelve = setOf(1L, 8453L, 42161L, 10L, 137L, 56L, 43114L, 59144L, 324L, 534352L, 5000L, 100L)
        assertTrue(covered.containsAll(originalTwelve))
        assertTrue(covered.all { it in Chain.BUILT_INS.map { c -> c.chainId }.toSet() })
    }

    @Test
    fun allEntriesShareTheOneConnectHandoff() {
        // One handoff text for the whole catalogue: no
        // entry may drift into describing its own path. The
        // one text is the honest connect line (CONNECT3H:
        // in-app browser + approval sheet per request).
        assertEquals(1, DiscoverCatalog.ENTRIES.map { it.handoff }.toSet().size)
        assertEquals(
            "Opens in the wallet browser. Connect there — every request needs your approval.",
            DiscoverCatalog.ENTRIES.first().handoff,
        )
    }
}
