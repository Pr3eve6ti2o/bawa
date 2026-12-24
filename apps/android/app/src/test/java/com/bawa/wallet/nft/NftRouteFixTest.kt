package com.bawa.wallet.nft

import android.content.SharedPreferences
import com.bawa.wallet.R
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.ui.screens.NftNoticePart
import com.bawa.wallet.ui.screens.nftPartialNotice
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
import java.util.concurrent.atomic.AtomicInteger

/**
 * RETEST10H NFT route fix (findings/nft-marketplaces.md §5):
 * routing matrix, OpenSea instant-key manager (single-flight,
 * proactive re-mint, 401 rotation clearing the dead key, 429
 * backoff, ≤2 concurrent), fan-out hang isolation with
 * incremental publishing, Routescan parse/pacing, Blockscout
 * no-retry-on-403, empty-snapshot guard, spam partial notice.
 * No live network, no real key anywhere in here.
 */
class NftRouteFixTest {

    private val owner = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"
    private val contract = "0x1111111111111111111111111111111111111111"

    private fun json(raw: String): JsonObject =
        Json.parseToJsonElement(raw).jsonObject

    private fun openSeaPage(ids: List<String>, next: String? = null): JsonObject {
        val nfts = ids.joinToString(",") {
            """{"contract":"$contract","identifier":"$it",""" +
                """"token_standard":"erc721","collection":"seals"}"""
        }
        val nextJson = if (next == null) "null" else "\"$next\""
        return json("""{"nfts":[$nfts],"next":$nextJson}""")
    }

    // ---------- routing matrix ----------

    @Test
    fun routingMatrixMatchesFindings() {
        fun route(chain: Chain) = NftService.routeFor(chain)
        // OpenSea only: Blockscout CF-challenged/absent.
        for (chain in listOf(Chain.BASE, Chain.ARBITRUM, Chain.POLYGON, Chain.BNB)) {
            assertEquals(listOf(NftLeg.OPENSEA), route(chain))
        }
        // Blockscout primary, OpenSea fallback (+Routescan Eth).
        assertEquals(
            listOf(NftLeg.BLOCKSCOUT, NftLeg.OPENSEA, NftLeg.ROUTESCAN),
            route(Chain.ETHEREUM),
        )
        for (chain in listOf(Chain.OPTIMISM, Chain.UNICHAIN, Chain.INK)) {
            assertEquals(listOf(NftLeg.BLOCKSCOUT, NftLeg.OPENSEA), route(chain))
        }
        // New OpenSea chains; Avalanche keeps Routescan fallback.
        assertEquals(
            listOf(NftLeg.OPENSEA, NftLeg.ROUTESCAN), route(Chain.AVALANCHE),
        )
        for (chain in listOf(
            Chain.SEI, Chain.MONAD, Chain.HYPEREVM,
            Chain.ROBINHOOD, Chain.ARC,
        )) {
            assertEquals(listOf(NftLeg.OPENSEA), route(chain))
        }
        // Batch4: abstract's slug is no longer listed by
        // OpenSea discovery — honestly unavailable, named.
        assertEquals(emptyList<NftLeg>(), route(Chain.ABSTRACT))
        // Mantle: Routescan ownership only.
        assertEquals(listOf(NftLeg.ROUTESCAN), route(Chain.MANTLE))
        // Blockscout-only chains stay that way.
        for (chain in listOf(Chain.ZKSYNC, Chain.SCROLL, Chain.CELO)) {
            assertEquals(listOf(NftLeg.BLOCKSCOUT), route(chain))
        }
        // Manta's dead base is dropped: honestly unavailable.
        assertEquals("", Chain.MANTA.blockscoutBase)
        assertEquals(emptyList<NftLeg>(), route(Chain.MANTA))
        assertFalse(NftService.isReadable(Chain.MANTA))
        // Unverified slugs are NOT enabled.
        for (chainId in NftService.OPENSEA_UNVERIFIED_DISABLED) {
            assertFalse(chainId in NftService.OPENSEA_SLUGS)
        }
        // Every built-in is either readable or honestly not;
        // readable count grew from 12 to 17 of 29
        // (-Manta dead, +Avalanche/Sei/Abstract/Monad/
        // HyperEVM OpenSea, +Mantle Routescan).
        val readable = Chain.BUILT_INS.count { NftService.isReadable(it) }
        assertEquals(18, readable)
        // Privacy grouping is by real host.
        assertEquals("api.opensea.io", NftService.hostFor(Chain.BASE))
        assertEquals("api.opensea.io", NftService.hostFor(Chain.AVALANCHE))
        assertEquals("api.routescan.io", NftService.hostFor(Chain.MANTLE))
        assertEquals("eth.blockscout.com", NftService.hostFor(Chain.ETHEREUM))
    }

