package com.bawa.wallet.nft

import android.content.SharedPreferences
import com.bawa.wallet.R
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.screens.NftNoticePart
import com.bawa.wallet.ui.screens.nftHiddenMatchCount
import com.bawa.wallet.ui.screens.nftPartialNotice
import com.bawa.wallet.ui.screens.nftCoverageDetails
import com.bawa.wallet.ui.screens.orderedNftItems
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException
import java.math.BigInteger
import java.util.concurrent.atomic.AtomicInteger

/**
 * Batch4 NFT permanent fix (minor12h item 6, auditC):
 * parallel legs + merged progressive paint, budgets >=
 * measured latency, slug discovery, Solana DAS/Magic Eden,
 * shape validation, truncated-body retry, enrichment,
 * image fallback chain, ordering, snapshot provisional,
 * honest partial naming. No live network.
 */
class NftBatch4Test {

    private val owner = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"
    private val contract = "0x1111111111111111111111111111111111111111"

    private fun json(raw: String): JsonObject =
        Json.parseToJsonElement(raw).jsonObject

    private fun bsPage(ids: List<String>, named: Boolean = true): JsonObject {
        val items = ids.joinToString(",") {
            val meta = if (named) {
                """"metadata":{"name":"Seal $it","image":"https://example.com/$it.png"}"""
            } else {
                """"metadata":null"""
            }
            """{"id":"$it","token":{"address_hash":"$contract",""" +
                """"name":"Seals","symbol":"SEAL","type":"ERC-721"},$meta}"""
        }
        return json("""{"items":[$items],"next_page_params":null}""")
    }

    private fun rsPage(ids: List<String>): JsonObject {
        val items = ids.joinToString(",") {
            """{"tokenAddress":"$contract","tokenId":"$it",""" +
                """"collectionName":"Seals","collectionSymbol":"SEAL"}"""
        }
        return json("""{"items":[$items]}""")
    }

    // ---------- parallel race + merge ----------

    @Test
    fun routescanPaintsFirstThenBlockscoutUpgradesInPlace() = runBlocking {
        val painted = mutableListOf<NftGallery>()
        val service = NftService(
            openSeaKey = { null },
            mintOpenSeaKey = { throw IllegalStateException("mint down") },
            routescanGet = { url ->
                if ("erc721" in url) rsPage(listOf("1", "2")) else rsPage(emptyList())
            },
            getJson = { delay(300); bsPage(listOf("1", "2")) },
            sleepMs = { },
        )
        val gallery = service.fetchGallery(Chain.ETHEREUM, owner) {
            painted += it
        }
        // First paint is the fast ownership page (no art)…
        assertTrue(painted.isNotEmpty())
        assertTrue(painted.first().items.all { it.imageUrl == null })
        // …settled gallery is the named/art merge, complete
        // (Blockscout proved the merged set), never shrunk.
        assertEquals(2, gallery.items.size)
        assertTrue(gallery.items.all { it.imageUrl != null })
        assertTrue(gallery.items.all { it.name != null })
        assertFalse(gallery.truncated)
        assertTrue(painted.all { it.items.size == 2 })
    }

    @Test
    fun completeOpenSeaWinsAndCancelsSlowBlockscout() = runBlocking {
        val bsCancelled = AtomicInteger(0)
        val service = NftService(
            openSeaKey = { "k|${System.currentTimeMillis()}" },
            openSeaGet = { _, _ ->
                json(
                    """{"nfts":[{"contract":"$contract","identifier":"7",""" +
                        """"token_standard":"erc721","collection":"seals",""" +
                        """"name":"Seal 7"}],"next":null}""",
                )
            },
            routescanGet = { throw IllegalStateException("rs down") },
            getJson = {
                try {
                    delay(60_000)
                    bsPage(listOf("1"))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    bsCancelled.incrementAndGet()
                    throw e
                }
            },
            sleepMs = { },
        )
        val started = System.currentTimeMillis()
        val gallery = service.fetchGallery(Chain.ETHEREUM, owner)
        val elapsed = System.currentTimeMillis() - started
        assertEquals(listOf("7"), gallery.items.map { it.tokenId })
        assertFalse(gallery.truncated)
        assertTrue("race must not wait for slow leg: ${elapsed}ms", elapsed < 5_000)
        delay(100)
        assertTrue(bsCancelled.get() >= 1)
    }

