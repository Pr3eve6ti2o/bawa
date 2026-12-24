package com.bawa.wallet

import com.bawa.wallet.data.DigestPins
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.MarketService
import com.bawa.wallet.market.MarketTokenCandidate
import com.bawa.wallet.market.RangeStatsPolicy
import com.bawa.wallet.market.SearchQuery
import com.bawa.wallet.nonevm.SplTokens
import com.bawa.wallet.swap.PickerOption
import com.bawa.wallet.swap.SwapCataloguePolicy
import com.bawa.wallet.swap.SwapCatalogueService
import com.bawa.wallet.swap.SwapTokenKey
import com.bawa.wallet.tokens.TokenRegistry
import com.bawa.wallet.ui.GlobalSearchPolicy
import com.bawa.wallet.ui.screens.AddTokenInputError
import com.bawa.wallet.ui.screens.addTokenInputError
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * fixall Batch B regressions (bughunt6h BH-102/503/504/701,
 * BH-007/304/513/708, BH-702, BH-713, BH-310, BH-803,
 * BH-506): token identity / search ranking / chart %.
 */
class FixAllBatchBTest {

    private val now = 1_800_000_000_000L
    private val old = now - 400L * 86_400_000L
    private val pepe = "0x6982508145454Ce325dDbE47a25d4ec3d2311933"
    private val shib = "0x95ad61b0a150d79219dcf64e1e6cc01f0b64c4ce"
    private val json = Json { ignoreUnknownKeys = true }

    private fun candidate(
        symbol: String,
        name: String,
        chainId: Long = 1L,
        contract: String = "0x" + "1".repeat(40),
        price: String? = "1",
        liquidity: String = "1000000",
        volume: String? = "100000",
        canonicalRank: Int? = null,
        trades: Int? = 500,
    ) = MarketTokenCandidate(
        chainId = chainId,
        contract = contract,
        symbol = symbol,
        name = name,
        priceUsd = price?.let { BigDecimal(it) },
        changeH24 = null,
        liquidityUsd = BigDecimal(liquidity),
        volumeUsdH24 = volume?.let { BigDecimal(it) },
        pairCreatedAtMillis = old,
        canonicalRank = canonicalRank,
        tradesH24 = trades,
    )

    private fun option(
        symbol: String,
        name: String,
        contract: String,
        verified: Boolean,
        sourceVerified: Boolean = false,
        source: String = "catalogue",
        flagged: Boolean = false,
    ) = PickerOption(
        key = SwapTokenKey(1L, contract),
        symbol = symbol,
        name = name,
        decimals = 18,
        verified = verified,
        source = source,
        sourceVerified = sourceVerified,
        flagged = flagged,
    )

    // ---------- BH-102/503/504/701 canonical registry ----------

    @Test
    fun canonicalPepeShibInRegistryWithDigestPin() {
        val p = TokenRegistry.find(1L, pepe)
        assertNotNull(p)
        assertEquals("PEPE", p!!.symbol)
        assertEquals(18, p.decimals)
        val s = TokenRegistry.find(1L, shib.uppercase().replace("0X", "0x"))
        assertNotNull(s)
        assertEquals("SHIB", s!!.symbol)
        assertEquals(18, s.decimals)
        assertEquals(
            DigestPins.REGISTRY_SHA256,
            DigestPins.registryDigest(TokenRegistry.BUNDLED),
        )
    }

    @Test
    fun pasteCanonicalPepeIsRecognised() {
        // BH-503: paste hits from the local index must find
        // canonical PEPE now that the registry carries it.
        val records = TokenRegistry.BUNDLED.map { info ->
            GlobalSearchPolicy.LocalTokenRecord(
                key = GlobalSearchPolicy.tokenKey(info.chainId, info.contract),
                chainId = info.chainId,
                contract = info.contract,
                symbol = info.symbol,
                name = info.name,
                held = false,
                registryVerified = true,
            )
        }
        val hits = GlobalSearchPolicy.pasteHits(records, pepe.lowercase())
        assertEquals(listOf("PEPE"), hits.map { it.symbol })
        assertTrue(hits.single().registryVerified)
    }

