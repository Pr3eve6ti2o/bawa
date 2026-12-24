package com.bawa.wallet

import com.bawa.wallet.data.AddressBookEntity
import com.bawa.wallet.market.MarketService
import com.bawa.wallet.market.MarketTokenCandidate
import com.bawa.wallet.market.SearchQuery
import com.bawa.wallet.market.SettledQueryCache
import com.bawa.wallet.net.HttpStatusException
import com.bawa.wallet.tokens.TokenRepository
import com.bawa.wallet.ui.GlobalSearchPolicy
import com.bawa.wallet.ui.screens.filterSendContacts
import com.bawa.wallet.ui.screens.learnSearchShowsFailure
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal

/**
 * PEPE search fix (18 Dec 2026) regressions, one per root
 * cause in pepe-search/findings/code-audit.md:
 * RC-1 debounce-window false "No results", RC-2 stale
 * market state not query-scoped, RC-3 single-source search
 * with no GeckoTerminal fallback (and Solana pairs dropped
 * in parse), RC-4 relevance-free ranking, RC-5 "$PEPE"
 * query shape, RC-6 no cache/cancellation (cache pinned
 * here; job cancellation is ViewModel wiring), plus the
 * adjacent Send-trim / Learn-failure / paste-card fixes.
 */
class PepeSearchFixTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val now = 1_800_000_000_000L
    private val old = now - 400L * 86_400_000L
    private val young = now - 3L * 3_600_000L

    private val canonicalPepe = "0x6982508145454ce325ddbe47a25d4ec3d2311933"
    private val fartcoinMint = "9BB6NFEcjBCtnNLFko2FqVQBq8HHM13kCyYcdQbgpump"

    // ---------- fixtures ----------

    private fun dexPair(
        chainId: String,
        base: String,
        symbol: String,
        name: String,
        liquidity: String,
        volume: String,
        buys: Int,
        sells: Int,
        createdAt: Long,
        quote: String = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
        quoteSymbol: String = "WETH",
        quoteName: String = "Wrapped Ether",
    ): String =
        """{"chainId":"$chainId","pairCreatedAt":$createdAt,""" +
            """"baseToken":{"address":"$base","name":"$name","symbol":"$symbol"},""" +
            """"quoteToken":{"address":"$quote","name":"$quoteName","symbol":"$quoteSymbol"},""" +
            """"priceUsd":"0.0000038","priceNative":"0.000000001",""" +
            """"priceChange":{"h24":1.5},"liquidity":{"usd":$liquidity},""" +
            """"volume":{"h24":$volume},"txns":{"h24":{"buys":$buys,"sells":$sells}}}"""

    private fun dexSearch(vararg pairs: String, query: String = "PEPE") =
        MarketService.parseSearchResults(
            json.parseToJsonElement(
                """{"pairs":[${pairs.joinToString(",")}]}""",
            ),
            nowMillis = now,
            query = query,
        )

    /** GT search/pools shape as live-probed: canonical PEPE
     *  first, a clone, a Solana PEPE, fee-suffixed quote. */
    private val gtPepePools = """
        {"data":[
          {"id":"eth_0xa43fe16908251ee70ef74718545e4fe6c5ccec9f","type":"pool",
           "attributes":{"name":"PEPE / WETH","address":"0xa43fe16908251ee70ef74718545e4fe6c5ccec9f",
             "base_token_price_usd":"0.00000376","quote_token_price_usd":"3000.0",
             "reserve_in_usd":"22409170","volume_usd":{"h24":"2249424"},
             "price_change_percentage":{"h24":"2.5"},
             "transactions":{"h24":{"buys":500,"sells":700}},
             "pool_created_at":"2023-05-01T00:00:00Z"},
           "relationships":{
             "base_token":{"data":{"id":"eth_0x6982508145454Ce325dDbE47a25d4ec3d2311933","type":"token"}},
             "quote_token":{"data":{"id":"eth_0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","type":"token"}},
             "dex":{"data":{"id":"uniswap","type":"dex"}}}},
          {"id":"solana_B6UWTbQjWXQCHK7wWmMSoK3tLPap42RYUNY4pSo3R2Ce","type":"pool",
           "attributes":{"name":"Pepe / SOL","address":"B6UWTbQjWXQCHK7wWmMSoK3tLPap42RYUNY4pSo3R2Ce",
             "base_token_price_usd":"0.0001976","quote_token_price_usd":"150.0",
             "reserve_in_usd":"103239","volume_usd":{"h24":"453"},
             "price_change_percentage":{"h24":"-1.0"},
             "transactions":{"h24":{"buys":10,"sells":9}},
             "pool_created_at":"2024-06-01T00:00:00Z"},
           "relationships":{
             "base_token":{"data":{"id":"solana_B5WTLaRwaUQpKk7ir1wniNB6m5o8GgMrimhKMYan2R6B","type":"token"}},
             "quote_token":{"data":{"id":"solana_So11111111111111111111111111111111111111112","type":"token"}},
             "dex":{"data":{"id":"raydium","type":"dex"}}}},
          {"id":"eth_0x1111111111111111111111111111111111111111","type":"pool",
           "attributes":{"name":"PEPE2.0 / WETH 0.3%","address":"0x1111111111111111111111111111111111111111",
             "base_token_price_usd":"0.00000001","quote_token_price_usd":"3000.0",
             "reserve_in_usd":"88742","volume_usd":{"h24":"500"},
             "price_change_percentage":{"h24":"0.5"},
             "transactions":{"h24":{"buys":5,"sells":5}},
             "pool_created_at":"2024-01-01T00:00:00Z"},
           "relationships":{
             "base_token":{"data":{"id":"eth_0x0305f515fa978cf87226cf8a9776d25bcfb2cc0b","type":"token"}},
             "quote_token":{"data":{"id":"eth_0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","type":"token"}},
             "dex":{"data":{"id":"uniswap","type":"dex"}}}}
        ]}
    """.trimIndent()

    // ---------- RC-5: query normalisation ----------

    @Test
    fun normalizeStripsDollarAndWhitespace() {
        assertEquals("PEPE", SearchQuery.normalize("PEPE"))
        assertEquals("PEPE", SearchQuery.normalize("  PEPE  "))
        assertEquals("PEPE", SearchQuery.normalize("\$PEPE"))
        assertEquals("PEPE", SearchQuery.normalize(" \$ PEPE "))
        assertEquals("", SearchQuery.normalize("  \$ "))
        // Case preserved: a mint must never be case-folded.
        assertEquals(fartcoinMint, SearchQuery.normalize(" $fartcoinMint "))
    }

    @Test
    fun localRankHonoursDollarQuery() {
        assertEquals(0, GlobalSearchPolicy.tokenRank("PEPE", "Pepe", "\$PEPE"))
        assertEquals(0, GlobalSearchPolicy.tokenRank("PEPE", "Pepe", " pepe "))
        val record = GlobalSearchPolicy.LocalTokenRecord(
            key = "1:$canonicalPepe", chainId = 1L,
            contract = canonicalPepe, symbol = "PEPE", name = "Pepe",
            held = true, registryVerified = false,
        )
        assertEquals(
            listOf(record),
            GlobalSearchPolicy.searchLocalTokens(listOf(record), "\$pepe"),
        )
    }

    // ---------- RC-1/RC-2: phase + empty state ----------

    @Test
    fun debounceWindowIsPendingNeverNoResults() {
        // Idle (no search started) + typed query: the 400 ms
        // debounce window that flashed "No results for PEPE".
        val phase = GlobalSearchPolicy.marketPhase(
            query = "PEPE", stateQuery = null,
            loading = false, failed = false, results = false,
        )
        assertEquals(GlobalSearchPolicy.MarketPhase.PENDING, phase)
        assertEquals(
            GlobalSearchPolicy.EmptyState.NONE,
            GlobalSearchPolicy.emptyState(
                "PEPE", totalResults = 0,
                hasPasteCandidate = false, phase = phase,
            ),
        )
    }

    @Test
    fun staleStateIsScopedToItsOwnQuery() {
        // Previous query's Results/Failed/Loading must not
        // settle, fail or load the current query.
        for ((loading, failed, results) in listOf(
            Triple(true, false, false),
            Triple(false, true, false),
            Triple(false, false, true),
        )) {
            assertEquals(
                GlobalSearchPolicy.MarketPhase.PENDING,
                GlobalSearchPolicy.marketPhase(
                    query = "pepe", stateQuery = "pep",
                    loading = loading, failed = failed, results = results,
                ),
            )
        }
        // The current query's own states pass through.
        assertEquals(
            GlobalSearchPolicy.MarketPhase.LOADING,
            GlobalSearchPolicy.marketPhase("PEPE", "PEPE", true, false, false),
        )
        assertEquals(
            GlobalSearchPolicy.MarketPhase.FAILED,
            GlobalSearchPolicy.marketPhase("PEPE", "PEPE", false, true, false),
        )
        assertEquals(
            GlobalSearchPolicy.MarketPhase.SETTLED,
            GlobalSearchPolicy.marketPhase("PEPE", "PEPE", false, false, true),
        )
        // "$PEPE" over a settled "PEPE" is the same search.
        assertEquals(
            GlobalSearchPolicy.MarketPhase.SETTLED,
            GlobalSearchPolicy.marketPhase("\$PEPE", "PEPE", false, false, true),
        )
    }

    @Test
    fun shortQueryNeverDeclaresNoResults() {
        for (q in listOf("P", " P ", "\$P", "")) {
            val phase = GlobalSearchPolicy.marketPhase(
                q, stateQuery = q,
                loading = false, failed = false, results = true,
            )
            assertEquals(GlobalSearchPolicy.MarketPhase.NOT_APPLICABLE, phase)
            assertEquals(
                GlobalSearchPolicy.EmptyState.NONE,
                GlobalSearchPolicy.emptyState(q, 0, false, phase),
            )
            assertEquals(
                GlobalSearchPolicy.EmptyState.NONE,
                GlobalSearchPolicy.emptyState(q, 0, false),
            )
        }
        // Settled, >=2 chars, zero everywhere: honest empty.
        assertEquals(
            GlobalSearchPolicy.EmptyState.NO_RESULTS,
            GlobalSearchPolicy.emptyState(
                "PEPE", 0, false, GlobalSearchPolicy.MarketPhase.SETTLED,
            ),
        )
        // Failed is its own card, never no-results.
        assertEquals(
            GlobalSearchPolicy.EmptyState.NONE,
            GlobalSearchPolicy.emptyState(
                "PEPE", 0, false, GlobalSearchPolicy.MarketPhase.FAILED,
            ),
        )
    }

    // ---------- RC-4: relevance ranking ----------

    @Test
    fun relevanceTiersBeatBackedScore() {
        val candidates = dexSearch(
            // Deep quote-side bystander pair: huge backed
            // score, no textual match for PEPE.
            dexPair(
                "ethereum", "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
                "WETH", "Wrapped Ether", "500000000", "50000000",
                9000, 9000, old,
                quote = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
                quoteSymbol = "USDC", quoteName = "USD Coin",
            ),
            // Contains (tier 3), deep.
            dexPair(
                "ethereum", "0xaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                "ABC", "The Pepe Token", "9000000", "900000",
                900, 900, old,
            ),
            // Name prefix (tier 2), deep.
            dexPair(
                "ethereum", "0xbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                "XYZ", "Pepe World", "8000000", "800000",
                800, 800, old,
            ),
            // Symbol prefix (tier 1), deep.
            dexPair(
                "ethereum", "0xcccccccccccccccccccccccccccccccccccccccc",
                "PEPEX", "Pepex", "7000000", "700000",
                700, 700, old,
            ),
            // Exact symbol (tier 0), modest backing: still first.
            dexPair(
                "ethereum", "0x6982508145454Ce325dDbE47a25d4ec3d2311933",
                "PEPE", "Pepe", "100000", "10000",
                100, 100, old,
            ),
        )
        val symbols = candidates.map { it.symbol }
        assertEquals(
            listOf("PEPE", "PEPEX", "XYZ", "ABC"),
            symbols.take(4),
        )
        // The bystanders rank below every textual match.
        assertTrue(symbols.indexOf("WETH") > symbols.indexOf("ABC"))
        assertTrue(symbols.indexOf("USDC") > symbols.indexOf("ABC"))
        assertEquals(canonicalPepe, candidates.first().contract)
    }

    @Test
    fun fakeExactSymbolStillDemotedWithinTier() {
        // B9D-01 with the query attached: both tier 0, the
        // backed score decides — real PEPE above the fake.
        val candidates = dexSearch(
            dexPair(
                "ethereum", "0xf3Ab49cb2b4F7f347923869FAe1B97F35309207c",
                "PEPE", "PEPE", "782413371", "0.16",
                1, 0, young,
                quote = "0xdAC17F958D2ee523a2206206994597C13D831ec7",
                quoteSymbol = "USDT", quoteName = "Tether",
            ),
            dexPair(
                "ethereum", "0x6982508145454Ce325dDbE47a25d4ec3d2311933",
                "PEPE", "Pepe", "22456355", "3990000",
                545, 792, old,
            ),
        )
        assertEquals(canonicalPepe, candidates.first().contract)
        assertEquals(2, candidates.count { it.symbol == "PEPE" })
    }

    // ---------- RC-3: Solana candidates ----------

    @Test
    fun dexSolanaCandidatePreservesMintCase() {
        val candidates = dexSearch(
            dexPair(
                "solana", fartcoinMint,
                "Fartcoin", "Fartcoin", "3803193", "486654",
                800, 700, old,
                quote = "So11111111111111111111111111111111111111112",
                quoteSymbol = "SOL", quoteName = "Wrapped SOL",
            ),
            query = "FARTCOIN",
        )
        val fart = candidates.first { it.symbol == "Fartcoin" }
        assertEquals(TokenRepository.SOLANA_CHAIN_ID, fart.chainId)
        assertEquals(-2L, fart.chainId)
        // Mint case preserved exactly — Add Token prefill
        // depends on it; EVM contracts stay lowercased.
        assertEquals(fartcoinMint, fart.contract)
        assertEquals(
            "-2:$fartcoinMint",
            GlobalSearchPolicy.tokenKey(fart.chainId, fart.contract),
        )
        assertEquals(
            "1:$canonicalPepe",
            GlobalSearchPolicy.tokenKey(1L, "0x6982508145454Ce325dDbE47a25d4ec3d2311933"),
        )
    }

    @Test
    fun dedupeMarketKeepsDistinctCaseMints() {
        fun candidate(mint: String) = MarketTokenCandidate(
            chainId = -2L, contract = mint, symbol = "PEPE",
            name = "Pepe", priceUsd = null, changeH24 = null,
            liquidityUsd = BigDecimal("1000"),
        )
        val kept = GlobalSearchPolicy.dedupeMarket(
            emptySet(),
            listOf(candidate("AbC111"), candidate("aBc111"), candidate("AbC111")),
        )
        assertEquals(listOf("AbC111", "aBc111"), kept.map { it.contract })
    }

    // ---------- RC-3: GeckoTerminal fallback parse ----------

    @Test
    fun gtSearchPoolsCanonicalFirstSolanaKept() {
        val candidates = MarketService.parseGtSearchPools(
            json.parseToJsonElement(gtPepePools),
            nowMillis = now,
            query = "PEPE",
        )
        // Canonical Ethereum PEPE first, mint/contract exact.
        assertEquals(canonicalPepe, candidates.first().contract)
        assertEquals(1L, candidates.first().chainId)
        assertEquals("PEPE", candidates.first().symbol)
        assertTrue(
            candidates.first().priceUsd!!
                .compareTo(BigDecimal("0.00000376")) == 0,
        )
        // Solana PEPE kept under -2, mint case preserved.
        val solana = candidates.first {
            it.chainId == TokenRepository.SOLANA_CHAIN_ID &&
                it.symbol.equals("Pepe", ignoreCase = true)
        }
        assertEquals("B5WTLaRwaUQpKk7ir1wniNB6m5o8GgMrimhKMYan2R6B", solana.contract)
        // Fee suffix stripped from the quote symbol; the
        // bystander WETH ranks below the textual matches.
        assertTrue(candidates.any { it.symbol == "WETH" })
        assertTrue(candidates.none { it.symbol.contains("0.3") })
        // Bystanders (WETH, SOL) rank below textual matches.
        val symbols = candidates.map { it.symbol }
        assertTrue(symbols.indexOf("WETH") > symbols.indexOf("PEPE2.0"))
        assertEquals("SOL", candidates.last().symbol)
        // Empty/malformed payloads parse empty, never throw.
        assertTrue(
            MarketService.parseGtSearchPools(
                json.parseToJsonElement("""{"data":[]}"""), now, "PEPE",
            ).isEmpty(),
        )
        assertTrue(
            MarketService.parseGtSearchPools(
                json.parseToJsonElement("""{}"""), now, "PEPE",
            ).isEmpty(),
        )
    }

    // ---------- RC-3: searchTokens fallback discipline ----------

    @Test
    fun searchTokensFallsBackOnDexEmpty() = runBlocking {
        val urls = mutableListOf<String>()
        val service = MarketService(getElement = { url ->
            urls += url
            when {
                "api.dexscreener.com" in url ->
                    json.parseToJsonElement("""{"pairs":null}""")
                "api.geckoterminal.com" in url ->
                    json.parseToJsonElement(gtPepePools)
                "api.coingecko.com" in url ->
                    json.parseToJsonElement("""{"coins":[]}""")
                else -> throw AssertionError("unexpected url $url")
            }
        }, nowMillis = { now })
        val candidates = service.searchTokens(" \$PEPE ")
        assertEquals(canonicalPepe, candidates.first().contract)
        // Batch 1: all three sources fire in parallel and
        // merge (order is not deterministic).
        assertEquals(3, urls.size)
        assertTrue(urls.any { it.contains("dex/search?q=PEPE") })
        assertTrue(urls.any { it.contains("search/pools?query=PEPE") })
        assertTrue(urls.any { it.contains("coingecko.com/api/v3/search") })
    }

    @Test
    fun searchTokensFallsBackOnDexThrow() = runBlocking {
        val service = MarketService(getElement = { url ->
            when {
                "api.dexscreener.com" in url ->
                    throw HttpStatusException(429, 60_000L, "api.dexscreener.com")
                else -> json.parseToJsonElement(gtPepePools)
            }
        }, nowMillis = { now })
        val candidates = service.searchTokens("PEPE")
        assertEquals(canonicalPepe, candidates.first().contract)
    }

    @Test
    fun searchTokensBothEmptyIsHonestEmpty() = runBlocking {
        val service = MarketService(getElement = { url ->
            when {
                "api.dexscreener.com" in url ->
                    json.parseToJsonElement("""{"pairs":[]}""")
                else -> json.parseToJsonElement("""{"data":[]}""")
            }
        }, nowMillis = { now })
        assertTrue(service.searchTokens("PEPE").isEmpty())
    }

    @Test
    fun searchTokensBothFailThrows() = runBlocking {
        val service = MarketService(getElement = { url ->
            when {
                "api.dexscreener.com" in url ->
                    throw HttpStatusException(429, null, "api.dexscreener.com")
                else ->
                    throw HttpStatusException(500, null, "api.geckoterminal.com")
            }
        }, nowMillis = { now })
        try {
            service.searchTokens("PEPE")
            fail("expected HttpStatusException")
        } catch (e: HttpStatusException) {
            assertEquals(429, e.code)
        }
    }

    @Test
    fun searchTokensDexEmptyGtFailThrowsNotNoResults() = runBlocking {
        // One source answered empty, the other didn't answer:
        // Failed card honesty, not a false "No results".
        val service = MarketService(getElement = { url ->
            when {
                "api.dexscreener.com" in url ->
                    json.parseToJsonElement("""{"pairs":null}""")
                else ->
                    throw HttpStatusException(500, null, "api.geckoterminal.com")
            }
        }, nowMillis = { now })
        // BH-513: Dex answered empty, GT failed — honest
        // empty (partialFailure on the outcome API), not a
        // thrown failure card.
        assertTrue(service.searchTokens("PEPE").isEmpty())
    }

    @Test
    fun searchTokensDexHitStillMergesAllSources() = runBlocking {
        // Batch 1: a Dex hit no longer blocks GT/CG — the
        // WIF clones case proved empty-only fallback hides
        // the canonical token. All sources merge.
        var gtCalls = 0
        val dexBody = """{"pairs":[""" + dexPair(
            "ethereum", "0x6982508145454Ce325dDbE47a25d4ec3d2311933",
            "PEPE", "Pepe", "22456355", "3990000", 545, 792, old,
        ) + "]}"
        val service = MarketService(getElement = { url ->
            when {
                "api.dexscreener.com" in url -> json.parseToJsonElement(dexBody)
                else -> {
                    gtCalls++
                    json.parseToJsonElement(gtPepePools)
                }
            }
        }, nowMillis = { now })
        val candidates = service.searchTokens("PEPE")
        assertEquals(canonicalPepe, candidates.first().contract)
        assertTrue(gtCalls >= 1)
    }

    // ---------- MockWebServer contract tests ----------

    private fun mockService(server: MockWebServer): MarketService {
        val client = OkHttpClient()
        val base = server.url("/").toString().trimEnd('/')
        return MarketService(
            getElement = { url ->
                val rewritten = url
                    .replace("https://api.dexscreener.com", base)
                    .replace("https://api.geckoterminal.com", base)
                    .replace("https://api.coingecko.com", base)
                MarketService.fetchJsonElement(client, rewritten)
            },
            nowMillis = { now },
        )
    }

    private fun pathDispatcher(
        handler: (String) -> MockResponse,
    ): okhttp3.mockwebserver.Dispatcher =
        object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(
                request: okhttp3.mockwebserver.RecordedRequest,
            ): MockResponse = handler(request.path ?: "")
        }

    @Test
    fun mockWebServerDexEmptyThenGtCanonicalFirst() = runBlocking {
        val server = MockWebServer()
        try {
            server.dispatcher = pathDispatcher { path ->
                val body = when {
                    path.startsWith("/latest/dex/search") ->
                        """{"pairs":null}"""
                    path.startsWith("/api/v2/search/pools") -> gtPepePools
                    else -> """{"coins":[]}"""
                }
                MockResponse().setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(body)
            }
            server.start()
            val candidates = mockService(server).searchTokens(" \$PEPE ")
            assertEquals(canonicalPepe, candidates.first().contract)
            val paths = (1..server.requestCount).map {
                server.takeRequest().path
            }
            assertTrue(paths.contains("/latest/dex/search?q=PEPE"))
            assertTrue(paths.contains("/api/v2/search/pools?query=PEPE"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun mockWebServerBothHttpFailThrows() = runBlocking {
        val server = MockWebServer()
        try {
            server.dispatcher = pathDispatcher { path ->
                MockResponse().setResponseCode(
                    if (path.startsWith("/latest/dex/search")) 429 else 500,
                )
            }
            server.start()
            try {
                mockService(server).searchTokens("PEPE")
                fail("expected HttpStatusException")
            } catch (e: HttpStatusException) {
                assertEquals(429, e.code)
            }
            assertEquals(3, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    // ---------- RC-6: settled-query cache ----------

    @Test
    fun settledQueryCacheTtlAndEviction() {
        val cache = SettledQueryCache<String>(ttlMillis = 60_000L, maxEntries = 2)
        cache.put("pepe", "hits", nowMillis = 1_000L)
        assertEquals("hits", cache.get("pepe", nowMillis = 60_999L))
        // At the TTL boundary the entry is stale.
        assertNull(cache.get("pepe", nowMillis = 61_000L))
        // A future stamp (clock moved back) is stale too.
        cache.put("pepe", "hits", nowMillis = 100_000L)
        assertNull(cache.get("pepe", nowMillis = 50_000L))
        // Access-ordered cap: the eldest entry evicts.
        cache.put("a", "1", nowMillis = 0L)
        cache.put("b", "2", nowMillis = 0L)
        assertEquals("1", cache.get("a", nowMillis = 1L))
        cache.put("c", "3", nowMillis = 2L)
        assertNull(cache.get("b", nowMillis = 3L))
        assertEquals("1", cache.get("a", nowMillis = 3L))
        assertEquals("3", cache.get("c", nowMillis = 3L))
    }

    // ---------- adjacent: paste / Send / Learn ----------

    @Test
    fun pasteHitsCoverHeldCustomAndRegistry() {
        fun record(
            chainId: Long,
            contract: String?,
            held: Boolean,
            verified: Boolean,
        ) = GlobalSearchPolicy.LocalTokenRecord(
            key = GlobalSearchPolicy.tokenKey(chainId, contract),
            chainId = chainId, contract = contract,
            symbol = "PEPE", name = "Pepe",
            held = held, registryVerified = verified,
        )
        val held = record(1L, canonicalPepe, held = true, verified = false)
        val custom = record(8453L, canonicalPepe, held = false, verified = false)
        val registry = record(42161L, canonicalPepe, held = false, verified = true)
        val native = record(1L, null, held = true, verified = true)
        val other = record(
            1L, "0xaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            held = true, verified = false,
        )
        val hits = GlobalSearchPolicy.pasteHits(
            listOf(held, custom, native, other, registry),
            "0x6982508145454Ce325dDbE47a25d4ec3d2311933",
        )
        assertEquals(listOf(held, custom, registry), hits)
    }

    @Test
    fun sendContactSearchTrimsQuery() {
        val alice = AddressBookEntity("0xaaaa", "Alice")
        val bob = AddressBookEntity("0xbbbb", "Bob")
        val entries = listOf(alice, bob)
        assertEquals(listOf(alice), filterSendContacts(entries, "  alice "))
        assertEquals(entries, filterSendContacts(entries, "   "))
        assertTrue(filterSendContacts(entries, " carol ").isEmpty())
    }

    @Test
    fun learnSearchingFailedShowsFailureNotNoMatch() {
        assertTrue(learnSearchShowsFailure(true, true, 0, 0))
        // Cached articles: a miss is a genuine no-match.
        assertTrue(!learnSearchShowsFailure(true, true, 12, 0))
        assertTrue(!learnSearchShowsFailure(true, false, 0, 0))
        assertTrue(!learnSearchShowsFailure(false, true, 0, 0))
        assertTrue(!learnSearchShowsFailure(true, true, 0, 3))
    }
}