    @Test
    fun allLegsFailIsErrorNotEmpty() = runBlocking {
        val service = NftService(
            getJson = { throw IllegalStateException("down") },
            sleepMs = { },
        )
        val error = runCatching { service.fetchGallery(Chain.ZKSYNC, owner) }
            .exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertFalse(error is NftUnavailableException)
    }

    // ---------- slug discovery ----------

    @Test
    fun slugDiscoveryEnablesListedDropsUnlisted() {
        val listed = setOf(
            "ethereum", "base", "robinhood", "arc", "solana", "polygon",
        )
        val slugs = NftService.slugsFromListed(listed)!!
        assertEquals("robinhood", slugs[4663L])
        assertEquals("arc", slugs[5042L])
        assertNull(slugs[2741L]) // abstract unlisted -> dropped
        assertNull(NftService.slugsFromListed(setOf("ethereum")))
        // Bundled fallback matches the 18 Dec measured list.
        assertEquals("robinhood", NftService.OPENSEA_SLUGS[4663L])
        assertEquals("arc", NftService.OPENSEA_SLUGS[5042L])
        assertNull(NftService.OPENSEA_SLUGS[2741L])
        assertEquals(18, Chain.BUILT_INS.count { NftService.isReadable(it) })
        assertEquals(11, NftService.unreadableChains(Chain.BUILT_INS).size)
    }

    @Test
    fun slugDiscoveryRefreshCachesAndKeepsRoutesOnGarbage() = runBlocking {
        var cache: String? = null
        var discoveries = 0
        val service = NftService(
            slugDiscovery = {
                discoveries++
                setOf("ethereum", "base", "linea", "polygon", "bsc", "sei")
            },
            loadSlugCache = { cache },
            saveSlugCache = { cache = it },
            getJson = { throw AssertionError("unused") },
        )
        service.refreshSlugs()
        assertEquals(1, discoveries)
        assertEquals("linea", service.currentSlugs()[59144L])
        assertNull(service.currentSlugs()[4663L])
        assertTrue(cache!!.contains("linea"))
        // Fresh cache: no second discovery inside the TTL.
        service.refreshSlugs()
        assertEquals(1, discoveries)
        // Garbage discovery keeps previous routes.
        val garbage = NftService(
            slugDiscovery = { setOf("ethereum") },
            getJson = { throw AssertionError("unused") },
        )
        garbage.refreshSlugs()
        assertEquals(NftService.OPENSEA_SLUGS, garbage.currentSlugs())
    }

    @Test
    fun parseChainsResponseShape() {
        val root = Json.parseToJsonElement(
            """{"chains":[{"chain":"ethereum"},{"chain":"robinhood"}]}""",
        )
        assertEquals(
            setOf("ethereum", "robinhood"),
            NftService.parseOpenSeaChainSlugs(root),
        )
        val error = runCatching {
            NftService.parseOpenSeaChainSlugs(json("""{"nope":1}"""))
        }.exceptionOrNull()
        assertTrue(error is NftShapeException)
    }

    // ---------- shape validation / dropped ----------

    @Test
    fun shapeChangedEnvelopesAreLegFailures() {
        for (parse in listOf<() -> Any>(
            { NftService.parse(json("""{"error":"oops"}"""), 1) },
            { NftService.parseOpenSea(json("""{"message":"bad"}"""), 8453) },
            { NftService.parseRoutescan(json("""{}"""), 5000, false) },
            { NftService.parseDasPage(json("""{"error":{"code":-1}}""")) },
            { NftService.parseMagicEdenPage(json("""{"tokens":[]}""")) },
        )) {
            val error = runCatching { parse() }.exceptionOrNull()
            assertTrue("$error", error is NftShapeException)
        }
        // A genuinely empty array is a complete empty page.
        assertEquals(0, NftService.parse(json("""{"items":[]}"""), 1).size)
    }

