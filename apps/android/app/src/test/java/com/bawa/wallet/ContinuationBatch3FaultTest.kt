package com.bawa.wallet

import androidx.compose.ui.graphics.Color
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.Candle
import com.bawa.wallet.market.ChartFallbackPolicy
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.LiveChartPolicy
import com.bawa.wallet.market.PairStats
import com.bawa.wallet.market.TinyPricePolicy
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.prices.PriceService
import com.bawa.wallet.ui.AssetMarketUi
import com.bawa.wallet.ui.AssetRow
import com.bawa.wallet.ui.CleanErrors
import com.bawa.wallet.ui.LabelScalePolicy
import com.bawa.wallet.ui.MarketRefreshPolicy
import com.bawa.wallet.ui.PricePublishPolicy
import com.bawa.wallet.ui.StatsOutcome
import com.bawa.wallet.ui.theme.AllocationColors
import com.bawa.wallet.ui.theme.BrandColors
import com.bawa.wallet.ui.theme.DepthColors
import com.bawa.wallet.ui.theme.DiscColors
import com.bawa.wallet.ui.theme.PriceColors
import com.bawa.wallet.ui.theme.QrCardColors
import com.bawa.wallet.ui.theme.SegmentColors
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.SuccessColors
import com.bawa.wallet.ui.theme.TokenAccentColors
import com.bawa.wallet.ui.theme.WarningColors
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import kotlin.math.pow

/**
 * Continuation batch 3 (17 Dec 2026), Worker C:
 * fault-injection policies + accessibility invariants
 * that are unit-testable. No live network: every leg is
 * an injected fake. Assertions encode the documented
 * honesty rules (partial failure never blanks or
 * invents, offline errors stay clean, tiny prices keep
 * their shape, labels/contrast/targets meet the floor);
 * where current behaviour breaks a rule the assertion
 * is left strong so the failure names the bug.
 */
class ContinuationBatch3FaultTest {

    // ---------- price partial failure ----------

    private fun row(
        symbol: String,
        contract: String?,
        rawBalance: BigInteger,
        decimals: Int = 18,
        price: String? = null,
        change: String? = null,
        spark: List<BigDecimal>? = null,
        icon: String? = null,
    ) = AssetRow(
        chain = Chain.ETHEREUM,
        token = null,
        symbol = symbol,
        name = symbol,
        contract = contract,
        rawBalance = rawBalance,
        decimals = decimals,
        usdPrice = price?.let { BigDecimal(it) },
        usdValue = price?.let { BigDecimal(it) },
        changeH24 = change?.let { BigDecimal(it) },
        sparkSeries = spark,
        iconUrl = icon,
    )

    private val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
    private val pepe = "0x6982508145454Ce325dDbE47a25d4ec3d2311933"

