package com.bawa.wallet.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S5-1: the DApps section's directory model, at the section
 * composition level (DiscoverCatalogTest pins the catalogue's
 * internal consistency; this file pins what the SECTION may
 * claim and how its category surface is composed).
 */
class DappDirectoryModelTest {

    @Test
    fun catalogueSizeIsTheReviewedTwentySeven() {
        // 10 shipped in G21; Balancer was removed by the G21
        // live smoke (BIP-928 wind-down), leaving 9. DAPPS2
        // (7 Dec 2026) added 19 reviewed entries; EigenLayer
        // was dropped at the VM verification gate the same
        // day (app.eigenlayer.xyz served HTTP 500, not the
        // dapp), leaving 27. A silent size change means an
        // entry was added or dropped without review.
        assertEquals(27, DiscoverCatalog.ENTRIES.size)
    }

    @Test
    fun categoriesPresentFollowDeclarationOrder() {
        // The chip row's order is the enum's declaration
        // order, and every declared category is represented
        // in the shipped catalogue (no empty chip, no
        // uncategorised remainder).
        assertEquals(
            DappCategory.entries.toList(),
            DiscoverCatalog.categoriesPresent(),
        )
    }

    @Test
    fun filterCombinesQueryAndCategory() {
        // Jumper is dual-category: it must surface under
        // both Bridge and Swap, and a query narrows within
        // the selected category rather than escaping it.
        val bridge = DiscoverCatalog.filter(query = "", category = DappCategory.BRIDGE)
        assertEquals(listOf("jumper", "across", "stargate"), bridge.map { it.id })
        val swapJumper = DiscoverCatalog.filter(query = "jump", category = DappCategory.SWAP)
        assertEquals(listOf("jumper"), swapJumper.map { it.id })
        val lendJumper = DiscoverCatalog.filter(query = "jump", category = DappCategory.LEND)
        assertTrue(lendJumper.isEmpty())
    }

    @Test
    fun noEntryClaimsVerification() {
        // §3.16's check: no dApp surface ever uses the word
        // Verified. The model is where the claim would enter,
        // so it is pinned here — name, task and handoff of
        // every entry stay claim-free.
        for (entry in DiscoverCatalog.ENTRIES) {
            for (text in listOf(entry.name, entry.task, entry.handoff)) {
                assertFalse(
                    "${entry.id} must not claim verification: $text",
                    text.contains("verif", ignoreCase = true),
                )
            }
        }
        // The one claim the section may make is the review
        // label, in its exact shipped shape.
        assertTrue(
            DiscoverCatalog.reviewedLabel(DiscoverCatalog.ENTRIES.first())
                .startsWith("Link reviewed · "),
        )
    }

    @Test
    fun everyEntryStatesTheApprovalHandoff() {
        // CONNECT3H: entries open in the in-app browser and
        // may connect, but every request needs approval —
        // the handoff must say so, never promise signing.
        for (entry in DiscoverCatalog.ENTRIES) {
            assertTrue(
                "${entry.id} handoff must state the approval limit",
                entry.handoff.contains("every request needs your approval"),
            )
            assertTrue(
                "${entry.id} launch URL must be https",
                entry.launchUrl.startsWith("https://"),
            )
        }
    }
}