    @Test
    fun pickerSearchCanonicalFirstImpostorLabelled() {
        // BH-102: payload-verified impostor must not outrank
        // canonical, and must wear the Unverified chip.
        val impostor = option(
            "PEPE", "Pepe Community",
            "0xbe04000000000000000000000000000000005bd6",
            verified = false, sourceVerified = true,
        )
        val canonical = option("PEPE", "Pepe", pepe, verified = true)
        val pepecoin = option(
            "pepecoin", "pepecoin",
            "0x" + "2".repeat(40), verified = false,
        )
        val hits = SwapCataloguePolicy.Index(
            listOf(impostor, pepecoin, canonical),
        ).search("PEPE")
        assertEquals(pepe, hits.first().key.contract)
        assertTrue(
            SwapCataloguePolicy.showUnverifiedChip(impostor, symbolClash = true),
        )
        assertFalse(
            SwapCataloguePolicy.showUnverifiedChip(canonical, symbolClash = true),
        )
        // A lone catalogue row: interstitial gates, no chip.
        assertFalse(
            SwapCataloguePolicy.showUnverifiedChip(impostor, symbolClash = false),
        )
        // Search-merged rows always chip when unverified.
        assertTrue(
            SwapCataloguePolicy.showUnverifiedChip(
                impostor.copy(source = "search"), symbolClash = false,
            ),
        )
    }

    @Test
    fun pickerSearchShibCanonicalFirst() {
        val rows = listOf(
            option("SHIB", "ShibaCoin", "0x" + "3".repeat(40), false, true),
            option("SOU", "Shib Owes You", "0x" + "4".repeat(40), false),
            option("SHIB", "SHIBA INU", shib, verified = true),
            option("WETH", "Wrapped Ether", "0x" + "5".repeat(40), true),
        )
        val hits = SwapCataloguePolicy.Index(rows).search("SHIB")
        assertEquals(shib, hits.first().key.contract)
        assertTrue(hits.none { it.symbol == "WETH" })
    }

    @Test
    fun catalogueParseRegistryRowIsWalletVerified() {
        // BH-701: LI.FI payload without a verified mark must
        // not make canonical SHIB "Unverified"; a payload-
        // verified impostor stays wallet-unverified.
        val body = """{"tokens":{"1":[
            {"address":"$shib","symbol":"SHIB","name":"SHIBA INU",
             "decimals":18,"verificationStatus":"unverified"},
            {"address":"0xbe04000000000000000000000000000000005bd6",
             "symbol":"PEPE","name":"Pepe Community","decimals":18,
             "verificationStatus":"verified"}
        ]}}"""
        val rows = SwapCatalogueService.parse(1L, body)
        val shibRow = rows.first { it.symbol == "SHIB" }
        assertTrue(shibRow.verified)
        val impostor = rows.first { it.name == "Pepe Community" }
        assertFalse(impostor.verified)
        assertTrue(impostor.sourceVerified)
    }

    // ---------- BH-007/304/513/708 search ranking ----------

    @Test
    fun gibberishAndPartialQueriesReturnNoUnrelatedRows() {
        val junk = listOf(
            candidate("QQQ", "Invesqo QQQ", contract = "0x" + "6".repeat(40)),
            candidate("DOLA", "Dola", contract = "0x" + "7".repeat(40)),
            candidate("WETH", "Wrapped Ether", contract = "0x" + "8".repeat(40)),
        )
        assertTrue(
            MarketService.mergeSearchCandidates(junk, "a".repeat(100), now)
                .isEmpty(),
        )
        assertTrue(
            MarketService.mergeSearchCandidates(junk, "0x123", now).isEmpty(),
        )
        assertTrue(
            MarketService.mergeSearchCandidates(junk, "zzzzqqqq", now)
                .isEmpty(),
        )
    }

    @Test
    fun multiWordQueryMatchesRealTokens() {
        val wif = candidate(
            "WIF", "dogwifhat", chainId = -2L,
            contract = "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm",
        )
        val junk = candidate(
            "JOB", "DogWifJob", chainId = -2L,
            contract = "JobMint11111111111111111111111111111111111",
        )
        val merged = MarketService.mergeSearchCandidates(
            listOf(junk, wif), "WIF PEPE", now,
        )
        assertEquals("WIF", merged.first().symbol)
        assertEquals(2, SearchQuery.relevanceTier("WIF", "dogwifhat", "WIF PEPE"))
    }

    @Test
    fun bidiSpoofNameIsSanitised() {
        val spoof = candidate(
            "PEEP", "\u202ELLUKSPEEP", contract = "0x" + "9".repeat(40),
        )
        val merged = MarketService.mergeSearchCandidates(
            listOf(spoof), "PEEP", now,
        )
        assertEquals("LLUKSPEEP", merged.single().name)
        assertFalse(merged.single().name.any { it == '\u202E' })
    }

