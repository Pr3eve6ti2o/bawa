package com.bawa.wallet.ui

import com.bawa.wallet.en
import com.bawa.wallet.send.SendErrorPresentation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * R2 rebuild batch (Send / Receive / Swap / Token): quantified
 * shortfall, fee taxonomy sheet rows, outcome-unknown broadcast
 * copy, and copy-lint over the new lines (gaps #3/#4/#9, H14).
 */
class R2RebuildTest {

    private fun eth(units: String): BigInteger =
        java.math.BigDecimal(units)
            .multiply(java.math.BigDecimal.TEN.pow(18)).toBigInteger()

    // ---- quantified shortfall ----

    @Test
    fun shortfallNamesTheTopUpFigure() {
        assertEquals(
            "Need ~0.25 ETH more",
            MoneyScreensPolicy.shortfallLine(eth("1.25"), eth("1"), 18, "ETH"),
        )
    }

    @Test
    fun shortfallIsNullWhenCovered() {
        assertNull(MoneyScreensPolicy.shortfallLine(eth("1"), eth("1"), 18, "ETH"))
        assertNull(MoneyScreensPolicy.shortfallLine(eth("0.5"), eth("1"), 18, "ETH"))
    }

    @Test
    fun shortfallRoundsUpNeverUnderstates() {
        // 0.0000001 short must not display as 0.
        assertEquals(
            "Need ~0.000001 ETH more",
            MoneyScreensPolicy.shortfallLine(
                eth("1.0000001"), eth("1"), 18, "ETH",
            ),
        )
    }

    @Test
    fun shortfallWorksForTokenDecimals() {
        assertEquals(
            "Need ~5 USDC more",
            MoneyScreensPolicy.shortfallLine(
                BigInteger("15000000"), BigInteger("10000000"), 6, "USDC",
            ),
        )
    }

    // ---- fee taxonomy sheet ----

    @Test
    fun feeTaxonomyNamesEveryRowInOrder() {
        val rows = MoneyScreensPolicy.feeTaxonomyRows(
            networkFeeUsdText = "$0.42",
            networkFeeIsZero = false,
            providerLines = listOf("LI.FI fee · 0.1 USDC · included in the quote"),
            impactText = "0.3%",
            toleranceText = "Auto (0.5%)",
            routeText = "Via Uniswap",
            minReceivedText = "99.5 USDC",
        )
        assertEquals(
            // Batch 3: route leads the sheet.
            listOf(
                "Route", "Network fee", "Provider fees",
                "Price impact", "Slippage", "Minimum received",
            ),
            rows.map { it.label },
        )
        assertEquals("≈ $0.42", rows[1].value)
    }

    @Test
    fun feeTaxonomyCallsZeroNetworkFeeFree() {
        val rows = MoneyScreensPolicy.feeTaxonomyRows(
            networkFeeUsdText = "$0.00",
            networkFeeIsZero = true,
            providerLines = emptyList(),
            impactText = null,
            toleranceText = null,
            routeText = "Route: X",
            minReceivedText = "1 ETH",
        )
        assertEquals("Free", rows[1].value)
    }

    @Test
    fun feeTaxonomyNeverInventsFigures() {
        val rows = MoneyScreensPolicy.feeTaxonomyRows(
            networkFeeUsdText = null,
            networkFeeIsZero = false,
            providerLines = emptyList(),
            impactText = null,
            toleranceText = null,
            routeText = "Route: X",
            minReceivedText = "1 ETH",
        )
        assertEquals("Not stated", rows[1].value)
        assertEquals("Not stated", rows[2].value)
        assertEquals("Unknown", rows[3].value)
    }

    @Test
    fun feeTaxonomyKeepsProviderLinesVerbatim() {
        val lines = listOf(
            "Gas fee · included in the quote",
            "Integrator fee: none charged",
        )
        val rows = MoneyScreensPolicy.feeTaxonomyRows(
            networkFeeUsdText = "$1.00",
            networkFeeIsZero = false,
            providerLines = lines,
            impactText = "1.0%",
            toleranceText = "Auto (0.5%)",
            routeText = "Via X",
            minReceivedText = "1 ETH",
        )
        assertEquals(lines, rows.filter { it.label == "Provider fees" }.map { it.value })
    }

    // ---- outcome-unknown broadcast copy ----

    @Test
    fun broadcastTransportFailureIsOutcomeUnknown() {
        val line = SendErrorPresentation.broadcastLine(
            "all RPC endpoints failed: timeout", "ETH",
        ).en()
        assertEquals(SendErrorPresentation.OUTCOME_UNKNOWN.en(), line)
        assertTrue(line.contains("check Activity before retrying"))
    }

    @Test
    fun broadcastUnknownFailureIsOutcomeUnknown() {
        assertEquals(
            SendErrorPresentation.OUTCOME_UNKNOWN.en(),
            SendErrorPresentation.broadcastLine(null, "ETH").en(),
        )
        assertEquals(
            SendErrorPresentation.OUTCOME_UNKNOWN.en(),
            SendErrorPresentation.broadcastLine(
                "RPC error {\"code\":-32000} https://example.invalid", "ETH",
            ).en(),
        )
    }

    @Test
    fun broadcastDefinitiveRefusalsKeepExactWording() {
        assertEquals(
            "Not enough ETH to cover the amount plus the network fee.",
            SendErrorPresentation.broadcastLine("insufficient funds for gas", "ETH").en(),
        )
        assertEquals(
            "The network refused this transaction — it would revert.",
            SendErrorPresentation.broadcastLine("execution reverted", "ETH").en(),
        )
        val own = "Recipient address is invalid or has a corrupted checksum."
        assertEquals(own, SendErrorPresentation.broadcastLine(own, "ETH").en())
    }

    @Test
    fun prepareTransportFailureStillSaysNothingSigned() {
        // Prepare is pre-signing: certainty is honest there.
        assertTrue(
            SendErrorPresentation.prepareLine(
                "all RPC endpoints failed: timeout", "ETH",
            ).en().contains("Nothing was signed"),
        )
    }

    // ---- copy lint over R2 lines ----

    @Test
    fun r2LinesAreCopyClean() {
        val lines = listOf(
            MoneyScreensPolicy.shortfallLine(eth("2"), eth("1"), 18, "ETH")!!,
            SendErrorPresentation.OUTCOME_UNKNOWN.en(),
            "No quote",
            "No matches",
            "No address yet",
            "Price didn't load",
            "Chart didn't load",
            "Fees & route",
            "Send on Ethereum only",
        )
        lines.forEach { assertTrue(it, CopyLintPolicy.isClean(it)) }
    }
}