    @Test
    fun partialPriceRefreshReplacesOnlyWhatItRead() {
        val previous = listOf(
            row(
                "ETH", null, BigInteger.TEN.pow(18),
                price = "3000", change = "2.34",
                spark = listOf(BigDecimal("0.98"), BigDecimal.ONE),
                icon = "https://img.example/eth.png",
            ),
            row(
                "USDC", usdc, BigInteger("5000000"), decimals = 6,
                price = "1.00", change = "0.10",
                spark = listOf(BigDecimal("1.00"), BigDecimal.ONE),
                icon = "https://img.example/usdc-old.png",
            ),
            row(
                "PEPE", pepe, BigInteger.TEN.pow(18),
                price = "0.000003476", change = "-4.20",
            ),
        )
        // Balance moved to 2 ETH; the refresh priced only
        // USDC (fresh legs for the rest all failed/empty).
        val rows = listOf(
            row("ETH", null, BigInteger.TWO * BigInteger.TEN.pow(18)),
            row("USDC", usdc.lowercase(), BigInteger("5000000"), decimals = 6),
            row("PEPE", pepe.lowercase(), BigInteger.TEN.pow(18)),
            row("NEW", "0x1111111111111111111111111111111111111111",
                BigInteger.TEN.pow(18)),
        )
        val usdcKey = 1L to usdc.lowercase()
        val valued = PricePublishPolicy.valuedRows(
            rows = rows,
            prices = mapOf(usdcKey to BigDecimal("1.01")),
            changes = mapOf(usdcKey to BigDecimal("0.25")),
            sparks = mapOf(
                usdcKey to listOf(BigDecimal("0.99"), BigDecimal.ONE),
            ),
            icons = mapOf(usdcKey to "https://img.example/usdc-new.png"),
            previous = previous,
        )
        // ETH: every figure kept, value recomputed from the
        // kept price against the NEW balance (not stale $3000).
        assertEquals(0, BigDecimal("3000").compareTo(valued[0].usdPrice))
        assertEquals(0, BigDecimal("6000").compareTo(valued[0].usdValue))
        assertEquals(0, BigDecimal("2.34").compareTo(valued[0].changeH24))
        assertEquals(previous[0].sparkSeries, valued[0].sparkSeries)
        assertEquals("https://img.example/eth.png", valued[0].iconUrl)
        // USDC: fresh figures replace, contract key is
        // case-insensitive.
        assertEquals(0, BigDecimal("1.01").compareTo(valued[1].usdPrice))
        assertEquals(0, BigDecimal("5.05").compareTo(valued[1].usdValue))
        assertEquals(0, BigDecimal("0.25").compareTo(valued[1].changeH24))
        assertEquals("https://img.example/usdc-new.png", valued[1].iconUrl)
        // PEPE: tiny price kept exactly, not rounded to zero.
        assertEquals(
            0, BigDecimal("0.000003476").compareTo(valued[2].usdPrice),
        )
        assertEquals(0, BigDecimal("-4.20").compareTo(valued[2].changeH24))
        // Never priced: honestly blank, no invented zero.
        assertNull(valued[3].usdPrice)
        assertNull(valued[3].usdValue)
        assertNull(valued[3].changeH24)
        assertNull(valued[3].sparkSeries)
    }

    @Test
    fun mergedPricesPartialSourcesAndUnknownStaysAbsent() {
        val ethKey = 1L to PriceService.NATIVE_KEY
        val usdcKey = 1L to usdc.lowercase()
        val pepeKey = 1L to pepe.lowercase()
        val merged = PricePublishPolicy.mergedPrices(
            cached = mapOf(usdcKey to BigDecimal("0.99")),
            fresh = mapOf(usdcKey to BigDecimal("1.01")),
            previous = listOf(
                row("ETH", null, BigInteger.ONE, price = "3000"),
                row("PEPE", pepe, BigInteger.ONE, price = "0.000003476"),
                row("NEW", "0x2222222222222222222222222222222222222222",
                    BigInteger.ONE),
            ),
        )
        assertEquals(0, BigDecimal("1.01").compareTo(merged[usdcKey]))
        assertEquals(0, BigDecimal("3000").compareTo(merged[ethKey]))
        assertEquals(
            0, BigDecimal("0.000003476").compareTo(merged[pepeKey]),
        )
        // The unpriced row contributes no key at all — the
        // total must treat it as unpriced, never as $0.
        assertFalse(
            merged.containsKey(
                1L to "0x2222222222222222222222222222222222222222",
            ),
        )
        assertEquals(3, merged.size)
    }

    @Test
    fun nonPositivePriceNeverOverridesAGoodFigure() {
        // A corrupt cache row ("0" / "-5" parses fine, so
        // cachedPrices keeps it) or a corrupt fresh leg is
        // not a price (TinyPricePolicy: non-positive is not
        // a price at all). It must not erase the figure
        // already on screen or publish a $0/negative value.
        val ethKey = 1L to PriceService.NATIVE_KEY
        val previous = listOf(
            row("ETH", null, BigInteger.TEN.pow(18), price = "3000"),
        )
        val cachedZero = PricePublishPolicy.mergedPrices(
            cached = mapOf(ethKey to BigDecimal.ZERO),
            fresh = emptyMap(),
            previous = previous,
        )
        assertEquals(0, BigDecimal("3000").compareTo(cachedZero[ethKey]))
        val freshNegative = PricePublishPolicy.mergedPrices(
            cached = mapOf(ethKey to BigDecimal("2900")),
            fresh = mapOf(ethKey to BigDecimal("-5")),
            previous = previous,
        )
        assertEquals(
            0, BigDecimal("2900").compareTo(freshNegative[ethKey]),
        )
        val valued = PricePublishPolicy.valuedRows(
            rows = listOf(row("ETH", null, BigInteger.TEN.pow(18))),
            prices = mapOf(ethKey to BigDecimal.ZERO),
            changes = emptyMap(),
            sparks = emptyMap(),
            icons = emptyMap(),
            previous = previous,
        )
        assertEquals(0, BigDecimal("3000").compareTo(valued[0].usdPrice))
        assertEquals(0, BigDecimal("3000").compareTo(valued[0].usdValue))
    }

