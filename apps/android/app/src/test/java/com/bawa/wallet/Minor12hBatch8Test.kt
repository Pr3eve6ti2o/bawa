package com.bawa.wallet

import com.bawa.wallet.market.ChartFallbackPolicy
import com.bawa.wallet.market.ChartPoolCandidate
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.ChartScrubPolicy
import com.bawa.wallet.market.ChartTooNewException
import com.bawa.wallet.market.MarketService
import com.bawa.wallet.market.PairStats
import com.bawa.wallet.nft.NftCollection
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftLeg
import com.bawa.wallet.nonevm.SpotPrices
import com.bawa.wallet.ui.screens.orderedNftItems
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal

/**
 * Batch 8 (minor12h deepen): pump-newest charts, NFT
 * round-robin, accessibility/perf pins.
 *
 * Pump root cause (live 19 Dec 2026): newest pump.fun
 * pools answer ONE price-consistent candle at minute/15,
 * /5 and /1 — the token is minutes old. Not a sanity
 * discard (neither side contradicts the page price) and
 * not bonding-curve vs pool pricing. Fix: 1-minute finer
 * retry, honest too-new state, checkpoint-fallback age
 * gate (Dex states since-launch change on every window).
 */
class Minor12hBatch8Test {

    private val json = Json { ignoreUnknownKeys = true }
    private val now = 1_800_000_000_000L

    private fun ohlcv(rows: List<Pair<Long, String>>) =
        json.parseToJsonElement(
            """{"data":{"attributes":{"ohlcv_list":[
              ${rows.joinToString(",") { (ts, close) ->
                "[$ts,$close,$close,$close,$close,1.0]"
            }}
            ]}}}""",
        )

    private fun service(
        fetcher: suspend (String) -> kotlinx.serialization.json.JsonElement,
    ) = MarketService(
        getElement = fetcher,
        chartRetryDelayMillis = 0,
        rateLimitPauseMillis = 0,
        nowMillis = { now },
    )

    @Test
    fun newestPumpChartsFromOneMinuteBuckets() = runBlocking {
        val urls = mutableListOf<String>()
        val svc = service { url ->
            urls += url
            when {
                url.contains("aggregate=1") -> ohlcv(
                    listOf(
                        1_700_000_000L to "0.000002",
                        1_700_000_060L to "0.000003",
                        1_700_000_120L to "0.0000025",
                    ),
                )
                else -> ohlcv(listOf(1_700_000_000L to "0.0000025"))
            }
        }
        val (points, candles) = svc.fetchSolanaChartData(
            listOf(ChartPoolCandidate("pumpPool", "base")),
            ChartRange.H24,
            referenceUsd = BigDecimal("0.0000025"),
            mint = "NewestMint111111111111111111111111111pump",
        )
        assertEquals(3, points.size)
        assertEquals(3, candles.size)
        assertTrue(urls.any { it.contains("ohlcv/minute?aggregate=1") })
    }

    @Test
    fun oneBucketEvenAtOneMinuteIsTooNewNotFailure() = runBlocking {
        val svc = service {
            ohlcv(listOf(1_700_000_000L to "0.0000025"))
        }
        try {
            svc.fetchSolanaChartData(
                listOf(ChartPoolCandidate("pumpPool", "base")),
                ChartRange.D30,
                referenceUsd = BigDecimal("0.0000025"),
                mint = "NewestMint111111111111111111111111111pump",
            )
            fail("expected ChartTooNewException")
        } catch (expected: ChartTooNewException) {
            // Honest reason, not a generic failure.
        }
    }

    @Test
    fun bothSidesContradictingIsNotTooNew() = runBlocking {
        // Close $58 (the SOL quote side) under a pump price:
        // side correction fetches quote, also $58 — a real
        // sanity discard, never dressed as too-new.
        val svc = service {
            ohlcv(listOf(1_700_000_000L to "58.0"))
        }
        val (points, _) = svc.fetchSolanaChartData(
            listOf(ChartPoolCandidate("pumpPool", "base")),
            ChartRange.H24,
            referenceUsd = BigDecimal("0.0000025"),
            mint = "NewestMint111111111111111111111111111pump",
        )
        assertTrue(points.isEmpty())
    }

    private fun stats(ageMillis: Long?) = PairStats(
        pairAddress = "pool",
        chartPairAddress = "pool",
        dexId = "pumpfun",
        priceUsd = BigDecimal("0.000003472"),
        changeH24 = BigDecimal("-32.72"),
        changeH6 = BigDecimal("-32.72"),
        changeH1 = BigDecimal("-32.72"),
        volumeH24 = null,
        liquidityUsd = null,
        marketCap = null,
        fdv = null,
        pairCreatedAtMillis = ageMillis?.let { now - it },
    )

