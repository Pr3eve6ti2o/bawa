package com.bawa.wallet.ui

import java.security.MessageDigest

/**
 * G28 (gap-audit F6): the contact identicon's pure derivation —
 * a deterministic 5×5 mirrored glyph + hue from an address, so
 * the same address always draws the same mark next to a
 * contact's name (a recognition aid when scanning a list, in
 * the spirit of the address itself: derived from it, never a
 * substitute for reading it).
 *
 * The grid is 25 cells, row-major; the left three columns come
 * from the address digest and the right two mirror them, the
 * classic identicon symmetry. The hue is digest-derived too,
 * kept in a mid-saturation band by the renderer.
 */
object IdenticonPolicy {

    const val GRID = 5

    private fun digest(address: String): ByteArray =
        MessageDigest.getInstance("SHA-256")
            .digest(address.lowercase().toByteArray(Charsets.UTF_8))

    /** 25 cells, row-major; cell (r, c) filled or not. */
    fun cells(address: String): List<Boolean> {
        val bytes = digest(address)
        val cells = MutableList(GRID * GRID) { false }
        for (row in 0 until GRID) {
            for (col in 0 until 3) {
                val bitIndex = row * 3 + col
                val filled = (bytes[bitIndex / 8].toInt() shr (bitIndex % 8)) and 1 == 1
                cells[row * GRID + col] = filled
                cells[row * GRID + (GRID - 1 - col)] = filled
            }
        }
        return cells
    }

    /** Hue in [0, 360) for the glyph's foreground. */
    fun hue(address: String): Float {
        val bytes = digest(address)
        val v = ((bytes[20].toInt() and 0xFF) shl 8) or (bytes[21].toInt() and 0xFF)
        return (v % 360).toFloat()
    }
}