    // ---------- chart partial failure ----------

    private fun stats(
        price: String = "100",
        h24: String? = "-50",
        h6: String? = "-20",
        h1: String? = "-10",
    ) = PairStats(
        pairAddress = "0xpair",
        chartPairAddress = "0xpair",
        dexId = "uniswap",
        priceUsd = BigDecimal(price),
        changeH24 = h24?.let { BigDecimal(it) },
        changeH6 = h6?.let { BigDecimal(it) },
        changeH1 = h1?.let { BigDecimal(it) },
        volumeH24 = null,
        liquidityUsd = null,
        marketCap = null,
        fdv = null,
    )

    @Test
    fun failedStatsRefreshChartFlagsFollowTheChartLeg() {
        val priorStats = stats()
        val priorPoints = listOf(ChartPoint(1_000L, BigDecimal("99")))
        val priorCandles = listOf(
            Candle(
                1_000L, BigDecimal("98"), BigDecimal("100"),
                BigDecimal("97"), BigDecimal("99"), null,
            ),
        )
        val prior = AssetMarketUi(
            assetKey = "1:native",
            stats = priorStats,
            points = priorPoints,
            range = ChartRange.H24,
            loading = false,
            candles = priorCandles,
            statsOutcome = StatsOutcome.OK,
            statsAtMillis = 1_000L,
            chartAtMillis = 1_000L,
            chartFailed = true,
            chartUnusable = true,
            chartIsFallback = true,
        )
        // Chart leg landed as a checkpoint fallback: points
        // and flags replace, stats + stats time stay, the
        // failure mark clears.
        val landed = MarketRefreshPolicy.failedRefreshState(
            prior = prior,
            points = listOf(ChartPoint(2_000L, BigDecimal("100"))),
            candles = emptyList(),
            chartLanded = true,
            chartAttemptFailed = false,
            fetchedAtMillis = 2_000L,
            chartUnusable = false,
            chartIsFallback = true,
        )
        assertSame(priorStats, landed.stats)
        assertEquals(1_000L, landed.statsAtMillis)
        assertEquals(StatsOutcome.FAILED, landed.statsOutcome)
        assertEquals(2_000L, landed.chartAtMillis)
        assertFalse(landed.chartFailed)
        assertFalse(landed.chartUnusable)
        assertTrue(landed.chartIsFallback)
        // Chart leg failed too: prior chart, time and flags
        // all stand under the failure mark.
        val bothFailed = MarketRefreshPolicy.failedRefreshState(
            prior = prior,
            points = emptyList(),
            candles = emptyList(),
            chartLanded = false,
            chartAttemptFailed = true,
            fetchedAtMillis = 2_000L,
        )
        assertEquals(priorPoints, bothFailed.points)
        assertEquals(priorCandles, bothFailed.candles)
        assertEquals(1_000L, bothFailed.chartAtMillis)
        assertTrue(bothFailed.chartFailed)
        assertTrue(bothFailed.chartUnusable)
        assertTrue(bothFailed.chartIsFallback)
    }

    @Test
    fun chartFallbackTinyPriceAndNearTotalFallStayPositive() {
        val now = 1_800_000_000L
        // Sub-1e-10 memecoin: significant-figure division
        // must not collapse the checkpoints to zero.
        val tiny = ChartFallbackPolicy.fallbackPoints(
            stats(price = "0.00000000000123"), ChartRange.H24, now,
        )
        assertEquals(4, tiny.size)
        assertTrue(tiny.all { it.close.signum() > 0 })
        assertEquals(
            0, BigDecimal("0.00000000000246").compareTo(tiny[0].close),
        )
        // A -99.999999% day is extreme but defined: the
        // start checkpoint is large, still positive, and
        // the series stays anchored to the page price.
        val crashed = ChartFallbackPolicy.fallbackPoints(
            stats(h24 = "-99.999999", h6 = "0", h1 = "0"),
            ChartRange.H24, now,
        )
        assertEquals(4, crashed.size)
        assertTrue(crashed.all { it.close.signum() > 0 })
        assertTrue(crashed[0].close > BigDecimal("1000000"))
        assertEquals(0, BigDecimal("100").compareTo(crashed[3].close))
        // Exactly -100% voids the whole fallback (no partial
        // reconstruction is ever published).
        assertTrue(
            ChartFallbackPolicy.fallbackPoints(
                stats(h6 = "-100"), ChartRange.H24, now,
            ).isEmpty(),
        )
    }

