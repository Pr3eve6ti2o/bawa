package com.bawa.wallet

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartPoolCandidate
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.CoinGeckoPolicy
import com.bawa.wallet.market.ExchangeChartPolicy
import com.bawa.wallet.market.ExchangeVenue
import com.bawa.wallet.market.MarketService
import com.bawa.wallet.market.MarketTokenCandidate
import com.bawa.wallet.market.SearchQuery
import com.bawa.wallet.net.HttpStatusException
import com.bawa.wallet.swap.SwapRouteSources
import com.bawa.wallet.ui.GlobalSearchPolicy
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal

/**
 * Batch 5 (minor12h deepen): live-matrix contracts.
 * Search 69 queries 19 Dec: symbol 47/47 first, name 2/6,
 * typo 0/6, contract/mint paste 5/7 — the failures are
 * the tests below. Chart 52 tokens x 3 ranges: 90.4%
 * raw, failures were 1-point pump series blocking rescue
 * and dead venue pairs. Fault injection: 429/500/offline
 * across search/chart/swap must degrade honestly, never
 * false-empty and never publish a wrong series.
 */
class Minor12hBatch5Test {

    private val json = Json { ignoreUnknownKeys = true }
    private val now = 1_800_000_000_000L
    private val old = now - 400L * 86_400_000L
    private val wifMint = "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm"
    private val wsolMint = "So11111111111111111111111111111111111111112"

    private fun candidate(
        symbol: String,
        name: String = symbol,
        chainId: Long = 1,
        contract: String = "0x" + symbol.lowercase().hashCode()
            .toUInt().toString(16).padStart(40, '0'),
        liquidity: String? = "1000000",
        volume: String? = "100000",
        trades: Int? = 1000,
        canonicalRank: Int? = null,
    ) = MarketTokenCandidate(
        chainId = chainId,
        contract = contract,
        symbol = symbol,
        name = name,
        priceUsd = BigDecimal.ONE,
        changeH24 = null,
        liquidityUsd = liquidity?.let { BigDecimal(it) },
        volumeUsdH24 = volume?.let { BigDecimal(it) },
        pairCreatedAtMillis = old,
        canonicalRank = canonicalRank,
        tradesH24 = trades,
    )

    private fun identity(symbol: String, name: String, rank: Int?) =
        MarketService.CanonicalIdentity(symbol, name, rank)

    // ---------- search: paste / name / typo ----------

    @Test
    fun mintPasteItselfRanksFirst() {
        val sol = candidate(
            "SOL", "Wrapped SOL", chainId = -2, contract = wsolMint,
            liquidity = "3291108", volume = "260424",
        )
        val wif = candidate(
            "WIF", "dogwifhat", chainId = -2, contract = wifMint,
            liquidity = "3291108", volume = "260424",
        )
        val merged = MarketService.mergeSearchCandidates(
            listOf(sol, wif), wifMint, now,
        )
        assertEquals(wifMint, merged.first().contract)
    }

    @Test
    fun nameQueryPromotesCanonicalSymbolDiffers() {
        // SPX6900: canonical symbol is SPX; a clone takes
        // the name as its symbol and won tier 0 before.
        val clone = candidate(
            "SPX6900", "SPX6900", chainId = -2,
            contract = "FLjEZpyXGmnpakZy5hCbsXrE1DxDBKizVwekfXCkpump",
            liquidity = "1092", volume = "100",
        )
        val real = candidate(
            "SPX", "SPX6900", chainId = 8453,
            contract = "0x50da645f148798f68ef2d7db7c1cb22a6819bb2c",
            liquidity = "288244", volume = "4786",
            canonicalRank = 130,
        )
        val merged = MarketService.mergeSearchCandidates(
            listOf(clone, real), "SPX6900", now,
            identity("SPX", "SPX6900", 130),
        )
        assertEquals("SPX", merged.first().symbol)
    }

    @Test
    fun nameCloneDemotesWhenNoCanonicalPlatform() {
        // bitcoin: no platform this wallet knows, so no
        // canonical candidate; the BITCOIN-symbol clone
        // must not top Market over WBTC-class matches.
        val clone = candidate(
            "BITCOIN", "Bitcoin", liquidity = "566238",
            volume = "14952",
        )
        val wbtc = candidate(
            "WBTC", "Wrapped BTC", liquidity = "50000000",
            volume = "5000000",
        )
        val merged = MarketService.mergeSearchCandidates(
            listOf(clone, wbtc), "bitcoin", now,
            identity("BTC", "Bitcoin", 1),
        )
        assertEquals("WBTC", merged.first().symbol)
    }