    @Test
    fun unknownSlug400IsUnavailableNotError() = runBlocking {
        val service = NftService(
            openSeaKey = { "test-key|${System.currentTimeMillis()}" },
            openSeaGet = { _, _ -> throw NftHttpException(400, null, "OpenSea HTTP 400") },
            getJson = { throw AssertionError("no Blockscout leg on Sei") },
        )
        val error = runCatching { service.fetchGallery(Chain.SEI, owner) }
            .exceptionOrNull()
        assertTrue(error is NftUnavailableException)
    }

    // ---------- key manager ----------

    @Test
    fun mintIsSingleFlightAcrossConcurrentChains() = runBlocking {
        val mints = AtomicInteger(0)
        var stored: String? = null
        val service = NftService(
            openSeaKey = { stored },
            saveOpenSeaKey = { stored = it },
            mintOpenSeaKey = {
                mints.incrementAndGet()
                delay(50)
                "minted-key"
            },
            openSeaGet = { _, key ->
                assertEquals("minted-key", key)
                openSeaPage(listOf("1"))
            },
            getJson = { throw AssertionError("OpenSea-only chains") },
        )
        val chains = listOf(Chain.BASE, Chain.ARBITRUM, Chain.POLYGON, Chain.BNB)
        chains.map { async { service.fetchGallery(it, owner) } }.awaitAll()
        assertEquals(1, mints.get())
        assertTrue(stored!!.startsWith("minted-key|"))
    }

    @Test
    fun staleKeyReMintsProactivelyFreshKeyDoesNot() = runBlocking {
        val now = 1_800_000_000_000L
        var stored: String? = "old-key|${now - NftService.KEY_REMINT_MS - 1}"
        val mints = AtomicInteger(0)
        val service = NftService(
            openSeaKey = { stored },
            saveOpenSeaKey = { stored = it },
            mintOpenSeaKey = { mints.incrementAndGet(); "new-key" },
            openSeaGet = { _, key ->
                assertEquals("new-key", key)
                openSeaPage(emptyList())
            },
            nowMs = { now },
            getJson = { throw AssertionError("unused") },
        )
        service.fetchGallery(Chain.BASE, owner)
        assertEquals(1, mints.get())
        assertEquals("new-key|$now", stored)
        // Second fetch: fresh, no re-mint.
        service.fetchGallery(Chain.BASE, owner)
        assertEquals(1, mints.get())
    }

    @Test
    fun failedProactiveRemintFallsBackToStoredKey() = runBlocking {
        val now = 1_800_000_000_000L
        var stored: String? = "old-key|${now - NftService.KEY_REMINT_MS - 1}"
        val service = NftService(
            openSeaKey = { stored },
            saveOpenSeaKey = { stored = it },
            mintOpenSeaKey = { throw NftHttpException(429, 60_000, "OpenSea key HTTP 429") },
            openSeaGet = { _, key ->
                assertEquals("old-key", key)
                openSeaPage(listOf("9"))
            },
            nowMs = { now },
            sleepMs = { },
            getJson = { throw AssertionError("unused") },
        )
        val gallery = service.fetchGallery(Chain.BASE, owner)
        assertEquals(listOf("9"), gallery.items.map { it.tokenId })
    }

