package com.bawa.wallet.ui

import com.bawa.wallet.tokens.BundledTokenIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Makeover V: Receive QR centre = selected asset logo,
 * bundled and contract-keyed. A scam token reusing a symbol
 * must never inherit the real asset's mark.
 */
class QrCentreMarkTest {

    @Test
    fun nativeAssetsResolveToBundledChainOrBrandLogo() {
        assertTrue(QrCentreMarks.resolve("ETH", 1L, null) is QrCentreMark.Resource)
        assertTrue(QrCentreMarks.resolve("BTC", -1L, null) is QrCentreMark.Resource)
        assertTrue(QrCentreMarks.resolve("SOL", -2L, null) is QrCentreMark.Resource)
    }

    @Test
    fun wrappedNativeResolvesToChainLogo() {
        val weth = QrCentreMarks.resolve(
            "WETH", 8453L, "0x4200000000000000000000000000000000000006",
        )
        val eth = QrCentreMarks.resolve("ETH", 1L, null)
        assertEquals(eth, weth)
    }

    @Test
    fun registryFamilyIsContractKeyedNotSymbolKeyed() {
        assertEquals(
            BundledTokenIcons.TokenFamily.USDC,
            BundledTokenIcons.familyFor(1L, "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"),
        )
        assertEquals(
            BundledTokenIcons.TokenFamily.USDT,
            BundledTokenIcons.familyFor(137L, "0xc2132d05d31c914a87c6611c10748aeb04b58e8f"),
        )
        // Same symbol, wrong contract: no family, monogram only.
        assertEquals(null, BundledTokenIcons.familyFor(1L, "0x0000000000000000000000000000000000000001"))
        assertTrue(
            QrCentreMarks.resolve("USDC", 1L, "0x0000000000000000000000000000000000000001")
                is QrCentreMark.Monogram,
        )
    }

    @Test
    fun unknownAssetsGetMonogramNeverRemoteOrOwl() {
        assertEquals(
            QrCentreMark.Monogram("CACAO"),
            QrCentreMarks.resolve("CACAO", -99L, null),
        )
        assertEquals(
            QrCentreMark.Monogram("XYZ"),
            QrCentreMarks.resolve("XYZ", 31337L, null),
        )
    }
}
