package com.bawa.wallet.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression guard for the missing DApp website icons
 * (14 Dec 2026): every catalogue entry must carry a
 * verified primary icon on its own host/CDN, with its own
 * standard icon paths as fallbacks — never a monogram-only
 * row again, never a third-party icon CDN.
 */
class DappIconsTest {

    @Test
    fun everyEntryHasVerifiedPrimaryIcon() {
        assertEquals(27, DiscoverCatalog.ENTRIES.size)
        for (entry in DiscoverCatalog.ENTRIES) {
            val primary = DappIcons.primary(entry)
            assertTrue("${entry.id} has no primary icon", primary != null)
            assertTrue("${entry.id} primary not https", primary!!.startsWith("https://"))
        }
    }

    @Test
    fun primaryIconsAreOwnHostOrOwnCdn() {
        // Own host, or the site's own CDN subdomain — the
        // allowlist is explicit so a third-party icon
        // service can never slip in unreviewed.
        val ownCdn = mapOf(
            "uniswap" to "cdn.app.uniswap.org",
            "1inch" to "cdn.1inch.io",
            "morpho" to "cdn.morpho.org",
            "pendle" to "pendle.finance",
        )
        for (entry in DiscoverCatalog.ENTRIES) {
            val host = DappIcons.primary(entry)!!
                .removePrefix("https://").substringBefore("/")
            val expected = ownCdn[entry.id] ?: entry.host
            assertEquals("${entry.id} icon host", expected, host)
        }
    }

    @Test
    fun candidatesArePrimaryFirstThenOwnStandardPaths() {
        for (entry in DiscoverCatalog.ENTRIES) {
            val candidates = DappIcons.candidates(entry)
            assertEquals(DappIcons.primary(entry), candidates.first())
            assertTrue(candidates.size >= 4)
            assertEquals(candidates.distinct(), candidates)
            assertTrue(candidates.all { it.startsWith("https://") })
            assertTrue(
                candidates.drop(1).all {
                    it.startsWith("https://${entry.host}/")
                },
            )
        }
    }

    @Test
    fun stageWalkEndsAtMonogram() {
        assertEquals(1, DappIcons.nextStage(0, 3))
        assertEquals(2, DappIcons.nextStage(1, 3))
        assertEquals(-1, DappIcons.nextStage(2, 3))
        assertEquals(-1, DappIcons.nextStage(0, 1))
    }

    @Test
    fun fitIdsAreCatalogueEntries() {
        val ids = DiscoverCatalog.ENTRIES.map { it.id }.toSet()
        assertTrue(ids.containsAll(DappIcons.FIT_IDS))
    }
}
