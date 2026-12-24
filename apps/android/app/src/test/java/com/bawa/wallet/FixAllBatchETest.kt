package com.bawa.wallet

import com.bawa.wallet.approvals.ApprovalsService
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.ActivityFacets
import com.bawa.wallet.history.ActivityFeed
import com.bawa.wallet.history.ActivitySearch
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.history.NonEvmActivity
import com.bawa.wallet.nft.MarketListing
import com.bawa.wallet.nft.MarketResult
import com.bawa.wallet.nft.Marketplace
import com.bawa.wallet.nft.NftCollection
import com.bawa.wallet.nft.NftHideRules
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftMarketplacePolicy
import com.bawa.wallet.nonevm.NonEvmHistory
import com.bawa.wallet.nonevm.NonEvmHistoryItem
import com.bawa.wallet.nonevm.NonEvmHistoryParses
import com.bawa.wallet.ui.screens.nftCoverageDetails
import com.bawa.wallet.ui.screens.nftCoverageState
import com.bawa.wallet.ui.screens.nftDefaultTab
import com.bawa.wallet.ui.screens.NftTab
import com.bawa.wallet.ui.screens.nftShowOpenNotice
import com.bawa.wallet.ui.screens.orderedNftItems
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigInteger
import java.time.ZoneId

/**
 * Batch E regression tests: BH-211 approvals, BH-212/213/
 * 214/709 NFT Listed, BH-215/026 detail, BH-216/019/S02/
 * S03/S05 narration+spam, BH-502/220/510/710 Activity,
 * BH-206/207 Networks.
 */
class FixAllBatchETest {

    private fun read(rel: String): String {
        val a = File("src/main")
        val b = File("app/src/main")
        val root = if (a.exists()) a else b
        return File(root, "java/com/bawa/wallet/$rel").readText()
    }

    // ---------- BH-211 approvals ----------

    @Test
    fun approvalChunksCoverWindowExactlyOnce() {
        val chunks = ApprovalsService.chunkRanges(100L, 2_000_100L, 250_000L)
        assertEquals(100L, chunks.first().first)
        assertEquals(2_000_100L, chunks.last().second)
        chunks.zipWithNext().forEach { (a, b) ->
            assertEquals(a.second + 1, b.first)
        }
        assertTrue(chunks.all { it.second - it.first + 1 <= 250_000L })
    }

    @Test
    fun approvalSplitHalvesUntilMinimum() {
        val halves = ApprovalsService.splitRange(0L, 249_999L)!!
        assertEquals(0L, halves.first.first)
        assertEquals(halves.first.second + 1, halves.second.first)
        assertEquals(249_999L, halves.second.second)
        assertNull(ApprovalsService.splitRange(0L, 999L))
        // A full indexer page splits; a short page does not.
        assertTrue(ApprovalsService.indexerPageNeedsSplit(1_000, 0L, 249_999L))
        assertFalse(ApprovalsService.indexerPageNeedsSplit(999, 0L, 249_999L))
        assertFalse(ApprovalsService.indexerPageNeedsSplit(1_000, 0L, 999L))
    }

    @Test
    fun indexerNoLogsEnvelopeIsEmptyNotMalformed() {
        val stringResult = Json.parseToJsonElement(
            """{"status":"0","message":"No logs found","result":"No logs found"}""",
        ).jsonObject
        assertEquals(0, ApprovalsService.parseIndexerResult(stringResult)!!.size)
        val arrayResult = Json.parseToJsonElement(
            """{"status":"1","message":"OK","result":[]}""",
        ).jsonObject
        assertEquals(0, ApprovalsService.parseIndexerResult(arrayResult)!!.size)
        val malformed = Json.parseToJsonElement(
            """{"status":"0","message":"Error","result":"boom"}""",
        ).jsonObject
        assertNull(ApprovalsService.parseIndexerResult(malformed))
    }

    @Test
    fun approvalsLogQueryIsIndexerFirstChunkedAndCapped() {
        val src = read("approvals/ApprovalsService.kt")
        assertTrue(src.contains("indexerLogsChunked"))
        assertTrue(src.contains("rpcLogsAdaptive"))
        assertTrue(src.contains("Semaphore(2)"))
        assertTrue(src.contains("IndexerHttpException"))
    }

    // ---------- BH-212/214/709 Listed ----------

    private fun listing(
        marketplace: Marketplace,
        canConnect: Boolean,
        url: String,
    ) = MarketListing(
        marketplace = marketplace, chainId = 1L, chainName = "Ethereum",
        name = "Bored Ape #1", collectionName = "Bored Ape Yacht Club",
        imageUrl = "https://example.com/a.png", priceText = "5 ETH",
        contract = "0x0000000000000000000000000000000000000001",
        tokenId = "1", seller = null, buyUrl = url,
        canConnectInApp = canConnect,
    )

