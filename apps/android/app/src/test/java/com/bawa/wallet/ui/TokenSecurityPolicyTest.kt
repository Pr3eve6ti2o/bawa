package com.bawa.wallet.ui

import com.bawa.wallet.ui.TokenSecurityPolicy.OwnerRead
import com.bawa.wallet.ui.TokenSecurityPolicy.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * PR-2 (pipeline plan 2.6): the token Security section's
 * decision matrix — per chain family, which signals a real
 * read settles and which stay "Couldn't check" chips. The
 * honesty rules under test: coverage is decided by the
 * policy (an uncovered chain chips its holder signals even
 * if facts arrive), EVM new-supply is always a chip (no
 * outside read settles it), a Solana mint account settles
 * its authority signals exactly, and a CHECKED signal is
 * the only kind that carries a value.
 */
class TokenSecurityPolicyTest {

    private fun signal(
        signals: List<TokenSecurityPolicy.Signal>,
        key: String,
    ): TokenSecurityPolicy.Signal = signals.first { it.key == key }

    @Test
    fun evmCoveredAllSettledSignalsChecked() {
        val signals = TokenSecurityPolicy.evmSignals(
            TokenSecurityPolicy.EvmFacts(
                blockscoutCovered = true,
                holdersCount = 12_483,
                top10SharePct = BigDecimal("38.24"),
                owner = OwnerRead.RENOUNCED,
            ),
        )
        assertEquals(4, signals.size)
        signal(signals, "holders").let {
            assertEquals(State.CHECKED, it.state)
            assertEquals("12,483", it.value)
        }
        signal(signals, "top10").let {
            assertEquals(State.CHECKED, it.state)
            assertEquals("38.2% of supply", it.value)
        }
        signal(signals, "owner").let {
            assertEquals(State.CHECKED, it.state)
            assertEquals("Renounced", it.value)
        }
        // Even with every other signal settled, EVM new
        // supply stays a chip — no read settles it.
        signal(signals, "supply").let {
            assertEquals(State.COULDNT_CHECK, it.state)
            assertNull(it.value)
        }
    }

    @Test
    fun formatSupplyGroupsWholeTokens() {
        // SIMP: 10^24 raw at 18 decimals is a million whole
        // tokens, grouped — the top-10 denominator as a fact.
        assertEquals(
            "1,000,000",
            TokenSecurityPolicy.formatSupply(
                BigInteger("1000000000000000000000000"), 18,
            ),
        )
    }

    @Test
    fun formatSupplyKeepsAFractionToFourPlaces() {
        // 1.23456789… truncates at 4 places (a count, not a
        // price — the remainder is not information).
        assertEquals(
            "1.2345",
            TokenSecurityPolicy.formatSupply(
                BigInteger("1234567890000000000"), 18,
            ),
        )
        // A sub-unit supply still reads as itself.
        assertEquals(
            "0.5",
            TokenSecurityPolicy.formatSupply(
                BigInteger("500000000000000000"), 18,
            ),
        )
    }

    @Test
    fun formatSupplyHonoursOtherDecimals() {
        // USDC-shaped: 6 decimals, 40 billion whole tokens.
        assertEquals(
            "40,000,000,000",
            TokenSecurityPolicy.formatSupply(
                BigInteger("40000000000000000"), 6,
            ),
        )
    }

    @Test
    fun formatSupplyNonPositiveIsNoFact() {
        assertNull(TokenSecurityPolicy.formatSupply(BigInteger.ZERO, 18))
        assertNull(
            TokenSecurityPolicy.formatSupply(BigInteger("-1000"), 18),
        )
    }

    @Test
    fun evmOwnerHeldReadsNotRenounced() {
        val signals = TokenSecurityPolicy.evmSignals(
            TokenSecurityPolicy.EvmFacts(true, 10, BigDecimal("1.0"), OwnerRead.HELD),
        )
        signal(signals, "owner").let {
            assertEquals(State.CHECKED, it.state)
            assertEquals("Not renounced", it.value)
        }
    }

