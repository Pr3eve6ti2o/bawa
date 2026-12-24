package com.bawa.wallet.ui

import androidx.compose.ui.graphics.Color
import com.bawa.wallet.ui.theme.ChainColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * VR-3 (visual redesign spec sections 2.3 and 3.3): the token
 * page's identity colour and its action-disc tint.
 *
 * The accent rules under test: the chain accent is the
 * default identity; the two canonical registry majors (USDC,
 * USDT) pin their own published brand colours; the pin is
 * earned through the bundled registry only — a contract the
 * registry does not hold, a bridged registry variant, and a
 * native asset all keep the chain accent, so a lookalike
 * token cannot dress itself in the real asset's brand.
 */
class TokenAccentPolicyTest {

    // The registry's canonical contracts (TokenRegistry,
    // live-verified): USDC and USDT on Ethereum and Base.
    private val usdcEthereum = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
    private val usdcBase = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
    private val usdtEthereum = "0xdAC17F958D2ee523a2206206994597C13D831ec7"
    private val usdtBnb = "0x55d398326f99059fF775485246999027B3197955"

    @Test
    fun pinnedBrandColoursAreTheSpecValues() {
        assertEquals(Color(0xFF2775CA), TokenAccentPolicy.USDC)
        assertEquals(Color(0xFF26A17B), TokenAccentPolicy.USDT)
    }

    @Test
    fun canonicalUsdcPinsItsOwnBlueOnEveryChain() {
        assertEquals(TokenAccentPolicy.USDC, TokenAccentPolicy.accentFor(1L, usdcEthereum))
        assertEquals(TokenAccentPolicy.USDC, TokenAccentPolicy.accentFor(8453L, usdcBase))
        // The registry lookup is case-insensitive on the
        // contract (TokenRegistry.find), so a lowercase DB key
        // earns the same pin.
        assertEquals(TokenAccentPolicy.USDC, TokenAccentPolicy.accentFor(8453L, usdcBase.lowercase()))
    }

    @Test
    fun canonicalUsdtPinsItsOwnGreen() {
        assertEquals(TokenAccentPolicy.USDT, TokenAccentPolicy.accentFor(1L, usdtEthereum))
        assertEquals(TokenAccentPolicy.USDT, TokenAccentPolicy.accentFor(56L, usdtBnb))
    }

    @Test
    fun unpinnedRegistryTokensKeepTheChainAccent() {
        // WETH and DAI on Ethereum are registry-verified but
        // carry no token pin: the chain accent is the identity.
        assertEquals(
            ChainColors.forChain(1L),
            TokenAccentPolicy.accentFor(1L, "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2"),
        )
        assertEquals(
            ChainColors.forChain(8453L),
            TokenAccentPolicy.accentFor(8453L, "0x50c5725949A6F0c72E6C4a641F24049A917DB0Cb"),
        )
    }

    @Test
    fun bridgedRegistryVariantsKeepTheChainAccent() {
        // zkSync's bridged USDC.e and Polygon's bridged USDT0
        // are registry entries whose symbols are not the
        // canonical USDC / USDT: no pin.
        assertEquals(
            ChainColors.forChain(324L),
            TokenAccentPolicy.accentFor(324L, "0x3355df6D4c9C3035724Fd0e3914dE96A5a83aaf4"),
        )
        assertEquals(
            ChainColors.forChain(137L),
            TokenAccentPolicy.accentFor(137L, "0xc2132D05D31c914a87C6611C10748AEb04B58e8F"),
        )
    }

    @Test
    fun aContractOutsideTheRegistryNeverEarnsThePin() {
        // A lookalike USDC on Base (not the registry contract)
        // keeps the chain accent: the symbol alone earns
        // nothing, because the policy never sees the symbol —
        // only the registry's verdict on the contract.
        assertEquals(
            ChainColors.forChain(8453L),
            TokenAccentPolicy.accentFor(8453L, "0x1111111111111111111111111111111111111111"),
        )
        // The canonical contract on the WRONG chain is not a
        // registry match either.
        assertEquals(
            ChainColors.forChain(137L),
            TokenAccentPolicy.accentFor(137L, usdcBase),
        )
    }

    @Test
    fun nativeAssetsTakeTheChainAccent() {
        assertEquals(ChainColors.forChain(1L), TokenAccentPolicy.accentFor(1L, null))
        assertEquals(ChainColors.forChain(59144L), TokenAccentPolicy.accentFor(59144L, null))
        // Scroll's fill-only accent is a fill here too — the
        // ring and chart are graphics, not text.
        assertEquals(ChainColors.forChain(534352L), TokenAccentPolicy.accentFor(534352L, null))
    }

    // ---- TokenActionDiscPolicy -------------------------------

    @Test
    fun discTintAlphasArePinned() {
        assertEquals(0.14f, TokenActionDiscPolicy.DISC_ALPHA, 0.0f)
        val primary = Color(0xFF4F46E5)
        assertEquals(primary.copy(alpha = 0.14f), TokenActionDiscPolicy.disc(primary, enabled = true))
        assertEquals(primary.copy(alpha = 0.07f), TokenActionDiscPolicy.disc(primary, enabled = false))
        assertEquals(primary, TokenActionDiscPolicy.glyph(primary, enabled = true))
        assertEquals(primary.copy(alpha = 0.5f), TokenActionDiscPolicy.glyph(primary, enabled = false))
    }

    @Test
    fun discTintStaysWithinTheSpecTintCeiling() {
        // Spec section 2.2: tint backgrounds stay at or under
        // 16 percent.
        assertTrue(TokenActionDiscPolicy.DISC_ALPHA <= 0.16f)
    }
}
