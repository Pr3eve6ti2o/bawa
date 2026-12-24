package com.bawa.wallet.ui

import com.bawa.wallet.en
import com.bawa.wallet.send.SendErrorPresentation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** LAUNCH: raw provider text never reaches the screen. */
class CleanErrorsTest {

    private val rawCorpus = listOf(
        "Blockscout HTTP 403",
        "LI.FI HTTP 429: {\"message\":\"slow down\"}",
        "Jupiter: upstream exploded",
        "KyberSwap error 4001: bad route",
        "Cosmos broadcast rejected (code 11): out of gas",
        "TON broadcast rejected: seqno mismatch",
        "not a Cosmos kind: ATOM",
        "not an R6 singles kind: XRP",
        "Quote fromToken 0x1111111111111111111111111111111111111111 != requested 0x2222222222222222222222222222222222222222",
        "SSLHandshakeException: certificate expired",
        "Unexpected JSON token at offset 42",
        "all RPC endpoints failed for Base: HTTP 503 from https://base.example",
        "Sui RPC rejected: {\"code\":-32000}",
        "feeHistory missing baseFeePerGas",
    )

    @Test
    fun cleanLinesCarryNoRawMarkers() {
        for (raw in rawCorpus) {
            for (context in CleanErrors.Context.entries) {
                val line = CleanErrors.line(raw, context, "collectibles").en()
                assertFalse(line, line.contains("http", ignoreCase = true))
                assertFalse(line, line.contains("{"))
                assertFalse(line, line.contains("RPC"))
                assertFalse(line, line.contains("Blockscout"))
                assertFalse(line, line.contains("403"))
            }
        }
    }

    @Test
    fun sendLinesCarryNoRawMarkers() {
        for (raw in rawCorpus) {
            for (line in listOf(
                SendErrorPresentation.prepareLine(raw, "ETH").en(),
                SendErrorPresentation.broadcastLine(raw, "ETH").en(),
            )) {
                assertFalse(line, line.contains("http", ignoreCase = true))
                assertFalse(line, line.contains("{"))
                assertFalse(line, line.contains("Blockscout"))
                assertFalse(line, line.contains("kind:"))
                assertFalse(line, line.contains("0x1111"))
            }
        }
    }

    @Test
    fun authoredRefusalsStillPassVerbatim() {
        val own = "Recipient address is invalid or has a corrupted checksum."
        assertTrue(SendErrorPresentation.prepareLine(own, "ETH").en() == own)
        val watch = "Watch-only account — this account can't sign. " +
            "Switch to one of your own accounts to sign."
        assertTrue(SendErrorPresentation.prepareLine(watch, "ETH").en() == watch)
    }

    @Test
    fun explicit404IsNotFoundNotOffline() {
        // Batch 3 deliberate ordering: the server answered,
        // so 404 (any prefix shape) is not-found, never
        // "check your connection"; 403/503 stay connection.
        for (raw in listOf("HTTP 404", "404", "Blockscout HTTP 404")) {
            assertTrue(
                raw,
                CleanErrors.line(raw, CleanErrors.Context.LOAD, "history").en() ==
                    "No history found.",
            )
        }
        for (raw in listOf("HTTP 403", "HTTP 503")) {
            assertTrue(
                raw,
                CleanErrors.line(raw, CleanErrors.Context.LOAD, "history").en()
                    .contains("Check your connection"),
            )
        }
    }

    @Test
    fun rateLimitAndLoadCopyAreClean() {
        assertTrue(
            CleanErrors.line("HTTP 429", CleanErrors.Context.LOAD, "history").en()
                .startsWith("Too many requests"),
        )
        assertTrue(
            CleanErrors.line("Blockscout HTTP 403", CleanErrors.Context.LOAD, "collectibles").en()
                .startsWith("Couldn't load collectibles"),
        )
    }
}