    @Test
    fun unauthorizedClearsDeadKeyAndRotatesOnce() = runBlocking {
        val now = System.currentTimeMillis()
        var stored: String? = "dead-key|$now"
        val saves = mutableListOf<String>()
        var reads = 0
        val service = NftService(
            openSeaKey = { stored },
            saveOpenSeaKey = { stored = it; saves += it },
            mintOpenSeaKey = { "fresh-key" },
            openSeaGet = { _, key ->
                reads++
                if (key == "dead-key") {
                    throw NftHttpException(401, null, "OpenSea HTTP 401")
                }
                openSeaPage(listOf("3"))
            },
            getJson = { throw AssertionError("unused") },
        )
        val gallery = service.fetchGallery(Chain.BASE, owner)
        assertEquals(listOf("3"), gallery.items.map { it.tokenId })
        assertEquals(2, reads)
        // Dead key cleared before the fresh one was stored.
        assertEquals("", saves.first())
        assertTrue(stored!!.startsWith("fresh-key|"))
    }

    @Test
    fun rateLimitBacksOffHonouringRetryAfterCapped() = runBlocking {
        val sleeps = mutableListOf<Long>()
        var reads = 0
        val service = NftService(
            openSeaKey = { "k|${System.currentTimeMillis()}" },
            openSeaGet = { _, _ ->
                reads++
                if (reads == 1) {
                    throw NftHttpException(429, 5_000, "OpenSea HTTP 429")
                }
                if (reads == 2) {
                    // Absurd stated delay must be capped.
                    throw NftHttpException(429, 9_999_999, "OpenSea HTTP 429")
                }
                openSeaPage(listOf("1"))
            },
            sleepMs = { sleeps += it },
            getJson = { throw AssertionError("unused") },
        )
        val gallery = service.fetchGallery(Chain.BASE, owner)
        assertEquals(1, gallery.items.size)
        assertEquals(listOf(5_000L, NftService.MAX_BACKOFF_MS), sleeps)
    }

    @Test
    fun openSeaReadsAreCappedAtTwoConcurrent() = runBlocking {
        val inFlight = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val service = NftService(
            openSeaKey = { "k|${System.currentTimeMillis()}" },
            openSeaGet = { _, _ ->
                val now = inFlight.incrementAndGet()
                peak.updateAndGet { maxOf(it, now) }
                delay(40)
                inFlight.decrementAndGet()
                openSeaPage(listOf("1"))
            },
            getJson = { throw AssertionError("unused") },
        )
        val chains = listOf(
            Chain.BASE, Chain.ARBITRUM, Chain.POLYGON, Chain.BNB,
            Chain.SEI, Chain.ROBINHOOD,
        )
        chains.map { async { service.fetchGallery(it, owner) } }.awaitAll()
        assertTrue(peak.get() <= NftService.MAX_OPENSEA_CONCURRENT)
    }

    @Test
    fun mintFailureDoesNotBlockOtherLegs() = runBlocking {
        // Avalanche: OpenSea mint fails, Routescan still answers.
        val service = NftService(
            openSeaKey = { null },
            mintOpenSeaKey = { throw IllegalStateException("mint down") },
            openSeaGet = { _, _ -> throw AssertionError("no key, no read") },
            routescanGet = { url ->
                if ("erc721" in url) {
                    json(
                        """{"items":[{"tokenAddress":"$contract","tokenId":"5",""" +
                            """"collectionName":"Seals","collectionSymbol":"SEAL"}]}""",
                    )
                } else {
                    json("""{"items":[]}""")
                }
            },
            sleepMs = { },
            getJson = { throw AssertionError("unused") },
        )
        val gallery = service.fetchGallery(Chain.AVALANCHE, owner)
        assertEquals(listOf("5"), gallery.items.map { it.tokenId })
        assertEquals("Seals", gallery.items[0].collectionName)
        assertNull(gallery.items[0].imageUrl)
    }

    // ---------- Blockscout retry rule ----------