    @Test
    fun droppedItemsCountTowardTruncated() = runBlocking {
        val page = json(
            """{"items":[{"id":"1","token":{"address_hash":"$contract",""" +
                """"name":"Seals","type":"ERC-721"},"metadata":{"name":"A"}},""" +
                """{"id":"2","token":null,"metadata":null}],""" +
                """"next_page_params":null}""",
        )
        assertEquals(1, NftService.parsePage(page, 324).dropped)
        val service = NftService(getJson = { page }, sleepMs = { })
        val gallery = service.fetchGallery(Chain.ZKSYNC, owner)
        assertEquals(1, gallery.items.size)
        assertTrue(gallery.truncated)
    }

    // ---------- truncated-body retry ----------

    @Test
    fun truncatedBodyRetriesWithFreshAttempts() = runBlocking {
        val calls = AtomicInteger(0)
        val service = NftService(
            getJson = {
                if (calls.incrementAndGet() < 3) {
                    throw EOFException("unexpected end of stream")
                }
                bsPage(listOf("1"))
            },
            sleepMs = { },
        )
        val gallery = service.fetchGallery(Chain.ZKSYNC, owner)
        assertEquals(1, gallery.items.size)
        assertEquals(3, calls.get())
        assertTrue(NftService.isTruncatedBody(EOFException("x")))
        assertFalse(
            NftService.isTruncatedBody(
                NftHttpException(403, null, "Blockscout HTTP 403"),
            ),
        )
    }

    @Test
    fun forbiddenNeverRetries() = runBlocking {
        val calls = AtomicInteger(0)
        val service = NftService(
            getJson = {
                calls.incrementAndGet()
                throw NftHttpException(403, null, "Blockscout HTTP 403")
            },
            sleepMs = { },
        )
        runCatching { service.fetchGallery(Chain.ZKSYNC, owner) }
        assertEquals(1, calls.get())
    }

    // ---------- Solana ----------

    private fun dasPage(): JsonObject = json(
        """{"result":{"total":3,"items":[
          {"id":"MintA","interface":"V1_NFT","content":{
            "metadata":{"name":"Mad #1","description":"d",
              "attributes":[{"trait_type":"Fur","value":"Gold"}]},
            "links":{"image":"https://example.com/a.png"}},
            "grouping":[{"group_key":"collection","group_value":"CollA"}],
            "collection_metadata":{"name":"Mad Lads"}},
          {"id":"MintB","interface":"MplBubblegumV2","content":{
            "metadata":{"name":"Compressed #2"},
            "files":[{"uri":"ipfs://bafyimg"}]},
            "compression":{"compressed":true}},
          {"id":"MintC","interface":"FungibleToken","content":{
            "metadata":{"name":"Coin"}}}
        ]}}""",
    )

    private fun mePage(): JsonObject = json(
        """{"unused":true}""",
    )

    @Test
    fun dasParseFiltersFungibleKeepsCompressed() {
        val page = NftService.parseDasPage(dasPage())
        assertEquals(3, page.total)
        assertEquals(listOf("MintA", "MintB"), page.items.map { it.tokenId })
        assertEquals("Mad Lads", page.items[0].collectionName)
        assertEquals("Gold", page.items[0].attributes[0].value)
        assertEquals("Compressed NFT", page.items[1].tokenType)
        assertTrue(page.items[1].imageUrl!!.startsWith("https://ipfs.io/"))
        assertEquals(-2L, page.items[0].chainId)
        assertFalse(page.items[0].isSendable)
    }

