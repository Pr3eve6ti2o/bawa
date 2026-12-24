package com.bawa.wallet.nft

import com.bawa.wallet.R
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.screens.NftNoticePart
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.screens.nftEffectiveCollections
import com.bawa.wallet.ui.screens.nftPartialNotice
import com.bawa.wallet.ui.screens.nftCoverageDetails
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * Continuation batch 5 (Worker C): DR-04 weighted NFT leg
 * budgets, DR-07 honest naming of the 12 no-route chains,
 * SA-06 snapshot-collection guard. No live network.
 */
class Batch5DataHygieneTest {

    private val owner = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"
    private val contract = "0x1111111111111111111111111111111111111111"

    private fun json(raw: String): JsonObject =
        Json.parseToJsonElement(raw).jsonObject

    private fun blockscoutPage(ids: List<String>, more: Boolean): JsonObject {
        val items = ids.joinToString(",") {
            """{"id":"$it","token":{"address_hash":"$contract",""" +
                """"name":"Seals","symbol":"SEAL","type":"ERC-721"},""" +
                """"metadata":{"name":"Seal $it"}}"""
        }
        val next = if (more) """{"items_count":${ids.size}}""" else "null"
        return json("""{"items":[$items],"next_page_params":$next}""")
    }

    private fun openSeaPage(ids: List<String>): JsonObject {
        val nfts = ids.joinToString(",") {
            """{"contract":"$contract","identifier":"$it",""" +
                """"token_standard":"erc721","collection":"seals"}"""
        }
        return json("""{"nfts":[$nfts],"next":null}""")
    }

    // ---------- DR-04 ----------

    @Test
    fun legBudgetsCoverMeasuredLatency() {
        // Batch4: legs race in parallel with budgets >=
        // measured page-1 latency (Ethereum Blockscout up
        // to 23.9s measured 18 Dec 2026; the old sequential
        // weighted share was 12.5s and timed out unpainted).
        assertEquals(30_000L, NftService.legBudgetMs(NftLeg.BLOCKSCOUT))
        assertTrue(NftService.legBudgetMs(NftLeg.BLOCKSCOUT) > 23_900L)
        assertEquals(15_000L, NftService.legBudgetMs(NftLeg.OPENSEA))
        assertEquals(8_000L, NftService.legBudgetMs(NftLeg.ROUTESCAN))
        assertEquals(12_000L, NftService.legBudgetMs(NftLeg.SOLANA_DAS))
        assertEquals(10_000L, NftService.legBudgetMs(NftLeg.MAGIC_EDEN))
        assertTrue(
            NftService.legBudgetMs(NftLeg.BLOCKSCOUT) <=
                NftService.CHAIN_DEADLINE_MS,
        )
        // Fixture deadlines scale proportionally.
        assertEquals(
            30_000L * 3_500L / 35_000L,
            NftService.legBudgetMs(NftLeg.BLOCKSCOUT, 3_500L),
        )
    }

    @Test
    fun slowBlockscoutCompletesInsideWeightedBudget() = runBlocking {
        // Fixture deadline 3s: equal share would be 1s,
        // weighted Blockscout share is 1.5s. Two 650ms pages
        // (1.3s total) only complete under weighting.
        val pages = AtomicInteger(0)
        val service = NftService(
            openSeaKey = { "test-key|${System.currentTimeMillis()}" },
            openSeaGet = { _, _ -> throw IllegalStateException("mint down") },
            routescanGet = { throw IllegalStateException("rs offline fixture") },
            chainDeadlineMs = 3_000L,
            getJson = {
                delay(650)
                if (pages.incrementAndGet() == 1) {
                    blockscoutPage(listOf("1"), more = true)
                } else {
                    blockscoutPage(listOf("2"), more = false)
                }
            },
        )
        val gallery = service.fetchGallery(Chain.ETHEREUM, owner)
        assertEquals(listOf("1", "2"), gallery.items.map { it.tokenId })
        assertFalse(gallery.truncated)
    }