    @Test
    fun listedChipsAlwaysIncludeOpenSea() {
        assertEquals(
            listOf(Marketplace.OPENSEA, Marketplace.MAGIC_EDEN, Marketplace.GETGEMS),
            NftMarketplacePolicy.chipMarkets(),
        )
        // Search "ape" matches the curated collection when loaded.
        val ape = listing(
            Marketplace.OPENSEA, true, "https://opensea.io/item/ethereum/0x1/1",
        )
        assertEquals(listOf(ape), NftMarketplacePolicy.filter(listOf(ape), "ape"))
    }

    @Test
    fun partialMarketResultIsNeverCached() {
        val ape = listing(
            Marketplace.OPENSEA, true, "https://opensea.io/item/ethereum/0x1/1",
        )
        assertTrue(
            NftMarketplacePolicy.shouldCache(MarketResult(listOf(ape), emptySet())),
        )
        assertFalse(
            NftMarketplacePolicy.shouldCache(
                MarketResult(listOf(ape), setOf(Marketplace.OPENSEA)),
            ),
        )
        assertFalse(
            NftMarketplacePolicy.shouldCache(MarketResult(emptyList(), emptySet())),
        )
    }

    @Test
    fun buyOnlyWhereConnectable() {
        assertEquals(
            NftMarketplacePolicy.BuyKind.BUY_CONNECT,
            NftMarketplacePolicy.buyKind(
                listing(Marketplace.OPENSEA, true, "https://opensea.io/item/ethereum/0x1/1"),
            ),
        )
        assertEquals(
            NftMarketplacePolicy.BuyKind.VIEW_ONLY,
            NftMarketplacePolicy.buyKind(
                listing(Marketplace.MAGIC_EDEN, false, "https://magiceden.io/item-details/x"),
            ),
        )
        // A connectable flag with a disallowed host never buys.
        assertEquals(
            NftMarketplacePolicy.BuyKind.VIEW_ONLY,
            NftMarketplacePolicy.buyKind(
                listing(Marketplace.OPENSEA, true, "https://evil.example/item/1"),
            ),
        )
    }

    // ---------- BH-213 tab restore ----------

    @Test
    fun listedChoiceWinsOverOwnedDefault() {
        assertEquals(
            NftTab.LISTED,
            nftDefaultTab(
                visibleOwned = 5, settled = true, cleanEmpty = false,
                listingsAvailable = true, userChose = NftTab.LISTED,
            ),
        )
        val src = read("ui/screens/Collectibles.kt")
        assertTrue(src.contains("rememberSaveable(accountKey)"))
        assertTrue(src.contains("userChoseTabName"))
    }

    // ---------- BH-215/026 detail ----------

    @Test
    fun detailNameOnceAndUnsupportedUpTop() {
        val src = read("ui/screens/Collectibles.kt")
        assertFalse(src.contains("name hero + collection muted"))
        assertTrue(src.contains("nft-send-unsupported"))
        val address = read("ui/screens/AddressBlock.kt")
        assertTrue(address.contains("clearAndSetSemantics { contentDescription = address }"))
    }

    // ---------- BH-216/019/S02/S03 spam + narration ----------

    private fun nft(name: String, collection: String? = null) = NftItem(
        chainId = 1L, contract = "0xabc", tokenId = name,
        name = name, imageUrl = "https://example.com/a.png",
        collectionName = collection, collectionSymbol = null,
        tokenType = "ERC-721", description = null,
        attributes = emptyList(),
    )

    @Test
    fun moneyBaitDomainSpamSegregates() {
        val spam = nft("1600\$ Random Ticket TAKESAGA.com")
        val collection = NftCollection(
            "0xabc", "1600\$ Random Ticket TAKESAGA.com", null,
            "ERC-721", listOf(spam), 1L,
        )
        assertTrue(NftHideRules.isClaimBait(collection, spam))
        assertTrue(NftHideRules.isSuspectedSpam(collection, spam))
        // Domain alone (no bait, no money) stays visible.
        val legit = nft("Seal example.com")
        val legitCollection = NftCollection(
            "0xdef", "Seals", null, "ERC-721", listOf(legit), 1L,
        )
        assertFalse(NftHideRules.isClaimBait(legitCollection, legit))
    }

    @Test
    fun domainNamesNeverLeadGallery() {
        val spam = nft("1600\$ Random Ticket TAKESAGA.com")
        val real = nft("Harbour Seal #1", "Harbour Seals")
        val ordered = orderedNftItems(
            listOf(
                NftCollection("0xabc", spam.name, null, "ERC-721", listOf(spam), 1L),
                NftCollection("0xdef", "Harbour Seals", null, "ERC-721", listOf(real), 1L),
            ),
        )
        assertEquals(real, ordered.first())
    }