    @Test
    fun liveChartStaleBoundaryAndKeepLastGoodTruthTable() {
        val at = 1_000_000L
        assertFalse(LiveChartPolicy.isStale(null, at))
        assertFalse(
            LiveChartPolicy.isStale(
                at, at + LiveChartPolicy.STALE_AFTER_MILLIS,
            ),
        )
        assertTrue(
            LiveChartPolicy.isStale(
                at, at + LiveChartPolicy.STALE_AFTER_MILLIS + 1,
            ),
        )
        // Refresh cadence: stale means two missed intervals
        // plus slack, never a single late tick.
        assertEquals(
            2 * LiveChartPolicy.REFRESH_INTERVAL_MILLIS + 15_000L,
            LiveChartPolicy.STALE_AFTER_MILLIS,
        )
        assertTrue(LiveChartPolicy.keepLastGood(true, false))
        assertFalse(LiveChartPolicy.keepLastGood(true, true))
        assertFalse(LiveChartPolicy.keepLastGood(false, false))
        assertFalse(LiveChartPolicy.keepLastGood(false, true))
    }

    // ---------- NFT partial failure ----------

    private fun json(raw: String): JsonObject =
        Json.parseToJsonElement(raw).jsonObject

    private val owner = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"
    private val contract = "0x1111111111111111111111111111111111111111"

    private fun blockscoutPage(id: String, next: Boolean): JsonObject =
        json(
            """{"items":[{"id":"$id","token":{"address_hash":"$contract",""" +
                """"name":"Seals","symbol":"SEAL","type":"ERC-721"},""" +
                """"metadata":{"name":"Seal #$id"}}]""" +
                (if (next) ""","next_page_params":{"cursor":"c$id"}}"""
                else "}"),
        )

    @Test
    fun nftFanOutOneChainFailsOtherStillPublishes() = runBlocking {
        val published =
            java.util.concurrent.ConcurrentHashMap<Long, Result<*>>()
        val service = NftService(
            // Mantle is Routescan-only: both endpoints down.
            routescanGet = {
                throw IllegalStateException("Routescan HTTP 503")
            },
            mintOpenSeaKey = { throw IllegalStateException("mint offline") },
            sleepMs = { },
            // Ethereum Blockscout answers one complete page.
            getJson = { blockscoutPage("1", next = false) },
        )
        val results = service.fetchGalleries(
            listOf(Chain.ETHEREUM, Chain.MANTLE), owner,
            onChain = { chainId, result -> published[chainId] = result },
        )
        // Both chains settle and publish; the failure is a
        // failure, never an empty "complete" gallery, and
        // it does not take the healthy chain down with it.
        assertEquals(setOf(1L, 5000L), results.keys)
        assertEquals(setOf(1L, 5000L), published.keys)
        val eth = results.getValue(1L).getOrThrow()
        assertEquals(listOf("1"), eth.items.map { it.tokenId })
        assertFalse(eth.truncated)
        assertTrue(results.getValue(5000L).isFailure)
    }

    @Test
    fun nftRepeatedBlockscoutPageDedupesAndLabelsTruncated() =
        runBlocking {
            var calls = 0
            val service = NftService(
                mintOpenSeaKey = { throw IllegalStateException("mint offline") },
                routescanGet = { throw IllegalStateException("rs offline") },
                sleepMs = { },
                // Indexer repeats page 1 with a next cursor
                // forever: identity dedupe + page cap +
                // truncated label, never inflated counts.
                getJson = { calls++; blockscoutPage("7", next = true) },
            )
            val gallery = service.fetchGallery(Chain.ETHEREUM, owner)
            assertEquals(listOf("7"), gallery.items.map { it.tokenId })
            assertTrue(gallery.truncated)
            assertEquals(NftService.MAX_PAGES, calls)
        }