    @Test
    fun fakeMajorMintDemotesBelowRealMatches() {
        // Live APT clone: $4.8B claimed, 31 trades.
        val fake = candidate(
            "APT", "Aptos", chainId = -2,
            contract = "E88itbQfWqe5FS2UH7cfqQwg77cd9t88ZKzkKGG5KYMz",
            liquidity = "4797151980", volume = "226395",
            trades = 31,
        )
        val other = candidate(
            "APT", "Agora Protocol Token", chainId = 56,
            liquidity = "527542", volume = "458", trades = 10,
        )
        val merged = MarketService.mergeSearchCandidates(
            listOf(fake, other), "APT", now,
            identity("APT", "Aptos", 30),
        )
        // Both exact-symbol non-canonical demote together;
        // the trade-capped score must not crown the fake.
        assertEquals(56L, merged.first().chainId)
    }

    @Test
    fun canonicalContractNeverDemotesWhenCgLegFails() {
        // Lexicon identity only (CoinGecko leg failed): the
        // verified PEPE contract must stay first over a
        // PEPE2.0 prefix clone — impersonator demotion is
        // for claimed identity, not address-proven identity.
        val clone = candidate(
            "PEPE2.0", "PEPE2.0",
            contract = "0x0305f515fa978cf87226cf8a9776d25bcfb2cc0b",
            liquidity = "88742", volume = "500", trades = 10,
        )
        val real = candidate(
            "PEPE", "Pepe",
            contract = "0x6982508145454ce325ddbe47a25d4ec3d2311933",
            liquidity = "22409170", volume = "2249424",
            trades = 1200,
        )
        val merged = MarketService.mergeSearchCandidates(
            listOf(clone, real), "PEPE", now,
            identity("PEPE", "Pepe", 30),
        )
        assertEquals(
            "0x6982508145454ce325ddbe47a25d4ec3d2311933",
            merged.first().contract,
        )
    }

    @Test
    fun typoResolvesUniqueLexiconMajor() {
        for ((typo, id) in listOf(
            "etherum" to "ethereum",
            "bitcon" to "bitcoin",
            "dogwifht" to "dogwifcoin",
            "solanna" to "solana",
            "chainlnk" to "chainlink",
            "pepee" to "pepe",
        )) {
            val hit = SearchQuery.fuzzyMatch(
                typo, CoinGeckoPolicy.LEXICON,
                { it.symbol }, { it.name },
            )
            assertEquals(typo, id, hit?.id)
        }
        // Exact and short queries never fuzzy-resolve.
        assertNull(
            SearchQuery.fuzzyMatch(
                "pepe", CoinGeckoPolicy.LEXICON,
                { it.symbol }, { it.name },
            ),
        )
        assertNull(
            SearchQuery.fuzzyMatch(
                "sol", CoinGeckoPolicy.LEXICON,
                { it.symbol }, { it.name },
            ),
        )
        // Gibberish resolves to nothing, never a guess.
        assertNull(
            SearchQuery.fuzzyMatch(
                "zzzzqq", CoinGeckoPolicy.LEXICON,
                { it.symbol }, { it.name },
            ),
        )
    }

    @Test
    fun typoCloneDemotesBelowCanonical() {
        val clone = candidate(
            "pepee", "pepee", chainId = -2,
            contract = "6CRKnsuuaGjZej9BT8HfGZLy4kZ6Jq5iUjSAiEuApump",
            liquidity = "4210", volume = "0", trades = 3,
        )
        val real = candidate(
            "PEPE", "Pepe",
            contract = "0x6982508145454ce325ddbe47a25d4ec3d2311933",
            liquidity = "22849806", volume = "4000000",
            canonicalRank = MarketService.FUZZY_CANONICAL_RANK,
        )
        val merged = MarketService.mergeSearchCandidates(
            listOf(clone, real), "pepee", now,
            identity("PEPE", "Pepe", MarketService.FUZZY_CANONICAL_RANK),
        )
        assertEquals("PEPE", merged.first().symbol)
    }