    @Test
    fun blockscout403And404AreNotRetried() = runBlocking {
        for (code in listOf(403, 404)) {
            var calls = 0
            val service = NftService(
                openSeaKey = { "k|${System.currentTimeMillis()}" },
                openSeaGet = { _, _ -> openSeaPage(listOf("7")) },
                routescanGet = { throw IllegalStateException("rs offline") },
                sleepMs = { },
                getJson = {
                    calls++
                    throw NftHttpException(code, null, "Blockscout HTTP $code")
                },
            )
            // Ethereum falls back to OpenSea after ONE attempt.
            val gallery = service.fetchGallery(Chain.ETHEREUM, owner)
            assertEquals("code $code", 1, calls)
            assertEquals(listOf("7"), gallery.items.map { it.tokenId })
        }
    }

    @Test
    fun blockscout500RetriesOnceThenFallsBack() = runBlocking {
        var calls = 0
        val service = NftService(
            openSeaKey = { "k|${System.currentTimeMillis()}" },
            openSeaGet = { _, _ -> openSeaPage(listOf("8")) },
            routescanGet = { throw IllegalStateException("rs offline") },
            sleepMs = { },
            getJson = {
                calls++
                throw NftHttpException(500, null, "Blockscout HTTP 500")
            },
        )
        val gallery = service.fetchGallery(Chain.ETHEREUM, owner)
        assertEquals(2, calls)
        assertEquals(listOf("8"), gallery.items.map { it.tokenId })
        // Pure rule pins.
        assertFalse(NftService.isRetryableBlockscout(NftHttpException(403, null, "x")))
        assertFalse(NftService.isRetryableBlockscout(NftHttpException(404, null, "x")))
        assertTrue(NftService.isRetryableBlockscout(NftHttpException(429, null, "x")))
        assertTrue(NftService.isRetryableBlockscout(NftHttpException(503, null, "x")))
        assertTrue(NftService.isRetryableBlockscout(java.io.IOException("timeout")))
    }

    // ---------- Routescan ----------

    @Test
    fun routescanParses721And1155WithPlaceholderArt() {
        val page721 = json(
            """{"items":[{"chainId":"5000","tokenAddress":"$contract",""" +
                """"tokenId":"11","collectionName":"Mantle Seals",""" +
                """"collectionSymbol":"MSEAL"}],"link":{"next":"cur1"}}""",
        )
        val items721 = NftService.parseRoutescan(page721, 5000, erc1155 = false)
        assertEquals(1, items721.size)
        assertEquals("ERC-721", items721[0].tokenType)
        assertEquals("Mantle Seals #11", items721[0].displayName)
        assertNull(items721[0].imageUrl)
        assertEquals("cur1", NftService.routescanNextCursor(page721))

        val page1155 = json(
            """{"items":[{"tokenAddress":"$contract","tokenId":"2",""" +
                """"balance":"4","tokenUri":"ipfs://x"}]}""",
        )
        val items1155 = NftService.parseRoutescan(page1155, 5000, erc1155 = true)
        assertEquals("ERC-1155", items1155[0].tokenType)
        assertEquals("4", items1155[0].amount)
        assertNull(NftService.routescanNextCursor(page1155))
    }

    @Test
    fun routescanLegPacesRequestsAndMergesStandards() = runBlocking {
        var clock = 1_000_000L
        val sleeps = mutableListOf<Long>()
        val urls = mutableListOf<String>()
        val service = NftService(
            routescanGet = { url ->
                urls += url
                if ("erc721" in url) {
                    json(
                        """{"items":[{"tokenAddress":"$contract","tokenId":"1",""" +
                            """"collectionName":"A"}]}""",
                    )
                } else {
                    json(
                        """{"items":[{"tokenAddress":"$contract","tokenId":"2",""" +
                            """"balance":"3"}]}""",
                    )
                }
            },
            nowMs = { clock },
            sleepMs = { sleeps += it; clock += it },
            getJson = { throw AssertionError("unused") },
        )
        val gallery = service.fetchGallery(Chain.MANTLE, owner)
        assertEquals(listOf("1", "2"), gallery.items.map { it.tokenId })
        assertEquals(2, urls.size)
        assertTrue(urls.all { it.startsWith("https://api.routescan.io/v2/network/mainnet/evm/5000/") })
        // Second read paced to the 2 rps free tier.
        assertEquals(listOf(NftService.ROUTESCAN_PACING_MS), sleeps)
    }