    @Test
    fun nftOpenSeaSecondPageFailureKeepsFirstPageTruncated() =
        runBlocking {
            var calls = 0
            val service = NftService(
                openSeaKey = { "test-key|${System.currentTimeMillis()}" },
                openSeaGet = { _, _ ->
                    calls++
                    if (calls == 1) {
                        json(
                            """{"nfts":[{"contract":"$contract",""" +
                                """"identifier":"42","collection":"seals",""" +
                                """"token_standard":"erc721"}],""" +
                                """"next":"cursor-2"}""",
                        )
                    } else {
                        throw IllegalStateException("OpenSea HTTP 500")
                    }
                },
                routescanGet = { throw AssertionError("unused") },
                sleepMs = { },
                getJson = { throw AssertionError("unused") },
            )
            // Base is OpenSea-only: page 1 in hand survives
            // the page-2 failure, labelled partial.
            val gallery = service.fetchGallery(Chain.BASE, owner)
            assertEquals(listOf("42"), gallery.items.map { it.tokenId })
            assertTrue(gallery.truncated)
            assertEquals(2, calls)
        }

    // ---------- offline clean errors ----------

    @Test
    fun offlineFailuresGiveCleanConnectionLineEveryContext() {
        val offline = listOf(
            UnknownHostException(
                "Unable to resolve host \"api.example.com\": " +
                    "No address associated with hostname",
            ),
            SocketTimeoutException("connect timed out"),
            ConnectException("Failed to connect to /203.0.113.7:443"),
            IllegalStateException("Blockscout HTTP 503"),
            IllegalStateException(
                "all RPC endpoints failed for Base: HTTP 503 " +
                    "from https://base.example",
            ),
        )
        for (error in offline) {
            val load = CleanErrors.line(
                error, CleanErrors.Context.LOAD, "collectibles",
            ).en()
            assertEquals(
                "Couldn't load collectibles. " +
                    "Check your connection and try again.",
                load,
            )
            for (context in CleanErrors.Context.entries) {
                val line = CleanErrors.line(error, context, "collectibles").en()
                assertFalse(line, line.contains("example"))
                assertFalse(line, line.contains("203.0.113.7"))
                assertFalse(line, line.contains("503"))
                assertFalse(line, line.contains("http", ignoreCase = true))
                assertFalse(line, line.contains("Exception"))
            }
        }
        // An SSL failure is clean whatever line it takes:
        // no class name, no certificate detail.
        val sslLine = CleanErrors.line(
            SSLHandshakeException("certificate expired"),
            CleanErrors.Context.LOAD, "collectibles",
        ).en()
        assertFalse(sslLine, sslLine.contains("certificate"))
        assertFalse(sslLine, sslLine.contains("SSL"))
        // Rate-limit and plain not-found keep their own
        // clean lines; nothing raw rides along.
        assertEquals(
            "Too many requests right now. Wait a moment and try again.",
            CleanErrors.line(
                "LI.FI HTTP 429: {\"message\":\"slow down\"}",
                CleanErrors.Context.LOAD, "collectibles",
            ).en(),
        )
        assertEquals(
            "No collectibles found.",
            CleanErrors.line(
                "token not found", CleanErrors.Context.LOAD, "collectibles",
            ).en(),
        )
        assertEquals(
            "Couldn't load collectibles. Try again.",
            CleanErrors.line(
                null as String?, CleanErrors.Context.LOAD, "collectibles",
            ).en(),
        )
    }

    @Test
    fun offlineCauseChainStillReadsAsOffline() {
        // The NFT leg wraps the real failure as the cause
        // of an authored message ("Collectibles couldn't
        // load on Ethereum right now."); a host-only
        // UnknownHostException message is the other real
        // shape. Both are offline and must say so — the
        // user checking their connection is the next step.
        val wrapped = IllegalStateException(
            "Collectibles couldn't load on Ethereum right now.",
            UnknownHostException("api.routescan.io"),
        )
        assertEquals(
            "Couldn't load collectibles. " +
                "Check your connection and try again.",
            CleanErrors.line(
                wrapped, CleanErrors.Context.LOAD, "collectibles",
            ).en(),
        )
        assertEquals(
            "Couldn't load collectibles. " +
                "Check your connection and try again.",
            CleanErrors.line(
                UnknownHostException("api.routescan.io"),
                CleanErrors.Context.LOAD, "collectibles",
            ).en(),
        )
    }

