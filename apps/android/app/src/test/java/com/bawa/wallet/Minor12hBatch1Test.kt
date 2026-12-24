package com.bawa.wallet

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartCacheStore
import com.bawa.wallet.market.ChartPoolCandidate
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.CoinGeckoPolicy
import com.bawa.wallet.market.ExchangeChartPolicy
import com.bawa.wallet.market.ExchangeVenue
import com.bawa.wallet.market.KeylessBudget
import com.bawa.wallet.market.KeylessHost
import com.bawa.wallet.market.KeylessPriority
import com.bawa.wallet.market.MarketService
import com.bawa.wallet.net.HttpStatusException
import com.bawa.wallet.ui.GlobalSearchPolicy
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.nio.file.Files

/**
 * Batch 1 (minor12h, audit A) permanent-fix contracts:
 * pool-candidate walk, Curve composite rejection,
 * quote-side pools, Dex-base side model, CoinGecko rescue
 * reachable always, widened exchange identities, global
 * keyless budget/cooldown, persistent cache, no retry on
 * 404, merged Dex+GT+CG search with canonical ranking
 * (WIF clones), contract/mint paste, honest partial /
 * Failed states. MockWebServer fixtures cover the wire
 * shapes: Curve composite, pairs:null, 429, wrong-side,
 * WIF clones.
 */
class Minor12hBatch1Test {

    private val json = Json { ignoreUnknownKeys = true }
    private val now = 1_800_000_000_000L
    private val old = now - 400L * 86_400_000L

    private val usdcEth = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
    private val usdtEth = "0xdAC17F958D2ee523a2206206994597C13D831ec7"
    private val wifMint = "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm"

    private fun ohlcv(close: String) = json.parseToJsonElement(
        """{"data":{"attributes":{"ohlcv_list":[
          [1700000000,$close,$close,$close,$close,1.0],
          [1700000900,$close,$close,$close,$close,1.0]]}}}""",
    )

    private fun cgPrices(price: String) = json.parseToJsonElement(
        """{"prices":[[1700000000000,$price],[1700003600000,$price]]}""",
    )

    private fun service(
        store: ChartCacheStore? = null,
        fetcher: suspend (String) -> kotlinx.serialization.json.JsonElement,
    ) = MarketService(
        getElement = fetcher,
        chartRetryDelayMillis = 0,
        rateLimitPauseMillis = 0,
        nowMillis = { now },
        chartCacheStore = store,
    )

    // ---------- pool selection ----------

    @Test
    fun curveCompositeRejectedNextPoolRankedFirst() {
        // USDC on Ethereum: deepest base pair is the Curve
        // composite (GT 404s it deterministically); the
        // Uniswap pool behind it must rank first.
        val payload = """
            [{"chainId":"ethereum","dexId":"curve","pairAddress":"0xbecb-0xa0b8-0xdac1",
              "baseToken":{"address":"$usdcEth","symbol":"USDC","name":"USD Coin"},
              "quoteToken":{"address":"$usdtEth","symbol":"USDT","name":"Tether"},
              "priceUsd":"1.0","priceNative":"1.0",
              "liquidity":{"usd":136000000},"volume":{"h24":1000000},
              "priceChange":{"h24":0.01},"txns":{"h24":{"buys":10,"sells":9}}},
             {"chainId":"ethereum","dexId":"uniswap","pairAddress":"0x88e6a0c2ddd26feeb64f039a2c41296fcb3f5640",
              "baseToken":{"address":"$usdcEth","symbol":"USDC","name":"USD Coin"},
              "quoteToken":{"address":"$usdtEth","symbol":"USDT","name":"Tether"},
              "priceUsd":"1.0","priceNative":"1.0",
              "liquidity":{"usd":33000000},"volume":{"h24":500000},
              "priceChange":{"h24":0.01},"txns":{"h24":{"buys":8,"sells":7}}}]
        """.trimIndent()
        val stats = MarketService.parsePairStats(
            json.parseToJsonElement(payload).jsonArray, 1L, usdcEth,
        )!!
        assertEquals(
            "0x88e6a0c2ddd26feeb64f039a2c41296fcb3f5640",
            stats.chartPairAddress,
        )
        assertTrue(stats.chartPools.none { '-' in it.address })
        assertFalse(MarketService.isChartPoolAddress("0xa-0xb-0xc"))
        assertTrue(MarketService.isChartPoolAddress("0x88e6a0c2ddd26feeb64f039a2c41296fcb3f5640"))
    }