    @Test
    fun evmOwnerUnreadableChipsWhileHoldersStayChecked() {
        val signals = TokenSecurityPolicy.evmSignals(
            TokenSecurityPolicy.EvmFacts(true, 10, BigDecimal("1.0"), OwnerRead.UNREADABLE),
        )
        signal(signals, "owner").let {
            assertEquals(State.COULDNT_CHECK, it.state)
            assertNull(it.value)
        }
        assertEquals(State.CHECKED, signal(signals, "holders").state)
        assertEquals(State.CHECKED, signal(signals, "top10").state)
    }

    @Test
    fun evmUncoveredChainChipsHoldersButOwnerStillChecked() {
        // Facts present but the chain has no Blockscout:
        // the policy, not the caller, withholds them.
        val signals = TokenSecurityPolicy.evmSignals(
            TokenSecurityPolicy.EvmFacts(
                blockscoutCovered = false,
                holdersCount = 12_483,
                top10SharePct = BigDecimal("38.24"),
                owner = OwnerRead.RENOUNCED,
            ),
        )
        assertEquals(State.COULDNT_CHECK, signal(signals, "holders").state)
        assertEquals(State.COULDNT_CHECK, signal(signals, "top10").state)
        // The owner() read rides the chain RPC, which every
        // chain has — coverage does not gate it.
        signal(signals, "owner").let {
            assertEquals(State.CHECKED, it.state)
            assertEquals("Renounced", it.value)
        }
    }

    @Test
    fun evmNothingReadAllChips() {
        val signals = TokenSecurityPolicy.evmSignals(
            TokenSecurityPolicy.EvmFacts(true, null, null, OwnerRead.UNREADABLE),
        )
        assertEquals(4, signals.size)
        signals.forEach {
            assertEquals(State.COULDNT_CHECK, it.state)
            assertNull(it.value)
        }
    }

    @Test
    fun solFixedSupplyAndNoFreezeAreCheckedFacts() {
        val signals = TokenSecurityPolicy.solSignals(
            TokenSecurityPolicy.SolFacts(
                mintRead = true, mintAuthority = null, freezeAuthority = null,
            ),
        )
        assertEquals(4, signals.size)
        signal(signals, "supply").let {
            assertEquals(State.CHECKED, it.state)
            assertEquals("Fixed — no mint authority", it.value)
        }
        signal(signals, "freeze").let {
            assertEquals(State.CHECKED, it.state)
            assertEquals("None — balances can't be frozen", it.value)
        }
        // No holder source in the app's Solana reads.
        assertEquals(State.COULDNT_CHECK, signal(signals, "holders").state)
        assertEquals(State.COULDNT_CHECK, signal(signals, "top10").state)
    }

    @Test
    fun solActiveAuthoritiesAreCheckedFacts() {
        val signals = TokenSecurityPolicy.solSignals(
            TokenSecurityPolicy.SolFacts(
                mintRead = true,
                mintAuthority = "Auth1111111111111111111111111111111111111",
                freezeAuthority = "Auth2222222222222222222222222222222222222",
            ),
        )
        signal(signals, "supply").let {
            assertEquals(State.CHECKED, it.state)
            assertEquals("Possible — mint authority active", it.value)
        }
        signal(signals, "freeze").let {
            assertEquals(State.CHECKED, it.state)
            assertEquals("Active — balances can be frozen", it.value)
        }
    }

    @Test
    fun solMintUnreadableChipsAuthoritySignals() {
        val signals = TokenSecurityPolicy.solSignals(
            TokenSecurityPolicy.SolFacts(
                mintRead = false, mintAuthority = null, freezeAuthority = null,
            ),
        )
        assertEquals(State.COULDNT_CHECK, signal(signals, "supply").state)
        assertEquals(State.COULDNT_CHECK, signal(signals, "freeze").state)
    }

    @Test
    fun topShareFormattingRoundsHalfUpToOneDecimal() {
        assertEquals("38.3% of supply", TokenSecurityPolicy.formatTopShare(BigDecimal("38.25")))
        assertEquals("38.2% of supply", TokenSecurityPolicy.formatTopShare(BigDecimal("38.24")))
        assertEquals("0.0% of supply", TokenSecurityPolicy.formatTopShare(BigDecimal.ZERO))
        assertEquals("100.0% of supply", TokenSecurityPolicy.formatTopShare(BigDecimal("100")))
    }
}