    @Test
    fun checkpointFallbackNeverPredatesThePair() {
        val nowSec = now / 1000
        // 71 seconds old (live sample): no window is known,
        // no fabricated -24h point.
        assertTrue(
            ChartFallbackPolicy.fallbackPoints(
                stats(71_000L), ChartRange.H24, nowSec,
            ).isEmpty(),
        )
        // 2 hours old: only the h1 checkpoint + now.
        val twoHours = ChartFallbackPolicy.fallbackPoints(
            stats(2 * 3_600_000L), ChartRange.H24, nowSec,
        )
        assertEquals(2, twoHours.size)
        assertEquals(nowSec - 3_600L, twoHours[0].epochSeconds)
        // 25 hours old: full legacy shape.
        assertEquals(
            4,
            ChartFallbackPolicy.fallbackPoints(
                stats(25 * 3_600_000L), ChartRange.H24, nowSec,
            ).size,
        )
        // Unknown creation: legacy shape (silence proves
        // nothing about youth).
        assertEquals(
            4,
            ChartFallbackPolicy.fallbackPoints(
                stats(null), ChartRange.H24, nowSec,
            ).size,
        )
    }

    @Test
    fun scrubStepReadsTheSeriesNotTheRange() {
        val minutePoints = (0..4).map {
            com.bawa.wallet.market.ChartPoint(
                1_700_000_000L + it * 60L, BigDecimal.ONE,
            )
        }
        assertEquals(
            60L,
            ChartScrubPolicy.effectiveStepSeconds(
                minutePoints.map { it.epochSeconds },
                ChartRange.D30,
            ),
        )
        // Span is the recorded 4 minutes (mega token-chart:
        // first->last point), not + a nominal day.
        assertEquals(
            240L,
            ChartScrubPolicy.lineSpanSeconds(
                minutePoints, ChartRange.D30,
            ),
        )
        // Sparse hourly under H24 keeps the 900s gap rule.
        assertEquals(
            900L,
            ChartScrubPolicy.effectiveStepSeconds(
                listOf(0L, 3_600L, 7_200L), ChartRange.H24,
            ),
        )
    }

    // ---------- NFT round-robin ----------

    private fun item(
        id: String,
        name: String?,
        image: String?,
        collection: String?,
        contract: String = "0xaaa",
        chainId: Long = 1,
    ) = NftItem(
        chainId = chainId, contract = contract, tokenId = id,
        name = name, imageUrl = image,
        collectionName = collection, collectionSymbol = null,
        tokenType = "ERC-721", description = null,
        attributes = emptyList(), source = NftLeg.ROUTESCAN,
    )

    @Test
    fun nftFloodTierZeroDoesNotFillFirstScreen() {
        // Batch7 live shape: one named+art flood, other
        // collections named-only / placeholder. Round 0
        // must show every collection's best item.
        val flood = (1..10).map {
            item("c$it", "Condor", "https://example.com/c.png", "Condor")
        }
        val ordered = orderedNftItems(
            listOf(
                NftCollection("0xaaa", "Condor", null, "ERC-721", flood, 534),
                NftCollection(
                    "0xbbb", "Seals", null, "ERC-721",
                    listOf(item("s1", "Seal", null, "Seals", "0xbbb")), 1,
                ),
                NftCollection(
                    "0xccc", "Apes", null, "ERC-721",
                    listOf(item("a1", null, null, "Apes", "0xccc")), 1,
                ),
            ),
        )
        assertEquals(listOf("c1", "s1", "a1"), ordered.take(3).map { it.tokenId })
        assertEquals(12, ordered.size)
    }

    @Test
    fun nftSameNameEditionsShareOneTurn() {
        // Same collection name split across contracts and
        // chains is ONE queue, not one turn per edition.
        val editions = (1..4).map { i ->
            NftCollection(
                "0x00$i", "Condor", null, "ERC-721",
                listOf(
                    item(
                        "c$i", "Condor", "https://example.com/c.png",
                        "Condor", "0x00$i", chainId = i.toLong(),
                    ),
                ),
                i.toLong(),
            )
        }
        val ordered = orderedNftItems(
            editions + NftCollection(
                "0xbbb", "Seals", null, "ERC-721",
                listOf(
                    item(
                        "s1", "Seal", "https://example.com/s.png",
                        "Seals", "0xbbb",
                    ),
                ),
                1,
            ),
        )
        assertEquals("s1", ordered[1].tokenId)
        assertEquals(5, ordered.size)
    }

    @Test
    fun nftUnnamedSameContractAcrossChainsSharesTurn() {
        val ordered = orderedNftItems(
            listOf(
                NftCollection(
                    "0xa0bd", null, null, "ERC-721",
                    listOf(item("a1", null, null, null, "0xa0bd", 534)), 534,
                ),
                NftCollection(
                    "0xa0bd", null, null, "ERC-721",
                    listOf(item("a2", null, null, null, "0xa0bd", 43114)), 43114,
                ),
                NftCollection(
                    "0xfA5B", null, null, "ERC-721",
                    listOf(item("b1", null, null, null, "0xfA5B", 43114)), 43114,
                ),
            ),
        )
        assertEquals("b1", ordered[1].tokenId)
    }

    // ---------- perf: batched spot parse ----------

    @Test
    fun spotBatchParseKeepsOnlyPricedSymbols() {
        val root = json.parseToJsonElement(
            """[
              {"symbol":"BTCUSDT","price":"100000.00"},
              {"symbol":"SOLUSDT","price":"58.45"},
              {"symbol":"BROKEN","price":"0"},
              {"symbol":"NOPRICE"}
            ]""",
        ).jsonArray
        val prices = SpotPrices.parsePrices(root)
        assertEquals(2, prices.size)
        assertEquals(
            0, BigDecimal("58.45").compareTo(prices["SOLUSDT"]),
        )
    }
}