    @Test
    fun openNoticeOnlyForActionableFailure() {
        // Permanent no-route / pending: no open narration.
        assertFalse(nftShowOpenNotice(failed = 0, hiddenCount = 0, visibleCount = 19))
        assertFalse(nftShowOpenNotice(failed = 0, hiddenCount = 3, visibleCount = 5))
        assertFalse(nftShowOpenNotice(failed = 1, hiddenCount = 0, visibleCount = 5))
        assertTrue(nftShowOpenNotice(failed = 1, hiddenCount = 0, visibleCount = 0))
        assertTrue(nftShowOpenNotice(failed = 0, hiddenCount = 3, visibleCount = 0))
        // Coverage policy wired; Details names the chains.
        assertEquals(
            com.bawa.wallet.ui.CoverageHonestyPolicy.State.INCOMPLETE,
            nftCoverageState(0, 0, 12, false, 19),
        )
        assertTrue(
            nftCoverageDetails(emptyList(), listOf("Linea"), emptyList(), emptyList())
                .any { it.contains("Linea") },
        )
        val src = read("ui/screens/Collectibles.kt")
        assertFalse(src.contains("collectibles_no_match_on_checked, query"))
        assertTrue(src.contains("nft-coverage-details"))
    }

    // ---------- BH-502/220/510/710 Activity ----------

    private fun historyItem(
        hash: String = "0xhash",
        ts: Long? = 1_700_000_000_000L,
        direction: Direction = Direction.OUT,
        value: String = "0",
        token: Boolean = false,
        symbol: String? = null,
        decimals: Int? = null,
        contract: String? = null,
    ) = HistoryItem(
        chainId = 1L, hash = hash, timestampMillis = ts,
        direction = direction, counterparty = "0xabc",
        valueRaw = value, feeWei = null, status = "ok",
        method = null, isTokenTransfer = token,
        tokenContract = contract, tokenSymbol = symbol,
        tokenDecimals = decimals, pending = false,
    )

    @Test
    fun blankSymbolIsUnknownNotTitleless() {
        val item = historyItem(token = true, symbol = "", contract = "0xDAI")
        assertEquals("ERC-20", ActivityFeed.symbolFor(item, Chain.ETHEREUM))
        val meta = mapOf(
            ActivityFeed.tokenMetaKey(1L, "0xDAI") to
                ActivityFeed.TokenMeta("DAI", 18),
        )
        assertEquals("DAI", ActivityFeed.resolveSymbol(item, Chain.ETHEREUM, meta))
        assertEquals(18, ActivityFeed.resolveDecimals(item, Chain.ETHEREUM, meta))
    }

    @Test
    fun sameHashNativeZeroLegDedupesAgainstTokenRow() {
        val native = FeedEntry(historyItem(value = "0"), Chain.ETHEREUM, null)
        val token = FeedEntry(
            historyItem(
                value = "500", token = true, symbol = "DAI",
                decimals = 18, contract = "0xDAI",
            ),
            Chain.ETHEREUM, null,
        )
        assertEquals(listOf(token), ActivityFeed.dedupeEntries(listOf(native, token)))
        assertEquals(
            listOf(token),
            ActivityFeed.dedupeEntries(listOf(token, token)),
        )
    }

    @Test
    fun feedOrderIsNewestFirstAcrossDays() {
        val day = 86_400_000L
        val base = 1_700_000_000_000L
        val section = ChainFeedSection(
            Chain.ETHEREUM, ChainLoadStatus.LOADED,
            listOf(
                historyItem("0xold", base, value = "1"),
                historyItem("0xnew", base + 2 * day, value = "1"),
                historyItem("0xmid", base + day, value = "1"),
            ),
        )
        val model = ActivityFeed.build(
            listOf(section), emptyMap(), base + 3 * day, ZoneId.of("UTC"),
        )
        val hashes = model.days.flatMap { it.entries }.map { it.item.hash }
        assertEquals(listOf("0xnew", "0xmid", "0xold"), hashes)
    }

    @Test
    fun activitySearchMatchesChainSymbolAndContract() {
        val entry = FeedEntry(
            historyItem(token = true, symbol = "DAI", contract = "0x6B1754"),
            Chain.ETHEREUM, null,
        )
        assertTrue(
            ActivitySearch.matches(entry, "eth", ActivityFacets.EMPTY, emptyMap()),
        )
        assertTrue(
            ActivitySearch.matches(entry, "6b1754", ActivityFacets.EMPTY, emptyMap()),
        )
    }

