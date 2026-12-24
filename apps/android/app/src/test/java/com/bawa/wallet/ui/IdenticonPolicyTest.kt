package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G28: the contact identicon derivation — deterministic (the
 * same address always draws the same mark), symmetric (the
 * classic mirrored grid), and address-sensitive.
 */
class IdenticonPolicyTest {

    private val address = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"

    @Test
    fun deterministicAndCaseInsensitive() {
        assertEquals(
            IdenticonPolicy.cells(address),
            IdenticonPolicy.cells(address.lowercase()),
        )
        assertEquals(
            IdenticonPolicy.hue(address),
            IdenticonPolicy.hue(address.lowercase()),
        )
    }

    @Test
    fun gridIsFullSizeAndMirrored() {
        val cells = IdenticonPolicy.cells(address)
        assertEquals(25, cells.size)
        for (row in 0 until 5) {
            for (col in 0 until 5) {
                assertEquals(
                    "cell ($row,$col) mirrors (${row},${4 - col})",
                    cells[row * 5 + col],
                    cells[row * 5 + (4 - col)],
                )
            }
        }
        // A real glyph: neither blank nor solid.
        assertTrue(cells.any { it })
        assertTrue(cells.any { !it })
    }

    @Test
    fun differentAddressesUsuallyDiffer() {
        val other = "0xf785bD07f31e95aA000000000000000000000000"
        assertNotEquals(IdenticonPolicy.cells(address), IdenticonPolicy.cells(other))
    }

    @Test
    fun hueInRange() {
        val hue = IdenticonPolicy.hue(address)
        assertTrue(hue >= 0f && hue < 360f)
    }
}