    @Test
    fun quoteSidePoolIsChartCandidateWithQuoteHint() {
        val payload = """
            [{"chainId":"ethereum","dexId":"uniswap","pairAddress":"0xpoolq",
              "baseToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2","symbol":"WETH","name":"Wrapped Ether"},
              "quoteToken":{"address":"$usdcEth","symbol":"USDC","name":"USD Coin"},
              "priceUsd":"1400.0","priceNative":"1400.0",
              "liquidity":{"usd":65000000},"volume":{"h24":1000},
              "priceChange":{"h24":1.0},"txns":{"h24":{"buys":3,"sells":2}}}]
        """.trimIndent()
        val stats = MarketService.parsePairStats(
            json.parseToJsonElement(payload).jsonArray, 1L, usdcEth,
        )!!
        assertEquals("0xpoolq", stats.chartPairAddress)
        assertEquals("quote", stats.chartSideHint)
        assertEquals(0, BigDecimal.ONE.compareTo(stats.priceUsd))
    }

    @Test
    fun walkAdvancesOn404WithoutRetry() = runBlocking {
        val urls = mutableListOf<String>()
        val svc = service { url ->
            urls += url
            if ("0xdeadpool" in url) throw HttpStatusException(404)
            ohlcv("1.0")
        }
        val (points, _) = svc.fetchChartData(
            Chain.ETHEREUM,
            listOf(
                ChartPoolCandidate("0xdeadpool", "base"),
                ChartPoolCandidate("0xgoodpool", "base"),
            ),
            ChartRange.H24, BigDecimal.ONE, usdcEth,
        )
        assertEquals(2, points.size)
        assertEquals(
            "404 pool hit exactly once (no retry)",
            1, urls.count { "0xdeadpool" in it },
        )
    }

    @Test
    fun walkAdvancesOnSanityDiscard() = runBlocking {
        val svc = service { url ->
            when {
                "0xwrongpool" in url && "token=base" in url -> ohlcv("999.0")
                "0xwrongpool" in url -> ohlcv("888.0")
                else -> ohlcv("1.0")
            }
        }
        val (points, _) = svc.fetchChartData(
            Chain.ETHEREUM,
            listOf(
                ChartPoolCandidate("0xwrongpool", "base"),
                ChartPoolCandidate("0xgoodpool", "base"),
            ),
            ChartRange.H24, BigDecimal.ONE, usdcEth,
        )
        assertEquals(0, BigDecimal("1.0").compareTo(points[0].close))
    }

    @Test
    fun wrongSideThen429FallsToCoinGecko() = runBlocking {
        val svc = service { url ->
            when {
                "coingecko" in url -> cgPrices("1400.0")
                "token=base" in url -> ohlcv("1.0")
                else -> throw HttpStatusException(429)
            }
        }
        val (points, candles) = svc.fetchChartData(
            Chain.ETHEREUM, "0xpoolw", ChartRange.H24,
            BigDecimal("1400"), sideHint = "base",
            contract = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
        )
        assertEquals(0, BigDecimal("1400.0").compareTo(points[0].close))
        assertTrue(candles.isEmpty())
    }

    // ---------- CoinGecko rescue always ----------

    @Test
    fun coinGeckoRescueWithNoPoolStableNative() = runBlocking {
        val urls = mutableListOf<String>()
        val svc = service { url -> urls += url; cgPrices("1.0") }
        val arc = Chain.byIdOrNull(5042L)!!
        val (points, _) = svc.fetchChartData(
            arc, emptyList(), ChartRange.H24, BigDecimal.ONE, null,
        )
        assertEquals(2, points.size)
        assertTrue(urls.any { "coins/usd-coin/market_chart" in it })
    }