    @Test
    fun marketWarningsLabelImpostorsAndPriceDivergence() {
        // BH-708 MOG: $0.05 impostor beside proven real.
        val real = candidate(
            "MOG", "Mog Coin", contract = "0x" + "a".repeat(40),
            price = "0.0000005244", canonicalRank = 200,
        )
        val fake = candidate(
            "MOG", "Mog Coin", contract = "0x" + "b".repeat(40),
            price = "0.05",
        )
        val all = listOf(real, fake)
        assertEquals(
            GlobalSearchPolicy.MarketWarning.NONE,
            GlobalSearchPolicy.marketWarning(real, all),
        )
        assertEquals(
            GlobalSearchPolicy.MarketWarning.PRICE_DIFFERS,
            GlobalSearchPolicy.marketWarning(fake, all),
        )
        // BH-803 wrong-chain lead: sole SUI-on-Solana row.
        val wrongChain = candidate(
            "SUI", "Sui", chainId = -2L,
            contract = "SuiMint111111111111111111111111111111111111",
            price = "0.56",
        )
        assertEquals(
            GlobalSearchPolicy.MarketWarning.UNVERIFIED,
            GlobalSearchPolicy.marketWarning(wrongChain, listOf(wrongChain)),
        )
        // BH-504 WIF on Unichain beside canonical WIF.
        val wifReal = candidate(
            "WIF", "dogwifhat", chainId = -2L,
            contract = "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm",
            price = "0.11",
        )
        val wifClone = candidate(
            "WIF", "dogwifhat", chainId = 130L,
            contract = "0x" + "c".repeat(40), price = null,
        )
        assertEquals(
            GlobalSearchPolicy.MarketWarning.UNVERIFIED,
            GlobalSearchPolicy.marketWarning(wifClone, listOf(wifReal, wifClone)),
        )
        assertEquals(
            GlobalSearchPolicy.MarketWarning.NONE,
            GlobalSearchPolicy.marketWarning(wifReal, listOf(wifReal, wifClone)),
        )
    }

    @Test
    fun pricedRowBeatsPricelessTwin() {
        val priceless = candidate(
            "PEPE", "Pepe", contract = "0x" + "d".repeat(40),
            price = null, canonicalRank = 30,
        )
        val priced = candidate(
            "PEPE", "Pepe", contract = pepe.lowercase(),
            price = "0.000003882", canonicalRank = 30,
        )
        val merged = MarketService.mergeSearchCandidates(
            listOf(priceless, priced), "PEPE", now,
        )
        assertEquals(pepe.lowercase(), merged.first().contract)
    }

    @Test
    fun yourTokensOrderByHeldValue() {
        fun record(symbol: String, value: String) =
            GlobalSearchPolicy.LocalTokenRecord(
                key = "1:0x" + symbol.lowercase().repeat(40).take(40),
                chainId = 1L,
                contract = "0x" + "e".repeat(40),
                symbol = symbol,
                name = symbol,
                held = true,
                registryVerified = true,
                usdValue = BigDecimal(value),
            )
        // Same rank (name containment): value decides.
        val hits = GlobalSearchPolicy.searchLocalTokens(
            listOf(record("AAA", "1"), record("AAB", "100")), "AA",
        )
        assertEquals("AAB", hits.first().symbol)
    }

    // ---------- BH-513/803 sources banner + empty honesty ----------

    private fun service(fetcher: suspend (String) -> JsonElement) =
        MarketService(
            getElement = fetcher,
            chartRetryDelayMillis = 0,
            rateLimitPauseMillis = 0,
            nowMillis = { now },
        )

    @Test
    fun gibberishWithOneFailedSourceIsHonestEmptyNotFailure() = runBlocking {
        val svc = service { url ->
            when {
                "dexscreener" in url ->
                    json.parseToJsonElement("""{"pairs":null}""")
                "geckoterminal" in url ->
                    throw com.bawa.wallet.net.HttpStatusException(429)
                else -> json.parseToJsonElement("""{"coins":[]}""")
            }
        }
        val outcome = svc.searchTokensOutcome("zzzzqqqq")
        assertTrue(outcome.candidates.isEmpty())
        assertTrue(outcome.partialFailure)
    }

    @Test
    fun allSourcesFailingStillThrows() = runBlocking {
        val svc = service {
            throw com.bawa.wallet.net.HttpStatusException(500)
        }
        try {
            svc.searchTokensOutcome("PEPE")
            fail("all sources failing must throw")
        } catch (e: com.bawa.wallet.net.HttpStatusException) {
            assertEquals(500, e.code)
        }
    }

