package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * G13 foundation: the grouped-chunk address format (GPT-03 §5)
 * and the 6+6 list preview (GPT-05 §2.4), pinned exactly — the
 * format is a safety surface (it exists so a user can compare
 * every character), so its output is asserted byte-for-byte.
 */
class AddressFormatTest {

    private val addr = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"

    @Test
    fun evmChunksKeepPrefixOnFirstChunk() {
        val chunks = AddressFormat.chunks(addr)
        assertEquals(10, chunks.size)
        assertEquals("0xF278", chunks.first())
        assertEquals("1cdb", chunks.last())
    }

    @Test
    fun groupedIsTwoLinesOfFiveChunks() {
        val lines = AddressFormat.grouped(addr).split("\n")
        assertEquals(2, lines.size)
        assertEquals("0xF278 cF59 F82e Dcf8 71d6", lines[0])
        assertEquals("30F2 8EcC 8056 f25C 1cdb", lines[1])
    }

    @Test
    fun groupedRoundTripsToTheCanonicalAddress() {
        val regrouped = AddressFormat.grouped(addr).replace(" ", "").replace("\n", "")
        assertEquals(addr, regrouped)
    }

    @Test
    fun nonEvmAddressesChunkPlainly() {
        val sol = "3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx"
        val chunks = AddressFormat.chunks(sol)
        assertEquals("3Cy3", chunks.first())
        assertEquals(sol, chunks.joinToString(""))
    }

    @Test
    fun shortAddressesAreReturnedWhole() {
        assertEquals(listOf("0x12"), AddressFormat.chunks("0x12"))
        assertEquals("abc", AddressFormat.preview("abc"))
    }

    @Test
    fun previewIsTenPlusEight() { // RETEST10H SA-30 one shape
        assertEquals("0xF278cF59…f25C1cdb", AddressFormat.preview(addr))
    }
}
