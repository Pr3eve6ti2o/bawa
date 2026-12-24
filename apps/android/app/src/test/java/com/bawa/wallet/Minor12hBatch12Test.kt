package com.bawa.wallet

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartPoolCandidate
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.MarketService
import com.bawa.wallet.net.HttpStatusException
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.prices.PriceService
import com.bawa.wallet.swap.SwapRouteSources
import com.bawa.wallet.ui.CleanErrors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Batch 12 (minor12h deepen): fault-injection rerun/extend.
 * 429/500/timeout/offline/partial across search, chart,
 * NFT, swap and price: a surviving leg keeps honest
 * results, no survivor throws (never false-empty), and
 * every surfaced line is clean (no raw host/code/exception).
 * Wire shapes via MockWebServer; leg shapes via fetchers.
 */
class Minor12hBatch12Test {

    private val json = Json { ignoreUnknownKeys = true }
    private val now = 1_800_000_000_000L
    private val wifMint = "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm"
    private val owner = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"

    private fun service(
        fetcher: suspend (String) -> kotlinx.serialization.json.JsonElement,
    ) = MarketService(
        getElement = fetcher,
        chartRetryDelayMillis = 0,
        rateLimitPauseMillis = 0,
        nowMillis = { now },
    )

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

    // ---------- search ----------

    @Test
    fun searchDexTimeoutCgCanonicalSurvivesPartial() = runBlocking {
        val svc = service { url ->
            when {
                "dexscreener" in url ->
                    throw SocketTimeoutException("read timed out")
                "geckoterminal" in url ->
                    json.parseToJsonElement("""{"data":[]}""")
                "coins/dogwifcoin" in url -> json.parseToJsonElement(
                    """{"id":"dogwifcoin","symbol":"wif","name":"dogwifhat",
                       "platforms":{"solana":"$wifMint"}}""",
                )
                "coingecko" in url -> json.parseToJsonElement(
                    """{"coins":[{"id":"dogwifcoin","name":"dogwifhat",
                       "symbol":"WIF","market_cap_rank":70}]}""",
                )
                else -> throw AssertionError(url)
            }
        }
        val outcome = svc.searchTokensOutcome("WIF")
        assertEquals(wifMint, outcome.candidates.first().contract)
        assertTrue(outcome.partialFailure)
        assertTrue(outcome.failedSources.isNotEmpty())
    }