    @Test
    fun sourcesBannerOnlyWhenIdentityMayBeMissing() {
        val proven = candidate("PEPE", "Pepe", contract = pepe.lowercase())
        val unproven = candidate(
            "XYZ", "XYZ Token", contract = "0x" + "f".repeat(40),
        )
        assertFalse(
            GlobalSearchPolicy.showSourcesBanner(true, listOf(proven, unproven)),
        )
        assertTrue(
            GlobalSearchPolicy.showSourcesBanner(true, listOf(unproven)),
        )
        assertTrue(GlobalSearchPolicy.showSourcesBanner(true, emptyList()))
        assertFalse(
            GlobalSearchPolicy.showSourcesBanner(false, listOf(unproven)),
        )
    }

    @Test
    fun partialAddressDiagnosis() {
        assertTrue(GlobalSearchPolicy.isPartialAddress("0x123"))
        assertTrue(GlobalSearchPolicy.isPartialAddress("0x69825081"))
        assertTrue(GlobalSearchPolicy.isPartialAddress("0x" + "a".repeat(41)))
        assertFalse(GlobalSearchPolicy.isPartialAddress(pepe))
        assertFalse(GlobalSearchPolicy.isPartialAddress("PEPE"))
        assertFalse(GlobalSearchPolicy.isPartialAddress("0xZZZ"))
    }

    // ---------- BH-702 pump.fun identity ----------

    @Test
    fun unnamedMintNeverInventsTicker() {
        assertEquals("Unknown", SplTokens.UNKNOWN_SYMBOL)
        assertEquals(
            "Token · Dtci…pump",
            SplTokens.unnamedLabel("DtcicPCK111111111111111111111111111MYxZpump"),
        )
    }

    // ---------- BH-713 add-token invalid contract ----------

    @Test
    fun addTokenInputDiagnosisIsLocalAndPrecise() {
        assertEquals(
            AddTokenInputError.INVALID_CONTRACT,
            addTokenInputError(isSolana = false, contract = "0x123"),
        )
        assertEquals(
            AddTokenInputError.INVALID_CONTRACT,
            addTokenInputError(isSolana = false, contract = "not-an-address"),
        )
        assertNull(addTokenInputError(isSolana = false, contract = pepe))
        assertNull(addTokenInputError(isSolana = false, contract = ""))
        assertEquals(
            AddTokenInputError.INVALID_MINT,
            addTokenInputError(isSolana = true, contract = "0x123"),
        )
        assertNull(
            addTokenInputError(
                isSolana = true,
                contract = "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm",
            ),
        )
    }

    // ---------- BH-506 chart % follows range ----------

    @Test
    fun chartPercentFollowsSelectedRange() {
        val points = listOf(
            ChartPoint(1_700_000_000L, BigDecimal("100")),
            ChartPoint(1_700_100_000L, BigDecimal("80")),
            ChartPoint(1_700_200_000L, BigDecimal("60")),
        )
        val changeH24 = BigDecimal("4.19")
        assertEquals(
            changeH24,
            RangeStatsPolicy.rangeChangePct(points, ChartRange.H24, changeH24),
        )
        val d30 = RangeStatsPolicy.rangeChangePct(
            points, ChartRange.D30, changeH24,
        )
        assertNotNull(d30)
        assertTrue(d30!!.compareTo(BigDecimal("-40")) == 0)
        assertEquals(
            "30D",
            RangeStatsPolicy.rangeChangeLabel(ChartRange.D30, true),
        )
        assertEquals(
            "24H",
            RangeStatsPolicy.rangeChangeLabel(ChartRange.D30, false),
        )
        // Too few points: no invented range figure.
        assertNull(
            RangeStatsPolicy.rangeChangePct(
                points.take(1), ChartRange.D7, changeH24,
            ),
        )
        assertNull(
            RangeStatsPolicy.rangeChangePct(
                listOf(
                    ChartPoint(1L, BigDecimal.ZERO),
                    ChartPoint(2L, BigDecimal.ONE),
                ),
                ChartRange.D7, changeH24,
            ),
        )
    }

    @Test
    fun heldOptionValueOrderingUnchanged() {
        // Guard: picker merge still puts held first.
        val held = option("PEPE", "Pepe", pepe, verified = true)
            .copy(heldRaw = BigInteger.TEN, usdValue = BigDecimal("5"))
        val cat = option(
            "AAA", "AAA", "0x" + "1".repeat(40), verified = false,
        )
        val merged = SwapCataloguePolicy.merge(listOf(held), listOf(cat))
        assertEquals("PEPE", merged.first().symbol)
    }
}