    @Test
    fun coinGeckoRescueCustomChainKnownIdentity() = runBlocking {
        // Custom chain (no GT network, no CG platform): the
        // id route still rescues a known identity; an
        // unknown contract honestly returns empty.
        val svc = service { cgPrices("1.0") }
        val custom = Chain.byIdOrNull(1L)!!.copy(chainId = 999_999L)
        val (points, _) = svc.fetchChartData(
            custom, emptyList(), ChartRange.H24, BigDecimal.ONE, null,
        )
        assertTrue(points.isEmpty())
        assertEquals("usd-coin", CoinGeckoPolicy.idForEvm(5042L, null))
        assertEquals("dogwifcoin", CoinGeckoPolicy.idForSolanaMint(wifMint))
        assertEquals("ripple", CoinGeckoPolicy.idForNonEvmKind("XRP"))
        assertNull(CoinGeckoPolicy.idForEvm(999_999L, null))
    }

    @Test
    fun solanaNoPoolKnownMintRescuesViaCoinGecko() = runBlocking {
        val svc = service { cgPrices("2.5") }
        val (points, _) = svc.fetchSolanaChartData(
            emptyList(), ChartRange.H24, BigDecimal("2.5"), wifMint,
        )
        assertEquals(2, points.size)
    }

    // ---------- budget / cooldown / cache ----------

    @Test
    fun budgetCooldownHonoursRetryAfterAndShedsLow() = runBlocking {
        var clock = now
        val budget = KeylessBudget { clock }
        assertTrue(budget.acquire(KeylessHost.GECKOTERMINAL))
        budget.recordFailure(
            KeylessHost.GECKOTERMINAL,
            HttpStatusException(429, 60_000L, "api.geckoterminal.com"),
        )
        assertTrue(budget.isCoolingDown(KeylessHost.GECKOTERMINAL))
        assertFalse(budget.acquire(KeylessHost.GECKOTERMINAL))
        assertFalse(
            budget.acquire(KeylessHost.GECKOTERMINAL, KeylessPriority.LOW),
        )
        // Other hosts unaffected.
        assertTrue(budget.acquire(KeylessHost.COINGECKO))
        clock += 61_000L
        assertFalse(budget.isCoolingDown(KeylessHost.GECKOTERMINAL))
        // Hostile Retry-After is capped.
        budget.recordFailure(
            KeylessHost.GECKOTERMINAL,
            HttpStatusException(429, 86_400_000L, "api.geckoterminal.com"),
        )
        assertTrue(
            budget.cooldownUntilMillis(KeylessHost.GECKOTERMINAL) - clock <=
                KeylessBudget.MAX_COOLDOWN_MILLIS,
        )
    }

    @Test
    fun gt429CoolsHostAndCoinGeckoServesNextLoad() = runBlocking {
        var gtCalls = 0
        val svc = service { url ->
            when {
                "coingecko" in url -> cgPrices("1400.0")
                else -> {
                    gtCalls++
                    throw HttpStatusException(429)
                }
            }
        }
        val contract = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2"
        val first = svc.fetchChartData(
            Chain.ETHEREUM, "0xpool429", ChartRange.H24,
            BigDecimal("1400"), contract = contract,
        )
        assertEquals(2, first.first.size)
        val gtAfterFirst = gtCalls
        // Second load (different range, so no series cache):
        // GT is cooling down and is skipped entirely.
        val second = svc.fetchChartData(
            Chain.ETHEREUM, "0xpool429", ChartRange.D7,
            BigDecimal("1400"), contract = contract,
        )
        assertEquals(2, second.first.size)
        assertEquals(gtAfterFirst, gtCalls)
        assertTrue(svc.budget.isCoolingDown(KeylessHost.GECKOTERMINAL))
    }

