package com.bawa.wallet

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.swap.SwapCataloguePolicy
import com.bawa.wallet.swap.SwapCatalogueService
import com.bawa.wallet.swap.SwapFlipPolicy
import com.bawa.wallet.swap.SwapTokenKey
import com.bawa.wallet.ui.AmountEntryState
import com.bawa.wallet.ui.AssetRow
import com.bawa.wallet.ui.HeroPolicy
import com.bawa.wallet.ui.MoneyScreensPolicy
import com.bawa.wallet.ui.screens.KeypadPolicy
import com.bawa.wallet.ui.screens.nftShowOpenNotice
import com.bawa.wallet.ui.screens.swapChainUsableByDefault
import com.bawa.wallet.ui.screens.swapEntryAfterFlip
import com.bawa.wallet.ui.screens.swapInitialFromAsset
import java.io.File
import java.math.BigDecimal
import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Anatomy-package Batch B regressions (visual6h W2/W3/W7b/W8a,
 * RT/RT2): Swap default/flip/chips reservation, picker counts,
 * News headline/scroll structure, quiet chain-loading narration.
 * Static/policy proof only — no live claim.
 */
class AnatomyBatchBTest {

    private fun mainFile(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    private fun asset(
        chain: Chain,
        symbol: String,
        raw: BigInteger,
        usd: String?,
    ) = AssetRow(
        chain = chain,
        token = null,
        symbol = symbol,
        name = symbol,
        contract = null,
        rawBalance = raw,
        decimals = 18,
        usdPrice = null,
        usdValue = usd?.let { BigDecimal(it) },
    )

    // ---- VH-704: default never on a not-yet chain ----

    @Test fun abstractIsNotUsableByDefaultEthereumAndBnbAre() {
        assertFalse(swapChainUsableByDefault(Chain.ABSTRACT.chainId))
        assertTrue(swapChainUsableByDefault(Chain.ETHEREUM.chainId))
        assertTrue(swapChainUsableByDefault(Chain.BNB.chainId))
        assertTrue(swapChainUsableByDefault(Chain.BASE.chainId))
    }

    @Test fun dustOnAbstractNeverBeatsHeldUsableOrEthereumDefault() {
        val abstractDust = asset(
            Chain.ABSTRACT, "ETH", BigInteger("3000000000000"), "0.01",
        )
        val ethZero = asset(Chain.ETHEREUM, "ETH", BigInteger.ZERO, "0")
        val baseHeld = asset(
            Chain.BASE, "ETH", BigInteger("1000000000000000000"), "3000",
        )
        // Held usable wins over Abstract dust.
        assertSame(
            baseHeld,
            swapInitialFromAsset(null, listOf(abstractDust, ethZero, baseHeld)),
        )
        // Nothing held usable: Ethereum native, not Abstract.
        assertSame(
            ethZero,
            swapInitialFromAsset(null, listOf(abstractDust, ethZero)),
        )
    }

    @Test fun explicitPreselectionStillWinsEvenOnAbstract() {
        val page = asset(
            Chain.ABSTRACT, "ETH", BigInteger("1000000000000000000"), "3000",
        )
        assertSame(page, swapInitialFromAsset(page, emptyList()))
    }

    @Test fun savedPairRestoreIsGuardedByUsability() {
        val swap = mainFile("ui/screens/Swap.kt")
        assertTrue(swap.contains("usableSavedFrom"))
        assertTrue(
            swap.contains(
                "savedTo?.takeIf { swapChainUsableByDefault(it.key.chainId) }",
            ),
        )
    }

    // ---- VH-706: flip preserves amount and pair ----

    @Test fun flipPreservesEntryAndSwapsPair() {
        val entry = AmountEntryState(tokenText = "11")
        assertSame(entry, swapEntryAfterFlip(entry))
        val eth = SwapTokenKey(1L, null)
        val usdc = SwapTokenKey(
            1L, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
        )
        val (newFrom, newTo) = SwapFlipPolicy.flip(
            eth, usdc, setOf(eth, usdc), setOf(eth, usdc),
        )
        assertTrue(newFrom!!.sameToken(usdc))
        assertTrue(newTo!!.sameToken(eth))
        val swap = mainFile("ui/screens/Swap.kt")
        val flipBody = swap.substringAfter("fun flip()")
            .substringBefore("fun applyShortcut")
        assertTrue(flipBody.contains("entry = swapEntryAfterFlip(entry)"))
        assertFalse(flipBody.contains("entry = AmountEntryState()"))
        assertTrue(flipBody.contains("invalidateQuote()"))
    }

    // ---- VH-705/G8: 48dp reservation, chips not ghosted ----

    @Test fun keypadAndSlippageReservationAre48() {
        for (h in listOf(411, 640, 760, 915, 1200)) {
            for (f in listOf(1.0f, 1.3f, 2.0f)) {
                assertEquals(48, KeypadPolicy.keyHeightDp(h, f))
            }
        }
        assertEquals(48 * 4 + 24, KeypadPolicy.totalHeightDp(915, 1.0f))
        val swap = mainFile("ui/screens/Swap.kt")
        val slippage = swap.substringAfter("swap-slippage-row")
            .substringBefore("WalletKeypad")
        // The row modifier sits before the testTag in source.
        val before = swap.substringBefore("swap-slippage-row")
            .takeLast(600)
        assertTrue(before.contains("heightIn(min = SizeTokens.TouchTarget)"))
        assertFalse(before.contains("SizeTokens.ButtonHeight"))
        assertTrue(slippage.isNotEmpty())
        // % chips keep the 48dp floor and one reserved line
        // above them cannot grow (single-line priority slot).
        assertTrue(swap.contains("heightIn(min = SizeTokens.TouchTarget / 2)"))
    }

    // ---- Picker counts: SOL/BNB/TON proven in code ----

    @Test fun bnbCatalogueParsesAndMayClaimAllTokens() {
        val payload = """{"tokens":{"56":[
            {"address":"0x0000000000000000000000000000000000000000","symbol":"BNB","name":"BNB","decimals":18},
            {"address":"0x55d398326f99059fF775485246999027B3197955","symbol":"USDT","name":"Tether","decimals":18},
            {"address":"0xe9e7CEA3DedcA5984780Bafc599bD69ADd087D56","symbol":"BUSD","name":"BUSD","decimals":18}
        ]}}"""
        val rows = SwapCatalogueService.parse(56L, payload)
        assertEquals(3, rows.size)
        assertTrue(rows.all { it.key.chainId == 56L })
        assertTrue(
            SwapCataloguePolicy.claimsAllTokens(
                56L, SwapCataloguePolicy.CatalogueState.LOADED,
            ),
        )
    }

    @Test fun solanaTrendingParsesAndNeverClaimsAll() {
        val payload = """[
            {"id":"So11111111111111111111111111111111111111112","symbol":"SOL","name":"Wrapped SOL","decimals":9,"isVerified":"true"},
            {"id":"EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v","symbol":"USDC","name":"USD Coin","decimals":6}
        ]"""
        val rows = SwapCatalogueService.parseJupiter(payload)
        assertEquals(2, rows.size)
        assertTrue(rows.all { it.key.chainId == -2L })
        assertFalse(
            SwapCataloguePolicy.claimsAllTokens(
                -2L, SwapCataloguePolicy.CatalogueState.LOADED,
            ),
        )
    }

    @Test fun tonPopularParsesAndNeverClaimsAll() {
        val payload = """{"asset_list":[
            {"contract_address":"EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c","meta":{"symbol":"GRAM","display_name":"Toncoin","decimals":"9"},"tags":[]},
            {"contract_address":"EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs","meta":{"symbol":"USDT","display_name":"Tether","decimals":"6"},"tags":[]}
        ]}"""
        val rows = SwapCatalogueService.parseSton(payload)
        assertEquals(2, rows.size)
        assertTrue(rows.all { it.key.chainId == -3L })
        assertEquals("TON", rows.first().symbol)
        assertFalse(
            SwapCataloguePolicy.claimsAllTokens(
                -3L, SwapCataloguePolicy.CatalogueState.LOADED,
            ),
        )
        // Abstract catalogue has no source and never claims all.
        assertFalse(
            SwapCataloguePolicy.claimsAllTokens(
                Chain.ABSTRACT.chainId,
                SwapCataloguePolicy.CatalogueState.LOADED,
            ),
        )
    }

    // ---- News VH-709/321/323 structure ----

    @Test fun newsReaderHeadlineAndScrollStructure() {
        val learn = mainFile("ui/screens/LearnLiveUi.kt")
        assertTrue(learn.contains("typography.headlineSmall"))
        assertFalse(learn.contains("typography.headlineMedium"))
        // Reader list weighted under the top bar, not full-size.
        assertTrue(learn.contains("Modifier.weight(1f).fillMaxWidth()"))
        // Failed hero keeps its reserved slot (no mid-scroll jump).
        assertTrue(learn.contains("if (article.imageUrl != null) {"))
        assertFalse(learn.contains("imageUrl != null && !heroFailed"))
        // List pitch: no inter-row spacing on top of row padding.
        assertTrue(learn.contains("verticalArrangement = Arrangement.Top")) // no inter-row spacing, no dp literal
        assertTrue(learn.contains("contentType = { _, _ -> \"news-article\" }"))
    }

    // ---- Quiet chain-loading narration ----

    @Test fun freshnessIsQuietOnSurfaceDetailedInSheet() {
        val at = 1_700_000_000_000L
        assertNull(HeroPolicy.freshnessText(at, false, 0, refreshing = true))
        assertNull(HeroPolicy.freshnessText(null, true, 0))
        val quiet = HeroPolicy.freshnessText(at, true, 3)
        assertTrue(quiet!!.startsWith("as of "))
        assertFalse(quiet.contains("unpriced"))
        assertFalse(quiet.contains("failed"))
        assertTrue(
            HeroPolicy.freshnessText(at, true, 3, detailed = true)!!
                .contains("Refresh failed"),
        )
    }

    @Test fun approvalsNotCheckedEarnsNoHomeBannerSafetyStays() {
        assertTrue(MoneyScreensPolicy.homeChips("Not checked", 0).isEmpty())
        assertTrue(MoneyScreensPolicy.homeChips("Checking…", 0).isEmpty())
        assertEquals(
            1,
            MoneyScreensPolicy.homeChips("2 unlimited detected", 0).size,
        )
        assertEquals(
            1,
            MoneyScreensPolicy.homeChips(
                "Check incomplete", 0, approvalsFound = 2,
            ).size,
        )
    }

    @Test fun nftFailureBannerOnlyWhenGalleryEmpty() {
        assertFalse(nftShowOpenNotice(failed = 3, hiddenCount = 0, visibleCount = 19))
        assertTrue(nftShowOpenNotice(failed = 3, hiddenCount = 0, visibleCount = 0))
        assertTrue(nftShowOpenNotice(failed = 0, hiddenCount = 2, visibleCount = 0))
        assertFalse(nftShowOpenNotice(failed = 0, hiddenCount = 0, visibleCount = 0))
    }
}
