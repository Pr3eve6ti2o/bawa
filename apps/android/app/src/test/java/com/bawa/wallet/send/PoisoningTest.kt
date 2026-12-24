package com.bawa.wallet.send

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G14: the lookalike classifier (GPT-03 §5). Ends are the
 * first 4 + last 4 of the canonical body (EVM hex without
 * 0x; bech32 lowercased; base58 as-is). Both-ends beats
 * one-end; an exact match is the address itself, never a
 * lookalike; the classifier reports and never substitutes.
 */
class PoisoningTest {

    // EVM reference: body starts 1234, ends cdef.
    private val evmRef = "0x1234" + "aa".repeat(16) + "cdef"
    private val evmBothEnds = "0x1234" + "bb".repeat(16) + "cdef"
    private val evmStartOnly = "0x1234" + "bb".repeat(16) + "9999"
    private val evmEndOnly = "0x9999" + "bb".repeat(16) + "cdef"
    private val evmClear = "0x5555" + "cc".repeat(16) + "6666"

    @Test
    fun bothEndsMatchIsTheTakeoverCase() {
        val m = Poisoning.classify(evmBothEnds, listOf(evmRef), Poisoning.Family.EVM)
        assertNotNull(m)
        assertTrue(m!!.bothEnds)
        assertEquals(evmRef, m.reference)
        assertEquals(evmBothEnds, m.entered)
    }

    @Test
    fun oneEndMatchesAreBannerCases() {
        val start = Poisoning.classify(evmStartOnly, listOf(evmRef), Poisoning.Family.EVM)
        assertNotNull(start)
        assertFalse(start!!.bothEnds)
        assertTrue(start.matchedStart)
        val end = Poisoning.classify(evmEndOnly, listOf(evmRef), Poisoning.Family.EVM)
        assertNotNull(end)
        assertFalse(end!!.bothEnds)
        assertFalse(end.matchedStart)
    }

    @Test
    fun exactMatchIsNeverALookalike() {
        assertNull(Poisoning.classify(evmRef, listOf(evmRef), Poisoning.Family.EVM))
        // EVM canonicalisation is case-insensitive: the same
        // address in another case is still the address itself.
        assertNull(
            Poisoning.classify(evmRef.uppercase().replace("0X", "0x"), listOf(evmRef), Poisoning.Family.EVM),
        )
        // An exact match in the corpus clears an entry even if
        // another reference shares an end with it.
        assertNull(
            Poisoning.classify(evmRef, listOf(evmStartOnly, evmRef), Poisoning.Family.EVM),
        )
    }

    @Test
    fun noMatchIsClear() {
        assertNull(Poisoning.classify(evmClear, listOf(evmRef), Poisoning.Family.EVM))
        assertNull(Poisoning.classify(evmBothEnds, emptyList(), Poisoning.Family.EVM))
    }

    @Test
    fun bothEndsBeatsOneEndAcrossReferences() {
        val m = Poisoning.classify(
            evmBothEnds, listOf(evmStartOnly, evmRef), Poisoning.Family.EVM,
        )
        assertNotNull(m)
        assertTrue(m!!.bothEnds)
        assertEquals(evmRef, m.reference)
    }

    @Test
    fun evmEndsComeFromTheHexBodyNotThePrefix() {
        // An address sharing only the "0x12" characters of the
        // prefix region must not match: the body's first 4 are
        // the first 4 hex digits.
        val other = "0x1235" + "dd".repeat(16) + "cdef"
        val m = Poisoning.classify(other, listOf(evmRef), Poisoning.Family.EVM)
        // Last 4 match, first 4 (1235 vs 1234) do not: one-end.
        assertNotNull(m)
        assertFalse(m!!.bothEnds)
    }

    @Test
    fun solanaBase58IsCaseSensitive() {
        val ref = "ABCD" + "x".repeat(36) + "WXYZ"
        val lookalike = "ABCD" + "y".repeat(36) + "WXYZ"
        val m = Poisoning.classify(lookalike, listOf(ref), Poisoning.Family.SOLANA)
        assertNotNull(m)
        assertTrue(m!!.bothEnds)
        // Lowercasing the first chunk changes the address:
        // base58 is canonical as-is, so no start match.
        val cased = "abcd" + "y".repeat(36) + "WXYZ"
        val m2 = Poisoning.classify(cased, listOf(ref), Poisoning.Family.SOLANA)
        assertNotNull(m2)
        assertFalse(m2!!.bothEnds)
        assertFalse(m2.matchedStart)
    }

    @Test
    fun bitcoinBech32CanonicalisesToLowercase() {
        val ref = "bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh"
        // The same bech32 address shouted in uppercase is the
        // address itself.
        assertNull(
            Poisoning.classify(ref.uppercase(), listOf(ref), Poisoning.Family.BITCOIN),
        )
        // A middle-different bech32 with the same first/last 4
        // is a both-ends lookalike.
        val lookalike = "bc1q" + "zz2kgdygjrsqtzq2n0yrf2493p83kkfjhx" + "0wlh"
        val m = Poisoning.classify(lookalike, listOf(ref), Poisoning.Family.BITCOIN)
        assertNotNull(m)
        assertTrue(m!!.bothEnds)
    }

    @Test
    fun bitcoinTestnetBech32CanonicalisesToLowercase() {
        // DL-169: tb1… is bech32 too — the uppercase form of
        // the reference is the address itself, not a lookalike.
        val ref = "tb1qw508d6qejxtdg4y5r3zarvary0c5xw7kxpjzsx"
        assertNull(
            Poisoning.classify(ref.uppercase(), listOf(ref), Poisoning.Family.BITCOIN),
        )
        assertEquals(ref, Poisoning.canonical(ref.uppercase(), Poisoning.Family.BITCOIN))
    }

    @Test
    fun bitcoinBase58StaysAsIs() {
        val ref = "1AAA" + "m".repeat(26) + "ZZZZ"
        val lookalike = "1AAA" + "n".repeat(26) + "ZZZZ"
        val m = Poisoning.classify(lookalike, listOf(ref), Poisoning.Family.BITCOIN)
        assertNotNull(m)
        assertTrue(m!!.bothEnds)
        assertNull(Poisoning.classify(ref, listOf(ref), Poisoning.Family.BITCOIN))
    }

    @Test
    fun tooShortAddressesNeverMatch() {
        assertNull(Poisoning.classify("0x1234", listOf(evmRef), Poisoning.Family.EVM))
        assertNull(Poisoning.classify(evmRef, listOf("0x1234cdef"), Poisoning.Family.EVM))
    }
}