    @Test
    fun persistentCacheServesAcrossServiceInstances() = runBlocking {
        val dir = Files.createTempDirectory("chart-cache-test").toFile()
        try {
            val store = ChartCacheStore(File(dir, "cache"))
            val first = service(store) { ohlcv("1400.0") }
            val (points, _) = first.fetchChartData(
                Chain.ETHEREUM, "0xpoolpersist", ChartRange.H24,
                BigDecimal("1400"),
            )
            assertEquals(2, points.size)
            // New process simulation: network dead, cache serves.
            val second = service(ChartCacheStore(File(dir, "cache"))) {
                throw HttpStatusException(500)
            }
            val (cached, _) = second.fetchChartData(
                Chain.ETHEREUM, "0xpoolpersist", ChartRange.H24,
                BigDecimal("1400"),
            )
            assertEquals(2, cached.size)
            assertEquals(0, BigDecimal("1400.0").compareTo(cached[0].close))
        } finally {
            dir.deleteRecursively()
        }
    }

    // ---------- exchange identities ----------

    @Test
    fun exchangeTierWidenedIdentities() {
        // Registry stables on bundled chains.
        assertEquals(
            "USDCUSDT",
            ExchangeChartPolicy.forEvm(1, usdcEth)?.binance,
        )
        assertEquals(
            "USDCUSDT",
            ExchangeChartPolicy.forEvm(
                8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            )?.binance,
        )
        // USDT: no USDT-quoted venue, USD venues serve.
        val usdt = ExchangeChartPolicy.forEvm(1, usdtEth)!!
        assertNull(usdt.symbolFor(ExchangeVenue.BINANCE))
        assertEquals("USDT-USD", usdt.coinbase)
        assertEquals("tUSTUSD", usdt.symbolFor(ExchangeVenue.BITFINEX))
        // Majors/memecoins by verified contract.
        assertEquals(
            "LINKUSDT",
            ExchangeChartPolicy.forEvm(
                1, "0x514910771af9ca656af840dff83e8264ecf986ca",
            )?.binance,
        )
        assertEquals(
            "PEPEUSDT",
            ExchangeChartPolicy.forEvm(
                1, "0x6982508145454Ce325dDbE47a25d4ec3d2311933",
            )?.binance,
        )
        assertEquals(
            "SHIBUSDT",
            ExchangeChartPolicy.forEvm(
                1, "0x95aD61b0a150d79219dCF64E1E6Cc01f0B64C4cE",
            )?.binance,
        )
        // A fake PEPE contract inherits nothing.
        assertNull(
            ExchangeChartPolicy.forEvm(
                1, "0x000000000000000000000000000000000000pepe".replace("pepe", "0001"),
            ),
        )
        // Non-EVM natives.
        assertEquals("XRPUSDT", ExchangeChartPolicy.forNonEvmKind("XRP")?.binance)
        assertEquals("DOGEUSDT", ExchangeChartPolicy.forNonEvmKind("DOGE")?.binance)
        assertEquals(
            "XDGUSD",
            ExchangeChartPolicy.forNonEvmKind("DOGE")
                ?.symbolFor(ExchangeVenue.KRAKEN),
        )
        assertEquals("ADAUSDT", ExchangeChartPolicy.forNonEvmKind("ADA")?.binance)
        assertEquals("BTCUSDT", ExchangeChartPolicy.forNonEvmKind("BTC")?.binance)
        assertEquals("SOLUSDT", ExchangeChartPolicy.forNonEvmKind("SOL")?.binance)
        // Known SPL majors by mint.
        assertEquals("WIFUSDT", ExchangeChartPolicy.forSolanaMint(wifMint)?.binance)
        assertNull(ExchangeChartPolicy.forSolanaMint("SomePumpFunMint1111111111111111111111111"))
    }

    // ---------- merged search ----------

    private fun dexPairJson(
        chainId: String,
        base: String,
        symbol: String,
        name: String,
        liquidity: String,
        volume: String,
    ): String = """
        {"chainId":"$chainId","dexId":"raydium","pairAddress":"pool-$base",
         "baseToken":{"address":"$base","symbol":"$symbol","name":"$name"},
         "quoteToken":{"address":"So11111111111111111111111111111111111111112","symbol":"SOL","name":"Wrapped SOL"},
         "priceUsd":"2.5","priceNative":"0.01",
         "liquidity":{"usd":$liquidity},"volume":{"h24":$volume},
         "priceChange":{"h24":1.0},"pairCreatedAt":$old,
         "txns":{"h24":{"buys":100,"sells":90}}}
    """.trimIndent()