    @Test
    fun pseudoNativeAndGiantSymbolNeverCandidates() {
        val pseudo = candidate(
            "ETH", "Ethereum",
            contract = "0x" + "e".repeat(40),
            liquidity = "52920679", volume = "9000000",
        )
        val real = candidate(
            "WETH", "Wrapped Ether",
            contract = "0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2",
        )
        val merged = MarketService.mergeSearchCandidates(
            listOf(pseudo, real), "ETH", now,
            identity("ETH", "Ethereum", 2),
        )
        assertEquals(listOf("WETH"), merged.map { it.symbol })

        val dex = json.parseToJsonElement(
            """{"pairs":[
              {"chainId":"solana","pairAddress":"p1",
               "baseToken":{"address":"MintA","symbol":"${"X".repeat(80)}","name":"Spam"},
               "quoteToken":{"address":"$wsolMint","symbol":"SOL","name":"Wrapped SOL"},
               "priceUsd":"1","priceNative":"0.01",
               "liquidity":{"usd":1000},"volume":{"h24":100},
               "txns":{"h24":{"buys":5,"sells":5}},
               "pairCreatedAt":$old}
            ]}""",
        )
        val parsed = MarketService.parseSearchResults(dex, now, "spam")
        assertTrue(parsed.none { it.symbol.length > 24 })
    }

    @Test
    fun localTypoRankForgivesNativeMajors() {
        assertEquals(
            4,
            GlobalSearchPolicy.tokenRank("ETH", "Ethereum", "etherum"),
        )
        assertEquals(
            4,
            GlobalSearchPolicy.tokenRank("BTC", "Bitcoin", "bitcon"),
        )
        assertEquals(
            4,
            GlobalSearchPolicy.tokenRank("SOL", "Solana", "solanna"),
        )
        // Real matches still outrank the typo rank.
        assertEquals(
            0,
            GlobalSearchPolicy.tokenRank("ETH", "Ethereum", "ETH"),
        )
        assertNull(
            GlobalSearchPolicy.tokenRank("ETH", "Ethereum", "zzzzqq"),
        )
    }

    @Test
    fun lpTokenAndPrefixDoNotBeatExactSymbol() {
        val lp = candidate(
            "SOL-USDC", "SOL-USDC", chainId = -2,
            contract = "G557w7eM3TzJ8aQtWfKzDe5DrfYRWh65NRtZJ8EuAcJv",
            liquidity = "1002883727", volume = "900666",
        )
        val wsol = candidate(
            "SOL", "Wrapped SOL", chainId = -2, contract = wsolMint,
            liquidity = "14457195", volume = "59179265",
        )
        val merged = MarketService.mergeSearchCandidates(
            listOf(lp, wsol), "SOL", now,
            identity("SOL", "Solana", 5),
        )
        assertEquals(wsolMint, merged.first().contract)
    }

    // ---------- chart: 1-point + venue pairs ----------