    @Test
    fun searchMockAllSourcesFailThrowsNeverEmpty() = runBlocking {
        val server = MockWebServer()
        try {
            server.dispatcher = dispatcher { path ->
                when {
                    path.startsWith("/latest/dex/search") ->
                        MockResponse().setResponseCode(500)
                    path.startsWith("/api/v2/search/pools") ->
                        MockResponse().setResponseCode(429)
                            .setHeader("Retry-After", "0")
                    else -> MockResponse().setResponseCode(500)
                }
            }
            server.start()
            try {
                mockService(server).searchTokensOutcome("PEPE")
                fail("all sources failing must throw, never No-results")
            } catch (expected: Exception) {
                assertTrue(
                    expected is HttpStatusException ||
                        expected.cause is HttpStatusException,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    // ---------- chart ----------

    @Test
    fun chartGtTimeoutFallsToCoinGecko() = runBlocking {
        val svc = service { url ->
            when {
                "geckoterminal" in url ->
                    throw SocketTimeoutException("read timed out")
                "coingecko" in url -> json.parseToJsonElement(
                    """{"prices":[[1700000000000,2.0],
                      [1700003600000,2.1]]}""",
                )
                else -> throw AssertionError(url)
            }
        }
        val (points, _) = svc.fetchChartData(
            Chain.byIdOrNull(1)!!,
            listOf(ChartPoolCandidate("poolX", "base")),
            ChartRange.H24,
            referenceUsd = BigDecimal("2.0"),
            contract = "0x6982508145454ce325ddbe47a25d4ec3d2311933",
        )
        assertEquals(2, points.size)
    }

    @Test
    fun chartMockGt500CoinGeckoRescue() = runBlocking {
        val server = MockWebServer()
        try {
            server.dispatcher = dispatcher { path ->
                when {
                    "ohlcv" in path -> MockResponse().setResponseCode(500)
                    "market_chart" in path -> ok(
                        """{"prices":[[1700000000000,1400.0],
                          [1700003600000,1400.0]]}""",
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
            server.start()
            val (points, _) = mockService(server).fetchChartData(
                Chain.ETHEREUM, "0xpool500m", ChartRange.H24,
                BigDecimal("1400"),
                contract = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2",
            )
            assertEquals(2, points.size)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun chartAllTiersTimeoutThrowsNotEmpty() = runBlocking {
        val svc = service { throw SocketTimeoutException("timed out") }
        try {
            svc.fetchChartData(
                Chain.byIdOrNull(1)!!,
                listOf(ChartPoolCandidate("poolX", "base")),
                ChartRange.H24,
                referenceUsd = BigDecimal("2.0"),
                contract = "0x6982508145454ce325ddbe47a25d4ec3d2311933",
            )
            fail("expected chart timeout to surface")
        } catch (expected: Exception) {
            assertTrue(
                expected is SocketTimeoutException ||
                    expected.cause is SocketTimeoutException ||
                    expected is HttpStatusException,
            )
        }
    }

    // ---------- NFT ----------

    @Test
    fun nftSolanaDas500MagicEdenAnswers() = runBlocking {
        val me = Json.parseToJsonElement(
            """[{"mintAddress":"MintA","name":"Mad #1",""" +
                """"image":"https://example.com/a.png",""" +
                """"collectionName":"Mad Lads","isCompressed":false}]""",
        )
        val service = NftService(
            dasPost = { throw IllegalStateException("DAS HTTP 500") },
            magicEdenGet = { me },
            getJson = { throw AssertionError("unused") },
        )
        val gallery = service.fetchSolanaGallery("SolOwner111")
        assertEquals(listOf("MintA"), gallery.items.map { it.tokenId })
    }

    @Test
    fun nftSolanaAllLegsOfflineThrowsNotEmpty() = runBlocking {
        val service = NftService(
            dasPost = { throw UnknownHostException("das.invalid") },
            magicEdenGet = { throw SocketTimeoutException("timed out") },
            getJson = { throw AssertionError("unused") },
        )
        try {
            service.fetchSolanaGallery("SolOwner111")
            fail("all NFT legs offline must throw, never empty gallery")
        } catch (expected: Exception) {
            assertFalse(expected is AssertionError)
        }
    }

    @Test
    fun nftEvmAllLegsFailThrowsNotEmpty() = runBlocking {
        val service = NftService(
            mintOpenSeaKey = { throw IllegalStateException("mint offline") },
            routescanGet = { throw SocketTimeoutException("timed out") },
        ) { throw IllegalStateException("Blockscout HTTP 500") }
        try {
            service.fetchGallery(Chain.ETHEREUM, owner)
            fail("all EVM NFT legs failing must throw, never empty")
        } catch (expected: Exception) {
            assertFalse(expected is AssertionError)
        }
    }

    // ---------- swap / price ----------

    @Test
    fun swapTimeoutPrimaryEmptySecondaryThrowsTimeout() {
        val timeout = SocketTimeoutException("LI.FI read timed out")
        try {
            SwapRouteSources.merge(
                Result.failure(timeout),
                Result.success(emptyList()),
            )
            fail("expected primary timeout to surface")
        } catch (expected: SocketTimeoutException) {
            assertEquals(timeout, expected)
        }
        // Cancellation is never masked by the other source.
        try {
            SwapRouteSources.merge(
                Result.failure(CancellationException("cancelled")),
                Result.success(emptyList()),
            )
            fail("expected cancellation to surface")
        } catch (expected: CancellationException) {
            assertTrue(true)
        }
    }

    @Test
    fun priceReferenceUnavailableThinDropsClusterStands() {
        // Reference leg 429/timeout reads as null here: a
        // thin scoped price must drop, never publish raw.
        assertNull(
            PriceService.corroboratedPrice(BigDecimal("3.04"), 1, null),
        )
        assertNull(
            PriceService.corroboratedPrice(BigDecimal("3.04"), 2, null),
        )
        assertEquals(
            BigDecimal("3.04"),
            PriceService.corroboratedPrice(BigDecimal("3.04"), 3, null),
        )
    }

    // ---------- clean lines, every section ----------

    @Test
    fun faultLinesCleanEverySection() {
        val faults = listOf<Throwable>(
            HttpStatusException(429, 60_000L, "api.geckoterminal.com"),
            HttpStatusException(500, null, "api.dexscreener.com"),
            SocketTimeoutException("connect to api.coingecko.com timed out"),
            UnknownHostException("api.opensea.io"),
            IllegalStateException(
                "LI.FI HTTP 503: {\"message\":\"https://li.quest down\"}",
            ),
        )
        val subjects = listOf(
            "search results", "chart", "collectibles", "swap routes",
            "prices",
        )
        for (fault in faults) {
            for (subject in subjects) {
                val line = CleanErrors.line(
                    fault, CleanErrors.Context.LOAD, subject,
                ).en()
                for (raw in listOf(
                    "429", "500", "503", "http", "api.", "Exception",
                    "timed out", "li.quest", "{",
                )) {
                    assertFalse(
                        "$subject line leaks $raw: $line",
                        line.lowercase().contains(raw.lowercase()),
                    )
                }
                assertTrue(line.isNotBlank())
            }
        }
    }
}