    private val cgWifSearch = """
        {"coins":[{"id":"dogwifcoin","name":"dogwifhat","symbol":"WIF",
          "market_cap_rank":70,"large":"https://example.invalid/wif.png"}]}
    """.trimIndent()

    private val cgWifDetail = """
        {"id":"dogwifcoin","symbol":"wif","name":"dogwifhat",
         "platforms":{"solana":"$wifMint"}}
    """.trimIndent()

    @Test
    fun wifClonesCanonicalFirstViaCoinGecko() = runBlocking {
        // Dex answers non-empty with clones only (canonical
        // crowded out); GT empty; CG canonical resolves.
        val clone = "CloneMint1111111111111111111111111111111111"
        val dexBody = """{"pairs":[""" +
            dexPairJson("solana", clone, "WIF", "dogwifhat", "5000000", "900000") +
            "]}"
        val svc = service { url ->
            when {
                "dexscreener" in url -> json.parseToJsonElement(dexBody)
                "geckoterminal" in url -> json.parseToJsonElement("""{"data":[]}""")
                "coins/dogwifcoin" in url -> json.parseToJsonElement(cgWifDetail)
                "coingecko" in url -> json.parseToJsonElement(cgWifSearch)
                else -> throw AssertionError(url)
            }
        }
        val outcome = svc.searchTokensOutcome("WIF")
        assertEquals(wifMint, outcome.candidates.first().contract)
        assertEquals(-2L, outcome.candidates.first().chainId)
        assertNotNull(outcome.candidates.first().canonicalRank)
        assertFalse(outcome.partialFailure)
    }

    @Test
    fun searchPartialFailureIsHonestNotEmpty() = runBlocking {
        val dexBody = """{"pairs":[""" +
            dexPairJson(
                "ethereum", "0x6982508145454Ce325dDbE47a25d4ec3d2311933",
                "PEPE", "Pepe", "22000000", "3900000",
            ) + "]}"
        val svc = service { url ->
            when {
                "dexscreener" in url -> json.parseToJsonElement(dexBody)
                "geckoterminal" in url -> throw HttpStatusException(500)
                else -> json.parseToJsonElement("""{"coins":[]}""")
            }
        }
        val outcome = svc.searchTokensOutcome("PEPE")
        assertTrue(outcome.candidates.isNotEmpty())
        assertTrue(outcome.partialFailure)
        assertEquals(setOf("geckoterminal"), outcome.failedSources)
    }

    @Test
    fun searchAllFailThrowsAllEmptyHonest() = runBlocking {
        val failing = service { throw HttpStatusException(500) }
        try {
            failing.searchTokensOutcome("PEPE")
            fail("all sources failing must throw, never No-results")
        } catch (e: HttpStatusException) {
            assertEquals(500, e.code)
        }
        val empty = service { url ->
            when {
                "dexscreener" in url -> json.parseToJsonElement("""{"pairs":null}""")
                "geckoterminal" in url -> json.parseToJsonElement("""{"data":[]}""")
                else -> json.parseToJsonElement("""{"coins":[]}""")
            }
        }
        val outcome = empty.searchTokensOutcome("PEPE")
        assertTrue(outcome.candidates.isEmpty())
        assertFalse(outcome.partialFailure)
    }

    @Test
    fun mintPasteAndRecentsPolicy() {
        assertEquals(wifMint, GlobalSearchPolicy.exactSolanaMint(" $wifMint "))
        assertNull(GlobalSearchPolicy.exactSolanaMint("WIF"))
        assertNull(GlobalSearchPolicy.exactSolanaMint("0OIl111111111111111111111111111111"))
        assertTrue(GlobalSearchPolicy.isTokenKey("-2:$wifMint"))
        assertEquals(
            listOf("-2:$wifMint"),
            GlobalSearchPolicy.recordRecent(emptyList(), "-2:$wifMint"),
        )
        // Raw addresses still cannot enter recents.
        assertFalse(GlobalSearchPolicy.isTokenKey(wifMint))
    }