    @Test
    fun errorDetailsStripDiagnosticsKeepPlainReason() {
        val details = CleanErrors.details(
            "Blockscout HTTP 503 from https://eth.blockscout.com/api " +
                "203.0.113.7:443 SocketTimeoutException: out of gas " +
                "{\"code\":-32000} 0x1111111111111111111111111111111111111111",
        ).en()
        assertTrue(details, details.contains("out of gas"))
        for (raw in listOf(
            "blockscout", "503", "https", "eth.blockscout.com",
            "203.0.113.7", "SocketTimeoutException", "{", "0x1111",
        )) {
            assertFalse(details, details.contains(raw, ignoreCase = true))
        }
        // Nothing plain survives -> generic line, and the
        // output is length-capped however big the body was.
        assertEquals(
            CleanErrors.GENERIC_DETAILS.en(),
            CleanErrors.details("https://rpc.example.com").en(),
        )
        assertTrue(
            CleanErrors.details("word ".repeat(500)).en().length <= 241,
        )
    }

    @Test
    fun errorDetailsStripIpv6Literals() {
        // IP literals are diagnostics, never user copy —
        // IPv6 included, bracketed-with-port included.
        val details = CleanErrors.details(
            "connect failed [2001:db8:85a3::8a2e:370:7334]:443 " +
                "seqno mismatch",
        ).en()
        assertTrue(details, details.contains("seqno mismatch"))
        assertFalse(details, details.contains("2001:db8"))
        assertFalse(details, details.contains("7334"))
        // Unbracketed form (OkHttp-style connect failures)
        // is the same diagnostic and must go too.
        val bare = CleanErrors.details(
            "Failed to connect to /2001:db8:85a3::8a2e:370:7334:443 " +
                "seqno mismatch",
        ).en()
        assertTrue(bare, bare.contains("seqno mismatch"))
        assertFalse(bare, bare.contains("2001:db8"))
        assertFalse(bare, bare.contains("7334"))
    }

    // ---------- tiny-price boundaries ----------

    private fun tiny(value: String, rate: String = "1"): String? =
        TinyPricePolicy.format(BigDecimal(value), "$", BigDecimal(rate))

    @Test
    fun tinyPriceRoundingCrossingZeroCountBoundaries() {
        // Rounds up across the 2/3-zero boundary: shown
        // figure is 0.001 (two zeros) and stays plain.
        assertEquals("$0.001", tiny("0.00099999"))
        // Rounds to exactly 0.0001: three shown zeros.
        assertEquals("$0.0₃1", tiny("0.000099999"))
        // Just under the threshold in converted terms is
        // owned; exactly at it is not.
        assertEquals("$0.009999", tiny("0.00009999", rate = "100"))
        assertNull(tiny("0.0001", rate = "100"))
        assertNull(tiny("0.01"))
        // Half-up at the fourth significant figure.
        assertEquals("$0.0₅3477", tiny("0.0000034765"))
        assertEquals("$0.0₅3476", tiny("0.0000034764"))
    }

    @Test
    fun tinyPriceAbsurdExponentsStayShortAndExact() {
        // Display collapses any zero count into the
        // subscript; spoken/machine forms stay short
        // scientific past MAX_PLAIN_ZEROS — never a
        // million-character plain expansion.
        assertEquals("$0.0₉₉1", tiny("1E-100"))
        assertEquals(
            "$1E-100",
            TinyPricePolicy.spoken(
                BigDecimal("1E-100"), "$", BigDecimal.ONE,
            ),
        )
        val display = tiny("1E-1000000")!!
        assertTrue(display.length < 20)
        assertTrue(display.startsWith("$0.0"))
        assertEquals(
            "$1E-1000000",
            TinyPricePolicy.spoken(
                BigDecimal("1E-1000000"), "$", BigDecimal.ONE,
            ),
        )
        // At the plain-expansion boundary the spoken form
        // still spells every zero (40 zeros for 1E-41).
        val spoken41 = TinyPricePolicy.spoken(
            BigDecimal("1E-41"), "$", BigDecimal.ONE,
        )!!
        assertEquals("$0." + "0".repeat(40) + "1", spoken41)
        // collapseZeros alone: zero-only and non-tiny
        // shapes pass through untouched.
        assertEquals("0.000", TinyPricePolicy.collapseZeros("0.000"))
        assertEquals("1.5", TinyPricePolicy.collapseZeros("1.5"))
        assertEquals("0.00123", TinyPricePolicy.collapseZeros("0.00123"))
        assertEquals("0.0₃123", TinyPricePolicy.collapseZeros("0.000123"))
    }