    @Test
    fun magicEdenParseAndSolanaRaceFallback() = runBlocking {
        val me = Json.parseToJsonElement(
            """[{"mintAddress":"MintA","name":"Mad #1",""" +
                """"image":"https://example.com/a.png",""" +
                """"collectionName":"Mad Lads","isCompressed":false}]""",
        )
        val parsed = NftService.parseMagicEdenPage(me)
        assertEquals(1, parsed.items.size)
        assertEquals("Mad Lads", parsed.items[0].collectionName)

        // DAS down -> Magic Eden answers.
        val service = NftService(
            dasPost = { throw IllegalStateException("das down") },
            magicEdenGet = { me },
            getJson = { throw AssertionError("unused") },
        )
        val gallery = service.fetchSolanaGallery("SolOwner111")
        assertEquals(listOf("MintA"), gallery.items.map { it.tokenId })
        assertFalse(gallery.truncated)

        // DAS complete -> Magic Eden cancelled, not awaited.
        val slow = NftService(
            dasPost = { dasPage() },
            magicEdenGet = { delay(60_000); me },
            getJson = { throw AssertionError("unused") },
        )
        val started = System.currentTimeMillis()
        val dasGallery = slow.fetchSolanaGallery("SolOwner111")
        assertTrue(System.currentTimeMillis() - started < 5_000)
        assertEquals(2, dasGallery.items.size)
        // DAS total 3 includes the filtered fungible asset;
        // raw entries exhausted = complete NFT set.
        assertFalse(dasGallery.truncated)
        assertTrue(mePage().toString().isNotEmpty())
    }

    // ---------- enrichment ----------

    @Test
    fun enrichmentFillsOwnershipTilesAndCaches() = runBlocking {
        var enrichCalls = 0
        var cache: String? = null
        fun service() = NftService(
            routescanGet = { url ->
                if ("erc721" in url) rsPage(listOf("1")) else rsPage(emptyList())
            },
            metadataEnricher = { _, item ->
                enrichCalls++
                item.copy(
                    name = "Seal 1",
                    imageUrl = "https://example.com/1.png",
                )
            },
            loadEnrichCache = { cache },
            saveEnrichCache = { cache = it },
            getJson = { throw AssertionError("unused") },
            sleepMs = { },
        )
        val gallery = service().fetchGallery(Chain.MANTLE, owner)
        assertEquals("Seal 1", gallery.items[0].name)
        assertEquals("https://example.com/1.png", gallery.items[0].imageUrl)
        assertEquals(1, enrichCalls)
        assertTrue(cache!!.contains("Seal 1"))
        // Second service reads the disk cache: no re-enrich.
        val again = service().fetchGallery(Chain.MANTLE, owner)
        assertEquals("Seal 1", again.items[0].name)
        assertEquals(1, enrichCalls)
    }

    @Test
    fun enrichmentHelpersAreBoundedAndSafe() {
        // ABI string decode.
        val text = "ipfs://bafymeta"
        val bytes = text.toByteArray()
        fun word(v: Int) = v.toString(16).padStart(64, '0')
        val hex = "0x" + word(32) + word(bytes.size) +
            bytes.joinToString("") { "%02x".format(it) }
                .padEnd(64, '0')
        assertEquals(text, NftEnrichment.decodeAbiString(hex))
        assertNull(NftEnrichment.decodeAbiString("0x1234"))
        // 1155 {id} substitution.
        assertEquals(
            "https://example.com/" + "0".repeat(63) + "1.json",
            NftEnrichment.substitute1155Id(
                "https://example.com/{id}.json", BigInteger.ONE,
            ),
        )
        // SSRF guard.
        assertNull(NftEnrichment.metadataUrl("http://127.0.0.1/meta"))
        assertNull(NftEnrichment.metadataUrl("https://192.168.1.1/meta"))
        assertNull(NftEnrichment.metadataUrl("https://10.0.0.5/meta"))
        assertNull(NftEnrichment.metadataUrl("file:///etc/passwd"))
        assertEquals(
            "https://example.com/meta.json",
            NftEnrichment.metadataUrl("http://example.com/meta.json"),
        )
        assertTrue(
            NftEnrichment.metadataUrl("ipfs://bafymeta")!!
                .startsWith("https://ipfs.io/ipfs/"),
        )
        // data JSON metadata.
        val data = NftEnrichment.parseDataJson(
            "data:application/json;base64," +
                java.util.Base64.getEncoder().encodeToString(
                    """{"name":"Inline","image":"https://example.com/i.png"}"""
                        .toByteArray(),
                ),
        )
        assertEquals(
            "Inline",
            data!!["name"]!!.let {
                (it as kotlinx.serialization.json.JsonPrimitive).content
            },
        )
    }