    // ---------- MockWebServer wire fixtures ----------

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
            chartRetryDelayMillis = 0,
            rateLimitPauseMillis = 0,
            nowMillis = { now },
        )
    }

    private fun dispatcher(handler: (String) -> MockResponse) =
        object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                handler(request.path ?: "")
        }

    private fun ok(body: String) = MockResponse().setResponseCode(200)
        .setHeader("Content-Type", "application/json").setBody(body)

    @Test
    fun mockCurveComposite404WalksToNextPool() = runBlocking {
        val server = MockWebServer()
        try {
            server.dispatcher = dispatcher { path ->
                when {
                    "0xbecb" in path -> MockResponse().setResponseCode(404)
                    "ohlcv" in path -> ok(
                        """{"data":{"attributes":{"ohlcv_list":[
                          [1700000000,1.0,1.0,1.0,1.0,1.0],
                          [1700000900,1.0,1.0,1.0,1.0,1.0]]}}}""",
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
            server.start()
            val (points, _) = mockService(server).fetchChartData(
                Chain.ETHEREUM,
                listOf(
                    ChartPoolCandidate("0xbecb-0xa0b8-0xdac1", "base"),
                    ChartPoolCandidate("0xgoodpool", "base"),
                ),
                ChartRange.H24, BigDecimal.ONE, usdcEth,
            )
            assertEquals(2, points.size)
            // Composite never even requested (shape-rejected).
            val paths = (1..server.requestCount).map { server.takeRequest().path }
            assertTrue(paths.none { it?.contains("0xbecb") == true })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun mockPairsNullMergedSearchWifCanonical() = runBlocking {
        val server = MockWebServer()
        try {
            server.dispatcher = dispatcher { path ->
                when {
                    path.startsWith("/latest/dex/search") ->
                        ok("""{"pairs":null}""")
                    path.startsWith("/api/v2/search/pools") ->
                        ok("""{"data":[]}""")
                    path.startsWith("/api/v3/coins/dogwifcoin") ->
                        ok(cgWifDetail)
                    path.startsWith("/api/v3/search") -> ok(cgWifSearch)
                    else -> MockResponse().setResponseCode(404)
                }
            }
            server.start()
            val outcome = mockService(server).searchTokensOutcome("WIF")
            assertEquals(wifMint, outcome.candidates.first().contract)
            assertFalse(outcome.partialFailure)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun mockGt429CoinGeckoRescue() = runBlocking {
        val server = MockWebServer()
        try {
            server.dispatcher = dispatcher { path ->
                when {
                    "ohlcv" in path -> MockResponse()
                        .setResponseCode(429)
                        .setHeader("Retry-After", "0")
                    "market_chart" in path -> ok(
                        """{"prices":[[1700000000000,1400.0],
                          [1700003600000,1400.0]]}""",
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
            server.start()
            val (points, _) = mockService(server).fetchChartData(
                Chain.ETHEREUM, "0xpool429m", ChartRange.H24,
                BigDecimal("1400"),
                contract = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
            )
            assertEquals(2, points.size)
            assertEquals(
                0, BigDecimal("1400.0").compareTo(points[0].close),
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun mockWrongSideCorrectedOnce() = runBlocking {
        val server = MockWebServer()
        try {
            server.dispatcher = dispatcher { path ->
                val close = if ("token=base" in path) "1.0" else "1400.0"
                ok(
                    """{"data":{"attributes":{"ohlcv_list":[
                      [1700000000,$close,$close,$close,$close,1.0],
                      [1700000900,$close,$close,$close,$close,1.0]]}}}""",
                )
            }
            server.start()
            val (points, _) = mockService(server).fetchChartData(
                Chain.ETHEREUM, "0xpoolwrong", ChartRange.H24,
                BigDecimal("1400"), sideHint = "base",
            )
            assertEquals(
                0, BigDecimal("1400.0").compareTo(points[0].close),
            )
        } finally {
            server.shutdown()
        }
    }
}