    private fun ohlcv(points: Int, close: String) =
        json.parseToJsonElement(
            """{"data":{"attributes":{"ohlcv_list":[
              ${if (points >= 1) "[1700000000,$close,$close,$close,$close,1.0]" else ""}
              ${if (points >= 2) ",[1700000900,$close,$close,$close,$close,1.0]" else ""}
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
    fun onePointPoolAdvancesToNextPool() = runBlocking {
        val svc = service { url ->
            when {
                url.contains("poolOne") -> ohlcv(1, "2.0")
                url.contains("poolTwo") -> ohlcv(2, "2.0")
                else -> throw IllegalStateException("unexpected $url")
            }
        }
        val (points, _) = svc.fetchChartData(
            Chain.byIdOrNull(1)!!,
            listOf(
                ChartPoolCandidate("poolOne", "base"),
                ChartPoolCandidate("poolTwo", "base"),
            ),
            ChartRange.H24,
            referenceUsd = BigDecimal("2.0"),
            contract = null,
        )
        assertEquals(2, points.size)
    }

    @Test
    fun deadVenuePairsExcluded() {
        // Live-verified 19 Dec: these pairs 404.
        val usdc = ExchangeChartPolicy.forEvm(
            1, "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48",
        )!!
        assertNull(usdc.symbolFor(ExchangeVenue.COINBASE))
        val dai = ExchangeChartPolicy.forEvm(
            1, "0x6b175474e89094c44da98b954eedeac495271d0f",
        )!!
        assertNull(dai.symbolFor(ExchangeVenue.BITSTAMP))
        val mnt = ExchangeChartPolicy.forEvm(5000, null)!!
        assertNull(mnt.symbolFor(ExchangeVenue.COINBASE))
        val okb = ExchangeChartPolicy.forEvm(196, null)!!
        assertNull(okb.symbolFor(ExchangeVenue.COINBASE))
        val rune = ExchangeChartPolicy.forNonEvmKind("RUNE")!!
        assertNull(rune.symbolFor(ExchangeVenue.COINBASE))
        // Wrapped natives rescue via underlying pair.
        val wmnt = ExchangeChartPolicy.forEvm(
            5000, "0x78c1b0c915c4faa5fffac6cabf0219da63d7f4cb8",
        )
        assertEquals("MNT", wmnt?.base)
        val wxdai = ExchangeChartPolicy.forEvm(
            100, "0xe91d153e0b41518a2ce8dd3d7944fa863463a97d",
        )
        assertEquals("DAI", wxdai?.base)
        val wokb = ExchangeChartPolicy.forEvm(
            196, "0xe538905cf8410324e03a5a23c1c177a474d59b2b",
        )
        assertEquals("OKB", wokb?.base)
    }

    // ---------- fault injection ----------

    @Test
    fun searchPartialFailureKeepsResults() = runBlocking {
        val svc = service { url ->
            when {
                url.contains("dexscreener") ->
                    throw HttpStatusException(500, null, "dex")
                url.contains("geckoterminal") -> json.parseToJsonElement(
                    """{"data":[]}""",
                )
                url.contains("coingecko") ->
                    throw HttpStatusException(429, 60_000L, "cg")
                else -> throw IllegalStateException(url)
            }
        }
        // BH-513: GT answered empty, others failed — honest
        // empty with partialFailure named, not a failure
        // card; only all-sources-down throws.
        val outcome = svc.searchTokensOutcome("PEPE")
        assertTrue(outcome.candidates.isEmpty())
        assertTrue(outcome.partialFailure)
    }

    @Test
    fun searchOfflineThrowsNeverEmpty() = runBlocking {
        val svc = service {
            throw java.io.IOException("offline")
        }
        try {
            svc.searchTokensOutcome("PEPE")
            fail("expected throw offline")
        } catch (expected: Exception) {
            assertTrue(
                expected is java.io.IOException ||
                    expected.cause is java.io.IOException,
            )
        }
    }

    @Test
    fun chartGt429FallsToCoinGecko() = runBlocking {
        val svc = service { url ->
            when {
                url.contains("geckoterminal") ->
                    throw HttpStatusException(429, 60_000L, "gt")
                url.contains("coingecko") -> json.parseToJsonElement(
                    """{"prices":[[1700000000000,2.0],[1700003600000,2.1]]}""",
                )
                else -> throw IllegalStateException(url)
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
    fun chartAllTiersFailThrowsHonestly() = runBlocking {
        val svc = service { url ->
            if (url.contains("coingecko")) {
                throw HttpStatusException(500, null, "cg")
            } else {
                throw HttpStatusException(500, null, "gt")
            }
        }
        try {
            svc.fetchChartData(
                Chain.byIdOrNull(1)!!,
                listOf(ChartPoolCandidate("poolX", "base")),
                ChartRange.H24,
                referenceUsd = BigDecimal("2.0"),
                contract = "0x6982508145454ce325ddbe47a25d4ec3d2311933",
            )
            fail("expected chart failure to surface")
        } catch (expected: Exception) {
            assertTrue(expected is HttpStatusException)
        }
    }

    @Test
    fun swapOneSource429OtherEmptyStillThrowsPrimary() {
        val lifiFailure = HttpStatusException(429, 60_000L, "lifi")
        try {
            SwapRouteSources.merge(
                Result.failure(lifiFailure),
                Result.success(emptyList()),
            )
            fail("expected primary failure")
        } catch (expected: HttpStatusException) {
            assertEquals(429, expected.code)
        }
        // Both fail: Kyber attached suppressed, not swallowed.
        val kyberFailure = HttpStatusException(500, null, "kyber")
        try {
            SwapRouteSources.merge(
                Result.failure(lifiFailure),
                Result.failure(kyberFailure),
            )
            fail("expected primary failure")
        } catch (expected: HttpStatusException) {
            assertTrue(expected.suppressed.contains(kyberFailure))
        }
    }
}