    @Test
    fun tinyPriceSpokenNeverCarriesSubscript() {
        for (value in listOf(
            "0.002458", "0.000123", "0.000003476", "1E-30", "1E-100",
        )) {
            val spoken = TinyPricePolicy.spoken(
                BigDecimal(value), "$", BigDecimal.ONE,
            )!!
            assertFalse(
                spoken,
                spoken.any { it in '₀'..'₉' },
            )
            // Spoken exists exactly when display does.
            assertTrue(
                TinyPricePolicy.format(
                    BigDecimal(value), "$", BigDecimal.ONE,
                ) != null,
            )
        }
        assertNull(
            TinyPricePolicy.spoken(BigDecimal("0.01"), "$", BigDecimal.ONE),
        )
        assertNull(
            TinyPricePolicy.spoken(BigDecimal.ZERO, "$", BigDecimal.ONE),
        )
        assertNull(
            TinyPricePolicy.spoken(
                BigDecimal("-0.000001"), "$", BigDecimal.ONE,
            ),
        )
        assertNull(
            TinyPricePolicy.format(
                BigDecimal("0.000001"), "$", BigDecimal("-88"),
            ),
        )
    }

    // ---------- accessibility invariants ----------

    @Test
    fun labelScaleCapIsContinuousAndMonotonic() {
        val base = 13f
        // Full scaling up to 1.12, damped after: effective
        // size never exceeds base*1.12 and never shrinks
        // as the system font scale grows.
        assertEquals(base, LabelScalePolicy.cappedSp(base, 0.85f), 0.001f)
        assertEquals(base, LabelScalePolicy.cappedSp(base, 1.12f), 0.001f)
        assertEquals(
            base * 1.12f,
            LabelScalePolicy.effectiveSp(base, 1.12f), 0.001f,
        )
        var previousEffective = 0f
        for (scale in listOf(0.85f, 1.0f, 1.12f, 1.13f, 1.3f, 1.5f, 2.0f, 3.0f)) {
            val effective = LabelScalePolicy.effectiveSp(base, scale)
            assertTrue(
                "effective $effective at scale $scale",
                effective >= previousEffective - 0.001f,
            )
            assertTrue(effective <= base * 1.12f + 0.001f)
            // Still larger than at font_scale 1.0 once the
            // user asks for larger text (never capped back
            // to or below the unscaled size).
            if (scale > 1.0f) assertTrue(effective > base)
            previousEffective = effective
        }
        // Requested sp compensates exactly past the cap.
        assertEquals(
            base * 1.12f / 2.0f,
            LabelScalePolicy.cappedSp(base, 2.0f), 0.001f,
        )
    }

    @Test
    fun labelScaleWidthShrinkBoundaries() {
        val base = 13f
        // 340dp and up: no width shrink.
        assertEquals(base, LabelScalePolicy.cappedSp(base, 1.0f, 340), 0.001f)
        assertEquals(base, LabelScalePolicy.cappedSp(base, 1.0f, 411), 0.001f)
        // Just under: proportional, barely shrunk.
        val at339 = LabelScalePolicy.cappedSp(base, 1.0f, 339)
        assertTrue(at339 < base && at339 > base * 0.99f)
        // Narrow slots shrink but never below the 0.82x
        // floor, however narrow the window gets.
        assertEquals(
            base * 0.82f,
            LabelScalePolicy.cappedSp(base, 1.0f, 200), 0.001f,
        )
        assertEquals(
            base * 0.82f,
            LabelScalePolicy.cappedSp(base, 1.0f, 0), 0.001f,
        )
        // Width and font-scale damping compose: at large
        // font scale the effective size is the width-shrunk
        // base times the 1.12 cap, no more.
        val combined = LabelScalePolicy.cappedSp(base, 2.0f, 308) * 2.0f
        assertEquals(base * (308f / 340f) * 1.12f, combined, 0.01f)
        assertTrue(combined > base * 0.82f)
    }

    private fun lin(channel: Float): Double {
        val c = channel.toDouble()
        return if (c <= 0.04045) c / 12.92
        else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Color): Double =
        0.2126 * lin(color.red) + 0.7152 * lin(color.green) +
            0.0722 * lin(color.blue)

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun assertContrast(name: String, fg: Color, bg: Color) {
        val ratio = contrast(fg, bg)
        assertTrue("$name contrast $ratio must reach 4.5:1", ratio >= 4.5)
    }

