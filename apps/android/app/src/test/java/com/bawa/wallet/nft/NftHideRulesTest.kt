package com.bawa.wallet.nft

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** G20: hide-rule matching (incl. contract scope), the spam
 *  signal, partition buckets, and the prefs encode/decode
 *  round-trip. */
class NftHideRulesTest {

    private fun item(
        tokenId: String = "7",
        contract: String = "0xAAAA000000000000000000000000000000000001",
        name: String? = "Seal #$tokenId",
        imageUrl: String? = "https://example.com/$tokenId.png",
        description: String? = "A seal.",
    ) = NftItem(
        chainId = 1,
        contract = contract,
        tokenId = tokenId,
        name = name,
        imageUrl = imageUrl,
        collectionName = "Seals",
        collectionSymbol = "SEAL",
        tokenType = "ERC-721",
        description = description,
        attributes = emptyList(),
        // DR-06: the unindexed signal is Blockscout-only.
        source = NftLeg.BLOCKSCOUT,
    )

    private fun collection(items: List<NftItem>, name: String? = "Seals", symbol: String? = "SEAL") =
        NftCollection(
            contract = items.first().contract,
            name = name,
            symbol = symbol,
            tokenType = "ERC-721",
            items = items,
            chainId = items.first().chainId,
        )

    @Test
    fun itemRuleMatchesOnlyThatItem() {
        val rules = NftHideRules.addItemHide(emptySet(), item("7"))
        assertTrue(NftHideRules.isHidden(rules, item("7")))
        assertFalse(NftHideRules.isHidden(rules, item("8")))
    }

    @Test
    fun contractRuleMatchesFutureArrivalsAndIsChainScoped() {
        val rules = NftHideRules.addContractHide(emptySet(), item("7"))
        // A token ID that did not exist when the rule was made.
        assertTrue(NftHideRules.isHidden(rules, item("999")))
        // Same contract, different chain: not covered.
        assertFalse(NftHideRules.isHidden(rules, item("999").copy(chainId = 8453)))
        // Contract matching is case-insensitive.
        assertTrue(
            NftHideRules.isHidden(
                rules,
                item("999").copy(contract = "0xaaaa000000000000000000000000000000000001"),
            ),
        )
    }

    @Test
    fun removeForItemClearsItemAndContractRules() {
        var rules = NftHideRules.addItemHide(emptySet(), item("7"))
        rules = NftHideRules.addContractHide(rules, item("8"))
        val cleared = NftHideRules.removeForItem(rules, item("7"))
        assertTrue(cleared.isEmpty())
    }

    @Test
    fun spamSignalNeedsTheFullyUnindexedItem() {
        val bare = item(name = null, imageUrl = null, description = null)
        val unindexed = collection(listOf(bare), name = null, symbol = null)
        assertTrue(NftHideRules.isSuspectedSpam(unindexed, bare))
        // Any one signal present defeats segregation.
        assertFalse(NftHideRules.isSuspectedSpam(collection(listOf(bare), name = null, symbol = "X"), bare))
        assertFalse(NftHideRules.isSuspectedSpam(unindexed, bare.copy(name = "Named")))
        assertFalse(NftHideRules.isSuspectedSpam(unindexed, bare.copy(imageUrl = "https://e.com/a.png")))
        assertFalse(NftHideRules.isSuspectedSpam(unindexed, bare.copy(description = "text")))
        // A named collection's bare item is NOT spam.
        assertFalse(NftHideRules.isSuspectedSpam(collection(listOf(bare)), bare))
    }

    @Test
    fun partitionBucketsAndHiddenWinsOverSpam() {
        val visible = item("1")
        val hidden = item("2")
        val bare = item("3", contract = "0xBBBB000000000000000000000000000000000002",
            name = null, imageUrl = null, description = null)
        val spamCollection = NftCollection(bare.contract, null, null, "ERC-721", listOf(bare), bare.chainId)
        val rules = NftHideRules.addItemHide(emptySet(), hidden)
        val part = NftHideRules.partition(listOf(collection(listOf(visible, hidden)), spamCollection), rules)
        assertEquals(listOf("1"), part.visible.flatMap { it.items }.map { it.tokenId })
        assertEquals(listOf("2"), part.hiddenByYou.flatMap { it.items }.map { it.tokenId })
        assertEquals(listOf("3"), part.suspectedSpam.flatMap { it.items }.map { it.tokenId })
        // Revealed spam returns to visible.
        val revealed = NftHideRules.partition(
            listOf(spamCollection), emptySet(),
            revealedSpam = setOf(NftHideRules.itemKey(bare)),
        )
        assertEquals(1, revealed.visible.sumOf { it.items.size })
        assertEquals(0, revealed.suspectedSpam.sumOf { it.items.size })
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val rules = setOf(
            NftHideKey(1, "0xaaaa000000000000000000000000000000000001", "7"),
            NftHideKey(8453, "0xbbbb000000000000000000000000000000000002", ""),
        )
        assertEquals(rules, NftHideRules.decode(NftHideRules.encode(rules)))
        assertEquals(emptySet<NftHideKey>(), NftHideRules.decode(null))
        assertEquals(emptySet<NftHideKey>(), NftHideRules.decode(""))
        // Malformed lines are dropped, never thrown.
        assertEquals(emptySet<NftHideKey>(), NftHideRules.decode("garbage\n1|only-two"))
    }

    @Test
    fun metadataLessFallbackItemsAreNotSpam() {
        // DR-06: Routescan ownership-only and OpenSea items
        // with no collection name/symbol and no item metadata
        // are the legs' normal shape — visible, not spam.
        // Unknown provenance (legacy snapshot) likewise.
        val bare = item(name = null, imageUrl = null, description = null)
        val unindexed = collection(listOf(bare), name = null, symbol = null)
        for (source in listOf(NftLeg.ROUTESCAN, NftLeg.OPENSEA, null)) {
            val fallback = bare.copy(source = source)
            assertFalse(
                "source=$source",
                NftHideRules.isSuspectedSpam(unindexed, fallback),
            )
            val part = NftHideRules.partition(
                listOf(unindexed.copy(items = listOf(fallback))), emptySet(),
            )
            assertEquals(1, part.visible.sumOf { it.items.size })
            assertEquals(0, part.suspectedSpam.sumOf { it.items.size })
        }
        // Blockscout fully-unindexed still segregates.
        assertTrue(NftHideRules.isSuspectedSpam(unindexed, bare))
    }

    @Test
    fun claimBaitStillSegregatesOnEveryLeg() {
        // DR-06 keeps the explicit claim-bait signal intact
        // even on ownership-only legs.
        val bait = item(
            name = "Visit ethrew.com to claim your reward",
            imageUrl = null, description = null,
        )
        val coll = collection(listOf(bait), name = "ethrew.com", symbol = null)
        for (source in NftLeg.entries + null) {
            assertTrue(
                "source=$source",
                NftHideRules.isSuspectedSpam(coll, bait.copy(source = source)),
            )
        }
    }
}
