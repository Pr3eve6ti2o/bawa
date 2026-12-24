package com.bawa.wallet.ui.screens

import com.bawa.wallet.tokens.TokenRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RP2-1/RP2-2/RP2-3: the icon URL boundary. For every bundled
 * registry entry, feeding url() the DB's LOWERCASED contract
 * (what every DB-fed surface hands it) must produce the
 * checksummed Trust Wallet path — the registry's own string —
 * under the measured folder for the chain. Before the fix,
 * 20 of the 23 built URLs 404'd on exactly this casing, and
 * the six B25 chains built no URL at all.
 */
class TokenIconsUrlTest {

    private val folders = mapOf(
        1L to "ethereum", 8453L to "base", 42161L to "arbitrum",
        10L to "optimism", 137L to "polygon", 56L to "smartchain",
        43114L to "avalanchec", 59144L to "linea", 324L to "zksync",
        534352L to "scroll", 5000L to "mantle", 100L to "xdai",
        // Batch 6 registry chains with a serving folder.
        1329L to "sei", 42220L to "celo", 146L to "sonic",
        143L to "monad", 9745L to "plasma", 204L to "opbnb",
        5042L to "arc", 999L to "hyperevm", 4663L to "robinhoodchain",
    )

    // Batch 6 registry chains with NO serving Trust Wallet
    // folder (Widgets.kt F3 probe): url() is null and the
    // Smol/Dex/avatar chain serves the row — never invented.
    private val noFolder = setOf(480L, 130L, 57073L, 2741L, 196L, 988L, 4217L)

    @Test
    fun everyRegistryTokenGetsItsChecksummedUrlFromLowercaseInput() {
        assertEquals(116, TokenRegistry.BUNDLED.size) // fixall Batch B: +PEPE/SHIB canonical
        for (info in TokenRegistry.BUNDLED) {
            if (info.chainId in noFolder) {
                assertNull(
                    "no-folder chain ${info.chainId} must build no URL",
                    TokenIcons.url(info.chainId, info.contract.lowercase()),
                )
                continue
            }
            val folder = folders[info.chainId]
            assertTrue("no folder expectation for chain ${info.chainId}", folder != null)
            val expected = "https://raw.githubusercontent.com/trustwallet/assets/${TokenIcons.TRUST_WALLET_PIN}/" +
                "blockchains/$folder/assets/${com.bawa.wallet.chains.Eip55.checksum(info.contract)}/logo.png"
            assertEquals(
                "url for ${info.symbol} on ${info.chainId}",
                expected,
                TokenIcons.url(info.chainId, info.contract.lowercase()),
            )
            // Registry-fed surfaces hand the checksummed string
            // itself: the boundary is idempotent for them.
            assertEquals(expected, TokenIcons.url(info.chainId, info.contract))
        }
    }

    @Test
    fun nativeUrlsExistForAllTwelveChains() {
        for ((chainId, folder) in folders) {
            assertEquals(
                "https://raw.githubusercontent.com/trustwallet/assets/${TokenIcons.TRUST_WALLET_PIN}/" +
                    "blockchains/$folder/info/logo.png",
                TokenIcons.url(chainId, null),
            )
        }
    }

    @Test
    fun unmappedChainsBuildNoUrl() {
        assertNull(TokenIcons.url(31337L, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"))
        assertNull(TokenIcons.url(999999L, null))
    }

    @Test
    fun fallbackChainOrdersTrustWalletThenSmolThenDexThenAvatar() {
        val tw = TokenIcons.url(1L, "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48")
        val smol = TokenIcons.smolUrl(1L, "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48")
        assertEquals(
            "https://raw.githubusercontent.com/smoldapp/tokenAssets/${TokenIcons.SMOL_PIN}" +
                "/tokens/1/0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48/logo-128.png",
            smol,
        )
        val candidates = TokenIconPolicy.candidates(1L, "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48", "https://cdn.example/usdc.png")
        assertEquals(listOf(tw, smol, "https://cdn.example/usdc.png"), candidates)
        assertEquals(1, TokenIconPolicy.nextStage(0, candidates.size))
        assertEquals(2, TokenIconPolicy.nextStage(1, candidates.size))
        assertEquals(-1, TokenIconPolicy.nextStage(2, candidates.size))
        // A blank Dex URL is not a candidate.
        assertEquals(listOf(tw, smol), TokenIconPolicy.candidates(1L, "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48", "  "))
        // No mutable branch ever reaches the network.
        assertTrue(candidates.none { it!!.contains("/master/") || it.contains("/main/") })
        // No TW path (custom chain) + a Dex image: the Dex image is the only candidate.
        assertEquals(
            listOf("https://cdn.example/x.png"),
            TokenIconPolicy.candidates(31337L, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", "https://cdn.example/x.png"),
        )
        // Neither source: avatar only.
        assertTrue(TokenIconPolicy.candidates(31337L, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", null).isEmpty())
        assertEquals(-1, TokenIconPolicy.nextStage(0, 0))
    }

    @Test
    fun monogramScalesToItsBadge() {
        // QA-020: the standard 40 dp badge keeps the shipped
        // 11 sp for every symbol length…
        assertEquals(14f, TokenIconPolicy.monogramSp("ETH", 40f), 0.01f) // B3 two-char monogram
        assertEquals(14f, TokenIconPolicy.monogramSp("USDC", 40f), 0.01f)
        // …and smaller badges shrink the glyphs so the string
        // fits inside the circle instead of clipping: the
        // fitted width (chars × 0.62 em) stays within 82% of
        // the badge.
        val small = TokenIconPolicy.monogramSp("USDC", 28f)
        assertTrue(small <= 14f)
        assertTrue(2 * 0.62f * small <= 28f * 0.82f + 0.01f)
        val tiny = TokenIconPolicy.monogramSp("USDC", 18f)
        assertTrue(tiny < small)
        // Longer symbols shrink further at the same size.
        assertTrue(
            TokenIconPolicy.monogramSp("WETH", 28f) <=
                TokenIconPolicy.monogramSp("ETH", 28f),
        )
    }

    @Test
    fun discPaletteIndexIsStableAndInRange() {
        // Makeover round 2: fallback discs differ by token.
        for (symbol in listOf("ETH", "USDC", "MO", "WETH", "")) {
            val i = TokenIconPolicy.discPaletteIndex(symbol, 7)
            assertTrue(i in 0 until 7)
            assertEquals(i, TokenIconPolicy.discPaletteIndex(symbol.lowercase(), 7))
        }
        assertEquals(0, TokenIconPolicy.discPaletteIndex("ETH", 0))
    }
}