    @Test
    fun contrastTokensMeetFloorOnTheirGrounds() {
        // Segmented control: inactive label on its track,
        // active label on the pill, both themes.
        assertContrast(
            "segment inactive light",
            SegmentColors.InactiveLight, Color(0xFFECECEC),
        )
        assertContrast(
            "segment inactive dark",
            SegmentColors.InactiveDark, Color(0xFF1E1E1E),
        )
        assertContrast(
            "segment active",
            SegmentColors.OnActivePill, SegmentColors.ActivePill,
        )
        // State/price text on the sheet ground too (page
        // and raised are pinned in DesignTokenTest; sheets
        // are where banners and pills also sit).
        assertContrast(
            "success light sheet",
            SuccessColors.SuccessLight, DepthColors.SheetLight,
        )
        assertContrast(
            "success dark sheet",
            SuccessColors.SuccessDark, DepthColors.SheetDark,
        )
        assertContrast(
            "warning light sheet",
            WarningColors.WarningLight, DepthColors.SheetLight,
        )
        assertContrast(
            "warning dark sheet",
            WarningColors.WarningDark, DepthColors.SheetDark,
        )
        assertContrast(
            "gain light sheet", PriceColors.GainLight, DepthColors.SheetLight,
        )
        assertContrast(
            "loss light sheet", PriceColors.LossLight, DepthColors.SheetLight,
        )
        assertContrast(
            "gain dark sheet", PriceColors.GainDark, DepthColors.SheetDark,
        )
        assertContrast(
            "loss dark sheet", PriceColors.LossDark, DepthColors.SheetDark,
        )
        // White text on every brand-gradient stop; QR ink
        // on the white card and its grey panel.
        for (stop in listOf(
            BrandColors.HeroStart, BrandColors.HeroMid, BrandColors.HeroEnd,
        )) {
            assertContrast("white on brand stop", Color.White, stop)
        }
        assertContrast("qr ink on white", QrCardColors.Ink, Color.White)
        assertContrast("qr ink on panel", QrCardColors.Ink, QrCardColors.Panel)
        // The disc monogram chooser itself: symmetric
        // contrast, 21:1 black/white, and every allocation
        // / stablecoin fill gets a >=4.5:1 letter.
        assertEquals(21.0, DiscColors.contrast(Color.Black, Color.White), 0.01)
        assertEquals(
            DiscColors.contrast(Color.White, BrandColors.HeroMid),
            DiscColors.contrast(BrandColors.HeroMid, Color.White),
            0.0001,
        )
        for (fill in AllocationColors.Palette +
            listOf(TokenAccentColors.Usdc, TokenAccentColors.Usdt)) {
            assertContrast(
                "disc letter on $fill", DiscColors.onDisc(fill), fill,
            )
        }
    }

    @Test
    fun touchTargetTokensMeetThe48dpFloor() {
        // Every interactive size token clears the 48dp
        // floor; rows and the primary button clear it with
        // margin. (SegmentPillHeight is the visual pill
        // inside a 48dp touch row, not a target itself.)
        for ((name, size) in listOf(
            "TouchTarget" to SizeTokens.TouchTarget,
            "ButtonHeight" to SizeTokens.ButtonHeight,
            "RowMinHeight" to SizeTokens.RowMinHeight,
            "ThumbRowHeight" to SizeTokens.ThumbRowHeight,
            "KeypadKeyHeight" to SizeTokens.KeypadKeyHeight,
            "ActionTile" to SizeTokens.ActionTile,
        )) {
            assertTrue("$name ${size.value}dp < 48dp", size.value >= 48f)
        }
        assertEquals(48f, SizeTokens.TouchTarget.value)
        assertTrue(SizeTokens.RowMinHeight.value > SizeTokens.TouchTarget.value)
        assertTrue(SizeTokens.ButtonHeight.value > SizeTokens.TouchTarget.value)
        assertTrue(
            SizeTokens.SegmentPillHeight.value < SizeTokens.TouchTarget.value,
        )
        // Icon glyphs stay legible inside their discs.
        assertTrue(SizeTokens.IconGlyph.value >= 24f)
        assertTrue(SizeTokens.NavGlyph.value >= 24f)
        assertTrue(SizeTokens.IconDisc.value > SizeTokens.IconGlyph.value)
    }
}
