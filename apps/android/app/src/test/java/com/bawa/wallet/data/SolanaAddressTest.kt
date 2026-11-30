package com.bawa.wallet.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Solana PDA derivation against the oracle vectors the web verified
 * against @solana/spl-token 0.4.9 (see apps/web/src/wallet/adapters/
 * token-balances.test.ts, 2026-11-24) — reproduced here from the
 * web's own test file, not invented: the same owner/mint pairs must
 * derive the same addresses. My own Python implementation of the
 * same math reproduced all four vectors first (p1c-android
 * pda-check.py, 2026-12-01), so this test pins the Kotlin port
 * against two independent oracles.
 */
class SolanaAddressTest {

    // Oracle vectors (web token-balances.test.ts).
    private val ownerA = "4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM"
    private val ownerB = "DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK"
    private val usdcMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
    private val token2022 = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"
    private val bonkMint = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"

    @Test
    fun ownerAUsdcAtaMatchesSplTokenOracle() {
        assertEquals(
            "BGDSeeSBbHKvgtUiz1oqv3rJtDJvTwc8ToDqiRiSJpYj",
            deriveAssociatedTokenAddress(ownerA, usdcMint)
        )
    }

    @Test
    fun ownerBUsdcAtaMatchesSplTokenOracle() {
        assertEquals(
            "6wzzozWHyumGXyBgFpxnYkpoPN2fserASyYW3Yj882Br",
            deriveAssociatedTokenAddress(ownerB, usdcMint)
        )
    }

    @Test
    fun ownerAUsdcToken2022AtaMatchesOracle() {
        assertEquals(
            "EaM8iM6b7pRm7BUkmHWy3EB4WnKhhnRnwdJfecNjciYi",
            deriveAssociatedTokenAddress(ownerA, usdcMint, token2022)
        )
    }

    @Test
    fun bonkMetadataPdaMatchesLiveChainOracle() {
        assertEquals(
            "FDZZbyY9XGpL3CNKUZxLk3wFTTQYL3TkDiDzqxrizcPN",
            deriveMetaplexMetadataAddress(bonkMint)
        )
    }

    @Test
    fun malformedOwnerOrMintReturnsNull() {
        assertNull(deriveAssociatedTokenAddress("not-an-address", usdcMint))
        assertNull(deriveAssociatedTokenAddress(ownerA, "not-a-mint"))
        assertNull(deriveMetaplexMetadataAddress("not-a-mint"))
    }

    @Test
    fun base58RoundTrip() {
        val bytes = decodeBase58(usdcMint)!!
        assertEquals(32, bytes.size)
        assertEquals(usdcMint, encodeBase58(bytes))
    }
}