    @Test
    fun blockscoutTimeoutKeepsPartialTruncatedAndFallbackRuns() = runBlocking {
        // Page 1 paints, page 2 hangs past the weighted
        // budget: the partial survives labelled truncated
        // (never complete) and the fallback leg still runs
        // inside its reserved share.
        val pages = AtomicInteger(0)
        val openSeaCalls = AtomicInteger(0)
        val service = NftService(
            openSeaKey = { "test-key|${System.currentTimeMillis()}" },
            openSeaGet = { _, _ ->
                openSeaCalls.incrementAndGet()
                openSeaPage(listOf("9"))
            },
            routescanGet = { throw IllegalStateException("rs offline fixture") },
            chainDeadlineMs = 3_000L,
            getJson = {
                if (pages.incrementAndGet() == 1) {
                    delay(100)
                    blockscoutPage(listOf("1", "2"), more = true)
                } else {
                    delay(10_000)
                    blockscoutPage(listOf("3"), more = false)
                }
            },
        )
        val painted = mutableListOf<NftGallery>()
        val gallery = service.fetchGallery(Chain.ETHEREUM, owner) {
            painted += it
        }
        assertEquals(1, openSeaCalls.get())
        // Progressive merged paint: sizes never shrink and
        // every interim paint is labelled truncated.
        assertTrue(painted.isNotEmpty())
        assertTrue(painted.all { it.truncated })
        assertEquals(
            painted.map { it.items.size }.sorted(),
            painted.map { it.items.size },
        )
        // Batch4 merged union: Blockscout's painted 1,2 plus
        // OpenSea's 9, honestly labelled truncated (no leg
        // proved the merged set complete).
        assertEquals(
            setOf("1", "2", "9"),
            gallery.items.map { it.tokenId }.toSet(),
        )
        assertTrue(gallery.truncated)
    }

    // ---------- DR-07 ----------

    @Test
    fun unreadableChainsAreExactlyTheElevenWithNoKeylessRoute() {
        val unreadable = NftService.unreadableChains(Chain.BUILT_INS)
        assertEquals(
            // Batch4: robinhood/arc enabled via slug
            // discovery, abstract dropped (not listed).
            listOf(
                59144L, 100L, 480L, 146L, 2741L, 196L,
                9745L, 169L, 204L, 988L, 4217L,
            ),
            unreadable.map { it.chainId },
        )
        assertEquals(18, Chain.BUILT_INS.count { NftService.isReadable(it) })
        assertEquals(29, Chain.BUILT_INS.size)
        // No guessed slug / unproven base was shipped to
        // shrink the list: unverified OpenSea chains stay
        // disabled and every unreadable chain has no base.
        for (chain in unreadable) {
            assertEquals("", chain.blockscoutBase)
            assertFalse(chain.chainId in NftService.OPENSEA_SLUGS)
            assertFalse(chain.chainId in NftService.ROUTESCAN_CHAINS)
        }
        // Unlisted candidates never enable an OpenSea route
        // (some still read via Blockscout/Routescan).
        for (chainId in NftService.OPENSEA_UNVERIFIED_DISABLED) {
            assertFalse(chainId in NftService.OPENSEA_SLUGS)
        }
    }

    @Test
    fun partialNoticeNamesUncheckedChains() {
        // REDO C7: open surface one quiet line; names in Details.
        val names = NftService.unreadableChains(Chain.BUILT_INS).map { it.name }
        assertEquals(
            listOf(NftNoticePart.Text(R.string.collectibles_notice_some_couldnt_load)),
            nftPartialNotice(pending = 0, failed = 0, unavailable = names.size,
                truncated = false, unavailableNames = names),
        )
        assertTrue(names.all { n -> nftCoverageDetails(emptyList(), names, emptyList(), emptyList()).any { it.contains(n) } })
    }

    // ---------- SA-06 ----------

    @Test
    fun effectiveCollectionsNeverForceUnwrapsSnapshot() {
        val item = NftItem(
            chainId = 1, contract = contract, tokenId = "1",
            name = "Seal", imageUrl = null, collectionName = "Seals",
            collectionSymbol = null, tokenType = "ERC-721",
            description = null, attributes = emptyList(),
        )
        val collections = NftService.group(listOf(item))
        val failed = WalletViewModel.NftUiState(
            chainId = 1, error = "Couldn't load",
        )
        // Degraded with an empty (but real) snapshot: the
        // empty snapshot is the honest set, not the state's.
        assertEquals(
            emptyList<NftCollection>(),
            nftEffectiveCollections(failed, emptyList()),
        )
        assertEquals(
            collections,
            nftEffectiveCollections(failed, collections),
        )
        // No snapshot: state's own collections, no crash.
        val loaded = WalletViewModel.NftUiState(
            chainId = 1, collections = collections,
        )
        assertEquals(collections, nftEffectiveCollections(loaded, null))
        assertEquals(
            emptyList<NftCollection>(),
            nftEffectiveCollections(failed, null),
        )
    }
}
