package com.bawa.wallet.ui

/**
 * G13 (GPT-03 §5): the one address-display format for every
 * surface that authorises value movement. Lists may use the
 * short [preview]; review, result, receive and detail surfaces
 * use the [grouped] chunk format — the full string is always
 * present, and grouping is display-only: clipboard, QR and
 * share payloads always carry the canonical unchunked string.
 *
 * Pure, so the format is pinned by JVM tests.
 */
object AddressFormat {

    const val CHUNK_SIZE = 4
    const val CHUNKS_PER_LINE = 5

    /**
     * The address split into 4-character chunks. For `0x`
     * addresses the prefix stays attached to the first chunk
     * (`0x1234`, then plain 4s) so the first line reads as the
     * spec's "`0x` + five groups".
     */
    fun chunks(address: String): List<String> {
        val a = address.trim()
        if (a.length <= CHUNK_SIZE) return listOf(a)
        if (a.startsWith("0x") || a.startsWith("0X")) {
            val hex = a.substring(2)
            if (hex.isEmpty()) return listOf(a)
            val parts = hex.chunked(CHUNK_SIZE)
            // DL-238 (RECHECK F1): preserve the caller's prefix
            // exactly — chunking is display grouping, never a
            // silent rewrite of caller data (0X stays 0X).
            return listOf(a.substring(0, 2) + parts.first()) + parts.drop(1)
        }
        return a.chunked(CHUNK_SIZE)
    }

    /**
     * Chunks joined by spaces, at most five chunks per line,
     * balanced across lines (BH-012: a 42-char BTC address
     * orphaned its last 2 chars on a line alone).
     */
    fun grouped(address: String): String {
        val parts = chunks(address)
        if (parts.size <= CHUNKS_PER_LINE) return parts.joinToString(" ")
        val lines = (parts.size + CHUNKS_PER_LINE - 1) / CHUNKS_PER_LINE
        val perLine = (parts.size + lines - 1) / lines
        return parts.chunked(perLine)
            .joinToString("\n") { it.joinToString(" ") }
    }

    /**
     * The compact list preview: ONE shape everywhere
     * (RETEST10H SA-30 — 6/4, 6/6 and 10/8 all shipped).
     * 10+8 keeps more of the trust fact visible. Never the
     * sole representation on a surface that moves value.
     */
    fun preview(address: String): String {
        val a = address.trim()
        return if (a.length <= 19) a else "${a.take(10)}…${a.takeLast(8)}"
    }
}