    // ---------- fan-out hang isolation + incremental ----------

    @Test
    fun hangingChainNeitherHoldsNorFailsTheGallery() = runBlocking {
        val published = mutableListOf<Pair<Long, Boolean>>()
        val service = NftService(
            openSeaKey = { "k|${System.currentTimeMillis()}" },
            openSeaGet = { url, _ ->
                if ("/chain/base/" in url) delay(60_000) // hangs
                openSeaPage(listOf("1"))
            },
            getJson = { json("""{"items":[]}""") },
        )
        // Shrink the deadline via a fresh service is not
        // possible (const), so drive the fan-out with the
        // real deadline but assert the fast chains publish
        // BEFORE the hanging one settles: collect publish
        // order with a timeout well under the deadline.
        val job = async {
            service.fetchGalleries(
                listOf(Chain.BASE, Chain.SEI, Chain.ZKSYNC), owner,
                onChain = { chainId, result ->
                    synchronized(published) {
                        published += chainId to result.isSuccess
                    }
                },
            )
        }
        delay(1_500)
        val soFar = synchronized(published) { published.toList() }
        assertEquals(setOf(1329L, 324L), soFar.map { it.first }.toSet())
        assertTrue(soFar.all { it.second })
        job.cancel()
    }

    @Test
    fun pageOnePublishesBeforeLaterPages() = runBlocking {
        val pages = mutableListOf<Int>()
        var reads = 0
        val service = NftService(
            openSeaKey = { "k|${System.currentTimeMillis()}" },
            openSeaGet = { _, _ ->
                reads++
                if (reads == 1) openSeaPage(listOf("1", "2"), next = "c1")
                else openSeaPage(listOf("3"))
            },
            getJson = { throw AssertionError("unused") },
        )
        val gallery = service.fetchGallery(Chain.BASE, owner) { page ->
            pages += page.items.size
        }
        assertEquals(listOf(2, 3), pages)
        assertEquals(3, gallery.items.size)
        assertFalse(gallery.truncated)
    }

    @Test
    fun smallerRestartNeverShrinksPaintedGallery() = runBlocking {
        // NFT-TOUR D2: page 1 paints 3, page 2 hits 401, the
        // key rotates and the leg restarts smaller (1 item).
        // The publish stream must stay monotonic and the
        // settled gallery must keep the larger painted set,
        // labelled truncated — never drop 3 -> 1 at settle.
        val pages = mutableListOf<Int>()
        var reads = 0
        var storedKey: String? = "k1|${System.currentTimeMillis()}"
        val service = NftService(
            openSeaKey = { storedKey },
            saveOpenSeaKey = { storedKey = it },
            mintOpenSeaKey = { "k2" },
            openSeaGet = { _, _ ->
                reads++
                when (reads) {
                    1 -> openSeaPage(listOf("1", "2", "3"), next = "c1")
                    2 -> throw NftHttpException(401, null, "OpenSea HTTP 401")
                    else -> openSeaPage(listOf("1"))
                }
            },
            getJson = { throw AssertionError("unused") },
        )
        val gallery = service.fetchGallery(Chain.BASE, owner) { page ->
            pages += page.items.size
        }
        assertEquals(listOf(3), pages)
        assertEquals(3, gallery.items.size)
        assertTrue(gallery.truncated)
    }

    // ---------- snapshot guard + spam notice ----------