    // ---------- media fallback chain ----------

    @Test
    fun imageFallbackChainRotatesGatewaysAndUpgradesHttp() {
        assertEquals(
            "https://example.com/a.png",
            NftMedia.resolve("http://example.com/a.png"),
        )
        val urls = NftMedia.fallbackUrls("ipfs://bafy123/a b.png")
        assertEquals(3, urls.size)
        assertTrue(urls[0].startsWith("https://ipfs.io/ipfs/bafy123/"))
        assertTrue(urls[1].startsWith("https://dweb.link/ipfs/bafy123/"))
        assertTrue(urls[2].startsWith("https://gateway.pinata.cloud/ipfs/"))
        // A known-gateway URL rotates too.
        val fromGateway = NftMedia.fallbackUrls(
            "https://gateway.pinata.cloud/ipfs/bafy123/a.png",
        )
        assertEquals(3, fromGateway.size)
        // Non-IPFS: exactly one attempt, no host guessing.
        assertEquals(
            listOf("https://example.com/a.png"),
            NftMedia.fallbackUrls("https://example.com/a.png"),
        )
        // Bounded raster data URI is renderable; SVG is not.
        assertEquals(
            NftMediaState.DATA_IMAGE,
            NftMediaPolicy.classify("data:image/png;base64,iVBORw0KGgo="),
        )
        assertEquals(
            NftMediaState.UNSUPPORTED,
            NftMediaPolicy.classify("data:image/svg+xml;base64,PHN2Zy8+"),
        )
    }

    // ---------- ordering / search / notice ----------

    private fun item(
        id: String,
        name: String?,
        image: String?,
        collection: String? = "Seals",
    ) = NftItem(
        chainId = 1, contract = contract, tokenId = id, name = name,
        imageUrl = image, collectionName = collection,
        collectionSymbol = null, tokenType = "ERC-721",
        description = null, attributes = emptyList(),
        source = NftLeg.ROUTESCAN,
    )

    @Test
    fun gridOrderNamedArtFirstPlaceholdersLast() {
        val placeholders = (1..5).map { item("p$it", null, null) }
        val named = item("n1", "Named", null)
        val art = item("a1", "Art", "https://example.com/a.png")
        val collections = listOf(
            NftCollection(contract, "Seals", null, "ERC-721", placeholders, 1),
            NftCollection(contract, "Seals", null, "ERC-721", listOf(named, art), 1),
        )
        val ordered = orderedNftItems(collections)
        assertEquals("a1", ordered[0].tokenId)
        assertEquals("n1", ordered[1].tokenId)
        assertTrue(ordered.drop(2).all { it.name == null })
    }

    @Test
    fun gridOrderFloodCollectionTakesTurns() {
        // Live-measured spam editions: one huge named+art
        // collection must not fill the first screens.
        val flood = (1..10).map {
            item("f$it", "cloud #1", "https://example.com/c.png", "cloud")
        }
        val ape = item("a1", "Ape", "https://example.com/a.png", "Apes")
        val ordered = orderedNftItems(
            listOf(
                NftCollection(contract, "cloud", null, "ERC-721", flood, 534),
                NftCollection(contract, "Apes", null, "ERC-721", listOf(ape), 1),
            ),
        )
        assertEquals("f1", ordered[0].tokenId)
        assertEquals("a1", ordered[1].tokenId)
        assertEquals(11, ordered.size)
    }

