package com.bawa.wallet.ui

import com.bawa.wallet.tokens.TokenInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G9: the token page's identity, banner and Send-availability
 * policies. The honesty rules under test: "Address verified"
 * is earned only by an exact pinned-registry match; missing
 * verification alone never raises a banner; a lookalike is a
 * different contract with the same normalised symbol; Send's
 * only disable reason is a confirmed zero balance.
 */
class TokenPagePolicyTest {

    // ---- TokenText -------------------------------------------

    @Test
    fun sanitizePassesOrdinaryTextThrough() {
        assertEquals("USD Coin", TokenText.sanitize("USD\u202E Coin"))
        assertEquals("USD₮0", TokenText.sanitize("USD₮0"))
    }

    @Test
    fun sanitizeStripsBidiAndControlCharacters() {
        // U+202E RIGHT-TO-LEFT OVERRIDE inside a name — the
        // classic rendered-string reordering trick.
        assertEquals("USD Coin", TokenText.sanitize("USD\u202E Coin"))
        assertEquals("USDC", TokenText.sanitize("US\u0000DC"))
        assertEquals("USDC", TokenText.sanitize("\uFEFFUSDC"))
    }

    // ---- TokenIdentityPolicy ---------------------------------

    @Test
    fun nativeAssetHasNoVerificationClaim() {
        val id = TokenIdentityPolicy.identity("Base", contract = null, registryMatch = false)
        assertEquals("Native asset on Base", id.line)
        assertEquals(TokenIdentityPolicy.Verification.NATIVE, id.verification)
        assertNull(id.statusText)
    }

    @Test
    fun registryMatchEarnsAddressVerified() {
        val id = TokenIdentityPolicy.identity(
            "Base",
            contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            registryMatch = true,
        )
        assertEquals("Base · Contract 0x833589fC…bdA02913", id.line)
        assertEquals("Address verified", id.statusText)
    }

    @Test
    fun unlistedContractIsNeutralNotVerified() {
        val id = TokenIdentityPolicy.identity(
            "Base",
            contract = "0x1111111111111111111111111111111111111111",
            registryMatch = false,
        )
        assertEquals(TokenIdentityPolicy.Verification.NOT_VERIFIED, id.verification)
        assertEquals("Not verified", id.statusText)
    }

    @Test
    fun shortContractKeepsHeadAndTail() {
        assertEquals(
            "0xA0b86991…3606eB48",
            TokenIdentityPolicy.shortContract("0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"),
        )
    }

    // ---- TokenBannerPolicy -----------------------------------