    @Test
    fun nonEvmKindsHaveSentinelsAndReaders() {
        assertEquals(-1L, NonEvmActivity.chainIdFor("BTC"))
        assertEquals(-2L, NonEvmActivity.chainIdFor("SOL"))
        assertEquals(-21L, NonEvmActivity.chainIdFor("XRP"))
        assertEquals(-22L, NonEvmActivity.chainIdFor("NEAR"))
        assertTrue(NonEvmActivity.hasReader("BTC"))
        assertTrue(NonEvmActivity.hasReader("SOL"))
        assertTrue(NonEvmActivity.hasReader("XRP"))
        // NEAR has no keyless reader: named unavailable.
        assertFalse(NonEvmActivity.hasReader("NEAR"))
        assertTrue("SOL" in NonEvmHistory.KINDS)
        val chain = NonEvmActivity.chainFor("XRP", "XRP Ledger", "XRP", 6)!!
        assertEquals(
            ChainLoadStatus.UNAVAILABLE,
            NonEvmActivity.unavailableSection(
                NonEvmActivity.chainFor("NEAR", "NEAR", "NEAR", 24)!!,
            ).status,
        )
        val sent = NonEvmActivity.toHistoryItem(
            chain.chainId,
            NonEvmHistoryItem("HASH", 1L, BigInteger("-5000000"), "rDest", "Confirmed"),
        )
        assertEquals(Direction.OUT, sent.direction)
        assertEquals("5000000", sent.valueRaw)
        val unknown = NonEvmActivity.toHistoryItem(
            chain.chainId,
            NonEvmHistoryItem("HASH2", 1L, null, null, "Confirmed"),
        )
        assertEquals("Transaction", ActivityFeed.rowVerb(unknown))
    }

    @Test
    fun xrpAndSolanaParses() {
        val xrp = Json.parseToJsonElement(
            """{"result":{"transactions":[{"tx":{"Account":"rMe",""" +
                """"Destination":"rDest","Amount":"5000000","date":800000000,""" +
                """"hash":"ABC","TransactionType":"Payment"},""" +
                """"meta":{"TransactionResult":"tesSUCCESS"}}]}}""",
        ).jsonObject
        val items = NonEvmHistoryParses.parseXrpAccountTx(xrp, "rMe")
        assertEquals(1, items.size)
        assertEquals(BigInteger("-5000000"), items[0].amountRaw)
        assertEquals((800_000_000L + 946_684_800L) * 1000, items[0].timestampMillis)
        val unfunded = Json.parseToJsonElement(
            """{"result":{"error":"actNotFound"}}""",
        ).jsonObject
        assertTrue(NonEvmHistoryParses.parseXrpAccountTx(unfunded, "rMe").isEmpty())

        val sigs = Json.parseToJsonElement(
            """{"result":[{"signature":"sig1","blockTime":1700000000,"err":null}]}""",
        ).jsonObject
        val parsed = NonEvmHistoryParses.parseSolanaSignatures(sigs)
        assertEquals("sig1", parsed[0].hash)
        val tx = Json.parseToJsonElement(
            """{"result":{"blockTime":1700000000,"meta":{"preBalances":[1000,0],""" +
                """"postBalances":[400,600]},"transaction":{"message":{"accountKeys":""" +
                """[{"pubkey":"Me111"},{"pubkey":"Dest"}]}}}}""",
        ).jsonObject
        val withAmount = NonEvmHistoryParses.parseSolanaTransaction(tx, "Me111", parsed[0])
        assertEquals(BigInteger("-600"), withAmount.amountRaw)
    }

    @Test
    fun activityDetailFactsOpenAndBackLabelHonest() {
        val src = read("ui/screens/Activity.kt")
        assertTrue(src.contains("initiallyExpanded = true"))
        assertTrue(src.contains("R.string.common_back"))
        assertFalse(src.contains("activityRowsDustLast(ActivityFeed.rowsFor"))
    }

    // ---------- BH-206/207 Networks ----------

    @Test
    fun networksSearchFiltersWholePageAndRpcDiagnosesInline() {
        val settings = read("ui/screens/Settings.kt")
        assertTrue(settings.contains("if (netQuery.isNotBlank()) return"))
        assertTrue(settings.contains("rpc-overrides-hint"))
        assertTrue(settings.contains("rpc-override-error-"))
        assertTrue(settings.contains("rpc-override-message-"))
        assertTrue(settings.contains("imePadding()"))
        val picker = read("ui/screens/ChainDirectoryPicker.kt")
        assertTrue(picker.contains("if (query.isBlank()) emptyList()"))
    }
}