    @Test
    fun searchHiddenHintAndPartialNaming() {
        val hidden = listOf(
            NftCollection(
                contract, "Seals", null, "ERC-721",
                listOf(item("1", "Seal One", null)), 1,
            ),
        )
        assertEquals(1, nftHiddenMatchCount(hidden, emptyList(), "seal"))
        assertEquals(0, nftHiddenMatchCount(hidden, emptyList(), "ape"))
        val notice = nftPartialNotice(
            pending = 0, failed = 1, unavailable = 1, truncated = false,
            unavailableNames = listOf("Abstract"),
            failedNames = listOf("Ethereum"),
            savedNames = listOf("Base"),
            retryInMinutes = 7,
        )!!
        // REDO C7: one quiet line open; every name in Details.
        assertEquals(
            listOf(NftNoticePart.Text(R.string.collectibles_notice_some_couldnt_load)), notice)
        val details = nftCoverageDetails(
            listOf("Ethereum"), listOf("Abstract"), emptyList(), listOf("Base"))
        assertTrue(listOf("Ethereum", "Abstract", "Base").all { n -> details.any { it.contains(n) } })
    }

    // ---------- snapshot provisional ----------

    private class FakePrefs : SharedPreferences {
        val strings = mutableMapOf<String, String>()
        override fun getString(key: String, defValue: String?) =
            strings[key] ?: defValue
        override fun edit(): SharedPreferences.Editor = Editor()
        inner class Editor : SharedPreferences.Editor {
            private val puts = mutableMapOf<String, String>()
            private val removes = mutableSetOf<String>()
            override fun putString(k: String, v: String?): SharedPreferences.Editor {
                if (v != null) puts[k] = v
                return this
            }
            override fun apply() {
                strings.putAll(puts)
                removes.forEach { strings.remove(it) }
            }
            override fun commit(): Boolean { apply(); return true }
            override fun clear(): SharedPreferences.Editor = this
            override fun remove(k: String): SharedPreferences.Editor {
                removes += k; return this
            }
            override fun putStringSet(k: String, v: MutableSet<String>?) = this
            override fun putBoolean(k: String, v: Boolean) = this
            override fun putInt(k: String, v: Int) = this
            override fun putLong(k: String, v: Long) = this
            override fun putFloat(k: String, v: Float) = this
        }
        override fun getAll(): MutableMap<String, *> = strings
        override fun getStringSet(k: String, d: MutableSet<String>?) = d
        override fun getInt(k: String, d: Int) = d
        override fun getLong(k: String, d: Long) = d
        override fun getFloat(k: String, d: Float) = d
        override fun getBoolean(k: String, d: Boolean) = d
        override fun contains(k: String) = strings.containsKey(k)
        override fun registerOnSharedPreferenceChangeListener(
            l: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(
            l: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
    }

    @Test
    fun provisionalSnapshotNeverOverwritesComplete() {
        val store = NftSnapshotStore(FakePrefs(), owner)
        val complete = listOf(
            NftCollection(
                contract, "Seals", null, "ERC-1155",
                listOf(item("1", "A", null).copy(amount = "3")), 5000,
            ),
        )
        val truncated = listOf(
            NftCollection(
                contract, "Seals", null, "ERC-721",
                listOf(item("9", "B", null)), 5000,
            ),
        )
        assertTrue(store.save(5000, complete, complete = true))
        assertTrue(store.saveProvisional(5000, truncated))
        // Complete authority intact; amount survives restore.
        val best = store.loadBest(5000)!!
        assertFalse(best.second)
        assertEquals("1", best.first[0].items[0].tokenId)
        assertEquals("3", best.first[0].items[0].amount)
        // Provisional-only chain paints from provisional.
        assertTrue(store.saveProvisional(1, truncated))
        val prov = store.loadBest(1)!!
        assertTrue(prov.second)
        assertEquals("9", prov.first[0].items[0].tokenId)
    }
}