    private val registry = listOf(
        TokenInfo(8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", "USDC", "USD Coin", 6),
        TokenInfo(1, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", "USDC", "USD Coin", 6),
    )

    @Test
    fun sameSymbolDifferentContractIsAConflict() {
        assertTrue(
            TokenBannerPolicy.sameSymbolConflict(
                chainId = 8453,
                symbol = "USDC",
                contract = "0x2222222222222222222222222222222222222222",
                registry = registry,
            ),
        )
    }

    @Test
    fun theRegistryContractItselfIsNoConflict() {
        assertFalse(
            TokenBannerPolicy.sameSymbolConflict(
                chainId = 8453,
                symbol = "USDC",
                contract = "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913", // same, lowercased
                registry = registry,
            ),
        )
    }

    @Test
    fun sameSymbolOnAnotherChainIsNoConflict() {
        assertFalse(
            TokenBannerPolicy.sameSymbolConflict(
                chainId = 137,
                symbol = "USDC",
                contract = "0x2222222222222222222222222222222222222222",
                registry = registry,
            ),
        )
    }

    @Test
    fun bannerPriorityScamBeatsSameSymbol() {
        assertEquals(
            TokenBannerPolicy.Banner.REPORTED_SCAM,
            TokenBannerPolicy.banner(
                reportedScam = true, hasContract = true,
                registryVerified = false, sameSymbolConflict = true,
            ),
        )
    }

    @Test
    fun unverifiedAloneNeverRaisesABanner() {
        assertNull(
            TokenBannerPolicy.banner(
                reportedScam = false, hasContract = true,
                registryVerified = false, sameSymbolConflict = false,
            ),
        )
        // And a verified asset never shows the same-symbol banner.
        assertNull(
            TokenBannerPolicy.banner(
                reportedScam = false, hasContract = true,
                registryVerified = true, sameSymbolConflict = true,
            ),
        )
        // Native assets have no contract to banner about.
        assertNull(
            TokenBannerPolicy.banner(
                reportedScam = true, hasContract = false,
                registryVerified = false, sameSymbolConflict = true,
            ),
        )
    }

    // ---- SendAvailability ------------------------------------

    @Test
    fun confirmedZeroBalanceDisablesWithReason() {
        assertEquals(
            SendAvailability.Reason.NO_BALANCE,
            SendAvailability.disabledReason(balanceKnown = true, rawBalance = BigInteger.ZERO),
        )
        assertEquals("No balance to send", SendAvailability.Reason.NO_BALANCE.text)
    }

    @Test
    fun positiveOrUnknownBalanceLeavesSendAvailable() {
        assertNull(SendAvailability.disabledReason(true, BigInteger.ONE))
        // An unknown balance never disables on a guess — and
        // (the other half of the spec rule) a cached amount
        // alone never enables: enablement is the caller's
        // real-read decision, this policy only ever disables
        // on a confirmed zero.
        assertNull(SendAvailability.disabledReason(false, BigInteger.ZERO))
    }

    // ---- HistoryKeyPolicy (QA2-014) ---------------------------

    private fun historyItem(
        hash: String,
        contract: String? = null,
        value: String = "100",
        ts: Long? = 1_700_000_000_000L,
    ) = com.bawa.wallet.history.HistoryItem(
        chainId = 1,
        hash = hash,
        timestampMillis = ts,
        direction = com.bawa.wallet.history.Direction.IN,
        counterparty = null,
        valueRaw = value,
        feeWei = null,
        status = "ok",
        method = null,
        isTokenTransfer = contract != null,
        tokenContract = contract,
        tokenSymbol = null,
        tokenDecimals = null,
        pending = false,
    )

    @Test
    fun historyKeysAreUniqueEvenForRepeatedLegs() {
        // One transaction, three legs: native + two token
        // legs, two of them FULLY identical — the keys must
        // still all differ (a duplicate key crashes the list).
        val items = listOf(
            historyItem("0xabc"),
            historyItem("0xabc", contract = "0xtoken"),
            historyItem("0xabc", contract = "0xtoken"),
            historyItem("0xdef"),
        )
        val keys = items.indices.map { HistoryKeyPolicy.keyAt(items, it) }
        assertEquals(items.size, keys.toSet().size)
    }

    @Test
    fun historyKeysAreStableAcrossAnIdenticalRefresh() {
        val items = listOf(
            historyItem("0xabc"),
            historyItem("0xabc", contract = "0xtoken"),
            historyItem("0xabc", contract = "0xtoken"),
        )
        val first = items.indices.map { HistoryKeyPolicy.keyAt(items, it) }
        val refreshed = items.indices.map { HistoryKeyPolicy.keyAt(items, it) }
        assertEquals(first, refreshed)
        // Distinct content keeps distinct identities even at
        // the same position.
        val other = listOf(historyItem("0x999"))
        assertTrue(HistoryKeyPolicy.keyAt(other, 0) != first[0])
    }

    // ---- ScrubPricePolicy (DEEP POLISH / PR-B) ----

    @Test
    fun headlineFollowsTheScrubWhileASelectionStands() {
        val live = BigDecimal("1452.04")
        val scrub = BigDecimal("1401.50")
        assertEquals(scrub, ScrubPricePolicy.headlinePrice(scrub, live))
        // A selection over an unpriced page still shows the scrub.
        assertEquals(scrub, ScrubPricePolicy.headlinePrice(scrub, null))
    }

    @Test
    fun headlineSettlesBackToTheLivePriceOnRelease() {
        val live = BigDecimal("1452.04")
        assertEquals(live, ScrubPricePolicy.headlinePrice(null, live))
        assertNull(ScrubPricePolicy.headlinePrice(null, null))
    }
}
