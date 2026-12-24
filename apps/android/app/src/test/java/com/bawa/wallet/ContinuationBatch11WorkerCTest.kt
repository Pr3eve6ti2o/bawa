package com.bawa.wallet

import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.ExchangeChartPolicy
import com.bawa.wallet.market.ExchangeVenue
import com.bawa.wallet.market.MarketService
import com.bawa.wallet.net.HouseHttp
import com.bawa.wallet.net.HttpStatusException
import com.bawa.wallet.net.MarketHttp
import com.bawa.wallet.net.RemoteDecimal
import com.bawa.wallet.prices.PriceService
import com.bawa.wallet.ui.NavPolicy
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal

/**
 * Continuation batch 11 worker C: fresh security/static
 * audit fixes (findings/batch11-audit.md) — B11-01 JSON
 * nesting bound, B11-02 remote-decimal magnitude bound,
 * B11-03 Retry-After overflow cap, DR-08 venue 429
 * cooldown, Settings-hub Back to More.
 */
class ContinuationBatch11WorkerCTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val nowSec = 1_800_000_000L
    private var nowMillis = nowSec * 1000

    // ---------- B11-01 JSON depth ----------

    @Test
    fun jsonDepthIgnoresBracketsInsideStrings() {
        assertEquals(0, HouseHttp.jsonDepth(""))
        assertEquals(1, HouseHttp.jsonDepth("""{"a":1}"""))
        assertEquals(3, HouseHttp.jsonDepth("""{"a":[{"b":1}]}"""))
        // Brackets and an escaped quote inside a string value
        // never count.
        assertEquals(1, HouseHttp.jsonDepth("""{"a":"[[[{\"x\""}"""))
        // Unbalanced closers floor at zero, never negative.
        assertEquals(1, HouseHttp.jsonDepth("]]]["))
    }

    @Test
    fun cappedBodyRefusesPathologicalNesting() {
        val deep = "[".repeat(HouseHttp.MAX_JSON_DEPTH + 1) +
            "]".repeat(HouseHttp.MAX_JSON_DEPTH + 1)
        assertThrows(HouseHttp.BodyTooDeepException::class.java) {
            HouseHttp.cappedBodyText(
                deep.toResponseBody("application/json".toMediaType()),
                HouseHttp.STANDARD_BODY_BYTES,
            )
        }
        // At the ceiling the body still reads normally.
        val atCeiling = "[".repeat(HouseHttp.MAX_JSON_DEPTH) +
            "]".repeat(HouseHttp.MAX_JSON_DEPTH)
        assertEquals(
            atCeiling,
            HouseHttp.cappedBodyText(
                atCeiling.toResponseBody("application/json".toMediaType()),
                HouseHttp.STANDARD_BODY_BYTES,
            ),
        )
    }

    // ---------- B11-02 remote decimal bound ----------

    @Test
    fun remoteDecimalRejectsWildExponents() {
        assertNull(RemoteDecimal.parse("1e100000000"))
        assertNull(RemoteDecimal.parse("1e-100000000"))
        assertNull(RemoteDecimal.parse("1e41"))
        assertNull(RemoteDecimal.parse("9".repeat(51)))
        assertNull(RemoteDecimal.parse("1".repeat(81)))
        assertNull(RemoteDecimal.parse("junk"))
        assertNull(RemoteDecimal.parse(""))
        assertNull(RemoteDecimal.parse(null))
    }

    @Test
    fun remoteDecimalKeepsRealFigures() {
        assertEquals(BigDecimal("1400.25"), RemoteDecimal.parse("1400.25"))
        assertEquals(BigDecimal("0.000000000000123"), RemoteDecimal.parse("0.000000000000123"))
        assertEquals(BigDecimal("1E+40"), RemoteDecimal.parse("1e40"))
        assertEquals(BigDecimal("-12.5"), RemoteDecimal.parse("-12.5"))
        // Zero normalises whatever exponent it arrived with.
        assertEquals(BigDecimal.ZERO, RemoteDecimal.parse("0e-1000000"))
        assertEquals(BigDecimal.ZERO, RemoteDecimal.parse("0.000"))
    }

    @Test
    fun wildPairPriceReadsAsAbsentNotExpansion() {
        val root = json.parseToJsonElement(
            """{"pairs":[{"chainId":"ethereum",""" +
                """"baseToken":{"address":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"},""" +
                """"quoteToken":{"address":"0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2"},""" +
                """"priceUsd":"1e100000000","priceNative":"1",""" +
                """"liquidity":{"usd":1000000}}]}""",
        ).jsonObject
        val wanted = setOf(1L to "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48")
        assertTrue(PriceService.parsePrices(root, wanted).isEmpty())
    }

    // ---------- B11-03 Retry-After overflow ----------

    @Test
    fun retryAfterDeltaSecondsCapsBeforeScaling() {
        assertEquals(90_000L, MarketHttp.parseRetryAfterMillis("90", 1_000L))
        assertEquals(
            MarketHttp.MAX_RETRY_AFTER_SECONDS * 1000L,
            MarketHttp.parseRetryAfterMillis("9223372036854775807", 1_000L),
        )
        assertEquals(
            MarketHttp.MAX_RETRY_AFTER_SECONDS * 1000L,
            MarketHttp.parseRetryAfterMillis("999999999", 1_000L),
        )
    }

    // ---------- DR-08 venue 429 cooldown ----------

    private fun coinbaseBody(count: Int, intervalSec: Long): String {
        val rows = (0 until count).joinToString(",") { i ->
            val start = nowSec - i * intervalSec
            """[$start,1380,1410,1390,1400,12.5]"""
        }
        return "[$rows]"
    }

    private fun venueService(
        urls: MutableList<String>,
        binanceRetryAfterMillis: Long?,
    ): MarketService = MarketService(
        getElement = { throw IllegalStateException("DEX leg must not run") },
        exchangeGetElement = { url ->
            urls += url
            if (url.contains("binance")) {
                throw HttpStatusException(429, binanceRetryAfterMillis, "api.binance.com")
            }
            json.parseToJsonElement(
                coinbaseBody(
                    count = if (url.contains("granularity=3600")) 168 else 96,
                    intervalSec = if (url.contains("granularity=3600")) 3600 else 900,
                ),
            )
        },
        nowMillis = { nowMillis },
    )

    @Test
    fun rateLimited429CoolsVenueDownPastRefreshTick() = runBlocking {
        val urls = mutableListOf<String>()
        val svc = venueService(urls, binanceRetryAfterMillis = null)
        val symbols = ExchangeChartPolicy.forEvm(1, null)
        val first = svc.fetchExchangeChartData(symbols, ChartRange.H24, BigDecimal("1400"))
        assertEquals(ExchangeVenue.COINBASE, first!!.venue)
        assertEquals(2, urls.size)
        // The 45 s live-refresh tick (different range, so no
        // series cache): Binance is cooling down, not re-hit.
        nowMillis += 45_000
        val second = svc.fetchExchangeChartData(symbols, ChartRange.D7, BigDecimal("1400"))
        assertEquals(ExchangeVenue.COINBASE, second!!.venue)
        assertEquals(3, urls.size)
        assertTrue(urls.last().contains("coinbase"))
        // Past the 60 s cooldown floor Binance is tried again.
        nowMillis += MarketService.VENUE_RATE_LIMIT_MILLIS
        val third = svc.fetchExchangeChartData(symbols, ChartRange.D30, BigDecimal("1400"))
        assertEquals(ExchangeVenue.COINBASE, third!!.venue)
        assertTrue(urls.any { it.contains("binance") && it.contains("interval=1d") })
    }

    @Test
    fun rateLimited429HonoursLongerRetryAfter() = runBlocking {
        val urls = mutableListOf<String>()
        val svc = venueService(urls, binanceRetryAfterMillis = 180_000L)
        val symbols = ExchangeChartPolicy.forEvm(1, null)
        svc.fetchExchangeChartData(symbols, ChartRange.H24, BigDecimal("1400"))
        // Past the 60 s floor but inside the server's 180 s
        // ask: still cooling down.
        nowMillis += 90_000
        val second = svc.fetchExchangeChartData(symbols, ChartRange.D7, BigDecimal("1400"))
        assertEquals(ExchangeVenue.COINBASE, second!!.venue)
        assertEquals(1, urls.count { it.contains("binance") })
        // Past the Retry-After: Binance is tried again.
        nowMillis += 100_000
        svc.fetchExchangeChartData(symbols, ChartRange.D30, BigDecimal("1400"))
        assertEquals(2, urls.count { it.contains("binance") })
    }

    // ---------- Settings-hub Back ----------

    @Test
    fun settingsHubBackReturnsToMore() {
        assertTrue(NavPolicy.settingsHubBackReturnsToMore(tabIsSettings = true))
        assertFalse(NavPolicy.settingsHubBackReturnsToMore(tabIsSettings = false))
        // Wiring pin: AppRoot arms that BackHandler and the
        // handler lands on More.
        val appRoot = listOf(
            File("app/src/main/java/com/bawa/wallet/ui/AppRoot.kt"),
            File("src/main/java/com/bawa/wallet/ui/AppRoot.kt"),
        ).first { it.isFile }.readText()
        assertTrue(appRoot.contains("NavPolicy.settingsHubBackReturnsToMore(tab == Tab.SETTINGS)"))
    }
}