    private class FakePrefs : SharedPreferences {
        val strings = mutableMapOf<String, String>()
        override fun getString(key: String, defValue: String?) = strings[key] ?: defValue
        override fun edit(): SharedPreferences.Editor = Editor()
        inner class Editor : SharedPreferences.Editor {
            private val puts = mutableMapOf<String, String>()
            override fun putString(k: String, v: String?): SharedPreferences.Editor {
                if (v != null) puts[k] = v
                return this
            }
            override fun apply() { strings.putAll(puts) }
            override fun commit(): Boolean { apply(); return true }
            override fun clear(): SharedPreferences.Editor = this
            override fun remove(k: String): SharedPreferences.Editor = this
            override fun putStringSet(k: String, v: MutableSet<String>?): SharedPreferences.Editor = this
            override fun putBoolean(k: String, v: Boolean): SharedPreferences.Editor = this
            override fun putInt(k: String, v: Int): SharedPreferences.Editor = this
            override fun putLong(k: String, v: Long): SharedPreferences.Editor = this
            override fun putFloat(k: String, v: Float): SharedPreferences.Editor = this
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
    fun emptyGalleryNeverOverwritesNonEmptySnapshot() {
        val store = NftSnapshotStore(FakePrefs(), owner)
        val item = NftItem(
            chainId = 1, contract = contract, tokenId = "1", name = "Seal",
            imageUrl = null, collectionName = "Seals", collectionSymbol = null,
            tokenType = "ERC-721", description = null, attributes = emptyList(),
        )
        val collections = NftService.group(listOf(item))
        assertTrue(store.save(1, collections, complete = true))
        // Erroneous empty refresh: refused, snapshot survives.
        assertFalse(store.save(1, emptyList(), complete = true))
        assertEquals(1, store.load(1)!!.sumOf { it.items.size })
        // Empty over nothing still saves (honest empty chain).
        assertTrue(store.save(10, emptyList(), complete = true))
        assertEquals(0, store.load(10)!!.sumOf { it.items.size })
    }

    @Test
    fun spamOnlyGalleryExplainsItselfInPartialNotice() {
        val notice = nftPartialNotice(
            pending = 0, failed = 0, unavailable = 0, truncated = false,
            hiddenCount = 3, visibleCount = 0,
        )
        assertTrue(notice!!.contains(NftNoticePart.Plural(R.plurals.collectibles_notice_hidden_spam, 3, listOf(3))))
        // Visible items present: no spam line (footer carries it).
        assertNull(
            nftPartialNotice(
                pending = 0, failed = 0, unavailable = 0, truncated = false,
                hiddenCount = 3, visibleCount = 5,
            ),
        )
    }

    @Test
    fun legBudgetsAreParallelAndMeasured() {
        // Batch4 supersedes DR-04 sequential shares.
        assertEquals(30_000L, NftService.legBudgetMs(NftLeg.BLOCKSCOUT))
        assertEquals(15_000L, NftService.legBudgetMs(NftLeg.OPENSEA))
        assertEquals(8_000L, NftService.legBudgetMs(NftLeg.ROUTESCAN))
    }

    @Test
    fun mint429CoolsDownInsteadOfRetrying() = runBlocking {
        val mints = AtomicInteger(0)
        val service = NftService(
            openSeaKey = { null },
            mintOpenSeaKey = {
                mints.incrementAndGet()
                throw NftHttpException(429, null, "OpenSea key HTTP 429")
            },
            openSeaGet = { _, _ -> throw AssertionError("no key, no read") },
            sleepMs = { },
            getJson = { throw AssertionError("unused") },
        )
        runCatching { service.fetchGallery(Chain.BASE, owner) }
        runCatching { service.fetchGallery(Chain.ARBITRUM, owner) }
        // One mint attempt total: cooldown, no budget burn.
        assertEquals(1, mints.get())
    }

    // ---------- DR-03 / DR-06 (continuation batch 3) ----------

    @Test
    fun mintCooldownPersistsAcrossProcessAndLabelsUnavailable() = runBlocking {
        val now = 1_800_000_000_000L
        var persistedCooldown = 0L
        val mints = AtomicInteger(0)
        fun service() = NftService(
            openSeaKey = { null },
            loadMintCooldownUntilMs = { persistedCooldown },
            saveMintCooldownUntilMs = { persistedCooldown = it },
            mintOpenSeaKey = {
                mints.incrementAndGet()
                throw NftHttpException(429, 120_000, "OpenSea key HTTP 429")
            },
            openSeaGet = { _, _ -> throw AssertionError("no key, no read") },
            nowMs = { now },
            sleepMs = { },
            getJson = { throw AssertionError("unused") },
        )
        // First process: mint 429 -> unavailable (not error),
        // cooldown deadline persisted (bare epoch ms).
        val first = runCatching { service().fetchGallery(Chain.BASE, owner) }
            .exceptionOrNull()
        assertTrue(first is NftMintCooldownException)
        assertTrue(first is NftUnavailableException)
        assertEquals(now + 120_000L, persistedCooldown)
        assertEquals(1, mints.get())
        // "Restarted" process (fresh service, same prefs):
        // no second mint attempt inside the cooldown.
        val second = runCatching { service().fetchGallery(Chain.BASE, owner) }
            .exceptionOrNull()
        assertTrue(second is NftMintCooldownException)
        assertEquals(1, mints.get())
    }

    @Test
    fun expiredPersistedCooldownMintsAgainAndClears() = runBlocking {
        val now = 1_800_000_000_000L
        var persistedCooldown = now - 1 // already expired
        var stored: String? = null
        val service = NftService(
            openSeaKey = { stored },
            saveOpenSeaKey = { stored = it },
            loadMintCooldownUntilMs = { persistedCooldown },
            saveMintCooldownUntilMs = { persistedCooldown = it },
            mintOpenSeaKey = { "minted-key" },
            openSeaGet = { _, _ -> openSeaPage(listOf("1")) },
            nowMs = { now },
            sleepMs = { },
            getJson = { throw AssertionError("unused") },
        )
        assertEquals(1, service.fetchGallery(Chain.BASE, owner).items.size)
        assertEquals(0L, persistedCooldown)
    }

    @Test
    fun read403KeepsKeyAndCoolsMintDown() = runBlocking {
        val now = 1_800_000_000_000L
        var stored: String? = "working-key|$now"
        val saves = mutableListOf<String>()
        var persistedCooldown = 0L
        val mints = AtomicInteger(0)
        val service = NftService(
            openSeaKey = { stored },
            saveOpenSeaKey = { stored = it; saves += it },
            loadMintCooldownUntilMs = { persistedCooldown },
            saveMintCooldownUntilMs = { persistedCooldown = it },
            mintOpenSeaKey = { mints.incrementAndGet(); "new-key" },
            openSeaGet = { _, _ ->
                throw NftHttpException(403, null, "OpenSea HTTP 403")
            },
            nowMs = { now },
            sleepMs = { },
            getJson = { throw AssertionError("unused") },
        )
        val error = runCatching { service.fetchGallery(Chain.BASE, owner) }
            .exceptionOrNull()
        // Leg failure, key NOT cleared/rotated, no mint burned,
        // mint cooldown persisted.
        assertTrue(error != null && error !is NftUnavailableException)
        assertEquals("working-key|$now", stored)
        assertTrue(saves.isEmpty())
        assertEquals(0, mints.get())
        assertEquals(now + NftService.MINT_COOLDOWN_MS, persistedCooldown)
    }

    @Test
    fun parsersTagItemSourceAndSnapshotKeepsIt() {
        val routescan = NftService.parseRoutescan(
            json("""{"items":[{"tokenAddress":"$contract","tokenId":"5"}]}"""),
            chainId = 1, erc1155 = false,
        ).single()
        assertEquals(NftLeg.ROUTESCAN, routescan.source)
        assertEquals(null, routescan.collectionName)
        val openSea = NftService.parseOpenSea(
            json("""{"nfts":[{"contract":"$contract","identifier":"6"}]}"""),
            chainId = 8453,
        ).single()
        assertEquals(NftLeg.OPENSEA, openSea.source)
        val blockscout = NftService.parse(
            json(
                """{"items":[{"id":"7","token":{"address_hash":"$contract"}}]}""",
            ),
            chainId = 1,
        ).single()
        assertEquals(NftLeg.BLOCKSCOUT, blockscout.source)
        // Snapshot round-trip keeps provenance (DR-06).
        val store = NftSnapshotStore(FakePrefs(), owner)
        assertTrue(
            store.save(1, NftService.group(listOf(routescan)), complete = true),
        )
        assertEquals(
            NftLeg.ROUTESCAN,
            store.load(1)!!.single().items.single().source,
        )
    }
}
